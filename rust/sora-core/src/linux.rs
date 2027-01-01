use crate::arch::ArchCapabilities;
use crate::diagnostics::{DiagnosticsLog, Severity};
use crate::download::{
    build_agent, check_disk_space, download_resumable, fetch_text, parse_ubuntu_sha256sums,
    verify_sha256, DownloadError,
};
use serde::{Deserialize, Serialize};
use std::collections::VecDeque;
use std::fs;
use std::io::{BufRead, BufReader};
use std::path::{Path, PathBuf};
use std::process::{Child, Command, Stdio};
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{Arc, Mutex};
use std::time::{Duration, Instant};

pub const UBUNTU_BASE_URL: &str = "https://cdimage.ubuntu.com/ubuntu-base/releases/24.04/release/";
const MIN_FREE_SPACE_BYTES: u64 = 220 * 1024 * 1024; // ~30 MB archive + ~150 MB extracted + buffer

#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq, Default)]
#[serde(rename_all = "snake_case")]
pub enum LinuxPhase {
    #[default]
    Idle,
    Checking,
    Downloading,
    Verifying,
    Extracting,
    Configuring,
    Testing,
    Ready,
    Failed,
    Cancelled,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct SelfTestCheck {
    pub name: String,
    pub passed: bool,
    pub detail: String,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct NetworkCheckItem {
    pub name: String,
    pub url: String,
    pub ok: bool,
    pub latency_ms: u64,
    pub detail: String,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct NetworkCheckReport {
    pub all_ok: bool,
    pub items: Vec<NetworkCheckItem>,
    pub recovery_hint: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize, Default)]
pub struct LinuxStateSnapshot {
    pub busy: bool,
    pub ready: bool,
    pub installed_archive: Option<String>,
    pub phase: LinuxPhase,
    pub status_message: String,
    pub progress: Option<f32>,
    pub bytes_downloaded: u64,
    pub total_bytes: Option<u64>,
    pub bytes_per_sec: u64,
    pub files_extracted: u64,
    pub output: String,
    pub error: Option<String>,
    pub recovery_hint: Option<String>,
    pub checks: Vec<SelfTestCheck>,
    pub network_report: Option<NetworkCheckReport>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ProotLaunchSpec {
    pub executable: String,
    pub args: Vec<String>,
    pub env: Vec<(String, String)>,
    pub cwd: String,
}

#[derive(Debug, Clone)]
pub struct LinuxPaths {
    pub files_dir: PathBuf,
    pub cache_dir: PathBuf,
    pub native_lib_dir: PathBuf,
}

impl LinuxPaths {
    pub fn rootfs(&self) -> PathBuf {
        self.files_dir.join("rootfs")
    }
    pub fn marker(&self) -> PathBuf {
        self.files_dir.join("linux-ready")
    }
    pub fn lib_links(&self) -> PathBuf {
        self.files_dir.join("lib")
    }
    pub fn proot_tmp(&self) -> PathBuf {
        self.cache_dir.join("proot")
    }
    pub fn proot_bin(&self) -> PathBuf {
        self.native_lib_dir.join("libproot.so")
    }
    pub fn proot_loader(&self) -> PathBuf {
        self.native_lib_dir.join("libprootloader.so")
    }
    pub fn talloc_lib(&self) -> PathBuf {
        self.native_lib_dir.join("libtalloc.so")
    }
    pub fn aapt2_bin(&self) -> PathBuf {
        self.native_lib_dir.join("libaapt2.so")
    }
}

pub struct LinuxEngine {
    pub(crate) paths: LinuxPaths,
    arch: ArchCapabilities,
    diagnostics: Arc<DiagnosticsLog>,
    state: Mutex<LinuxStateSnapshot>,
    cancel: Arc<AtomicBool>,
    child_pid: Mutex<Option<u32>>,
    worker_busy: Arc<AtomicBool>,
}

impl LinuxEngine {
    pub fn new(paths: LinuxPaths, arch: ArchCapabilities, diagnostics: Arc<DiagnosticsLog>) -> Self {
        let installed_archive = fs::read_to_string(paths.marker())
            .ok()
            .map(|s| s.trim().to_string())
            .filter(|s| !s.is_empty());
        let ready = installed_archive.is_some() && paths.rootfs().join("bin/bash").exists();
        let snapshot = LinuxStateSnapshot {
            ready,
            installed_archive: if ready { installed_archive } else { None },
            phase: if ready { LinuxPhase::Ready } else { LinuxPhase::Idle },
            status_message: if ready {
                "Ubuntu 24.04 is ready.".to_string()
            } else {
                "Ubuntu 24.04 is not installed.".to_string()
            },
            ..Default::default()
        };
        Self {
            paths,
            arch,
            diagnostics,
            state: Mutex::new(snapshot),
            cancel: Arc::new(AtomicBool::new(false)),
            child_pid: Mutex::new(None),
            worker_busy: Arc::new(AtomicBool::new(false)),
        }
    }

    pub fn is_ready(&self) -> bool {
        self.paths.marker().exists() && self.paths.rootfs().join("bin/bash").exists()
    }

    pub fn snapshot(&self) -> LinuxStateSnapshot {
        let mut s = self.state.lock().unwrap_or_else(|e| e.into_inner()).clone();
        s.ready = self.is_ready();
        s
    }

    /// Ensures the `libtalloc.so.2` compatibility symlink points to `libtalloc.so` in `native_lib_dir`.
    pub fn prepare_proot_env(&self, fast_proot: bool) -> Result<Vec<(String, String)>, String> {
        let links = self.paths.lib_links();
        let tmp = self.paths.proot_tmp();
        fs::create_dir_all(&links).map_err(|e| format!("Failed creating lib link dir: {}", e))?;
        fs::create_dir_all(&tmp).map_err(|e| format!("Failed creating proot tmp dir: {}", e))?;

        let talloc_link = links.join("libtalloc.so.2");
        let _ = fs::remove_file(&talloc_link);
        #[cfg(unix)]
        {
            std::os::unix::fs::symlink(self.paths.talloc_lib(), &talloc_link)
                .map_err(|e| format!("Failed symlinking libtalloc.so.2: {}", e))?;
        }

        let mut env = vec![
            (
                "LD_LIBRARY_PATH".to_string(),
                format!("{}:{}", links.display(), self.paths.native_lib_dir.display()),
            ),
            (
                "PROOT_LOADER".to_string(),
                self.paths.proot_loader().display().to_string(),
            ),
            ("PROOT_TMP_DIR".to_string(), tmp.display().to_string()),
        ];
        if fast_proot {
            env.push(("PROOT_NO_SECCOMP".to_string(), "1".to_string()));
        }
        Ok(env)
    }

    /// Builds a complete PRoot launch spec consumed by Kotlin `TerminalSession` and Rust self-tests.
    pub fn build_shell_spec(&self, cmd: &[&str], fast_proot: bool) -> Result<ProotLaunchSpec, String> {
        self.build_exec_spec(&[], "/root", cmd, fast_proot)
    }

    /// Builds a PRoot launch spec with custom host->guest bind mounts and guest working directory.
    pub fn build_exec_spec(
        &self,
        binds: &[(String, String)],
        workdir: &str,
        cmd: &[&str],
        fast_proot: bool,
    ) -> Result<ProotLaunchSpec, String> {
        let env = self.prepare_proot_env(fast_proot)?;
        let proot_bin = self.paths.proot_bin();
        if !proot_bin.exists() {
            return Err(format!(
                "PRoot binary is missing at {}. Rebuild the app with tools/fetch-proot.sh.",
                proot_bin.display()
            ));
        }
        let mut args = vec![
            "--link2symlink".to_string(),
            "--kill-on-exit".to_string(),
            "-0".to_string(),
            "-r".to_string(),
            self.paths.rootfs().display().to_string(),
            "-b".to_string(),
            "/dev".to_string(),
            "-b".to_string(),
            "/proc".to_string(),
            "-b".to_string(),
            "/sys".to_string(),
        ];
        for (host, guest) in binds {
            let rel = guest.trim_start_matches('/');
            if !rel.is_empty() {
                let _ = fs::create_dir_all(self.paths.rootfs().join(rel));
            }
            args.push("-b".to_string());
            args.push(format!("{}:{}", host, guest));
        }
        args.extend([
            "-w".to_string(),
            workdir.to_string(),
            "/usr/bin/env".to_string(),
            "-i".to_string(),
            "HOME=/root".to_string(),
            "PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin".to_string(),
            "TERM=xterm-256color".to_string(),
            "LANG=C.UTF-8".to_string(),
        ]);
        for c in cmd {
            args.push((*c).to_string());
        }
        Ok(ProotLaunchSpec {
            executable: proot_bin.display().to_string(),
            args,
            env,
            cwd: self.paths.files_dir.display().to_string(),
        })
    }

    pub fn stop(&self) {
        self.cancel.store(true, Ordering::SeqCst);
        let pid = self.child_pid.lock().unwrap_or_else(|e| e.into_inner()).take();
        if let Some(p) = pid {
            #[cfg(unix)]
            unsafe {
                libc::kill(p as libc::pid_t, libc::SIGTERM);
            }
        }
        self.diagnostics
            .record(Severity::Info, "linux", "Stop requested for Linux task", None);
    }

    fn update<F: FnOnce(&mut LinuxStateSnapshot)>(&self, f: F) {
        let mut guard = self.state.lock().unwrap_or_else(|e| e.into_inner());
        f(&mut guard);
    }

    fn try_begin(&self, phase: LinuxPhase, message: &str) -> bool {
        if self
            .worker_busy
            .compare_exchange(false, true, Ordering::SeqCst, Ordering::SeqCst)
            .is_err()
        {
            return false;
        }
        self.cancel.store(false, Ordering::SeqCst);
        self.update(|s| {
            s.busy = true;
            s.phase = phase;
            s.status_message = message.to_string();
            s.progress = None;
            s.bytes_downloaded = 0;
            s.total_bytes = None;
            s.bytes_per_sec = 0;
            s.files_extracted = 0;
            s.error = None;
            s.recovery_hint = None;
        });
        true
    }

    fn finish(&self) {
        *self.child_pid.lock().unwrap_or_else(|e| e.into_inner()) = None;
        self.worker_busy.store(false, Ordering::SeqCst);
        self.update(|s| {
            s.busy = false;
            s.ready = self.is_ready();
        });
    }

    pub fn clear_output(&self) {
        self.update(|s| {
            s.output.clear();
            s.error = None;
            s.recovery_hint = None;
        });
    }

    /// Runs Ubuntu 24.04 download, SHA-256 verification, in-place PRoot extraction, config, and self-test.
    pub fn run_install(&self, fast_proot: bool) -> LinuxStateSnapshot {
        if !self.try_begin(LinuxPhase::Checking, "Checking device storage and release manifest…") {
            return self.snapshot();
        }
        let result = self.install_inner(fast_proot);
        if let Err(err) = result {
            let is_cancel = err.phase == LinuxPhase::Cancelled;
            self.update(|s| {
                s.phase = err.phase;
                s.status_message = if is_cancel {
                    "Installation stopped. Partial download was kept to resume later.".to_string()
                } else {
                    "Installation failed.".to_string()
                };
                s.error = if is_cancel { None } else { Some(err.message.clone()) };
                s.recovery_hint = err.hint.clone();
            });
            self.diagnostics.record(
                if is_cancel { Severity::Info } else { Severity::Error },
                "linux.install",
                &err.message,
                err.hint.as_deref(),
            );
        }
        self.finish();
        self.snapshot()
    }

    fn install_inner(&self, fast_proot: bool) -> Result<(), TaskFailure> {
        if !self.paths.proot_bin().exists() || !self.paths.proot_loader().exists() {
            return Err(TaskFailure::fail(
                format!(
                    "Missing bundled PRoot runtime in {}",
                    self.paths.native_lib_dir.display()
                ),
                "Ensure tools/fetch-proot.sh ran before building the APK and extractNativeLibs is enabled.",
            ));
        }

        check_disk_space(&self.paths.files_dir, MIN_FREE_SPACE_BYTES).map_err(from_download_err)?;
        let _ = fs::remove_file(self.paths.marker());

        let sums_url = format!("{}SHA256SUMS", UBUNTU_BASE_URL);
        self.diagnostics.record(
            Severity::Info,
            "linux.install",
            format!("Fetching Ubuntu 24.04 manifest for {}", self.arch.ubuntu_arch),
            None,
        );
        let sums = fetch_text(&sums_url).map_err(from_download_err)?;
        let entry = parse_ubuntu_sha256sums(&sums, &self.arch.ubuntu_arch).map_err(from_download_err)?;
        let archive_path = self.paths.files_dir.join(&entry.filename);
        let archive_url = format!("{}{}", UBUNTU_BASE_URL, entry.filename);

        self.update(|s| {
            s.phase = LinuxPhase::Downloading;
            s.status_message = format!("Downloading {}…", entry.filename);
            s.output.push_str(&format!("Archive: {}\nURL: {}\n", entry.filename, archive_url));
        });

        download_resumable(&archive_url, &archive_path, &self.cancel, |p| {
            self.update(|s| {
                s.bytes_downloaded = p.bytes_downloaded;
                s.total_bytes = p.total_bytes;
                s.progress = p.progress;
                s.bytes_per_sec = p.bytes_per_sec;
            });
        })
        .map_err(from_download_err)?;

        self.update(|s| {
            s.phase = LinuxPhase::Verifying;
            s.status_message = "Verifying SHA-256 checksum…".to_string();
            s.progress = None;
        });

        if let Err(err) = verify_sha256(&archive_path, &entry.sha256, &self.cancel) {
            if matches!(err, DownloadError::ChecksumMismatch { .. }) {
                let _ = fs::remove_file(&archive_path);
            }
            return Err(from_download_err(err));
        }

        self.update(|s| {
            s.output.push_str(&format!("SHA-256 verified: {}\n", entry.sha256));
            s.phase = LinuxPhase::Extracting;
            s.status_message = "Extracting Ubuntu rootfs…".to_string();
            s.files_extracted = 0;
        });

        // Remove previous rootfs safely without following symlinks into host storage
        let rootfs = self.paths.rootfs();
        remove_dir_no_follow(&rootfs)
            .map_err(|e| TaskFailure::fail(format!("Failed clearing old rootfs: {}", e), "Free space or retry installation."))?;
        fs::create_dir_all(&rootfs)
            .map_err(|e| TaskFailure::fail(format!("Failed creating rootfs directory: {}", e), "Check app storage permissions."))?;

        let env = self
            .prepare_proot_env(fast_proot)
            .map_err(|e| TaskFailure::fail(e, "Verify bundled native libraries in APK."))?;

        let mut cmd = Command::new(self.paths.proot_bin());
        cmd.args([
            "--link2symlink",
            "/system/bin/tar",
            "-xvzf",
            &archive_path.display().to_string(),
            "-C",
            &rootfs.display().to_string(),
            "--exclude=dev/*",
        ])
        .stdout(Stdio::piped())
        .stderr(Stdio::piped());
        cmd.envs(env);

        let mut count: u64 = 0;
        let mut tail = VecDeque::with_capacity(12);
        let code = self.spawn_and_stream(cmd, |line| {
            count += 1;
            if tail.len() >= 12 {
                tail.pop_front();
            }
            tail.push_back(line);
            if count % 20 == 0 || count < 20 {
                self.update(|s| s.files_extracted = count);
            }
        })?;
        self.update(|s| s.files_extracted = count);

        if code != 0 {
            let joined = tail.into_iter().collect::<Vec<_>>().join("\n");
            return Err(TaskFailure::fail(
                format!("Extraction exited with code {}:\n{}", code, joined),
                "Check available storage and tap Try again.",
            ));
        }

        self.update(|s| {
            s.phase = LinuxPhase::Configuring;
            s.status_message = "Configuring DNS and apt…".to_string();
            s.output.push_str(&format!("Extracted {} entries.\n", count));
        });

        write_rootfs_config(&rootfs)
            .map_err(|e| TaskFailure::fail(format!("Failed configuring rootfs: {}", e), "Tap Try again to re-extract rootfs."))?;

        let checks = self.execute_self_test(fast_proot)?;
        if checks.iter().any(|c| !c.passed) {
            return Err(TaskFailure::fail(
                "Ubuntu extracted, but one or more self-test checks failed.".to_string(),
                "Inspect the Self-test output below and run Network check if DNS failed.",
            ));
        }

        fs::write(self.paths.marker(), format!("{}\n", entry.filename))
            .map_err(|e| TaskFailure::fail(format!("Failed writing ready marker: {}", e), "Check app storage space."))?;

        // Clean up downloaded archive and any older Ubuntu base tarballs
        cleanup_old_archives(&self.paths.files_dir);

        self.update(|s| {
            s.phase = LinuxPhase::Ready;
            s.ready = true;
            s.installed_archive = Some(entry.filename.clone());
            s.status_message = format!("Ubuntu 24.04 is ready ({}).", entry.filename);
            s.checks = checks;
        });
        self.diagnostics.record(
            Severity::Info,
            "linux.install",
            format!("Installed {} ({} files)", entry.filename, count),
            None,
        );
        Ok(())
    }

    pub fn run_self_test(&self, fast_proot: bool) -> LinuxStateSnapshot {
        if !self.try_begin(LinuxPhase::Testing, "Running PRoot and Ubuntu self-test…") {
            return self.snapshot();
        }
        match self.execute_self_test(fast_proot) {
            Ok(checks) => {
                let all_pass = checks.iter().all(|c| c.passed);
                self.update(|s| {
                    s.checks = checks;
                    s.phase = if all_pass && self.is_ready() {
                        LinuxPhase::Ready
                    } else if all_pass {
                        LinuxPhase::Idle
                    } else {
                        LinuxPhase::Failed
                    };
                    s.status_message = if all_pass {
                        "All self-test checks passed.".to_string()
                    } else {
                        "Self-test reported issues.".to_string()
                    };
                    if !all_pass {
                        s.error = Some("One or more self-test checks failed.".to_string());
                        s.recovery_hint = Some("Try disabling fast PRoot mode or reinstalling Ubuntu.".to_string());
                    }
                });
                self.diagnostics.record(
                    if all_pass { Severity::Info } else { Severity::Warn },
                    "linux.selftest",
                    if all_pass { "Self-test passed" } else { "Self-test had failures" },
                    if all_pass { None } else { Some("Inspect self-test output in Linux environment") },
                );
            }
            Err(err) => {
                self.update(|s| {
                    s.phase = err.phase;
                    s.status_message = "Self-test failed.".to_string();
                    s.error = Some(err.message.clone());
                    s.recovery_hint = err.hint.clone();
                });
                self.diagnostics.record(
                    Severity::Error,
                    "linux.selftest",
                    &err.message,
                    err.hint.as_deref(),
                );
            }
        }
        self.finish();
        self.snapshot()
    }

    fn execute_self_test(&self, fast_proot: bool) -> Result<Vec<SelfTestCheck>, TaskFailure> {
        self.update(|s| {
            s.phase = LinuxPhase::Testing;
            s.status_message = "Testing shell, filesystem, symlinks, and DNS…".to_string();
        });
        let script = concat!(
            "echo \"SORA_CHECK:os:$(grep '^PRETTY_NAME=' /etc/os-release | cut -d= -f2- | tr -d '\"')\"\n",
            "echo \"SORA_CHECK:arch:$(uname -m)\"\n",
            "echo \"SORA_CHECK:id:$(id -u):$(id -un)\"\n",
            "T=$(mktemp /tmp/sora-test.XXXXXX 2>/dev/null) && echo ok > \"$T\" && read -r V < \"$T\" && rm -f \"$T\" && echo \"SORA_CHECK:tmp_rw:$V\" || echo \"SORA_CHECK:tmp_rw:FAIL\"\n",
            "L=/tmp/sora-sym-$$; ln -sf /etc/os-release \"$L\" && [ -L \"$L\" ] && rm -f \"$L\" && echo \"SORA_CHECK:symlink:ok\" || echo \"SORA_CHECK:symlink:FAIL\"\n",
            "if [ -s /etc/resolv.conf ]; then echo \"SORA_CHECK:dns:$(grep -m1 nameserver /etc/resolv.conf)\"; else echo \"SORA_CHECK:dns:FAIL\"; fi\n",
        );
        let spec = self
            .build_shell_spec(&["/bin/bash", "-c", script], fast_proot)
            .map_err(|e| TaskFailure::fail(e, "Verify PRoot libraries exist in the installed APK."))?;

        let mut cmd = Command::new(&spec.executable);
        cmd.args(&spec.args).envs(spec.env).stdout(Stdio::piped()).stderr(Stdio::piped());

        let mut lines = Vec::new();
        let code = self.spawn_and_stream(cmd, |line| {
            lines.push(line);
        })?;
        let raw = lines.join("\n");
        self.update(|s| {
            s.output.push_str("\n--- Self-test ---\n");
            s.output.push_str(&raw);
            s.output.push('\n');
        });
        if code != 0 {
            return Err(TaskFailure::fail(
                format!("Self-test exited with code {}: {}", code, raw),
                "Reinstall Ubuntu 24.04 or toggle fast PRoot mode off.",
            ));
        }
        Ok(parse_selftest_output(&raw))
    }

    pub fn run_network_check(&self) -> LinuxStateSnapshot {
        if !self.try_begin(LinuxPhase::Checking, "Checking network connectivity…") {
            return self.snapshot();
        }
        let targets = [
            ("Ubuntu Base CDN", format!("{}SHA256SUMS", UBUNTU_BASE_URL)),
            ("Ubuntu Ports Archive", "https://ports.ubuntu.com/ubuntu-ports/".to_string()),
            ("Termux Repository", "https://packages.termux.dev/".to_string()),
        ];
        let agent = build_agent();
        let mut items = Vec::new();
        for (name, url) in targets {
            if self.cancel.load(Ordering::Relaxed) {
                break;
            }
            let start = Instant::now();
            let result = agent.head(&url).timeout(Duration::from_secs(12)).call();
            let latency_ms = start.elapsed().as_millis() as u64;
            match result {
                Ok(resp) => items.push(NetworkCheckItem {
                    name: name.to_string(),
                    url,
                    ok: resp.status() < 400,
                    latency_ms,
                    detail: format!("HTTP {} ({} ms)", resp.status(), latency_ms),
                }),
                Err(ureq::Error::Status(code, _)) => items.push(NetworkCheckItem {
                    name: name.to_string(),
                    url,
                    ok: code < 500,
                    latency_ms,
                    detail: format!("HTTP {} ({} ms)", code, latency_ms),
                }),
                Err(e) => items.push(NetworkCheckItem {
                    name: name.to_string(),
                    url,
                    ok: false,
                    latency_ms,
                    detail: e.to_string(),
                }),
            }
        }
        let all_ok = !items.is_empty() && items.iter().all(|i| i.ok);
        let hint = if all_ok {
            None
        } else {
            Some("Check Wi-Fi/mobile data, VPN or firewall rules, and private DNS settings.".to_string())
        };
        let report = NetworkCheckReport {
            all_ok,
            items,
            recovery_hint: hint.clone(),
        };
        self.update(|s| {
            s.output.push_str("\n--- Network check ---\n");
            for item in &report.items {
                s.output.push_str(&format!(
                    "[{}] {} -> {}\n",
                    if item.ok { "OK" } else { "FAIL" },
                    item.name,
                    item.detail
                ));
            }
            s.network_report = Some(report);
            s.phase = if self.is_ready() { LinuxPhase::Ready } else { LinuxPhase::Idle };
            s.status_message = if all_ok {
                "All network checks passed.".to_string()
            } else {
                "Some network endpoints could not be reached.".to_string()
            };
            s.recovery_hint = hint;
        });
        self.diagnostics.record(
            if all_ok { Severity::Info } else { Severity::Warn },
            "linux.network",
            if all_ok {
                "Network check passed for all endpoints"
            } else {
                "Network check failed for one or more endpoints"
            },
            if all_ok { None } else { Some("Verify internet access and retry") },
        );
        self.finish();
        self.snapshot()
    }

    fn spawn_and_stream<F: FnMut(String)>(&self, mut cmd: Command, mut on_line: F) -> Result<i32, TaskFailure> {
        let mut child: Child = cmd.spawn().map_err(|e| {
            TaskFailure::fail(
                format!("Failed starting process: {}", e),
                "Verify PRoot binary permissions and extractNativeLibs=true.",
            )
        })?;
        *self.child_pid.lock().unwrap_or_else(|e| e.into_inner()) = Some(child.id());

        let stdout = child.stdout.take();
        let stderr = child.stderr.take();
        let (tx, rx) = std::sync::mpsc::channel::<String>();

        let h_out = stdout.map(|out| {
            let tx = tx.clone();
            std::thread::spawn(move || {
                for line in BufReader::new(out).lines().map_while(Result::ok) {
                    let _ = tx.send(line);
                }
            })
        });
        let h_err = stderr.map(|err| {
            let tx = tx.clone();
            std::thread::spawn(move || {
                for line in BufReader::new(err).lines().map_while(Result::ok) {
                    let _ = tx.send(line);
                }
            })
        });
        drop(tx);

        for line in rx {
            if self.cancel.load(Ordering::Relaxed) {
                let _ = child.kill();
                break;
            }
            on_line(line);
        }
        if let Some(h) = h_out {
            let _ = h.join();
        }
        if let Some(h) = h_err {
            let _ = h.join();
        }

        let status = child
            .wait()
            .map_err(|e| TaskFailure::fail(format!("Failed waiting for process: {}", e), "Try again."))?;
        *self.child_pid.lock().unwrap_or_else(|e| e.into_inner()) = None;

        if self.cancel.load(Ordering::Relaxed) {
            return Err(TaskFailure {
                phase: LinuxPhase::Cancelled,
                message: "Cancelled by user.".to_string(),
                hint: None,
            });
        }
        Ok(status.code().unwrap_or(-1))
    }
}

struct TaskFailure {
    phase: LinuxPhase,
    message: String,
    hint: Option<String>,
}

impl TaskFailure {
    fn fail(message: String, hint: &str) -> Self {
        Self {
            phase: LinuxPhase::Failed,
            message,
            hint: Some(hint.to_string()),
        }
    }
}

fn from_download_err(err: DownloadError) -> TaskFailure {
    match err {
        DownloadError::Cancelled => TaskFailure {
            phase: LinuxPhase::Cancelled,
            message: "Cancelled by user.".to_string(),
            hint: None,
        },
        DownloadError::InsufficientSpace { .. } => TaskFailure::fail(
            err.to_string(),
            "Free at least 250 MB on device storage and try again.",
        ),
        DownloadError::ChecksumMismatch { .. } => TaskFailure::fail(
            err.to_string(),
            "Corrupt archive was removed. Tap Try again to download cleanly.",
        ),
        DownloadError::Network(_) | DownloadError::HttpStatus(_, _) => TaskFailure::fail(
            err.to_string(),
            "Check your connection or run Network check, then tap Try again to resume.",
        ),
        _ => TaskFailure::fail(err.to_string(), "Inspect Diagnostics and try again."),
    }
}

/// Writes `/etc/resolv.conf` and `/etc/apt/apt.conf.d/99sora` safely inside rootfs.
pub fn write_rootfs_config(rootfs: &Path) -> std::io::Result<()> {
    let etc = rootfs.join("etc");
    fs::create_dir_all(&etc)?;
    let resolv = etc.join("resolv.conf");
    let _ = fs::remove_file(&resolv);
    fs::write(&resolv, "nameserver 8.8.8.8\nnameserver 1.1.1.1\n")?;

    let apt_conf_dir = etc.join("apt").join("apt.conf.d");
    fs::create_dir_all(&apt_conf_dir)?;
    fs::write(apt_conf_dir.join("99sora"), "APT::Sandbox::User \"root\";\n")?;
    Ok(())
}

/// Recursively deletes a directory tree without following symlinks.
pub fn remove_dir_no_follow(path: &Path) -> std::io::Result<()> {
    let meta = match fs::symlink_metadata(path) {
        Ok(m) => m,
        Err(e) if e.kind() == std::io::ErrorKind::NotFound => return Ok(()),
        Err(e) => return Err(e),
    };
    if meta.file_type().is_symlink() || !meta.is_dir() {
        return fs::remove_file(path);
    }
    for entry in fs::read_dir(path)? {
        let entry = entry?;
        remove_dir_no_follow(&entry.path())?;
    }
    fs::remove_dir(path)
}

fn cleanup_old_archives(files_dir: &Path) {
    let Ok(entries) = fs::read_dir(files_dir) else { return };
    for entry in entries.flatten() {
        let name = entry.file_name();
        let s = name.to_string_lossy();
        if s.starts_with("ubuntu-base-") && s.ends_with(".tar.gz") {
            let _ = fs::remove_file(entry.path());
        }
    }
}

pub fn parse_selftest_output(raw: &str) -> Vec<SelfTestCheck> {
    let mut checks = Vec::new();
    let labels = [
        ("os", "Ubuntu release"),
        ("arch", "CPU architecture"),
        ("id", "Simulated root identity"),
        ("tmp_rw", "Temporary file write/read"),
        ("symlink", "PRoot link2symlink"),
        ("dns", "DNS configuration"),
    ];
    for (key, label) in labels {
        let prefix = format!("SORA_CHECK:{}:", key);
        let detail = raw
            .lines()
            .find_map(|l| l.trim().strip_prefix(&prefix))
            .map(|v| v.trim().to_string());
        let (passed, shown) = match detail {
            Some(v) if !v.is_empty() && v != "FAIL" => {
                let ok = if key == "tmp_rw" {
                    v == "ok"
                } else if key == "symlink" {
                    v == "ok"
                } else {
                    true
                };
                (ok, v)
            }
            Some(v) => (false, v),
            None => (false, "Missing output".to_string()),
        };
        checks.push(SelfTestCheck {
            name: label.to_string(),
            passed,
            detail: shown,
        });
    }
    checks
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_selftest_output_pass_and_fail() {
        let ok_raw = "\
SORA_CHECK:os:Ubuntu 24.04.5 LTS
SORA_CHECK:arch:aarch64
SORA_CHECK:id:0:root
SORA_CHECK:tmp_rw:ok
SORA_CHECK:symlink:ok
SORA_CHECK:dns:nameserver 8.8.8.8
";
        let checks = parse_selftest_output(ok_raw);
        assert_eq!(checks.len(), 6);
        assert!(checks.iter().all(|c| c.passed));

        let fail_raw = ok_raw.replace("SORA_CHECK:dns:nameserver 8.8.8.8", "SORA_CHECK:dns:FAIL");
        let checks2 = parse_selftest_output(&fail_raw);
        assert!(!checks2.iter().find(|c| c.name == "DNS configuration").unwrap().passed);
    }

    #[test]
    fn remove_dir_no_follow_preserves_symlink_target() {
        let base = std::env::temp_dir().join(format!("sora_rm_test_{}", std::process::id()));
        let _ = fs::remove_dir_all(&base);
        let rootfs = base.join("rootfs");
        let outside = base.join("outside");
        fs::create_dir_all(&rootfs).unwrap();
        fs::create_dir_all(&outside).unwrap();
        let sentinel = outside.join("keep.txt");
        fs::write(&sentinel, "do not delete").unwrap();
        #[cfg(unix)]
        std::os::unix::fs::symlink(&outside, rootfs.join("escape")).unwrap();

        remove_dir_no_follow(&rootfs).unwrap();
        assert!(!rootfs.exists());
        assert!(sentinel.exists());
        let _ = fs::remove_dir_all(&base);
    }

    #[test]
    fn writes_rootfs_config_replacing_symlink() {
        let base = std::env::temp_dir().join(format!("sora_cfg_test_{}", std::process::id()));
        let _ = fs::remove_dir_all(&base);
        fs::create_dir_all(base.join("etc")).unwrap();
        #[cfg(unix)]
        std::os::unix::fs::symlink("/nonexistent/resolv", base.join("etc/resolv.conf")).unwrap();

        write_rootfs_config(&base).unwrap();
        let content = fs::read_to_string(base.join("etc/resolv.conf")).unwrap();
        assert!(content.contains("nameserver 8.8.8.8"));
        let apt = fs::read_to_string(base.join("etc/apt/apt.conf.d/99sora")).unwrap();
        assert!(apt.contains("APT::Sandbox::User"));
        let _ = fs::remove_dir_all(&base);
    }
}
