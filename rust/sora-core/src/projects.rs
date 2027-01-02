use crate::diagnostics::{redact_secrets, DiagnosticsLog, Severity};
use crate::extract::safe_extract_path;
use crate::fs_ops::copy_recursive;
use crate::linux::{remove_dir_no_follow, LinuxEngine};
use crate::templates::{generate_template_files, TemplateRequest};
use serde::{Deserialize, Serialize};
use std::fs::{self, File};
use std::io::{self, BufRead, BufReader, Read};
use std::path::{Path, PathBuf};
use std::process::{Command, Stdio};
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{Arc, Mutex};
use std::time::{SystemTime, UNIX_EPOCH};
use zip::write::SimpleFileOptions;
use zip::{ZipArchive, ZipWriter};

const MAX_IMPORT_ZIP_BYTES: u64 = 200 * 1024 * 1024;
const MAX_IMPORT_UNCOMPRESSED_BYTES: u64 = 512 * 1024 * 1024;
const MAX_IMPORT_ENTRIES: usize = 15_000;
const MAX_IMPORT_RATIO: u64 = 100;

const JAVA_KEYWORDS: &[&str] = &[
    "abstract", "assert", "boolean", "break", "byte", "case", "catch", "char", "class",
    "const", "continue", "default", "do", "double", "else", "enum", "extends", "final",
    "finally", "float", "for", "goto", "if", "implements", "import", "instanceof", "int",
    "interface", "long", "native", "new", "package", "private", "protected", "public",
    "return", "short", "static", "strictfp", "super", "switch", "synchronized", "this",
    "throw", "throws", "transient", "try", "void", "volatile", "while", "true", "false",
    "null", "_",
];

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ProjectRecord {
    pub id: String,
    pub name: String,
    pub package_name: String,
    pub path: String,
    pub template_id: String,
    pub language: String, // "kotlin", "java", "other"
    pub build_script: String, // "kts", "groovy"
    pub min_sdk: u32,
    pub target_sdk: u32,
    pub created_at_ms: u64,
    pub last_opened_ms: u64,
    pub open_tabs: Vec<String>,
    pub active_tab: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize, Default)]
pub struct CloneStateSnapshot {
    pub busy: bool,
    pub done: bool,
    pub ok: bool,
    pub url: String,
    pub output: String,
    pub error: Option<String>,
    pub project: Option<ProjectRecord>,
}

pub fn now_ms() -> u64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_millis() as u64)
        .unwrap_or(0)
}

pub fn validate_app_name(name: &str) -> Result<String, String> {
    let trimmed = name.trim();
    if trimmed.is_empty() {
        return Err("Application name cannot be empty.".into());
    }
    if trimmed.chars().count() > 40 {
        return Err("Application name must be 40 characters or fewer.".into());
    }
    if !trimmed
        .chars()
        .all(|c| c.is_ascii_alphanumeric() || matches!(c, ' ' | '-' | '_'))
    {
        return Err("Application name may only use letters, digits, spaces, dashes, and underscores.".into());
    }
    Ok(trimmed.to_string())
}

pub fn validate_package_name(pkg: &str) -> Result<String, String> {
    let trimmed = pkg.trim();
    let parts: Vec<&str> = trimmed.split('.').collect();
    if parts.len() < 2 {
        return Err("Package name needs at least two dot-separated segments (e.g. com.example.app).".into());
    }
    for part in parts {
        if part.is_empty() {
            return Err("Package name cannot have empty segments.".into());
        }
        let mut chars = part.chars();
        let first = chars.next().unwrap();
        if !(first.is_ascii_alphabetic() || first == '_') {
            return Err(format!("Segment '{}' must start with a letter or underscore.", part));
        }
        if !chars.all(|c| c.is_ascii_alphanumeric() || c == '_') {
            return Err(format!("Segment '{}' contains invalid characters.", part));
        }
        if JAVA_KEYWORDS.contains(&part) {
            return Err(format!("Segment '{}' is a reserved Java keyword.", part));
        }
    }
    Ok(trimmed.to_string())
}

pub fn validate_git_url(url: &str) -> Result<String, String> {
    let t = url.trim();
    if t.is_empty() {
        return Err("Repository URL cannot be empty.".into());
    }
    if t.starts_with('-') {
        return Err("Repository URL cannot start with '-'.".into());
    }
    if t.chars().any(|c| c.is_whitespace() || matches!(c, ';' | '|' | '`' | '$' | '&' | '<' | '>' | '\0')) {
        return Err("Repository URL contains disallowed shell characters.".into());
    }
    let valid_scheme = t.starts_with("https://")
        || t.starts_with("http://")
        || t.starts_with("ssh://")
        || t.starts_with("git://")
        || (t.contains('@') && t.contains(':') && !t.contains("://"));
    if !valid_scheme {
        return Err("Enter a valid https://, ssh://, or git@host:owner/repo.git URL.".into());
    }
    Ok(t.to_string())
}

fn slug_id(name: &str) -> String {
    let base: String = name
        .to_ascii_lowercase()
        .chars()
        .map(|c| if c.is_ascii_alphanumeric() { c } else { '-' })
        .collect::<String>()
        .split('-')
        .filter(|s| !s.is_empty())
        .collect::<Vec<_>>()
        .join("-");
    let stem = if base.is_empty() { "project" } else { &base };
    format!("{}-{}", stem, now_ms() % 1_000_000)
}

