use crate::build::inspect_artifact;
use crate::diagnostics::{redact_secrets, DiagnosticsLog, Severity};
use crate::linux::LinuxEngine;
use crate::projects::now_ms;
use serde::{Deserialize, Serialize};
use std::fs;
use std::path::{Path, PathBuf};
use std::process::Command;
use std::sync::{Arc, Mutex};

const GUEST_SIGNING_DIR: &str = "/opt/sora/signing";

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct KeystoreEntry {
    pub id: String,
    pub alias: String,
    pub file_path: String,
    pub owner_dn: String,
    pub country_code: String,
    pub algorithm: String, // "RSA" | "EC"
    pub key_size: u32,
    pub validity_years: u32,
    pub created_at_ms: u64,
    pub sha1_fp: String,
    pub sha256_fp: String,
    pub md5_fp: String,
    pub valid_until: String,
    pub v1_enabled: bool,
    pub v2_enabled: bool,
    pub v3_enabled: bool,
    pub v4_enabled: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct CreateKeyRequest {
    pub alias: String,
    pub password: String,
    pub common_name: String,
    pub org_unit: String,
    pub org: String,
    pub city: String,
    pub state: String,
    pub country_code: String,
    pub algorithm: String, // "RSA" | "EC"
    pub key_size: u32,
    pub validity_years: u32,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct ApkVerificationResult {
    pub ok: bool,
    pub apk_path: String,
    pub v1_ok: bool,
    pub v2_ok: bool,
    pub v3_ok: bool,
    pub v4_ok: bool,
    pub signer_sha256: String,
    pub output: String,
    pub used_apksigner: bool,
}

pub fn scrub_secrets(input: &str, secrets: &[&str]) -> String {
    let mut out = redact_secrets(input);
    for secret in secrets {
        if !secret.is_empty() && secret.len() >= 3 {
            out = out.replace(secret, "[REDACTED]");
        }
    }
    out
}

pub fn validate_signature_schemes(v1: bool, v2: bool, v3: bool, v4: bool) -> Result<(), String> {
    if !v1 && !v2 && !v3 && !v4 {
        return Err("Enable at least one signature scheme (v1, v2, v3, or v4).".into());
    }
    if v4 && !v2 && !v3 {
        return Err("Signature scheme v4 requires v2 or v3 to be enabled.".into());
    }
    Ok(())
}

pub fn validate_key_request(req: &CreateKeyRequest) -> Result<(), String> {
    let alias = req.alias.trim();
    if alias.is_empty() || alias.len() > 64 {
        return Err("Alias must be 1–64 characters.".into());
    }
    if !alias
        .chars()
        .all(|c| c.is_ascii_alphanumeric() || matches!(c, '_' | '-' | '.'))
    {
        return Err("Alias may only contain letters, digits, dots, dashes, and underscores.".into());
    }
    if req.password.len() < 6 {
        return Err("Keystore password must be at least 6 characters.".into());
    }
    let cc = req.country_code.trim().to_ascii_uppercase();
    if cc.len() != 2 || !cc.chars().all(|c| c.is_ascii_uppercase()) {
        return Err("Country code must be exactly 2 uppercase letters (e.g. IN, US).".into());
    }
    match req.algorithm.to_ascii_uppercase().as_str() {
        "RSA" => {
            if !matches!(req.key_size, 2048 | 3072 | 4096) {
                return Err("RSA key size must be 2048, 3072, or 4096.".into());
            }
        }
        "EC" => {
            if !matches!(req.key_size, 256 | 384) {
                return Err("EC key size must be 256 or 384.".into());
            }
        }
        _ => return Err("Algorithm must be RSA or EC.".into()),
    }
    if !(1..=100).contains(&req.validity_years) {
        return Err("Validity must be between 1 and 100 years.".into());
    }
    if req.common_name.trim().is_empty() {
        return Err("Owner name (CN) is required.".into());
    }
    Ok(())
}

fn sanitize_dname_part(s: &str) -> String {
    s.trim()
        .replace(',', " ")
        .replace('=', " ")
        .replace(';', " ")
        .replace('\n', " ")
        .replace('\r', " ")
        .replace('\'', "")
        .replace('"', "")
}

pub fn build_dname(req: &CreateKeyRequest) -> String {
    let mut parts = Vec::new();
    let cn = sanitize_dname_part(&req.common_name);
    if !cn.is_empty() {
        parts.push(format!("CN={}", cn));
    }
    let ou = sanitize_dname_part(&req.org_unit);
    if !ou.is_empty() {
        parts.push(format!("OU={}", ou));
    }
    let o = sanitize_dname_part(&req.org);
    if !o.is_empty() {
        parts.push(format!("O={}", o));
    }
    let l = sanitize_dname_part(&req.city);
    if !l.is_empty() {
        parts.push(format!("L={}", l));
    }
    let st = sanitize_dname_part(&req.state);
    if !st.is_empty() {
        parts.push(format!("ST={}", st));
    }
    let c = req.country_code.trim().to_ascii_uppercase();
    if !c.is_empty() {
        parts.push(format!("C={}", c));
    }
    parts.join(", ")
}

#[derive(Debug, Default)]
pub struct ParsedKeytoolInfo {
    pub owner_dn: String,
    pub valid_until: String,
    pub sha1: String,
    pub sha256: String,
    pub md5: String,
    pub algorithm: String,
    pub key_size: u32,
}

pub fn parse_keytool_output(output: &str) -> ParsedKeytoolInfo {
    let mut info = ParsedKeytoolInfo::default();
    for raw in output.lines() {
        let line = raw.trim();
        if let Some(v) = line.strip_prefix("Owner:") {
            if info.owner_dn.is_empty() {
                info.owner_dn = v.trim().to_string();
            }
        } else if let Some(v) = line.strip_prefix("Valid from:") {
            if let Some((_, until)) = v.split_once("until:") {
                info.valid_until = until.trim().to_string();
            }
        } else if let Some(v) = line.strip_prefix("SHA1:") {
            info.sha1 = v.trim().to_string();
        } else if let Some(v) = line.strip_prefix("SHA256:") {
            info.sha256 = v.trim().to_string();
        } else if let Some(v) = line.strip_prefix("MD5:") {
            info.md5 = v.trim().to_string();
        } else if let Some(v) = line.strip_prefix("Subject Public Key Algorithm:") {
            let trimmed = v.trim();
            if trimmed.to_ascii_uppercase().contains("EC") {
                info.algorithm = "EC".into();
            } else if trimmed.to_ascii_uppercase().contains("RSA") {
                info.algorithm = "RSA".into();
            }
            if let Some(bits) = trimmed.split('-').next() {
                if let Ok(n) = bits.trim().parse::<u32>() {
                    info.key_size = n;
                }
            }
        }
    }
    info
}

pub fn parse_apksigner_output(output: &str, apk_path: &str, exit_ok: bool) -> ApkVerificationResult {
    let mut v1 = false;
    let mut v2 = false;
    let mut v3 = false;
    let mut v4 = false;
    let mut signer = String::new();
    for raw in output.lines() {
        let line = raw.trim();
        if line.contains("Verified using v1 scheme") && line.ends_with("true") {
            v1 = true;
        } else if line.contains("Verified using v2 scheme") && line.ends_with("true") {
            v2 = true;
        } else if line.contains("Verified using v3 scheme") && line.ends_with("true") {
            v3 = true;
        } else if line.contains("Verified using v4 scheme") && line.ends_with("true") {
            v4 = true;
        } else if let Some(idx) = line.find("certificate SHA-256 digest:") {
            signer = line[idx + "certificate SHA-256 digest:".len()..]
                .trim()
                .to_string();
        }
    }
    ApkVerificationResult {
        ok: exit_ok && (v1 || v2 || v3 || v4),
        apk_path: apk_path.to_string(),
        v1_ok: v1,
        v2_ok: v2,
        v3_ok: v3,
        v4_ok: v4,
        signer_sha256: signer,
        output: redact_secrets(output),
        used_apksigner: true,
    }
}

pub struct SigningEngine {
    dir: PathBuf,
    linux: Arc<LinuxEngine>,
    diagnostics: Arc<DiagnosticsLog>,
    mu: Mutex<()>,
}

impl SigningEngine {
    pub fn new(files_dir: PathBuf, linux: Arc<LinuxEngine>, diagnostics: Arc<DiagnosticsLog>) -> Self {
        let dir = files_dir.join("signing");
        let _ = fs::create_dir_all(&dir);
        Self {
            dir,
            linux,
            diagnostics,
            mu: Mutex::new(()),
        }
    }

    pub fn signing_dir(&self) -> &Path {
        &self.dir
    }

    fn registry_path(&self) -> PathBuf {
        self.dir.join("keystores.json")
    }

    fn read_registry(&self) -> Vec<KeystoreEntry> {
        fs::read_to_string(self.registry_path())
            .ok()
            .and_then(|s| serde_json::from_str(&s).ok())
            .unwrap_or_default()
    }

    fn write_registry(&self, list: &[KeystoreEntry]) -> Result<(), String> {
        fs::create_dir_all(&self.dir).map_err(|e| e.to_string())?;
        let json = serde_json::to_string_pretty(list).map_err(|e| e.to_string())?;
        fs::write(self.registry_path(), json).map_err(|e| e.to_string())
    }

    pub fn list(&self) -> Vec<KeystoreEntry> {
        let _g = self.mu.lock().unwrap_or_else(|e| e.into_inner());
        self.read_registry()
            .into_iter()
            .filter(|e| Path::new(&e.file_path).exists())
            .collect()
    }

    pub fn get(&self, id: &str) -> Option<KeystoreEntry> {
        self.list().into_iter().find(|e| e.id == id)
    }

    pub fn update_schemes(&self, id: &str, v1: bool, v2: bool, v3: bool, v4: bool) -> Result<KeystoreEntry, String> {
        validate_signature_schemes(v1, v2, v3, v4)?;
        let _g = self.mu.lock().unwrap_or_else(|e| e.into_inner());
        let mut list = self.read_registry();
        let Some(entry) = list.iter_mut().find(|e| e.id == id) else {
            return Err("Keystore not found.".into());
        };
        entry.v1_enabled = v1;
        entry.v2_enabled = v2;
        entry.v3_enabled = v3;
        entry.v4_enabled = v4;
        let updated = entry.clone();
        self.write_registry(&list)?;
        Ok(updated)
    }

    pub fn delete(&self, id: &str) -> Result<(), String> {
        let _g = self.mu.lock().unwrap_or_else(|e| e.into_inner());
        let mut list = self.read_registry();
        if let Some(pos) = list.iter().position(|e| e.id == id) {
            let entry = list.remove(pos);
            let _ = fs::remove_file(&entry.file_path);
            self.write_registry(&list)?;
            self.diagnostics
                .record(Severity::Info, "signing", format!("Deleted keystore alias '{}'", entry.alias), None);
        }
        Ok(())
    }

    pub fn backup(&self, id: &str, dest_path: &str) -> Result<String, String> {
        let entry = self.get(id).ok_or_else(|| "Keystore not found.".to_string())?;
        let dest = Path::new(dest_path);
        if let Some(parent) = dest.parent() {
            fs::create_dir_all(parent).map_err(|e| e.to_string())?;
        }
        fs::copy(&entry.file_path, dest).map_err(|e| format!("Backup failed: {}", e))?;
        Ok(dest.display().to_string())
    }

    /// Runs `keytool` inside PRoot (or directly on host when available in tests) with passwords passed strictly via env.
    fn exec_keytool(
        &self,
        args: &[String],
        store_pass: &str,
        key_pass: &str,
        fast_proot: bool,
    ) -> Result<(bool, String), String> {
        let secrets = [store_pass, key_pass];
        if self.linux.is_ready() {
            let binds = vec![(self.dir.display().to_string(), GUEST_SIGNING_DIR.to_string())];
            let quoted_args = args
                .iter()
                .map(|a| format!("'{}'", a.replace('\'', "'\\''")))
                .collect::<Vec<_>>()
                .join(" ");
            let script = format!(
                "source /etc/profile.d/sora-toolchain.sh 2>/dev/null || true; \
                 if ! command -v keytool >/dev/null 2>&1; then echo 'keytool not found'; exit 127; fi; \
                 keytool {}",
                quoted_args
            );
            let launch = self.linux.build_exec_spec(
                &binds,
                GUEST_SIGNING_DIR,
                &["/bin/bash", "-c", &script],
                fast_proot,
            )?;
            let mut cmd = Command::new(&launch.executable);
            cmd.args(&launch.args)
                .envs(launch.env)
                .env("SORA_STOREPASS", store_pass)
                .env("SORA_KEYPASS", key_pass)
                .current_dir(&launch.cwd);
            let out = cmd.output().map_err(|e| format!("Failed launching keytool: {}", e))?;
            let combined = format!(
                "{}\n{}",
                String::from_utf8_lossy(&out.stdout),
                String::from_utf8_lossy(&out.stderr)
            );
            return Ok((out.status.success(), scrub_secrets(&combined, &secrets)));
        }
        // Host fallback (used by unit tests on devbox/CI)
        if Command::new("keytool").arg("-help").output().is_ok() {
            let out = Command::new("keytool")
                .args(args)
                .env("SORA_STOREPASS", store_pass)
                .env("SORA_KEYPASS", key_pass)
                .output()
                .map_err(|e| format!("Failed running host keytool: {}", e))?;
            let combined = format!(
                "{}\n{}",
                String::from_utf8_lossy(&out.stdout),
                String::from_utf8_lossy(&out.stderr)
            );
            return Ok((out.status.success(), scrub_secrets(&combined, &secrets)));
        }
        Err("Install Ubuntu 24.04 and JDK in Setup to use keytool.".into())
    }

    pub fn create_keystore(&self, req: &CreateKeyRequest, fast_proot: bool) -> Result<KeystoreEntry, String> {
        validate_key_request(req)?;
        let _g = self.mu.lock().unwrap_or_else(|e| e.into_inner());
        fs::create_dir_all(&self.dir).map_err(|e| e.to_string())?;
        let id = format!("ks_{}", now_ms());
        let file_name = format!("{}.jks", id);
        let host_path = self.dir.join(&file_name);
        let kt_path = if self.linux.is_ready() {
            format!("{}/{}", GUEST_SIGNING_DIR, file_name)
        } else {
            host_path.display().to_string()
        };
        let dname = build_dname(req);
        let days = (req.validity_years as u64 * 365).to_string();
        let algo = req.algorithm.to_ascii_uppercase();
        let keysize = req.key_size.to_string();

        let args = vec![
            "-genkeypair".into(),
            "-v".into(),
            "-keystore".into(),
            kt_path.clone(),
            "-storetype".into(),
            "PKCS12".into(),
            "-alias".into(),
            req.alias.trim().to_string(),
            "-keyalg".into(),
            algo.clone(),
            "-keysize".into(),
            keysize,
            "-validity".into(),
            days,
            "-dname".into(),
            dname.clone(),
            "-storepass:env".into(),
            "SORA_STOREPASS".into(),
            "-keypass:env".into(),
            "SORA_KEYPASS".into(),
        ];
        let (ok, out) = self.exec_keytool(&args, &req.password, &req.password, fast_proot)?;
        if !ok || !host_path.exists() {
            let _ = fs::remove_file(&host_path);
            return Err(format!("Failed creating keystore: {}", out.trim()));
        }

        // Read certificate fingerprints
        let list_args = vec![
            "-list".into(),
            "-v".into(),
            "-keystore".into(),
            kt_path,
            "-alias".into(),
            req.alias.trim().to_string(),
            "-storepass:env".into(),
            "SORA_STOREPASS".into(),
        ];
        let (_, list_out) = self.exec_keytool(&list_args, &req.password, &req.password, fast_proot)?;
        let parsed = parse_keytool_output(&list_out);

        let entry = KeystoreEntry {
            id,
            alias: req.alias.trim().to_string(),
            file_path: host_path.display().to_string(),
            owner_dn: if parsed.owner_dn.is_empty() { dname } else { parsed.owner_dn },
            country_code: req.country_code.trim().to_ascii_uppercase(),
            algorithm: if parsed.algorithm.is_empty() { algo } else { parsed.algorithm },
            key_size: if parsed.key_size == 0 { req.key_size } else { parsed.key_size },
            validity_years: req.validity_years,
            created_at_ms: now_ms(),
            sha1_fp: parsed.sha1,
            sha256_fp: parsed.sha256,
            md5_fp: parsed.md5,
            valid_until: parsed.valid_until,
            v1_enabled: false,
            v2_enabled: true,
            v3_enabled: true,
            v4_enabled: false,
        };
        let mut list = self.read_registry();
        list.insert(0, entry.clone());
        self.write_registry(&list)?;
        self.diagnostics.record(
            Severity::Info,
            "signing",
            format!("Created signing keystore alias '{}'", entry.alias),
            None,
        );
        Ok(entry)
    }

    pub fn import_keystore(
        &self,
        src_path: &str,
        alias: &str,
        password: &str,
        fast_proot: bool,
    ) -> Result<KeystoreEntry, String> {
        let alias_t = alias.trim();
        if alias_t.is_empty() {
            return Err("Key alias is required.".into());
        }
        if password.is_empty() {
            return Err("Keystore password is required.".into());
        }
        let src = Path::new(src_path);
        if !src.is_file() {
            return Err("Selected keystore file cannot be read.".into());
        }
        let _g = self.mu.lock().unwrap_or_else(|e| e.into_inner());
        fs::create_dir_all(&self.dir).map_err(|e| e.to_string())?;
        let ext = src
            .extension()
            .and_then(|e| e.to_str())
            .filter(|e| matches!(e.to_ascii_lowercase().as_str(), "jks" | "keystore" | "p12" | "pfx"))
            .unwrap_or("jks");
        let id = format!("ks_{}", now_ms());
        let file_name = format!("{}.{}", id, ext);
        let dest = self.dir.join(&file_name);
        fs::copy(src, &dest).map_err(|e| format!("Copy failed: {}", e))?;

        let kt_path = if self.linux.is_ready() {
            format!("{}/{}", GUEST_SIGNING_DIR, file_name)
        } else {
            dest.display().to_string()
        };
        let list_args = vec![
            "-list".into(),
            "-v".into(),
            "-keystore".into(),
            kt_path,
            "-alias".into(),
            alias_t.to_string(),
            "-storepass:env".into(),
            "SORA_STOREPASS".into(),
        ];
        let (ok, list_out) = self.exec_keytool(&list_args, password, password, fast_proot)?;
        if !ok {
            let _ = fs::remove_file(&dest);
            return Err(format!("Could not verify keystore/alias: {}", list_out.trim()));
        }
        let parsed = parse_keytool_output(&list_out);
        let entry = KeystoreEntry {
            id,
            alias: alias_t.to_string(),
            file_path: dest.display().to_string(),
            owner_dn: parsed.owner_dn,
            country_code: String::new(),
            algorithm: if parsed.algorithm.is_empty() { "RSA".into() } else { parsed.algorithm },
            key_size: parsed.key_size,
            validity_years: 0,
            created_at_ms: now_ms(),
            sha1_fp: parsed.sha1,
            sha256_fp: parsed.sha256,
            md5_fp: parsed.md5,
            valid_until: parsed.valid_until,
            v1_enabled: false,
            v2_enabled: true,
            v3_enabled: true,
            v4_enabled: false,
        };
        let mut list = self.read_registry();
        list.insert(0, entry.clone());
        self.write_registry(&list)?;
        self.diagnostics.record(
            Severity::Info,
            "signing",
            format!("Imported keystore alias '{}'", entry.alias),
            None,
        );
        Ok(entry)
    }

    pub fn verify_apk(&self, apk_path: &str, fast_proot: bool) -> Result<ApkVerificationResult, String> {
        let p = Path::new(apk_path);
        if !p.is_file() {
            return Err("APK file does not exist.".into());
        }
        if self.linux.is_ready() {
            let parent = p.parent().unwrap_or(Path::new("/")).display().to_string();
            let file_name = p.file_name().unwrap_or_default().to_string_lossy().to_string();
            let binds = vec![(parent, "/opt/sora/verify".to_string())];
            let script = format!(
                "source /etc/profile.d/sora-toolchain.sh 2>/dev/null || true; \
                 APKSIGNER=$(command -v apksigner || find \"$ANDROID_HOME/build-tools\" -name apksigner 2>/dev/null | sort -V | tail -n 1); \
                 if [ -z \"$APKSIGNER\" ]; then exit 127; fi; \
                 \"$APKSIGNER\" verify --verbose --print-certs '/opt/sora/verify/{}'",
                file_name.replace('\'', "'\\''")
            );
            if let Ok(launch) = self.linux.build_exec_spec(&binds, "/root", &["/bin/bash", "-c", &script], fast_proot) {
                if let Ok(out) = Command::new(&launch.executable)
                    .args(&launch.args)
                    .envs(launch.env)
                    .current_dir(&launch.cwd)
                    .output()
                {
                    if out.status.code() != Some(127) {
                        let combined = format!(
                            "{}\n{}",
                            String::from_utf8_lossy(&out.stdout),
                            String::from_utf8_lossy(&out.stderr)
                        );
                        return Ok(parse_apksigner_output(&combined, apk_path, out.status.success()));
                    }
                }
            }
        }
        // Fallback: pure-Rust signature inspection (v1 JAR + v2/v3 APK Sig Block 42)
        let art = inspect_artifact(p, 0).ok_or_else(|| "Could not inspect APK file.".to_string())?;
        let v1 = art.signatures.iter().any(|s| s.contains("v1"));
        let v23 = art.signatures.iter().any(|s| s.contains("v2"));
        Ok(ApkVerificationResult {
            ok: v1 || v23,
            apk_path: apk_path.to_string(),
            v1_ok: v1,
            v2_ok: v23,
            v3_ok: v23,
            v4_ok: false,
            signer_sha256: art.sha256.clone(),
            output: format!(
                "Pure-Rust check (apksigner unavailable): signatures={}, file SHA-256={}",
                art.signatures.join(", "),
                art.sha256
            ),
            used_apksigner: false,
        })
    }

    /// Generates an ephemeral Gradle init script that configures `signingConfigs.release` reading passwords
    /// exclusively from `SORA_KS_PASS` / `SORA_KEY_PASS` environment variables (never written to disk).
    pub fn write_ephemeral_init_script(&self, entry: &KeystoreEntry, guest_keystore_path: &str) -> Result<PathBuf, String> {
        validate_signature_schemes(entry.v1_enabled, entry.v2_enabled, entry.v3_enabled, entry.v4_enabled)?;
        let path = self.dir.join(format!("sign-init-{}.gradle", now_ms()));
        let escaped_ks = guest_keystore_path.replace('\'', "\\'");
        let escaped_alias = entry.alias.replace('\'', "\\'");
        let script = format!(
            "gradle.projectsEvaluated {{\n\
             \tallprojects {{ proj ->\n\
             \t\tif (proj.plugins.hasPlugin('com.android.application')) {{\n\
             \t\t\tproj.android {{\n\
             \t\t\t\tsigningConfigs {{\n\
             \t\t\t\t\tsoraRelease {{\n\
             \t\t\t\t\t\tstoreFile proj.file('{ks}')\n\
             \t\t\t\t\t\tstorePassword System.getenv('SORA_KS_PASS')\n\
             \t\t\t\t\t\tkeyAlias '{alias}'\n\
             \t\t\t\t\t\tkeyPassword System.getenv('SORA_KEY_PASS')\n\
             \t\t\t\t\t\tenableV1Signing {v1}\n\
             \t\t\t\t\t\tenableV2Signing {v2}\n\
             \t\t\t\t\t\tenableV3Signing {v3}\n\
             \t\t\t\t\t\tenableV4Signing {v4}\n\
             \t\t\t\t\t}}\n\
             \t\t\t\t}}\n\
             \t\t\t\tbuildTypes {{\n\
             \t\t\t\t\trelease {{\n\
             \t\t\t\t\t\tsigningConfig signingConfigs.soraRelease\n\
             \t\t\t\t\t}}\n\
             \t\t\t\t}}\n\
             \t\t\t}}\n\
             \t\t}}\n\
             \t}}\n\
             }}\n",
            ks = escaped_ks,
            alias = escaped_alias,
            v1 = entry.v1_enabled,
            v2 = entry.v2_enabled,
            v3 = entry.v3_enabled,
            v4 = entry.v4_enabled,
        );
        fs::write(&path, script).map_err(|e| format!("Failed writing signing init script: {}", e))?;
        #[cfg(unix)]
        {
            use std::os::unix::fs::PermissionsExt;
            let _ = fs::set_permissions(&path, fs::Permissions::from_mode(0o600));
        }
        Ok(path)
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn validates_key_requests_and_signature_schemes() {
        let mut req = CreateKeyRequest {
            alias: "release_key".into(),
            password: "strongpassword".into(),
            common_name: "Sora Dev".into(),
            org_unit: "Mobile".into(),
            org: "sora.ide".into(),
            city: "Hyderabad".into(),
            state: "TS".into(),
            country_code: "IN".into(),
            algorithm: "RSA".into(),
            key_size: 2048,
            validity_years: 25,
        };
        assert!(validate_key_request(&req).is_ok());

        req.country_code = "IND".into();
        assert!(validate_key_request(&req).is_err());
        req.country_code = "IN".into();

        req.validity_years = 0;
        assert!(validate_key_request(&req).is_err());
        req.validity_years = 101;
        assert!(validate_key_request(&req).is_err());
        req.validity_years = 25;

        req.password = "123".into();
        assert!(validate_key_request(&req).is_err());

        // Scheme validation: at least one on, v4 requires v2 or v3
        assert!(validate_signature_schemes(false, false, false, false).is_err());
        assert!(validate_signature_schemes(true, false, false, true).is_err());
        assert!(validate_signature_schemes(false, true, false, true).is_ok());
        assert!(validate_signature_schemes(false, false, true, true).is_ok());
        assert!(validate_signature_schemes(true, false, false, false).is_ok());
    }

    #[test]
    fn parses_keytool_and_apksigner_outputs_and_scrubs_passwords() {
        let kt = "\
Owner: CN=Sora Dev, O=sora.ide, C=IN
Valid from: Thu Jan 01 00:00:00 UTC 2026 until: Fri Jan 01 00:00:00 UTC 2051
Certificate fingerprints:
\t SHA1: AA:BB:CC:DD
\t SHA256: 11:22:33:44
\t MD5: 99:88:77:66
Subject Public Key Algorithm: 2048-bit RSA key
";
        let info = parse_keytool_output(kt);
        assert_eq!(info.sha1, "AA:BB:CC:DD");
        assert_eq!(info.sha256, "11:22:33:44");
        assert_eq!(info.algorithm, "RSA");
        assert_eq!(info.key_size, 2048);

        let apksig = "\
Verifies
Verified using v1 scheme (JAR signing): false
Verified using v2 scheme (APK Signature Scheme v2): true
Verified using v3 scheme (APK Signature Scheme v3): true
Verified using v4 scheme (APK Signature Scheme v4): false
Signer #1 certificate SHA-256 digest: deadbeef1234
";
        let res = parse_apksigner_output(apksig, "/a.apk", true);
        assert!(res.ok);
        assert!(!res.v1_ok);
        assert!(res.v2_ok && res.v3_ok);
        assert_eq!(res.signer_sha256, "deadbeef1234");

        let scrubbed = scrub_secrets("error with superSecret123 here", &["superSecret123"]);
        assert!(!scrubbed.contains("superSecret123"));
        assert!(scrubbed.contains("[REDACTED]"));
    }

    #[test]
    fn creates_real_keystore_when_host_keytool_exists() {
        if Command::new("keytool").arg("-help").output().is_err() {
            return;
        }
        let base = std::env::temp_dir().join(format!("sora_sign_test_{}", std::process::id()));
        let _ = fs::remove_dir_all(&base);
        let libs = base.join("libs");
        fs::create_dir_all(&libs).unwrap();
        let diag = Arc::new(DiagnosticsLog::new());
        let caps = crate::arch::ArchCapabilities::detect("arm64-v8a", true);
        let linux = Arc::new(LinuxEngine::new(
            crate::linux::LinuxPaths {
                files_dir: base.clone(),
                cache_dir: base.join("cache"),
                native_lib_dir: libs,
            },
            caps,
            diag.clone(),
        ));
        let engine = SigningEngine::new(base.clone(), linux, diag);
        let req = CreateKeyRequest {
            alias: "sora_test".into(),
            password: "testpassword123".into(),
            common_name: "Sora Test".into(),
            org_unit: "QA".into(),
            org: "sora.ide".into(),
            city: "Hyd".into(),
            state: "TS".into(),
            country_code: "IN".into(),
            algorithm: "RSA".into(),
            key_size: 2048,
            validity_years: 10,
        };
        let created = engine.create_keystore(&req, false).unwrap();
        assert_eq!(created.alias, "sora_test");
        assert!(!created.sha256_fp.is_empty());
        assert!(engine.update_schemes(&created.id, false, false, false, false).is_err());
        assert!(engine.update_schemes(&created.id, false, true, true, true).is_ok());
        assert_eq!(engine.list().len(), 1);
        engine.delete(&created.id).unwrap();
        assert!(engine.list().is_empty());
        let _ = fs::remove_dir_all(&base);
    }
}
