use crate::linux::remove_dir_no_follow;
use serde::{Deserialize, Serialize};
use sha2::{Digest, Sha256};
use std::fs;
use std::io;
use std::path::Path;
use std::time::UNIX_EPOCH;

pub const MAX_TEXT_FILE_BYTES: u64 = 2 * 1024 * 1024; // 2 MB limit per master prompt section 6

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct FsEntry {
    pub name: String,
    pub path: String,
    pub is_dir: bool,
    pub size_bytes: u64,
    pub modified_ms: u64,
    pub is_hidden: bool,
    pub extension: String,
    pub is_image: bool,
    pub is_too_large: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct FileReadResult {
    pub ok: bool,
    pub path: String,
    pub content: String,
    pub sha256: String,
    pub modified_ms: u64,
    pub language_id: String,
    pub is_image: bool,
    pub is_binary: bool,
    pub is_too_large: bool,
    pub error: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct FileWriteResult {
    pub ok: bool,
    pub conflict: Option<String>, // "modified" | "deleted"
    pub disk_sha256: Option<String>,
    pub disk_content: Option<String>,
    pub new_sha256: Option<String>,
    pub modified_ms: u64,
    pub error: Option<String>,
}

pub fn sha256_bytes(data: &[u8]) -> String {
    hex::encode(Sha256::digest(data))
}

fn modified_ms_of(meta: &fs::Metadata) -> u64 {
    meta.modified()
        .ok()
        .and_then(|t| t.duration_since(UNIX_EPOCH).ok())
        .map(|d| d.as_millis() as u64)
        .unwrap_or(0)
}

fn is_image_ext(ext: &str) -> bool {
    matches!(ext, "png" | "jpg" | "jpeg" | "webp" | "gif" | "bmp")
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

pub fn validate_entry_name(name: &str) -> Result<String, String> {
    let t = name.trim();
    if t.is_empty() || t == "." || t == ".." {
        return Err("Invalid file or folder name.".into());
    }
    if t.contains('/') || t.contains('\\') || t.contains('\0') {
        return Err("Name cannot contain path separators or NUL bytes.".into());
    }
    Ok(t.to_string())
}

pub fn list_dir(
    dir_path: &str,
    filter: &str,
    sort_by: &str,
    show_hidden: bool,
) -> Result<Vec<FsEntry>, String> {
    let dir = Path::new(dir_path);
    if !dir.is_dir() {
        return Err(format!("Directory not found: {}", dir_path));
    }
    let q = filter.trim().to_ascii_lowercase();
    let mut entries = Vec::new();
    for item in fs::read_dir(dir).map_err(|e| format!("Cannot read folder: {}", e))?.flatten() {
        let name = item.file_name().to_string_lossy().to_string();
        let is_hidden = name.starts_with('.');
        if !show_hidden && is_hidden {
            continue;
        }
        if !q.is_empty() && !name.to_ascii_lowercase().contains(&q) {
            continue;
        }
        let path = item.path();
        let Ok(meta) = fs::symlink_metadata(&path) else { continue };
        let is_dir = meta.is_dir();
        let ext = path
            .extension()
            .and_then(|s| s.to_str())
            .unwrap_or("")
            .to_ascii_lowercase();
        let size_bytes = if is_dir { 0 } else { meta.len() };
        entries.push(FsEntry {
            name,
            path: path.display().to_string(),
            is_dir,
            size_bytes,
            modified_ms: modified_ms_of(&meta),
            is_hidden,
            is_image: !is_dir && is_image_ext(&ext),
            is_too_large: !is_dir && size_bytes > MAX_TEXT_FILE_BYTES,
            extension: ext,
        });
    }
    entries.sort_by(|a, b| {
        b.is_dir.cmp(&a.is_dir).then_with(|| match sort_by {
            "date" => b.modified_ms.cmp(&a.modified_ms),
            "size" => b.size_bytes.cmp(&a.size_bytes),
            _ => a.name.to_ascii_lowercase().cmp(&b.name.to_ascii_lowercase()),
        })
    });
    Ok(entries)
}

pub fn stat_entry(path_str: &str) -> Result<FsEntry, String> {
    let p = Path::new(path_str);
    let meta = fs::symlink_metadata(p).map_err(|e| e.to_string())?;
    let name = p
        .file_name()
        .map(|s| s.to_string_lossy().to_string())
        .unwrap_or_else(|| path_str.to_string());
    let is_dir = meta.is_dir();
    let ext = p
        .extension()
        .and_then(|s| s.to_str())
        .unwrap_or("")
        .to_ascii_lowercase();
    let size_bytes = if is_dir { 0 } else { meta.len() };
    Ok(FsEntry {
        is_hidden: name.starts_with('.'),
        name,
        path: p.display().to_string(),
        is_dir,
        size_bytes,
        modified_ms: modified_ms_of(&meta),
        is_image: !is_dir && is_image_ext(&ext),
        is_too_large: !is_dir && size_bytes > MAX_TEXT_FILE_BYTES,
        extension: ext,
    })
}

pub fn create_file(parent: &str, name: &str) -> Result<String, String> {
    let valid = validate_entry_name(name)?;
    let target = Path::new(parent).join(valid);
    if target.exists() {
        return Err("A file or folder with that name already exists.".into());
    }
    fs::write(&target, "").map_err(|e| e.to_string())?;
    Ok(target.display().to_string())
}

pub fn create_dir(parent: &str, name: &str) -> Result<String, String> {
    let valid = validate_entry_name(name)?;
    let target = Path::new(parent).join(valid);
    if target.exists() {
        return Err("A file or folder with that name already exists.".into());
    }
    fs::create_dir_all(&target).map_err(|e| e.to_string())?;
    Ok(target.display().to_string())
}

pub fn rename_entry(path_str: &str, new_name: &str) -> Result<String, String> {
    let valid = validate_entry_name(new_name)?;
    let src = Path::new(path_str);
    let parent = src.parent().ok_or_else(|| "Cannot rename root directory.".to_string())?;
    let dest = parent.join(valid);
    if dest.exists() {
        return Err("Target name already exists.".into());
    }
    fs::rename(src, &dest).map_err(|e| e.to_string())?;
    Ok(dest.display().to_string())
}

pub fn copy_entry(src_str: &str, dest_dir_str: &str) -> Result<String, String> {
    let src = Path::new(src_str);
    let dest_dir = Path::new(dest_dir_str);
    let name = src.file_name().ok_or_else(|| "Invalid source path.".to_string())?;
    let mut dest = dest_dir.join(name);
    if src == dest {
        dest = dest_dir.join(format!("{}_copy", name.to_string_lossy()));
    }
    if src.is_dir() && dest.starts_with(src) {
        return Err("Cannot copy a folder into itself.".into());
    }
    if src.is_dir() {
        copy_recursive(src, &dest).map_err(|e| e.to_string())?;
    } else {
        fs::create_dir_all(dest_dir).map_err(|e| e.to_string())?;
        fs::copy(src, &dest).map_err(|e| e.to_string())?;
    }
    Ok(dest.display().to_string())
}

pub fn move_entry(src_str: &str, dest_dir_str: &str) -> Result<String, String> {
    let src = Path::new(src_str);
    let dest_dir = Path::new(dest_dir_str);
    let name = src.file_name().ok_or_else(|| "Invalid source path.".to_string())?;
    let dest = dest_dir.join(name);
    if src.is_dir() && dest.starts_with(src) {
        return Err("Cannot move a folder into itself.".into());
    }
    if fs::rename(src, &dest).is_ok() {
        return Ok(dest.display().to_string());
    }
    copy_entry(src_str, dest_dir_str)?;
    remove_dir_no_follow(src).map_err(|e| e.to_string())?;
    Ok(dest.display().to_string())
}

pub fn delete_entry(path_str: &str) -> Result<(), String> {
    remove_dir_no_follow(Path::new(path_str)).map_err(|e| e.to_string())
}

pub fn copy_recursive(src: &Path, dest: &Path) -> io::Result<()> {
    fs::create_dir_all(dest)?;
    for entry in fs::read_dir(src)? {
        let entry = entry?;
        let p = entry.path();
        let target = dest.join(entry.file_name());
        let meta = fs::symlink_metadata(&p)?;
        if meta.file_type().is_symlink() {
            continue;
        }
        if meta.is_dir() {
            copy_recursive(&p, &target)?;
        } else {
            fs::copy(&p, &target)?;
        }
    }
    Ok(())
}

/// Reads a file safely for the editor, enforcing the 2 MB limit, image routing,
/// and binary file detection.
pub fn read_text_file(path_str: &str) -> FileReadResult {
    let p = Path::new(path_str);
    let language_id = detect_language(path_str);
    let ext = p
        .extension()
        .and_then(|s| s.to_str())
        .unwrap_or("")
        .to_ascii_lowercase();
    let base = FileReadResult {
        ok: false,
        path: path_str.to_string(),
        content: String::new(),
        sha256: String::new(),
        modified_ms: 0,
        language_id,
        is_image: is_image_ext(&ext),
        is_binary: false,
        is_too_large: false,
        error: None,
    };
    if is_image_ext(&ext) {
        return FileReadResult { ok: true, ..base };
    }
    let meta = match fs::metadata(p) {
        Ok(m) => m,
        Err(e) => return FileReadResult { error: Some(format!("Cannot open file: {}", e)), ..base },
    };
    if meta.is_dir() {
        return FileReadResult { error: Some("Path is a directory.".into()), ..base };
    }
    if meta.len() > MAX_TEXT_FILE_BYTES {
        return FileReadResult {
            is_too_large: true,
            error: Some("Files larger than 2 MB cannot be opened in the editor.".into()),
            ..base
        };
    }
    let bytes = match fs::read(p) {
        Ok(b) => b,
        Err(e) => return FileReadResult { error: Some(format!("Read error: {}", e)), ..base },
    };
    if looks_binary(&bytes) {
        return FileReadResult {
            is_binary: true,
            error: Some("Binary files cannot be opened in the text editor.".into()),
            ..base
        };
    }
    let content = String::from_utf8_lossy(&bytes).into_owned();
    FileReadResult {
        ok: true,
        sha256: sha256_bytes(content.as_bytes()),
        modified_ms: modified_ms_of(&meta),
        content,
        ..base
    }
}

/// Writes text back to disk with external-change / deletion conflict detection.
/// Never overwrites silently if `expected_sha256` does not match disk unless `force = true`.
pub fn write_text_file(
    path_str: &str,
    content: &str,
    expected_sha256: Option<&str>,
    force: bool,
) -> FileWriteResult {
    let p = Path::new(path_str);
    if !force {
        if let Some(expected) = expected_sha256.filter(|s| !s.is_empty()) {
            if !p.exists() {
                return FileWriteResult {
                    ok: false,
                    conflict: Some("deleted".into()),
                    disk_sha256: None,
                    disk_content: None,
                    new_sha256: None,
                    modified_ms: 0,
                    error: Some("File was deleted outside the editor.".into()),
                };
            }
            if let Ok(disk_bytes) = fs::read(p) {
                let disk_text = String::from_utf8_lossy(&disk_bytes).into_owned();
                let disk_hash = sha256_bytes(disk_text.as_bytes());
                if disk_hash != expected {
                    return FileWriteResult {
                        ok: false,
                        conflict: Some("modified".into()),
                        disk_sha256: Some(disk_hash),
                        disk_content: Some(disk_text),
                        new_sha256: None,
                        modified_ms: fs::metadata(p).map(|m| modified_ms_of(&m)).unwrap_or(0),
                        error: Some("File changed outside the editor.".into()),
                    };
                }
            }
        }
    }
    if let Some(parent) = p.parent() {
        if let Err(e) = fs::create_dir_all(parent) {
            return FileWriteResult {
                ok: false,
                conflict: None,
                disk_sha256: None,
                disk_content: None,
                new_sha256: None,
                modified_ms: 0,
                error: Some(e.to_string()),
            };
        }
    }
    crate::search_history::auto_snapshot_before_save(p);
    match fs::write(p, content.as_bytes()) {
        Ok(()) => FileWriteResult {
            ok: true,
            conflict: None,
            disk_sha256: None,
            disk_content: None,
            new_sha256: Some(sha256_bytes(content.as_bytes())),
            modified_ms: fs::metadata(p).map(|m| modified_ms_of(&m)).unwrap_or(0),
            error: None,
        },
        Err(e) => FileWriteResult {
            ok: false,
            conflict: None,
            disk_sha256: None,
            disk_content: None,
            new_sha256: None,
            modified_ms: 0,
            error: Some(e.to_string()),
        },
    }
}

/// Maps all 36 languages listed in master prompt section 6 by filename/extension.
pub fn detect_language(path_str: &str) -> String {
    let p = Path::new(path_str);
    let fname = p.file_name().and_then(|s| s.to_str()).unwrap_or("").to_ascii_lowercase();
    if fname == "dockerfile" || fname.starts_with("dockerfile.") {
        return "dockerfile".into();
    }
    if fname == "makefile" || fname == "gnumakefile" {
        return "makefile".into();
    }
    if fname == "cmakelists.txt" {
        return "cmake".into();
    }
    if fname == ".env" || fname.starts_with(".env.") {
        return "dotenv".into();
    }
    let ext = p.extension().and_then(|s| s.to_str()).unwrap_or("").to_ascii_lowercase();
    match ext.as_str() {
        "kt" | "kts" => "kotlin",
        "java" => "java",
        "c" | "cpp" | "cc" | "cxx" | "h" | "hpp" | "hxx" => "cpp",
        "xml" | "svg" => "xml",
        "gradle" | "groovy" => "groovy",
        "cmake" => "cmake",
        "json" => "json",
        "yaml" | "yml" => "yaml",
        "toml" => "toml",
        "md" | "markdown" => "markdown",
        "html" | "htm" => "html",
        "css" => "css",
        "scss" | "sass" => "scss",
        "js" | "mjs" | "cjs" | "jsx" => "javascript",
        "ts" | "mts" | "cts" | "tsx" => "typescript",
        "py" => "python",
        "go" => "go",
        "rs" => "rust",
        "dart" => "dart",
        "php" => "php",
        "rb" => "ruby",
        "swift" => "swift",
        "cs" => "csharp",
        "lua" => "lua",
        "sql" => "sql",
        "sh" | "bash" | "zsh" => "shell",
        "bat" | "cmd" => "batch",
        "ps1" | "psm1" => "powershell",
        "mk" => "makefile",
        "properties" => "properties",
        "ini" | "cfg" => "ini",
        "diff" | "patch" => "diff",
        "glsl" | "vert" | "frag" | "comp" => "glsl",
        _ => "plaintext",
    }
    .into()
}

pub fn comment_prefix(lang_id: &str) -> &'static str {
    match lang_id {
        "python" | "ruby" | "shell" | "yaml" | "toml" | "cmake" | "dockerfile" | "makefile"
        | "properties" | "ini" | "dotenv" | "powershell" => "# ",
        "lua" | "sql" => "-- ",
        "batch" => "REM ",
        "xml" | "html" | "markdown" => "<!-- ",
        _ => "// ",
    }
}

pub fn toggle_comment_lines(text: &str, start_line: usize, end_line: usize, lang_id: &str) -> String {
    let prefix = comment_prefix(lang_id);
    let close_suffix = if prefix == "<!-- " { " -->" } else { "" };
    let mut lines: Vec<String> = text.split('\n').map(String::from).collect();
    if lines.is_empty() {
        return text.to_string();
    }
    let lo = start_line.min(lines.len() - 1);
    let hi = end_line.min(lines.len() - 1).max(lo);
    let all_commented = (lo..=hi).all(|i| {
        let t = lines[i].trim_start();
        t.is_empty() || t.starts_with(prefix.trim())
    });
    for i in lo..=hi {
        if lines[i].trim().is_empty() {
            continue;
        }
        if all_commented {
            let trimmed = lines[i].trim_start();
            let indent = &lines[i][..lines[i].len() - trimmed.len()];
            let stripped = trimmed
                .strip_prefix(prefix)
                .or_else(|| trimmed.strip_prefix(prefix.trim()))
                .unwrap_or(trimmed);
            let final_body = if !close_suffix.is_empty() {
                stripped.strip_suffix(close_suffix).unwrap_or(stripped)
            } else {
                stripped
            };
            lines[i] = format!("{}{}", indent, final_body);
        } else {
            lines[i] = format!("{}{}{}", prefix, lines[i], close_suffix);
        }
    }
    lines.join("\n")
}

/// Formats JSON via serde_json and applies clean brace/XML indentation for source languages.
pub fn format_code(text: &str, lang_id: &str, tab_width: usize) -> String {
    let width = tab_width.clamp(2, 8);
    if lang_id == "json" {
        if let Ok(val) = serde_json::from_str::<serde_json::Value>(text) {
            if let Ok(pretty) = serde_json::to_string_pretty(&val) {
                return pretty;
            }
        }
    }
    let unit = " ".repeat(width);
    let mut depth: usize = 0;
    let mut out = Vec::new();
    for raw in text.lines() {
        let t = raw.trim();
        if t.is_empty() {
            out.push(String::new());
            continue;
        }
        if lang_id == "xml" || lang_id == "html" {
            if t.starts_with("</") {
                depth = depth.saturating_sub(1);
            }
            out.push(format!("{}{}", unit.repeat(depth), t));
            if t.starts_with('<')
                && !t.starts_with("</")
                && !t.starts_with("<?")
                && !t.starts_with("<!")
                && !t.ends_with("/>")
                && !t.contains("</")
            {
                depth += 1;
            }
        } else {
            if t.starts_with('}') || t.starts_with(']') || t.starts_with(')') {
                depth = depth.saturating_sub(1);
            }
            out.push(format!("{}{}", unit.repeat(depth), t));
            let opens = t.chars().filter(|c| matches!(c, '{' | '[')).count();
            let closes = t.chars().filter(|c| matches!(c, '}' | ']')).count();
            if opens > closes {
                depth += opens - closes;
            } else if closes > opens && !(t.starts_with('}') || t.starts_with(']')) {
                depth = depth.saturating_sub(closes - opens);
            }
        }
    }
    let mut joined = out.join("\n");
    if text.ends_with('\n') {
        joined.push('\n');
    }
    joined
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn enforces_2mb_limit_binary_rejection_and_conflict_guard() {
        let base = std::env::temp_dir().join(format!("sora_fs_test_{}", std::process::id()));
        let _ = fs::remove_dir_all(&base);
        fs::create_dir_all(&base).unwrap();

        let bin_file = base.join("bin.dat");
        fs::write(&bin_file, &[0u8, 1, 2, 3]).unwrap();
        let r_bin = read_text_file(&bin_file.display().to_string());
        assert!(r_bin.is_binary && !r_bin.ok);

        let big_file = base.join("huge.txt");
        fs::write(&big_file, vec![b'a'; (MAX_TEXT_FILE_BYTES + 1) as usize]).unwrap();
        let r_big = read_text_file(&big_file.display().to_string());
        assert!(r_big.is_too_large && !r_big.ok);

        let txt = base.join("Main.kt");
        fs::write(&txt, "fun main() {}").unwrap();
        let opened = read_text_file(&txt.display().to_string());
        assert!(opened.ok);

        // External modification triggers conflict instead of silent overwrite
        fs::write(&txt, "fun main() { println(1) }").unwrap();
        let blocked = write_text_file(&txt.display().to_string(), "mine", Some(&opened.sha256), false);
        assert!(!blocked.ok);
        assert_eq!(blocked.conflict.as_deref(), Some("modified"));

        // Force overwrite succeeds
        let forced = write_text_file(&txt.display().to_string(), "mine", Some(&opened.sha256), true);
        assert!(forced.ok);

        // External deletion triggers deleted conflict
        fs::remove_file(&txt).unwrap();
        let del_conflict = write_text_file(&txt.display().to_string(), "recreate", forced.new_sha256.as_deref(), false);
        assert!(!del_conflict.ok);
        assert_eq!(del_conflict.conflict.as_deref(), Some("deleted"));

        let _ = fs::remove_dir_all(&base);
    }

    #[test]
    fn detects_languages_comments_and_formats() {
        assert_eq!(detect_language("Dockerfile"), "dockerfile");
        assert_eq!(detect_language("CMakeLists.txt"), "cmake");
        assert_eq!(detect_language("app/build.gradle.kts"), "kotlin");
        assert_eq!(detect_language("shader.glsl"), "glsl");
        assert_eq!(detect_language(".env.local"), "dotenv");

        let commented = toggle_comment_lines("val a = 1\nval b = 2", 0, 1, "kotlin");
        assert_eq!(commented, "// val a = 1\n// val b = 2");
        let uncommented = toggle_comment_lines(&commented, 0, 1, "kotlin");
        assert_eq!(uncommented, "val a = 1\nval b = 2");

        let json = format_code("{\"a\":1,\"b\":[2,3]}", "json", 2);
        assert!(json.contains("\n  \"a\": 1"));
    }
}