pub struct ProjectManager {
    files_dir: PathBuf,
    cache_dir: PathBuf,
    linux: Arc<LinuxEngine>,
    diagnostics: Arc<DiagnosticsLog>,
    projects: Mutex<Vec<ProjectRecord>>,
    clone_state: Mutex<CloneStateSnapshot>,
    clone_cancel: Arc<AtomicBool>,
}

impl ProjectManager {
    pub fn new(
        files_dir: PathBuf,
        cache_dir: PathBuf,
        linux: Arc<LinuxEngine>,
        diagnostics: Arc<DiagnosticsLog>,
    ) -> Self {
        let projects = load_index(&files_dir);
        Self {
            files_dir,
            cache_dir,
            linux,
            diagnostics,
            projects: Mutex::new(projects),
            clone_state: Mutex::new(CloneStateSnapshot::default()),
            clone_cancel: Arc::new(AtomicBool::new(false)),
        }
    }

    pub fn workspace_root(&self) -> PathBuf {
        let dir = self.files_dir.join("projects");
        let _ = fs::create_dir_all(&dir);
        dir
    }

    fn index_path(files_dir: &Path) -> PathBuf {
        files_dir.join("projects").join("index.json")
    }

    fn save_index(&self, list: &[ProjectRecord]) {
        let path = Self::index_path(&self.files_dir);
        if let Some(parent) = path.parent() {
            let _ = fs::create_dir_all(parent);
        }
        if let Ok(json) = serde_json::to_string_pretty(list) {
            let _ = fs::write(path, json);
        }
    }

    pub fn list(&self, search: &str, filter: &str, sort: &str) -> Vec<ProjectRecord> {
        let q = search.trim().to_ascii_lowercase();
        let f = filter.trim().to_ascii_lowercase();
        let mut items: Vec<ProjectRecord> = self
            .projects
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .iter()
            .filter(|p| Path::new(&p.path).exists())
            .filter(|p| match f.as_str() {
                "kotlin" => p.language == "kotlin",
                "java" => p.language == "java",
                "other" => p.language != "kotlin" && p.language != "java",
                _ => true,
            })
            .filter(|p| {
                q.is_empty()
                    || p.name.to_ascii_lowercase().contains(&q)
                    || p.package_name.to_ascii_lowercase().contains(&q)
            })
            .cloned()
            .collect();
        if sort.eq_ignore_ascii_case("name") {
            items.sort_by(|a, b| a.name.to_ascii_lowercase().cmp(&b.name.to_ascii_lowercase()));
        } else {
            items.sort_by(|a, b| b.last_opened_ms.cmp(&a.last_opened_ms));
        }
        items
    }

    pub fn create_from_template(&self, req: TemplateRequest) -> Result<ProjectRecord, String> {
        let app_name = validate_app_name(&req.app_name)?;
        let pkg = validate_package_name(&req.package_name)?;
        let lang = if req.template_id == "compose" {
            "kotlin".to_string()
        } else if req.language.eq_ignore_ascii_case("java") {
            "java".to_string()
        } else {
            "kotlin".to_string()
        };
        let min_sdk = if req.template_id == "game_activity" {
            if req.min_sdk < 30 {
                return Err("Game Activity template requires minimum SDK 30 or higher.".into());
            }
            req.min_sdk
        } else {
            req.min_sdk.clamp(21, 36)
        };
        let target_sdk = req.target_sdk.clamp(min_sdk, 36);
        let build_script = if req.build_script.eq_ignore_ascii_case("groovy") {
            "groovy".to_string()
        } else {
            "kts".to_string()
        };

        let id = slug_id(&app_name);
        let project_dir = self.workspace_root().join(&id);
        fs::create_dir_all(&project_dir).map_err(|e| format!("Failed creating project dir: {}", e))?;

        let validated = TemplateRequest {
            app_name: app_name.clone(),
            package_name: pkg.clone(),
            template_id: req.template_id.clone(),
            language: lang.clone(),
            min_sdk,
            target_sdk,
            build_script: build_script.clone(),
        };

        let files = generate_template_files(&validated)?;
        for (rel, content) in files {
            let target = safe_extract_path(&project_dir, Path::new(&rel)).map_err(|e| e.to_string())?;
            if let Some(parent) = target.parent() {
                fs::create_dir_all(parent).map_err(|e| e.to_string())?;
            }
            fs::write(&target, content).map_err(|e| format!("Failed writing {}: {}", rel, e))?;
        }

        let ts = now_ms();
        let default_tab = pick_default_tab(&project_dir);
        let rec = ProjectRecord {
            id,
            name: app_name,
            package_name: pkg,
            path: project_dir.display().to_string(),
            template_id: req.template_id,
            language: lang,
            build_script,
            min_sdk,
            target_sdk,
            created_at_ms: ts,
            last_opened_ms: ts,
            open_tabs: default_tab.clone().into_iter().collect(),
            active_tab: default_tab,
        };

        let mut g = self.projects.lock().unwrap_or_else(|e| e.into_inner());
        g.push(rec.clone());
        self.save_index(&g);
        self.diagnostics.record(
            Severity::Info,
            "projects",
            format!("Created project '{}' ({}, {})", rec.name, rec.template_id, rec.language),
            None,
        );
        Ok(rec)
    }

