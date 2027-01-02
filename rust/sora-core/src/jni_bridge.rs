use crate::build::{validate_gradle_command, BuildSpeedOptions};
use crate::diagnostics::{redact_secrets, Severity};
use crate::fs_ops;
use crate::git::project_search_text;
use crate::signing::CreateKeyRequest;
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

// Phase 6: Signing & signed release builds
#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeSigningList(mut env: JNIEnv, _class: JClass) -> jstring {
    guarded_json(&mut env, || serde_json::to_string(&current_engine()?.signing.list()).map_err(|e| e.to_string()))
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeSigningCreate(
    mut env: JNIEnv, _class: JClass, req_json: JString, fast_proot: jboolean,
) -> jstring {
    let raw = get_str(&mut env, &req_json);
    guarded_json(&mut env, || {
        let req: CreateKeyRequest = serde_json::from_str(&raw).map_err(|e| e.to_string())?;
        let entry = current_engine()?.signing.create_keystore(&req, fast_proot == JNI_TRUE)?;
        Ok(json!({ "ok": true, "entry": entry }).to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeSigningImport(
    mut env: JNIEnv, _class: JClass, src_path: JString, alias: JString, password: JString, fast_proot: jboolean,
) -> jstring {
    let sp = get_str(&mut env, &src_path);
    let al = get_str(&mut env, &alias);
    let pw = get_str(&mut env, &password);
    guarded_json(&mut env, || {
        let entry = current_engine()?.signing.import_keystore(&sp, &al, &pw, fast_proot == JNI_TRUE)?;
        Ok(json!({ "ok": true, "entry": entry }).to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeSigningUpdateSchemes(
    mut env: JNIEnv, _class: JClass, id: JString, v1: jboolean, v2: jboolean, v3: jboolean, v4: jboolean,
) -> jstring {
    let id_s = get_str(&mut env, &id);
    guarded_json(&mut env, || {
        let entry = current_engine()?.signing.update_schemes(
            &id_s, v1 == JNI_TRUE, v2 == JNI_TRUE, v3 == JNI_TRUE, v4 == JNI_TRUE,
        )?;
        Ok(json!({ "ok": true, "entry": entry }).to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeSigningDelete(mut env: JNIEnv, _class: JClass, id: JString) -> jstring {
    let id_s = get_str(&mut env, &id);
    guarded_json(&mut env, || {
        current_engine()?.signing.delete(&id_s)?;
        Ok(json!({ "ok": true }).to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeSigningBackup(
    mut env: JNIEnv, _class: JClass, id: JString, dest_path: JString,
) -> jstring {
    let id_s = get_str(&mut env, &id);
    let dp = get_str(&mut env, &dest_path);
    guarded_json(&mut env, || {
        let out = current_engine()?.signing.backup(&id_s, &dp)?;
        Ok(json!({ "ok": true, "path": out }).to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeSigningVerifyApk(
    mut env: JNIEnv, _class: JClass, apk_path: JString, fast_proot: jboolean,
) -> jstring {
    let ap = get_str(&mut env, &apk_path);
    guarded_json(&mut env, || {
        let res = current_engine()?.signing.verify_apk(&ap, fast_proot == JNI_TRUE)?;
        serde_json::to_string(&res).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeBuildSignedRelease(
    mut env: JNIEnv, _class: JClass,
    project_id: JString, project_path: JString, task: JString,
    keystore_id: JString, store_pass: JString, key_pass: JString, speed_json: JString,
) -> jstring {
    let pid = get_str(&mut env, &project_id);
    let ppath = get_str(&mut env, &project_path);
    let task_s = get_str(&mut env, &task);
    let ksid = get_str(&mut env, &keystore_id);
    let sp = get_str(&mut env, &store_pass);
    let kp = get_str(&mut env, &key_pass);
    let sjson = get_str(&mut env, &speed_json);
    guarded_json(&mut env, || {
        let engine = current_engine()?;
        let entry = engine.signing.get(&ksid).ok_or_else(|| "Selected keystore not found.".to_string())?;
        let ks_file = std::path::Path::new(&entry.file_path)
            .file_name()
            .ok_or_else(|| "Invalid keystore path.".to_string())?
            .to_string_lossy()
            .to_string();
        let guest_ks = format!("/opt/sora/signing/{}", ks_file);
        let init_host = engine.signing.write_ephemeral_init_script(&entry, &guest_ks)?;
        let init_name = init_host.file_name().unwrap_or_default().to_string_lossy().to_string();
        let guest_init = format!("/opt/sora/signing/{}", init_name);
        let speed: BuildSpeedOptions = serde_json::from_str(&sjson).unwrap_or_default();
        let binds = vec![(engine.signing.signing_dir().display().to_string(), "/opt/sora/signing".to_string())];
        let extra_args = vec!["-I".to_string(), guest_init];
        let key_pw = if kp.is_empty() { sp.as_str() } else { kp.as_str() };
        let env_pairs = [("SORA_KS_PASS", sp.as_str()), ("SORA_KEY_PASS", key_pw)];
        let scrub = [sp.as_str(), key_pw];
        let target_task = if task_s.trim().is_empty() { "assembleRelease" } else { task_s.trim() };
        let snap = engine.build.run_build_with_extras(&pid, &ppath, target_task, false, speed, &binds, &extra_args, &env_pairs, &scrub);
        let _ = std::fs::remove_file(&init_host);
        serde_json::to_string(&snap).map_err(|e| e.to_string())
    })
}

// Phase 6: Git & project search
#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeGitInit(mut env: JNIEnv, _class: JClass, project_path: JString, fast_proot: jboolean) -> jstring {
    let pp = get_str(&mut env, &project_path);
    guarded_json(&mut env, || serde_json::to_string(&current_engine()?.git.init(&pp, fast_proot == JNI_TRUE)?).map_err(|e| e.to_string()))
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeGitStatus(mut env: JNIEnv, _class: JClass, project_path: JString, fast_proot: jboolean) -> jstring {
    let pp = get_str(&mut env, &project_path);
    guarded_json(&mut env, || serde_json::to_string(&current_engine()?.git.status(&pp, fast_proot == JNI_TRUE)).map_err(|e| e.to_string()))
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeGitDiff(
    mut env: JNIEnv, _class: JClass, project_path: JString, file_path: JString, staged: jboolean, untracked: jboolean, fast_proot: jboolean,
) -> jstring {
    let pp = get_str(&mut env, &project_path);
    let fp = get_str(&mut env, &file_path);
    guarded_json(&mut env, || {
        let diff = current_engine()?.git.diff(&pp, &fp, staged == JNI_TRUE, untracked == JNI_TRUE, fast_proot == JNI_TRUE)?;
        Ok(json!({ "ok": true, "diff": diff }).to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeGitStage(
    mut env: JNIEnv, _class: JClass, project_path: JString, file_path: JString, fast_proot: jboolean,
) -> jstring {
    let pp = get_str(&mut env, &project_path);
    let fp = get_str(&mut env, &file_path);
    guarded_json(&mut env, || serde_json::to_string(&current_engine()?.git.stage(&pp, &fp, fast_proot == JNI_TRUE)?).map_err(|e| e.to_string()))
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeGitUnstage(
    mut env: JNIEnv, _class: JClass, project_path: JString, file_path: JString, fast_proot: jboolean,
) -> jstring {
    let pp = get_str(&mut env, &project_path);
    let fp = get_str(&mut env, &file_path);
    guarded_json(&mut env, || serde_json::to_string(&current_engine()?.git.unstage(&pp, &fp, fast_proot == JNI_TRUE)?).map_err(|e| e.to_string()))
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeGitDiscard(
    mut env: JNIEnv, _class: JClass, project_path: JString, file_path: JString, untracked: jboolean, fast_proot: jboolean,
) -> jstring {
    let pp = get_str(&mut env, &project_path);
    let fp = get_str(&mut env, &file_path);
    guarded_json(&mut env, || {
        let (status, snap) = current_engine()?.git.discard(&pp, &fp, untracked == JNI_TRUE, fast_proot == JNI_TRUE)?;
        Ok(json!({ "ok": true, "status": status, "snapshot_path": snap }).to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeGitCommit(
    mut env: JNIEnv, _class: JClass, project_path: JString, msg: JString, author_name: JString, author_email: JString, fast_proot: jboolean,
) -> jstring {
    let pp = get_str(&mut env, &project_path);
    let m = get_str(&mut env, &msg);
    let an = get_str(&mut env, &author_name);
    let ae = get_str(&mut env, &author_email);
    guarded_json(&mut env, || {
        let (status, out) = current_engine()?.git.commit(&pp, &m, &an, &ae, fast_proot == JNI_TRUE)?;
        Ok(json!({ "ok": true, "status": status, "output": out }).to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeGitPush(
    mut env: JNIEnv, _class: JClass, project_path: JString, token: JString, fast_proot: jboolean,
) -> jstring {
    let pp = get_str(&mut env, &project_path);
    let tk = get_str(&mut env, &token);
    guarded_json(&mut env, || {
        let out = current_engine()?.git.push(&pp, &tk, fast_proot == JNI_TRUE)?;
        Ok(json!({ "ok": true, "output": out }).to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeGitCreateBranch(
    mut env: JNIEnv, _class: JClass, project_path: JString, name: JString, fast_proot: jboolean,
) -> jstring {
    let pp = get_str(&mut env, &project_path);
    let nm = get_str(&mut env, &name);
    guarded_json(&mut env, || serde_json::to_string(&current_engine()?.git.create_branch(&pp, &nm, fast_proot == JNI_TRUE)?).map_err(|e| e.to_string()))
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeGitSwitchBranch(
    mut env: JNIEnv, _class: JClass, project_path: JString, name: JString, fast_proot: jboolean,
) -> jstring {
    let pp = get_str(&mut env, &project_path);
    let nm = get_str(&mut env, &name);
    guarded_json(&mut env, || serde_json::to_string(&current_engine()?.git.switch_branch(&pp, &nm, fast_proot == JNI_TRUE)?).map_err(|e| e.to_string()))
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeGitSetAuthor(
    mut env: JNIEnv, _class: JClass, project_path: JString, name: JString, email: JString, fast_proot: jboolean,
) -> jstring {
    let pp = get_str(&mut env, &project_path);
    let nm = get_str(&mut env, &name);
    let em = get_str(&mut env, &email);
    guarded_json(&mut env, || {
        current_engine()?.git.set_author(&pp, &nm, &em, fast_proot == JNI_TRUE)?;
        Ok(json!({ "ok": true }).to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeGitSetRemote(
    mut env: JNIEnv, _class: JClass, project_path: JString, url: JString, fast_proot: jboolean,
) -> jstring {
    let pp = get_str(&mut env, &project_path);
    let u = get_str(&mut env, &url);
    guarded_json(&mut env, || {
        current_engine()?.git.set_remote(&pp, &u, fast_proot == JNI_TRUE)?;
        Ok(json!({ "ok": true }).to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeProjectSearchText(
    mut env: JNIEnv, _class: JClass, project_path: JString, query: JString, max_results: jint,
) -> jstring {
    let pp = get_str(&mut env, &project_path);
    let q = get_str(&mut env, &query);
    guarded_json(&mut env, || {
        let hits = project_search_text(&pp, &q, max_results.clamp(1, 200) as usize);
        let arr: Vec<_> = hits.into_iter().map(|(f, l, s)| json!({ "file": f, "line": l, "snippet": s })).collect();
        serde_json::to_string(&arr).map_err(|e| e.to_string())
    })
}

// ---------------------------------------------------------------------------
// Phase 7: Search/Replace, Local History, Preview, Outline, Colors, Snippets,
// Resources, Dependencies, Modules & LSP
// ---------------------------------------------------------------------------

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeSearchReplacePreview(
    mut env: JNIEnv,
    _class: JClass,
    project_path: JString,
    query: JString,
    replacement: JString,
    use_regex: jboolean,
    ignore_case: jboolean,
    include_glob: JString,
    exclude_glob: JString,
    max_hits: jint,
) -> jstring {
    let pp = get_str(&mut env, &project_path);
    let q = get_str(&mut env, &query);
    let r = get_str(&mut env, &replacement);
    let inc = get_str(&mut env, &include_glob);
    let exc = get_str(&mut env, &exclude_glob);
    guarded_json(&mut env, || {
        let res = crate::search_history::project_search_replace_preview(
            &pp, &q, &r, use_regex == JNI_TRUE, ignore_case == JNI_TRUE, &inc, &exc, max_hits.clamp(1, 300) as usize,
        );
        serde_json::to_string(&res).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeSearchReplaceApply(
    mut env: JNIEnv,
    _class: JClass,
    project_path: JString,
    query: JString,
    replacement: JString,
    use_regex: jboolean,
    ignore_case: jboolean,
    include_glob: JString,
    exclude_glob: JString,
    selected_files_json: JString,
) -> jstring {
    let pp = get_str(&mut env, &project_path);
    let q = get_str(&mut env, &query);
    let r = get_str(&mut env, &replacement);
    let inc = get_str(&mut env, &include_glob);
    let exc = get_str(&mut env, &exclude_glob);
    let sel_raw = get_str(&mut env, &selected_files_json);
    guarded_json(&mut env, || {
        let selected: Vec<String> = serde_json::from_str(&sel_raw).unwrap_or_default();
        let res = crate::search_history::project_search_replace_apply(
            &pp, &q, &r, use_regex == JNI_TRUE, ignore_case == JNI_TRUE, &inc, &exc, &selected,
        );
        serde_json::to_string(&res).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeHistoryList(
    mut env: JNIEnv,
    _class: JClass,
    project_path: JString,
    rel_path_filter: JString,
) -> jstring {
    let pp = get_str(&mut env, &project_path);
    let filter = get_str(&mut env, &rel_path_filter);
    guarded_json(&mut env, || {
        let f_opt = if filter.trim().is_empty() { None } else { Some(filter.as_str()) };
        let list = crate::search_history::history_list(&pp, f_opt);
        serde_json::to_string(&list).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeHistoryDiff(
    mut env: JNIEnv,
    _class: JClass,
    project_path: JString,
    snapshot_id: JString,
) -> jstring {
    let pp = get_str(&mut env, &project_path);
    let id = get_str(&mut env, &snapshot_id);
    guarded_json(&mut env, || {
        let diff = crate::search_history::history_diff(&pp, &id)?;
        serde_json::to_string(&json!({ "ok": true, "diff": diff })).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeHistoryRestore(
    mut env: JNIEnv,
    _class: JClass,
    project_path: JString,
    snapshot_id: JString,
) -> jstring {
    let pp = get_str(&mut env, &project_path);
    let id = get_str(&mut env, &snapshot_id);
    guarded_json(&mut env, || {
        let res = crate::search_history::history_restore(&pp, &id)?;
        serde_json::to_string(&res).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativePreviewBuild(
    mut env: JNIEnv,
    _class: JClass,
    path: JString,
    content: JString,
) -> jstring {
    let p = get_str(&mut env, &path);
    let c = get_str(&mut env, &content);
    guarded_json(&mut env, || {
        let res = crate::preview_outline::build_preview(&p, &c);
        serde_json::to_string(&res).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeOutlineExtract(
    mut env: JNIEnv,
    _class: JClass,
    content: JString,
    language_id: JString,
) -> jstring {
    let c = get_str(&mut env, &content);
    let lang = get_str(&mut env, &language_id);
    guarded_json(&mut env, || {
        let res = crate::preview_outline::extract_outline(&c, &lang);
        serde_json::to_string(&res).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeColorsExtract(
    mut env: JNIEnv,
    _class: JClass,
    content: JString,
) -> jstring {
    let c = get_str(&mut env, &content);
    guarded_json(&mut env, || {
        let res = crate::preview_outline::extract_colors(&c);
        serde_json::to_string(&res).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeSnippetsBuiltin(
    mut env: JNIEnv,
    _class: JClass,
    language_id: JString,
) -> jstring {
    let lang = get_str(&mut env, &language_id);
    guarded_json(&mut env, || {
        let res = crate::preview_outline::builtin_snippets(&lang);
        serde_json::to_string(&res).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeResImportDrawable(
    mut env: JNIEnv,
    _class: JClass,
    project_path: JString,
    src_path: JString,
    target_name: JString,
) -> jstring {
    let pp = get_str(&mut env, &project_path);
    let src = get_str(&mut env, &src_path);
    let name = get_str(&mut env, &target_name);
    guarded_json(&mut env, || {
        let res = crate::project_tools::res_import_drawable(&pp, &src, &name);
        serde_json::to_string(&res).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeResFindUnused(
    mut env: JNIEnv,
    _class: JClass,
    project_path: JString,
) -> jstring {
    let pp = get_str(&mut env, &project_path);
    guarded_json(&mut env, || {
        let list = crate::project_tools::res_find_unused(&pp);
        serde_json::to_string(&list).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeResDeleteUnused(
    mut env: JNIEnv,
    _class: JClass,
    project_path: JString,
    items_json: JString,
) -> jstring {
    let pp = get_str(&mut env, &project_path);
    let raw = get_str(&mut env, &items_json);
    guarded_json(&mut env, || {
        let items: Vec<crate::project_tools::UnusedResource> =
            serde_json::from_str(&raw).map_err(|e| e.to_string())?;
        let deleted = crate::project_tools::res_delete_unused(&pp, &items)?;
        serde_json::to_string(&json!({ "ok": true, "deleted": deleted })).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeDepsList(
    mut env: JNIEnv,
    _class: JClass,
    project_path: JString,
) -> jstring {
    let pp = get_str(&mut env, &project_path);
    guarded_json(&mut env, || {
        let list = crate::project_tools::deps_list(&pp);
        serde_json::to_string(&list).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeDepsCheckUpdates(
    mut env: JNIEnv,
    _class: JClass,
    project_path: JString,
) -> jstring {
    let pp = get_str(&mut env, &project_path);
    guarded_json(&mut env, || {
        let list = crate::project_tools::deps_check_updates(&pp);
        serde_json::to_string(&list).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeDepsApplyUpdates(
    mut env: JNIEnv,
    _class: JClass,
    project_path: JString,
    updates_json: JString,
) -> jstring {
    let pp = get_str(&mut env, &project_path);
    let raw = get_str(&mut env, &updates_json);
    guarded_json(&mut env, || {
        let updates: Vec<crate::project_tools::DependencyUpdateReq> =
            serde_json::from_str(&raw).map_err(|e| e.to_string())?;
        let applied = crate::project_tools::deps_apply_updates(&pp, &updates)?;
        serde_json::to_string(&json!({ "ok": true, "applied": applied })).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeModuleCreate(
    mut env: JNIEnv,
    _class: JClass,
    request_json: JString,
) -> jstring {
    let raw = get_str(&mut env, &request_json);
    guarded_json(&mut env, || {
        let req: crate::project_tools::NewModuleRequest =
            serde_json::from_str(&raw).map_err(|e| e.to_string())?;
        let res = crate::project_tools::create_module(&req);
        serde_json::to_string(&res).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeLspStatus(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    guarded_json(&mut env, || {
        let eng = crate::current_engine()?;
        serde_json::to_string(&eng.lsp.status()).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeLspStart(
    mut env: JNIEnv,
    _class: JClass,
    project_path: JString,
    lang_id: JString,
    fast_proot: jboolean,
) -> jstring {
    let pp = get_str(&mut env, &project_path);
    let lang = get_str(&mut env, &lang_id);
    guarded_json(&mut env, || {
        let eng = crate::current_engine()?;
        let st = eng.lsp.start(&pp, &lang, fast_proot == JNI_TRUE)?;
        serde_json::to_string(&st).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeLspStop(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    guarded_json(&mut env, || {
        let eng = crate::current_engine()?;
        eng.lsp.stop();
        serde_json::to_string(&eng.lsp.status()).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeLspSyncDoc(
    mut env: JNIEnv,
    _class: JClass,
    file_path: JString,
    lang_id: JString,
    text: JString,
) -> jstring {
    let fp = get_str(&mut env, &file_path);
    let lang = get_str(&mut env, &lang_id);
    let t = get_str(&mut env, &text);
    guarded_json(&mut env, || {
        let eng = crate::current_engine()?;
        eng.lsp.sync_document(&fp, &lang, &t)?;
        serde_json::to_string(&eng.lsp.status()).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeLspCompletion(
    mut env: JNIEnv,
    _class: JClass,
    file_path: JString,
    line0: jint,
    col0: jint,
) -> jstring {
    let fp = get_str(&mut env, &file_path);
    guarded_json(&mut env, || {
        let eng = crate::current_engine()?;
        let items = eng.lsp.completion(&fp, line0.max(0) as usize, col0.max(0) as usize)?;
        serde_json::to_string(&items).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeLspRename(
    mut env: JNIEnv,
    _class: JClass,
    file_path: JString,
    line0: jint,
    col0: jint,
    new_name: JString,
) -> jstring {
    let fp = get_str(&mut env, &file_path);
    let nn = get_str(&mut env, &new_name);
    guarded_json(&mut env, || {
        let eng = crate::current_engine()?;
        let res = eng.lsp.rename(&fp, line0.max(0) as usize, col0.max(0) as usize, &nn);
        serde_json::to_string(&res).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeStorageSyncStatus(
    mut env: JNIEnv,
    _class: JClass,
    phone_dir: JString,
) -> jstring {
    let pd = get_str(&mut env, &phone_dir);
    guarded_json(&mut env, || {
        let eng = crate::current_engine()?;
        serde_json::to_string(&eng.sync.status(&pd)).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeStorageSyncSetFolder(
    mut env: JNIEnv,
    _class: JClass,
    phone_dir: JString,
) -> jstring {
    let pd = get_str(&mut env, &phone_dir);
    guarded_json(&mut env, || {
        let eng = crate::current_engine()?;
        let st = eng.sync.set_phone_folder(&pd)?;
        serde_json::to_string(&st).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeStorageSyncNow(
    mut env: JNIEnv,
    _class: JClass,
    phone_dir: JString,
    allow_mass_delete: jboolean,
) -> jstring {
    let pd = get_str(&mut env, &phone_dir);
    guarded_json(&mut env, || {
        let eng = crate::current_engine()?;
        let st = eng.sync.sync_now(&pd, allow_mass_delete == JNI_TRUE)?;
        serde_json::to_string(&st).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeStorageSyncConflictDetail(
    mut env: JNIEnv,
    _class: JClass,
    conflict_id: JString,
) -> jstring {
    let cid = get_str(&mut env, &conflict_id);
    guarded_json(&mut env, || {
        let eng = crate::current_engine()?;
        let detail = eng.sync.conflict_detail(&cid)?;
        serde_json::to_string(&detail).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeStorageSyncResolveConflict(
    mut env: JNIEnv,
    _class: JClass,
    conflict_id: JString,
    resolution: JString,
) -> jstring {
    let cid = get_str(&mut env, &conflict_id);
    let res_mode = get_str(&mut env, &resolution);
    guarded_json(&mut env, || {
        let eng = crate::current_engine()?;
        let st = eng.sync.resolve_conflict(&cid, &res_mode)?;
        serde_json::to_string(&st).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeStorageSyncResolveAll(
    mut env: JNIEnv,
    _class: JClass,
    resolution: JString,
) -> jstring {
    let res_mode = get_str(&mut env, &resolution);
    guarded_json(&mut env, || {
        let eng = crate::current_engine()?;
        let st = eng.sync.resolve_all_conflicts(&res_mode)?;
        serde_json::to_string(&st).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeStorageSyncRestorePendingDeletions(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    guarded_json(&mut env, || {
        let eng = crate::current_engine()?;
        let st = eng.sync.restore_pending_deletions()?;
        serde_json::to_string(&st).map_err(|e| e.to_string())
    })
}

// ---- Phase 9: AI Agent ----

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeAgentProviders(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    guarded_json(&mut env, || {
        serde_json::to_string(&crate::agent_store::provider_catalog()).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeAgentSettingsGet(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    guarded_json(&mut env, || {
        let eng = crate::current_engine()?;
        serde_json::to_string(&eng.agent.store.load_settings()).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeAgentSettingsSave(
    mut env: JNIEnv,
    _class: JClass,
    settings_json: JString,
) -> jstring {
    let raw = get_str(&mut env, &settings_json);
    guarded_json(&mut env, || {
        let eng = crate::current_engine()?;
        let parsed: crate::agent_store::AgentSettings =
            serde_json::from_str(&raw).map_err(|e| e.to_string())?;
        let saved = eng.agent.store.save_settings(parsed)?;
        serde_json::to_string(&saved).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeAgentPermissionRevoke(
    mut env: JNIEnv,
    _class: JClass,
    perm_id: JString,
) -> jstring {
    let pid = get_str(&mut env, &perm_id);
    guarded_json(&mut env, || {
        let eng = crate::current_engine()?;
        let saved = eng.agent.store.revoke_permission(&pid)?;
        serde_json::to_string(&saved).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeAgentTestConnection(
    mut env: JNIEnv,
    _class: JClass,
    settings_json: JString,
    api_key: JString,
) -> jstring {
    let raw = get_str(&mut env, &settings_json);
    let key = get_str(&mut env, &api_key);
    guarded_json(&mut env, || {
        let eng = crate::current_engine()?;
        let parsed: crate::agent_store::AgentSettings =
            serde_json::from_str(&raw).map_err(|e| e.to_string())?;
        let res = eng.agent.test_connection(&parsed.normalize(), &key);
        serde_json::to_string(&res).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeAgentSessionsList(
    mut env: JNIEnv,
    _class: JClass,
    project_id: JString,
    search: JString,
) -> jstring {
    let pid = get_str(&mut env, &project_id);
    let q = get_str(&mut env, &search);
    guarded_json(&mut env, || {
        let eng = crate::current_engine()?;
        serde_json::to_string(&eng.agent.store.list_sessions(&pid, &q)).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeAgentSessionCreate(
    mut env: JNIEnv,
    _class: JClass,
    project_id: JString,
    project_path: JString,
    mode: JString,
) -> jstring {
    let pid = get_str(&mut env, &project_id);
    let pp = get_str(&mut env, &project_path);
    let m = get_str(&mut env, &mode);
    guarded_json(&mut env, || {
        let eng = crate::current_engine()?;
        let s = eng.agent.store.create_session(&pid, &pp, &m)?;
        serde_json::to_string(&s).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeAgentSessionLoad(
    mut env: JNIEnv,
    _class: JClass,
    session_id: JString,
) -> jstring {
    let sid = get_str(&mut env, &session_id);
    guarded_json(&mut env, || {
        let eng = crate::current_engine()?;
        let s = eng.agent.store.load_session(&sid)?;
        serde_json::to_string(&s).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeAgentSessionRename(
    mut env: JNIEnv,
    _class: JClass,
    session_id: JString,
    title: JString,
) -> jstring {
    let sid = get_str(&mut env, &session_id);
    let t = get_str(&mut env, &title);
    guarded_json(&mut env, || {
        let eng = crate::current_engine()?;
        let s = eng.agent.store.rename_session(&sid, &t)?;
        serde_json::to_string(&s).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeAgentSessionTogglePin(
    mut env: JNIEnv,
    _class: JClass,
    session_id: JString,
) -> jstring {
    let sid = get_str(&mut env, &session_id);
    guarded_json(&mut env, || {
        let eng = crate::current_engine()?;
        let s = eng.agent.store.toggle_pin_session(&sid)?;
        serde_json::to_string(&s).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeAgentSessionDelete(
    mut env: JNIEnv,
    _class: JClass,
    session_id: JString,
) -> jstring {
    let sid = get_str(&mut env, &session_id);
    guarded_json(&mut env, || {
        let eng = crate::current_engine()?;
        eng.agent.store.delete_session(&sid)?;
        Ok(r#"{"ok":true}"#.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeAgentSessionSetMode(
    mut env: JNIEnv,
    _class: JClass,
    session_id: JString,
    mode: JString,
) -> jstring {
    let sid = get_str(&mut env, &session_id);
    let m = get_str(&mut env, &mode);
    guarded_json(&mut env, || {
        let eng = crate::current_engine()?;
        let s = eng.agent.store.set_session_mode(&sid, &m)?;
        serde_json::to_string(&s).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeAgentSessionCompact(
    mut env: JNIEnv,
    _class: JClass,
    session_id: JString,
) -> jstring {
    let sid = get_str(&mut env, &session_id);
    guarded_json(&mut env, || {
        let eng = crate::current_engine()?;
        let s = eng.agent.store.compact_session(&sid)?;
        serde_json::to_string(&s).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeAgentMessageDelete(
    mut env: JNIEnv,
    _class: JClass,
    session_id: JString,
    message_id: JString,
) -> jstring {
    let sid = get_str(&mut env, &session_id);
    let mid = get_str(&mut env, &message_id);
    guarded_json(&mut env, || {
        let eng = crate::current_engine()?;
        let s = eng.agent.store.delete_message(&sid, &mid)?;
        serde_json::to_string(&s).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeAgentMessageEdit(
    mut env: JNIEnv,
    _class: JClass,
    session_id: JString,
    message_id: JString,
    new_text: JString,
) -> jstring {
    let sid = get_str(&mut env, &session_id);
    let mid = get_str(&mut env, &message_id);
    let nt = get_str(&mut env, &new_text);
    guarded_json(&mut env, || {
        let eng = crate::current_engine()?;
        let s = eng.agent.store.edit_message(&sid, &mid, &nt)?;
        serde_json::to_string(&s).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeAgentSnapshot(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    guarded_json(&mut env, || {
        let eng = crate::current_engine()?;
        serde_json::to_string(&eng.agent.snapshot()).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeAgentSend(
    mut env: JNIEnv,
    _class: JClass,
    session_id: JString,
    project_path: JString,
    text: JString,
    attachments_json: JString,
    api_key: JString,
    fast_proot: jboolean,
) -> jstring {
    let sid = get_str(&mut env, &session_id);
    let pp = get_str(&mut env, &project_path);
    let tx = get_str(&mut env, &text);
    let att_raw = get_str(&mut env, &attachments_json);
    let key = get_str(&mut env, &api_key);
    guarded_json(&mut env, || {
        let eng = crate::current_engine()?;
        let atts: Vec<String> = serde_json::from_str(&att_raw).unwrap_or_default();
        let snap = eng.agent.start_send(sid, pp, tx, atts, key, fast_proot == JNI_TRUE)?;
        serde_json::to_string(&snap).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeAgentStop(
    _env: JNIEnv,
    _class: JClass,
) {
    if let Ok(eng) = crate::current_engine() {
        eng.agent.stop();
    }
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeAgentAnswerPermission(
    mut env: JNIEnv,
    _class: JClass,
    decision: JString,
) -> jstring {
    let dec = get_str(&mut env, &decision);
    guarded_json(&mut env, || {
        let eng = crate::current_engine()?;
        let snap = eng.agent.answer_permission(&dec)?;
        serde_json::to_string(&snap).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeAgentRespondPlan(
    mut env: JNIEnv,
    _class: JClass,
    session_id: JString,
    project_path: JString,
    approved: jboolean,
    feedback: JString,
    api_key: JString,
    fast_proot: jboolean,
) -> jstring {
    let sid = get_str(&mut env, &session_id);
    let pp = get_str(&mut env, &project_path);
    let fb = get_str(&mut env, &feedback);
    let key = get_str(&mut env, &api_key);
    guarded_json(&mut env, || {
        let eng = crate::current_engine()?;
        let snap = eng.agent.respond_plan(sid, pp, approved == JNI_TRUE, fb, key, fast_proot == JNI_TRUE)?;
        serde_json::to_string(&snap).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeAgentChangesList(
    mut env: JNIEnv,
    _class: JClass,
    project_path: JString,
) -> jstring {
    let pp = get_str(&mut env, &project_path);
    guarded_json(&mut env, || {
        serde_json::to_string(&crate::agent_store::load_change_ledger(&pp)).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeAgentChangesAction(
    mut env: JNIEnv,
    _class: JClass,
    project_path: JString,
    change_id: JString,
    action: JString,
    hunk_index: jint,
) -> jstring {
    let pp = get_str(&mut env, &project_path);
    let cid = get_str(&mut env, &change_id);
    let act = get_str(&mut env, &action);
    guarded_json(&mut env, || {
        let hi = if hunk_index >= 0 { Some(hunk_index as usize) } else { None };
        let res = crate::agent_store::apply_change_action(&pp, &cid, &act, hi)?;
        serde_json::to_string(&res).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeAgentChangesActionAll(
    mut env: JNIEnv,
    _class: JClass,
    project_path: JString,
    action: JString,
) -> jstring {
    let pp = get_str(&mut env, &project_path);
    let act = get_str(&mut env, &action);
    guarded_json(&mut env, || {
        let res = crate::agent_store::apply_all_changes_action(&pp, &act)?;
        serde_json::to_string(&res).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeAgentInstructionsGet(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    guarded_json(&mut env, || {
        let eng = crate::current_engine()?;
        Ok(serde_json::json!({"ok": true, "text": eng.agent.store.get_instructions()}).to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeAgentInstructionsSet(
    mut env: JNIEnv,
    _class: JClass,
    text: JString,
) -> jstring {
    let t = get_str(&mut env, &text);
    guarded_json(&mut env, || {
        let eng = crate::current_engine()?;
        eng.agent.store.set_instructions(&t)?;
        Ok(r#"{"ok":true}"#.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeAgentMemoryList(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    guarded_json(&mut env, || {
        let eng = crate::current_engine()?;
        serde_json::to_string(&eng.agent.store.list_memory()).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeAgentMemorySave(
    mut env: JNIEnv,
    _class: JClass,
    id: JString,
    title: JString,
    content: JString,
) -> jstring {
    let id_s = get_str(&mut env, &id);
    let t = get_str(&mut env, &title);
    let c = get_str(&mut env, &content);
    guarded_json(&mut env, || {
        let eng = crate::current_engine()?;
        let opt = if id_s.trim().is_empty() { None } else { Some(id_s.as_str()) };
        let m = eng.agent.store.save_memory(opt, &t, &c)?;
        serde_json::to_string(&m).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeAgentMemoryDelete(
    mut env: JNIEnv,
    _class: JClass,
    id: JString,
) -> jstring {
    let id_s = get_str(&mut env, &id);
    guarded_json(&mut env, || {
        let eng = crate::current_engine()?;
        eng.agent.store.delete_memory(&id_s)?;
        Ok(r#"{"ok":true}"#.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeAgentSkillsList(
    mut env: JNIEnv,
    _class: JClass,
    project_path: JString,
) -> jstring {
    let pp = get_str(&mut env, &project_path);
    guarded_json(&mut env, || {
        let eng = crate::current_engine()?;
        let opt = if pp.trim().is_empty() { None } else { Some(pp.as_str()) };
        serde_json::to_string(&eng.agent.store.list_skills(opt)).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeAgentSkillSave(
    mut env: JNIEnv,
    _class: JClass,
    name: JString,
    desc: JString,
    content: JString,
    project_path: JString,
) -> jstring {
    let n = get_str(&mut env, &name);
    let d = get_str(&mut env, &desc);
    let c = get_str(&mut env, &content);
    let pp = get_str(&mut env, &project_path);
    guarded_json(&mut env, || {
        let eng = crate::current_engine()?;
        let opt = if pp.trim().is_empty() { None } else { Some(pp.as_str()) };
        let sk = eng.agent.store.save_skill(&n, &d, &c, opt)?;
        serde_json::to_string(&sk).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeAgentSkillDelete(
    mut env: JNIEnv,
    _class: JClass,
    name: JString,
    scope: JString,
    project_path: JString,
) -> jstring {
    let n = get_str(&mut env, &name);
    let sc = get_str(&mut env, &scope);
    let pp = get_str(&mut env, &project_path);
    guarded_json(&mut env, || {
        let eng = crate::current_engine()?;
        let opt = if pp.trim().is_empty() { None } else { Some(pp.as_str()) };
        eng.agent.store.delete_skill(&n, &sc, opt)?;
        Ok(r#"{"ok":true}"#.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeAgentSkillPreviewZip(
    mut env: JNIEnv,
    _class: JClass,
    zip_path: JString,
) -> jstring {
    let zp = get_str(&mut env, &zip_path);
    guarded_json(&mut env, || {
        let eng = crate::current_engine()?;
        serde_json::to_string(&eng.agent.store.preview_skill_zip(&zp)).map_err(|e| e.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sora_ide_NativeCore_nativeAgentSkillInstallZip(
    mut env: JNIEnv,
    _class: JClass,
    zip_path: JString,
    project_path: JString,
) -> jstring {
    let zp = get_str(&mut env, &zip_path);
    let pp = get_str(&mut env, &project_path);
    guarded_json(&mut env, || {
        let eng = crate::current_engine()?;
        let opt = if pp.trim().is_empty() { None } else { Some(pp.as_str()) };
        let sk = eng.agent.store.install_skill_zip(&zp, opt)?;
        serde_json::to_string(&sk).map_err(|e| e.to_string())
    })
}
