use crate::linux::LinuxEngine;
use crate::search_history::record_history_snapshot;
use serde::{Deserialize, Serialize};
use serde_json::{json, Value};
use std::collections::HashMap;
use std::fs;
use std::io::{BufRead, BufReader, Write};
use std::path::Path;
use std::process::{Child, ChildStdin, Command, Stdio};
use std::sync::{Arc, Mutex};
use std::thread;

const GUEST_PROJECT_DIR: &str = "/root/project";

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct LspDiagnostic {
    pub file: String,
    pub line: usize, // 1-based
    pub col: usize,  // 1-based
    pub severity: String, // "error" | "warn" | "info"
    pub message: String,
    pub source: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct LspCompletionItem {
    pub label: String,
    pub detail: String,
    pub insert_text: String,
    pub kind: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct LspRenameResult {
    pub ok: bool,
    pub files_modified: usize,
    pub edits_applied: usize,
    pub error: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct LspStatus {
    pub running: bool,
    pub language_id: String,
    pub server_name: String,
    pub project_path: String,
    pub message: String,
    pub diagnostics: Vec<LspDiagnostic>,
}

struct LspSession {
    child: Child,
    stdin: ChildStdin,
    project_path: String,
    lang_id: String,
    server_name: String,
    next_id: i64,
    doc_versions: HashMap<String, i32>,
    pending: Arc<Mutex<HashMap<i64, std::sync::mpsc::Sender<Value>>>>,
    diagnostics: Arc<Mutex<HashMap<String, Vec<LspDiagnostic>>>>,
}

pub struct LspManager {
    linux: Arc<LinuxEngine>,
    session: Mutex<Option<LspSession>>,
}

impl LspManager {
    pub fn new(linux: Arc<LinuxEngine>) -> Self {
        Self {
            linux,
            session: Mutex::new(None),
        }
    }

    pub fn status(&self) -> LspStatus {
        let guard = self.session.lock().unwrap_or_else(|e| e.into_inner());
        match guard.as_ref() {
            Some(s) => {
                let all_diags = s
                    .diagnostics
                    .lock()
                    .unwrap_or_else(|e| e.into_inner())
                    .values()
                    .flatten()
                    .cloned()
                    .collect();
                LspStatus {
                    running: true,
                    language_id: s.lang_id.clone(),
                    server_name: s.server_name.clone(),
                    project_path: s.project_path.clone(),
                    message: format!("{} connected", s.server_name),
                    diagnostics: all_diags,
                }
            }
            None => LspStatus {
                running: false,
                language_id: String::new(),
                server_name: String::new(),
                project_path: String::new(),
                message: "Language server stopped (off by default).".into(),
                diagnostics: Vec::new(),
            },
        }
    }

    pub fn start(&self, project_path: &str, lang_id: &str, fast_proot: bool) -> Result<LspStatus, String> {
        let server_cmd = match lang_id {
            "kotlin" => ("kotlin-language-server", "source /etc/profile.d/sora-toolchain.sh 2>/dev/null || true; exec kotlin-language-server"),
            "java" => ("jdtls", "source /etc/profile.d/sora-toolchain.sh 2>/dev/null || true; exec jdtls"),
            "cpp" => ("clangd", "source /etc/profile.d/sora-toolchain.sh 2>/dev/null || true; exec clangd --log=error"),
            _ => return Err(format!("No language server configured for '{}'.", lang_id)),
        };

        self.stop();

        let binds = vec![(project_path.to_string(), GUEST_PROJECT_DIR.to_string())];
        let launch = self
            .linux
            .build_exec_spec(&binds, GUEST_PROJECT_DIR, &["/bin/bash", "-c", server_cmd.1], fast_proot)
            .map_err(|e| format!("{} unavailable ({}). Install it in Toolchain settings first.", server_cmd.0, e))?;

        let mut child = Command::new(&launch.executable)
            .args(&launch.args)
            .envs(launch.env)
            .stdin(Stdio::piped())
            .stdout(Stdio::piped())
            .stderr(Stdio::null())
            .spawn()
            .map_err(|e| format!("Failed to start {}: {}", server_cmd.0, e))?;

        let stdin = child.stdin.take().ok_or_else(|| "Missing LSP stdin".to_string())?;
        let stdout = child.stdout.take().ok_or_else(|| "Missing LSP stdout".to_string())?;

        let pending: Arc<Mutex<HashMap<i64, std::sync::mpsc::Sender<Value>>>> = Arc::new(Mutex::new(HashMap::new()));
        let diagnostics: Arc<Mutex<HashMap<String, Vec<LspDiagnostic>>>> = Arc::new(Mutex::new(HashMap::new()));
        let pending_bg = pending.clone();
        let diags_bg = diagnostics.clone();
        let host_root = project_path.to_string();
        let server_label = server_cmd.0.to_string();

        thread::spawn(move || {
            let mut reader = BufReader::new(stdout);
            while let Some(msg) = read_lsp_frame(&mut reader) {
                if let Some(id) = msg.get("id").and_then(|v| v.as_i64()) {
                    if let Some(tx) = pending_bg.lock().unwrap_or_else(|e| e.into_inner()).remove(&id) {
                        let _ = tx.send(msg);
                    }
                    continue;
                }
                if msg.get("method").and_then(|m| m.as_str()) == Some("textDocument/publishDiagnostics") {
                    if let Some(params) = msg.get("params") {
                        let uri = params.get("uri").and_then(|u| u.as_str()).unwrap_or("");
                        let host_path = guest_uri_to_host(uri, &host_root);
                        let list = parse_publish_diagnostics(params, &host_path, &server_label);
                        diags_bg.lock().unwrap_or_else(|e| e.into_inner()).insert(host_path, list);
                    }
                }
            }
        });

        let mut sess = LspSession {
            child,
            stdin,
            project_path: project_path.to_string(),
            lang_id: lang_id.to_string(),
            server_name: server_cmd.0.to_string(),
            next_id: 1,
            doc_versions: HashMap::new(),
            pending,
            diagnostics,
        };

        let init_params = json!({
            "processId": null,
            "rootUri": format!("file://{}", GUEST_PROJECT_DIR),
            "capabilities": {
                "textDocument": {
                    "completion": { "completionItem": { "snippetSupport": false } },
                    "rename": { "prepareSupport": false }
                }
            }
        });
        let _ = send_request(&mut sess, "initialize", init_params);
        let _ = send_notification(&mut sess, "initialized", json!({}));

        *self.session.lock().unwrap_or_else(|e| e.into_inner()) = Some(sess);
        Ok(self.status())
    }

    pub fn stop(&self) {
        if let Some(mut sess) = self.session.lock().unwrap_or_else(|e| e.into_inner()).take() {
            let _ = send_notification(&mut sess, "shutdown", json!(null));
            let _ = send_notification(&mut sess, "exit", json!(null));
            let _ = sess.child.kill();
            let _ = sess.child.wait();
        }
    }

    pub fn sync_document(&self, file_path: &str, lang_id: &str, text: &str) -> Result<(), String> {
        let mut guard = self.session.lock().unwrap_or_else(|e| e.into_inner());
        let Some(sess) = guard.as_mut() else {
            return Err("LSP not running".into());
        };
        let uri = host_path_to_guest_uri(file_path, &sess.project_path);
        if let Some(ver) = sess.doc_versions.get_mut(&uri) {
            *ver += 1;
            let v = *ver;
            send_notification(
                sess,
                "textDocument/didChange",
                json!({
                    "textDocument": { "uri": uri, "version": v },
                    "contentChanges": [{ "text": text }]
                }),
            )
        } else {
            sess.doc_versions.insert(uri.clone(), 1);
            send_notification(
                sess,
                "textDocument/didOpen",
                json!({
                    "textDocument": {
                        "uri": uri,
                        "languageId": lang_id,
                        "version": 1,
                        "text": text
                    }
                }),
            )
        }
    }

    pub fn completion(&self, file_path: &str, line0: usize, col0: usize) -> Result<Vec<LspCompletionItem>, String> {
        let mut guard = self.session.lock().unwrap_or_else(|e| e.into_inner());
        let Some(sess) = guard.as_mut() else {
            return Err("LSP not running".into());
        };
        let uri = host_path_to_guest_uri(file_path, &sess.project_path);
        let resp = send_request(
            sess,
            "textDocument/completion",
            json!({
                "textDocument": { "uri": uri },
                "position": { "line": line0, "character": col0 }
            }),
        )?;
        Ok(parse_completions(&resp))
    }

    pub fn rename(&self, file_path: &str, line0: usize, col0: usize, new_name: &str) -> LspRenameResult {
        let mut guard = self.session.lock().unwrap_or_else(|e| e.into_inner());
        let Some(sess) = guard.as_mut() else {
            return LspRenameResult { ok: false, files_modified: 0, edits_applied: 0, error: Some("LSP not running".into()) };
        };
        let uri = host_path_to_guest_uri(file_path, &sess.project_path);
        let resp = match send_request(
            sess,
            "textDocument/rename",
            json!({
                "textDocument": { "uri": uri },
                "position": { "line": line0, "character": col0 },
                "newName": new_name
            }),
        ) {
            Ok(v) => v,
            Err(e) => return LspRenameResult { ok: false, files_modified: 0, edits_applied: 0, error: Some(e) },
        };
        apply_workspace_edit(&resp, &sess.project_path)
    }
}

pub fn host_path_to_guest_uri(host_path: &str, project_root: &str) -> String {
    let rel = Path::new(host_path)
        .strip_prefix(project_root)
        .map(|r| r.to_string_lossy().replace('\\', "/"))
        .unwrap_or_else(|_| host_path.to_string());
    format!("file://{}/{}", GUEST_PROJECT_DIR, rel.trim_start_matches('/'))
}

pub fn guest_uri_to_host(uri: &str, project_root: &str) -> String {
    let path = uri.strip_prefix("file://").unwrap_or(uri);
    if let Some(rel) = path.strip_prefix(GUEST_PROJECT_DIR) {
        return Path::new(project_root).join(rel.trim_start_matches('/')).display().to_string();
    }
    path.to_string()
}

pub fn encode_lsp_frame(payload: &Value) -> Vec<u8> {
    let body = serde_json::to_vec(payload).unwrap_or_default();
    let header = format!("Content-Length: {}\r\n\r\n", body.len());
    let mut buf = header.into_bytes();
    buf.extend_from_slice(&body);
    buf
}

pub fn read_lsp_frame<R: BufRead>(reader: &mut R) -> Option<Value> {
    let mut content_len = None::<usize>;
    let mut line = String::new();
    loop {
        line.clear();
        let n = reader.read_line(&mut line).ok()?;
        if n == 0 {
            return None;
        }
        let t = line.trim();
        if t.is_empty() {
            break;
        }
        if let Some(val) = t.to_ascii_lowercase().strip_prefix("content-length:") {
            content_len = val.trim().parse().ok();
        }
    }
    let len = content_len?;
    if len > 8 * 1024 * 1024 {
        return None;
    }
    let mut buf = vec![0u8; len];
    reader.read_exact(&mut buf).ok()?;
    serde_json::from_slice(&buf).ok()
}

fn send_notification(sess: &mut LspSession, method: &str, params: Value) -> Result<(), String> {
    let frame = encode_lsp_frame(&json!({ "jsonrpc": "2.0", "method": method, "params": params }));
    sess.stdin.write_all(&frame).map_err(|e| e.to_string())?;
    sess.stdin.flush().map_err(|e| e.to_string())
}

fn send_request(sess: &mut LspSession, method: &str, params: Value) -> Result<Value, String> {
    let id = sess.next_id;
    sess.next_id += 1;
    let (tx, rx) = std::sync::mpsc::channel();
    sess.pending.lock().unwrap_or_else(|e| e.into_inner()).insert(id, tx);
    let frame = encode_lsp_frame(&json!({ "jsonrpc": "2.0", "id": id, "method": method, "params": params }));
    sess.stdin.write_all(&frame).map_err(|e| e.to_string())?;
    sess.stdin.flush().map_err(|e| e.to_string())?;
    rx.recv_timeout(std::time::Duration::from_secs(6))
        .map_err(|_| format!("LSP '{}' timed out.", method))
}

pub fn parse_publish_diagnostics(params: &Value, host_path: &str, source: &str) -> Vec<LspDiagnostic> {
    let Some(arr) = params.get("diagnostics").and_then(|d| d.as_array()) else {
        return Vec::new();
    };
    arr.iter()
        .take(100)
        .map(|d| {
            let start = d.get("range").and_then(|r| r.get("start"));
            let line = start.and_then(|s| s.get("line")).and_then(|v| v.as_u64()).unwrap_or(0) as usize + 1;
            let col = start.and_then(|s| s.get("character")).and_then(|v| v.as_u64()).unwrap_or(0) as usize + 1;
            let sev = match d.get("severity").and_then(|v| v.as_u64()).unwrap_or(1) {
                1 => "error",
                2 => "warn",
                _ => "info",
            };
            LspDiagnostic {
                file: host_path.to_string(),
                line,
                col,
                severity: sev.into(),
                message: d.get("message").and_then(|m| m.as_str()).unwrap_or("").into(),
                source: source.into(),
            }
        })
        .collect()
}

pub fn parse_completions(resp: &Value) -> Vec<LspCompletionItem> {
    let result = resp.get("result").unwrap_or(&Value::Null);
    let arr = if let Some(a) = result.as_array() {
        a
    } else if let Some(a) = result.get("items").and_then(|i| i.as_array()) {
        a
    } else {
        return Vec::new();
    };
    arr.iter()
        .take(40)
        .map(|it| {
            let label = it.get("label").and_then(|v| v.as_str()).unwrap_or("").to_string();
            let insert_text = it.get("insertText").and_then(|v| v.as_str()).unwrap_or(&label).to_string();
            let detail = it.get("detail").and_then(|v| v.as_str()).unwrap_or("").to_string();
            let kind = match it.get("kind").and_then(|v| v.as_u64()).unwrap_or(1) {
                2 | 3 => "fn",
                5 | 6 => "field",
                7 | 8 => "class",
                9 => "module",
                14 => "keyword",
                _ => "text",
            };
            LspCompletionItem { label, detail, insert_text, kind: kind.into() }
        })
        .collect()
}

fn apply_workspace_edit(resp: &Value, project_root: &str) -> LspRenameResult {
    let Some(changes) = resp.get("result").and_then(|r| r.get("changes")).and_then(|c| c.as_object()) else {
        return LspRenameResult { ok: false, files_modified: 0, edits_applied: 0, error: Some("No rename edits returned.".into()) };
    };
    let mut files_modified = 0usize;
    let mut edits_applied = 0usize;
    for (uri, edits_val) in changes {
        let host_path = guest_uri_to_host(uri, project_root);
        let p = Path::new(&host_path);
        if !p.is_file() { continue; }
        let Ok(rel) = p.strip_prefix(project_root) else { continue };
        let _ = record_history_snapshot(project_root, &rel.to_string_lossy().replace('\\', "/"), "before_replace");
        let Ok(text) = fs::read_to_string(p) else { continue };
        let mut lines: Vec<String> = text.lines().map(String::from).collect();
        let Some(edits) = edits_val.as_array() else { continue };
        let mut sorted: Vec<&Value> = edits.iter().collect();
        sorted.sort_by(|a, b| {
            let al = a.pointer("/range/start/line").and_then(|v| v.as_u64()).unwrap_or(0);
            let bl = b.pointer("/range/start/line").and_then(|v| v.as_u64()).unwrap_or(0);
            let ac = a.pointer("/range/start/character").and_then(|v| v.as_u64()).unwrap_or(0);
            let bc = b.pointer("/range/start/character").and_then(|v| v.as_u64()).unwrap_or(0);
            bl.cmp(&al).then(bc.cmp(&ac))
        });
        for ed in sorted {
            let sl = ed.pointer("/range/start/line").and_then(|v| v.as_u64()).unwrap_or(0) as usize;
            let sc = ed.pointer("/range/start/character").and_then(|v| v.as_u64()).unwrap_or(0) as usize;
            let el = ed.pointer("/range/end/line").and_then(|v| v.as_u64()).unwrap_or(0) as usize;
            let ec = ed.pointer("/range/end/character").and_then(|v| v.as_u64()).unwrap_or(0) as usize;
            let nt = ed.get("newText").and_then(|v| v.as_str()).unwrap_or("");
            if sl == el && sl < lines.len() {
                let mut cs: Vec<char> = lines[sl].chars().collect();
                let a = sc.min(cs.len());
                let b = ec.min(cs.len()).max(a);
                cs.splice(a..b, nt.chars());
                lines[sl] = cs.into_iter().collect();
                edits_applied += 1;
            }
        }
        let trailing = if text.ends_with('\n') { "\n" } else { "" };
        if fs::write(p, format!("{}{}", lines.join("\n"), trailing)).is_ok() {
            files_modified += 1;
        }
    }
    LspRenameResult { ok: true, files_modified, edits_applied, error: None }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn frames_jsonrpc_and_maps_uris() {
        let msg = json!({"jsonrpc":"2.0","id":1,"method":"initialize"});
        let framed = encode_lsp_frame(&msg);
        let mut cursor = std::io::Cursor::new(framed);
        let decoded = read_lsp_frame(&mut cursor).unwrap();
        assert_eq!(decoded["method"], "initialize");

        assert_eq!(
            host_path_to_guest_uri("/data/proj/app/Main.kt", "/data/proj"),
            "file:///root/project/app/Main.kt"
        );
        assert_eq!(
            guest_uri_to_host("file:///root/project/app/Main.kt", "/data/proj"),
            "/data/proj/app/Main.kt"
        );

        let diags = parse_publish_diagnostics(
            &json!({"diagnostics":[{"range":{"start":{"line":4,"character":2}},"severity":1,"message":"Unresolved reference"}]}),
            "/data/proj/app/Main.kt",
            "kotlin-language-server",
        );
        assert_eq!(diags.len(), 1);
        assert_eq!(diags[0].line, 5);
        assert_eq!(diags[0].severity, "error");

        let comps = parse_completions(&json!({"result":{"items":[{"label":"println","kind":3,"detail":"Unit"}]}}));
        assert_eq!(comps[0].label, "println");
        assert_eq!(comps[0].kind, "fn");
    }
}