    pub fn mark_opened(&self, project_id: &str) -> Result<ProjectRecord, String> {
        let mut g = self.projects.lock().unwrap_or_else(|e| e.into_inner());
        let p = g
            .iter_mut()
            .find(|p| p.id == project_id)
            .ok_or_else(|| "Project not found.".to_string())?;
        p.last_opened_ms = now_ms();
        let cloned = p.clone();
        self.save_index(&g);
        Ok(cloned)
    }

    pub fn set_open_tabs(&self, project_id: &str, tabs: Vec<String>, active: Option<String>) -> Result<ProjectRecord, String> {
        let mut g = self.projects.lock().unwrap_or_else(|e| e.into_inner());
        let p = g
            .iter_mut()
            .find(|p| p.id == project_id)
            .ok_or_else(|| "Project not found.".to_string())?;
        p.open_tabs = tabs;
        p.active_tab = active;
        let cloned = p.clone();
        self.save_index(&g);
        Ok(cloned)
    }

    /// Renames only the project's display name (leaves package, folders, and ID untouched).
    pub fn rename_display(&self, project_id: &str, new_name: &str) -> Result<ProjectRecord, String> {
        let valid = validate_app_name(new_name)?;
        let mut g = self.projects.lock().unwrap_or_else(|e| e.into_inner());
        let p = g
            .iter_mut()
            .find(|p| p.id == project_id)
            .ok_or_else(|| "Project not found.".to_string())?;
        p.name = valid.clone();
        let strings_xml = Path::new(&p.path).join("app/src/main/res/values/strings.xml");
        if strings_xml.is_file() {
            if let Ok(raw) = fs::read_to_string(&strings_xml) {
                if let Some(updated) = replace_xml_string_value(&raw, "app_name", &valid) {
                    let _ = fs::write(&strings_xml, updated);
                }
            }
        }
        let cloned = p.clone();
        self.save_index(&g);
        Ok(cloned)
    }

    /// Changes a project's package name atomically (all-or-nothing with full directory rollback).
    pub fn change_package_name(&self, project_id: &str, new_pkg_raw: &str) -> Result<ProjectRecord, String> {
        let new_pkg = validate_package_name(new_pkg_raw)?;
        let (root_path, old_pkg) = {
            let g = self.projects.lock().unwrap_or_else(|e| e.into_inner());
            let p = g
                .iter()
                .find(|p| p.id == project_id)
                .ok_or_else(|| "Project not found.".to_string())?;
            (PathBuf::from(&p.path), p.package_name.clone())
        };
        if old_pkg == new_pkg {
            return self.mark_opened(project_id);
        }
        if !root_path.is_dir() {
            return Err("Project folder no longer exists.".into());
        }

        // Snapshot backup for guaranteed rollback
        let backup = self.cache_dir.join(format!("pkg-backup-{}-{}", project_id, now_ms()));
        copy_recursive(&root_path, &backup)
            .map_err(|e| format!("Failed creating rollback snapshot: {}", e))?;

        let apply_result = apply_package_rename(&root_path, &old_pkg, &new_pkg);
        if let Err(err) = apply_result {
            let _ = remove_dir_no_follow(&root_path);
            let _ = copy_recursive(&backup, &root_path);
            let _ = remove_dir_no_follow(&backup);
            self.diagnostics.record(
                Severity::Error,
                "projects.rename_pkg",
                format!("Rolled back package rename ({} -> {}): {}", old_pkg, new_pkg, err),
                Some("No files were left half-changed."),
            );
            return Err(format!("Package rename failed and was rolled back: {}", err));
        }
        let _ = remove_dir_no_follow(&backup);

        let mut g = self.projects.lock().unwrap_or_else(|e| e.into_inner());
        let p = g
            .iter_mut()
            .find(|p| p.id == project_id)
            .ok_or_else(|| "Project disappeared during rename.".to_string())?;
        let old_seg = old_pkg.replace('.', "/");
        let new_seg = new_pkg.replace('.', "/");
        p.package_name = new_pkg.clone();
        p.open_tabs = p.open_tabs.iter().map(|t| t.replace(&old_seg, &new_seg)).collect();
        p.active_tab = p.active_tab.as_ref().map(|t| t.replace(&old_seg, &new_seg));
        let cloned = p.clone();
        self.save_index(&g);
        self.diagnostics.record(
            Severity::Info,
            "projects.rename_pkg",
            format!("Changed package {} -> {}", old_pkg, new_pkg),
            None,
        );
        Ok(cloned)
    }

    pub fn delete(&self, project_id: &str) -> Result<(), String> {
        let mut g = self.projects.lock().unwrap_or_else(|e| e.into_inner());
        let idx = g
            .iter()
            .position(|p| p.id == project_id)
            .ok_or_else(|| "Project not found.".to_string())?;
        let removed = g.remove(idx);
        let path = PathBuf::from(&removed.path);
        // Only remove folders inside app workspace to avoid deleting external phone folders unexpectedly
        if path.starts_with(self.workspace_root()) {
            let _ = remove_dir_no_follow(&path);
        }
        self.save_index(&g);
        self.diagnostics.record(
            Severity::Info,
            "projects",
            format!("Deleted project '{}'", removed.name),
            None,
        );
        Ok(())
    }

