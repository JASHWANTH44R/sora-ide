use crate::arch::ArchCapabilities;
use crate::diagnostics::{DiagnosticsLog, Severity};
use crate::download::{
    build_agent, check_disk_space, download_resumable, verify_checksum, DownloadError,
};
use crate::extract::{extract_tar_gz, extract_zip, single_top_subdir};
use crate::linux::{remove_dir_no_follow, LinuxEngine};
use serde::{Deserialize, Serialize};
use std::collections::{BTreeMap, BTreeSet};
use std::fs;
use std::io::{BufRead, BufReader};
use std::path::{Path, PathBuf};
use std::process::{Command, Stdio};
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{Arc, Mutex};
use std::time::{Instant, SystemTime, UNIX_EPOCH};

const INSTALL_ROOT_IN_ROOTFS: &str = "opt/sora";

#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq)]
#[serde(rename_all = "snake_case")]
pub enum ToolSourceKind {
    Archive,
    AdoptiumApi,
    AptPackage,
}

#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq)]
#[serde(rename_all = "snake_case")]
pub enum ArchiveFormat {
    Zip,
    TarGz,
    TarXz,
    None,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ToolVersionSpec {
    pub version: String,
    pub label: String,
    pub recommended: bool,
    pub size_bytes: u64,
    pub source_kind: ToolSourceKind,
    pub archive_format: ArchiveFormat,
    pub url: String,
    pub checksum_algo: String,
    pub checksum: String,
    pub apt_package: Option<String>,
    pub note: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ToolSpec {
    pub id: String,
    pub name: String,
    pub description: String,
    pub step_order: u32,
    pub requires_ubuntu: bool,
    pub requires_aarch64: bool,
    pub default_version: String,
    pub versions: Vec<ToolVersionSpec>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct CompatibilityIssue {
    pub severity: String, // "block" or "warn"
    pub title: String,
    pub detail: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct CompatibilityReport {
    pub blocked: bool,
    pub issues: Vec<CompatibilityIssue>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct InstalledTool {
    pub tool_id: String,
    pub version: String,
    pub install_dir: String,
    pub home_dir: String,
    pub files_extracted: u64,
    pub size_bytes: u64,
    pub installed_at_ms: u64,
}

#[derive(Debug, Clone, Serialize, Deserialize, Default)]
pub struct ToolchainManifest {
    pub installed: BTreeMap<String, InstalledTool>,
    pub skipped: BTreeSet<String>,
    pub selected: BTreeMap<String, String>,
    pub target_agp: String,
}

#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq, Default)]
#[serde(rename_all = "snake_case")]
pub enum ToolchainPhase {
    #[default]
    Idle,
    Resolving,
    Downloading,
    Verifying,
    Extracting,
    Configuring,
    Testing,
    Completed,
    Failed,
    Cancelled,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct LspTestResult {
    pub tool_id: String,
    pub version: String,
    pub ok: bool,
    pub latency_ms: u64,
    pub output: String,
}

#[derive(Debug, Clone, Serialize, Deserialize, Default)]
pub struct ToolchainStateSnapshot {
    pub busy: bool,
    pub active_tool_id: Option<String>,
    pub active_version: Option<String>,
    pub queue_done: usize,
    pub queue_total: usize,
    pub phase: ToolchainPhase,
    pub status_message: String,
    pub progress: Option<f32>,
    pub bytes_downloaded: u64,
    pub total_bytes: Option<u64>,
    pub bytes_per_sec: u64,
    pub files_extracted: u64,
    pub error: Option<String>,
    pub recovery_hint: Option<String>,
    pub output: String,
    pub manifest: ToolchainManifest,
    pub last_lsp_test: Option<LspTestResult>,
}

pub fn agp_bands() -> Vec<&'static str> {
    vec!["8.11-8.13", "8.5-8.7", "9.x", "7.4"]
}

/// Complete catalog covering every tool and version required by master prompt section 3.
/// URLs, sizes, and SHA-256 / SHA-1 checksums were verified live against upstream releases.
pub fn catalog() -> Vec<ToolSpec> {
    vec![
        ToolSpec {
            id: "jdk".into(),
            name: "JDK (Eclipse Temurin)".into(),
            description: "Java Development Kit for Gradle, Kotlin, Android tools, and Java/Kotlin LSPs.".into(),
            step_order: 1,
            requires_ubuntu: true,
            requires_aarch64: true,
            default_version: "21".into(),
            versions: vec![
                ToolVersionSpec {
                    version: "8".into(),
                    label: "JDK 8 (Legacy)".into(),
                    recommended: false,
                    size_bytes: 102_672_241,
                    source_kind: ToolSourceKind::AdoptiumApi,
                    archive_format: ArchiveFormat::TarGz,
                    url: "https://api.adoptium.net/v3/assets/latest/8/hotspot?architecture=aarch64&image_type=jdk&os=linux&vendor=eclipse".into(),
                    checksum_algo: "sha256".into(),
                    checksum: String::new(),
                    apt_package: None,
                    note: Some("Legacy Gradle 6.x only; incompatible with AGP 8+.".into()),
                },
                ToolVersionSpec {
                    version: "11".into(),
                    label: "JDK 11 (LTS)".into(),
                    recommended: false,
                    size_bytes: 192_469_317,
                    source_kind: ToolSourceKind::AdoptiumApi,
                    archive_format: ArchiveFormat::TarGz,
                    url: "https://api.adoptium.net/v3/assets/latest/11/hotspot?architecture=aarch64&image_type=jdk&os=linux&vendor=eclipse".into(),
                    checksum_algo: "sha256".into(),
                    checksum: String::new(),
                    apt_package: None,
                    note: Some("Compatible with AGP 7.x; AGP 8+ requires JDK 17 or 21.".into()),
                },
                ToolVersionSpec {
                    version: "17".into(),
                    label: "JDK 17 (LTS)".into(),
                    recommended: false,
                    size_bytes: 192_348_076,
                    source_kind: ToolSourceKind::AdoptiumApi,
                    archive_format: ArchiveFormat::TarGz,
                    url: "https://api.adoptium.net/v3/assets/latest/17/hotspot?architecture=aarch64&image_type=jdk&os=linux&vendor=eclipse".into(),
                    checksum_algo: "sha256".into(),
                    checksum: String::new(),
                    apt_package: None,
                    note: Some("Solid LTS for AGP 8.x and Gradle 8.x.".into()),
                },
                ToolVersionSpec {
                    version: "21".into(),
                    label: "JDK 21 (LTS • Recommended)".into(),
                    recommended: true,
                    size_bytes: 206_031_041,
                    source_kind: ToolSourceKind::AdoptiumApi,
                    archive_format: ArchiveFormat::TarGz,
                    url: "https://api.adoptium.net/v3/assets/latest/21/hotspot?architecture=aarch64&image_type=jdk&os=linux&vendor=eclipse".into(),
                    checksum_algo: "sha256".into(),
                    checksum: String::new(),
                    apt_package: None,
                    note: Some("Recommended for Gradle 8.11–8.14, Gradle 9.x, AGP 8.11+, and Eclipse jdtls 1.64.".into()),
                },
                ToolVersionSpec {
                    version: "25".into(),
                    label: "JDK 25 (LTS)".into(),
                    recommended: false,
                    size_bytes: 140_197_557,
                    source_kind: ToolSourceKind::AdoptiumApi,
                    archive_format: ArchiveFormat::TarGz,
                    url: "https://api.adoptium.net/v3/assets/latest/25/hotspot?architecture=aarch64&image_type=jdk&os=linux&vendor=eclipse".into(),
                    checksum_algo: "sha256".into(),
                    checksum: String::new(),
                    apt_package: None,
                    note: Some("Requires Gradle 9.x; blocked with Gradle 6/8.".into()),
                },
            ],
        },
        ToolSpec {
            id: "gradle".into(),
            name: "Gradle".into(),
            description: "Build automation tool used to compile and package Android projects.".into(),
            step_order: 2,
            requires_ubuntu: true,
            requires_aarch64: true,
            default_version: "8.14".into(),
            versions: vec![
                gradle_ver("6.9.4", false, 107_679_459, "3e240228538de9f18772a574e99a0ba959e83d6ef351014381acd9631781389a", Some("Legacy JDK 8–15 projects only.")),
                gradle_ver("8.9", false, 136_114_148, "d725d707bfabd4dfdc958c624003b3c80accc03f7037b5122c4b1d0ef15cecab", Some("Compatible with JDK 8–22 and AGP 8.5–8.7.")),
                gradle_ver("8.11.1", false, 136_920_070, "f397b287023acdba1e9f6fc5ea72d22dd63669d59ed4a289a29b1a76eee151c6", Some("Compatible with AGP 8.9–8.11.")),
                gradle_ver("8.13", false, 136_983_045, "20f1b1176237254a6fc204d8434196fa11a4cfb387567519c61556e8710aed78", Some("Recommended baseline for AGP 8.11.1.")),
                gradle_ver("8.14", true, 137_391_539, "61ad310d3c7d3e5da131b76bbf22b5a4c0786e9d892dae8c1658d4b484de3caa", Some("Latest Gradle 8.x LTS line for JDK 17/21 and AGP 8.11–8.13.")),
                gradle_ver("9.7.1", false, 151_433_392, "acd53f1edaf02f1a8ff99879f8a34b302661a057d9b063ae9e35b552f804d20a", Some("Requires JDK 17–25 and Kotlin 2.1+.")),
            ],
        },
        ToolSpec {
            id: "kotlin".into(),
            name: "Kotlin Compiler".into(),
            description: "Standalone Kotlin command-line compiler (kotlinc).".into(),
            step_order: 3,
            requires_ubuntu: true,
            requires_aarch64: true,
            default_version: "2.1.20".into(),
            versions: vec![
                kotlin_ver("1.9.24", false, 91_056_044, "eb7b68e01029fa67bc8d060ee54c12018f2c60ddc438cf21db14517229aa693b", Some("Legacy Kotlin 1.9; incompatible with Gradle 9.")),
                kotlin_ver("2.1.0", false, 86_409_360, "b6698d5728ad8f9edcdd01617d638073191d8a03139cc538a391b4e3759ad297", None),
                kotlin_ver("2.1.20", true, 86_919_262, "a118197b0de55ffab2bc8d5cd03a5e39033cfb53383d6931bc761dec0784891a", Some("Matches recommended AGP 8.11–8.13 Compose templates.")),
                kotlin_ver("2.3.21", false, 83_084_350, "a8cfc1d62cd4d0de4d04f42575e40135bd620588c17d568a20eb9c7c259af14f", None),
                kotlin_ver("2.4.10", false, 87_077_443, "473dd66c7a3ef4b182065b3da670466c1bf2773a9dbb0ed8b33a39fe9d4f876d", Some("Requires Gradle 8.9+ or 9.x.")),
            ],
        },
        ToolSpec {
            id: "cmdline_tools".into(),
            name: "Android Command-line Tools".into(),
            description: "Official sdkmanager, avdmanager, and SDK utilities (repository2-3.xml).".into(),
            step_order: 4,
            requires_ubuntu: true,
            requires_aarch64: true,
            default_version: "24.0".into(),
            versions: vec![ToolVersionSpec {
                version: "24.0".into(),
                label: "24.0 (latest • Recommended)".into(),
                recommended: true,
                size_bytes: 172_115_615,
                source_kind: ToolSourceKind::Archive,
                archive_format: ArchiveFormat::Zip,
                url: "https://dl.google.com/android/repository/commandlinetools-linux-17093898_latest.zip".into(),
                checksum_algo: "sha1".into(),
                checksum: "004febf4fc1c08a429c3a8bb9811ce5b48c69652".into(),
                apt_package: None,
                note: Some("Verified SHA-1 from Google Android repository2-3.xml.".into()),
            }],
        },
        ToolSpec {
            id: "platform".into(),
            name: "Android SDK Platform".into(),
            description: "Android framework android.jar and API stubs for compileSdk/targetSdk.".into(),
            step_order: 5,
            requires_ubuntu: true,
            requires_aarch64: true,
            default_version: "36".into(),
            versions: vec![
                sdk_platform("34", "API 34 (Android 14)", false, 63_180_081, "platform-34-ext7_r03.zip", "1f2e9478d6a7601425ceaa553311dc43191f103d"),
                sdk_platform("35", "API 35 (Android 15)", false, 64_273_788, "platform-35_r02.zip", "0bb560a90a7a2cbd0dd8348224d518b638fe7949"),
                sdk_platform("36", "API 36 (Android 16 • Recommended)", true, 65_878_410, "platform-36_r02.zip", "2c1a80dd4d9f7d0e6dd336ec603d9b5c55a6f576"),
            ],
        },
        ToolSpec {
            id: "build_tools".into(),
            name: "Android Build-Tools".into(),
            description: "d8, apksigner, zipalign, and Android build utilities.".into(),
            step_order: 6,
            requires_ubuntu: true,
            requires_aarch64: true,
            default_version: "36.0.0".into(),
            versions: vec![
                sdk_bt("34.0.0", false, 61_224_257, "build-tools_r34-linux.zip", "d6d58e0c6925a9e4d9a541e84cd1f405c2f9d2a9"),
                sdk_bt("35.0.0", false, 61_958_799, "build-tools_r35_linux.zip", "2cfaa0bbb2336e9ec18ed3ecea84fa2e2af607bc"),
                sdk_bt("36.0.0", true, 63_737_259, "build-tools_r36_linux.zip", "b0b6376977657e8ad9b969bacf4093601da2c6fb"),
            ],
        },
        ToolSpec {
            id: "ndk".into(),
            name: "Android NDK (aarch64)".into(),
            description: "Community aarch64-linux-gnu NDK toolchain for Native C++ & Game Activity builds.".into(),
            step_order: 7,
            requires_ubuntu: true,
            requires_aarch64: true,
            default_version: "r28".into(),
            versions: vec![
                ndk_ver("r27", "r27 (LTS)", false, 123_905_812, "542c2f2e156f5d3a970e501865607d54f29733e3c9dd1e73e8c0fed6ed8769a9"),
                ndk_ver("r28", "r28 (LTS • Recommended)", true, 136_707_016, "36b4e2e4c4422e71008e84628795c41b13d4462e31090196f616c5ecdaa2efd6"),
                ndk_ver("r29", "r29", false, 169_645_832, "ee79bfb38f64b36b4a415762ffcf9960e05a7dc5dc239b2366d932943bf09917"),
                ndk_ver("r30", "r30 (Latest)", false, 179_790_648, "242edaa661dac47102468ce168b9347bea1664d82de5104160492a09ea4f6ddc"),
            ],
        },
        ToolSpec {
            id: "cmake".into(),
            name: "CMake (aarch64)".into(),
            description: "Cross-platform C/C++ build generator used with NDK projects.".into(),
            step_order: 8,
            requires_ubuntu: true,
            requires_aarch64: true,
            default_version: "3.31.6".into(),
            versions: vec![
                ToolVersionSpec {
                    version: "3.31.6".into(),
                    label: "3.31.6 (Recommended)".into(),
                    recommended: true,
                    size_bytes: 56_304_869,
                    source_kind: ToolSourceKind::Archive,
                    archive_format: ArchiveFormat::TarGz,
                    url: "https://github.com/Kitware/CMake/releases/download/v3.31.6/cmake-3.31.6-linux-aarch64.tar.gz".into(),
                    checksum_algo: "sha256".into(),
                    checksum: "b4cc788d63112b2749b40627e719eb5d3b8ed8f00c36d77189f4019cfe64bc9e".into(),
                    apt_package: None,
                    note: None,
                },
                ToolVersionSpec {
                    version: "4.4.5".into(),
                    label: "4.4.5 (Latest)".into(),
                    recommended: false,
                    size_bytes: 52_041_209,
                    source_kind: ToolSourceKind::Archive,
                    archive_format: ArchiveFormat::TarGz,
                    url: "https://github.com/Kitware/CMake/releases/download/v4.4.5/cmake-4.4.5-linux-aarch64.tar.gz".into(),
                    checksum_algo: "sha256".into(),
                    checksum: "301d5063ab259577c1b57ce5490b1aab9ea5c56dc4c822f73499553dab94925f".into(),
                    apt_package: None,
                    note: Some("CMake 4.x removed compatibility with very old cmake_minimum_required < 3.5.".into()),
                },
            ],
        },
        ToolSpec {
            id: "ninja".into(),
            name: "Ninja (aarch64)".into(),
            description: "Fast build runner invoked by CMake for native Android code.".into(),
            step_order: 9,
            requires_ubuntu: true,
            requires_aarch64: true,
            default_version: "1.13.2".into(),
            versions: vec![
                ToolVersionSpec {
                    version: "1.12.1".into(),
                    label: "1.12.1".into(),
                    recommended: false,
                    size_bytes: 121_787,
                    source_kind: ToolSourceKind::Archive,
                    archive_format: ArchiveFormat::Zip,
                    url: "https://github.com/ninja-build/ninja/releases/download/v1.12.1/ninja-linux-aarch64.zip".into(),
                    checksum_algo: "sha256".into(),
                    checksum: "5c25c6570b0155e95fce5918cb95f1ad9870df5768653afe128db822301a05a1".into(),
                    apt_package: None,
                    note: None,
                },
                ToolVersionSpec {
                    version: "1.13.2".into(),
                    label: "1.13.2 (Recommended)".into(),
                    recommended: true,
                    size_bytes: 126_256,
                    source_kind: ToolSourceKind::Archive,
                    archive_format: ArchiveFormat::Zip,
                    url: "https://github.com/ninja-build/ninja/releases/download/v1.13.2/ninja-linux-aarch64.zip".into(),
                    checksum_algo: "sha256".into(),
                    checksum: "fd2cacc8050a7f12a16a2e48f9e06fca5c14fc4c2bee2babb67b58be17a607fc".into(),
                    apt_package: None,
                    note: None,
                },
            ],
        },
        ToolSpec {
            id: "lsp_kotlin".into(),
            name: "Kotlin Language Server".into(),
            description: "Optional Kotlin diagnostics, completion, and symbol rename (fwcd/kotlin-language-server).".into(),
            step_order: 10,
            requires_ubuntu: true,
            requires_aarch64: true,
            default_version: "1.3.13".into(),
            versions: vec![ToolVersionSpec {
                version: "1.3.13".into(),
                label: "1.3.13 (Recommended)".into(),
                recommended: true,
                size_bytes: 87_291_855,
                source_kind: ToolSourceKind::Archive,
                archive_format: ArchiveFormat::Zip,
                url: "https://github.com/fwcd/kotlin-language-server/releases/download/1.3.13/server.zip".into(),
                checksum_algo: "sha256".into(),
                checksum: "4fe7d71d087b307c7869036171bd9d8c6a4284cd7c25b89098b0a24eb2d9b6d2".into(),
                apt_package: None,
                note: Some("Requires JDK 17 or 21.".into()),
            }],
        },
        ToolSpec {
            id: "lsp_java".into(),
            name: "Java Language Server (jdtls)".into(),
            description: "Eclipse JDT Language Server for Java diagnostics and completion.".into(),
            step_order: 11,
            requires_ubuntu: true,
            requires_aarch64: true,
            default_version: "1.64.0".into(),
            versions: vec![ToolVersionSpec {
                version: "1.64.0".into(),
                label: "1.64.0 (Recommended)".into(),
                recommended: true,
                size_bytes: 50_600_952,
                source_kind: ToolSourceKind::Archive,
                archive_format: ArchiveFormat::TarGz,
                url: "https://download.eclipse.org/jdtls/milestones/1.64.0/jdt-language-server-1.64.0-202612071418.tar.gz".into(),
                checksum_algo: "sha256".into(),
                checksum: "3621cbc4649c676873676bfde8bcf07bf3ed08da19e04bd98ab8aff5debdf6fd".into(),
                apt_package: None,
                note: Some("Requires JDK 21 or newer.".into()),
            }],
        },
        ToolSpec {
            id: "lsp_clangd".into(),
            name: "C/C++ Language Server (clangd)".into(),
            description: "LLVM clangd installed natively from Ubuntu 24.04 apt arm64 repositories.".into(),
            step_order: 12,
            requires_ubuntu: true,
            requires_aarch64: true,
            default_version: "ubuntu-apt".into(),
            versions: vec![ToolVersionSpec {
                version: "ubuntu-apt".into(),
                label: "Ubuntu 24.04 apt (Recommended)".into(),
                recommended: true,
                size_bytes: 45_000_000,
                source_kind: ToolSourceKind::AptPackage,
                archive_format: ArchiveFormat::None,
                url: "https://ports.ubuntu.com/ubuntu-ports/".into(),
                checksum_algo: "apt".into(),
                checksum: String::new(),
                apt_package: Some("clangd".into()),
                note: Some("Verified via apt GPG signatures inside Ubuntu 24.04 PRoot.".into()),
            }],
        },
    ]
}

fn gradle_ver(version: &str, recommended: bool, size: u64, sha256: &str, note: Option<&str>) -> ToolVersionSpec {
    ToolVersionSpec {
        version: version.into(),
        label: if recommended { format!("{} (Recommended)", version) } else { version.into() },
        recommended,
        size_bytes: size,
        source_kind: ToolSourceKind::Archive,
        archive_format: ArchiveFormat::Zip,
        url: format!("https://services.gradle.org/distributions/gradle-{}-bin.zip", version),
        checksum_algo: "sha256".into(),
        checksum: sha256.into(),
        apt_package: None,
        note: note.map(String::from),
    }
}

fn kotlin_ver(version: &str, recommended: bool, size: u64, sha256: &str, note: Option<&str>) -> ToolVersionSpec {
    ToolVersionSpec {
        version: version.into(),
        label: if recommended { format!("{} (Recommended)", version) } else { version.into() },
        recommended,
        size_bytes: size,
        source_kind: ToolSourceKind::Archive,
        archive_format: ArchiveFormat::Zip,
        url: format!("https://github.com/JetBrains/kotlin/releases/download/v{}/kotlin-compiler-{}.zip", version, version),
        checksum_algo: "sha256".into(),
        checksum: sha256.into(),
        apt_package: None,
        note: note.map(String::from),
    }
}

fn sdk_platform(api: &str, label: &str, recommended: bool, size: u64, zip_name: &str, sha1: &str) -> ToolVersionSpec {
    ToolVersionSpec {
        version: api.into(),
        label: label.into(),
        recommended,
        size_bytes: size,
        source_kind: ToolSourceKind::Archive,
        archive_format: ArchiveFormat::Zip,
        url: format!("https://dl.google.com/android/repository/{}", zip_name),
        checksum_algo: "sha1".into(),
        checksum: sha1.into(),
        apt_package: None,
        note: Some("Verified SHA-1 from Google Android repository2-3.xml.".into()),
    }
}

fn sdk_bt(ver: &str, recommended: bool, size: u64, zip_name: &str, sha1: &str) -> ToolVersionSpec {
    ToolVersionSpec {
        version: ver.into(),
        label: if recommended { format!("{} (Recommended)", ver) } else { ver.into() },
        recommended,
        size_bytes: size,
        source_kind: ToolSourceKind::Archive,
        archive_format: ArchiveFormat::Zip,
        url: format!("https://dl.google.com/android/repository/{}", zip_name),
        checksum_algo: "sha1".into(),
        checksum: sha1.into(),
        apt_package: None,
        note: Some("Uses Google SHA-1 manifest. Note: on arm64 phones, aapt2 override is wired in Phase 5.".into()),
    }
}

fn ndk_ver(tag: &str, label: &str, recommended: bool, size: u64, sha256: &str) -> ToolVersionSpec {
    ToolVersionSpec {
        version: tag.into(),
        label: label.into(),
        recommended,
        size_bytes: size,
        source_kind: ToolSourceKind::Archive,
        archive_format: ArchiveFormat::TarXz,
        url: format!("https://github.com/HomuHomu833/android-ndk-custom/releases/download/{}/android-ndk-{}-aarch64-linux-gnu.tar.xz", tag, tag),
        checksum_algo: "sha256".into(),
        checksum: sha256.into(),
        apt_package: None,
        note: Some("Requires xz-utils in Ubuntu 24.04 to extract .tar.xz.".into()),
    }
}

/// Evaluates compatibility across JDK, Gradle, Kotlin, AGP, and language servers.
/// Returns `blocked = true` when any selected combination is known to fail.
pub fn check_compatibility(
    jdk: Option<&str>,
    gradle: Option<&str>,
    kotlin: Option<&str>,
    agp_band: Option<&str>,
    lsp_java: Option<&str>,
    lsp_kotlin: Option<&str>,
) -> CompatibilityReport {
    let mut issues = Vec::new();
    let jdk_num = jdk.and_then(|v| v.parse::<u32>().ok());
    let gradle_major = gradle.and_then(|v| v.split('.').next()?.parse::<u32>().ok());
    let gradle_minor = gradle.and_then(|v| v.split('.').nth(1)?.parse::<u32>().ok());
    let kotlin_major = kotlin.and_then(|v| v.split('.').next()?.parse::<u32>().ok());
    let kotlin_minor = kotlin.and_then(|v| v.split('.').nth(1)?.parse::<u32>().ok());

    // JDK vs Gradle
    if let (Some(j), Some(gm), Some(gmin)) = (jdk_num, gradle_major, gradle_minor) {
        match gm {
            6 if j > 15 => issues.push(block(
                format!("Gradle {} cannot run on JDK {}", gradle.unwrap_or(""), j),
                "Gradle 6.9.4 supports JDK 8–15 only. Select JDK 8/11 or upgrade Gradle to 8.x/9.x.",
            )),
            8 if j >= 25 => issues.push(block(
                format!("Gradle {} cannot run on JDK {}", gradle.unwrap_or(""), j),
                "Gradle 8.x does not support JDK 25. Select JDK 17/21 or switch Gradle to 9.7.1.",
            )),
            8 if gmin == 9 && j >= 23 => issues.push(block(
                "Gradle 8.9 requires JDK 22 or older",
                "Select JDK 17/21 or upgrade Gradle to 8.11.1–8.14.",
            )),
            9 if j < 17 => issues.push(block(
                format!("Gradle {} requires JDK 17 or newer", gradle.unwrap_or("")),
                "Switch JDK to 17, 21, or 25.",
            )),
            _ => {}
        }
    }

    // Gradle vs Kotlin
    if let (Some(gm), Some(gmin), Some(km), Some(kmin)) = (gradle_major, gradle_minor, kotlin_major, kotlin_minor) {
        if gm == 6 && km >= 2 {
            issues.push(block(
                format!("Kotlin {} requires Gradle 8.x or newer", kotlin.unwrap_or("")),
                "Gradle 6.9.4 cannot run Kotlin 2.x Gradle plugins.",
            ));
        }
        if gm == 9 && km == 1 {
            issues.push(block(
                "Kotlin 1.9.24 is incompatible with Gradle 9.x",
                "Select Kotlin 2.1.0+ or downgrade Gradle to 8.14.",
            ));
        }
        if gm == 8 && gmin < 9 && km == 2 && kmin >= 3 {
            issues.push(block(
                format!("Kotlin {} requires Gradle 8.9+", kotlin.unwrap_or("")),
                "Choose Gradle 8.9, 8.11.1, 8.13, 8.14, or 9.7.1.",
            ));
        }
    }

    // AGP band checks
    if let Some(agp) = agp_band {
        match agp {
            "8.11-8.13" => {
                if let Some(j) = jdk_num {
                    if j < 17 || j >= 25 {
                        issues.push(block(
                            format!("AGP 8.11–8.13 requires JDK 17 or 21 (got JDK {})", j),
                            "Select JDK 17 or JDK 21 (recommended).",
                        ));
                    }
                }
                if let (Some(gm), Some(gmin)) = (gradle_major, gradle_minor) {
                    if gm < 8 || (gm == 8 && gmin < 11) {
                        issues.push(block(
                            format!("AGP 8.11–8.13 requires Gradle 8.11.1+ (got {})", gradle.unwrap_or("")),
                            "Select Gradle 8.11.1, 8.13, or 8.14 (recommended).",
                        ));
                    }
                }
            }
            "8.5-8.7" => {
                if let Some(j) = jdk_num {
                    if j < 17 || j > 21 {
                        issues.push(block(
                            format!("AGP 8.5–8.7 requires JDK 17–21 (got JDK {})", j),
                            "Select JDK 17 or JDK 21.",
                        ));
                    }
                }
                if let Some(gm) = gradle_major {
                    if gm < 8 {
                        issues.push(block(
                            "AGP 8.5–8.7 requires Gradle 8.9+",
                            "Upgrade Gradle to 8.9 or newer.",
                        ));
                    }
                }
            }
            "9.x" => {
                if let Some(j) = jdk_num {
                    if j < 17 {
                        issues.push(block(
                            format!("AGP 9.x requires JDK 17–25 (got JDK {})", j),
                            "Select JDK 21 or JDK 25.",
                        ));
                    }
                }
                if let Some(gm) = gradle_major {
                    if gm < 9 {
                        issues.push(block(
                            format!("AGP 9.x requires Gradle 9.x (got {})", gradle.unwrap_or("")),
                            "Select Gradle 9.7.1.",
                        ));
                    }
                }
                if let Some(km) = kotlin_major {
                    if km < 2 {
                        issues.push(block(
                            "AGP 9.x requires Kotlin 2.1+ (blocked Kotlin 1.9.24)",
                            "Select Kotlin 2.1.20, 2.3.21, or 2.4.10.",
                        ));
                    }
                }
            }
            "7.4" => {
                if let Some(j) = jdk_num {
                    if j < 11 || j > 17 {
                        issues.push(block(
                            format!("AGP 7.4 requires JDK 11–17 (got JDK {})", j),
                            "Select JDK 11 or JDK 17 for AGP 7.4 projects.",
                        ));
                    }
                }
                if let Some(gm) = gradle_major {
                    if gm >= 9 {
                        issues.push(block(
                            "AGP 7.4 is incompatible with Gradle 9.x",
                            "Use Gradle 8.9 or move to AGP 8.11+.",
                        ));
                    }
                }
            }
            _ => {}
        }
    }

    // Language server JDK constraints
    if lsp_java.is_some() {
        if let Some(j) = jdk_num {
            if j < 21 {
                issues.push(block(
                    format!("Eclipse jdtls 1.64.0 requires JDK 21+ (got JDK {})", j),
                    "Select JDK 21 (recommended) or JDK 25, or skip Java LSP.",
                ));
            }
        }
    }
    if lsp_kotlin.is_some() {
        if let Some(j) = jdk_num {
            if j < 17 {
                issues.push(block(
                    format!("Kotlin LSP 1.3.13 requires JDK 17+ (got JDK {})", j),
                    "Select JDK 17 or JDK 21, or skip Kotlin LSP.",
                ));
            }
        }
    }

    let blocked = issues.iter().any(|i| i.severity == "block");
    CompatibilityReport { blocked, issues }
}

fn block(title: impl Into<String>, detail: impl Into<String>) -> CompatibilityIssue {
    CompatibilityIssue {
        severity: "block".into(),
        title: title.into(),
        detail: detail.into(),
    }
}

/// Returns installed tool IDs that depend on `tool_id` so UI can warn before removal.
pub fn removal_dependents(tool_id: &str, manifest: &ToolchainManifest) -> Vec<String> {
    let candidates: &[&str] = match tool_id {
        "jdk" => &["gradle", "kotlin", "cmdline_tools", "lsp_kotlin", "lsp_java"],
        "cmdline_tools" => &["platform", "build_tools", "ndk"],
        "cmake" => &["ndk"],
        "ninja" => &["cmake"],
        _ => &[],
    };
    candidates
        .iter()
        .filter(|id| manifest.installed.contains_key(**id))
        .map(|id| (*id).to_string())
        .collect()
}

pub struct ToolchainEngine {
    files_dir: PathBuf,
    linux: Arc<LinuxEngine>,
    arch: ArchCapabilities,
    diagnostics: Arc<DiagnosticsLog>,
    state: Mutex<ToolchainStateSnapshot>,
    cancel: Arc<AtomicBool>,
    worker_busy: Arc<AtomicBool>,
}

impl ToolchainEngine {
    pub fn new(
        files_dir: PathBuf,
        linux: Arc<LinuxEngine>,
        arch: ArchCapabilities,
        diagnostics: Arc<DiagnosticsLog>,
    ) -> Self {
        let manifest = load_manifest(&files_dir);
        Self {
            files_dir,
            linux,
            arch,
            diagnostics,
            state: Mutex::new(ToolchainStateSnapshot {
                manifest,
                status_message: "Ready to configure toolchain.".into(),
                ..Default::default()
            }),
            cancel: Arc::new(AtomicBool::new(false)),
            worker_busy: Arc::new(AtomicBool::new(false)),
        }
    }

    fn manifest_path(files_dir: &Path) -> PathBuf {
        files_dir.join("toolchain").join("manifest.json")
    }

    fn download_dir(&self) -> PathBuf {
        self.files_dir.join("toolchain").join("downloads")
    }

    fn rootfs_install_dir(&self, tool_id: &str) -> PathBuf {
        self.files_dir.join("rootfs").join(INSTALL_ROOT_IN_ROOTFS).join(tool_id)
    }

    fn sdk_root(&self) -> PathBuf {
        self.files_dir.join("rootfs").join(INSTALL_ROOT_IN_ROOTFS).join("android-sdk")
    }

    pub fn snapshot(&self) -> ToolchainStateSnapshot {
        self.state.lock().unwrap_or_else(|e| e.into_inner()).clone()
    }

    fn update<F: FnOnce(&mut ToolchainStateSnapshot)>(&self, f: F) {
        let mut g = self.state.lock().unwrap_or_else(|e| e.into_inner());
        f(&mut g);
    }

    fn save_manifest(&self, manifest: &ToolchainManifest) {
        let path = Self::manifest_path(&self.files_dir);
        if let Some(parent) = path.parent() {
            let _ = fs::create_dir_all(parent);
        }
        if let Ok(text) = serde_json::to_string_pretty(manifest) {
            let _ = fs::write(&path, text);
        }
    }

    pub fn set_selected(&self, tool_id: &str, version: &str) -> ToolchainStateSnapshot {
        let mut snap = self.state.lock().unwrap_or_else(|e| e.into_inner());
        snap.manifest.selected.insert(tool_id.to_string(), version.to_string());
        snap.manifest.skipped.remove(tool_id);
        let m = snap.manifest.clone();
        drop(snap);
        self.save_manifest(&m);
        self.snapshot()
    }

    pub fn set_target_agp(&self, agp_band: &str) -> ToolchainStateSnapshot {
        let mut snap = self.state.lock().unwrap_or_else(|e| e.into_inner());
        snap.manifest.target_agp = agp_band.to_string();
        let m = snap.manifest.clone();
        drop(snap);
        self.save_manifest(&m);
        self.snapshot()
    }

    pub fn set_skipped(&self, tool_id: &str, skipped: bool) -> ToolchainStateSnapshot {
        let mut snap = self.state.lock().unwrap_or_else(|e| e.into_inner());
        if skipped {
            snap.manifest.skipped.insert(tool_id.to_string());
        } else {
            snap.manifest.skipped.remove(tool_id);
        }
        let m = snap.manifest.clone();
        drop(snap);
        self.save_manifest(&m);
        self.snapshot()
    }

    pub fn stop(&self) {
        self.cancel.store(true, Ordering::SeqCst);
        self.diagnostics.record(Severity::Info, "toolchain", "Stop requested", None);
    }

    pub fn remove_tool(&self, tool_id: &str) -> Result<ToolchainStateSnapshot, String> {
        let removed_entry = {
            let mut g = self.state.lock().unwrap_or_else(|e| e.into_inner());
            g.manifest.installed.remove(tool_id)
        };
        if let Some(entry) = removed_entry {
            let path = PathBuf::from(&entry.install_dir);
            if path.starts_with(self.files_dir.join("rootfs")) {
                let _ = remove_dir_no_follow(&path);
            }
            let m = self.snapshot().manifest;
            self.save_manifest(&m);
            let _ = write_toolchain_profile(&self.files_dir.join("rootfs"), &m);
            self.diagnostics.record(
                Severity::Info,
                "toolchain.remove",
                format!("Removed {} {}", tool_id, entry.version),
                None,
            );
            self.update(|s| {
                s.status_message = format!("Removed {} {}.", tool_id, entry.version);
                s.error = None;
            });
        }
        Ok(self.snapshot())
    }

    pub fn check_current_compatibility(&self) -> CompatibilityReport {
        let m = self.snapshot().manifest;
        let pick = |id: &str| -> Option<String> {
            if m.skipped.contains(id) {
                return None;
            }
            m.selected
                .get(id)
                .cloned()
                .or_else(|| m.installed.get(id).map(|i| i.version.clone()))
        };
        let jdk = pick("jdk");
        let gradle = pick("gradle");
        let kotlin = pick("kotlin");
        let lsp_java = pick("lsp_java");
        let lsp_kotlin = pick("lsp_kotlin");
        let agp = if m.target_agp.is_empty() {
            Some("8.11-8.13")
        } else {
            Some(m.target_agp.as_str())
        };
        check_compatibility(
            jdk.as_deref(),
            gradle.as_deref(),
            kotlin.as_deref(),
            agp,
            lsp_java.as_deref(),
            lsp_kotlin.as_deref(),
        )
    }

    pub fn install_tools(&self, items: Vec<(String, String)>, fast_proot: bool) -> ToolchainStateSnapshot {
        if self
            .worker_busy
            .compare_exchange(false, true, Ordering::SeqCst, Ordering::SeqCst)
            .is_err()
        {
            return self.snapshot();
        }
        self.cancel.store(false, Ordering::SeqCst);

        let total = items.len();
        self.update(|s| {
            s.busy = true;
            s.queue_done = 0;
            s.queue_total = total;
            s.error = None;
            s.recovery_hint = None;
        });

        let result = (|| -> Result<(), (ToolchainPhase, String, Option<String>)> {
            if !self.arch.full_toolchain_supported {
                return Err((
                    ToolchainPhase::Failed,
                    "Full aarch64 toolchains are not supported on 32-bit devices.".into(),
                    Some("Use an arm64-v8a device for JDK, Gradle, Kotlin, Android SDK, NDK, and LSP downloads.".into()),
                ));
            }
            if !self.linux.is_ready() {
                return Err((
                    ToolchainPhase::Failed,
                    "Ubuntu 24.04 must be installed before installing toolchain packages.".into(),
                    Some("Install Ubuntu 24.04 first in Setup or Linux environment.".into()),
                ));
            }

            let all_specs = catalog();
            for (idx, (tool_id, version)) in items.iter().enumerate() {
                if self.cancel.load(Ordering::Relaxed) {
                    return Err((ToolchainPhase::Cancelled, "Stopped by user.".into(), None));
                }
                let spec = all_specs
                    .iter()
                    .find(|t| t.id == *tool_id)
                    .ok_or_else(|| (ToolchainPhase::Failed, format!("Unknown tool '{}'", tool_id), None))?;
                let ver = spec
                    .versions
                    .iter()
                    .find(|v| v.version == *version)
                    .ok_or_else(|| (ToolchainPhase::Failed, format!("Unknown version '{}' for {}", version, tool_id), None))?;

                self.update(|s| {
                    s.queue_done = idx;
                    s.active_tool_id = Some(tool_id.clone());
                    s.active_version = Some(version.clone());
                    s.progress = None;
                    s.bytes_downloaded = 0;
                    s.total_bytes = Some(ver.size_bytes);
                    s.files_extracted = 0;
                    s.status_message = format!("Preparing {} {}…", spec.name, ver.version);
                    s.phase = ToolchainPhase::Resolving;
                });

                let installed = self.install_single(spec, ver, fast_proot)?;
                let m = {
                    let mut g = self.state.lock().unwrap_or_else(|e| e.into_inner());
                    g.manifest.installed.insert(tool_id.clone(), installed);
                    g.manifest.skipped.remove(tool_id);
                    g.manifest.selected.insert(tool_id.clone(), version.clone());
                    g.queue_done = idx + 1;
                    g.manifest.clone()
                };
                self.save_manifest(&m);
                let _ = write_toolchain_profile(&self.files_dir.join("rootfs"), &m);
            }
            Ok(())
        })();

        match result {
            Ok(()) => self.update(|s| {
                s.phase = ToolchainPhase::Completed;
                s.status_message = if total == 1 {
                    "Tool installed successfully.".into()
                } else {
                    format!("Installed {} tool(s) successfully.", total)
                };
                s.active_tool_id = None;
                s.active_version = None;
                s.progress = Some(1.0);
            }),
            Err((phase, msg, hint)) => {
                self.update(|s| {
                    s.phase = phase;
                    s.status_message = if phase == ToolchainPhase::Cancelled {
                        "Installation stopped. Partial downloads are kept to resume later.".into()
                    } else {
                        "Installation failed.".into()
                    };
                    s.error = if phase == ToolchainPhase::Cancelled { None } else { Some(msg.clone()) };
                    s.recovery_hint = hint.clone();
                });
                self.diagnostics.record(
                    if phase == ToolchainPhase::Cancelled { Severity::Info } else { Severity::Error },
                    "toolchain.install",
                    &msg,
                    hint.as_deref(),
                );
            }
        }
        self.worker_busy.store(false, Ordering::SeqCst);
        self.update(|s| s.busy = false);
        self.snapshot()
    }

    fn install_single(
        &self,
        spec: &ToolSpec,
        ver: &ToolVersionSpec,
        fast_proot: bool,
    ) -> Result<InstalledTool, (ToolchainPhase, String, Option<String>)> {
        let now_ms = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .map(|d| d.as_millis() as u64)
            .unwrap_or(0);

        if ver.source_kind == ToolSourceKind::AptPackage {
            let pkg = ver.apt_package.as_deref().unwrap_or("clangd");
            self.update(|s| {
                s.phase = ToolchainPhase::Extracting;
                s.status_message = format!("Installing {} via Ubuntu apt…", pkg);
                s.output.push_str(&format!("\n=== Installing {} ({}) ===\n", spec.name, pkg));
            });
            let cmd_str = format!("DEBIAN_FRONTEND=noninteractive apt-get update && DEBIAN_FRONTEND=noninteractive apt-get install -y {}", pkg);
            let launch = self
                .linux
                .build_shell_spec(&["/bin/bash", "-c", &cmd_str], fast_proot)
                .map_err(|e| (ToolchainPhase::Failed, e, None))?;
            let mut cmd = Command::new(&launch.executable);
            cmd.args(&launch.args).envs(launch.env).stdout(Stdio::piped()).stderr(Stdio::piped());
            let code = self.run_logged(cmd)?;
            if code != 0 {
                return Err((
                    ToolchainPhase::Failed,
                    format!("apt-get install {} failed with exit {}", pkg, code),
                    Some("Run Network check in Linux environment and verify Ubuntu DNS.".into()),
                ));
            }
            return Ok(InstalledTool {
                tool_id: spec.id.clone(),
                version: ver.version.clone(),
                install_dir: "/usr/bin/clangd".into(),
                home_dir: "/usr".into(),
                files_extracted: 1,
                size_bytes: ver.size_bytes,
                installed_at_ms: now_ms,
            });
        }

        // Resolve download URL and checksum (Adoptium API or pinned release URL)
        let (download_url, algo, expected_sum, expected_size, filename) =
            if ver.source_kind == ToolSourceKind::AdoptiumApi {
                resolve_adoptium_asset(&ver.url).map_err(|e| (ToolchainPhase::Failed, e, Some("Check internet access and retry.".into())))?
            } else {
                let fname = ver
                    .url
                    .rsplit('/')
                    .next()
                    .unwrap_or("archive.bin")
                    .to_string();
                (ver.url.clone(), ver.checksum_algo.clone(), ver.checksum.clone(), ver.size_bytes, fname)
            };

        let required = expected_size.saturating_mul(3) + 64 * 1024 * 1024;
        check_disk_space(&self.files_dir, required).map_err(map_dl)?;

        let archive_path = self.download_dir().join(&filename);
        self.update(|s| {
            s.phase = ToolchainPhase::Downloading;
            s.status_message = format!("Downloading {} {}…", spec.name, ver.version);
            s.total_bytes = Some(expected_size);
            s.output.push_str(&format!("\n=== {} {} ===\nURL: {}\n", spec.name, ver.version, download_url));
        });

        download_resumable(&download_url, &archive_path, &self.cancel, |p| {
            self.update(|s| {
                s.bytes_downloaded = p.bytes_downloaded;
                s.total_bytes = p.total_bytes.or(Some(expected_size));
                s.progress = p.progress;
                s.bytes_per_sec = p.bytes_per_sec;
            });
        })
        .map_err(map_dl)?;

        if !expected_sum.is_empty() {
            self.update(|s| {
                s.phase = ToolchainPhase::Verifying;
                s.status_message = format!("Verifying {} checksum…", algo.to_uppercase());
                s.progress = None;
            });
            if let Err(err) = verify_checksum(&archive_path, &algo, &expected_sum, &self.cancel) {
                if matches!(err, DownloadError::ChecksumMismatch { .. }) {
                    let _ = fs::remove_file(&archive_path);
                }
                return Err(map_dl(err));
            }
            self.update(|s| {
                s.output.push_str(&format!("{} verified: {}\n", algo.to_uppercase(), expected_sum));
            });
        }

        // Destination layout inside rootfs
        let dest_dir = match spec.id.as_str() {
            "cmdline_tools" => self.sdk_root().join("cmdline-tools").join("latest"),
            "platform" => self.sdk_root().join("platforms").join(format!("android-{}", ver.version)),
            "build_tools" => self.sdk_root().join("build-tools").join(&ver.version),
            _ => self.rootfs_install_dir(&spec.id),
        };
        let _ = remove_dir_no_follow(&dest_dir);
        fs::create_dir_all(&dest_dir)
            .map_err(|e| (ToolchainPhase::Failed, format!("Failed creating install dir: {}", e), None))?;

        self.update(|s| {
            s.phase = ToolchainPhase::Extracting;
            s.status_message = format!("Extracting {} {}…", spec.name, ver.version);
            s.files_extracted = 0;
        });

        let files_extracted = match ver.archive_format {
            ArchiveFormat::Zip => {
                extract_zip(&archive_path, &dest_dir, &self.cancel, |c| {
                    self.update(|s| s.files_extracted = c);
                })
                .map_err(map_dl)?
            }
            ArchiveFormat::TarGz => {
                extract_tar_gz(&archive_path, &dest_dir, &self.cancel, |c| {
                    self.update(|s| s.files_extracted = c);
                })
                .map_err(map_dl)?
            }
            ArchiveFormat::TarXz => {
                self.extract_tar_xz_via_proot(&archive_path, &dest_dir, fast_proot)?
            }
            ArchiveFormat::None => 0,
        };

        let final_home = single_top_subdir(&dest_dir).unwrap_or_else(|| dest_dir.clone());

        // Ensure executable bits on bin/* tools
        let bin_dir = final_home.join("bin");
        if bin_dir.is_dir() {
            set_exec_bits(&bin_dir);
        }
        if spec.id == "ninja" {
            set_exec_bits(&final_home);
        }

        let _ = fs::remove_file(&archive_path);

        self.update(|s| {
            s.phase = ToolchainPhase::Configuring;
            s.output.push_str(&format!("Installed {} entries at {}\n", files_extracted, final_home.display()));
        });
        self.diagnostics.record(
            Severity::Info,
            "toolchain.install",
            format!("Installed {} {} ({} files)", spec.id, ver.version, files_extracted),
            None,
        );

        Ok(InstalledTool {
            tool_id: spec.id.clone(),
            version: ver.version.clone(),
            install_dir: dest_dir.display().to_string(),
            home_dir: final_home.display().to_string(),
            files_extracted,
            size_bytes: expected_size,
            installed_at_ms: now_ms,
        })
    }

    fn extract_tar_xz_via_proot(
        &self,
        archive_path: &Path,
        dest_dir: &Path,
        fast_proot: bool,
    ) -> Result<u64, (ToolchainPhase, String, Option<String>)> {
        let rootfs = self.files_dir.join("rootfs");
        let rel_archive = archive_path
            .strip_prefix(&rootfs)
            .map(|p| format!("/{}", p.display()))
            .unwrap_or_else(|_| archive_path.display().to_string());
        let rel_dest = dest_dir
            .strip_prefix(&rootfs)
            .map(|p| format!("/{}", p.display()))
            .unwrap_or_else(|_| dest_dir.display().to_string());

        let cmd_str = format!(
            "if ! command -v xz >/dev/null 2>&1; then echo 'SORA_MISSING_XZ'; exit 42; fi; tar -xJf '{}' -C '{}' --verbose",
            rel_archive.replace('\'', "'\\''"),
            rel_dest.replace('\'', "'\\''"),
        );
        let mut launch = self
            .linux
            .build_shell_spec(&["/bin/bash", "-c", &cmd_str], fast_proot)
            .map_err(|e| (ToolchainPhase::Failed, e, None))?;
        // Bind downloads dir inside PRoot if archive lives outside rootfs
        if !archive_path.starts_with(&rootfs) {
            if let Some(parent) = archive_path.parent() {
                let bind_spec = format!("{}:{}", parent.display(), parent.display());
                launch.args.insert(4, "-b".into());
                launch.args.insert(5, bind_spec);
            }
        }
        let mut cmd = Command::new(&launch.executable);
        cmd.args(&launch.args).envs(launch.env).stdout(Stdio::piped()).stderr(Stdio::piped());
        let mut count: u64 = 0;
        let code = self.run_logged_counting(cmd, &mut count)?;
        if code == 42 {
            return Err((
                ToolchainPhase::Failed,
                "xz-utils is required inside Ubuntu 24.04 to extract NDK .tar.xz archives.".into(),
                Some("Open Terminal and run the 'Basic tools' quick command (installs xz-utils), then tap Try again.".into()),
            ));
        }
        if code != 0 {
            return Err((
                ToolchainPhase::Failed,
                format!("NDK tar -xJf extraction failed with exit {}", code),
                Some("Ensure at least 1 GB free storage and xz-utils are installed.".into()),
            ));
        }
        Ok(count)
    }

    /// Runs a real version/launcher self-test for an installed language server inside PRoot.
    pub fn test_language_server(&self, tool_id: &str, fast_proot: bool) -> ToolchainStateSnapshot {
        let installed = self.snapshot().manifest.installed.get(tool_id).cloned();
        let Some(entry) = installed else {
            self.update(|s| {
                s.last_lsp_test = Some(LspTestResult {
                    tool_id: tool_id.into(),
                    version: "not installed".into(),
                    ok: false,
                    latency_ms: 0,
                    output: "Install this language server first.".into(),
                });
            });
            return self.snapshot();
        };
        let rootfs = self.files_dir.join("rootfs");
        let in_root = |p: &str| {
            Path::new(p)
                .strip_prefix(&rootfs)
                .map(|r| format!("/{}", r.display()))
                .unwrap_or_else(|_| p.to_string())
        };
        let check_cmd = match tool_id {
            "lsp_clangd" => "clangd --version".to_string(),
            "lsp_kotlin" => {
                let home = in_root(&entry.home_dir);
                format!(
                    "source /etc/profile.d/sora-toolchain.sh 2>/dev/null || true; test -x '{}/bin/kotlin-language-server' && echo 'kotlin-language-server launcher OK' && java -version 2>&1 | head -n 1",
                    home
                )
            }
            "lsp_java" => {
                let home = in_root(&entry.home_dir);
                format!(
                    "source /etc/profile.d/sora-toolchain.sh 2>/dev/null || true; test -x '{}/bin/jdtls' && echo 'jdtls launcher OK' && java -version 2>&1 | head -n 1",
                    home
                )
            }
            _ => "echo 'Unsupported LSP id'; exit 1".to_string(),
        };

        let start = Instant::now();
        let res = self.linux.build_shell_spec(&["/bin/bash", "-c", &check_cmd], fast_proot);
        let result = match res {
            Err(e) => LspTestResult {
                tool_id: tool_id.into(),
                version: entry.version,
                ok: false,
                latency_ms: start.elapsed().as_millis() as u64,
                output: e,
            },
            Ok(launch) => {
                let out = Command::new(&launch.executable)
                    .args(&launch.args)
                    .envs(launch.env)
                    .output();
                let latency_ms = start.elapsed().as_millis() as u64;
                match out {
                    Ok(o) => {
                        let text = format!(
                            "{}{}",
                            String::from_utf8_lossy(&o.stdout),
                            String::from_utf8_lossy(&o.stderr)
                        )
                        .trim()
                        .to_string();
                        LspTestResult {
                            tool_id: tool_id.into(),
                            version: entry.version,
                            ok: o.status.success(),
                            latency_ms,
                            output: text,
                        }
                    }
                    Err(e) => LspTestResult {
                        tool_id: tool_id.into(),
                        version: entry.version,
                        ok: false,
                        latency_ms,
                        output: e.to_string(),
                    },
                }
            }
        };
        self.update(|s| s.last_lsp_test = Some(result));
        self.snapshot()
    }

    fn run_logged(&self, cmd: Command) -> Result<i32, (ToolchainPhase, String, Option<String>)> {
        let mut dummy = 0u64;
        self.run_logged_counting(cmd, &mut dummy)
    }

    fn run_logged_counting(
        &self,
        mut cmd: Command,
        count: &mut u64,
    ) -> Result<i32, (ToolchainPhase, String, Option<String>)> {
        let mut child = cmd
            .spawn()
            .map_err(|e| (ToolchainPhase::Failed, format!("Failed starting process: {}", e), None))?;
        let stdout = child.stdout.take();
        let stderr = child.stderr.take();
        let (tx, rx) = std::sync::mpsc::channel::<String>();
        let h1 = stdout.map(|o| {
            let tx = tx.clone();
            std::thread::spawn(move || {
                for line in BufReader::new(o).lines().map_while(Result::ok) {
                    let _ = tx.send(line);
                }
            })
        });
        let h2 = stderr.map(|e| {
            let tx = tx.clone();
            std::thread::spawn(move || {
                for line in BufReader::new(e).lines().map_while(Result::ok) {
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
            *count += 1;
            let c = *count;
            self.update(|s| {
                s.files_extracted = c;
                if s.output.len() < 16_000 {
                    s.output.push_str(&line);
                    s.output.push('\n');
                }
            });
        }
        if let Some(h) = h1 {
            let _ = h.join();
        }
        if let Some(h) = h2 {
            let _ = h.join();
        }
        let status = child
            .wait()
            .map_err(|e| (ToolchainPhase::Failed, e.to_string(), None))?;
        if self.cancel.load(Ordering::Relaxed) {
            return Err((ToolchainPhase::Cancelled, "Stopped by user.".into(), None));
        }
        Ok(status.code().unwrap_or(-1))
    }
}

fn load_manifest(files_dir: &Path) -> ToolchainManifest {
    let path = ToolchainEngine::manifest_path(files_dir);
    fs::read_to_string(path)
        .ok()
        .and_then(|s| serde_json::from_str::<ToolchainManifest>(&s).ok())
        .map(|mut m| {
            if m.target_agp.is_empty() {
                m.target_agp = "8.11-8.13".into();
            }
            m
        })
        .unwrap_or_else(|| ToolchainManifest {
            target_agp: "8.11-8.13".into(),
            ..Default::default()
        })
}

fn resolve_adoptium_asset(api_url: &str) -> Result<(String, String, String, u64, String), String> {
    let resp = build_agent()
        .get(api_url)
        .call()
        .map_err(|e| format!("Adoptium API error: {}", e))?;
    let body = resp.into_string().map_err(|e| e.to_string())?;
    let json: serde_json::Value = serde_json::from_str(&body).map_err(|e| e.to_string())?;
    let pkg = json
        .get(0)
        .and_then(|item| item.get("binary"))
        .and_then(|b| b.get("package"))
        .ok_or_else(|| "Adoptium returned no aarch64 JDK package".to_string())?;
    let link = pkg
        .get("link")
        .and_then(|v| v.as_str())
        .ok_or_else(|| "Missing JDK download link".to_string())?
        .to_string();
    let checksum = pkg
        .get("checksum")
        .and_then(|v| v.as_str())
        .unwrap_or("")
        .to_string();
    let size = pkg.get("size").and_then(|v| v.as_u64()).unwrap_or(0);
    let name = pkg
        .get("name")
        .and_then(|v| v.as_str())
        .unwrap_or("openjdk.tar.gz")
        .to_string();
    Ok((link, "sha256".into(), checksum, size, name))
}

fn set_exec_bits(dir: &Path) {
    #[cfg(unix)]
    {
        use std::os::unix::fs::PermissionsExt;
        let Ok(entries) = fs::read_dir(dir) else { return };
        for entry in entries.flatten() {
            let p = entry.path();
            if p.is_file() {
                if let Ok(meta) = fs::metadata(&p) {
                    let mode = meta.permissions().mode() | 0o755;
                    let _ = fs::set_permissions(&p, fs::Permissions::from_mode(mode));
                }
            }
        }
    }
}

/// Writes `/etc/profile.d/sora-toolchain.sh` inside the Ubuntu rootfs so Terminal shells
/// immediately pick up `JAVA_HOME`, `GRADLE_HOME`, `KOTLIN_HOME`, `ANDROID_HOME`, `NDK`, and `PATH`.
pub fn write_toolchain_profile(rootfs: &Path, manifest: &ToolchainManifest) -> std::io::Result<()> {
    let dir = rootfs.join("etc").join("profile.d");
    if !rootfs.join("etc").exists() {
        return Ok(());
    }
    fs::create_dir_all(&dir)?;
    let to_rootfs_path = |abs: &str| -> String {
        Path::new(abs)
            .strip_prefix(rootfs)
            .map(|r| format!("/{}", r.display()))
            .unwrap_or_else(|_| abs.to_string())
    };
    let mut lines = vec!["# Generated automatically by sora.ide".to_string()];
    let mut paths = Vec::new();

    if let Some(jdk) = manifest.installed.get("jdk") {
        let p = to_rootfs_path(&jdk.home_dir);
        lines.push(format!("export JAVA_HOME=\"{}\"", p));
        paths.push(format!("{}/bin", p));
    }
    if let Some(gradle) = manifest.installed.get("gradle") {
        let p = to_rootfs_path(&gradle.home_dir);
        lines.push(format!("export GRADLE_HOME=\"{}\"", p));
        paths.push(format!("{}/bin", p));
    }
    if let Some(kotlin) = manifest.installed.get("kotlin") {
        let p = to_rootfs_path(&kotlin.home_dir);
        lines.push(format!("export KOTLIN_HOME=\"{}\"", p));
        paths.push(format!("{}/bin", p));
    }
    if manifest.installed.contains_key("cmdline_tools")
        || manifest.installed.contains_key("platform")
        || manifest.installed.contains_key("build_tools")
    {
        let sdk = format!("/{}/android-sdk", INSTALL_ROOT_IN_ROOTFS);
        lines.push(format!("export ANDROID_HOME=\"{}\"", sdk));
        lines.push(format!("export ANDROID_SDK_ROOT=\"{}\"", sdk));
        if let Some(cmd) = manifest.installed.get("cmdline_tools") {
            paths.push(format!("{}/bin", to_rootfs_path(&cmd.home_dir)));
        }
        if let Some(bt) = manifest.installed.get("build_tools") {
            paths.push(to_rootfs_path(&bt.home_dir));
        }
    }
    if let Some(ndk) = manifest.installed.get("ndk") {
        lines.push(format!("export ANDROID_NDK_HOME=\"{}\"", to_rootfs_path(&ndk.home_dir)));
    }
    if let Some(cmake) = manifest.installed.get("cmake") {
        paths.push(format!("{}/bin", to_rootfs_path(&cmake.home_dir)));
    }
    if let Some(ninja) = manifest.installed.get("ninja") {
        paths.push(to_rootfs_path(&ninja.home_dir));
    }
    if let Some(kls) = manifest.installed.get("lsp_kotlin") {
        paths.push(format!("{}/bin", to_rootfs_path(&kls.home_dir)));
    }
    if let Some(jdtls) = manifest.installed.get("lsp_java") {
        paths.push(format!("{}/bin", to_rootfs_path(&jdtls.home_dir)));
    }
    if !paths.is_empty() {
        lines.push(format!("export PATH=\"{}:$PATH\"", paths.join(":")));
    }
    lines.push(String::new());
    fs::write(dir.join("sora-toolchain.sh"), lines.join("\n"))
}

fn map_dl(err: DownloadError) -> (ToolchainPhase, String, Option<String>) {
    match err {
        DownloadError::Cancelled => (ToolchainPhase::Cancelled, "Stopped by user.".into(), None),
        DownloadError::InsufficientSpace { .. } => (
            ToolchainPhase::Failed,
            err.to_string(),
            Some("Free device storage and tap Try again.".into()),
        ),
        DownloadError::ChecksumMismatch { .. } => (
            ToolchainPhase::Failed,
            err.to_string(),
            Some("Corrupt archive was deleted. Tap Try again to re-download.".into()),
        ),
        _ => (
            ToolchainPhase::Failed,
            err.to_string(),
            Some("Check your connection and tap Try again to resume.".into()),
        ),
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn catalog_contains_every_required_tool_and_version() {
        let items = catalog();
        let has = |id: &str, ver: &str| {
            items
                .iter()
                .find(|t| t.id == id)
                .map(|t| t.versions.iter().any(|v| v.version == ver))
                .unwrap_or(false)
        };
        for v in ["8", "11", "17", "21", "25"] {
            assert!(has("jdk", v), "missing jdk {}", v);
        }
        for v in ["6.9.4", "8.9", "8.11.1", "8.13", "8.14", "9.7.1"] {
            assert!(has("gradle", v), "missing gradle {}", v);
        }
        for v in ["1.9.24", "2.1.0", "2.1.20", "2.3.21", "2.4.10"] {
            assert!(has("kotlin", v), "missing kotlin {}", v);
        }
        assert!(has("cmdline_tools", "24.0"));
        for v in ["34", "35", "36"] {
            assert!(has("platform", v), "missing platform {}", v);
        }
        for v in ["34.0.0", "35.0.0", "36.0.0"] {
            assert!(has("build_tools", v), "missing build_tools {}", v);
        }
        assert!(has("ndk", "r28"));
        for v in ["3.31.6", "4.4.5"] {
            assert!(has("cmake", v), "missing cmake {}", v);
        }
        for v in ["1.12.1", "1.13.2"] {
            assert!(has("ninja", v), "missing ninja {}", v);
        }
        assert!(has("lsp_kotlin", "1.3.13"));
        assert!(has("lsp_java", "1.64.0"));
        assert!(has("lsp_clangd", "ubuntu-apt"));
    }

    #[test]
    fn compatibility_matrix_blocks_bad_combinations_and_allows_recommended() {
        let good = check_compatibility(Some("21"), Some("8.14"), Some("2.1.20"), Some("8.11-8.13"), Some("1.64.0"), Some("1.3.13"));
        assert!(!good.blocked, "expected recommended combo valid: {:?}", good.issues);

        let g6_j21 = check_compatibility(Some("21"), Some("6.9.4"), Some("1.9.24"), Some("7.4"), None, None);
        assert!(g6_j21.blocked);

        let g9_j11 = check_compatibility(Some("11"), Some("9.7.1"), Some("2.1.20"), Some("9.x"), None, None);
        assert!(g9_j11.blocked);

        let g9_k19 = check_compatibility(Some("21"), Some("9.7.1"), Some("1.9.24"), Some("9.x"), None, None);
        assert!(g9_k19.blocked);

        let g8_j25 = check_compatibility(Some("25"), Some("8.14"), Some("2.3.21"), Some("8.11-8.13"), None, None);
        assert!(g8_j25.blocked);

        let jdtls_j17 = check_compatibility(Some("17"), Some("8.14"), Some("2.1.20"), Some("8.11-8.13"), Some("1.64.0"), None);
        assert!(jdtls_j17.blocked);
    }

    #[test]
    fn dependents_and_profile_script_generation() {
        let mut m = ToolchainManifest::default();
        let entry = |id: &str, dir: &str| InstalledTool {
            tool_id: id.into(),
            version: "1.0".into(),
            install_dir: dir.into(),
            home_dir: dir.into(),
            files_extracted: 10,
            size_bytes: 100,
            installed_at_ms: 0,
        };
        m.installed.insert("jdk".into(), entry("jdk", "/tmp/rootfs/opt/sora/jdk/jdk-21"));
        m.installed.insert("gradle".into(), entry("gradle", "/tmp/rootfs/opt/sora/gradle/gradle-8.14"));
        m.installed.insert("lsp_java".into(), entry("lsp_java", "/tmp/rootfs/opt/sora/lsp_java"));

        let deps = removal_dependents("jdk", &m);
        assert!(deps.contains(&"gradle".to_string()));
        assert!(deps.contains(&"lsp_java".to_string()));

        let rootfs = std::env::temp_dir().join(format!("sora_prof_test_{}", std::process::id()));
        let _ = fs::remove_dir_all(&rootfs);
        fs::create_dir_all(rootfs.join("etc")).unwrap();
        let mut m2 = ToolchainManifest::default();
        m2.installed.insert(
            "jdk".into(),
            entry("jdk", &rootfs.join("opt/sora/jdk/jdk-21").display().to_string()),
        );
        write_toolchain_profile(&rootfs, &m2).unwrap();
        let script = fs::read_to_string(rootfs.join("etc/profile.d/sora-toolchain.sh")).unwrap();
        assert!(script.contains("export JAVA_HOME=\"/opt/sora/jdk/jdk-21\""));
        assert!(script.contains("export PATH=\"/opt/sora/jdk/jdk-21/bin:$PATH\""));
        let _ = fs::remove_dir_all(&rootfs);
    }
}
