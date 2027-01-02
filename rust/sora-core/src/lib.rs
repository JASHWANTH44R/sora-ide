pub mod agent_runtime;
pub mod agent_safety;
pub mod agent_store;
pub mod agent_tools;
pub mod arch;
pub mod build;
pub mod config;
pub mod diagnostics;
pub mod download;
pub mod extract;
pub mod fs_ops;
pub mod git;
pub mod linux;
pub mod lsp;
pub mod preview_outline;
pub mod project_tools;
pub mod projects;
pub mod search_history;
pub mod signing;
pub mod storage_sync;
pub mod templates;
pub mod terminal;
pub mod toolchain;

#[cfg(target_os = "android")]
mod jni_bridge;

use agent_runtime::AgentRuntime;
use arch::ArchCapabilities;
use build::BuildEngine;
use config::{AppConfig, EditorConfig};
use diagnostics::{DiagnosticsLog, Severity};
use git::GitEngine;
use linux::{LinuxEngine, LinuxPaths, LinuxStateSnapshot, ProotLaunchSpec};
use lsp::LspManager;
use projects::ProjectManager;
use serde::{Deserialize, Serialize};
use signing::SigningEngine;
use std::path::PathBuf;
use std::sync::{Arc, OnceLock, RwLock};
use storage_sync::StorageSyncEngine;
use toolchain::ToolchainEngine;

pub const CORE_VERSION: &str = env!("CARGO_PKG_VERSION");

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct InitResponse {
    pub ok: bool,
    pub core_version: String,
    pub app_version: String,
    pub android_sdk: i32,
    pub capabilities: ArchCapabilities,
    pub linux_ready: bool,
    pub error: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct LicenseEntry {
    pub name: String,
    pub version: String,
    pub license: String,
    pub source: String,
    pub note: String,
}

pub struct SoraEngine {
    pub capabilities: ArchCapabilities,
    pub app_version: String,
    pub android_sdk: i32,
    pub diagnostics: Arc<DiagnosticsLog>,
    pub linux: Arc<LinuxEngine>,
    pub toolchain: Arc<ToolchainEngine>,
    pub projects: Arc<ProjectManager>,
    pub build: Arc<BuildEngine>,
    pub signing: Arc<SigningEngine>,
    pub git: Arc<GitEngine>,
    pub lsp: Arc<LspManager>,
    pub sync: Arc<StorageSyncEngine>,
    pub agent: Arc<AgentRuntime>,
}

static ENGINE: OnceLock<RwLock<Option<Arc<SoraEngine>>>> = OnceLock::new();

fn engine_slot() -> &'static RwLock<Option<Arc<SoraEngine>>> {
    ENGINE.get_or_init(|| RwLock::new(None))
}