    pub fn export_zip(&self, project_id: &str) -> Result<String, String> {
        let rec = {
            let g = self.projects.lock().unwrap_or_else(|e| e.into_inner());
            g.iter()
                .find(|p| p.id == project_id)
                .cloned()
                .ok_or_else(|| "Project not found.".to_string())?
        };
        let root = PathBuf::from(&rec.path);
        let out_dir = self.cache_dir.join("exports");
        fs::create_dir_all(&out_dir).map_err(|e| e.to_string())?;
        let safe_name: String = rec
            .name
            .chars()
            .map(|c| if c.is_ascii_alphanumeric() || c == '-' || c == '_' { c } else { '_' })
            .collect();
        let zip_path = out_dir.join(format!("{}.zip", safe_name));
        let file = File::create(&zip_path).map_err(|e| e.to_string())?;
        let mut zip = ZipWriter::new(file);
        write_dir_to_zip(&root, &root, &mut zip).map_err(|e| e.to_string())?;
        zip.finish().map_err(|e| e.to_string())?;
        Ok(zip_path.display().to_string())
    }

    /// Safely imports a project zip archive, rejecting zip-slip paths, symlinks, zip bombs,
    /// and oversized archives.
    pub fn import_zip(&self, zip_path_str: &str) -> Result<ProjectRecord, String> {
        let zip_path = PathBuf::from(zip_path_str);
        let meta = fs::metadata(&zip_path).map_err(|e| format!("Cannot read zip file: {}", e))?;
        if meta.len() > MAX_IMPORT_ZIP_BYTES {
            return Err("Archive is too large (maximum 200 MB compressed).".into());
        }
        let file = File::open(&zip_path).map_err(|e| format!("Cannot open zip file: {}", e))?;
        let mut archive = ZipArchive::new(file).map_err(|e| format!("Invalid zip archive: {}", e))?;
        if archive.len() > MAX_IMPORT_ENTRIES {
            return Err(format!(
                "Archive has too many entries ({}, max {}).",
                archive.len(),
                MAX_IMPORT_ENTRIES
            ));
        }

        // Pre-validate every entry before writing a single byte to disk
        let mut total_uncompressed: u64 = 0;
        let staging = self.cache_dir.join(format!("import-stage-{}", now_ms()));
        for i in 0..archive.len() {
            let entry = archive.by_index(i).map_err(|e| e.to_string())?;
            if entry.enclosed_name().is_none() {
                return Err(format!("Unsafe path rejected inside zip: {}", entry.name()));
            }
            let uncomp = entry.size();
            let comp = entry.compressed_size().max(1);
            if uncomp > 10 * 1024 * 1024 && uncomp / comp > MAX_IMPORT_RATIO {
                return Err(format!("Suspicious compression ratio rejected in {}", entry.name()));
            }
            total_uncompressed = total_uncompressed.saturating_add(uncomp);
            if total_uncompressed > MAX_IMPORT_UNCOMPRESSED_BYTES {
                return Err("Archive expands beyond the 512 MB safety limit.".into());
            }
            #[cfg(unix)]
            if entry
                .unix_mode()
                .map(|m| (m & 0o170000) == 0o120000)
                .unwrap_or(false)
            {
                return Err(format!("Symlink entries are rejected in imported zip: {}", entry.name()));
            }
        }

        fs::create_dir_all(&staging).map_err(|e| e.to_string())?;
        let mut written: u64 = 0;
        for i in 0..archive.len() {
            let mut entry = archive.by_index(i).map_err(|e| e.to_string())?;
            let rel = entry.enclosed_name().unwrap().to_path_buf();
            let dest = safe_extract_path(&staging, &rel).map_err(|e| e.to_string())?;
            if entry.is_dir() {
                fs::create_dir_all(&dest).map_err(|e| e.to_string())?;
            } else {
                if let Some(parent) = dest.parent() {
                    fs::create_dir_all(parent).map_err(|e| e.to_string())?;
                }
                let mut out = File::create(&dest).map_err(|e| e.to_string())?;
                let mut limited = entry.by_ref().take(MAX_IMPORT_UNCOMPRESSED_BYTES - written + 1);
                let n = io::copy(&mut limited, &mut out).map_err(|e| e.to_string())?;
                written = written.saturating_add(n);
                if written > MAX_IMPORT_UNCOMPRESSED_BYTES {
                    let _ = remove_dir_no_follow(&staging);
                    return Err("Archive exceeded 512 MB uncompressed limit during extraction.".into());
                }
            }
        }

        let detected_root = crate::extract::single_top_subdir(&staging).unwrap_or_else(|| staging.clone());
        let id = slug_id(
            detected_root
                .file_name()
                .and_then(|s| s.to_str())
                .unwrap_or("imported"),
        );
        let final_dir = self.workspace_root().join(&id);
        let copy_res = copy_recursive(&detected_root, &final_dir);
        let _ = remove_dir_no_follow(&staging);
        copy_res.map_err(|e| format!("Failed finalizing import: {}", e))?;

        self.register_folder(&final_dir.display().to_string())
    }

