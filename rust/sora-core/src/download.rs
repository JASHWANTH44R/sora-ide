use serde::{Deserialize, Serialize};
use sha2::{Digest, Sha256};
use std::fs::{self, File, OpenOptions};
use std::io::{Read, Write};
use std::path::Path;
use std::sync::atomic::{AtomicBool, Ordering};
use std::time::{Duration, Instant};

const CHUNK_SIZE: usize = 64 * 1024;

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct ArchiveEntry {
    pub filename: String,
    pub sha256: String,
    pub version_tuple: Vec<u32>,
}

#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq)]
pub struct DownloadProgress {
    pub bytes_downloaded: u64,
    pub total_bytes: Option<u64>,
    pub progress: Option<f32>,
    pub bytes_per_sec: u64,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub enum DownloadError {
    Cancelled,
    Network(String),
    HttpStatus(u16, String),
    Io(String),
    ChecksumMismatch { expected: String, actual: String },
    InsufficientSpace { available: u64, required: u64 },
    InvalidManifest(String),
}

impl std::fmt::Display for DownloadError {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        match self {
            DownloadError::Cancelled => write!(f, "Cancelled by user"),
            DownloadError::Network(m) => write!(f, "Network error: {}", m),
            DownloadError::HttpStatus(code, url) => write!(f, "HTTP {} from {}", code, url),
            DownloadError::Io(m) => write!(f, "Storage error: {}", m),
            DownloadError::ChecksumMismatch { expected, actual } => write!(
                f,
                "Checksum mismatch (expected {}..., got {}...)",
                &expected[..expected.len().min(12)],
                &actual[..actual.len().min(12)]
            ),
            DownloadError::InsufficientSpace { available, required } => write!(
                f,
                "Not enough storage: {} MB free, need at least {} MB",
                available / (1024 * 1024),
                required / (1024 * 1024)
            ),
            DownloadError::InvalidManifest(m) => write!(f, "Invalid release manifest: {}", m),
        }
    }
}

impl std::error::Error for DownloadError {}

pub fn build_agent() -> ureq::Agent {
    ureq::AgentBuilder::new()
        .timeout_connect(Duration::from_secs(20))
        .timeout_read(Duration::from_secs(45))
        .timeout_write(Duration::from_secs(30))
        .user_agent("sora.ide/0.2.0 (Android; rust-core)")
        .build()
}

pub fn fetch_text(url: &str) -> Result<String, DownloadError> {
    let agent = build_agent();
    let resp = agent.get(url).call().map_err(|e| map_ureq_error(e, url))?;
    resp.into_string()
        .map_err(|e| DownloadError::Io(format!("Failed reading response body: {}", e)))
}

fn map_ureq_error(err: ureq::Error, url: &str) -> DownloadError {
    match err {
        ureq::Error::Status(code, _resp) => DownloadError::HttpStatus(code, url.to_string()),
        ureq::Error::Transport(t) => DownloadError::Network(t.to_string()),
    }
}

/// Parses Ubuntu base SHA256SUMS and picks the newest `24.04` release for `arch` (`arm64` or `armhf`).
pub fn parse_ubuntu_sha256sums(sums: &str, arch: &str) -> Result<ArchiveEntry, DownloadError> {
    let suffix = format!("-base-{}.tar.gz", arch);
    let mut best: Option<ArchiveEntry> = None;

    for raw_line in sums.lines() {
        let line = raw_line.trim();
        if line.is_empty() || line.starts_with('#') {
            continue;
        }
        let mut parts = line.split_whitespace();
        let Some(hash_raw) = parts.next() else { continue };
        let Some(name_raw) = parts.next() else { continue };
        let hash = hash_raw.to_ascii_lowercase();
        let filename = name_raw.trim_start_matches('*');

        if hash.len() != 64 || !hash.bytes().all(|b| b.is_ascii_hexdigit()) {
            continue;
        }
        if !filename.starts_with("ubuntu-base-24.04") || !filename.ends_with(&suffix) {
            continue;
        }
        // Reject path traversal if a manifest were ever malformed
        if filename.contains('/') || filename.contains('\\') || filename.contains("..") {
            continue;
        }
        let version_str = &filename["ubuntu-base-".len()..filename.len() - suffix.len()];
        let version_tuple: Vec<u32> = version_str
            .split('.')
            .filter_map(|p| p.parse::<u32>().ok())
            .collect();
        if version_tuple.is_empty() {
            continue;
        }

        let entry = ArchiveEntry {
            filename: filename.to_string(),
            sha256: hash,
            version_tuple,
        };
        let replace = best
            .as_ref()
            .map(|b| entry.version_tuple > b.version_tuple)
            .unwrap_or(true);
        if replace {
            best = Some(entry);
        }
    }

    best.ok_or_else(|| {
        DownloadError::InvalidManifest(format!("No Ubuntu 24.04 base archive found for {}", arch))
    })
}

