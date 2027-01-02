use crate::diagnostics::{redact_secrets, DiagnosticsLog, Severity};
use crate::linux::LinuxEngine;
use crate::projects::now_ms;
use serde::{Deserialize, Serialize};
use sha2::{Digest, Sha256};
use std::collections::{HashMap, HashSet, VecDeque};
use std::fs::{self, File};
use std::io::{BufRead, BufReader, Read, Seek, SeekFrom};
use std::path::{Path, PathBuf};
use std::process::{Child, Command, Stdio};
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{Arc, Mutex};
use std::time::{Duration, Instant, SystemTime};
use zip::ZipArchive;

const MAX_RAW_OUTPUT_BYTES: usize = 256 * 1024;
const MAX_PROBLEMS: usize = 300;
const MAX_APP_LOGS: usize = 500;
const MAX_RECENT_TASKS: usize = 12;
const GUEST_PROJECT_DIR: &str = "/root/project";
const GUEST_NATIVE_DIR: &str = "/opt/sora/native";

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct BuildStage {
    pub id: String,
    pub label: String,
    pub status: String, // "pending" | "running" | "done" | "failed"
    pub elapsed_ms: u64,
    pub tasks_ran: u32,
    pub tasks_up_to_date: u32,
    pub tasks_cached: u32,
}

impl BuildStage {
    fn new(id: &str, label: &str) -> Self {
        Self {
            id: id.into(),
            label: label.into(),
            status: "pending".into(),
            elapsed_ms: 0,
            tasks_ran: 0,
            tasks_up_to_date: 0,
            tasks_cached: 0,
        }
    }
}