    /// Registers an existing folder (external phone storage or workspace) as a project.
    pub fn register_folder(&self, folder_path: &str) -> Result<ProjectRecord, String> {
        let dir = PathBuf::from(folder_path);
        if !dir.is_dir() {
            return Err("Selected folder does not exist.".into());
        }
        let meta = inspect_project_dir(&dir);
        let mut g = self.projects.lock().unwrap_or_else(|e| e.into_inner());
        if let Some(existing) = g.iter_mut().find(|p| p.path == dir.display().to_string()) {
            existing.last_opened_ms = now_ms();
            let cloned = existing.clone();
            self.save_index(&g);
            return Ok(cloned);
        }
        let ts = now_ms();
        let default_tab = pick_default_tab(&dir);
        let rec = ProjectRecord {
            id: slug_id(&meta.name),
            name: meta.name,
            package_name: meta.package_name,
            path: dir.display().to_string(),
            template_id: "imported".into(),
            language: meta.language,
            build_script: meta.build_script,
            min_sdk: 26,
            target_sdk: 36,
            created_at_ms: ts,
            last_opened_ms: ts,
            open_tabs: default_tab.clone().into_iter().collect(),
            active_tab: default_tab,
        };
        g.push(rec.clone());
        self.save_index(&g);
        Ok(rec)
    }

    pub fn clone_snapshot(&self) -> CloneStateSnapshot {
        self.clone_state.lock().unwrap_or_else(|e| e.into_inner()).clone()
    }

    pub fn stop_clone(&self) {
        self.clone_cancel.store(true, Ordering::SeqCst);
    }

    pub fn clone_repository(&self, url_raw: &str, fast_proot: bool) -> CloneStateSnapshot {
        let valid_url = match validate_git_url(url_raw) {
            Ok(u) => u,
            Err(e) => {
                let snap = CloneStateSnapshot {
                    done: true,
                    ok: false,
                    url: redact_secrets(url_raw),
                    error: Some(e),
                    ..Default::default()
                };
                *self.clone_state.lock().unwrap_or_else(|e| e.into_inner()) = snap.clone();
                return snap;
            }
        };

        self.clone_cancel.store(false, Ordering::SeqCst);
        let safe_url = redact_secrets(&valid_url);
        let repo_name = valid_url
            .rsplit('/')
            .next()
            .unwrap_or("repo")
            .trim_end_matches(".git");
        let dest = self.workspace_root().join(slug_id(repo_name));

        *self.clone_state.lock().unwrap_or_else(|e| e.into_inner()) = CloneStateSnapshot {
            busy: true,
            url: safe_url.clone(),
            output: format!("Cloning {}…\n", safe_url),
            ..Default::default()
        };

        if !self.linux.is_ready() {
            let err = "Ubuntu 24.04 is not installed yet. Install Linux first to use git clone.".to_string();
            let snap = CloneStateSnapshot {
                done: true,
                ok: false,
                url: safe_url,
                error: Some(err),
                ..Default::default()
            };
            *self.clone_state.lock().unwrap_or_else(|e| e.into_inner()) = snap.clone();
            return snap;
        }

        let cmd_str = format!(
            "if ! command -v git >/dev/null 2>&1; then echo 'SORA_MISSING_GIT'; exit 43; fi; git clone --progress '{}' '{}'",
            valid_url.replace('\'', "'\\''"),
            dest.display().to_string().replace('\'', "'\\''"),
        );
        let mut launch = match self.linux.build_shell_spec(&["/bin/bash", "-c", &cmd_str], fast_proot) {
            Ok(s) => s,
            Err(e) => {
                let snap = CloneStateSnapshot {
                    done: true,
                    ok: false,
                    url: safe_url,
                    error: Some(e),
                    ..Default::default()
                };
                *self.clone_state.lock().unwrap_or_else(|e| e.into_inner()) = snap.clone();
                return snap;
            }
        };
        let ws = self.workspace_root();
        launch.args.insert(4, "-b".into());
        launch.args.insert(5, format!("{}:{}", ws.display(), ws.display()));

        let mut cmd = Command::new(&launch.executable);
        cmd.args(&launch.args).envs(launch.env).stdout(Stdio::piped()).stderr(Stdio::piped());

        let mut child = match cmd.spawn() {
            Ok(c) => c,
            Err(e) => {
                let snap = CloneStateSnapshot {
                    done: true,
                    ok: false,
                    url: safe_url,
                    error: Some(format!("Failed starting git clone: {}", e)),
                    ..Default::default()
                };
                *self.clone_state.lock().unwrap_or_else(|e| e.into_inner()) = snap.clone();
                return snap;
            }
        };

        let (tx, rx) = std::sync::mpsc::channel::<String>();
        let h1 = child.stdout.take().map(|o| {
            let tx = tx.clone();
            std::thread::spawn(move || {
                for l in BufReader::new(o).lines().map_while(Result::ok) {
                    let _ = tx.send(l);
                }
            })
        });
        let h2 = child.stderr.take().map(|e| {
            let tx = tx.clone();
            std::thread::spawn(move || {
                for l in BufReader::new(e).lines().map_while(Result::ok) {
                    let _ = tx.send(l);
                }
            })
        });
        drop(tx);

        for line in rx {
            if self.clone_cancel.load(Ordering::Relaxed) {
                let _ = child.kill();
                break;
            }
            let safe_line = redact_secrets(&line);
            let mut g = self.clone_state.lock().unwrap_or_else(|e| e.into_inner());
            g.output.push_str(&safe_line);
            g.output.push('\n');
        }
        if let Some(h) = h1 { let _ = h.join(); }
        if let Some(h) = h2 { let _ = h.join(); }
        let code = child.wait().ok().and_then(|s| s.code()).unwrap_or(-1);

        if self.clone_cancel.load(Ordering::Relaxed) {
            let _ = remove_dir_no_follow(&dest);
            let snap = CloneStateSnapshot {
                done: true,
                ok: false,
                url: safe_url,
                error: Some("Clone cancelled.".into()),
                output: self.clone_snapshot().output,
                ..Default::default()
            };
            *self.clone_state.lock().unwrap_or_else(|e| e.into_inner()) = snap.clone();
            return snap;
        }
        if code == 43 {
            let snap = CloneStateSnapshot {
                done: true,
                ok: false,
                url: safe_url,
                error: Some("git is not installed in Ubuntu. Open Terminal and run 'Basic tools' first.".into()),
                output: self.clone_snapshot().output,
                ..Default::default()
            };
            *self.clone_state.lock().unwrap_or_else(|e| e.into_inner()) = snap.clone();
            return snap;
        }
        if code != 0 {
            let _ = remove_dir_no_follow(&dest);
            let snap = CloneStateSnapshot {
                done: true,
                ok: false,
                url: safe_url,
                error: Some(format!("git clone failed (exit {}). Check URL and network access.", code)),
                output: self.clone_snapshot().output,
                ..Default::default()
            };
            *self.clone_state.lock().unwrap_or_else(|e| e.into_inner()) = snap.clone();
            return snap;
        }

        let reg = self.register_folder(&dest.display().to_string());
        let snap = match reg {
            Ok(proj) => CloneStateSnapshot {
                done: true,
                ok: true,
                url: safe_url,
                output: self.clone_snapshot().output,
                project: Some(proj),
                ..Default::default()
            },
            Err(e) => CloneStateSnapshot {
                done: true,
                ok: false,
                url: safe_url,
                error: Some(e),
                output: self.clone_snapshot().output,
                ..Default::default()
            },
        };
        *self.clone_state.lock().unwrap_or_else(|e| e.into_inner()) = snap.clone();
        snap
    }
}