pub fn init_engine(
    files_dir: PathBuf,
    cache_dir: PathBuf,
    native_lib_dir: PathBuf,
    abi: &str,
    is_64bit: bool,
    android_sdk: i32,
    app_version: &str,
) -> InitResponse {
    let capabilities = ArchCapabilities::detect(abi, is_64bit);
    let diagnostics = Arc::new(DiagnosticsLog::new());
    let paths = LinuxPaths {
        files_dir: files_dir.clone(),
        cache_dir: cache_dir.clone(),
        native_lib_dir,
    };
    let linux = Arc::new(LinuxEngine::new(
        paths,
        capabilities.clone(),
        diagnostics.clone(),
    ));
    let toolchain = Arc::new(ToolchainEngine::new(
        files_dir.clone(),
        linux.clone(),
        capabilities.clone(),
        diagnostics.clone(),
    ));
    let projects = Arc::new(ProjectManager::new(
        files_dir.clone(),
        cache_dir,
        linux.clone(),
        diagnostics.clone(),
    ));
    let build = Arc::new(BuildEngine::new(
        files_dir.clone(),
        linux.clone(),
        diagnostics.clone(),
    ));
    let signing = Arc::new(SigningEngine::new(
        files_dir.clone(),
        linux.clone(),
        diagnostics.clone(),
    ));
    let git = Arc::new(GitEngine::new(linux.clone()));
    let lsp = Arc::new(LspManager::new(linux.clone()));
    let sync = Arc::new(StorageSyncEngine::new(
        files_dir.clone(),
        projects.clone(),
        diagnostics.clone(),
    ));
    let agent = Arc::new(AgentRuntime::new(
        files_dir,
        linux.clone(),
        build.clone(),
        git.clone(),
        diagnostics.clone(),
    ));
    let linux_ready = linux.is_ready();

    diagnostics.record(
        Severity::Info,
        "core",
        format!(
            "sora-core {} initialized ({}, API {}, linux_ready={})",
            CORE_VERSION, capabilities.abi, android_sdk, linux_ready
        ),
        None,
    );
    if !capabilities.full_toolchain_supported {
        diagnostics.record(
            Severity::Warn,
            "arch",
            &capabilities.summary,
            Some("Use a 64-bit arm64-v8a device for full JDK/Android SDK/NDK builds."),
        );
    }

    let engine = Arc::new(SoraEngine {
        capabilities: capabilities.clone(),
        app_version: app_version.to_string(),
        android_sdk,
        diagnostics,
        linux,
        toolchain,
        projects,
        build,
        signing,
        git,
        lsp,
        sync,
        agent,
    });
    let mut slot = engine_slot().write().unwrap_or_else(|e| e.into_inner());
    *slot = Some(engine);

    InitResponse {
        ok: true,
        core_version: CORE_VERSION.to_string(),
        app_version: app_version.to_string(),
        android_sdk,
        capabilities,
        linux_ready,
        error: None,
    }
}

pub fn current_engine() -> Result<Arc<SoraEngine>, String> {
    let slot = engine_slot().read().unwrap_or_else(|e| e.into_inner());
    slot.clone()
        .ok_or_else(|| "sora-core is not initialized yet".to_string())
}

pub fn normalize_config_json(raw: &str) -> Result<String, String> {
    let cfg = AppConfig::from_json_normalized(raw).map_err(|e| e.to_string())?;
    serde_json::to_string(&cfg).map_err(|e| e.to_string())
}

pub fn normalize_editor_config_json(raw: &str) -> Result<String, String> {
    let cfg: EditorConfig = serde_json::from_str(raw).map_err(|e| e.to_string())?;
    serde_json::to_string(&cfg.normalize()).map_err(|e| e.to_string())
}

pub fn build_shell_spec_json(cmd_json: &str, fast_proot: bool) -> Result<ProotLaunchSpec, String> {
    let engine = current_engine()?;
    let args: Vec<String> = serde_json::from_str(cmd_json).map_err(|e| e.to_string())?;
    let refs: Vec<&str> = args.iter().map(|s| s.as_str()).collect();
    engine.linux.build_shell_spec(&refs, fast_proot)
}

pub fn linux_snapshot() -> Result<LinuxStateSnapshot, String> {
    Ok(current_engine()?.linux.snapshot())
}