/// Parses a `Content-Range: bytes start-end/total` header and returns total size if known.
fn parse_content_range_total(header: &str) -> Option<u64> {
    let slash = header.rfind('/')?;
    let total_str = header[slash + 1..].trim();
    if total_str == "*" {
        return None;
    }
    total_str.parse::<u64>().ok()
}

/// Downloads `url` to `dest` with HTTP Range resume support, cooperative cancellation, and progress callbacks.
pub fn download_resumable<F>(
    url: &str,
    dest: &Path,
    cancel: &AtomicBool,
    mut on_progress: F,
) -> Result<u64, DownloadError>
where
    F: FnMut(DownloadProgress),
{
    if cancel.load(Ordering::Relaxed) {
        return Err(DownloadError::Cancelled);
    }
    if let Some(parent) = dest.parent() {
        fs::create_dir_all(parent).map_err(|e| DownloadError::Io(e.to_string()))?;
    }

    let have = fs::metadata(dest).map(|m| m.len()).unwrap_or(0);
    let agent = build_agent();
    let mut req = agent.get(url);
    if have > 0 {
        req = req.set("Range", &format!("bytes={}-", have));
    }

    let resp = match req.call() {
        Ok(r) => r,
        Err(ureq::Error::Status(416, _)) => {
            // File may already be completely downloaded; caller verifies SHA-256 next.
            on_progress(DownloadProgress {
                bytes_downloaded: have,
                total_bytes: Some(have),
                progress: Some(1.0),
                bytes_per_sec: 0,
            });
            return Ok(have);
        }
        Err(e) => return Err(map_ureq_error(e, url)),
    };

    let status = resp.status();
    if status != 200 && status != 206 {
        return Err(DownloadError::HttpStatus(status, url.to_string()));
    }

    let resuming = status == 206 && have > 0;
    let content_len = resp
        .header("Content-Length")
        .and_then(|v| v.parse::<u64>().ok());
    let total_bytes = if resuming {
        resp.header("Content-Range")
            .and_then(parse_content_range_total)
            .or_else(|| content_len.map(|cl| have + cl))
    } else {
        content_len
    };

    let mut file = if resuming {
        OpenOptions::new()
            .append(true)
            .open(dest)
            .map_err(|e| DownloadError::Io(e.to_string()))?
    } else {
        File::create(dest).map_err(|e| DownloadError::Io(e.to_string()))?
    };

    let mut done = if resuming { have } else { 0 };
    let session_start = Instant::now();
    let mut session_bytes: u64 = 0;
    let mut last_report = Instant::now() - Duration::from_millis(200);
    let mut reader = resp.into_reader();
    let mut buf = vec![0u8; CHUNK_SIZE];

    loop {
        if cancel.load(Ordering::Relaxed) {
            let _ = file.flush();
            return Err(DownloadError::Cancelled);
        }
        let n = reader
            .read(&mut buf)
            .map_err(|e| DownloadError::Network(format!("Download interrupted: {}", e)))?;
        if n == 0 {
            break;
        }
        file.write_all(&buf[..n])
            .map_err(|e| DownloadError::Io(format!("Write failed: {}", e)))?;
        done += n as u64;
        session_bytes += n as u64;

        let now = Instant::now();
        if now.duration_since(last_report) >= Duration::from_millis(120) {
            let elapsed = session_start.elapsed().as_secs_f64().max(0.001);
            let bps = (session_bytes as f64 / elapsed) as u64;
            let progress = total_bytes.filter(|t| *t > 0).map(|t| (done as f32 / t as f32).clamp(0.0, 1.0));
            on_progress(DownloadProgress {
                bytes_downloaded: done,
                total_bytes,
                progress,
                bytes_per_sec: bps,
            });
            last_report = now;
        }
    }

    file.flush().map_err(|e| DownloadError::Io(e.to_string()))?;
    let elapsed = session_start.elapsed().as_secs_f64().max(0.001);
    let bps = (session_bytes as f64 / elapsed) as u64;
    let progress = total_bytes
        .filter(|t| *t > 0)
        .map(|t| (done as f32 / t as f32).clamp(0.0, 1.0))
        .or(Some(1.0));
    on_progress(DownloadProgress {
        bytes_downloaded: done,
        total_bytes,
        progress,
        bytes_per_sec: bps,
    });
    Ok(done)
}