fn load_index(files_dir: &Path) -> Vec<ProjectRecord> {
    fs::read_to_string(ProjectManager::index_path(files_dir))
        .ok()
        .and_then(|s| serde_json::from_str::<Vec<ProjectRecord>>(&s).ok())
        .unwrap_or_default()
}

struct DetectedMeta {
    name: String,
    package_name: String,
    language: String,
    build_script: String,
}

fn inspect_project_dir(dir: &Path) -> DetectedMeta {
    let fallback_name = dir
        .file_name()
        .and_then(|s| s.to_str())
        .unwrap_or("Imported Project")
        .to_string();
    let build_kts = dir.join("app/build.gradle.kts");
    let build_groovy = dir.join("app/build.gradle");
    let (build_script, build_text) = if build_kts.is_file() {
        ("kts".to_string(), fs::read_to_string(&build_kts).unwrap_or_default())
    } else if build_groovy.is_file() {
        ("groovy".to_string(), fs::read_to_string(&build_groovy).unwrap_or_default())
    } else {
        ("kts".to_string(), String::new())
    };
    let pkg = extract_quoted_value(&build_text, "applicationId")
        .or_else(|| extract_quoted_value(&build_text, "namespace"))
        .unwrap_or_else(|| "com.imported.app".to_string());
    let name = fs::read_to_string(dir.join("app/src/main/res/values/strings.xml"))
        .ok()
        .and_then(|s| extract_xml_string(&s, "app_name"))
        .unwrap_or(fallback_name);
    let has_kt = has_extension(dir, "kt");
    let has_java = has_extension(dir, "java");
    let language = if has_kt {
        "kotlin"
    } else if has_java {
        "java"
    } else {
        "other"
    }
    .to_string();
    DetectedMeta {
        name,
        package_name: pkg,
        language,
        build_script,
    }
}

fn extract_quoted_value(text: &str, key: &str) -> Option<String> {
    for line in text.lines() {
        if line.contains(key) {
            if let Some(q1) = line.find(['"', '\'']) {
                let quote = line.as_bytes()[q1] as char;
                if let Some(q2) = line[q1 + 1..].find(quote) {
                    let val = line[q1 + 1..q1 + 1 + q2].trim();
                    if !val.is_empty() {
                        return Some(val.to_string());
                    }
                }
            }
        }
    }
    None
}

fn extract_xml_string(xml: &str, name: &str) -> Option<String> {
    let needle = format!("name=\"{}\">", name);
    let start = xml.find(&needle)? + needle.len();
    let end = xml[start..].find("</string>")?;
    Some(xml[start..start + end].trim().to_string())
}

fn replace_xml_string_value(xml: &str, name: &str, new_val: &str) -> Option<String> {
    let needle = format!("name=\"{}\">", name);
    let start = xml.find(&needle)? + needle.len();
    let end = xml[start..].find("</string>")? + start;
    let escaped = new_val
        .replace('&', "&amp;")
        .replace('<', "&lt;")
        .replace('>', "&gt;");
    Some(format!("{}{}{}", &xml[..start], escaped, &xml[end..]))
}

