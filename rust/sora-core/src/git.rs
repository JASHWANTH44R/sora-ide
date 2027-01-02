use crate::diagnostics::redact_secrets;
use crate::linux::LinuxEngine;
use crate::projects::now_ms;
use serde::{Deserialize, Serialize};
use std::fs;
use std::path::Path;
use std::process::Command;
use std::sync::Arc;

const GUEST_PROJECT_DIR: &str = "/root/project";
const MAX_DIFF_BYTES: usize = 128 * 1024;

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct GitFileChange {
    pub path: String,
    pub status: String, // "M" | "A" | "D" | "R" | "?"
    pub staged: bool,
    pub untracked: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct GitCommitInfo {
    pub hash: String,
    pub short_hash: String,
    pub author: String,
    pub date_rel: String,
    pub message: String,
}

#[derive(Debug, Clone, Serialize, Deserialize, Default)]
pub struct GitStatusReport {
    pub is_repo: bool,
    pub branch: String,
    pub remote_url: String,
    pub author_name: String,
    pub author_email: String,
    pub changes: Vec<GitFileChange>,
    pub branches: Vec<String>,
    pub commits: Vec<GitCommitInfo>,
    pub error: Option<String>,
}

/// Saves a timestamped snapshot inside `<project>/.soraide/history/` before destructive edits
/// (such as Git discard), forming the foundation shared with Phase 7 Local History.
pub fn save_history_snapshot(project_path: &str, rel_path: &str) -> Result<Option<String>, String> {
    let root = Path::new(project_path);
    let target = root.join(rel_path);
    if !target.is_file() {
        return Ok(None);
    }
    let meta = fs::metadata(&target).map_err(|e| e.to_string())?;
    if meta.len() > 2 * 1024 * 1024 {
        return Ok(None);
    }
    let hist_dir = root.join(".soraide").join("history");
    fs::create_dir_all(&hist_dir).map_err(|e| e.to_string())?;
    let safe = rel_path.replace(['/', '\\', ':', ' '], "__");
    let snap_name = format!("{}_{}", now_ms(), safe);
    let dest = hist_dir.join(snap_name);
    fs::copy(&target, &dest).map_err(|e| e.to_string())?;
    ensure_git_exclude_soraide(root);
    Ok(Some(dest.display().to_string()))
}

pub(crate) fn ensure_git_exclude_soraide(root: &Path) {
    let info_dir = root.join(".git").join("info");
    if !info_dir.exists() && !root.join(".git").is_dir() {
        return;
    }
    let _ = fs::create_dir_all(&info_dir);
    let exclude = info_dir.join("exclude");
    let existing = fs::read_to_string(&exclude).unwrap_or_default();
    if !existing.lines().any(|l| l.trim() == ".soraide/" || l.trim() == ".soraide") {
        let sep = if existing.is_empty() || existing.ends_with('\n') { "" } else { "\n" };
        let _ = fs::write(&exclude, format!("{}{}.soraide/\n", existing, sep));
    }
}

pub fn validate_branch_name(name: &str) -> Result<String, String> {
    let t = name.trim();
    if t.is_empty() || t.len() > 80 {
        return Err("Branch name must be 1–80 characters.".into());
    }
    if t.contains("..") || t.starts_with('-') || t.starts_with('/') || t.ends_with('/') {
        return Err("Invalid branch name format.".into());
    }
    if !t
        .chars()
        .all(|c| c.is_ascii_alphanumeric() || matches!(c, '_' | '-' | '/' | '.'))
    {
        return Err("Branch name may only use letters, digits, -, _, ., and /.".into());
    }
    Ok(t.to_string())
}

fn validate_remote_url(url: &str) -> Result<String, String> {
    let t = url.trim();
    if t.is_empty() {
        return Err("Remote URL cannot be empty.".into());
    }
    if t.chars().any(|c| matches!(c, ';' | '|' | '&' | '`' | '$' | '\n' | '\r' | '\0')) {
        return Err("Remote URL contains invalid characters.".into());
    }
    let ok = t.starts_with("https://")
        || t.starts_with("http://")
        || t.starts_with("git@")
        || t.starts_with("ssh://");
    if !ok {
        return Err("Remote URL must start with https://, http://, ssh://, or git@.".into());
    }
    Ok(t.to_string())
}

fn base64_encode(input: &[u8]) -> String {
    const TABLE: &[u8] = b"ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
    let mut out = String::with_capacity((input.len() + 2) / 3 * 4);
    for chunk in input.chunks(3) {
        let b0 = chunk[0] as u32;
        let b1 = if chunk.len() > 1 { chunk[1] as u32 } else { 0 };
        let b2 = if chunk.len() > 2 { chunk[2] as u32 } else { 0 };
        let triple = (b0 << 16) | (b1 << 8) | b2;
        out.push(TABLE[((triple >> 18) & 0x3F) as usize] as char);
        out.push(TABLE[((triple >> 12) & 0x3F) as usize] as char);
        if chunk.len() > 1 {
            out.push(TABLE[((triple >> 6) & 0x3F) as usize] as char);
        } else {
            out.push('=');
        }
        if chunk.len() > 2 {
            out.push(TABLE[(triple & 0x3F) as usize] as char);
        } else {
            out.push('=');
        }
    }
    out
}

fn scrub_git_output(text: &str, token: Option<&str>) -> String {
    let mut out = redact_secrets(text);
    if let Some(t) = token.filter(|s| !s.is_empty()) {
        out = out.replace(t, "[REDACTED]");
        let auth = base64_encode(format!("x-access-token:{}", t).as_bytes());
        out = out.replace(&auth, "[REDACTED]");
    }
    out
}

pub struct GitEngine {
    linux: Arc<LinuxEngine>,
}

impl GitEngine {
    pub fn new(linux: Arc<LinuxEngine>) -> Self {
        Self { linux }
    }

    fn exec_git(
        &self,
        project_path: &str,
        args: &[&str],
        extra_env: &[(&str, &str)],
        token_to_scrub: Option<&str>,
        fast_proot: bool,
    ) -> Result<(bool, String), String> {
        if self.linux.is_ready() {
            let binds = vec![(project_path.to_string(), GUEST_PROJECT_DIR.to_string())];
            let quoted = args
                .iter()
                .map(|a| format!("'{}'", a.replace('\'', "'\\''")))
                .collect::<Vec<_>>()
                .join(" ");
            let script = format!(
                "source /etc/profile.d/sora-toolchain.sh 2>/dev/null || true; \
                 if ! command -v git >/dev/null 2>&1; then echo 'git not installed in Ubuntu. Run apt-get install -y git in Terminal.'; exit 127; fi; \
                 git -c safe.directory='*' {}",
                quoted
            );
            let launch = self.linux.build_exec_spec(
                &binds,
                GUEST_PROJECT_DIR,
                &["/bin/bash", "-c", &script],
                fast_proot,
            )?;
            let mut cmd = Command::new(&launch.executable);
            cmd.args(&launch.args)
                .envs(launch.env)
                .env("GIT_TERMINAL_PROMPT", "0")
                .current_dir(&launch.cwd);
            for (k, v) in extra_env {
                cmd.env(k, v);
            }
            let out = cmd.output().map_err(|e| format!("Failed launching git: {}", e))?;
            let combined = format!(
                "{}{}",
                String::from_utf8_lossy(&out.stdout),
                String::from_utf8_lossy(&out.stderr)
            );
            return Ok((out.status.success(), scrub_git_output(&combined, token_to_scrub)));
        }

        // Host fallback (used in CI/unit tests where Ubuntu PRoot isn't unpacked)
        let mut cmd = Command::new("git");
        cmd.arg("-c")
            .arg("safe.directory=*")
            .args(args)
            .current_dir(project_path)
            .env("GIT_TERMINAL_PROMPT", "0");
        for (k, v) in extra_env {
            cmd.env(k, v);
        }
        let out = cmd.output().map_err(|e| format!("Failed running git: {}", e))?;
        let combined = format!(
            "{}{}",
            String::from_utf8_lossy(&out.stdout),
            String::from_utf8_lossy(&out.stderr)
        );
        Ok((out.status.success(), scrub_git_output(&combined, token_to_scrub)))
    }

    pub fn init(&self, project_path: &str, fast_proot: bool) -> Result<GitStatusReport, String> {
        let (ok, out) = self.exec_git(project_path, &["init", "-b", "main"], &[], None, fast_proot)?;
        if !ok {
            let (ok2, out2) = self.exec_git(project_path, &["init"], &[], None, fast_proot)?;
            if !ok2 {
                return Err(format!("git init failed: {} {}", out.trim(), out2.trim()));
            }
        }
        Ok(self.status(project_path, fast_proot))
    }

    pub fn status(&self, project_path: &str, fast_proot: bool) -> GitStatusReport {
        if !Path::new(project_path).join(".git").exists() {
            return GitStatusReport {
                is_repo: false,
                ..Default::default()
            };
        }
        let branch = self
            .exec_git(project_path, &["rev-parse", "--abbrev-ref", "HEAD"], &[], None, fast_proot)
            .ok()
            .filter(|(ok, _)| *ok)
            .map(|(_, s)| s.trim().to_string())
            .filter(|s| !s.is_empty())
            .unwrap_or_else(|| "HEAD".into());

        let remote_url = self
            .exec_git(project_path, &["config", "--get", "remote.origin.url"], &[], None, fast_proot)
            .ok()
            .filter(|(ok, _)| *ok)
            .map(|(_, s)| s.trim().to_string())
            .unwrap_or_default();

        let author_name = self
            .exec_git(project_path, &["config", "--get", "user.name"], &[], None, fast_proot)
            .ok()
            .filter(|(ok, _)| *ok)
            .map(|(_, s)| s.trim().to_string())
            .unwrap_or_default();

        let author_email = self
            .exec_git(project_path, &["config", "--get", "user.email"], &[], None, fast_proot)
            .ok()
            .filter(|(ok, _)| *ok)
            .map(|(_, s)| s.trim().to_string())
            .unwrap_or_default();

        let mut changes = Vec::new();
        let mut err = None;
        match self.exec_git(project_path, &["status", "--porcelain=v1", "-uall"], &[], None, fast_proot) {
            Ok((true, raw)) => {
                changes = parse_porcelain_status(&raw);
            }
            Ok((false, raw)) => err = Some(raw.trim().to_string()),
            Err(e) => err = Some(e),
        }

        let branches = self
            .exec_git(project_path, &["branch", "--format=%(refname:short)"], &[], None, fast_proot)
            .ok()
            .filter(|(ok, _)| *ok)
            .map(|(_, s)| {
                s.lines()
                    .map(|l| l.trim().to_string())
                    .filter(|l| !l.is_empty())
                    .collect()
            })
            .unwrap_or_default();

        let commits = self
            .exec_git(
                project_path,
                &["log", "-n", "25", "--pretty=format:%H%x1f%h%x1f%an%x1f%ar%x1f%s"],
                &[],
                None,
                fast_proot,
            )
            .ok()
            .filter(|(ok, _)| *ok)
            .map(|(_, s)| parse_git_log(&s))
            .unwrap_or_default();

        GitStatusReport {
            is_repo: true,
            branch,
            remote_url,
            author_name,
            author_email,
            changes,
            branches,
            commits,
            error: err,
        }
    }

    pub fn diff(&self, project_path: &str, file_path: &str, staged: bool, untracked: bool, fast_proot: bool) -> Result<String, String> {
        if untracked {
            let full = Path::new(project_path).join(file_path);
            let bytes = fs::read(&full).map_err(|e| e.to_string())?;
            if bytes.contains(&0) {
                return Ok("(binary file)".into());
            }
            let text = String::from_utf8_lossy(&bytes);
            let mut out = format!("--- /dev/null\n+++ b/{}\n", file_path);
            for line in text.lines() {
                out.push('+');
                out.push_str(line);
                out.push('\n');
                if out.len() > MAX_DIFF_BYTES {
                    out.push_str("… (truncated)\n");
                    break;
                }
            }
            return Ok(out);
        }
        let args: Vec<&str> = if staged {
            vec!["diff", "--cached", "--", file_path]
        } else {
            vec!["diff", "--", file_path]
        };
        let (ok, out) = self.exec_git(project_path, &args, &[], None, fast_proot)?;
        if !ok {
            return Err(out.trim().to_string());
        }
        Ok(if out.len() > MAX_DIFF_BYTES {
            let mut end = MAX_DIFF_BYTES;
            while !out.is_char_boundary(end) {
                end -= 1;
            }
            format!("{}\n… (truncated)", &out[..end])
        } else {
            out
        })
    }

    pub fn stage(&self, project_path: &str, file_path: &str, fast_proot: bool) -> Result<GitStatusReport, String> {
        let args: Vec<&str> = if file_path.is_empty() {
            vec!["add", "-A"]
        } else {
            vec!["add", "--", file_path]
        };
        let (ok, out) = self.exec_git(project_path, &args, &[], None, fast_proot)?;
        if !ok {
            return Err(format!("Stage failed: {}", out.trim()));
        }
        Ok(self.status(project_path, fast_proot))
    }

    pub fn unstage(&self, project_path: &str, file_path: &str, fast_proot: bool) -> Result<GitStatusReport, String> {
        let args: Vec<&str> = if file_path.is_empty() {
            vec!["reset", "HEAD"]
        } else {
            vec!["reset", "HEAD", "--", file_path]
        };
        let (ok, out) = self.exec_git(project_path, &args, &[], None, fast_proot)?;
        if !ok && !out.contains("unborn branch") && !out.contains("HEAD") {
            return Err(format!("Unstage failed: {}", out.trim()));
        }
        Ok(self.status(project_path, fast_proot))
    }

    pub fn discard(
        &self,
        project_path: &str,
        file_path: &str,
        untracked: bool,
        fast_proot: bool,
    ) -> Result<(GitStatusReport, Option<String>), String> {
        // Always save to Local history first so no edits are ever lost!
        let snapshot_path = save_history_snapshot(project_path, file_path)?;
        if untracked {
            let full = Path::new(project_path).join(file_path);
            let _ = fs::remove_file(&full);
        } else {
            let _ = self.exec_git(project_path, &["reset", "HEAD", "--", file_path], &[], None, fast_proot);
            let (ok, out) = self.exec_git(project_path, &["checkout", "--", file_path], &[], None, fast_proot)?;
            if !ok {
                return Err(format!("Discard failed: {}", out.trim()));
            }
        }
        Ok((self.status(project_path, fast_proot), snapshot_path))
    }

    pub fn set_author(&self, project_path: &str, name: &str, email: &str, fast_proot: bool) -> Result<(), String> {
        let n = name.trim();
        let e = email.trim();
        if !n.is_empty() {
            let (ok, out) = self.exec_git(project_path, &["config", "user.name", n], &[], None, fast_proot)?;
            if !ok {
                return Err(out.trim().to_string());
            }
        }
        if !e.is_empty() {
            let (ok, out) = self.exec_git(project_path, &["config", "user.email", e], &[], None, fast_proot)?;
            if !ok {
                return Err(out.trim().to_string());
            }
        }
        Ok(())
    }

    pub fn set_remote(&self, project_path: &str, url: &str, fast_proot: bool) -> Result<(), String> {
        let clean = validate_remote_url(url)?;
        let exists = self
            .exec_git(project_path, &["config", "--get", "remote.origin.url"], &[], None, fast_proot)
            .map(|(ok, _)| ok)
            .unwrap_or(false);
        let args: Vec<&str> = if exists {
            vec!["remote", "set-url", "origin", &clean]
        } else {
            vec!["remote", "add", "origin", &clean]
        };
        let (ok, out) = self.exec_git(project_path, &args, &[], None, fast_proot)?;
        if !ok {
            return Err(format!("Remote update failed: {}", out.trim()));
        }
        Ok(())
    }

    pub fn commit(
        &self,
        project_path: &str,
        message: &str,
        author_name: &str,
        author_email: &str,
        fast_proot: bool,
    ) -> Result<(GitStatusReport, String), String> {
        let msg = message.trim();
        if msg.is_empty() {
            return Err("Commit message cannot be empty.".into());
        }
        if !author_name.trim().is_empty() || !author_email.trim().is_empty() {
            self.set_author(project_path, author_name, author_email, fast_proot)?;
        }
        let (ok, out) = self.exec_git(project_path, &["commit", "-m", msg], &[], None, fast_proot)?;
        if !ok {
            return Err(format!("Commit failed: {}", out.trim()));
        }
        Ok((self.status(project_path, fast_proot), out))
    }

    pub fn push(&self, project_path: &str, token: &str, fast_proot: bool) -> Result<String, String> {
        let t = token.trim();
        let auth_header;
        let extra_env: Vec<(&str, &str)> = if !t.is_empty() {
            auth_header = format!(
                "Authorization: Basic {}",
                base64_encode(format!("x-access-token:{}", t).as_bytes())
            );
            vec![
                ("GIT_CONFIG_COUNT", "1"),
                ("GIT_CONFIG_KEY_0", "http.extraHeader"),
                ("GIT_CONFIG_VALUE_0", auth_header.as_str()),
            ]
        } else {
            vec![]
        };
        let branch = self
            .exec_git(project_path, &["rev-parse", "--abbrev-ref", "HEAD"], &[], None, fast_proot)
            .ok()
            .filter(|(ok, _)| *ok)
            .map(|(_, s)| s.trim().to_string())
            .unwrap_or_else(|| "main".into());
        let (ok, out) = self.exec_git(
            project_path,
            &["push", "-u", "origin", &branch],
            &extra_env,
            if t.is_empty() { None } else { Some(t) },
            fast_proot,
        )?;
        if !ok {
            return Err(format!("Push failed: {}", out.trim()));
        }
        Ok(out)
    }

    pub fn create_branch(&self, project_path: &str, name: &str, fast_proot: bool) -> Result<GitStatusReport, String> {
        let clean = validate_branch_name(name)?;
        let (ok, out) = self.exec_git(project_path, &["checkout", "-b", &clean], &[], None, fast_proot)?;
        if !ok {
            return Err(format!("Create branch failed: {}", out.trim()));
        }
        Ok(self.status(project_path, fast_proot))
    }

    pub fn switch_branch(&self, project_path: &str, name: &str, fast_proot: bool) -> Result<GitStatusReport, String> {
        let clean = validate_branch_name(name)?;
        let (ok, out) = self.exec_git(project_path, &["checkout", &clean], &[], None, fast_proot)?;
        if !ok {
            return Err(format!("Switch branch failed: {}", out.trim()));
        }
        Ok(self.status(project_path, fast_proot))
    }
}

fn parse_porcelain_status(raw: &str) -> Vec<GitFileChange> {
    let mut out = Vec::new();
    for line in raw.lines() {
        if line.len() < 4 {
            continue;
        }
        let bytes = line.as_bytes();
        let x = bytes[0] as char;
        let y = bytes[1] as char;
        let mut path = line[3..].trim().to_string();
        if let Some((_, rhs)) = path.split_once(" -> ") {
            path = rhs.to_string();
        }
        let path = path.trim_matches('"').to_string();
        let untracked = x == '?' && y == '?';
        let staged = !untracked && x != ' ';
        let status = if untracked {
            "?".into()
        } else if staged {
            x.to_string()
        } else {
            y.to_string()
        };
        out.push(GitFileChange {
            path,
            status,
            staged,
            untracked,
        });
    }
    out
}

fn parse_git_log(raw: &str) -> Vec<GitCommitInfo> {
    raw.lines()
        .filter_map(|line| {
            let mut parts = line.splitn(5, '\x1f');
            let hash = parts.next()?.trim().to_string();
            if hash.is_empty() {
                return None;
            }
            Some(GitCommitInfo {
                hash,
                short_hash: parts.next().unwrap_or("").trim().to_string(),
                author: parts.next().unwrap_or("").trim().to_string(),
                date_rel: parts.next().unwrap_or("").trim().to_string(),
                message: parts.next().unwrap_or("").trim().to_string(),
            })
        })
        .collect()
}

pub fn project_search_text(project_path: &str, query: &str, max_results: usize) -> Vec<(String, u32, String)> {
    let q = query.trim().to_ascii_lowercase();
    if q.is_empty() {
        return Vec::new();
    }
    let mut results = Vec::new();
    walk_search(Path::new(project_path), Path::new(project_path), &q, max_results, &mut results);
    results
}

fn walk_search(root: &Path, dir: &Path, q: &str, max_results: usize, out: &mut Vec<(String, u32, String)>) {
    if out.len() >= max_results {
        return;
    }
    let Ok(entries) = fs::read_dir(dir) else {
        return;
    };
    for entry in entries.flatten() {
        if out.len() >= max_results {
            return;
        }
        let path = entry.path();
        let name = entry.file_name().to_string_lossy().to_string();
        if name == ".git" || name == "build" || name == ".gradle" || name == ".soraide" {
            continue;
        }
        if path.is_dir() {
            walk_search(root, &path, q, max_results, out);
        } else if path.is_file() {
            if let Ok(meta) = entry.metadata() {
                if meta.len() > 512 * 1024 {
                    continue;
                }
            }
            if let Ok(content) = fs::read_to_string(&path) {
                for (idx, line) in content.lines().enumerate() {
                    if line.to_ascii_lowercase().contains(q) {
                        let rel = path.strip_prefix(root).unwrap_or(&path).display().to_string();
                        out.push((rel, (idx + 1) as u32, line.trim().chars().take(120).collect()));
                        if out.len() >= max_results {
                            return;
                        }
                    }
                }
            }
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn validates_branch_and_remote_and_scrubs_token() {
        assert!(validate_branch_name("feat/phase-6").is_ok());
        assert!(validate_branch_name("../bad").is_err());
        assert!(validate_branch_name("-flag").is_err());
        assert!(validate_remote_url("https://github.com/u/r.git").is_ok());
        assert!(validate_remote_url("file:///etc/passwd").is_err());
        let scrubbed = scrub_git_output("remote failed with ghp_secret123456", Some("ghp_secret123456"));
        assert!(!scrubbed.contains("ghp_secret123456"));
        assert!(scrubbed.contains("[REDACTED]"));
    }

    #[test]
    fn full_git_lifecycle_with_history_snapshot_on_discard() {
        let base = std::env::temp_dir().join(format!("sora_git_test_{}", std::process::id()));
        let _ = fs::remove_dir_all(&base);
        fs::create_dir_all(&base).unwrap();
        let libs = base.join("libs");
        let repo = base.join("proj");
        fs::create_dir_all(&libs).unwrap();
        fs::create_dir_all(&repo).unwrap();
        let diag = Arc::new(crate::diagnostics::DiagnosticsLog::new());
        let caps = crate::arch::ArchCapabilities::detect("arm64-v8a", true);
        let linux = Arc::new(LinuxEngine::new(
            crate::linux::LinuxPaths {
                files_dir: base.clone(),
                cache_dir: base.join("cache"),
                native_lib_dir: libs,
            },
            caps,
            diag,
        ));
        let git = GitEngine::new(linux);
        let rp = repo.display().to_string();

        assert!(!git.status(&rp, false).is_repo);
        let st = git.init(&rp, false).unwrap();
        assert!(st.is_repo);

        fs::write(repo.join("Main.kt"), "fun main() { println(\"hi\") }\n").unwrap();
        let st2 = git.status(&rp, false);
        assert_eq!(st2.changes.len(), 1);
        assert!(st2.changes[0].untracked);

        let d = git.diff(&rp, "Main.kt", false, true, false).unwrap();
        assert!(d.contains("+fun main()"));

        git.stage(&rp, "", false).unwrap();
        let (st3, _) = git.commit(&rp, "Initial commit", "Sora Dev", "dev@sora.ide", false).unwrap();
        assert!(st3.changes.is_empty());
        assert_eq!(st3.commits.len(), 1);

        // Edit and discard -> must save snapshot into .soraide/history/
        fs::write(repo.join("Main.kt"), "modified\n").unwrap();
        let (st4, snap) = git.discard(&rp, "Main.kt", false, false).unwrap();
        assert!(snap.is_some());
        assert!(Path::new(&snap.unwrap()).exists());
        assert!(st4.changes.is_empty());
        assert!(fs::read_to_string(repo.join("Main.kt")).unwrap().contains("println"));

        // Branch create & switch
        let st5 = git.create_branch(&rp, "feature/ui", false).unwrap();
        assert_eq!(st5.branch, "feature/ui");
        assert!(st5.branches.contains(&"feature/ui".to_string()));

        // Search text
        let hits = project_search_text(&rp, "println", 10);
        assert_eq!(hits.len(), 1);
        assert_eq!(hits[0].1, 1);

        let _ = fs::remove_dir_all(&base);
    }
}
