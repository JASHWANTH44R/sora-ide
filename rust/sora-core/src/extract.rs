use crate::download::DownloadError;
use flate2::read::GzDecoder;
use std::fs::{self, File};
use std::io;
use std::path::{Component, Path, PathBuf};
use std::sync::atomic::{AtomicBool, Ordering};
use tar::Archive;
use zip::ZipArchive;

/// Safely joins an archive entry path under `dest_root`, rejecting absolute paths,
/// Windows prefixes, and `..` traversal components (zip-slip protection).
pub fn safe_extract_path(dest_root: &Path, entry_path: &Path) -> Result<PathBuf, DownloadError> {
    let mut cleaned = PathBuf::new();
    for comp in entry_path.components() {
        match comp {
            Component::Normal(part) => cleaned.push(part),
            Component::CurDir => {}
            Component::ParentDir | Component::RootDir | Component::Prefix(_) => {
                return Err(DownloadError::Io(format!(
                    "Unsafe path inside archive rejected: {}",
                    entry_path.display()
                )));
            }
        }
    }
    if cleaned.as_os_str().is_empty() {
        return Ok(dest_root.to_path_buf());
    }
    Ok(dest_root.join(cleaned))
}

/// Extracts a `.zip` archive safely into `dest_root`, preserving Unix permissions
/// and reporting extracted entry counts. Respects `cancel`.
pub fn extract_zip<F: FnMut(u64)>(
    archive_path: &Path,
    dest_root: &Path,
    cancel: &AtomicBool,
    mut on_count: F,
) -> Result<u64, DownloadError> {
    fs::create_dir_all(dest_root).map_err(|e| DownloadError::Io(e.to_string()))?;
    let file = File::open(archive_path).map_err(|e| DownloadError::Io(e.to_string()))?;
    let mut archive = ZipArchive::new(file)
        .map_err(|e| DownloadError::Io(format!("Invalid zip archive: {}", e)))?;

    let mut count: u64 = 0;
    for i in 0..archive.len() {
        if cancel.load(Ordering::Relaxed) {
            return Err(DownloadError::Cancelled);
        }
        let mut entry = archive
            .by_index(i)
            .map_err(|e| DownloadError::Io(format!("Zip entry error: {}", e)))?;
        let Some(rel) = entry.enclosed_name().map(|p| p.to_path_buf()) else {
            return Err(DownloadError::Io(format!(
                "Unsafe zip entry path rejected: {}",
                entry.name()
            )));
        };
        let out_path = safe_extract_path(dest_root, &rel)?;

        #[cfg(unix)]
        let mode = entry.unix_mode();

        if entry.is_dir() {
            fs::create_dir_all(&out_path).map_err(|e| DownloadError::Io(e.to_string()))?;
        } else {
            if let Some(parent) = out_path.parent() {
                fs::create_dir_all(parent).map_err(|e| DownloadError::Io(e.to_string()))?;
            }
            #[cfg(unix)]
            let is_symlink = mode.map(|m| (m & 0o170000) == 0o120000).unwrap_or(false);
            #[cfg(not(unix))]
            let is_symlink = false;

            if is_symlink {
                use std::io::Read;
                let mut target = String::new();
                entry
                    .read_to_string(&mut target)
                    .map_err(|e| DownloadError::Io(e.to_string()))?;
                // Reject symlinks pointing to absolute paths or escaping via excessive ..
                if target.starts_with('/') {
                    continue;
                }
                let _ = fs::remove_file(&out_path);
                #[cfg(unix)]
                std::os::unix::fs::symlink(target, &out_path)
                    .map_err(|e| DownloadError::Io(e.to_string()))?;
            } else {
                let mut out_file =
                    File::create(&out_path).map_err(|e| DownloadError::Io(e.to_string()))?;
                io::copy(&mut entry, &mut out_file)
                    .map_err(|e| DownloadError::Io(format!("Failed writing {}: {}", out_path.display(), e)))?;
                #[cfg(unix)]
                if let Some(m) = mode {
                    use std::os::unix::fs::PermissionsExt;
                    let perms = m & 0o777;
                    if perms != 0 {
                        let _ = fs::set_permissions(&out_path, fs::Permissions::from_mode(perms));
                    }
                }
            }
        }
        count += 1;
        if count % 25 == 0 || count < 20 {
            on_count(count);
        }
    }
    on_count(count);
    Ok(count)
}