fn has_extension(dir: &Path, ext: &str) -> bool {
    let Ok(entries) = fs::read_dir(dir) else { return false };
    for e in entries.flatten() {
        let p = e.path();
        let name = e.file_name();
        if matches!(name.to_str(), Some("build") | Some(".gradle") | Some(".git")) {
            continue;
        }
        if p.is_dir() {
            if has_extension(&p, ext) {
                return true;
            }
        } else if p.extension().and_then(|s| s.to_str()) == Some(ext) {
            return true;
        }
    }
    false
}

fn pick_default_tab(dir: &Path) -> Option<String> {
    let candidates = [
        "app/src/main/java",
        "app/src/main/kotlin",
        "app/src/main/AndroidManifest.xml",
        "README.md",
    ];
    for c in candidates {
        let p = dir.join(c);
        if p.is_file() {
            return Some(p.display().to_string());
        }
        if p.is_dir() {
            if let Some(found) = find_first_source(&p) {
                return Some(found.display().to_string());
            }
        }
    }
    None
}

fn find_first_source(dir: &Path) -> Option<PathBuf> {
    let mut entries: Vec<_> = fs::read_dir(dir).ok()?.flatten().collect();
    entries.sort_by_key(|e| e.file_name());
    for e in entries {
        let p = e.path();
        if p.is_file() && matches!(p.extension().and_then(|s| s.to_str()), Some("kt") | Some("java")) {
            return Some(p);
        }
        if p.is_dir() {
            if let Some(hit) = find_first_source(&p) {
                return Some(hit);
            }
        }
    }
    None
}

fn apply_package_rename(root: &Path, old_pkg: &str, new_pkg: &str) -> Result<(), String> {
    let old_rel = PathBuf::from(old_pkg.replace('.', "/"));
    let new_rel = PathBuf::from(new_pkg.replace('.', "/"));
    let old_jni = old_pkg.replace('_', "_1").replace('.', "_");
    let new_jni = new_pkg.replace('_', "_1").replace('.', "_");

    // 1. Move source folders inside src/*/(java|kotlin)/<old_rel>
    let src_dir = root.join("app/src");
    if src_dir.is_dir() {
        for set in fs::read_dir(&src_dir).map_err(|e| e.to_string())?.flatten() {
            for lang_dir_name in ["java", "kotlin"] {
                let lang_root = set.path().join(lang_dir_name);
                let old_dir = lang_root.join(&old_rel);
                if old_dir.is_dir() {
                    let new_dir = lang_root.join(&new_rel);
                    let tmp_dir = root.join(format!(".sora-pkg-move-{}", now_ms()));
                    copy_recursive(&old_dir, &tmp_dir).map_err(|e| e.to_string())?;
                    remove_dir_no_follow(&old_dir).map_err(|e| e.to_string())?;
                    if let Some(parent) = new_dir.parent() {
                        fs::create_dir_all(parent).map_err(|e| e.to_string())?;
                    }
                    copy_recursive(&tmp_dir, &new_dir).map_err(|e| e.to_string())?;
                    let _ = remove_dir_no_follow(&tmp_dir);
                    prune_empty_parents(&old_dir, &lang_root);
                }
            }
        }
    }

    // 2. Rewrite package/import/namespace/applicationId/JNI strings across text files
    rewrite_pkg_in_dir(root, old_pkg, new_pkg, &old_jni, &new_jni)?;
    Ok(())
}

fn prune_empty_parents(start: &Path, stop: &Path) {
    let mut cur = start.parent();
    while let Some(dir) = cur {
        if dir == stop || !dir.starts_with(stop) {
            break;
        }
        let empty = fs::read_dir(dir).map(|mut i| i.next().is_none()).unwrap_or(false);
        if empty {
            let _ = fs::remove_dir(dir);
            cur = dir.parent();
        } else {
            break;
        }
    }
}

fn rewrite_pkg_in_dir(
    dir: &Path,
    old_pkg: &str,
    new_pkg: &str,
    old_jni: &str,
    new_jni: &str,
) -> Result<(), String> {
    for entry in fs::read_dir(dir).map_err(|e| e.to_string())?.flatten() {
        let p = entry.path();
        let name = entry.file_name();
        if matches!(name.to_str(), Some(".git") | Some("build") | Some(".gradle")) {
            continue;
        }
        if p.is_dir() {
            rewrite_pkg_in_dir(&p, old_pkg, new_pkg, old_jni, new_jni)?;
        } else if let Some(ext) = p.extension().and_then(|s| s.to_str()) {
            if matches!(
                ext,
                "kt" | "kts" | "java" | "gradle" | "xml" | "cpp" | "cc" | "c" | "h" | "hpp" | "pro"
            ) {
                if let Ok(raw) = fs::read_to_string(&p) {
                    let mut updated = raw.replace(old_pkg, new_pkg);
                    if matches!(ext, "cpp" | "cc" | "c" | "h" | "hpp") {
                        updated = updated.replace(&format!("Java_{}_", old_jni), &format!("Java_{}_", new_jni));
                    }
                    if updated != raw {
                        fs::write(&p, updated).map_err(|e| format!("Failed updating {}: {}", p.display(), e))?;
                    }
                }
            }
        }
    }
    Ok(())
}