/// Verified license disclosures for dependencies bundled in Phases 1–4.
pub fn open_source_licenses() -> Vec<LicenseEntry> {
    vec![
        LicenseEntry {
            name: "sora-core".into(),
            version: CORE_VERSION.into(),
            license: "Apache-2.0".into(),
            source: "sora.ide".into(),
            note: "Rust native engine (config, diagnostics, downloads, extraction, PRoot, toolchain, projects, templates, fs ops, editor utils).".into(),
        },
        LicenseEntry {
            name: "sora-editor & language-textmate".into(),
            version: "0.24.4".into(),
            license: "LGPL-2.1-only".into(),
            source: "https://github.com/Rosemoe/sora-editor".into(),
            note: "Android code editor view and TextMate grammar runtime. Self-authored grammars are bundled for 36 languages.".into(),
        },
        LicenseEntry {
            name: "Termux terminal-emulator & terminal-view".into(),
            version: "v0.118.0".into(),
            license: "Apache-2.0".into(),
            source: "https://github.com/termux/termux-app".into(),
            note: "Terminal emulation and Android view component.".into(),
        },
        LicenseEntry {
            name: "PRoot (Termux build)".into(),
            version: "5.1.107".into(),
            license: "GPL-2.0-or-later".into(),
            source: "https://github.com/termux/proot".into(),
            note: "User-space chroot/mount/link2symlink runtime. Source compliance required before redistribution.".into(),
        },
        LicenseEntry {
            name: "libtalloc".into(),
            version: "2.6.0".into(),
            license: "LGPL-3.0-or-later".into(),
            source: "https://talloc.samba.org/".into(),
            note: "Hierarchical memory allocator dynamically linked by PRoot.".into(),
        },
        LicenseEntry {
            name: "libandroid-shmem".into(),
            version: "0.7".into(),
            license: "BSD-3-Clause".into(),
            source: "https://github.com/termux/libandroid-shmem".into(),
            note: "System V shared memory shim for Android.".into(),
        },
        LicenseEntry {
            name: "aapt2 (static arm64/arm32)".into(),
            version: "37.0.0".into(),
            license: "Apache-2.0".into(),
            source: "https://github.com/lzhiyong/android-sdk-tools".into(),
            note: "Statically linked Android Asset Packaging Tool bundled as libaapt2.so for on-device Gradle resource builds.".into(),
        },
        LicenseEntry {
            name: "Ubuntu Base 24.04 LTS".into(),
            version: "24.04".into(),
            license: "Multiple open-source licenses (Canonical)".into(),
            source: "https://cdimage.ubuntu.com/ubuntu-base/releases/24.04/release/".into(),
            note: "Downloaded on first run directly from Canonical CDN with SHA-256 verification.".into(),
        },
        LicenseEntry {
            name: "Rust crates (ureq, rustls, ring, serde, sha1, sha2, flate2, tar, zip, hex, libc, jni)".into(),
            version: "crates.io".into(),
            license: "MIT / Apache-2.0 / ISC".into(),
            source: "https://crates.io/".into(),
            note: "Pure-Rust TLS networking, hashing, archive extraction, serialization, and JNI bindings.".into(),
        },
        LicenseEntry {
            name: "AndroidX, Jetpack Compose & Material 3".into(),
            version: "BOM 2025.06.01".into(),
            license: "Apache-2.0".into(),
            source: "https://developer.android.com/jetpack".into(),
            note: "Android UI toolkit, DataStore, Lifecycle, and Material icons.".into(),
        },
    ]
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::fs;

    #[test]
    fn engine_init_and_shell_spec_work_on_host() {
        let base = std::env::temp_dir().join(format!("sora_engine_test_{}", std::process::id()));
        let _ = fs::remove_dir_all(&base);
        let files = base.join("files");
        let cache = base.join("cache");
        let libs = base.join("libs");
        fs::create_dir_all(&files).unwrap();
        fs::create_dir_all(&cache).unwrap();
        fs::create_dir_all(&libs).unwrap();
        fs::write(libs.join("libproot.so"), b"stub").unwrap();
        fs::write(libs.join("libtalloc.so"), b"stub").unwrap();

        let resp = init_engine(files, cache, libs, "arm64-v8a", true, 36, "0.4.0");
        assert!(resp.ok);
        assert!(resp.capabilities.full_toolchain_supported);
        assert!(!resp.linux_ready);

        let spec = build_shell_spec_json(r#"["/bin/bash","-l"]"#, true).unwrap();
        assert!(spec.args.contains(&"--link2symlink".to_string()));
        let tc = current_engine().unwrap().toolchain.snapshot();
        assert_eq!(tc.manifest.target_agp, "8.11-8.13");
        assert!(open_source_licenses().iter().any(|l| l.name.contains("sora-editor")));

        let _ = fs::remove_dir_all(&base);
    }
}
