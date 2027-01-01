use crate::diagnostics::{redact_secrets, Severity};
use crate::terminal::{quick_commands, sanitize_terminal_payload, terminal_palettes};
use crate::toolchain::{agp_bands, catalog as toolchain_catalog, removal_dependents};
use crate::{build_shell_spec_json, current_engine, init_engine, normalize_config_json, open_source_licenses};
use jni::objects::{JClass, JString};
use jni::sys::{jboolean, jint, jstring, JNI_TRUE};
use jni::JNIEnv;
use serde_json::json;
use std::panic::{catch_unwind, AssertUnwindSafe};
use std::path::PathBuf;

fn get_str(env: &mut JNIEnv, input: &JString) -> String {
    env.get_string(input).map(|s| s.into()).unwrap_or_default()
}

fn to_jstring(env: &mut JNIEnv, value: &str) -> jstring {
    env.new_string(value)
        .map(|s| s.into_raw())
        .unwrap_or(std::ptr::null_mut())
}

fn guarded_json<F>(env: &mut JNIEnv, f: F) -> jstring
where
    F: FnOnce() -> Result<String, String>,
{
    let result = catch_unwind(AssertUnwindSafe(f)).unwrap_or_else(|_| {
        Err("Internal native panic recovered safely in sora-core".to_string())
    });
    let payload = match result {
        Ok(s) => s,
        Err(msg) => json!({ "ok": false, "error": redact_secrets(&msg) }).to_string(),
    };
    to_jstring(env, &payload)
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeInit(
    mut env: JNIEnv,
    _class: JClass,
    files_dir: JString,
    cache_dir: JString,
    native_lib_dir: JString,
    abi: JString,
    is_64bit: jboolean,
    android_sdk: jint,
    app_version: JString,
) -> jstring {
    let files = PathBuf::from(get_str(&mut env, &files_dir));
    let cache = PathBuf::from(get_str(&mut env, &cache_dir));
    let libs = PathBuf::from(get_str(&mut env, &native_lib_dir));
    let abi_s = get_str(&mut env, &abi);
    let ver_s = get_str(&mut env, &app_version);
    guarded_json(&mut env, || {
        let resp = init_engine(
            files,
            cache,
            libs,
            &abi_s,
            is_64bit == JNI_TRUE,
            android_sdk,
            &ver_s,
        );
        serde_json::to_string(&resp).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeGetCapabilities(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    guarded_json(&mut env, || {
        let engine = current_engine()?;
        serde_json::to_string(&engine.capabilities).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeNormalizeConfig(
    mut env: JNIEnv,
    _class: JClass,
    config_json: JString,
) -> jstring {
    let raw = get_str(&mut env, &config_json);
    guarded_json(&mut env, || normalize_config_json(&raw))
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeLinuxSnapshot(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    guarded_json(&mut env, || {
        let engine = current_engine()?;
        serde_json::to_string(&engine.linux.snapshot()).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeLinuxInstall(
    mut env: JNIEnv,
    _class: JClass,
    fast_proot: jboolean,
) -> jstring {
    guarded_json(&mut env, || {
        let engine = current_engine()?;
        let snap = engine.linux.run_install(fast_proot == JNI_TRUE);
        serde_json::to_string(&snap).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeLinuxSelfTest(
    mut env: JNIEnv,
    _class: JClass,
    fast_proot: jboolean,
) -> jstring {
    guarded_json(&mut env, || {
        let engine = current_engine()?;
        let snap = engine.linux.run_self_test(fast_proot == JNI_TRUE);
        serde_json::to_string(&snap).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeLinuxNetworkCheck(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    guarded_json(&mut env, || {
        let engine = current_engine()?;
        let snap = engine.linux.run_network_check();
        serde_json::to_string(&snap).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeLinuxStop(
    _env: JNIEnv,
    _class: JClass,
) {
    let _ = catch_unwind(|| {
        if let Ok(engine) = current_engine() {
            engine.linux.stop();
        }
    });
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeLinuxClearOutput(
    _env: JNIEnv,
    _class: JClass,
) {
    let _ = catch_unwind(|| {
        if let Ok(engine) = current_engine() {
            engine.linux.clear_output();
        }
    });
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeBuildShellSpec(
    mut env: JNIEnv,
    _class: JClass,
    cmd_json: JString,
    fast_proot: jboolean,
) -> jstring {
    let raw = get_str(&mut env, &cmd_json);
    guarded_json(&mut env, || {
        let spec = build_shell_spec_json(&raw, fast_proot == JNI_TRUE)?;
        serde_json::to_string(&spec).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeQuickCommands(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    guarded_json(&mut env, || {
        serde_json::to_string(&quick_commands()).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeTerminalPalettes(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    guarded_json(&mut env, || {
        serde_json::to_string(&terminal_palettes()).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeSanitizeTerminalInput(
    mut env: JNIEnv,
    _class: JClass,
    text: JString,
    append_enter: jboolean,
) -> jstring {
    let raw = get_str(&mut env, &text);
    guarded_json(&mut env, || {
        match sanitize_terminal_payload(&raw, append_enter == JNI_TRUE) {
            Ok(payload) => Ok(json!({ "ok": true, "payload": payload }).to_string()),
            Err(err) => Err(err),
        }
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeDiagnosticsList(
    mut env: JNIEnv,
    _class: JClass,
    severity_filter: JString,
) -> jstring {
    let sev_raw = get_str(&mut env, &severity_filter).to_ascii_lowercase();
    guarded_json(&mut env, || {
        let engine = current_engine()?;
        let filter = match sev_raw.as_str() {
            "info" => Some(Severity::Info),
            "warn" | "warning" => Some(Severity::Warn),
            "error" => Some(Severity::Error),
            _ => None,
        };
        serde_json::to_string(&engine.diagnostics.snapshot(filter)).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeDiagnosticsRecord(
    mut env: JNIEnv,
    _class: JClass,
    severity: JString,
    category: JString,
    message: JString,
    hint: JString,
) {
    let sev_s = get_str(&mut env, &severity).to_ascii_lowercase();
    let cat_s = get_str(&mut env, &category);
    let msg_s = get_str(&mut env, &message);
    let hint_s = get_str(&mut env, &hint);
    let _ = catch_unwind(AssertUnwindSafe(|| {
        if let Ok(engine) = current_engine() {
            let sev = match sev_s.as_str() {
                "error" => Severity::Error,
                "warn" | "warning" => Severity::Warn,
                _ => Severity::Info,
            };
            let hint_opt = if hint_s.trim().is_empty() {
                None
            } else {
                Some(hint_s.as_str())
            };
            engine.diagnostics.record(sev, cat_s, msg_s, hint_opt);
        }
    }));
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeDiagnosticsExport(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    let text = catch_unwind(|| {
        current_engine()
            .map(|e| e.diagnostics.export_text())
            .unwrap_or_else(|e| e)
    })
    .unwrap_or_else(|_| "Failed exporting diagnostics.".to_string());
    to_jstring(&mut env, &text)
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeDiagnosticsClear(
    _env: JNIEnv,
    _class: JClass,
) {
    let _ = catch_unwind(|| {
        if let Ok(engine) = current_engine() {
            engine.diagnostics.clear();
        }
    });
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeRedact(
    mut env: JNIEnv,
    _class: JClass,
    text: JString,
) -> jstring {
    let raw = get_str(&mut env, &text);
    let safe = redact_secrets(&raw);
    to_jstring(&mut env, &safe)
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeLicenses(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    guarded_json(&mut env, || {
        serde_json::to_string(&open_source_licenses()).map_err(|e| e.to_string())
    })
}

// --- Phase 3: Toolchain & Language Servers ---

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeToolchainCatalog(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    guarded_json(&mut env, || {
        serde_json::to_string(&json!({
            "agp_bands": agp_bands(),
            "tools": toolchain_catalog(),
        }))
        .map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeToolchainSnapshot(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    guarded_json(&mut env, || {
        let engine = current_engine()?;
        serde_json::to_string(&engine.toolchain.snapshot()).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeToolchainSelect(
    mut env: JNIEnv,
    _class: JClass,
    tool_id: JString,
    version: JString,
) -> jstring {
    let tid = get_str(&mut env, &tool_id);
    let ver = get_str(&mut env, &version);
    guarded_json(&mut env, || {
        let engine = current_engine()?;
        serde_json::to_string(&engine.toolchain.set_selected(&tid, &ver)).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeToolchainSetAgp(
    mut env: JNIEnv,
    _class: JClass,
    agp_band: JString,
) -> jstring {
    let band = get_str(&mut env, &agp_band);
    guarded_json(&mut env, || {
        let engine = current_engine()?;
        serde_json::to_string(&engine.toolchain.set_target_agp(&band)).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeToolchainSkip(
    mut env: JNIEnv,
    _class: JClass,
    tool_id: JString,
    skipped: jboolean,
) -> jstring {
    let tid = get_str(&mut env, &tool_id);
    guarded_json(&mut env, || {
        let engine = current_engine()?;
        serde_json::to_string(&engine.toolchain.set_skipped(&tid, skipped == JNI_TRUE))
            .map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeToolchainCompatibility(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    guarded_json(&mut env, || {
        let engine = current_engine()?;
        serde_json::to_string(&engine.toolchain.check_current_compatibility())
            .map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeToolchainDependents(
    mut env: JNIEnv,
    _class: JClass,
    tool_id: JString,
) -> jstring {
    let tid = get_str(&mut env, &tool_id);
    guarded_json(&mut env, || {
        let engine = current_engine()?;
        let snap = engine.toolchain.snapshot();
        serde_json::to_string(&removal_dependents(&tid, &snap.manifest)).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeToolchainInstall(
    mut env: JNIEnv,
    _class: JClass,
    items_json: JString,
    fast_proot: jboolean,
) -> jstring {
    let raw = get_str(&mut env, &items_json);
    guarded_json(&mut env, || {
        let engine = current_engine()?;
        let items: Vec<(String, String)> = serde_json::from_str(&raw).map_err(|e| e.to_string())?;
        let snap = engine.toolchain.install_tools(items, fast_proot == JNI_TRUE);
        serde_json::to_string(&snap).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeToolchainStop(
    _env: JNIEnv,
    _class: JClass,
) {
    let _ = catch_unwind(|| {
        if let Ok(engine) = current_engine() {
            engine.toolchain.stop();
        }
    });
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeToolchainRemove(
    mut env: JNIEnv,
    _class: JClass,
    tool_id: JString,
) -> jstring {
    let tid = get_str(&mut env, &tool_id);
    guarded_json(&mut env, || {
        let engine = current_engine()?;
        let snap = engine.toolchain.remove_tool(&tid)?;
        serde_json::to_string(&snap).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeToolchainTestLsp(
    mut env: JNIEnv,
    _class: JClass,
    tool_id: JString,
    fast_proot: jboolean,
) -> jstring {
    let tid = get_str(&mut env, &tool_id);
    guarded_json(&mut env, || {
        let engine = current_engine()?;
        let snap = engine.toolchain.test_language_server(&tid, fast_proot == JNI_TRUE);
        serde_json::to_string(&snap).map_err(|e| e.to_string())
    })
}