pub fn verify_sha256(path: &Path, expected_hex: &str, cancel: &AtomicBool) -> Result<String, DownloadError> {
    verify_checksum(path, "sha256", expected_hex, cancel)
}

pub fn verify_checksum(
    path: &Path,
    algo: &str,
    expected_hex: &str,
    cancel: &AtomicBool,
) -> Result<String, DownloadError> {
    let mut file = File::open(path).map_err(|e| DownloadError::Io(e.to_string()))?;
    let mut buf = vec![0u8; CHUNK_SIZE];
    let actual = match algo.to_ascii_lowercase().as_str() {
        "sha1" => {
            use sha1::Sha1;
            let mut hasher = Sha1::new();
            loop {
                if cancel.load(Ordering::Relaxed) {
                    return Err(DownloadError::Cancelled);
                }
                let n = file.read(&mut buf).map_err(|e| DownloadError::Io(e.to_string()))?;
                if n == 0 {
                    break;
                }
                hasher.update(&buf[..n]);
            }
            hex::encode(hasher.finalize())
        }
        _ => {
            let mut hasher = Sha256::new();
            loop {
                if cancel.load(Ordering::Relaxed) {
                    return Err(DownloadError::Cancelled);
                }
                let n = file.read(&mut buf).map_err(|e| DownloadError::Io(e.to_string()))?;
                if n == 0 {
                    break;
                }
                hasher.update(&buf[..n]);
            }
            hex::encode(hasher.finalize())
        }
    };
    let expected = expected_hex.trim().to_ascii_lowercase();
    if actual != expected {
        return Err(DownloadError::ChecksumMismatch { expected, actual });
    }
    Ok(actual)
}

/// Checks available disk space at `path` using `statvfs` on Unix/Android.
pub fn check_disk_space(path: &Path, required_bytes: u64) -> Result<u64, DownloadError> {
    let probe = if path.exists() {
        path
    } else {
        path.parent().unwrap_or_else(|| Path::new("/"))
    };
    let available = available_bytes(probe)?;
    if available < required_bytes {
        return Err(DownloadError::InsufficientSpace {
            available,
            required: required_bytes,
        });
    }
    Ok(available)
}