pub fn default_stages() -> Vec<BuildStage> {
    vec![
        BuildStage::new("setup", "Set up"),
        BuildStage::new("resources", "Resources"),
        BuildStage::new("compile", "Compile"),
        BuildStage::new("dex", "Dex"),
        BuildStage::new("package", "Package"),
        BuildStage::new("sign", "Sign and check"),
    ]
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct BuildProblem {
    pub severity: String, // "error" | "warn"
    pub file: String,
    pub line: u32,
    pub col: u32,
    pub message: String,
    pub source: String, // "kotlin" | "java" | "aapt2" | "gradle" | "native" | "general"
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct BuildArtifact {
    pub path: String,
    pub file_name: String,
    pub kind: String, // "apk" | "aab"
    pub size_bytes: u64,
    pub build_time_ms: u64,
    pub sha256: String,
    pub signatures: Vec<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct GradleTaskInfo {
    pub name: String,
    pub group: String,
    pub description: String,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct AppLogEntry {
    pub id: u64,
    pub timestamp_ms: u64,
    pub package_name: String,
    pub level: String, // "V" | "D" | "I" | "W" | "E" | "F"
    pub tag: String,
    pub message: String,
    pub stack_trace: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct BuildSpeedOptions {
    pub fast_proot: bool,
    pub gradle_warmup: bool,
    pub gradle_config_cache: bool,
    pub skip_release_lint: bool,
    pub kotlin_in_process: bool,
}

impl Default for BuildSpeedOptions {
    fn default() -> Self {
        Self {
            fast_proot: false,
            gradle_warmup: true,
            gradle_config_cache: false,
            skip_release_lint: true,
            kotlin_in_process: true,
        }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct BuildStateSnapshot {
    pub busy: bool,
    pub done: bool,
    pub ok: bool,
    pub project_id: String,
    pub command: String,
    pub rebuild: bool,
    pub exit_code: Option<i32>,
    pub elapsed_ms: u64,
    pub status_message: String,
    pub error: Option<String>,
    pub recovery_hint: Option<String>,
    pub raw_output: String,
    pub stages: Vec<BuildStage>,
    pub ran_total: u32,
    pub up_to_date_total: u32,
    pub cached_total: u32,
    pub problems: Vec<BuildProblem>,
    pub artifact: Option<BuildArtifact>,
    pub tasks_loading: bool,
    pub tasks_error: Option<String>,
    pub all_tasks: Vec<GradleTaskInfo>,
}

impl Default for BuildStateSnapshot {
    fn default() -> Self {
        Self {
            busy: false,
            done: false,
            ok: false,
            project_id: String::new(),
            command: "assembleDebug".into(),
            rebuild: false,
            exit_code: None,
            elapsed_ms: 0,
            status_message: "Ready to build".into(),
            error: None,
            recovery_hint: None,
            raw_output: String::new(),
            stages: default_stages(),
            ran_total: 0,
            up_to_date_total: 0,
            cached_total: 0,
            problems: Vec::new(),
            artifact: None,
            tasks_loading: false,
            tasks_error: None,
            all_tasks: Vec::new(),
        }
    }
}

const FORBIDDEN_SHELL_CHARS: &[char] = &[
    ';', '|', '&', '`', '$', '(', ')', '<', '>', '\n', '\r', '\0', '\'', '"', '\\', '{', '}', '*',
    '?', '!', '~', '#',
];

const ALLOWED_FLAGS: &[&str] = &[
    "--stacktrace",
    "--full-stacktrace",
    "--info",
    "--debug",
    "--quiet",
    "--offline",
    "--refresh-dependencies",
    "--rerun-tasks",
    "--no-daemon",
    "--daemon",
    "--configuration-cache",
    "--no-configuration-cache",
    "--parallel",
    "--no-parallel",
    "--build-cache",
    "--no-build-cache",
    "--dry-run",
    "--continue",
    "--no-rebuild",
    "--scan",
];

fn is_valid_task_name(tok: &str) -> bool {
    if tok.is_empty() || tok.len() > 128 {
        return false;
    }
    let body = tok.strip_prefix(':').unwrap_or(tok);
    if body.is_empty() {
        return false;
    }
    for seg in body.split(':') {
        let mut chars = seg.chars();
        match chars.next() {
            Some(c) if c.is_ascii_alphabetic() => {}
            _ => return false,
        }
        if !chars.all(|c| c.is_ascii_alphanumeric() || c == '_' || c == '-') {
            return false;
        }
    }
    true
}

fn is_safe_prop_pair(pair: &str) -> bool {
    let Some((k, v)) = pair.split_once('=') else {
        return false;
    };
    if k.is_empty() || k.len() > 80 || v.len() > 180 {
        return false;
    }
    let key_ok = k
        .chars()
        .all(|c| c.is_ascii_alphanumeric() || matches!(c, '.' | '_' | '-'));
    let val_ok = v
        .chars()
        .all(|c| c.is_ascii_alphanumeric() || matches!(c, '.' | '_' | '-' | ':' | '/' | ','));
    key_ok && val_ok
}

/// Validates a typed Gradle command string. Only allowlisted flags, `-x <task>`,
/// safe `-Pkey=value` properties, and valid task names are accepted. All shell
/// metacharacters and sandbox-escaping flags (`--init-script`, `--project-dir`, etc.)
/// are rejected.
pub fn validate_gradle_command(raw: &str) -> Result<Vec<String>, String> {
    if raw.chars().any(|c| FORBIDDEN_SHELL_CHARS.contains(&c)) {
        return Err("Shell characters (like ; | & $ ` quotes redirects) are not allowed.".into());
    }
    let tokens: Vec<&str> = raw.split_whitespace().collect();
    if tokens.is_empty() {
        return Err("Enter at least one Gradle task (e.g. assembleDebug).".into());
    }
    if tokens.len() > 32 {
        return Err("Too many arguments (max 32).".into());
    }

    let mut out = Vec::with_capacity(tokens.len());
    let mut i = 0;
    while i < tokens.len() {
        let tok = tokens[i];
        if tok == "-x" || tok == "--exclude-task" {
            let Some(next) = tokens.get(i + 1) else {
                return Err(format!("Flag '{}' requires a task name.", tok));
            };
            if !is_valid_task_name(next) {
                return Err(format!("Invalid excluded task name '{}'.", next));
            }
            out.push(tok.to_string());
            out.push((*next).to_string());
            i += 2;
            continue;
        }
        if let Some(prop) = tok.strip_prefix("-P") {
            if !is_safe_prop_pair(prop) {
                return Err(format!("Invalid or unsafe Gradle property '{}'.", tok));
            }
            out.push(tok.to_string());
            i += 1;
            continue;
        }
        if let Some(mode) = tok.strip_prefix("--warning-mode=") {
            if matches!(mode, "all" | "fail" | "summary" | "none") {
                out.push(tok.to_string());
                i += 1;
                continue;
            }
            return Err(format!("Unsupported warning mode '{}'.", mode));
        }
        if tok.starts_with('-') {
            if ALLOWED_FLAGS.contains(&tok) {
                out.push(tok.to_string());
                i += 1;
                continue;
            }
            return Err(format!("Flag '{}' is not permitted in the Gradle runner.", tok));
        }
        if is_valid_task_name(tok) {
            out.push(tok.to_string());
            i += 1;
            continue;
        }
        return Err(format!("Invalid Gradle task '{}'.", tok));
    }
    Ok(out)
}

pub fn classify_stage_index(task_name: &str) -> usize {
    let name = task_name.rsplit(':').next().unwrap_or(task_name);
    let lower = name.to_ascii_lowercase();
    if lower.contains("sign")
        || lower.contains("validatesigning")
        || lower.contains("verify")
        || lower.contains("lint")
        || lower.contains("test")
    {
        5 // Sign and check
    } else if lower.contains("package")
        || lower.contains("bundle")
        || lower.contains("zipalign")
        || lower.contains("strip")
        || lower.contains("jni")
        || lower.contains("nativelibs")
        || lower.contains("compress")
    {
        4 // Package
    } else if lower.contains("dex")
        || lower.contains("desugar")
        || lower.contains("minify")
        || lower.contains("shrink")
        || lower.contains("r8")
        || lower.starts_with("l8")
    {
        3 // Dex
    } else if lower.contains("compile")
        || lower.contains("kotlin")
        || lower.contains("javac")
        || lower.contains("kapt")
        || lower.contains("ksp")
        || lower.contains("cmake")
        || lower.contains("ndk")
        || lower.contains("externalnative")
    {
        2 // Compile
    } else if lower.contains("resource")
        || lower.contains("manifest")
        || lower.contains("asset")
        || lower.contains("resvalue")
        || lower.contains("shader")
        || lower.contains("databinding")
        || lower.contains("viewbinding")
        || lower.starts_with("parse")
    {
        1 // Resources
    } else {
        0 // Set up
    }
}

fn remap_guest_path(raw: &str, host_project_root: &str) -> String {
    let stripped = raw.strip_prefix("file://").unwrap_or(raw);
    if let Some(rel) = stripped.strip_prefix(GUEST_PROJECT_DIR) {
        let host = host_project_root.trim_end_matches('/');
        format!("{}{}", host, rel)
    } else {
        stripped.to_string()
    }
}

/// Parses compiler/AAPT2/Gradle diagnostic lines into structured `BuildProblem` items.
pub fn parse_problem_line(line: &str, host_project_root: &str) -> Option<BuildProblem> {
    let trimmed = line.trim();
    if trimmed.is_empty() {
        return None;
    }

    // Kotlin format: e: file:///path/Main.kt:12:5 Message  (or w: ...)
    if let Some((sev, rest)) = trimmed
        .strip_prefix("e: ")
        .map(|r| ("error", r))
        .or_else(|| trimmed.strip_prefix("w: ").map(|r| ("warn", r)))
    {
        if let Some((loc, msg)) = split_file_line_col_msg(rest) {
            return Some(BuildProblem {
                severity: sev.into(),
                file: remap_guest_path(loc.0, host_project_root),
                line: loc.1,
                col: loc.2,
                message: msg.trim().to_string(),
                source: "kotlin".into(),
            });
        }
        // Older Kotlin format: e: /path/Main.kt: (12, 5): Message
        if let Some((path, after)) = rest.split_once(": (") {
            if let Some((coords, msg)) = after.split_once("): ") {
                if let Some((l_s, c_s)) = coords.split_once(',') {
                    if let (Ok(l), Ok(c)) = (l_s.trim().parse::<u32>(), c_s.trim().parse::<u32>()) {
                        return Some(BuildProblem {
                            severity: sev.into(),
                            file: remap_guest_path(path.trim(), host_project_root),
                            line: l,
                            col: c,
                            message: msg.trim().to_string(),
                            source: "kotlin".into(),
                        });
                    }
                }
            }
        }
    }

    // AAPT2 / AGP ERROR:/WARN: prefix
    if let Some((sev, rest)) = trimmed
        .strip_prefix("ERROR:")
        .map(|r| ("error", r.trim()))
        .or_else(|| trimmed.strip_prefix("ERROR: ").map(|r| ("error", r.trim())))
    {
        if let Some((loc, msg)) = split_file_line_col_msg(rest) {
            return Some(BuildProblem {
                severity: sev.into(),
                file: remap_guest_path(loc.0, host_project_root),
                line: loc.1,
                col: loc.2,
                message: msg.trim().to_string(),
                source: "aapt2".into(),
            });
        }
    }

    // Gradle script error: Script '/path/build.gradle.kts' line: 12
    if let Some(after_script) = trimmed.strip_prefix("Script '") {
        if let Some((path, rest)) = after_script.split_once("' line: ") {
            if let Ok(line_num) = rest.split_whitespace().next().unwrap_or("").parse::<u32>() {
                return Some(BuildProblem {
                    severity: "error".into(),
                    file: remap_guest_path(path, host_project_root),
                    line: line_num,
                    col: 1,
                    message: trimmed.to_string(),
                    source: "gradle".into(),
                });
            }
        }
    }

    // javac / clang / aapt2 generic: /path/file.ext:line[:col]: error|warning: msg
    if trimmed.starts_with('/') || trimmed.starts_with("file://") {
        for (needle, sev) in [
            (": error: ", "error"),
            (": fatal error: ", "error"),
            (": warning: ", "warn"),
        ] {
            if let Some((left, msg)) = trimmed.split_once(needle) {
                if let Some((path, line_num, col_num)) = parse_path_line_col(left) {
                    let source = if path.ends_with(".xml") {
                        "aapt2"
                    } else if path.ends_with(".java") {
                        "java"
                    } else if path.ends_with(".c")
                        || path.ends_with(".cpp")
                        || path.ends_with(".cc")
                        || path.ends_with(".h")
                        || path.ends_with(".hpp")
                    {
                        "native"
                    } else if path.ends_with(".kt") || path.ends_with(".kts") {
                        "kotlin"
                    } else {
                        "general"
                    };
                    return Some(BuildProblem {
                        severity: sev.into(),
                        file: remap_guest_path(path, host_project_root),
                        line: line_num,
                        col: col_num,
                        message: msg.trim().to_string(),
                        source: source.into(),
                    });
                }
            }
        }
    }

    None
}

fn parse_path_line_col(s: &str) -> Option<(&str, u32, u32)> {
    let mut parts = s.rsplitn(3, ':');
    let p1 = parts.next()?;
    let p2 = parts.next()?;
    if let Ok(n1) = p1.parse::<u32>() {
        if let Ok(n2) = p2.parse::<u32>() {
            let path = parts.next()?;
            return Some((path, n2, n1));
        }
        // Only path:line
        let path_end = s.len() - p1.len() - 1;
        return Some((&s[..path_end], n1, 1));
    }
    None
}

fn split_file_line_col_msg(s: &str) -> Option<((&str, u32, u32), &str)> {
    // Expect: [file://]/path:line:col msg   OR   [file://]/path:line msg
    let (loc_part, msg) = s.split_once(' ')?;
    let cleaned = loc_part.trim_end_matches(':');
    let (path, line_num, col_num) = parse_path_line_col(cleaned)?;
    Some(((path, line_num, col_num), msg))
}

fn parse_gradle_task_line(line: &str, current_group: &mut String) -> Option<GradleTaskInfo> {
    let trimmed = line.trim();
    if trimmed.is_empty() || trimmed.starts_with("---") || trimmed.starts_with('>') {
        return None;
    }
    if let Some(hdr) = trimmed.strip_suffix(" tasks") {
        if !hdr.contains(' ') || hdr.chars().all(|c| c.is_ascii_alphanumeric() || matches!(c, ' ' | '-' | '&')) {
            *current_group = hdr.to_string();
            return None;
        }
    }
    let (name, desc) = trimmed.split_once(" - ").map(|(n, d)| (n.trim(), d.trim())).unwrap_or((trimmed, ""));
    if !name.contains(' ') && is_valid_task_name(name) && !current_group.is_empty() {
        return Some(GradleTaskInfo {
            name: name.to_string(),
            group: current_group.clone(),
            description: desc.to_string(),
        });
    }
    None
}

/// Inspects an APK/AAB for size, SHA-256, and signature schemes (v1 JAR and v2/v3 APK Sig Block 42).
pub fn inspect_artifact(path: &Path, build_time_ms: u64) -> Option<BuildArtifact> {
    let meta = fs::metadata(path).ok()?;
    if !meta.is_file() {
        return None;
    }
    let ext = path
        .extension()
        .and_then(|e| e.to_str())
        .map(|s| s.to_ascii_lowercase())?;
    if ext != "apk" && ext != "aab" {
        return None;
    }
    let mut file = File::open(path).ok()?;
    let mut hasher = Sha256::new();
    let mut buf = [0u8; 32 * 1024];
    loop {
        let n = file.read(&mut buf).ok()?;
        if n == 0 {
            break;
        }
        hasher.update(&buf[..n]);
    }
    let sha256 = hex::encode(hasher.finalize());

    let mut signatures = Vec::new();
    // Check v1 JAR signature entries inside the zip
    if let Ok(file2) = File::open(path) {
        if let Ok(mut archive) = ZipArchive::new(file2) {
            let mut has_v1 = false;
            for i in 0..archive.len() {
                if let Ok(entry) = archive.by_index(i) {
                    let n = entry.name().to_ascii_uppercase();
                    if n.starts_with("META-INF/")
                        && (n.ends_with(".RSA") || n.ends_with(".DSA") || n.ends_with(".EC"))
                    {
                        has_v1 = true;
                        break;
                    }
                }
            }
            if has_v1 {
                signatures.push("v1 (JAR)".into());
            }
        }
    }
    // Check APK Signing Block magic ("APK Sig Block 42") in tail of file
    if ext == "apk" && has_apk_sig_block_v2(&mut file, meta.len()) {
        signatures.push("v2/v3".into());
    }
    if signatures.is_empty() {
        signatures.push("Unsigned".into());
    }

    Some(BuildArtifact {
        path: path.display().to_string(),
        file_name: path
            .file_name()
            .map(|n| n.to_string_lossy().to_string())
            .unwrap_or_else(|| format!("app.{}", ext)),
        kind: ext,
        size_bytes: meta.len(),
        build_time_ms,
        sha256,
        signatures,
    })
}

fn has_apk_sig_block_v2(file: &mut File, len: u64) -> bool {
    let read_len = len.min(1024 * 1024);
    if read_len < 32 {
        return false;
    }
    if file.seek(SeekFrom::Start(len - read_len)).is_err() {
        return false;
    }
    let mut tail = Vec::with_capacity(read_len as usize);
    if file.read_to_end(&mut tail).is_err() {
        return false;
    }
    const MAGIC: &[u8] = b"APK Sig Block 42";
    tail.windows(MAGIC.len()).any(|w| w == MAGIC)
}

fn find_newest_artifact(project_root: &Path, started_at: SystemTime) -> Option<PathBuf> {
    let mut candidates: Vec<(SystemTime, PathBuf)> = Vec::new();
    let entries = fs::read_dir(project_root).ok()?;
    for entry in entries.flatten() {
        let mod_path = entry.path();
        if !mod_path.is_dir() {
            continue;
        }
        let name = entry.file_name().to_string_lossy().to_string();
        if name.starts_with('.') || name == "gradle" {
            continue;
        }
        for sub in ["build/outputs/apk", "build/outputs/bundle"] {
            collect_artifacts(&mod_path.join(sub), started_at, &mut candidates);
        }
    }
    candidates.sort_by(|a, b| b.0.cmp(&a.0));
    candidates.into_iter().next().map(|(_, p)| p)
}

fn collect_artifacts(dir: &Path, started_at: SystemTime, out: &mut Vec<(SystemTime, PathBuf)>) {
    let Ok(entries) = fs::read_dir(dir) else {
        return;
    };
    for entry in entries.flatten() {
        let p = entry.path();
        if p.is_dir() {
            collect_artifacts(&p, started_at, out);
        } else if let Some(ext) = p.extension().and_then(|e| e.to_str()) {
            let ext_l = ext.to_ascii_lowercase();
            if ext_l == "apk" || ext_l == "aab" {
                let mtime = entry
                    .metadata()
                    .ok()
                    .and_then(|m| m.modified().ok())
                    .unwrap_or(SystemTime::UNIX_EPOCH);
                if mtime + Duration::from_secs(2) >= started_at {
                    out.push((mtime, p));
                }
            }
        }
    }
}

pub struct BuildEngine {
    state_dir: PathBuf,
    linux: Arc<LinuxEngine>,
    diagnostics: Arc<DiagnosticsLog>,
    state: Mutex<BuildStateSnapshot>,
    app_logs: Mutex<VecDeque<AppLogEntry>>,
    next_log_id: Mutex<u64>,
    cancel: Arc<AtomicBool>,
    child_pid: Mutex<Option<u32>>,
    worker_busy: Arc<AtomicBool>,
}

impl BuildEngine {
    pub fn new(files_dir: PathBuf, linux: Arc<LinuxEngine>, diagnostics: Arc<DiagnosticsLog>) -> Self {
        let state_dir = files_dir.join("build");
        let _ = fs::create_dir_all(&state_dir);
        Self {
            state_dir,
            linux,
            diagnostics,
            state: Mutex::new(BuildStateSnapshot::default()),
            app_logs: Mutex::new(VecDeque::new()),
            next_log_id: Mutex::new(1),
            cancel: Arc::new(AtomicBool::new(false)),
            child_pid: Mutex::new(None),
            worker_busy: Arc::new(AtomicBool::new(false)),
        }
    }

    pub fn snapshot(&self) -> BuildStateSnapshot {
        self.state.lock().unwrap_or_else(|e| e.into_inner()).clone()
    }

    pub fn clear_output(&self) {
        let mut s = self.state.lock().unwrap_or_else(|e| e.into_inner());
        s.raw_output.clear();
        s.problems.clear();
        if !s.busy {
            s.stages = default_stages();
            s.ran_total = 0;
            s.up_to_date_total = 0;
            s.cached_total = 0;
            s.artifact = None;
            s.error = None;
            s.recovery_hint = None;
            s.elapsed_ms = 0;
            s.done = false;
        }
    }

    fn recent_tasks_file(&self) -> PathBuf {
        self.state_dir.join("recent_tasks.json")
    }

    pub fn recent_tasks(&self, project_id: &str) -> Vec<String> {
        let map: HashMap<String, Vec<String>> = fs::read_to_string(self.recent_tasks_file())
            .ok()
            .and_then(|s| serde_json::from_str(&s).ok())
            .unwrap_or_default();
        map.get(project_id)
            .cloned()
            .unwrap_or_else(|| vec!["assembleDebug".into(), "testDebugUnitTest".into(), "clean".into()])
    }

    fn record_recent_task(&self, project_id: &str, cmd: &str) {
        let mut map: HashMap<String, Vec<String>> = fs::read_to_string(self.recent_tasks_file())
            .ok()
            .and_then(|s| serde_json::from_str(&s).ok())
            .unwrap_or_default();
        let list = map.entry(project_id.to_string()).or_default();
        list.retain(|item| item != cmd);
        list.insert(0, cmd.to_string());
        list.truncate(MAX_RECENT_TASKS);
        let _ = fs::create_dir_all(&self.state_dir);
        if let Ok(json) = serde_json::to_string_pretty(&map) {
            let _ = fs::write(self.recent_tasks_file(), json);
        }
    }

    pub fn push_app_log(
        &self,
        package_name: &str,
        level: &str,
        tag: &str,
        message: &str,
        stack_trace: Option<&str>,
    ) {
        let norm_level = match level.trim().to_ascii_uppercase().as_str() {
            "V" | "VERBOSE" => "V",
            "D" | "DEBUG" => "D",
            "I" | "INFO" => "I",
            "W" | "WARN" | "WARNING" => "W",
            "E" | "ERROR" => "E",
            "F" | "FATAL" | "CRASH" | "A" => "F",
            _ => "I",
        };
        let mut id_guard = self.next_log_id.lock().unwrap_or_else(|e| e.into_inner());
        let id = *id_guard;
        *id_guard += 1;
        drop(id_guard);

        let entry = AppLogEntry {
            id,
            timestamp_ms: now_ms(),
            package_name: package_name.trim().to_string(),
            level: norm_level.to_string(),
            tag: tag.trim().to_string(),
            message: redact_secrets(message),
            stack_trace: stack_trace
                .filter(|s| !s.trim().is_empty())
                .map(redact_secrets),
        };
        let mut logs = self.app_logs.lock().unwrap_or_else(|e| e.into_inner());
        logs.push_back(entry);
        while logs.len() > MAX_APP_LOGS {
            logs.pop_front();
        }
    }

    pub fn list_app_logs(&self, level_filter: &str, query: &str) -> Vec<AppLogEntry> {
        let logs = self.app_logs.lock().unwrap_or_else(|e| e.into_inner());
        let min_rank = match level_filter.to_ascii_lowercase().as_str() {
            "debug" | "d" => 1,
            "info" | "i" => 2,
            "warn" | "w" => 3,
            "error" | "e" => 4,
            "fatal" | "f" => 5,
            _ => 0,
        };
        let q = query.trim().to_ascii_lowercase();
        logs.iter()
            .filter(|e| level_rank(&e.level) >= min_rank)
            .filter(|e| {
                if q.is_empty() {
                    true
                } else {
                    e.tag.to_ascii_lowercase().contains(&q)
                        || e.message.to_ascii_lowercase().contains(&q)
                        || e.package_name.to_ascii_lowercase().contains(&q)
                }
            })
            .cloned()
            .collect()
    }

    pub fn clear_app_logs(&self) {
        self.app_logs.lock().unwrap_or_else(|e| e.into_inner()).clear();
    }

    pub fn format_ai_prompt(&self, project_name: &str) -> String {
        let snap = self.snapshot();
        let mut out = String::new();
        out.push_str(&format!("Project: {}\n", project_name));
        out.push_str(&format!(
            "Command: gradle {} (rebuild={})\n",
            snap.command, snap.rebuild
        ));
        if let Some(code) = snap.exit_code {
            out.push_str(&format!("Exit code: {}\n", code));
        }
        if !snap.problems.is_empty() {
            out.push_str("\nProblems:\n");
            for p in snap.problems.iter().take(20) {
                out.push_str(&format!(
                    "- [{}] {}:{}:{} {}\n",
                    p.severity.to_uppercase(),
                    p.file,
                    p.line,
                    p.col,
                    p.message
                ));
            }
        }
        if !snap.raw_output.trim().is_empty() {
            let tail_start = snap.raw_output.len().saturating_sub(3000);
            let mut safe_start = tail_start;
            while !snap.raw_output.is_char_boundary(safe_start) {
                safe_start += 1;
            }
            out.push_str("\nBuild log tail:\n");
            out.push_str(&snap.raw_output[safe_start..]);
        }
        let crashes = self.list_app_logs("error", "");
        if !crashes.is_empty() {
            out.push_str("\nRecent app errors:\n");
            for c in crashes.iter().rev().take(5).rev() {
                out.push_str(&format!("- [{} {}] {}\n", c.level, c.tag, c.message));
            }
        }
        redact_secrets(&out)
    }

    pub fn stop(&self) {
        self.cancel.store(true, Ordering::SeqCst);
        let pid = self.child_pid.lock().unwrap_or_else(|e| e.into_inner()).take();
        if let Some(p) = pid {
            #[cfg(unix)]
            unsafe {
                libc::kill(p as libc::pid_t, libc::SIGTERM);
                std::thread::sleep(Duration::from_millis(120));
                libc::kill(p as libc::pid_t, libc::SIGKILL);
            }
        }
        self.diagnostics
            .record(Severity::Info, "build", "Build stop requested", None);
    }

    pub fn run_build(
        &self,
        project_id: &str,
        project_path: &str,
        raw_cmd: &str,
        rebuild: bool,
        speed: BuildSpeedOptions,
    ) -> BuildStateSnapshot {
        self.run_build_with_extras(project_id, project_path, raw_cmd, rebuild, speed, &[], &[], &[], &[])
    }

    #[allow(clippy::too_many_arguments)]
    pub fn run_build_with_extras(
        &self,
        project_id: &str,
        project_path: &str,
        raw_cmd: &str,
        rebuild: bool,
        speed: BuildSpeedOptions,
        extra_binds: &[(String, String)],
        extra_gradle_args: &[String],
        extra_env: &[(&str, &str)],
        secrets_to_scrub: &[&str],
    ) -> BuildStateSnapshot {
        let trimmed_cmd = if raw_cmd.trim().is_empty() {
            "assembleDebug"
        } else {
            raw_cmd.trim()
        };
        let validated = match validate_gradle_command(trimmed_cmd) {
            Ok(v) => v,
            Err(e) => {
                let mut s = self.state.lock().unwrap_or_else(|e| e.into_inner());
                s.busy = false;
                s.done = true;
                s.ok = false;
                s.error = Some(e);
                s.recovery_hint = Some("Use only Gradle task names and standard flags (no shell symbols).".into());
                return s.clone();
            }
        };

        if self
            .worker_busy
            .compare_exchange(false, true, Ordering::SeqCst, Ordering::SeqCst)
            .is_err()
        {
            return self.snapshot();
        }
        let _guard = BusyGuard(self.worker_busy.clone());
        self.cancel.store(false, Ordering::SeqCst);

        let started_wall = SystemTime::now();
        let started = Instant::now();
        {
            let mut s = self.state.lock().unwrap_or_else(|e| e.into_inner());
            s.busy = true;
            s.done = false;
            s.ok = false;
            s.project_id = project_id.to_string();
            s.command = trimmed_cmd.to_string();
            s.rebuild = rebuild;
            s.exit_code = None;
            s.elapsed_ms = 0;
            s.status_message = "Preparing Gradle build…".into();
            s.error = None;
            s.recovery_hint = None;
            s.raw_output.clear();
            s.stages = default_stages();
            s.stages[0].status = "running".into();
            s.ran_total = 0;
            s.up_to_date_total = 0;
            s.cached_total = 0;
            s.problems.clear();
            s.artifact = None;
        }

        self.record_recent_task(project_id, trimmed_cmd);

        if !self.linux.is_ready() {
            return self.finish_fail(
                started,
                "Ubuntu 24.04 environment is not installed.",
                "Install Ubuntu in Linux environment, then install JDK, Gradle, and Android SDK in Setup.",
                None,
            );
        }
        let project_root = Path::new(project_path);
        if !project_root.is_dir() {
            return self.finish_fail(
                started,
                &format!("Project directory does not exist: {}", project_path),
                "Re-open the project from Home.",
                None,
            );
        }

        let mut gradle_args = Vec::new();
        if rebuild {
            gradle_args.push("clean".to_string());
        }
        gradle_args.extend(validated.clone());
        if rebuild && !gradle_args.iter().any(|a| a == "--rerun-tasks") {
            gradle_args.push("--rerun-tasks".to_string());
        }
        gradle_args.push("--console=plain".to_string());
        if !gradle_args.iter().any(|a| a == "--daemon" || a == "--no-daemon") {
            gradle_args.push(if speed.gradle_warmup {
                "--daemon".into()
            } else {
                "--no-daemon".into()
            });
        }
        if !gradle_args
            .iter()
            .any(|a| a == "--configuration-cache" || a == "--no-configuration-cache")
        {
            gradle_args.push(if speed.gradle_config_cache {
                "--configuration-cache".into()
            } else {
                "--no-configuration-cache".into()
            });
        }
        if speed.kotlin_in_process {
            gradle_args.push("-Pkotlin.compiler.execution.strategy=in-process".into());
        }
        let has_release = validated.iter().any(|t| t.to_ascii_lowercase().contains("release"));
        if speed.skip_release_lint && has_release {
            gradle_args.push("-x".into());
            gradle_args.push("lintVitalRelease".into());
            gradle_args.push("-x".into());
            gradle_args.push("lintRelease".into());
        }

        let mut binds = vec![(project_path.to_string(), GUEST_PROJECT_DIR.to_string())];
        binds.extend_from_slice(extra_binds);
        gradle_args.extend_from_slice(extra_gradle_args);
        let aapt2_exists = self.linux.paths.aapt2_bin().exists();
        if aapt2_exists {
            binds.push((
                self.linux.paths.native_lib_dir.display().to_string(),
                GUEST_NATIVE_DIR.to_string(),
            ));
            gradle_args.push(format!(
                "-Pandroid.aapt2FromMavenOverride={}/libaapt2.so",
                GUEST_NATIVE_DIR
            ));
        }

        // Compose safe shell wrapper using strictly validated args (zero user shell interpolation)
        let joined_args = gradle_args.join(" ");
        let script = format!(
            "source /etc/profile.d/sora-toolchain.sh 2>/dev/null || true; \
             export GRADLE_USER_HOME=/root/.gradle; \
             if ! command -v java >/dev/null 2>&1; then echo 'SORA_ERR: JDK not found'; exit 127; fi; \
             if [ -x ./gradlew ]; then exec ./gradlew {args}; \
             elif command -v gradle >/dev/null 2>&1; then exec gradle {args}; \
             else echo 'SORA_ERR: Gradle not found'; exit 127; fi",
            args = joined_args
        );

        let launch = match self.linux.build_exec_spec(
            &binds,
            GUEST_PROJECT_DIR,
            &["/bin/bash", "-c", &script],
            speed.fast_proot,
        ) {
            Ok(l) => l,
            Err(e) => {
                return self.finish_fail(
                    started,
                    &e,
                    "Verify PRoot libraries and Ubuntu setup in Linux environment.",
                    None,
                );
            }
        };

        self.append_raw(&format!("$ gradle {}\n", gradle_args.join(" ")));
        if aapt2_exists {
            self.append_raw(&format!(
                "[sora] Using bundled native aapt2 override ({}/libaapt2.so)\n",
                GUEST_NATIVE_DIR
            ));
        }

        let mut cmd = Command::new(&launch.executable);
        cmd.args(&launch.args)
            .envs(launch.env)
            .current_dir(&launch.cwd)
            .stdout(Stdio::piped())
            .stderr(Stdio::piped());
        for (k, v) in extra_env {
            cmd.env(k, v);
        }

        let mut child: Child = match cmd.spawn() {
            Ok(c) => c,
            Err(e) => {
                return self.finish_fail(
                    started,
                    &format!("Failed to launch PRoot build: {}", e),
                    "Run Self-test in Linux environment.",
                    None,
                );
            }
        };

        *self.child_pid.lock().unwrap_or_else(|e| e.into_inner()) = Some(child.id());
        let stdout = child.stdout.take();
        let stderr = child.stderr.take();

        let (tx, rx) = std::sync::mpsc::channel::<String>();
        let t_out = stdout.map(|out| {
            let tx = tx.clone();
            std::thread::spawn(move || {
                for line in BufReader::new(out).lines().map_while(Result::ok) {
                    if tx.send(line).is_err() {
                        break;
                    }
                }
            })
        });
        let t_err = stderr.map(|err| {
            let tx = tx.clone();
            std::thread::spawn(move || {
                for line in BufReader::new(err).lines().map_while(Result::ok) {
                    if tx.send(line).is_err() {
                        break;
                    }
                }
            })
        });
        drop(tx);

        let mut seen_problems: HashSet<(String, u32, u32, String)> = HashSet::new();
        let mut active_stage_idx: usize = 0;
        let mut stage_started = Instant::now();

        for raw_line in rx {
            let line = crate::signing::scrub_secrets(&raw_line, secrets_to_scrub);
            self.append_raw(&format!("{}\n", line));
            self.process_build_line(
                &line,
                project_path,
                started,
                &mut active_stage_idx,
                &mut stage_started,
                &mut seen_problems,
            );
        }

        if let Some(t) = t_out {
            let _ = t.join();
        }
        if let Some(t) = t_err {
            let _ = t.join();
        }
        let status = child.wait().ok();
        *self.child_pid.lock().unwrap_or_else(|e| e.into_inner()) = None;

        let cancelled = self.cancel.load(Ordering::SeqCst);
        let code = status.and_then(|s| s.code());
        let elapsed_ms = started.elapsed().as_millis() as u64;

        if cancelled {
            return self.finish_fail(
                started,
                "Build stopped by user.",
                "Press Play to resume or run again.",
                code,
            );
        }

        if code == Some(0) {
            let artifact = find_newest_artifact(project_root, started_wall)
                .and_then(|p| inspect_artifact(&p, elapsed_ms));
            let mut s = self.state.lock().unwrap_or_else(|e| e.into_inner());
            let delta = stage_started.elapsed().as_millis() as u64;
            if let Some(st) = s.stages.get_mut(active_stage_idx) {
                st.elapsed_ms = st.elapsed_ms.saturating_add(delta);
            }
            for st in &mut s.stages {
                if st.status == "running" {
                    st.status = "done".into();
                } else if st.status == "pending"
                    && (st.tasks_ran + st.tasks_up_to_date + st.tasks_cached > 0)
                {
                    st.status = "done".into();
                }
            }
            s.busy = false;
            s.done = true;
            s.ok = true;
            s.exit_code = code;
            s.elapsed_ms = elapsed_ms;
            s.status_message = match &artifact {
                Some(a) => format!("Build succeeded — {}", a.file_name),
                None => "Build succeeded".into(),
            };
            s.artifact = artifact;
            self.diagnostics.record(
                Severity::Info,
                "build",
                format!("Build succeeded in {} ms ({})", elapsed_ms, trimmed_cmd),
                None,
            );
            return s.clone();
        }

        let hint = if code == Some(127) {
            "Install JDK, Gradle, and Android SDK in Setup first."
        } else {
            "Check the Problems and Raw tabs for compiler errors, or tap Ask AI to copy diagnostics."
        };
        self.finish_fail(
            started,
            &format!(
                "Build failed (exit code {}).",
                code.map(|c| c.to_string()).unwrap_or_else(|| "unknown".into())
            ),
            hint,
            code,
        )
    }

    pub fn load_tasks(
        &self,
        _project_id: &str,
        project_path: &str,
        fast_proot: bool,
    ) -> Result<Vec<GradleTaskInfo>, String> {
        if !self.linux.is_ready() {
            return Err("Install Ubuntu 24.04 in Linux environment first.".into());
        }
        {
            let mut s = self.state.lock().unwrap_or_else(|e| e.into_inner());
            s.tasks_loading = true;
            s.tasks_error = None;
        }
        let binds = vec![(project_path.to_string(), GUEST_PROJECT_DIR.to_string())];
        let script = "source /etc/profile.d/sora-toolchain.sh 2>/dev/null || true; \
                      export GRADLE_USER_HOME=/root/.gradle; \
                      if [ -x ./gradlew ]; then ./gradlew tasks --all --console=plain; \
                      elif command -v gradle >/dev/null 2>&1; then gradle tasks --all --console=plain; \
                      else echo 'Gradle not found'; exit 127; fi";
        let launch = self
            .linux
            .build_exec_spec(&binds, GUEST_PROJECT_DIR, &["/bin/bash", "-c", script], fast_proot)?;
        let output = Command::new(&launch.executable)
            .args(&launch.args)
            .envs(launch.env)
            .current_dir(&launch.cwd)
            .output()
            .map_err(|e| format!("Failed launching gradle tasks: {}", e))?;

        let text = format!(
            "{}\n{}",
            String::from_utf8_lossy(&output.stdout),
            String::from_utf8_lossy(&output.stderr)
        );
        let mut group = String::new();
        let mut tasks = Vec::new();
        for line in text.lines() {
            if let Some(t) = parse_gradle_task_line(line, &mut group) {
                tasks.push(t);
            }
        }
        let mut s = self.state.lock().unwrap_or_else(|e| e.into_inner());
        s.tasks_loading = false;
        if output.status.success() {
            s.all_tasks = tasks.clone();
            Ok(tasks)
        } else {
            let err = "Could not load Gradle tasks. Make sure JDK and Gradle are installed in Setup.";
            s.tasks_error = Some(err.into());
            Err(err.into())
        }
    }

    fn append_raw(&self, chunk: &str) {
        let mut s = self.state.lock().unwrap_or_else(|e| e.into_inner());
        s.raw_output.push_str(chunk);
        if s.raw_output.len() > MAX_RAW_OUTPUT_BYTES {
            let drop_bytes = s.raw_output.len() - MAX_RAW_OUTPUT_BYTES;
            let mut idx = drop_bytes;
            while idx < s.raw_output.len() && !s.raw_output.is_char_boundary(idx) {
                idx += 1;
            }
            s.raw_output.drain(..idx);
        }
    }

    fn process_build_line(
        &self,
        line: &str,
        host_project_root: &str,
        started: Instant,
        active_stage_idx: &mut usize,
        stage_started: &mut Instant,
        seen_problems: &mut HashSet<(String, u32, u32, String)>,
    ) {
        let mut s = self.state.lock().unwrap_or_else(|e| e.into_inner());
        s.elapsed_ms = started.elapsed().as_millis() as u64;

        let trimmed = line.trim();
        if let Some(rest) = trimmed.strip_prefix("> Task ") {
            let mut parts = rest.split_whitespace();
            if let Some(task_name) = parts.next() {
                let tag = parts.next().unwrap_or("");
                let idx = classify_stage_index(task_name);
                if idx != *active_stage_idx {
                    let delta = stage_started.elapsed().as_millis() as u64;
                    if let Some(prev) = s.stages.get_mut(*active_stage_idx) {
                        prev.elapsed_ms = prev.elapsed_ms.saturating_add(delta);
                        if prev.status == "running" {
                            prev.status = "done".into();
                        }
                    }
                    *active_stage_idx = idx;
                    *stage_started = Instant::now();
                }
                let (delta_up_to_date, delta_cached, delta_ran) = match tag {
                    "UP-TO-DATE" => (1u32, 0u32, 0u32),
                    "FROM-CACHE" => (0u32, 1u32, 0u32),
                    "NO-SOURCE" | "SKIPPED" => (0u32, 0u32, 0u32),
                    _ => (0u32, 0u32, 1u32),
                };
                let mut status_msg = None;
                if let Some(stage) = s.stages.get_mut(idx) {
                    if tag.contains("FAILED") {
                        stage.status = "failed".into();
                    } else if stage.status != "failed" {
                        stage.status = "running".into();
                    }
                    stage.tasks_up_to_date += delta_up_to_date;
                    stage.tasks_cached += delta_cached;
                    stage.tasks_ran += delta_ran;
                    status_msg = Some(format!("{} — {}", stage.label, task_name));
                }
                s.up_to_date_total += delta_up_to_date;
                s.cached_total += delta_cached;
                s.ran_total += delta_ran;
                if let Some(msg) = status_msg {
                    s.status_message = msg;
                }
            }
        }

        if let Some(problem) = parse_problem_line(line, host_project_root) {
            if s.problems.len() < MAX_PROBLEMS {
                let key = (
                    problem.file.clone(),
                    problem.line,
                    problem.col,
                    problem.message.clone(),
                );
                if seen_problems.insert(key) {
                    s.problems.push(problem);
                }
            }
        }
    }

    fn finish_fail(
        &self,
        started: Instant,
        error: &str,
        hint: &str,
        code: Option<i32>,
    ) -> BuildStateSnapshot {
        let elapsed_ms = started.elapsed().as_millis() as u64;
        let mut s = self.state.lock().unwrap_or_else(|e| e.into_inner());
        for st in &mut s.stages {
            if st.status == "running" {
                st.status = "failed".into();
            }
        }
        s.busy = false;
        s.done = true;
        s.ok = false;
        s.exit_code = code;
        s.elapsed_ms = elapsed_ms;
        s.status_message = error.to_string();
        s.error = Some(error.to_string());
        s.recovery_hint = Some(hint.to_string());
        self.diagnostics
            .record(Severity::Error, "build", error, Some(hint));
        s.clone()
    }
}

fn level_rank(level: &str) -> u8 {
    match level {
        "V" => 0,
        "D" => 1,
        "I" => 2,
        "W" => 3,
        "E" => 4,
        "F" => 5,
        _ => 2,
    }
}

struct BusyGuard(Arc<AtomicBool>);
impl Drop for BusyGuard {
    fn drop(&mut self) {
        self.0.store(false, Ordering::SeqCst);
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::io::Write;
    use zip::write::SimpleFileOptions;
    use zip::ZipWriter;

    #[test]
    fn validates_gradle_commands_and_blocks_shell_injection() {
        let ok = validate_gradle_command(":app:assembleDebug --stacktrace -x lint -Pfoo=bar").unwrap();
        assert_eq!(ok, vec![":app:assembleDebug", "--stacktrace", "-x", "lint", "-Pfoo=bar"]);

        for bad in [
            "",
            "assembleDebug; rm -rf /",
            "assembleDebug && whoami",
            "assembleDebug | cat",
            "$(id)",
            "`whoami`",
            "assembleDebug > /tmp/x",
            "assembleDebug 'quoted'",
            "assembleDebug\nwhoami",
            "--init-script /tmp/evil.gradle",
            "--project-dir /etc",
        ] {
            assert!(validate_gradle_command(bad).is_err(), "expected error for: {}", bad);
        }
    }

    #[test]
    fn classifies_six_gradle_stages() {
        assert_eq!(classify_stage_index(":app:preDebugBuild"), 0);
        assert_eq!(classify_stage_index(":app:processDebugResources"), 1);
        assert_eq!(classify_stage_index(":app:compileDebugKotlin"), 2);
        assert_eq!(classify_stage_index(":app:dexBuilderDebug"), 3);
        assert_eq!(classify_stage_index(":app:packageDebug"), 4);
        assert_eq!(classify_stage_index(":app:validateSigningDebug"), 5);
    }

    #[test]
    fn parses_compiler_and_aapt2_problems_and_remaps_paths() {
        let host = "/data/user/0/com.sora.ide/files/projects/demo";
        let kt = parse_problem_line(
            "e: file:///root/project/app/src/main/java/com/example/Main.kt:18:7 Unresolved reference: foo",
            host,
        )
        .unwrap();
        assert_eq!(kt.severity, "error");
        assert_eq!(kt.file, format!("{}/app/src/main/java/com/example/Main.kt", host));
        assert_eq!(kt.line, 18);
        assert_eq!(kt.col, 7);
        assert_eq!(kt.source, "kotlin");

        let java = parse_problem_line(
            "/root/project/app/src/main/java/Main.java:12: error: ';' expected",
            host,
        )
        .unwrap();
        assert_eq!(java.source, "java");
        assert_eq!(java.line, 12);

        let xml = parse_problem_line(
            "ERROR: /root/project/app/src/main/res/layout/activity_main.xml:9: AAPT: error: resource not found",
            host,
        )
        .unwrap();
        assert_eq!(xml.source, "aapt2");
        assert_eq!(xml.line, 9);
    }

    #[test]
    fn inspects_apk_signatures_and_sha256() {
        let tmp = std::env::temp_dir().join(format!("sora_apk_test_{}.apk", std::process::id()));
        let f = File::create(&tmp).unwrap();
        let mut z = ZipWriter::new(f);
        z.start_file("META-INF/CERT.RSA", SimpleFileOptions::default()).unwrap();
        z.write_all(b"sig-bytes").unwrap();
        z.finish().unwrap();

        let mut f2 = fs::OpenOptions::new().append(true).open(&tmp).unwrap();
        f2.write_all(b"APK Sig Block 42").unwrap();
        drop(f2);

        let art = inspect_artifact(&tmp, 1234).unwrap();
        assert_eq!(art.kind, "apk");
        assert_eq!(art.build_time_ms, 1234);
        assert_eq!(art.sha256.len(), 64);
        assert!(art.signatures.contains(&"v1 (JAR)".to_string()));
        assert!(art.signatures.contains(&"v2/v3".to_string()));
        let _ = fs::remove_file(&tmp);
    }

    #[test]
    fn parses_gradle_tasks_all_output() {
        let sample = "\
Build tasks
-----------
assembleDebug - Assembles main output for variant debug
clean - Deletes the build directory.
";
        let mut grp = String::new();
        let mut found = Vec::new();
        for l in sample.lines() {
            if let Some(t) = parse_gradle_task_line(l, &mut grp) {
                found.push(t);
            }
        }
        assert_eq!(found.len(), 2);
        assert_eq!(found[0].name, "assembleDebug");
        assert_eq!(found[0].group, "Build");
    }
}
