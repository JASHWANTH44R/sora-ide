use serde::{Deserialize, Serialize};

/// Describes the device CPU architecture and what sora.ide supports on it.
#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct ArchCapabilities {
    pub abi: String,
    pub is_64bit: bool,
    pub ubuntu_arch: String,
    pub full_toolchain_supported: bool,
    pub unsupported_items: Vec<String>,
    pub summary: String,
}

impl ArchCapabilities {
    pub fn detect(abi: &str, is_64bit: bool) -> Self {
        let normalized = abi.trim().to_ascii_lowercase();
        let ubuntu_arch = match normalized.as_str() {
            "arm64-v8a" | "aarch64" => "arm64",
            "armeabi-v7a" | "armeabi" | "arm" | "armhf" => "armhf",
            "x86_64" | "amd64" => "amd64",
            _ if is_64bit => "arm64",
            _ => "armhf",
        }
        .to_string();

        let full_toolchain_supported = is_64bit && (ubuntu_arch == "arm64" || ubuntu_arch == "amd64");
        let unsupported_items = if full_toolchain_supported {
            Vec::new()
        } else {
            vec![
                "64-bit Adoptium JDK 17/21/25 archives".to_string(),
                "Android command-line tools and NDK aarch64 bundles".to_string(),
                "Language servers (Kotlin LSP, jdtls, clangd)".to_string(),
                "Full Gradle Android APK compilation inside PRoot".to_string(),
            ]
        };

        let summary = if full_toolchain_supported {
            format!("{} ({}-bit): full Linux and toolchain support", normalized, 64)
        } else {
            format!(
                "{} (32-bit): Ubuntu armhf shell works, but full aarch64 build toolchains are unsupported",
                normalized
            )
        };

        Self {
            abi: normalized,
            is_64bit,
            ubuntu_arch,
            full_toolchain_supported,
            unsupported_items,
            summary,
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn arm64_supports_full_toolchain() {
        let cap = ArchCapabilities::detect("arm64-v8a", true);
        assert_eq!(cap.ubuntu_arch, "arm64");
        assert!(cap.full_toolchain_supported);
        assert!(cap.unsupported_items.is_empty());
    }

    #[test]
    fn armv7_reports_unsupported_items() {
        let cap = ArchCapabilities::detect("armeabi-v7a", false);
        assert_eq!(cap.ubuntu_arch, "armhf");
        assert!(!cap.full_toolchain_supported);
        assert!(!cap.unsupported_items.is_empty());
        assert!(cap.summary.contains("32-bit"));
    }
}