#[cfg(unix)]
fn available_bytes(path: &Path) -> Result<u64, DownloadError> {
    use std::ffi::CString;
    use std::os::unix::ffi::OsStrExt;
    let c_path = CString::new(path.as_os_str().as_bytes())
        .map_err(|e| DownloadError::Io(format!("Invalid path: {}", e)))?;
    let mut stat: libc::statvfs = unsafe { std::mem::zeroed() };
    let rc = unsafe { libc::statvfs(c_path.as_ptr(), &mut stat) };
    if rc != 0 {
        return Err(DownloadError::Io(format!(
            "statvfs failed: {}",
            std::io::Error::last_os_error()
        )));
    }
    Ok((stat.f_bavail as u64).saturating_mul(stat.f_frsize as u64))
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::net::TcpListener;
    use std::thread;

    #[test]
    fn parses_newest_ubuntu_2404_entry() {
        let sample = "\
7b2dced6dd56ad5e4a813fa25c8de307b655fdabc6ea9213175a92c48dabb048 *ubuntu-base-24.04.3-base-arm64.tar.gz
a91d5a93010193712d346d761372b7c9db6dfcf093893161c64ca107f05914f2 *ubuntu-base-24.04.5-base-arm64.tar.gz
04207713ece899c3740823d33690441ad3a7f0ded1101aca744e2b0f37ac7ff2 *ubuntu-base-24.04.4-base-arm64.tar.gz
4fcee4d278f1c5232e085e5d5841bb0000000000000000000000000000000000 *ubuntu-base-24.04.5-base-armhf.tar.gz
";
        let e = parse_ubuntu_sha256sums(sample, "arm64").unwrap();
        assert_eq!(e.filename, "ubuntu-base-24.04.5-base-arm64.tar.gz");
        assert_eq!(e.version_tuple, vec![24, 4, 5]);
        assert_eq!(e.sha256, "a91d5a93010193712d346d761372b7c9db6dfcf093893161c64ca107f05914f2");
    }

    #[test]
    fn rejects_path_traversal_in_manifest() {
        let bad = "a91d5a93010193712d346d761372b7c9db6dfcf093893161c64ca107f05914f2 *ubuntu-base-24.04.5/../evil-base-arm64.tar.gz\n";
        assert!(parse_ubuntu_sha256sums(bad, "arm64").is_err());
    }

    fn spawn_range_server(payload: Vec<u8>, ignore_range: bool) -> (String, thread::JoinHandle<()>) {
        let listener = TcpListener::bind("127.0.0.1:0").unwrap();
        let addr = listener.local_addr().unwrap();
        let handle = thread::spawn(move || {
            if let Ok((mut stream, _)) = listener.accept() {
                let mut req_buf = [0u8; 4096];
                let n = stream.read(&mut req_buf).unwrap_or(0);
                let req = String::from_utf8_lossy(&req_buf[..n]);
                let start = if ignore_range {
                    None
                } else {
                    req.lines()
                        .find(|l| l.to_ascii_lowercase().starts_with("range:"))
                        .and_then(|l| l.split("bytes=").nth(1))
                        .and_then(|r| r.split('-').next())
                        .and_then(|s| s.trim().parse::<usize>().ok())
                };
                match start {
                    Some(off) if off >= payload.len() => {
                        let resp = "HTTP/1.1 416 Range Not Satisfiable\r\nContent-Length: 0\r\nConnection: close\r\n\r\n";
                        let _ = stream.write_all(resp.as_bytes());
                    }
                    Some(off) => {
                        let slice = &payload[off..];
                        let header = format!(
                            "HTTP/1.1 206 Partial Content\r\nContent-Length: {}\r\nContent-Range: bytes {}-{}/{}\r\nConnection: close\r\n\r\n",
                            slice.len(),
                            off,
                            payload.len() - 1,
                            payload.len()
                        );
                        let _ = stream.write_all(header.as_bytes());
                        let _ = stream.write_all(slice);
                    }
                    None => {
                        let header = format!(
                            "HTTP/1.1 200 OK\r\nContent-Length: {}\r\nConnection: close\r\n\r\n",
                            payload.len()
                        );
                        let _ = stream.write_all(header.as_bytes());
                        let _ = stream.write_all(&payload);
                    }
                }
                let _ = stream.flush();
            }
        });
        (format!("http://{}/archive.bin", addr), handle)
    }

    #[test]
    fn downloads_resumes_and_verifies_sha256() {
        let payload = b"hello world from sora.ide resumable downloader!".to_vec();
        let expected_hash = hex::encode(Sha256::digest(&payload));
        let tmp = std::env::temp_dir().join(format!("sora_dl_test_{}.bin", std::process::id()));
        let _ = fs::remove_file(&tmp);

        // Seed partial file
        fs::write(&tmp, &payload[..12]).unwrap();
        let (url, h) = spawn_range_server(payload.clone(), false);
        let cancel = AtomicBool::new(false);
        let mut updates = 0;
        let bytes = download_resumable(&url, &tmp, &cancel, |_| updates += 1).unwrap();
        h.join().unwrap();
        assert_eq!(bytes, payload.len() as u64);
        assert!(updates >= 1);
        assert_eq!(fs::read(&tmp).unwrap(), payload);
        assert_eq!(verify_sha256(&tmp, &expected_hash, &cancel).unwrap(), expected_hash);

        // Already complete (416) succeeds cleanly and verifies
        let (url416, h2) = spawn_range_server(payload.clone(), false);
        let bytes416 = download_resumable(&url416, &tmp, &cancel, |_| {}).unwrap();
        h2.join().unwrap();
        assert_eq!(bytes416, payload.len() as u64);

        // Server ignoring range (200) rewrites cleanly instead of corrupting
        let (url200, h3) = spawn_range_server(payload.clone(), true);
        download_resumable(&url200, &tmp, &cancel, |_| {}).unwrap();
        h3.join().unwrap();
        assert_eq!(fs::read(&tmp).unwrap(), payload);

        // Mismatch fails loudly
        let err = verify_sha256(&tmp, &"0".repeat(64), &cancel).unwrap_err();
        assert!(matches!(err, DownloadError::ChecksumMismatch { .. }));

        let _ = fs::remove_file(&tmp);
    }

    #[test]
    fn cancellation_stops_download() {
        let cancel = AtomicBool::new(true);
        let tmp = std::env::temp_dir().join("sora_dl_cancel_unused.bin");
        let err = download_resumable("http://127.0.0.1:1/x", &tmp, &cancel, |_| {}).unwrap_err();
        assert_eq!(err, DownloadError::Cancelled);
    }
}
