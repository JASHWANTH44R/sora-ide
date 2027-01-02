use crate::diagnostics::{DiagnosticsLog, Severity};
use crate::fs_ops::{sha256_bytes, MAX_TEXT_FILE_BYTES};
use crate::linux::remove_dir_no_follow;
use crate::projects::{now_ms, ProjectManager};
use crate::search_history::{record_history_bytes, unified_line_diff};
use serde::{Deserialize, Serialize};
use sha2::{Digest, Sha256};
use std::collections::{BTreeMap, BTreeSet};
use std::fs::{self, File};
use std::io::Read;
use std::path::{Component, Path, PathBuf};
use std::sync::{Arc, Mutex};
use std::time::UNIX_EPOCH;

pub const DEFAULT_SYNC_FOLDER_NAME: &str = "SoraIDE-Projects";
pub const MASS_DELETE_COUNT_THRESHOLD: usize = 10;
const MASS_DELETE_MIN_BASE_FILES: usize = 4;
const PREVIEW_MAX_BYTES: usize = 64 * 1024;
const MAX_DIFF_BYTES: u64 = 512 * 1024;

pub const EXCLUDED_ITEMS: &[&str] = &[
    ".soraide",
    ".git",
    ".gradle",
    "build",
    ".cxx",
    "local.properties",
    ".DS_Store",
    "Thumbs.db",
];

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct SyncBaseEntry {
    pub is_dir: bool,
    pub sha256: String,
    pub size_bytes: u64,
    pub modified_ms: u64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct SyncConflict {
    pub id: String,
    pub project_id: String,
    pub project_name: String,
    pub rel_path: String,
    pub kind: String, // "both_modified" | "both_added" | "delete_vs_change" | "file_vs_folder"
    pub app_state: String,   // "file" | "dir" | "missing"
    pub phone_state: String, // "file" | "dir" | "missing"
    pub app_size: u64,
    pub phone_size: u64,
    pub app_modified_ms: u64,
    pub phone_modified_ms: u64,
    pub app_sha256: Option<String>,
    pub phone_sha256: Option<String>,
    pub detected_at_ms: u64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ConflictDetail {
    pub conflict: SyncConflict,
    pub diff: String,
    pub app_preview: String,
    pub phone_preview: String,
    pub is_binary: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct PendingDeletion {
    pub project_id: String,
    pub project_name: String,
    pub rel_path: String,
    pub target_side: String, // "app" | "phone"
    pub is_dir: bool,
    pub size_bytes: u64,
}

#[derive(Debug, Clone, Serialize, Deserialize, Default)]
pub struct SyncRunSummary {
    pub ok: bool,
    pub timestamp_ms: u64,
    pub copied_to_phone: usize,
    pub copied_to_app: usize,
    pub updated_on_phone: usize,
    pub updated_on_app: usize,
    pub deleted_on_phone: usize,
    pub deleted_on_app: usize,
    pub imported_projects: usize,
    pub conflicts_found: usize,
    pub deletions_held: usize,
    pub mass_delete_prompt: bool,
    pub skipped_external: usize,
    pub errors: Vec<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct SyncStatusSnapshot {
    pub phone_folder: String,
    pub workspace_root: String,
    pub phone_folder_exists: bool,
    pub last_sync_ms: u64,
    pub last_summary: Option<SyncRunSummary>,
    pub project_count_app: usize,
    pub project_count_phone: usize,
    pub external_only_projects: Vec<String>,
    pub conflicts: Vec<SyncConflict>,
    pub pending_deletions: Vec<PendingDeletion>,
    pub excluded_patterns: Vec<String>,
    pub last_error: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize, Default)]
struct PersistedSyncState {
    phone_folder: String,
    last_sync_ms: u64,
    last_summary: Option<SyncRunSummary>,
    /// Map: folder_key -> (rel_path -> baseline entry)
    baselines: BTreeMap<String, BTreeMap<String, SyncBaseEntry>>,
    conflicts: Vec<SyncConflict>,
    pending_deletions: Vec<PendingDeletion>,
    last_error: Option<String>,
}

#[derive(Debug, Clone, PartialEq, Eq)]
enum TreeNode {
    File {
        sha256: String,
        size_bytes: u64,
        modified_ms: u64,
    },
    Dir,
}

impl TreeNode {
    fn kind_str(&self) -> &'static str {
        match self {
            TreeNode::File { .. } => "file",
            TreeNode::Dir => "dir",
        }
    }

    fn size(&self) -> u64 {
        match self {
            TreeNode::File { size_bytes, .. } => *size_bytes,
            TreeNode::Dir => 0,
        }
    }

    fn modified_ms(&self) -> u64 {
        match self {
            TreeNode::File { modified_ms, .. } => *modified_ms,
            TreeNode::Dir => 0,
        }
    }

    fn sha256(&self) -> Option<String> {
        match self {
            TreeNode::File { sha256, .. } => Some(sha256.clone()),
            TreeNode::Dir => None,
        }
    }

    fn to_base(&self) -> SyncBaseEntry {
        match self {
            TreeNode::File {
                sha256,
                size_bytes,
                modified_ms,
            } => SyncBaseEntry {
                is_dir: false,
                sha256: sha256.clone(),
                size_bytes: *size_bytes,
                modified_ms: *modified_ms,
            },
            TreeNode::Dir => SyncBaseEntry {
                is_dir: true,
                sha256: String::new(),
                size_bytes: 0,
                modified_ms: 0,
            },
        }
    }

    fn matches_base(&self, base: &SyncBaseEntry) -> bool {
        match self {
            TreeNode::Dir => base.is_dir,
            TreeNode::File { sha256, .. } => !base.is_dir && *sha256 == base.sha256,
        }
    }

    fn matches_other(&self, other: &TreeNode) -> bool {
        match (self, other) {
            (TreeNode::Dir, TreeNode::Dir) => true,
            (TreeNode::File { sha256: a, .. }, TreeNode::File { sha256: b, .. }) => a == b,
            _ => false,
        }
    }
}

pub fn validate_rel_path(rel: &str) -> Result<String, String> {
    let norm = rel.replace('\\', "/");
    if norm.is_empty() || norm.starts_with('/') || norm.contains('\0') {
        return Err("Invalid relative sync path.".into());
    }
    let p = Path::new(&norm);
    let mut parts = Vec::new();
    for c in p.components() {
        match c {
            Component::Normal(s) => {
                let st = s.to_string_lossy();
                if st.is_empty() || st == "." || st == ".." {
                    return Err("Invalid path segment in sync path.".into());
                }
                parts.push(st.into_owned());
            }
            _ => return Err("Path traversal is not allowed in sync paths.".into()),
        }
    }
    if parts.is_empty() {
        return Err("Empty relative sync path.".into());
    }
    Ok(parts.join("/"))
}

fn is_excluded_rel(rel: &str) -> bool {
    let parts: Vec<&str> = rel.split('/').collect();
    for (idx, seg) in parts.iter().enumerate() {
        if matches!(
            *seg,
            ".soraide" | ".git" | ".gradle" | "build" | ".cxx" | ".DS_Store" | "Thumbs.db"
        ) {
            return true;
        }
        if idx == parts.len() - 1 && *seg == "local.properties" {
            return true;
        }
        if seg.ends_with(".iml") {
            return true;
        }
        if idx > 0 && parts[idx - 1] == ".idea" && *seg == "caches" {
            return true;
        }
    }
    false
}

fn modified_ms_of(meta: &fs::Metadata) -> u64 {
    meta.modified()
        .ok()
        .and_then(|t| t.duration_since(UNIX_EPOCH).ok())
        .map(|d| d.as_millis() as u64)
        .unwrap_or(0)
}

fn sha256_file_stream(path: &Path) -> Result<String, String> {
    let mut file = File::open(path).map_err(|e| format!("Cannot read {}: {}", path.display(), e))?;
    let mut hasher = Sha256::new();
    let mut buf = [0u8; 32 * 1024];
    loop {
        let n = file
            .read(&mut buf)
            .map_err(|e| format!("Read failed {}: {}", path.display(), e))?;
        if n == 0 {
            break;
        }
        hasher.update(&buf[..n]);
    }
    Ok(hex::encode(hasher.finalize()))
}

fn looks_binary(data: &[u8]) -> bool {
    let sample = &data[..data.len().min(8192)];
    if sample.contains(&0) {
        return true;
    }
    let bad = sample
        .iter()
        .filter(|b| **b < 32 && !matches!(**b, b'\n' | b'\r' | b'\t'))
        .count();
    !sample.is_empty() && bad * 10 > sample.len()
}

fn scan_project_tree(root: &Path) -> BTreeMap<String, TreeNode> {
    let mut out = BTreeMap::new();
    if !root.is_dir() {
        return out;
    }
    scan_dir_rec(root, root, &mut out);
    out
}

fn scan_dir_rec(root: &Path, dir: &Path, out: &mut BTreeMap<String, TreeNode>) {
    let Ok(rd) = fs::read_dir(dir) else { return };
    let mut entries: Vec<_> = rd.flatten().collect();
    entries.sort_by_key(|e| e.file_name());
    for entry in entries {
        let path = entry.path();
        let Ok(rel_os) = path.strip_prefix(root) else { continue };
        let rel = rel_os.to_string_lossy().replace('\\', "/");
        if is_excluded_rel(&rel) {
            continue;
        }
        let Ok(meta) = fs::symlink_metadata(&path) else { continue };
        if meta.file_type().is_symlink() {
            continue;
        }
        if meta.is_dir() {
            out.insert(rel, TreeNode::Dir);
            scan_dir_rec(root, &path, out);
        } else if meta.is_file() {
            let Ok(hash) = sha256_file_stream(&path) else { continue };
            out.insert(
                rel,
                TreeNode::File {
                    sha256: hash,
                    size_bytes: meta.len(),
                    modified_ms: modified_ms_of(&meta),
                },
            );
        }
    }
}

fn is_ancestor_of(parent: &str, candidate: &str) -> bool {
    candidate.starts_with(parent) && candidate.as_bytes().get(parent.len()) == Some(&b'/')
}

fn conflict_id_for(folder_key: &str, rel_path: &str) -> String {
    let hash = sha256_bytes(format!("{}::{}", folder_key, rel_path).as_bytes());
    format!("c_{}", &hash[..12])
}

fn archive_file_to_history(project_root: &Path, rel_path: &str, file_path: &Path, reason: &str) {
    let Ok(meta) = fs::symlink_metadata(file_path) else { return };
    if !meta.is_file() || meta.len() > MAX_TEXT_FILE_BYTES {
        return;
    }
    if let Ok(bytes) = fs::read(file_path) {
        let _ = record_history_bytes(project_root, rel_path, &bytes, reason);
    }
}

fn archive_dir_to_history(project_root: &Path, rel_prefix: &str, dir_path: &Path, reason: &str) {
    if !dir_path.is_dir() {
        return;
    }
    let Ok(rd) = fs::read_dir(dir_path) else { return };
    for entry in rd.flatten() {
        let p = entry.path();
        let name = entry.file_name().to_string_lossy().to_string();
        let child_rel = format!("{}/{}", rel_prefix, name);
        if is_excluded_rel(&child_rel) {
            continue;
        }
        let Ok(meta) = fs::symlink_metadata(&p) else { continue };
        if meta.file_type().is_symlink() {
            continue;
        }
        if meta.is_dir() {
            archive_dir_to_history(project_root, &child_rel, &p, reason);
        } else if meta.is_file() {
            archive_file_to_history(project_root, &child_rel, &p, reason);
        }
    }
}

fn copy_file_creating_parents(src: &Path, dst: &Path) -> Result<(), String> {
    if let Some(parent) = dst.parent() {
        if parent.is_file() {
            fs::remove_file(parent).map_err(|e| format!("Cannot replace file with folder: {}", e))?;
        }
        fs::create_dir_all(parent).map_err(|e| format!("Cannot create dir {}: {}", parent.display(), e))?;
    }
    if dst.is_dir() {
        remove_dir_no_follow(dst).map_err(|e| format!("Cannot replace folder with file: {}", e))?;
    }
    fs::copy(src, dst)
        .map(|_| ())
        .map_err(|e| format!("Copy failed {} -> {}: {}", src.display(), dst.display(), e))
}

fn copy_dir_filtered(src: &Path, dst: &Path) -> Result<(), String> {
    if dst.is_file() {
        fs::remove_file(dst).map_err(|e| format!("Cannot replace file with folder: {}", e))?;
    }
    fs::create_dir_all(dst).map_err(|e| format!("Cannot create dir {}: {}", dst.display(), e))?;
    let rd = fs::read_dir(src).map_err(|e| format!("Cannot read dir {}: {}", src.display(), e))?;
    for entry in rd.flatten() {
        let name = entry.file_name().to_string_lossy().to_string();
        if matches!(name.as_str(), ".soraide" | ".git" | ".gradle" | "build" | ".cxx" | ".DS_Store" | "Thumbs.db")
            || name == "local.properties"
            || name.ends_with(".iml")
        {
            continue;
        }
        let sp = entry.path();
        let dp = dst.join(&name);
        let Ok(meta) = fs::symlink_metadata(&sp) else { continue };
        if meta.file_type().is_symlink() {
            continue;
        }
        if meta.is_dir() {
            copy_dir_filtered(&sp, &dp)?;
        } else if meta.is_file() {
            copy_file_creating_parents(&sp, &dp)?;
        }
    }
    Ok(())
}

fn unique_conflict_copy_rel(app_root: &Path, phone_root: &Path, rel_path: &str, tag: &str) -> String {
    let p = Path::new(rel_path);
    let parent = p.parent().map(|d| d.to_string_lossy().replace('\\', "/")).unwrap_or_default();
    let stem = p.file_stem().map(|s| s.to_string_lossy().into_owned()).unwrap_or_else(|| "file".into());
    let ext = p.extension().map(|e| format!(".{}", e.to_string_lossy())).unwrap_or_default();
    for i in 0..100 {
        let suffix = if i == 0 {
            format!("{}-{}{}", stem, tag, ext)
        } else {
            format!("{}-{}-{}{}", stem, tag, i, ext)
        };
        let candidate = if parent.is_empty() {
            suffix
        } else {
            format!("{}/{}", parent, suffix)
        };
        if !app_root.join(&candidate).exists() && !phone_root.join(&candidate).exists() {
            return candidate;
        }
    }
    format!("{}-{}-{}", rel_path, tag, now_ms() % 10_000)
}

fn is_path_inside(child: &Path, root: &Path) -> bool {
    let c = child.canonicalize().unwrap_or_else(|_| child.to_path_buf());
    let r = root.canonicalize().unwrap_or_else(|_| root.to_path_buf());
    c.starts_with(&r)
}

pub struct StorageSyncEngine {
    files_dir: PathBuf,
    projects: Arc<ProjectManager>,
    diagnostics: Arc<DiagnosticsLog>,
    state: Mutex<PersistedSyncState>,
}

impl StorageSyncEngine {
    pub fn new(
        files_dir: PathBuf,
        projects: Arc<ProjectManager>,
        diagnostics: Arc<DiagnosticsLog>,
    ) -> Self {
        let state_path = Self::state_path(&files_dir);
        let state = fs::read_to_string(&state_path)
            .ok()
            .and_then(|s| serde_json::from_str::<PersistedSyncState>(&s).ok())
            .unwrap_or_default();
        Self {
            files_dir,
            projects,
            diagnostics,
            state: Mutex::new(state),
        }
    }

    fn state_path(files_dir: &Path) -> PathBuf {
        files_dir.join("sync").join("state.json")
    }

    fn save_state(&self, st: &PersistedSyncState) {
        let path = Self::state_path(&self.files_dir);
        if let Some(parent) = path.parent() {
            let _ = fs::create_dir_all(parent);
        }
        if let Ok(json) = serde_json::to_string_pretty(st) {
            let _ = fs::write(path, json);
        }
    }

    fn resolve_phone_dir(&self, st: &PersistedSyncState, override_dir: &str) -> PathBuf {
        let trimmed = override_dir.trim();
        if !trimmed.is_empty() {
            PathBuf::from(trimmed)
        } else if !st.phone_folder.trim().is_empty() {
            PathBuf::from(st.phone_folder.trim())
        } else {
            PathBuf::from("/storage/emulated/0").join(DEFAULT_SYNC_FOLDER_NAME)
        }
    }

    pub fn set_phone_folder(&self, phone_dir: &str) -> Result<SyncStatusSnapshot, String> {
        let trimmed = phone_dir.trim();
        if trimmed.is_empty() || trimmed.contains('\0') {
            return Err("Storage folder path cannot be empty.".into());
        }
        {
            let mut st = self.state.lock().unwrap_or_else(|e| e.into_inner());
            st.phone_folder = trimmed.to_string();
            st.last_error = None;
            self.save_state(&st);
        }
        Ok(self.status(trimmed))
    }

    fn collect_project_mappings(
        &self,
        phone_dir: &Path,
    ) -> (Vec<(String, String, PathBuf, PathBuf)>, Vec<String>, BTreeSet<PathBuf>) {
        let ws_root = self.projects.workspace_root();
        let all_projects = self.projects.list("", "", "name");
        let mut mapped = Vec::new();
        let mut seen_keys = BTreeSet::new();
        let mut external_only = Vec::new();
        let mut external_paths = BTreeSet::new();

        for proj in all_projects {
            let p_path = PathBuf::from(&proj.path);
            if !p_path.is_dir() {
                continue;
            }
            if !is_path_inside(&p_path, &ws_root) {
                external_only.push(proj.name);
                external_paths.insert(p_path.canonicalize().unwrap_or(p_path));
                continue;
            }
            let folder_key = p_path
                .file_name()
                .map(|s| s.to_string_lossy().into_owned())
                .unwrap_or_else(|| proj.id.clone());
            if seen_keys.insert(folder_key.clone()) {
                mapped.push((folder_key.clone(), proj.name, p_path, phone_dir.join(&folder_key)));
            }
        }

        // Also include raw directories in workspace_root that aren't indexed yet.
        if let Ok(rd) = fs::read_dir(&ws_root) {
            let mut dirs: Vec<_> = rd.flatten().collect();
            dirs.sort_by_key(|e| e.file_name());
            for entry in dirs {
                let p = entry.path();
                let Ok(meta) = fs::symlink_metadata(&p) else { continue };
                if meta.file_type().is_symlink() || !meta.is_dir() {
                    continue;
                }
                let name = entry.file_name().to_string_lossy().into_owned();
                if name.starts_with('.') {
                    continue;
                }
                if seen_keys.insert(name.clone()) {
                    mapped.push((name.clone(), name.clone(), p, phone_dir.join(&name)));
                }
            }
        }

        (mapped, external_only, external_paths)
    }

    fn count_phone_projects(phone_dir: &Path) -> usize {
        let Ok(rd) = fs::read_dir(phone_dir) else { return 0 };
        rd.flatten()
            .filter(|e| {
                let name = e.file_name().to_string_lossy().into_owned();
                if name.starts_with('.') {
                    return false;
                }
                fs::symlink_metadata(e.path())
                    .map(|m| !m.file_type().is_symlink() && m.is_dir())
                    .unwrap_or(false)
            })
            .count()
    }

    pub fn status(&self, phone_dir_override: &str) -> SyncStatusSnapshot {
        let st = self.state.lock().unwrap_or_else(|e| e.into_inner());
        let phone_dir = self.resolve_phone_dir(&st, phone_dir_override);
        let ws_root = self.projects.workspace_root();
        let (mapped, external_only, _) = self.collect_project_mappings(&phone_dir);

        SyncStatusSnapshot {
            phone_folder: phone_dir.display().to_string(),
            workspace_root: ws_root.display().to_string(),
            phone_folder_exists: phone_dir.is_dir(),
            last_sync_ms: st.last_sync_ms,
            last_summary: st.last_summary.clone(),
            project_count_app: mapped.len(),
            project_count_phone: Self::count_phone_projects(&phone_dir),
            external_only_projects: external_only,
            conflicts: st.conflicts.clone(),
            pending_deletions: st.pending_deletions.clone(),
            excluded_patterns: EXCLUDED_ITEMS.iter().map(|s| s.to_string()).collect(),
            last_error: st.last_error.clone(),
        }
    }

    pub fn sync_now(
        &self,
        phone_dir_override: &str,
        allow_mass_delete: bool,
    ) -> Result<SyncStatusSnapshot, String> {
        let mut st = self.state.lock().unwrap_or_else(|e| e.into_inner());
        let phone_dir = self.resolve_phone_dir(&st, phone_dir_override);
        st.phone_folder = phone_dir.display().to_string();

        if let Err(e) = fs::create_dir_all(&phone_dir) {
            let msg = format!(
                "Cannot access storage folder '{}': {}. Grant All files access in Permissions.",
                phone_dir.display(),
                e
            );
            st.last_error = Some(msg.clone());
            self.save_state(&st);
            self.diagnostics.record(
                Severity::Error,
                "sync",
                &msg,
                Some("Enable All files access in Settings -> Permissions, then try Sync now again."),
            );
            return Err(msg);
        }

        let ws_root = self.projects.workspace_root();
        let mut summary = SyncRunSummary {
            ok: true,
            timestamp_ms: now_ms(),
            ..Default::default()
        };

        let (mut mapped, external_only, external_paths) = self.collect_project_mappings(&phone_dir);
        summary.skipped_external = external_only.len();

        let mut known_keys: BTreeSet<String> = mapped.iter().map(|(k, _, _, _)| k.clone()).collect();

        // Discover project folders present in phone_dir that aren't in workspace_root yet.
        if let Ok(rd) = fs::read_dir(&phone_dir) {
            let mut entries: Vec<_> = rd.flatten().collect();
            entries.sort_by_key(|e| e.file_name());
            for entry in entries {
                let p_dir = entry.path();
                let Ok(meta) = fs::symlink_metadata(&p_dir) else { continue };
                if meta.file_type().is_symlink() || !meta.is_dir() {
                    continue;
                }
                let canon = p_dir.canonicalize().unwrap_or_else(|_| p_dir.clone());
                if external_paths.contains(&canon) {
                    continue;
                }
                let folder_key = entry.file_name().to_string_lossy().into_owned();
                if folder_key.starts_with('.') || known_keys.contains(&folder_key) {
                    continue;
                }
                let app_dir = ws_root.join(&folder_key);
                let has_base = st
                    .baselines
                    .get(&folder_key)
                    .map(|b| !b.is_empty())
                    .unwrap_or(false);
                if !has_base {
                    match copy_dir_filtered(&p_dir, &app_dir) {
                        Ok(()) => {
                            let _ = self.projects.register_folder(&app_dir.display().to_string());
                            summary.imported_projects += 1;
                            summary.copied_to_app += 1;
                        }
                        Err(e) => {
                            summary.errors.push(format!("{}: {}", folder_key, e));
                            continue;
                        }
                    }
                }
                known_keys.insert(folder_key.clone());
                mapped.push((folder_key.clone(), folder_key, app_dir, p_dir));
            }
        }

        let mut new_conflicts: Vec<SyncConflict> = Vec::new();
        let mut proposed_deletions: Vec<(PendingDeletion, PathBuf, PathBuf)> = Vec::new();
        let mut project_base_counts: BTreeMap<String, usize> = BTreeMap::new();
        let mut project_del_counts: BTreeMap<String, usize> = BTreeMap::new();
        let mut project_root_by_key: BTreeMap<String, PathBuf> = BTreeMap::new();

        for (folder_key, project_name, app_root, phone_root) in &mapped {
            project_root_by_key.insert(folder_key.clone(), app_root.clone());
            let app_tree = scan_project_tree(app_root);
            let phone_tree = scan_project_tree(phone_root);
            let prev_base = st.baselines.get(folder_key).cloned().unwrap_or_default();
            let base_file_count = prev_base.values().filter(|v| !v.is_dir).count();
            project_base_counts.insert(folder_key.clone(), base_file_count);

            let mut next_base = prev_base.clone();
            let mut all_paths: BTreeSet<String> = BTreeSet::new();
            all_paths.extend(prev_base.keys().cloned());
            all_paths.extend(app_tree.keys().cloned());
            all_paths.extend(phone_tree.keys().cloned());

            let mut conflicted_dirs: Vec<String> = Vec::new();

            for rel in all_paths {
                if conflicted_dirs.iter().any(|p| is_ancestor_of(p, &rel)) {
                    continue;
                }
                let base_opt = prev_base.get(&rel);
                let app_opt = app_tree.get(&rel);
                let phone_opt = phone_tree.get(&rel);
                let app_path = app_root.join(&rel);
                let phone_path = phone_root.join(&rel);

                match (base_opt, app_opt, phone_opt) {
                    (Some(b), None, None) => {
                        let _ = b;
                        next_base.remove(&rel);
                    }
                    (None, None, None) => {}
                    (_, Some(a), Some(p)) if a.matches_other(p) => {
                        next_base.insert(rel, a.to_base());
                    }
                    (_, Some(a), Some(p))
                        if matches!(
                            (a, p),
                            (TreeNode::File { .. }, TreeNode::Dir)
                                | (TreeNode::Dir, TreeNode::File { .. })
                        ) =>
                    {
                        conflicted_dirs.push(rel.clone());
                        new_conflicts.push(make_conflict(
                            folder_key,
                            project_name,
                            &rel,
                            "file_vs_folder",
                            Some(a),
                            Some(p),
                        ));
                    }
                    (None, Some(a), None) => match a {
                        TreeNode::Dir => {
                            if let Err(e) = fs::create_dir_all(&phone_path) {
                                summary.errors.push(format!("{}/{}: {}", folder_key, rel, e));
                            } else {
                                next_base.insert(rel, a.to_base());
                            }
                        }
                        TreeNode::File { .. } => match copy_file_creating_parents(&app_path, &phone_path) {
                            Ok(()) => {
                                summary.copied_to_phone += 1;
                                next_base.insert(rel, a.to_base());
                            }
                            Err(e) => summary.errors.push(format!("{}/{}: {}", folder_key, rel, e)),
                        },
                    },
                    (None, None, Some(p)) => match p {
                        TreeNode::Dir => {
                            if let Err(e) = fs::create_dir_all(&app_path) {
                                summary.errors.push(format!("{}/{}: {}", folder_key, rel, e));
                            } else {
                                next_base.insert(rel, p.to_base());
                            }
                        }
                        TreeNode::File { .. } => match copy_file_creating_parents(&phone_path, &app_path) {
                            Ok(()) => {
                                summary.copied_to_app += 1;
                                next_base.insert(rel, p.to_base());
                            }
                            Err(e) => summary.errors.push(format!("{}/{}: {}", folder_key, rel, e)),
                        },
                    },
                    (None, Some(a), Some(p)) => {
                        new_conflicts.push(make_conflict(
                            folder_key,
                            project_name,
                            &rel,
                            "both_added",
                            Some(a),
                            Some(p),
                        ));
                    }
                    (Some(b), Some(a), Some(p)) => {
                        let a_same = a.matches_base(b);
                        let p_same = p.matches_base(b);
                        if a_same && !p_same {
                            if let TreeNode::File { .. } = p {
                                archive_file_to_history(app_root, &rel, &app_path, "sync_update");
                                match copy_file_creating_parents(&phone_path, &app_path) {
                                    Ok(()) => {
                                        summary.updated_on_app += 1;
                                        next_base.insert(rel, p.to_base());
                                    }
                                    Err(e) => summary.errors.push(format!("{}/{}: {}", folder_key, rel, e)),
                                }
                            }
                        } else if p_same && !a_same {
                            if let TreeNode::File { .. } = a {
                                match copy_file_creating_parents(&app_path, &phone_path) {
                                    Ok(()) => {
                                        summary.updated_on_phone += 1;
                                        next_base.insert(rel, a.to_base());
                                    }
                                    Err(e) => summary.errors.push(format!("{}/{}: {}", folder_key, rel, e)),
                                }
                            }
                        } else {
                            new_conflicts.push(make_conflict(
                                folder_key,
                                project_name,
                                &rel,
                                "both_modified",
                                Some(a),
                                Some(p),
                            ));
                        }
                    }
                    (Some(b), Some(a), None) => {
                        if a.matches_base(b) {
                            if !b.is_dir {
                                *project_del_counts.entry(folder_key.clone()).or_insert(0) += 1;
                            }
                            proposed_deletions.push((
                                PendingDeletion {
                                    project_id: folder_key.clone(),
                                    project_name: project_name.clone(),
                                    rel_path: rel,
                                    target_side: "app".into(),
                                    is_dir: b.is_dir,
                                    size_bytes: a.size(),
                                },
                                app_path,
                                phone_path,
                            ));
                        } else {
                            if matches!(a, TreeNode::Dir) {
                                conflicted_dirs.push(rel.clone());
                            }
                            new_conflicts.push(make_conflict(
                                folder_key,
                                project_name,
                                &rel,
                                "delete_vs_change",
                                Some(a),
                                None,
                            ));
                        }
                    }
                    (Some(b), None, Some(p)) => {
                        if p.matches_base(b) {
                            if !b.is_dir {
                                *project_del_counts.entry(folder_key.clone()).or_insert(0) += 1;
                            }
                            proposed_deletions.push((
                                PendingDeletion {
                                    project_id: folder_key.clone(),
                                    project_name: project_name.clone(),
                                    rel_path: rel,
                                    target_side: "phone".into(),
                                    is_dir: b.is_dir,
                                    size_bytes: p.size(),
                                },
                                app_path,
                                phone_path,
                            ));
                        } else {
                            if matches!(p, TreeNode::Dir) {
                                conflicted_dirs.push(rel.clone());
                            }
                            new_conflicts.push(make_conflict(
                                folder_key,
                                project_name,
                                &rel,
                                "delete_vs_change",
                                None,
                                Some(p),
                            ));
                        }
                    }
                }
            }

            st.baselines.insert(folder_key.clone(), next_base);
        }

        // Check mass-deletion threshold across total files and per project ratio.
        let total_file_deletions = proposed_deletions.iter().filter(|(d, _, _)| !d.is_dir).count();
        let ratio_triggered = project_del_counts.iter().any(|(k, &del)| {
            let base = project_base_counts.get(k).copied().unwrap_or(0);
            base >= MASS_DELETE_MIN_BASE_FILES && del * 2 >= base
        });
        let is_mass_delete = total_file_deletions >= MASS_DELETE_COUNT_THRESHOLD || ratio_triggered;

        if is_mass_delete && !allow_mass_delete {
            summary.mass_delete_prompt = true;
            summary.deletions_held = proposed_deletions.len();
            st.pending_deletions = proposed_deletions.into_iter().map(|(d, _, _)| d).collect();
        } else {
            // Apply deletions deepest-first so empty directories remove cleanly after files.
            proposed_deletions.sort_by(|a, b| {
                let da = a.0.rel_path.matches('/').count();
                let db = b.0.rel_path.matches('/').count();
                db.cmp(&da).then_with(|| a.0.is_dir.cmp(&b.0.is_dir))
            });
            for (del, app_path, phone_path) in proposed_deletions {
                let target = if del.target_side == "app" { &app_path } else { &phone_path };
                if let Some(proj_root) = project_root_by_key.get(&del.project_id) {
                    if !del.is_dir {
                        archive_file_to_history(proj_root, &del.rel_path, target, "sync_delete");
                    }
                }
                let rm_res = if del.is_dir {
                    if target.is_dir() {
                        remove_dir_no_follow(target)
                    } else {
                        Ok(())
                    }
                } else if target.exists() {
                    fs::remove_file(target)
                } else {
                    Ok(())
                };
                match rm_res {
                    Ok(()) => {
                        if del.target_side == "app" {
                            summary.deleted_on_app += 1;
                        } else {
                            summary.deleted_on_phone += 1;
                        }
                        if let Some(b) = st.baselines.get_mut(&del.project_id) {
                            b.remove(&del.rel_path);
                        }
                    }
                    Err(e) => {
                        // Only record error if a directory is genuinely non-empty due to kept/conflicted files.
                        if !(del.is_dir && target.is_dir()) {
                            summary.errors.push(format!("Delete {}/{}: {}", del.project_id, del.rel_path, e));
                        }
                    }
                }
            }
            st.pending_deletions.clear();
        }

        summary.conflicts_found = new_conflicts.len();
        summary.ok = summary.errors.is_empty();
        st.conflicts = new_conflicts;
        st.last_sync_ms = summary.timestamp_ms;
        st.last_error = if summary.errors.is_empty() {
            None
        } else {
            Some(summary.errors.join("\n"))
        };
        st.last_summary = Some(summary.clone());
        self.save_state(&st);

        self.diagnostics.record(
            if summary.ok { Severity::Info } else { Severity::Warn },
            "sync",
            format!(
                "Storage sync finished: +phone={} +app={} upd={} conflicts={} held_del={}",
                summary.copied_to_phone,
                summary.copied_to_app,
                summary.updated_on_app + summary.updated_on_phone,
                summary.conflicts_found,
                summary.deletions_held
            ),
            if summary.conflicts_found > 0 {
                Some("Open Storage folder to review and resolve conflicts without losing data.")
            } else {
                None
            },
        );

        drop(st);
        Ok(self.status(&phone_dir.display().to_string()))
    }

    pub fn conflict_detail(&self, conflict_id: &str) -> Result<ConflictDetail, String> {
        let st = self.state.lock().unwrap_or_else(|e| e.into_inner());
        let conflict = st
            .conflicts
            .iter()
            .find(|c| c.id == conflict_id)
            .cloned()
            .ok_or_else(|| "Conflict not found or already resolved.".to_string())?;
        let phone_dir = self.resolve_phone_dir(&st, "");
        let app_root = self.projects.workspace_root().join(&conflict.project_id);
        let phone_root = phone_dir.join(&conflict.project_id);
        let rel = validate_rel_path(&conflict.rel_path)?;
        let app_path = app_root.join(&rel);
        let phone_path = phone_root.join(&rel);

        let app_bytes = if app_path.is_file() && conflict.app_size <= MAX_DIFF_BYTES {
            fs::read(&app_path).ok()
        } else {
            None
        };
        let phone_bytes = if phone_path.is_file() && conflict.phone_size <= MAX_DIFF_BYTES {
            fs::read(&phone_path).ok()
        } else {
            None
        };

        let is_binary = app_bytes.as_deref().map(looks_binary).unwrap_or(false)
            || phone_bytes.as_deref().map(looks_binary).unwrap_or(false);

        let app_preview = match (&conflict.app_state[..], &app_bytes) {
            ("missing", _) => "(Deleted on app side)".into(),
            ("dir", _) => "(Folder on app side)".into(),
            (_, Some(b)) if !is_binary => preview_text(b),
            (_, _) if conflict.app_size > MAX_DIFF_BYTES => "(File too large for inline diff)".into(),
            _ => "(Binary file)".into(),
        };
        let phone_preview = match (&conflict.phone_state[..], &phone_bytes) {
            ("missing", _) => "(Deleted on phone side)".into(),
            ("dir", _) => "(Folder on phone side)".into(),
            (_, Some(b)) if !is_binary => preview_text(b),
            (_, _) if conflict.phone_size > MAX_DIFF_BYTES => "(File too large for inline diff)".into(),
            _ => "(Binary file)".into(),
        };

        let diff = if !is_binary {
            match (&app_bytes, &phone_bytes) {
                (Some(a), Some(p)) => unified_line_diff(
                    &format!("app/{}", rel),
                    &format!("phone/{}", rel),
                    &String::from_utf8_lossy(a),
                    &String::from_utf8_lossy(p),
                ),
                (Some(a), None) => unified_line_diff(
                    &format!("app/{}", rel),
                    &format!("phone/{} ({})", rel, conflict.phone_state),
                    &String::from_utf8_lossy(a),
                    "",
                ),
                (None, Some(p)) => unified_line_diff(
                    &format!("app/{} ({})", rel, conflict.app_state),
                    &format!("phone/{}", rel),
                    "",
                    &String::from_utf8_lossy(p),
                ),
                (None, None) => format!(
                    "Conflict: {} — app is {}, phone is {}.",
                    conflict.kind, conflict.app_state, conflict.phone_state
                ),
            }
        } else {
            format!(
                "Binary or large file conflict ({}): app={} bytes, phone={} bytes.",
                conflict.kind, conflict.app_size, conflict.phone_size
            )
        };

        Ok(ConflictDetail {
            conflict,
            diff,
            app_preview,
            phone_preview,
            is_binary,
        })
    }

    pub fn resolve_conflict(
        &self,
        conflict_id: &str,
        resolution: &str,
    ) -> Result<SyncStatusSnapshot, String> {
        if !matches!(resolution, "keep_app" | "keep_phone" | "keep_both") {
            return Err(format!("Unknown conflict resolution '{}'.", resolution));
        }

        let mut st = self.state.lock().unwrap_or_else(|e| e.into_inner());
        let pos = st
            .conflicts
            .iter()
            .position(|c| c.id == conflict_id)
            .ok_or_else(|| "Conflict not found or already resolved.".to_string())?;
        let conflict = st.conflicts[pos].clone();
        let phone_dir = self.resolve_phone_dir(&st, "");
        let app_root = self.projects.workspace_root().join(&conflict.project_id);
        let phone_root = phone_dir.join(&conflict.project_id);
        let rel = validate_rel_path(&conflict.rel_path)?;
        let app_path = app_root.join(&rel);
        let phone_path = phone_root.join(&rel);

        self.apply_conflict_resolution(
            &mut st,
            &conflict,
            &app_root,
            &phone_root,
            &rel,
            &app_path,
            &phone_path,
            resolution,
        )?;

        st.conflicts.remove(pos);
        self.save_state(&st);
        drop(st);
        Ok(self.status(&phone_dir.display().to_string()))
    }

    pub fn resolve_all_conflicts(&self, resolution: &str) -> Result<SyncStatusSnapshot, String> {
        if !matches!(resolution, "keep_app" | "keep_phone" | "keep_both") {
            return Err(format!("Unknown conflict resolution '{}'.", resolution));
        }

        let mut st = self.state.lock().unwrap_or_else(|e| e.into_inner());
        let phone_dir = self.resolve_phone_dir(&st, "");
        let pending = std::mem::take(&mut st.conflicts);
        let mut remaining = Vec::new();
        let mut first_err: Option<String> = None;

        for conflict in pending {
            let app_root = self.projects.workspace_root().join(&conflict.project_id);
            let phone_root = phone_dir.join(&conflict.project_id);
            let Ok(rel) = validate_rel_path(&conflict.rel_path) else {
                remaining.push(conflict);
                continue;
            };
            let app_path = app_root.join(&rel);
            let phone_path = phone_root.join(&rel);
            if let Err(e) = self.apply_conflict_resolution(
                &mut st,
                &conflict,
                &app_root,
                &phone_root,
                &rel,
                &app_path,
                &phone_path,
                resolution,
            ) {
                if first_err.is_none() {
                    first_err = Some(e);
                }
                remaining.push(conflict);
            }
        }
        st.conflicts = remaining;
        st.last_error = first_err.clone();
        self.save_state(&st);
        if let Some(err) = first_err {
            return Err(err);
        }
        drop(st);
        Ok(self.status(&phone_dir.display().to_string()))
    }

    #[allow(clippy::too_many_arguments)]
    fn apply_conflict_resolution(
        &self,
        st: &mut PersistedSyncState,
        conflict: &SyncConflict,
        app_root: &Path,
        phone_root: &Path,
        rel: &str,
        app_path: &Path,
        phone_path: &Path,
        resolution: &str,
    ) -> Result<(), String> {
        let base_map = st.baselines.entry(conflict.project_id.clone()).or_default();

        match resolution {
            "keep_app" => {
                // Save phone's losing version to app Local history first.
                if phone_path.is_file() {
                    archive_file_to_history(app_root, rel, phone_path, "sync_conflict_phone");
                } else if phone_path.is_dir() {
                    archive_dir_to_history(app_root, rel, phone_path, "sync_conflict_phone");
                }
                mirror_side(app_path, phone_path)?;
            }
            "keep_phone" => {
                // Save app's losing version to app Local history first.
                if app_path.is_file() {
                    archive_file_to_history(app_root, rel, app_path, "sync_conflict_app");
                } else if app_path.is_dir() {
                    archive_dir_to_history(app_root, rel, app_path, "sync_conflict_app");
                }
                mirror_side(phone_path, app_path)?;
            }
            "keep_both" => {
                let app_exists = app_path.exists();
                let phone_exists = phone_path.exists();
                match (app_exists, phone_exists) {
                    (true, true) => {
                        // Archive phone copy to Local history as extra safety, and copy phone version alongside app version on both sides.
                        if phone_path.is_file() {
                            archive_file_to_history(app_root, rel, phone_path, "sync_conflict_phone");
                        } else if phone_path.is_dir() {
                            archive_dir_to_history(app_root, rel, phone_path, "sync_conflict_phone");
                        }
                        let copy_rel = unique_conflict_copy_rel(app_root, phone_root, rel, "phone-conflict");
                        let copy_app = app_root.join(&copy_rel);
                        let copy_phone = phone_root.join(&copy_rel);
                        mirror_side(phone_path, &copy_app)?;
                        mirror_side(&copy_app, &copy_phone)?;
                        mirror_side(app_path, phone_path)?;
                        record_base_for_path(base_map, &copy_rel, &copy_app);
                    }
                    (true, false) => {
                        // Restore surviving app side to phone.
                        mirror_side(app_path, phone_path)?;
                    }
                    (false, true) => {
                        // Restore surviving phone side to app.
                        mirror_side(phone_path, app_path)?;
                    }
                    (false, false) => {}
                }
            }
            _ => return Err("Unsupported conflict resolution.".into()),
        }

        // Update baseline entry (and descendants if directory).
        base_map.retain(|k, _| k != rel && !is_ancestor_of(rel, k));
        record_base_for_path(base_map, rel, app_path);
        Ok(())
    }

    /// Cancels held mass deletions by restoring missing files from the surviving side.
    pub fn restore_pending_deletions(&self) -> Result<SyncStatusSnapshot, String> {
        let mut st = self.state.lock().unwrap_or_else(|e| e.into_inner());
        let phone_dir = self.resolve_phone_dir(&st, "");
        let deletions = std::mem::take(&mut st.pending_deletions);
        let mut errors = Vec::new();

        for del in deletions {
            let app_root = self.projects.workspace_root().join(&del.project_id);
            let phone_root = phone_dir.join(&del.project_id);
            let Ok(rel) = validate_rel_path(&del.rel_path) else { continue };
            let app_path = app_root.join(&rel);
            let phone_path = phone_root.join(&rel);

            let (src, dst) = if del.target_side == "app" {
                (&app_path, &phone_path)
            } else {
                (&phone_path, &app_path)
            };
            if src.exists() && !dst.exists() {
                if let Err(e) = mirror_side(src, dst) {
                    errors.push(format!("Restore {}/{}: {}", del.project_id, rel, e));
                }
            }
        }
        st.last_error = if errors.is_empty() {
            None
        } else {
            Some(errors.join("\n"))
        };
        self.save_state(&st);
        drop(st);
        Ok(self.status(&phone_dir.display().to_string()))
    }
}

fn make_conflict(
    folder_key: &str,
    project_name: &str,
    rel: &str,
    kind: &str,
    app_node: Option<&TreeNode>,
    phone_node: Option<&TreeNode>,
) -> SyncConflict {
    SyncConflict {
        id: conflict_id_for(folder_key, rel),
        project_id: folder_key.to_string(),
        project_name: project_name.to_string(),
        rel_path: rel.to_string(),
        kind: kind.to_string(),
        app_state: app_node.map(|n| n.kind_str()).unwrap_or("missing").to_string(),
        phone_state: phone_node.map(|n| n.kind_str()).unwrap_or("missing").to_string(),
        app_size: app_node.map(|n| n.size()).unwrap_or(0),
        phone_size: phone_node.map(|n| n.size()).unwrap_or(0),
        app_modified_ms: app_node.map(|n| n.modified_ms()).unwrap_or(0),
        phone_modified_ms: phone_node.map(|n| n.modified_ms()).unwrap_or(0),
        app_sha256: app_node.and_then(|n| n.sha256()),
        phone_sha256: phone_node.and_then(|n| n.sha256()),
        detected_at_ms: now_ms(),
    }
}

fn mirror_side(src: &Path, dst: &Path) -> Result<(), String> {
    if !src.exists() {
        if dst.is_file() {
            fs::remove_file(dst).map_err(|e| format!("Remove failed {}: {}", dst.display(), e))?;
        } else if dst.is_dir() {
            remove_dir_no_follow(dst).map_err(|e| format!("Remove dir failed {}: {}", dst.display(), e))?;
        }
        return Ok(());
    }
    if src.is_dir() {
        if dst.is_file() {
            fs::remove_file(dst).map_err(|e| format!("Remove file failed {}: {}", dst.display(), e))?;
        }
        copy_dir_filtered(src, dst)
    } else {
        copy_file_creating_parents(src, dst)
    }
}

fn record_base_for_path(
    base_map: &mut BTreeMap<String, SyncBaseEntry>,
    rel: &str,
    path: &Path,
) {
    let Ok(meta) = fs::symlink_metadata(path) else { return };
    if meta.file_type().is_symlink() {
        return;
    }
    if meta.is_file() {
        if let Ok(hash) = sha256_file_stream(path) {
            base_map.insert(
                rel.to_string(),
                SyncBaseEntry {
                    is_dir: false,
                    sha256: hash,
                    size_bytes: meta.len(),
                    modified_ms: modified_ms_of(&meta),
                },
            );
        }
    } else if meta.is_dir() {
        base_map.insert(
            rel.to_string(),
            SyncBaseEntry {
                is_dir: true,
                sha256: String::new(),
                size_bytes: 0,
                modified_ms: 0,
            },
        );
        let sub = scan_project_tree(path);
        for (k, node) in sub {
            base_map.insert(format!("{}/{}", rel, k), node.to_base());
        }
    }
}

fn preview_text(bytes: &[u8]) -> String {
    let slice = &bytes[..bytes.len().min(PREVIEW_MAX_BYTES)];
    let mut s = String::from_utf8_lossy(slice).into_owned();
    if bytes.len() > PREVIEW_MAX_BYTES {
        s.push_str("\n…(truncated)");
    }
    s
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::arch::ArchCapabilities;
    use crate::linux::{LinuxEngine, LinuxPaths};
    use crate::search_history::history_list;
    use std::sync::atomic::{AtomicU64, Ordering};

    static TEST_SEQ: AtomicU64 = AtomicU64::new(1);

    struct Fixture {
        base: PathBuf,
        files_dir: PathBuf,
        phone_dir: PathBuf,
        projects: Arc<ProjectManager>,
        engine: StorageSyncEngine,
    }

    impl Fixture {
        fn new() -> Self {
            let seq = TEST_SEQ.fetch_add(1, Ordering::Relaxed);
            let base = std::env::temp_dir().join(format!(
                "sora_sync_test_{}_{}",
                std::process::id(),
                seq
            ));
            let _ = fs::remove_dir_all(&base);
            let files_dir = base.join("files");
            let cache_dir = base.join("cache");
            let libs_dir = base.join("libs");
            let phone_dir = base.join("SoraIDE-Projects");
            fs::create_dir_all(files_dir.join("projects")).unwrap();
            fs::create_dir_all(&cache_dir).unwrap();
            fs::create_dir_all(&libs_dir).unwrap();
            fs::create_dir_all(&phone_dir).unwrap();

            let caps = ArchCapabilities::detect("arm64-v8a", true);
            let diag = Arc::new(DiagnosticsLog::new());
            let linux = Arc::new(LinuxEngine::new(
                LinuxPaths {
                    files_dir: files_dir.clone(),
                    cache_dir: cache_dir.clone(),
                    native_lib_dir: libs_dir,
                },
                caps,
                diag.clone(),
            ));
            let projects = Arc::new(ProjectManager::new(
                files_dir.clone(),
                cache_dir,
                linux,
                diag.clone(),
            ));
            let engine = StorageSyncEngine::new(files_dir.clone(), projects.clone(), diag);
            Self {
                base,
                files_dir,
                phone_dir,
                projects,
                engine,
            }
        }

        fn app_proj(&self, id: &str) -> PathBuf {
            self.files_dir.join("projects").join(id)
        }

        fn phone_proj(&self, id: &str) -> PathBuf {
            self.phone_dir.join(id)
        }

        fn pstr(&self) -> String {
            self.phone_dir.display().to_string()
        }
    }

    impl Drop for Fixture {
        fn drop(&mut self) {
            let _ = fs::remove_dir_all(&self.base);
        }
    }

    #[test]
    fn initial_two_way_sync_and_exclusions() {
        let fx = Fixture::new();
        let app_dir = fx.app_proj("alpha");
        fs::create_dir_all(app_dir.join("src")).unwrap();
        fs::create_dir_all(app_dir.join("build")).unwrap();
        fs::create_dir_all(app_dir.join(".soraide/history")).unwrap();
        fs::write(app_dir.join("settings.gradle.kts"), "rootProject.name = \"Alpha\"\n").unwrap();
        fs::write(app_dir.join("src/Main.kt"), "fun main() {}\n").unwrap();
        fs::write(app_dir.join("build/out.apk"), b"skip").unwrap();
        fs::write(app_dir.join(".soraide/history/index.jsonl"), "{}").unwrap();
        fs::write(app_dir.join("local.properties"), "sdk.dir=/x\n").unwrap();

        let ext_phone = fx.phone_proj("beta");
        fs::create_dir_all(&ext_phone).unwrap();
        fs::write(ext_phone.join("settings.gradle.kts"), "rootProject.name = \"Beta\"\n").unwrap();
        fs::write(ext_phone.join("README.md"), "# Beta\n").unwrap();

        let st = fx.engine.sync_now(&fx.pstr(), false).unwrap();
        assert!(st.conflicts.is_empty());
        assert!(fx.phone_proj("alpha").join("src/Main.kt").is_file());
        assert!(!fx.phone_proj("alpha").join("build/out.apk").exists());
        assert!(!fx.phone_proj("alpha").join(".soraide").exists());
        assert!(!fx.phone_proj("alpha").join("local.properties").exists());
        assert!(fx.app_proj("beta").join("README.md").is_file());
        assert_eq!(st.last_summary.unwrap().imported_projects, 1);
        assert!(fx.projects.list("", "", "name").iter().any(|p| p.name == "beta"));
    }

    #[test]
    fn detects_and_resolves_all_four_conflict_types_losslessly() {
        let fx = Fixture::new();
        let app = fx.app_proj("demo");
        fs::create_dir_all(&app).unwrap();
        fs::write(app.join("mod.txt"), "base\n").unwrap();
        fs::write(app.join("delchg.txt"), "base-del\n").unwrap();
        fs::write(app.join("keep_me.txt"), "same\n").unwrap();
        fs::write(app.join("swap"), "base-file\n").unwrap();

        // First baseline sync.
        let s0 = fx.engine.sync_now(&fx.pstr(), false).unwrap();
        assert!(s0.conflicts.is_empty());
        let phone = fx.phone_proj("demo");

        // 1. both_modified
        fs::write(app.join("mod.txt"), "app-edit\n").unwrap();
        fs::write(phone.join("mod.txt"), "phone-edit\n").unwrap();
        // 2. both_added
        fs::write(app.join("added.txt"), "app-add\n").unwrap();
        fs::write(phone.join("added.txt"), "phone-add\n").unwrap();
        // 3. delete_vs_change
        fs::remove_file(app.join("delchg.txt")).unwrap();
        fs::write(phone.join("delchg.txt"), "phone-updated\n").unwrap();
        // 4. file_vs_folder
        fs::write(app.join("swap"), "app-file-version\n").unwrap();
        fs::remove_file(phone.join("swap")).unwrap();
        fs::create_dir_all(phone.join("swap")).unwrap();
        fs::write(phone.join("swap/nested.txt"), "phone-folder-file\n").unwrap();

        let s1 = fx.engine.sync_now(&fx.pstr(), false).unwrap();
        assert_eq!(s1.conflicts.len(), 4);
        let kinds: BTreeSet<&str> = s1.conflicts.iter().map(|c| c.kind.as_str()).collect();
        assert!(kinds.contains("both_modified"));
        assert!(kinds.contains("both_added"));
        assert!(kinds.contains("delete_vs_change"));
        assert!(kinds.contains("file_vs_folder"));

        // Neither side was clobbered before user resolution!
        assert_eq!(fs::read_to_string(app.join("mod.txt")).unwrap(), "app-edit\n");
        assert_eq!(fs::read_to_string(phone.join("mod.txt")).unwrap(), "phone-edit\n");
        assert!(!app.join("delchg.txt").exists());
        assert_eq!(fs::read_to_string(phone.join("delchg.txt")).unwrap(), "phone-updated\n");
        assert!(app.join("swap").is_file());
        assert!(phone.join("swap/nested.txt").is_file());

        // Inspect diff on both_modified
        let mod_c = s1.conflicts.iter().find(|c| c.rel_path == "mod.txt").unwrap();
        let detail = fx.engine.conflict_detail(&mod_c.id).unwrap();
        assert!(detail.diff.contains("-app-edit"));
        assert!(detail.diff.contains("+phone-edit"));

        // Resolve both_modified -> keep_both
        fx.engine.resolve_conflict(&mod_c.id, "keep_both").unwrap();
        assert_eq!(fs::read_to_string(app.join("mod.txt")).unwrap(), "app-edit\n");
        assert_eq!(fs::read_to_string(phone.join("mod.txt")).unwrap(), "app-edit\n");
        assert_eq!(fs::read_to_string(app.join("mod-phone-conflict.txt")).unwrap(), "phone-edit\n");
        assert_eq!(fs::read_to_string(phone.join("mod-phone-conflict.txt")).unwrap(), "phone-edit\n");
        assert!(!history_list(&app.display().to_string(), Some("mod.txt")).is_empty());

        // Resolve both_added -> keep_phone (saves app losing version to Local history)
        let add_c = s1.conflicts.iter().find(|c| c.rel_path == "added.txt").unwrap();
        fx.engine.resolve_conflict(&add_c.id, "keep_phone").unwrap();
        assert_eq!(fs::read_to_string(app.join("added.txt")).unwrap(), "phone-add\n");
        assert!(history_list(&app.display().to_string(), Some("added.txt"))
            .iter()
            .any(|h| h.reason == "sync_conflict_app"));

        // Resolve delete_vs_change -> keep_phone (restores phone edit to app)
        let del_c = s1.conflicts.iter().find(|c| c.rel_path == "delchg.txt").unwrap();
        fx.engine.resolve_conflict(&del_c.id, "keep_phone").unwrap();
        assert_eq!(fs::read_to_string(app.join("delchg.txt")).unwrap(), "phone-updated\n");

        // Resolve file_vs_folder -> keep_app (archives phone's nested.txt into Local history!)
        let swap_c = s1.conflicts.iter().find(|c| c.rel_path == "swap").unwrap();
        let final_st = fx.engine.resolve_conflict(&swap_c.id, "keep_app").unwrap();
        assert!(final_st.conflicts.is_empty());
        assert!(phone.join("swap").is_file());
        assert_eq!(fs::read_to_string(phone.join("swap")).unwrap(), "app-file-version\n");
        assert!(!history_list(&app.display().to_string(), Some("swap/nested.txt")).is_empty());
    }

    #[test]
    fn mass_deletion_pauses_then_restores_or_applies() {
        let fx = Fixture::new();
        let app = fx.app_proj("big");
        fs::create_dir_all(&app).unwrap();
        for i in 0..12 {
            fs::write(app.join(format!("f{}.txt", i)), format!("content-{}\n", i)).unwrap();
        }
        fx.engine.sync_now(&fx.pstr(), false).unwrap();
        let phone = fx.phone_proj("big");
        for i in 0..11 {
            fs::remove_file(phone.join(format!("f{}.txt", i))).unwrap();
        }

        // Default sync pauses mass deletion.
        let held = fx.engine.sync_now(&fx.pstr(), false).unwrap();
        assert!(held.last_summary.as_ref().unwrap().mass_delete_prompt);
        assert_eq!(held.pending_deletions.len(), 11);
        assert!(app.join("f0.txt").is_file());

        // Restore brings deleted phone files back.
        let restored = fx.engine.restore_pending_deletions().unwrap();
        assert!(restored.pending_deletions.is_empty());
        assert!(phone.join("f0.txt").is_file());

        // Delete again and explicitly confirm mass deletion.
        for i in 0..11 {
            fs::remove_file(phone.join(format!("f{}.txt", i))).unwrap();
        }
        let confirmed = fx.engine.sync_now(&fx.pstr(), true).unwrap();
        assert!(confirmed.pending_deletions.is_empty());
        assert!(!app.join("f0.txt").exists());
        assert!(app.join("f11.txt").is_file());
        // Deleted files are archived in Local history.
        assert!(!history_list(&app.display().to_string(), Some("f0.txt")).is_empty());
    }

    #[cfg(unix)]
    #[test]
    fn skips_symlinks_and_detects_external_projects() {
        use std::os::unix::fs::symlink;
        let fx = Fixture::new();
        let app = fx.app_proj("safe");
        fs::create_dir_all(&app).unwrap();
        let secret = fx.base.join("outside.txt");
        fs::write(&secret, "do-not-sync").unwrap();
        symlink(&secret, app.join("leak.txt")).unwrap();
        fs::write(app.join("ok.txt"), "safe").unwrap();

        let ext_dir = fx.phone_dir.join("ext-only");
        fs::create_dir_all(&ext_dir).unwrap();
        fs::write(ext_dir.join("settings.gradle.kts"), "rootProject.name = \"Ext\"\n").unwrap();
        fx.projects.register_folder(&ext_dir.display().to_string()).unwrap();

        let st = fx.engine.sync_now(&fx.pstr(), false).unwrap();
        assert!(fx.phone_proj("safe").join("ok.txt").is_file());
        assert!(!fx.phone_proj("safe").join("leak.txt").exists());
        assert!(!fx.app_proj("ext-only").exists());
        assert!(st.external_only_projects.iter().any(|n| n == "ext-only"));
    }
}