fn write_dir_to_zip(root: &Path, cur: &Path, zip: &mut ZipWriter<File>) -> io::Result<()> {
    for entry in fs::read_dir(cur)? {
        let entry = entry?;
        let p = entry.path();
        let name = entry.file_name();
        if matches!(name.to_str(), Some("build") | Some(".gradle")) {
            continue;
        }
        let meta = fs::symlink_metadata(&p)?;
        if meta.file_type().is_symlink() {
            continue;
        }
        let rel = p.strip_prefix(root).unwrap().to_string_lossy().replace('\\', "/");
        if meta.is_dir() {
            let _ = zip.add_directory(format!("{}/", rel), SimpleFileOptions::default());
            write_dir_to_zip(root, &p, zip)?;
        } else {
            zip.start_file(&rel, SimpleFileOptions::default())?;
            let mut f = File::open(&p)?;
            io::copy(&mut f, zip)?;
        }
    }
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::io::Write;

    #[test]
    fn validates_names_packages_and_git_urls() {
        assert!(validate_app_name("My App_1-2").is_ok());
        assert!(validate_app_name("").is_err());
        assert!(validate_app_name(&"a".repeat(41)).is_err());
        assert!(validate_app_name("Bad/Name").is_err());

        assert!(validate_package_name("com.example.hello_app").is_ok());
        assert!(validate_package_name("onlyone").is_err());
        assert!(validate_package_name("com.class.app").is_err());
        assert!(validate_package_name("com.123.app").is_err());

        assert!(validate_git_url("https://github.com/org/repo.git").is_ok());
        assert!(validate_git_url("git@github.com:org/repo.git").is_ok());
        assert!(validate_git_url("https://example.com/a;rm -rf /").is_err());
        assert!(validate_git_url("--upload-pack=evil").is_err());
    }

    #[test]
    fn creates_renames_package_and_exports_project() {
        let base = std::env::temp_dir().join(format!("sora_proj_test_{}", std::process::id()));
        let _ = fs::remove_dir_all(&base);
        let files = base.join("files");
        let cache = base.join("cache");
        let libs = base.join("libs");
        fs::create_dir_all(&files).unwrap();
        fs::create_dir_all(&cache).unwrap();
        fs::create_dir_all(&libs).unwrap();

        let diag = Arc::new(DiagnosticsLog::new());
        let cap = crate::arch::ArchCapabilities::detect("arm64-v8a", true);
        let linux = Arc::new(LinuxEngine::new(
            crate::linux::LinuxPaths {
                files_dir: files.clone(),
                cache_dir: cache.clone(),
                native_lib_dir: libs,
            },
            cap,
            diag.clone(),
        ));
        let pm = ProjectManager::new(files, cache, linux, diag);

        let p = pm
            .create_from_template(TemplateRequest {
                app_name: "Demo App".into(),
                package_name: "com.old.demo".into(),
                template_id: "empty_views".into(),
                language: "kotlin".into(),
                min_sdk: 26,
                target_sdk: 36,
                build_script: "kts".into(),
            })
            .unwrap();
        assert!(Path::new(&p.path).join("app/src/main/java/com/old/demo/MainActivity.kt").is_file());

        let renamed = pm.change_package_name(&p.id, "org.sora.renamed").unwrap();
        assert_eq!(renamed.package_name, "org.sora.renamed");
        assert!(Path::new(&p.path).join("app/src/main/java/org/sora/renamed/MainActivity.kt").is_file());
        assert!(!Path::new(&p.path).join("app/src/main/java/com/old/demo").exists());
        let gradle_txt = fs::read_to_string(Path::new(&p.path).join("app/build.gradle.kts")).unwrap();
        assert!(gradle_txt.contains("org.sora.renamed"));

        let zip_path = pm.export_zip(&p.id).unwrap();
        assert!(Path::new(&zip_path).is_file());
        let imported = pm.import_zip(&zip_path).unwrap();
        assert_eq!(imported.package_name, "org.sora.renamed");

        let _ = fs::remove_dir_all(&base);
    }

    #[test]
    fn import_zip_rejects_zip_slip() {
        let base = std::env::temp_dir().join(format!("sora_zipslip_proj_{}", std::process::id()));
        let _ = fs::remove_dir_all(&base);
        fs::create_dir_all(&base).unwrap();
        let bad_zip = base.join("evil.zip");
        {
            let f = File::create(&bad_zip).unwrap();
            let mut zw = ZipWriter::new(f);
            zw.start_file("../escape.txt", SimpleFileOptions::default()).unwrap();
            zw.write_all(b"evil").unwrap();
            zw.finish().unwrap();
        }
        let diag = Arc::new(DiagnosticsLog::new());
        let cap = crate::arch::ArchCapabilities::detect("arm64-v8a", true);
        let linux = Arc::new(LinuxEngine::new(
            crate::linux::LinuxPaths {
                files_dir: base.join("files"),
                cache_dir: base.join("cache"),
                native_lib_dir: base.join("libs"),
            },
            cap,
            diag.clone(),
        ));
        let pm = ProjectManager::new(base.join("files"), base.join("cache"), linux, diag);
        assert!(pm.import_zip(&bad_zip.display().to_string()).is_err());
        let _ = fs::remove_dir_all(&base);
    }
}
