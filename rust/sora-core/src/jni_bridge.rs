use crate::build::{validate_gradle_command, BuildSpeedOptions};
use crate::diagnostics::{redact_secrets, Severity};
use crate::fs_ops;
use crate::templates::{templates_catalog, TemplateRequest};
use crate::terminal::{quick_commands, sanitize_terminal_payload, terminal_palettes};
use crate::toolchain::{agp_bands, catalog as toolchain_catalog, removal_dependents};
use crate::{
    build_shell_spec_json, current_engine, init_engine, normalize_config_json,
    normalize_editor_config_json, open_source_licenses,
};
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
    mut env: JNIEnv, _class: JClass,
    files_dir: JString, cache_dir: JString, native_lib_dir: JString,
    abi: JString, is_64bit: jboolean, android_sdk: jint, app_version: JString,
) -> jstring {
    let files = PathBuf::from(get_str(&mut env, &files_dir));
    let cache = PathBuf::from(get_str(&mut env, &cache_dir));
    let libs = PathBuf::from(get_str(&mut env, &native_lib_dir));
    let abi_s = get_str(&mut env, &abi);
    let ver_s = get_str(&mut env, &app_version);
    guarded_json(&mut env, || {
        let resp = init_engine(files, cache, libs, &abi_s, is_64bit == JNI_TRUE, android_sdk, &ver_s);
        serde_json::to_string(&resp).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeGetCapabilities(mut env: JNIEnv, _class: JClass) -> jstring {
    guarded_json(&mut env, || serde_json::to_string(&current_engine()?.capabilities).map_err(|e| e.to_string()))
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeNormalizeConfig(mut env: JNIEnv, _class: JClass, config_json: JString) -> jstring {
    let raw = get_str(&mut env, &config_json);
    guarded_json(&mut env, || normalize_config_json(&raw))
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeNormalizeEditorConfig(mut env: JNIEnv, _class: JClass, config_json: JString) -> jstring {
    let raw = get_str(&mut env, &config_json);
    guarded_json(&mut env, || normalize_editor_config_json(&raw))
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeLinuxSnapshot(mut env: JNIEnv, _class: JClass) -> jstring {
    guarded_json(&mut env, || serde_json::to_string(&current_engine()?.linux.snapshot()).map_err(|e| e.to_string()))
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeLinuxInstall(mut env: JNIEnv, _class: JClass, fast_proot: jboolean) -> jstring {
    guarded_json(&mut env, || serde_json::to_string(&current_engine()?.linux.run_install(fast_proot == JNI_TRUE)).map_err(|e| e.to_string()))
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeLinuxSelfTest(mut env: JNIEnv, _class: JClass, fast_proot: jboolean) -> jstring {
    guarded_json(&mut env, || serde_json::to_string(&current_engine()?.linux.run_self_test(fast_proot == JNI_TRUE)).map_err(|e| e.to_string()))
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeLinuxNetworkCheck(mut env: JNIEnv, _class: JClass) -> jstring {
    guarded_json(&mut env, || serde_json::to_string(&current_engine()?.linux.run_network_check()).map_err(|e| e.to_string()))
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeLinuxStop(_env: JNIEnv, _class: JClass) {
    let _ = catch_unwind(|| { if let Ok(engine) = current_engine() { engine.linux.stop(); } });
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeLinuxClearOutput(_env: JNIEnv, _class: JClass) {
    let _ = catch_unwind(|| { if let Ok(engine) = current_engine() { engine.linux.clear_output(); } });
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeBuildShellSpec(mut env: JNIEnv, _class: JClass, cmd_json: JString, fast_proot: jboolean) -> jstring {
    let raw = get_str(&mut env, &cmd_json);
    guarded_json(&mut env, || serde_json::to_string(&build_shell_spec_json(&raw, fast_proot == JNI_TRUE)?).map_err(|e| e.to_string()))
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeQuickCommands(mut env: JNIEnv, _class: JClass) -> jstring {
    guarded_json(&mut env, || serde_json::to_string(&quick_commands()).map_err(|e| e.to_string()))
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeTerminalPalettes(mut env: JNIEnv, _class: JClass) -> jstring {
    guarded_json(&mut env, || serde_json::to_string(&terminal_palettes()).map_err(|e| e.to_string()))
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeSanitizeTerminalInput(mut env: JNIEnv, _class: JClass, text: JString, append_enter: jboolean) -> jstring {
    let raw = get_str(&mut env, &text);
    guarded_json(&mut env, || match sanitize_terminal_payload(&raw, append_enter == JNI_TRUE) {
        Ok(payload) => Ok(json!({ "ok": true, "payload": payload }).to_string()),
        Err(err) => Err(err),
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeDiagnosticsList(mut env: JNIEnv, _class: JClass, severity_filter: JString) -> jstring {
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
    mut env: JNIEnv, _class: JClass, severity: JString, category: JString, message: JString, hint: JString,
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
            let hint_opt = if hint_s.trim().is_empty() { None } else { Some(hint_s.as_str()) };
            engine.diagnostics.record(sev, cat_s, msg_s, hint_opt);
        }
    }));
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeDiagnosticsExport(mut env: JNIEnv, _class: JClass) -> jstring {
    let text = catch_unwind(|| current_engine().map(|e| e.diagnostics.export_text()).unwrap_or_else(|e| e))
        .unwrap_or_else(|_| "Failed exporting diagnostics.".to_string());
    to_jstring(&mut env, &text)
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeDiagnosticsClear(_env: JNIEnv, _class: JClass) {
    let _ = catch_unwind(|| { if let Ok(engine) = current_engine() { engine.diagnostics.clear(); } });
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeRedact(mut env: JNIEnv, _class: JClass, text: JString) -> jstring {
    let raw = get_str(&mut env, &text);
    to_jstring(&mut env, &redact_secrets(&raw))
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeLicenses(mut env: JNIEnv, _class: JClass) -> jstring {
    guarded_json(&mut env, || serde_json::to_string(&open_source_licenses()).map_err(|e| e.to_string()))
}

// --- Phase 3: Toolchain ---

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeToolchainCatalog(mut env: JNIEnv, _class: JClass) -> jstring {
    guarded_json(&mut env, || serde_json::to_string(&json!({ "agp_bands": agp_bands(), "tools": toolchain_catalog() })).map_err(|e| e.to_string()))
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeToolchainSnapshot(mut env: JNIEnv, _class: JClass) -> jstring {
    guarded_json(&mut env, || serde_json::to_string(&current_engine()?.toolchain.snapshot()).map_err(|e| e.to_string()))
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeToolchainSelect(mut env: JNIEnv, _class: JClass, tool_id: JString, version: JString) -> jstring {
    let tid = get_str(&mut env, &tool_id);
    let ver = get_str(&mut env, &version);
    guarded_json(&mut env, || serde_json::to_string(&current_engine()?.toolchain.set_selected(&tid, &ver)).map_err(|e| e.to_string()))
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeToolchainSetAgp(mut env: JNIEnv, _class: JClass, agp_band: JString) -> jstring {
    let band = get_str(&mut env, &agp_band);
    guarded_json(&mut env, || serde_json::to_string(&current_engine()?.toolchain.set_target_agp(&band)).map_err(|e| e.to_string()))
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeToolchainSkip(mut env: JNIEnv, _class: JClass, tool_id: JString, skipped: jboolean) -> jstring {
    let tid = get_str(&mut env, &tool_id);
    guarded_json(&mut env, || serde_json::to_string(&current_engine()?.toolchain.set_skipped(&tid, skipped == JNI_TRUE)).map_err(|e| e.to_string()))
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeToolchainCompatibility(mut env: JNIEnv, _class: JClass) -> jstring {
    guarded_json(&mut env, || serde_json::to_string(&current_engine()?.toolchain.check_current_compatibility()).map_err(|e| e.to_string()))
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeToolchainDependents(mut env: JNIEnv, _class: JClass, tool_id: JString) -> jstring {
    let tid = get_str(&mut env, &tool_id);
    guarded_json(&mut env, || {
        let engine = current_engine()?;
        serde_json::to_string(&removal_dependents(&tid, &engine.toolchain.snapshot().manifest)).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeToolchainInstall(mut env: JNIEnv, _class: JClass, items_json: JString, fast_proot: jboolean) -> jstring {
    let raw = get_str(&mut env, &items_json);
    guarded_json(&mut env, || {
        let engine = current_engine()?;
        let items: Vec<(String, String)> = serde_json::from_str(&raw).map_err(|e| e.to_string())?;
        serde_json::to_string(&engine.toolchain.install_tools(items, fast_proot == JNI_TRUE)).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeToolchainStop(_env: JNIEnv, _class: JClass) {
    let _ = catch_unwind(|| { if let Ok(engine) = current_engine() { engine.toolchain.stop(); } });
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeToolchainRemove(mut env: JNIEnv, _class: JClass, tool_id: JString) -> jstring {
    let tid = get_str(&mut env, &tool_id);
    guarded_json(&mut env, || serde_json::to_string(&current_engine()?.toolchain.remove_tool(&tid)?).map_err(|e| e.to_string()))
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeToolchainTestLsp(mut env: JNIEnv, _class: JClass, tool_id: JString, fast_proot: jboolean) -> jstring {
    let tid = get_str(&mut env, &tool_id);
    guarded_json(&mut env, || serde_json::to_string(&current_engine()?.toolchain.test_language_server(&tid, fast_proot == JNI_TRUE)).map_err(|e| e.to_string()))
}

// --- Phase 4: Projects, Templates, Clone, File Manager & Editor Tools ---

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeTemplatesCatalog(mut env: JNIEnv, _class: JClass) -> jstring {
    guarded_json(&mut env, || serde_json::to_string(&templates_catalog()).map_err(|e| e.to_string()))
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeProjectsList(
    mut env: JNIEnv, _class: JClass, search: JString, filter: JString, sort: JString,
) -> jstring {
    let q = get_str(&mut env, &search);
    let f = get_str(&mut env, &filter);
    let s = get_str(&mut env, &sort);
    guarded_json(&mut env, || serde_json::to_string(&current_engine()?.projects.list(&q, &f, &s)).map_err(|e| e.to_string()))
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeProjectCreate(mut env: JNIEnv, _class: JClass, req_json: JString) -> jstring {
    let raw = get_str(&mut env, &req_json);
    guarded_json(&mut env, || {
        let req: TemplateRequest = serde_json::from_str(&raw).map_err(|e| e.to_string())?;
        serde_json::to_string(&json!({ "ok": true, "project": current_engine()?.projects.create_from_template(req)? })).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeProjectMarkOpened(mut env: JNIEnv, _class: JClass, id: JString) -> jstring {
    let pid = get_str(&mut env, &id);
    guarded_json(&mut env, || serde_json::to_string(&json!({ "ok": true, "project": current_engine()?.projects.mark_opened(&pid)? })).map_err(|e| e.to_string()))
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeProjectSetTabs(mut env: JNIEnv, _class: JClass, id: JString, tabs_json: JString, active: JString) -> jstring {
    let pid = get_str(&mut env, &id);
    let raw_tabs = get_str(&mut env, &tabs_json);
    let active_s = get_str(&mut env, &active);
    guarded_json(&mut env, || {
        let tabs: Vec<String> = serde_json::from_str(&raw_tabs).unwrap_or_default();
        let act = if active_s.is_empty() { None } else { Some(active_s) };
        serde_json::to_string(&json!({ "ok": true, "project": current_engine()?.projects.set_open_tabs(&pid, tabs, act)? })).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeProjectRename(mut env: JNIEnv, _class: JClass, id: JString, new_name: JString) -> jstring {
    let pid = get_str(&mut env, &id);
    let nm = get_str(&mut env, &new_name);
    guarded_json(&mut env, || serde_json::to_string(&json!({ "ok": true, "project": current_engine()?.projects.rename_display(&pid, &nm)? })).map_err(|e| e.to_string()))
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeProjectChangePackage(mut env: JNIEnv, _class: JClass, id: JString, new_pkg: JString) -> jstring {
    let pid = get_str(&mut env, &id);
    let pkg = get_str(&mut env, &new_pkg);
    guarded_json(&mut env, || serde_json::to_string(&json!({ "ok": true, "project": current_engine()?.projects.change_package_name(&pid, &pkg)? })).map_err(|e| e.to_string()))
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeProjectDelete(mut env: JNIEnv, _class: JClass, id: JString) -> jstring {
    let pid = get_str(&mut env, &id);
    guarded_json(&mut env, || {
        current_engine()?.projects.delete(&pid)?;
        Ok(json!({ "ok": true }).to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeProjectExportZip(mut env: JNIEnv, _class: JClass, id: JString) -> jstring {
    let pid = get_str(&mut env, &id);
    guarded_json(&mut env, || Ok(json!({ "ok": true, "path": current_engine()?.projects.export_zip(&pid)? }).to_string()))
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeProjectImportZip(mut env: JNIEnv, _class: JClass, zip_path: JString) -> jstring {
    let zp = get_str(&mut env, &zip_path);
    guarded_json(&mut env, || Ok(json!({ "ok": true, "project": current_engine()?.projects.import_zip(&zp)? }).to_string()))
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeProjectImportFolder(mut env: JNIEnv, _class: JClass, folder_path: JString) -> jstring {
    let fp = get_str(&mut env, &folder_path);
    guarded_json(&mut env, || Ok(json!({ "ok": true, "project": current_engine()?.projects.register_folder(&fp)? }).to_string()))
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeProjectClone(mut env: JNIEnv, _class: JClass, url: JString, fast_proot: jboolean) -> jstring {
    let u = get_str(&mut env, &url);
    guarded_json(&mut env, || serde_json::to_string(&current_engine()?.projects.clone_repository(&u, fast_proot == JNI_TRUE)).map_err(|e| e.to_string()))
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeProjectCloneSnapshot(mut env: JNIEnv, _class: JClass) -> jstring {
    guarded_json(&mut env, || serde_json::to_string(&current_engine()?.projects.clone_snapshot()).map_err(|e| e.to_string()))
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeProjectCloneStop(_env: JNIEnv, _class: JClass) {
    let _ = catch_unwind(|| { if let Ok(engine) = current_engine() { engine.projects.stop_clone(); } });
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeFsList(
    mut env: JNIEnv, _class: JClass, path: JString, filter: JString, sort_by: JString, show_hidden: jboolean,
) -> jstring {
    let p = get_str(&mut env, &path);
    let q = get_str(&mut env, &filter);
    let s = get_str(&mut env, &sort_by);
    guarded_json(&mut env, || Ok(json!({ "ok": true, "entries": fs_ops::list_dir(&p, &q, &s, show_hidden == JNI_TRUE)? }).to_string()))
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeFsStat(mut env: JNIEnv, _class: JClass, path: JString) -> jstring {
    let p = get_str(&mut env, &path);
    guarded_json(&mut env, || Ok(json!({ "ok": true, "entry": fs_ops::stat_entry(&p)? }).to_string()))
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeFsCreateFile(mut env: JNIEnv, _class: JClass, parent: JString, name: JString) -> jstring {
    let par = get_str(&mut env, &parent);
    let nm = get_str(&mut env, &name);
    guarded_json(&mut env, || Ok(json!({ "ok": true, "path": fs_ops::create_file(&par, &nm)? }).to_string()))
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeFsCreateDir(mut env: JNIEnv, _class: JClass, parent: JString, name: JString) -> jstring {
    let par = get_str(&mut env, &parent);
    let nm = get_str(&mut env, &name);
    guarded_json(&mut env, || Ok(json!({ "ok": true, "path": fs_ops::create_dir(&par, &nm)? }).to_string()))
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeFsRename(mut env: JNIEnv, _class: JClass, path: JString, new_name: JString) -> jstring {
    let p = get_str(&mut env, &path);
    let nm = get_str(&mut env, &new_name);
    guarded_json(&mut env, || Ok(json!({ "ok": true, "path": fs_ops::rename_entry(&p, &nm)? }).to_string()))
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeFsCopy(mut env: JNIEnv, _class: JClass, src: JString, dest_dir: JString) -> jstring {
    let s = get_str(&mut env, &src);
    let d = get_str(&mut env, &dest_dir);
    guarded_json(&mut env, || Ok(json!({ "ok": true, "path": fs_ops::copy_entry(&s, &d)? }).to_string()))
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeFsMove(mut env: JNIEnv, _class: JClass, src: JString, dest_dir: JString) -> jstring {
    let s = get_str(&mut env, &src);
    let d = get_str(&mut env, &dest_dir);
    guarded_json(&mut env, || Ok(json!({ "ok": true, "path": fs_ops::move_entry(&s, &d)? }).to_string()))
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeFsDelete(mut env: JNIEnv, _class: JClass, path: JString) -> jstring {
    let p = get_str(&mut env, &path);
    guarded_json(&mut env, || { fs_ops::delete_entry(&p)?; Ok(json!({ "ok": true }).to_string()) })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeFileRead(mut env: JNIEnv, _class: JClass, path: JString) -> jstring {
    let p = get_str(&mut env, &path);
    guarded_json(&mut env, || serde_json::to_string(&fs_ops::read_text_file(&p)).map_err(|e| e.to_string()))
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeFileWrite(
    mut env: JNIEnv, _class: JClass, path: JString, content: JString, expected_sha256: JString, force: jboolean,
) -> jstring {
    let p = get_str(&mut env, &path);
    let c = get_str(&mut env, &content);
    let exp = get_str(&mut env, &expected_sha256);
    guarded_json(&mut env, || {
        let exp_opt = if exp.is_empty() { None } else { Some(exp.as_str()) };
        serde_json::to_string(&fs_ops::write_text_file(&p, &c, exp_opt, force == JNI_TRUE)).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeToggleComment(
    mut env: JNIEnv, _class: JClass, text: JString, start_line: jint, end_line: jint, lang_id: JString,
) -> jstring {
    let t = get_str(&mut env, &text);
    let l = get_str(&mut env, &lang_id);
    let res = fs_ops::toggle_comment_lines(&t, start_line.max(0) as usize, end_line.max(0) as usize, &l);
    to_jstring(&mut env, &res)
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeFormatCode(
    mut env: JNIEnv, _class: JClass, text: JString, lang_id: JString, tab_width: jint,
) -> jstring {
    let t = get_str(&mut env, &text);
    let l = get_str(&mut env, &lang_id);
    let res = fs_ops::format_code(&t, &l, tab_width.max(2) as usize);
    to_jstring(&mut env, &res)
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeBuildSnapshot(mut env: JNIEnv, _class: JClass) -> jstring {
    guarded_json(&mut env, || serde_json::to_string(&current_engine()?.build.snapshot()).map_err(|e| e.to_string()))
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeBuildValidate(mut env: JNIEnv, _class: JClass, raw_cmd: JString) -> jstring {
    let cmd = get_str(&mut env, &raw_cmd);
    guarded_json(&mut env, || {
        let tokens = validate_gradle_command(&cmd)?;
        Ok(json!({ "ok": true, "tokens": tokens }).to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeBuildRun(
    mut env: JNIEnv, _class: JClass,
    project_id: JString, project_path: JString, raw_cmd: JString, rebuild: jboolean, speed_json: JString,
) -> jstring {
    let pid = get_str(&mut env, &project_id);
    let ppath = get_str(&mut env, &project_path);
    let cmd = get_str(&mut env, &raw_cmd);
    let sjson = get_str(&mut env, &speed_json);
    guarded_json(&mut env, || {
        let speed: BuildSpeedOptions = serde_json::from_str(&sjson).unwrap_or_default();
        let snap = current_engine()?.build.run_build(&pid, &ppath, &cmd, rebuild == JNI_TRUE, speed);
        serde_json::to_string(&snap).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeBuildStop(_env: JNIEnv, _class: JClass) {
    let _ = catch_unwind(|| { if let Ok(engine) = current_engine() { engine.build.stop(); } });
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeBuildClear(_env: JNIEnv, _class: JClass) {
    let _ = catch_unwind(|| { if let Ok(engine) = current_engine() { engine.build.clear_output(); } });
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeBuildRecentTasks(mut env: JNIEnv, _class: JClass, project_id: JString) -> jstring {
    let pid = get_str(&mut env, &project_id);
    guarded_json(&mut env, || serde_json::to_string(&current_engine()?.build.recent_tasks(&pid)).map_err(|e| e.to_string()))
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeBuildLoadTasks(
    mut env: JNIEnv, _class: JClass, project_id: JString, project_path: JString, fast_proot: jboolean,
) -> jstring {
    let pid = get_str(&mut env, &project_id);
    let ppath = get_str(&mut env, &project_path);
    guarded_json(&mut env, || {
        let tasks = current_engine()?.build.load_tasks(&pid, &ppath, fast_proot == JNI_TRUE)?;
        Ok(json!({ "ok": true, "tasks": tasks }).to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeBuildAiPrompt(mut env: JNIEnv, _class: JClass, project_name: JString) -> jstring {
    let pname = get_str(&mut env, &project_name);
    let text = current_engine().map(|e| e.build.format_ai_prompt(&pname)).unwrap_or_default();
    to_jstring(&mut env, &text)
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeAppLogPush(
    mut env: JNIEnv, _class: JClass,
    package_name: JString, level: JString, tag: JString, message: JString, stack_trace: JString,
) {
    let pkg = get_str(&mut env, &package_name);
    let lvl = get_str(&mut env, &level);
    let tg = get_str(&mut env, &tag);
    let msg = get_str(&mut env, &message);
    let st = get_str(&mut env, &stack_trace);
    let _ = catch_unwind(|| {
        if let Ok(engine) = current_engine() {
            engine.build.push_app_log(&pkg, &lvl, &tg, &msg, if st.is_empty() { None } else { Some(st.as_str()) });
        }
    });
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeAppLogList(
    mut env: JNIEnv, _class: JClass, level_filter: JString, query: JString,
) -> jstring {
    let lvl = get_str(&mut env, &level_filter);
    let q = get_str(&mut env, &query);
    guarded_json(&mut env, || serde_json::to_string(&current_engine()?.build.list_app_logs(&lvl, &q)).map_err(|e| e.to_string()))
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeAppLogClear(_env: JNIEnv, _class: JClass) {
    let _ = catch_unwind(|| { if let Ok(engine) = current_engine() { engine.build.clear_app_logs(); } });
}