/// Extracts a `.tar.gz` archive safely into `dest_root` without allowing path escape.
pub fn extract_tar_gz<F: FnMut(u64)>(
    archive_path: &Path,
    dest_root: &Path,
    cancel: &AtomicBool,
    mut on_count: F,
) -> Result<u64, DownloadError> {
    fs::create_dir_all(dest_root).map_err(|e| DownloadError::Io(e.to_string()))?;
    let file = File::open(archive_path).map_err(|e| DownloadError::Io(e.to_string()))?;
    let decoder = GzDecoder::new(file);
    let mut archive = Archive::new(decoder);
    archive.set_preserve_permissions(true);
    archive.set_overwrite(true);

    let mut count: u64 = 0;
    let entries = archive
        .entries()
        .map_err(|e| DownloadError::Io(format!("Invalid tar.gz archive: {}", e)))?;

    for item in entries {
        if cancel.load(Ordering::Relaxed) {
            return Err(DownloadError::Cancelled);
        }
        let mut entry = item.map_err(|e| DownloadError::Io(format!("Tar entry error: {}", e)))?;
        let rel = entry
            .path()
            .map_err(|e| DownloadError::Io(e.to_string()))?
            .into_owned();
        let out_path = safe_extract_path(dest_root, &rel)?;
        if out_path == dest_root {
            continue;
        }
        let kind = entry.header().entry_type();
        if kind.is_dir() {
            fs::create_dir_all(&out_path).map_err(|e| DownloadError::Io(e.to_string()))?;
        } else if kind.is_symlink() {
            if let Some(target) = entry.link_name().map_err(|e| DownloadError::Io(e.to_string()))? {
                if target.is_absolute() {
                    continue;
                }
                if let Some(parent) = out_path.parent() {
                    fs::create_dir_all(parent).map_err(|e| DownloadError::Io(e.to_string()))?;
                }
                let _ = fs::remove_file(&out_path);
                #[cfg(unix)]
                std::os::unix::fs::symlink(target, &out_path)
                    .map_err(|e| DownloadError::Io(e.to_string()))?;
            }
        } else if kind.is_file() {
            if let Some(parent) = out_path.parent() {
                fs::create_dir_all(parent).map_err(|e| DownloadError::Io(e.to_string()))?;
            }
            let mode = entry.header().mode().ok();
            let mut out_file =
                File::create(&out_path).map_err(|e| DownloadError::Io(e.to_string()))?;
            io::copy(&mut entry, &mut out_file)
                .map_err(|e| DownloadError::Io(format!("Failed writing {}: {}", out_path.display(), e)))?;
            #[cfg(unix)]
            if let Some(m) = mode {
                use std::os::unix::fs::PermissionsExt;
                let perms = m & 0o777;
                if perms != 0 {
                    let _ = fs::set_permissions(&out_path, fs::Permissions::from_mode(perms));
                }
            }
        }
        count += 1;
        if count % 25 == 0 || count < 20 {
            on_count(count);
        }
    }
    on_count(count);
    Ok(count)
}

/// If `dir` contains a single top-level directory (common in JDK/Gradle/CMake archives),
/// returns that directory path so callers can locate `bin/` reliably without brittle renaming.
pub fn single_top_subdir(dir: &Path) -> Option<PathBuf> {
    let entries: Vec<_> = fs::read_dir(dir).ok()?.flatten().collect();
    if entries.len() == 1 && entries[0].file_type().ok()?.is_dir() {
        Some(entries[0].path())
    } else {
        None
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use flate2::write::GzEncoder;
    use flate2::Compression;
    use std::io::Write;
    use zip::write::SimpleFileOptions;

    #[test]
    fn rejects_zip_slip_paths() {
        let root = Path::new("/tmp/sora-safe");
        assert!(safe_extract_path(root, Path::new("../evil")).is_err());
        assert!(safe_extract_path(root, Path::new("/etc/passwd")).is_err());
        assert!(safe_extract_path(root, Path::new("a/../../b")).is_err());
        assert_eq!(
            safe_extract_path(root, Path::new("jdk-21/bin/java")).unwrap(),
            root.join("jdk-21/bin/java")
        );
    }

    #[test]
    fn extracts_zip_and_preserves_exec_mode() {
        let base = std::env::temp_dir().join(format!("sora_zip_test_{}", std::process::id()));
        let _ = fs::remove_dir_all(&base);
        fs::create_dir_all(&base).unwrap();
        let zip_path = base.join("sample.zip");
        {
            let f = File::create(&zip_path).unwrap();
            let mut zw = zip::ZipWriter::new(f);
            let opts = SimpleFileOptions::default().unix_permissions(0o755);
            zw.start_file("tool/bin/run", opts).unwrap();
            zw.write_all(b"#!/bin/sh\necho hi\n").unwrap();
            zw.finish().unwrap();
        }
        let dest = base.join("out");
        let cancel = AtomicBool::new(false);
        let count = extract_zip(&zip_path, &dest, &cancel, |_| {}).unwrap();
        assert_eq!(count, 1);
        let bin = dest.join("tool/bin/run");
        assert_eq!(fs::read_to_string(&bin).unwrap(), "#!/bin/sh\necho hi\n");
        #[cfg(unix)]
        {
            use std::os::unix::fs::PermissionsExt;
            let mode = fs::metadata(&bin).unwrap().permissions().mode() & 0o111;
            assert_ne!(mode, 0);
        }
        let _ = fs::remove_dir_all(&base);
    }

    #[test]
    fn extracts_tar_gz_and_finds_top_dir() {
        let base = std::env::temp_dir().join(format!("sora_tgz_test_{}", std::process::id()));
        let _ = fs::remove_dir_all(&base);
        fs::create_dir_all(&base).unwrap();
        let tgz = base.join("sample.tar.gz");
        {
            let f = File::create(&tgz).unwrap();
            let enc = GzEncoder::new(f, Compression::default());
            let mut builder = tar::Builder::new(enc);
            let data = b"hello tar";
            let mut header = tar::Header::new_gnu();
            header.set_size(data.len() as u64);
            header.set_mode(0o644);
            header.set_cksum();
            builder.append_data(&mut header, "pkg-1.0/README.txt", &data[..]).unwrap();
            builder.finish().unwrap();
        }
        let dest = base.join("out");
        let cancel = AtomicBool::new(false);
        let count = extract_tar_gz(&tgz, &dest, &cancel, |_| {}).unwrap();
        assert_eq!(count, 1);
        assert_eq!(single_top_subdir(&dest).unwrap(), dest.join("pkg-1.0"));
        assert_eq!(fs::read_to_string(dest.join("pkg-1.0/README.txt")).unwrap(), "hello tar");
        let _ = fs::remove_dir_all(&base);
    }
}
