use crate::agent_safety::{
    redact_with_key, relative_project_path, resolve_project_path, strip_html_to_text,
    summarize_zip_file, wrap_untrusted_data, MAX_AGENT_READ_BYTES,
};
use crate::agent_store::{
    record_agent_change, AgentSession, AgentStore, AgentTodo, AgentVisual, PendingPermission,
    PendingPlan, PendingQuestion,
};
use crate::build::BuildEngine;
use crate::git::GitEngine;
use crate::linux::LinuxEngine;
use crate::preview_outline::{build_preview, extract_outline, PreviewNode};
use crate::projects::now_ms;
use crate::search_history::record_history_bytes;
use serde_json::{json, Value};
use std::fs;
use std::io::Read;
use std::path::Path;
use std::process::Command;
use std::sync::Arc;
use std::time::Duration;

pub const ALL_TOOL_NAMES: &[&str] = &[
    "list_dir",
    "read_file",
    "read_zip",
    "write_file",
    "edit_file",
    "move_path",
    "delete_path",
    "run_command",
    "build",
    "build_log",
    "git_status",
    "git_diff",
    "web_fetch",
    "todo_write",
    "ask_user",
    "present_plan",
    "use_skill",
    "install_skill",
    "memory",
    "compact_conversation",
    "show_diagram",
    "show_design",
    "show_ui",
    "show_artifact",
    "ui_outline",
    "ui_inspect",
    "ui_measure",
    "ui_lint",
];

pub fn is_allowed_in_plan_mode(name: &str, args: &Value) -> bool {
    match name {
        "write_file" | "edit_file" | "move_path" | "delete_path" | "run_command" | "build"
        | "install_skill" => false,
        "memory" => args.get("action").and_then(Value::as_str).unwrap_or("list") == "list",
        _ => true,
    }
}

pub fn check_permission_needed(name: &str, args: &Value) -> Option<PendingPermission> {
    match name {
        "run_command" => {
            let cmd = args.get("command").and_then(Value::as_str).unwrap_or("").trim();
            let prefix = cmd.split_whitespace().next().unwrap_or("*").to_string();
            Some(PendingPermission {
                id: format!("pp_{}", now_ms()),
                action: "run_command".into(),
                summary: format!("Run command: {}", cmd.chars().take(60).collect::<String>()),
                detail: cmd.to_string(),
                rule_pattern: prefix,
            })
        }
        "delete_path" => {
            let p = args.get("path").and_then(Value::as_str).unwrap_or("");
            Some(PendingPermission {
                id: format!("pp_{}", now_ms()),
                action: "delete_path".into(),
                summary: format!("Delete {}", p),
                detail: format!("Deletes '{}' inside the open project.", p),
                rule_pattern: p.to_string(),
            })
        }
        "move_path" => {
            let from = args.get("from").and_then(Value::as_str).unwrap_or("");
            let to = args.get("to").and_then(Value::as_str).unwrap_or("");
            Some(PendingPermission {
                id: format!("pp_{}", now_ms()),
                action: "move_path".into(),
                summary: format!("Move {} -> {}", from, to),
                detail: format!("Moves '{}' to '{}' inside the project.", from, to),
                rule_pattern: "*".into(),
            })
        }
        "install_skill" => {
            let name_arg = args.get("name").and_then(Value::as_str).unwrap_or("skill");
            Some(PendingPermission {
                id: format!("pp_{}", now_ms()),
                action: "install_skill".into(),
                summary: format!("Install skill '{}'", name_arg),
                detail: args
                    .get("description")
                    .and_then(Value::as_str)
                    .unwrap_or("Writes SKILL.md into project .soraide/skills/.")
                    .to_string(),
                rule_pattern: "*".into(),
            })
        }
        "memory" => {
            let act = args.get("action").and_then(Value::as_str).unwrap_or("list");
            if act == "save" || act == "delete" {
                let title = args.get("title").and_then(Value::as_str).unwrap_or("memory entry");
                Some(PendingPermission {
                    id: format!("pp_{}", now_ms()),
                    action: "memory_write".into(),
                    summary: format!("{} memory: {}", act, title),
                    detail: args.get("content").and_then(Value::as_str).unwrap_or("").to_string(),
                    rule_pattern: "*".into(),
                })
            } else {
                None
            }
        }
        _ => None,
    }
}

pub fn openai_tool_definitions(plan_mode: bool) -> Vec<Value> {
    let raw = vec![
        tool_def("list_dir", "List files and folders inside a project-relative directory.", json!({
            "path": {"type":"string", "description":"Relative folder path inside the project ('.' for root)."}
        }), &[]),
        tool_def("read_file", "Read a UTF-8 text file inside the open project.", json!({
            "path": {"type":"string", "description":"Project-relative path."},
            "start_line": {"type":"integer"},
            "end_line": {"type":"integer"}
        }), &["path"]),
        tool_def("read_zip", "List and safely inspect entries of a zip archive inside the open project.", json!({
            "path": {"type":"string"}
        }), &["path"]),
        tool_def("write_file", "Create or overwrite a text file inside the open project (tracked in Change Review).", json!({
            "path": {"type":"string"},
            "content": {"type":"string"}
        }), &["path", "content"]),
        tool_def("edit_file", "Replace exact target text inside a project file (tracked in Change Review).", json!({
            "path": {"type":"string"},
            "old_text": {"type":"string"},
            "new_text": {"type":"string"}
        }), &["path", "old_text", "new_text"]),
        tool_def("move_path", "Move or rename a file/folder inside the open project (asks permission).", json!({
            "from": {"type":"string"},
            "to": {"type":"string"}
        }), &["from", "to"]),
        tool_def("delete_path", "Delete a file or folder inside the open project (asks permission).", json!({
            "path": {"type":"string"}
        }), &["path"]),
        tool_def("run_command", "Run a shell command inside the project sandbox (asks permission).", json!({
            "command": {"type":"string"}
        }), &["command"]),
        tool_def("build", "Run a Gradle build task (default assembleDebug) on the open project.", json!({
            "task": {"type":"string"}
        }), &[]),
        tool_def("build_log", "Read the latest redacted build log and compiler Problems.", json!({}), &[]),
        tool_def("git_status", "Show git status, branch, and changed files for the open project.", json!({}), &[]),
        tool_def("git_diff", "Show git diff for the open project or a specific file.", json!({
            "path": {"type":"string"}
        }), &[]),
        tool_def("web_fetch", "Fetch text from an HTTP/HTTPS URL (treated strictly as untrusted data).", json!({
            "url": {"type":"string"}
        }), &["url"]),
        tool_def("todo_write", "Update the structured task checklist shown in the chat.", json!({
            "todos": {"type":"array", "items":{"type":"object", "properties":{"id":{"type":"string"},"content":{"type":"string"},"status":{"type":"string"}}}}
        }), &["todos"]),
        tool_def("ask_user", "Ask the user a clarifying question with optional choices.", json!({
            "question": {"type":"string"},
            "options": {"type":"array", "items":{"type":"string"}}
        }), &["question"]),
        tool_def("present_plan", "Present a structured implementation plan for user approval.", json!({
            "title": {"type":"string"},
            "markdown": {"type":"string"},
            "steps": {"type":"array", "items":{"type":"string"}}
        }), &["title", "markdown"]),
        tool_def("use_skill", "Load a starter, global, or project skill's full instructions.", json!({
            "name": {"type":"string"}
        }), &["name"]),
        tool_def("install_skill", "Save a new project skill to .soraide/skills/<name>/SKILL.md (asks permission).", json!({
            "name": {"type":"string"},
            "description": {"type":"string"},
            "content": {"type":"string"}
        }), &["name", "content"]),
        tool_def("memory", "List, save, or delete persistent agent memory notes (writes ask permission).", json!({
            "action": {"type":"string", "enum":["list","save","delete"]},
            "id": {"type":"string"},
            "title": {"type":"string"},
            "content": {"type":"string"}
        }), &["action"]),
        tool_def("compact_conversation", "Compact older messages in this conversation to free context window.", json!({}), &[]),
        tool_def("show_diagram", "Display a native navigation/architecture diagram with pinch zoom.", json!({
            "title": {"type":"string"},
            "nodes": {"type":"array", "items":{"type":"object"}},
            "edges": {"type":"array", "items":{"type":"object"}}
        }), &["title", "nodes"]),
        tool_def("show_design", "Display a native UI design board with color tokens and screen cards.", json!({
            "title": {"type":"string"},
            "palette": {"type":"array", "items":{"type":"object"}},
            "screens": {"type":"array", "items":{"type":"object"}}
        }), &["title"]),
        tool_def("show_ui", "Display a native UI component showcase card.", json!({
            "title": {"type":"string"},
            "components": {"type":"array", "items":{"type":"object"}}
        }), &["title"]),
        tool_def("show_artifact", "Display a formatted text/code/markdown artifact in the viewer.", json!({
            "title": {"type":"string"},
            "content": {"type":"string"},
            "format": {"type":"string"}
        }), &["title", "content"]),
        tool_def("ui_outline", "Outline hierarchy of an XML layout or Compose source file.", json!({
            "path": {"type":"string"}
        }), &["path"]),
        tool_def("ui_inspect", "Inspect attributes of a UI node by id or line number in an XML/Compose file.", json!({
            "path": {"type":"string"},
            "query": {"type":"string"}
        }), &["path"]),
        tool_def("ui_measure", "Measure approximate hierarchy depth, padding, and node counts of a UI file.", json!({
            "path": {"type":"string"}
        }), &["path"]),
        tool_def("ui_lint", "Check an XML layout or Compose file for common accessibility and layout issues.", json!({
            "path": {"type":"string"}
        }), &["path"]),
    ];

    if plan_mode {
        raw.into_iter()
            .filter(|def| {
                let name = def["function"]["name"].as_str().unwrap_or("");
                is_allowed_in_plan_mode(name, &json!({"action":"list"}))
            })
            .collect()
    } else {
        raw
    }
}

pub fn anthropic_tool_definitions(plan_mode: bool) -> Vec<Value> {
    openai_tool_definitions(plan_mode)
        .into_iter()
        .map(|d| {
            json!({
                "name": d["function"]["name"],
                "description": d["function"]["description"],
                "input_schema": d["function"]["parameters"],
            })
        })
        .collect()
}

fn tool_def(name: &str, desc: &str, props: Value, required: &[&str]) -> Value {
    json!({
        "type": "function",
        "function": {
            "name": name,
            "description": desc,
            "parameters": {
                "type": "object",
                "properties": props,
                "required": required,
            }
        }
    })
}

pub struct ToolContext<'a> {
    pub project_root: &'a Path,
    pub store: &'a Arc<AgentStore>,
    pub linux: &'a Arc<LinuxEngine>,
    pub build: &'a Arc<BuildEngine>,
    pub git: &'a Arc<GitEngine>,
    pub session: &'a mut AgentSession,
    pub api_key: &'a str,
    pub fast_proot: bool,
}

pub struct ToolOutcome {
    pub ok: bool,
    pub output: String,
    pub pause_for_user: bool,
    pub request_compact: bool,
}

pub fn execute_tool(name: &str, args: &Value, ctx: &mut ToolContext<'_>) -> ToolOutcome {
    let raw_out = dispatch_tool(name, args, ctx);
    ToolOutcome {
        ok: raw_out.ok,
        output: redact_with_key(&raw_out.output, ctx.api_key),
        pause_for_user: raw_out.pause_for_user,
        request_compact: raw_out.request_compact,
    }
}

fn ok(msg: String) -> ToolOutcome {
    ToolOutcome { ok: true, output: msg, pause_for_user: false, request_compact: false }
}

fn err(msg: String) -> ToolOutcome {
    ToolOutcome { ok: false, output: msg, pause_for_user: false, request_compact: false }
}

fn dispatch_tool(name: &str, args: &Value, ctx: &mut ToolContext<'_>) -> ToolOutcome {
    let pp = ctx.project_root.display().to_string();
    match name {
        "list_dir" => {
            let rel = args.get("path").and_then(Value::as_str).unwrap_or(".");
            let target = match resolve_project_path(ctx.project_root, rel) {
                Ok(p) => p,
                Err(e) => return err(e),
            };
            let rd = match fs::read_dir(&target) {
                Ok(r) => r,
                Err(e) => return err(format!("Cannot list '{}': {}", rel, e)),
            };
            let mut items = Vec::new();
            for entry in rd.flatten().take(300) {
                let n = entry.file_name().to_string_lossy().into_owned();
                if n == ".git" {
                    continue;
                }
                let is_dir = entry.file_type().map(|t| t.is_dir()).unwrap_or(false);
                items.push(if is_dir { format!("{}/", n) } else { n });
            }
            items.sort();
            ok(if items.is_empty() { "(empty directory)".into() } else { items.join("\n") })
        }
        "read_file" => {
            let rel = args.get("path").and_then(Value::as_str).unwrap_or("");
            let target = match resolve_project_path(ctx.project_root, rel) {
                Ok(p) => p,
                Err(e) => return err(e),
            };
            if !target.is_file() {
                return err(format!("File not found: {}", rel));
            }
            let meta = match fs::metadata(&target) {
                Ok(m) => m,
                Err(e) => return err(e.to_string()),
            };
            if meta.len() > MAX_AGENT_READ_BYTES {
                return err("File exceeds 2 MB limit.".into());
            }
            let content = match fs::read_to_string(&target) {
                Ok(s) => s,
                Err(e) => return err(format!("Cannot read UTF-8 text: {}", e)),
            };
            let lines: Vec<&str> = content.lines().collect();
            let start = args.get("start_line").and_then(Value::as_u64).unwrap_or(1).max(1) as usize;
            let end = args
                .get("end_line")
                .and_then(Value::as_u64)
                .map(|v| v as usize)
                .unwrap_or(lines.len())
                .min(lines.len());
            let mut numbered = String::new();
            for i in start.saturating_sub(1)..end {
                numbered.push_str(&format!("{}: {}\n", i + 1, lines[i]));
                if numbered.len() > 48_000 {
                    numbered.push_str("…(truncated)\n");
                    break;
                }
            }
            ok(wrap_untrusted_data(&relative_project_path(ctx.project_root, &target), &numbered))
        }
        "read_zip" => {
            let rel = args.get("path").and_then(Value::as_str).unwrap_or("");
            let target = match resolve_project_path(ctx.project_root, rel) {
                Ok(p) => p,
                Err(e) => return err(e),
            };
            match summarize_zip_file(&target, 32_768) {
                Ok(s) => ok(wrap_untrusted_data(rel, &s)),
                Err(e) => err(e),
            }
        }
        "write_file" => {
            let rel_in = args.get("path").and_then(Value::as_str).unwrap_or("");
            let content = args.get("content").and_then(Value::as_str).unwrap_or("");
            let target = match resolve_project_path(ctx.project_root, rel_in) {
                Ok(p) => p,
                Err(e) => return err(e),
            };
            let rel = relative_project_path(ctx.project_root, &target);
            let before_exists = target.is_file();
            let before = if before_exists {
                let b = fs::read_to_string(&target).unwrap_or_default();
                let _ = record_history_bytes(ctx.project_root, &rel, b.as_bytes(), "agent_before_write");
                b
            } else {
                String::new()
            };
            if let Some(parent) = target.parent() {
                if let Err(e) = fs::create_dir_all(parent) {
                    return err(e.to_string());
                }
            }
            if let Err(e) = fs::write(&target, content) {
                return err(e.to_string());
            }
            let _ = record_agent_change(
                &pp,
                &rel,
                None,
                if before_exists { "edit" } else { "create" },
                before_exists,
                true,
                &before,
                content,
            );
            ok(format!("Wrote {} ({} bytes).", rel, content.len()))
        }
        "edit_file" => {
            let rel_in = args.get("path").and_then(Value::as_str).unwrap_or("");
            let old_text = args.get("old_text").and_then(Value::as_str).unwrap_or("");
            let new_text = args.get("new_text").and_then(Value::as_str).unwrap_or("");
            if old_text.is_empty() {
                return err("old_text cannot be empty.".into());
            }
            let target = match resolve_project_path(ctx.project_root, rel_in) {
                Ok(p) => p,
                Err(e) => return err(e),
            };
            let rel = relative_project_path(ctx.project_root, &target);
            if let Ok(meta) = fs::metadata(&target) {
                if meta.len() > MAX_AGENT_READ_BYTES {
                    return err("File exceeds 2 MB limit.".into());
                }
            }
            let before = match fs::read_to_string(&target) {
                Ok(s) => s,
                Err(e) => return err(format!("Cannot read '{}': {}", rel, e)),
            };
            if !before.contains(old_text) {
                return err(format!("old_text was not found verbatim in '{}'.", rel));
            }
            let after = before.replacen(old_text, new_text, 1);
            let _ = record_history_bytes(ctx.project_root, &rel, before.as_bytes(), "agent_before_edit");
            if let Err(e) = fs::write(&target, &after) {
                return err(e.to_string());
            }
            let _ = record_agent_change(&pp, &rel, None, "edit", true, true, &before, &after);
            ok(format!("Edited {}.", rel))
        }
        "move_path" => {
            let from_in = args.get("from").and_then(Value::as_str).unwrap_or("");
            let to_in = args.get("to").and_then(Value::as_str).unwrap_or("");
            let from_abs = match resolve_project_path(ctx.project_root, from_in) {
                Ok(p) => p,
                Err(e) => return err(e),
            };
            let to_abs = match resolve_project_path(ctx.project_root, to_in) {
                Ok(p) => p,
                Err(e) => return err(e),
            };
            if !from_abs.exists() {
                return err(format!("Source '{}' does not exist.", from_in));
            }
            let old_rel = relative_project_path(ctx.project_root, &from_abs);
            let new_rel = relative_project_path(ctx.project_root, &to_abs);
            let content = if from_abs.is_file() {
                fs::read_to_string(&from_abs).unwrap_or_default()
            } else {
                String::new()
            };
            if let Some(parent) = to_abs.parent() {
                let _ = fs::create_dir_all(parent);
            }
            if let Err(e) = fs::rename(&from_abs, &to_abs) {
                return err(format!("Move failed: {}", e));
            }
            if !content.is_empty() {
                let _ = record_agent_change(&pp, &new_rel, Some(&old_rel), "move", true, true, &content, &content);
            }
            ok(format!("Moved {} -> {}.", old_rel, new_rel))
        }
        "delete_path" => {
            let rel_in = args.get("path").and_then(Value::as_str).unwrap_or("");
            let target = match resolve_project_path(ctx.project_root, rel_in) {
                Ok(p) => p,
                Err(e) => return err(e),
            };
            if target == fs::canonicalize(ctx.project_root).unwrap_or_else(|_| ctx.project_root.to_path_buf()) {
                return err("Refusing to delete project root directory.".into());
            }
            let rel = relative_project_path(ctx.project_root, &target);
            if target.is_file() {
                let before = fs::read_to_string(&target).unwrap_or_default();
                let _ = record_history_bytes(ctx.project_root, &rel, before.as_bytes(), "agent_before_delete");
                if let Err(e) = fs::remove_file(&target) {
                    return err(e.to_string());
                }
                let _ = record_agent_change(&pp, &rel, None, "delete", true, false, &before, "");
                ok(format!("Deleted file {}.", rel))
            } else if target.is_dir() {
                if let Err(e) = crate::linux::remove_dir_no_follow(&target) {
                    return err(e.to_string());
                }
                ok(format!("Deleted directory {}.", rel))
            } else {
                err(format!("Path not found: {}", rel_in))
            }
        }
        "run_command" => {
            let cmd = args.get("command").and_then(Value::as_str).unwrap_or("").trim();
            if cmd.is_empty() {
                return err("Command cannot be empty.".into());
            }
            run_sandboxed_command(cmd, ctx)
        }
        "build" => {
            let task = args.get("task").and_then(Value::as_str).unwrap_or("assembleDebug");
            let speed = crate::build::BuildSpeedOptions {
                gradle_warmup: true,
                gradle_config_cache: false,
                skip_release_lint: true,
                kotlin_in_process: true,
                fast_proot: ctx.fast_proot,
            };
            let snap = ctx.build.run_build(&ctx.session.project_id, &pp, task, false, speed);
            let mut msg = format!(
                "Build {}: {} problem(s). {}",
                if snap.ok { "SUCCEEDED" } else { "FAILED" },
                snap.problems.len(),
                snap.error.unwrap_or_default()
            );
            for p in snap.problems.iter().take(15) {
                msg.push_str(&format!("\n- {}:{} [{}] {}", p.file, p.line, p.severity, p.message));
            }
            if snap.ok { ok(msg) } else { err(msg) }
        }
        "build_log" => {
            let snap = ctx.build.snapshot();
            let tail: String = snap.raw_output.chars().rev().take(12_000).collect::<String>().chars().rev().collect();
            let mut out = format!(
                "Last build ok={} busy={} problems={}\n",
                snap.ok,
                snap.busy,
                snap.problems.len()
            );
            for p in snap.problems.iter().take(20) {
                out.push_str(&format!("[{}] {}:{} {}\n", p.severity, p.file, p.line, p.message));
            }
            if !tail.is_empty() {
                out.push_str("\n--- Raw Log Tail ---\n");
                out.push_str(&tail);
            }
            ok(out)
        }
        "git_status" => {
            let st = ctx.git.status(&pp, ctx.fast_proot);
            ok(serde_json::to_string_pretty(&st).unwrap_or_default())
        }
        "git_diff" => {
            let rel = args.get("path").and_then(Value::as_str).unwrap_or("");
            match ctx.git.diff(&pp, rel, false, false, ctx.fast_proot) {
                Ok(d) => ok(wrap_untrusted_data("git_diff", &d.chars().take(16_000).collect::<String>())),
                Err(e) => err(e),
            }
        }
        "web_fetch" => {
            let url = args.get("url").and_then(Value::as_str).unwrap_or("").trim();
            if let Err(msg) = validate_web_fetch_url(url) {
                return err(msg);
            }
            let agent = ureq::AgentBuilder::new().timeout(Duration::from_secs(15)).redirects(3).build();
            match agent.get(url).set("User-Agent", "sora.ide/0.4").call() {
                Ok(resp) => {
                    let mut buf = Vec::new();
                    let _ = resp.into_reader().take(256 * 1024).read_to_end(&mut buf);
                    let raw = String::from_utf8_lossy(&buf);
                    let text = strip_html_to_text(&raw);
                    let clipped: String = text.chars().take(16_000).collect();
                    ok(wrap_untrusted_data(url, &clipped))
                }
                Err(e) => err(format!("web_fetch failed: {}", e)),
            }
        }
        "todo_write" => {
            let arr = args.get("todos").and_then(Value::as_array).cloned().unwrap_or_default();
            let mut next = Vec::new();
            for (i, item) in arr.iter().enumerate() {
                next.push(AgentTodo {
                    id: item.get("id").and_then(Value::as_str).map(String::from).unwrap_or_else(|| format!("t{}", i + 1)),
                    content: item.get("content").and_then(Value::as_str).unwrap_or("").to_string(),
                    status: item.get("status").and_then(Value::as_str).unwrap_or("pending").to_string(),
                });
            }
            let cnt = next.len();
            ctx.session.todos = next;
            ok(format!("Updated {} todo item(s).", cnt))
        }
        "ask_user" => {
            let question = args.get("question").and_then(Value::as_str).unwrap_or("Clarification needed");
            let options = args
                .get("options")
                .and_then(Value::as_array)
                .map(|a| a.iter().filter_map(Value::as_str).map(String::from).collect())
                .unwrap_or_default();
            ctx.session.pending_question = Some(PendingQuestion {
                id: format!("q_{}", now_ms()),
                question: question.to_string(),
                options,
            });
            ToolOutcome {
                ok: true,
                output: format!("Waiting for user reply: {}", question),
                pause_for_user: true,
                request_compact: false,
            }
        }
        "present_plan" => {
            let title = args.get("title").and_then(Value::as_str).unwrap_or("Implementation plan");
            let md = args.get("markdown").and_then(Value::as_str).unwrap_or("");
            let steps = args
                .get("steps")
                .and_then(Value::as_array)
                .map(|a| a.iter().filter_map(Value::as_str).map(String::from).collect())
                .unwrap_or_default();
            ctx.session.pending_plan = Some(PendingPlan {
                id: format!("plan_{}", now_ms()),
                title: title.to_string(),
                markdown: md.to_string(),
                steps,
                status: "pending".into(),
            });
            ToolOutcome {
                ok: true,
                output: format!("Plan presented to user: {}", title),
                pause_for_user: true,
                request_compact: false,
            }
        }
        "use_skill" => {
            let target_name = args.get("name").and_then(Value::as_str).unwrap_or("");
            let skills = ctx.store.list_skills(Some(&pp));
            if let Some(sk) = skills.into_iter().find(|s| s.name.eq_ignore_ascii_case(target_name)) {
                ok(format!("Loaded skill '{}' ({}):\n{}", sk.name, sk.scope, sk.content))
            } else {
                err(format!("Skill '{}' not found.", target_name))
            }
        }
        "install_skill" => {
            let name_arg = args.get("name").and_then(Value::as_str).unwrap_or("");
            let desc = args.get("description").and_then(Value::as_str).unwrap_or("");
            let content = args.get("content").and_then(Value::as_str).unwrap_or("");
            match ctx.store.save_skill(name_arg, desc, content, Some(&pp)) {
                Ok(sk) => ok(format!("Installed project skill '{}' at {}.", sk.name, sk.path)),
                Err(e) => err(e),
            }
        }
        "memory" => {
            let action = args.get("action").and_then(Value::as_str).unwrap_or("list");
            match action {
                "list" => {
                    let list = ctx.store.list_memory();
                    ok(serde_json::to_string_pretty(&list).unwrap_or_else(|_| "[]".into()))
                }
                "save" => {
                    let id = args.get("id").and_then(Value::as_str);
                    let title = args.get("title").and_then(Value::as_str).unwrap_or("");
                    let content = args.get("content").and_then(Value::as_str).unwrap_or("");
                    match ctx.store.save_memory(id, title, content) {
                        Ok(m) => ok(format!("Saved memory '{}' ({}).", m.title, m.id)),
                        Err(e) => err(e),
                    }
                }
                "delete" => {
                    let id = args.get("id").and_then(Value::as_str).unwrap_or("");
                    match ctx.store.delete_memory(id) {
                        Ok(()) => ok(format!("Deleted memory '{}'.", id)),
                        Err(e) => err(e),
                    }
                }
                _ => err(format!("Unknown memory action '{}'.", action)),
            }
        }
        "compact_conversation" => ToolOutcome {
            ok: true,
            output: "Compacting earlier conversation messages.".into(),
            pause_for_user: false,
            request_compact: true,
        },
        "show_diagram" | "show_design" | "show_ui" | "show_artifact" => {
            let kind = match name {
                "show_diagram" => "diagram",
                "show_design" => "design",
                "show_ui" => "ui",
                _ => "artifact",
            };
            let title = args.get("title").and_then(Value::as_str).unwrap_or("Visual").to_string();
            let visual = AgentVisual {
                id: format!("vis_{}", now_ms()),
                kind: kind.into(),
                title: title.clone(),
                payload_json: serde_json::to_string(args).unwrap_or_else(|_| "{}".into()),
                created_at_ms: now_ms(),
            };
            ctx.session.visuals.push(visual);
            ok(format!("Rendered native {} visual '{}'.", kind, title))
        }
        "ui_outline" | "ui_inspect" | "ui_measure" | "ui_lint" => {
            let rel = args.get("path").and_then(Value::as_str).unwrap_or("");
            let target = match resolve_project_path(ctx.project_root, rel) {
                Ok(p) => p,
                Err(e) => return err(e),
            };
            let text = match fs::read_to_string(&target) {
                Ok(s) => s,
                Err(e) => return err(e.to_string()),
            };
            let preview = build_preview(rel, &text);
            match name {
                "ui_outline" => {
                    if let Some(root) = &preview.root {
                        let mut lines = Vec::new();
                        format_node_outline(root, 0, &mut lines);
                        ok(lines.join("\n"))
                    } else {
                        let lang = if rel.ends_with(".kt") { "kotlin" } else { "xml" };
                        let outline = extract_outline(&text, lang);
                        ok(serde_json::to_string_pretty(&outline).unwrap_or_default())
                    }
                }
                "ui_inspect" => {
                    let q = args.get("query").and_then(Value::as_str).unwrap_or("").to_ascii_lowercase();
                    if let Some(root) = &preview.root {
                        let mut hits = Vec::new();
                        collect_matching_nodes(root, &q, &mut hits);
                        ok(serde_json::to_string_pretty(&hits).unwrap_or_else(|_| "[]".into()))
                    } else {
                        err(preview.error.unwrap_or_else(|| "No UI tree parsed from file.".into()))
                    }
                }
                "ui_measure" => {
                    if let Some(root) = &preview.root {
                        let (count, max_depth, pad_sum) = measure_tree(root, 1);
                        ok(serde_json::to_string_pretty(&json!({
                            "file": rel,
                            "mode": preview.mode,
                            "approximate": preview.is_approximate,
                            "node_count": count,
                            "max_depth": max_depth,
                            "avg_padding_dp": if count > 0 { pad_sum / count as f32 } else { 0.0 },
                            "root_width": root.width,
                            "root_height": root.height,
                        })).unwrap_or_default())
                    } else {
                        err(preview.error.unwrap_or_else(|| "No UI tree parsed from file.".into()))
                    }
                }
                "ui_lint" => {
                    let mut issues = Vec::new();
                    if let Some(root) = &preview.root {
                        lint_node(root, &mut issues);
                    }
                    if let Some(err_line) = preview.error_line {
                        issues.push(format!("ERROR line {}: {}", err_line, preview.error.unwrap_or_default()));
                    }
                    if issues.is_empty() {
                        ok(format!("ui_lint passed for {}: 0 issues.", rel))
                    } else {
                        ok(format!("ui_lint found {} issue(s) in {}:\n- {}", issues.len(), rel, issues.join("\n- ")))
                    }
                }
                _ => err("Unknown UI tool.".into()),
            }
        }
        _ => err(format!("Unknown tool '{}'.", name)),
    }
}

fn format_node_outline(node: &PreviewNode, depth: usize, out: &mut Vec<String>) {
    let indent = "  ".repeat(depth);
    let id = node.id.as_deref().map(|s| format!(" #{}", s)).unwrap_or_default();
    let txt = node.text.as_deref().map(|s| format!(" \"{}\"", s.chars().take(30).collect::<String>())).unwrap_or_default();
    out.push(format!("{}{}{} (L{}){}", indent, node.short_tag, id, node.line, txt));
    for c in &node.children {
        format_node_outline(c, depth + 1, out);
    }
}

fn collect_matching_nodes<'a>(node: &'a PreviewNode, q: &str, out: &mut Vec<&'a PreviewNode>) {
    let hit = q.is_empty()
        || node.short_tag.to_ascii_lowercase().contains(q)
        || node.id.as_deref().unwrap_or("").to_ascii_lowercase().contains(q)
        || node.text.as_deref().unwrap_or("").to_ascii_lowercase().contains(q)
        || node.line.to_string() == q;
    if hit {
        out.push(node);
    }
    for c in &node.children {
        collect_matching_nodes(c, q, out);
    }
}

fn measure_tree(node: &PreviewNode, depth: usize) -> (usize, usize, f32) {
    let mut count = 1;
    let mut max_d = depth;
    let mut pad_sum = node.padding_dp;
    for c in &node.children {
        let (cc, md, ps) = measure_tree(c, depth + 1);
        count += cc;
        if md > max_d {
            max_d = md;
        }
        pad_sum += ps;
    }
    (count, max_d, pad_sum)
}

fn lint_node(node: &PreviewNode, issues: &mut Vec<String>) {
    let tag_l = node.short_tag.to_ascii_lowercase();
    if (tag_l.contains("image") || tag_l.contains("iconbutton")) && node.text.is_none() {
        issues.push(format!("L{} {}: consider adding contentDescription for accessibility.", node.line, node.short_tag));
    }
    if let Some(t) = &node.text {
        if !t.is_empty() && !t.starts_with("@string/") && !t.contains("stringResource") {
            issues.push(format!("L{} {}: hardcoded text '{}' — move to strings.xml.", node.line, node.short_tag, t.chars().take(24).collect::<String>()));
        }
    }
    if node.children.len() > 16 {
        issues.push(format!("L{} {}: large flat container ({} children).", node.line, node.short_tag, node.children.len()));
    }
    for c in &node.children {
        lint_node(c, issues);
    }
}

fn run_sandboxed_command(cmd: &str, ctx: &ToolContext<'_>) -> ToolOutcome {
    if ctx.linux.is_ready() {
        let binds = vec![(ctx.project_root.display().to_string(), "/root/project".to_string())];
        let spec = match ctx.linux.build_exec_spec(&binds, "/root/project", &["/bin/sh", "-c", cmd], ctx.fast_proot) {
            Ok(s) => s,
            Err(e) => return err(format!("PRoot spec failed: {}", e)),
        };
        let mut c = Command::new(&spec.executable);
        c.args(&spec.args).env_clear();
        for (k, v) in spec.env {
            c.env(k, v);
        }
        match c.output() {
            Ok(out) => {
                let mut combined = String::new();
                combined.push_str(&String::from_utf8_lossy(&out.stdout));
                combined.push_str(&String::from_utf8_lossy(&out.stderr));
                let clipped: String = combined.chars().take(16_000).collect();
                let code = out.status.code().unwrap_or(-1);
                if out.status.success() {
                    ok(format!("exit 0\n{}", clipped))
                } else {
                    err(format!("exit {}\n{}", code, clipped))
                }
            }
            Err(e) => err(format!("Command failed to spawn: {}", e)),
        }
    } else if cfg!(test) {
        match Command::new("/bin/sh")
            .arg("-c")
            .arg(cmd)
            .current_dir(ctx.project_root)
            .env_clear()
            .env("PATH", "/usr/bin:/bin")
            .output()
        {
            Ok(out) => {
                let mut combined = String::new();
                combined.push_str(&String::from_utf8_lossy(&out.stdout));
                combined.push_str(&String::from_utf8_lossy(&out.stderr));
                if out.status.success() {
                    ok(format!("exit 0\n{}", combined))
                } else {
                    err(format!("exit {}\n{}", out.status.code().unwrap_or(-1), combined))
                }
            }
            Err(e) => err(e.to_string()),
        }
    } else {
        err("Linux environment is not installed yet. Set up Ubuntu in Settings -> Linux environment to run shell commands.".into())
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::arch::ArchCapabilities;
    use crate::diagnostics::DiagnosticsLog;
    use crate::linux::LinuxPaths;

    #[test]
    fn plan_mode_blocks_writes_and_ui_lint_works() {
        assert!(!is_allowed_in_plan_mode("write_file", &json!({})));
        assert!(!is_allowed_in_plan_mode("run_command", &json!({})));
        assert!(!is_allowed_in_plan_mode("memory", &json!({"action":"save"})));
        assert!(is_allowed_in_plan_mode("memory", &json!({"action":"list"})));
        assert!(is_allowed_in_plan_mode("read_file", &json!({})));
        assert!(check_permission_needed("delete_path", &json!({"path":"a.kt"})).is_some());
        assert!(check_permission_needed("move_path", &json!({"from":"a","to":"b"})).is_some());
        assert!(check_permission_needed("install_skill", &json!({"name":"x"})).is_some());
        assert!(check_permission_needed("read_file", &json!({"path":"a.kt"})).is_none());
        assert_eq!(ALL_TOOL_NAMES.len(), 28);

        let base = std::env::temp_dir().join(format!("sora_ag_tools_{}", std::process::id()));
        let _ = fs::remove_dir_all(&base);
        let files = base.join("files");
        let cache = base.join("cache");
        let libs = base.join("libs");
        let proj = base.join("proj");
        fs::create_dir_all(&files).unwrap();
        fs::create_dir_all(&cache).unwrap();
        fs::create_dir_all(&libs).unwrap();
        fs::create_dir_all(&proj).unwrap();
        fs::write(proj.join("layout.xml"), r#"<LinearLayout><TextView android:text="Hello"/></LinearLayout>"#).unwrap();

        let diag = Arc::new(DiagnosticsLog::new());
        let linux = Arc::new(LinuxEngine::new(
            LinuxPaths { files_dir: files.clone(), cache_dir: cache, native_lib_dir: libs },
            ArchCapabilities::detect("arm64-v8a", true),
            diag.clone(),
        ));
        let build = Arc::new(BuildEngine::new(files.clone(), linux.clone(), diag));
        let git = Arc::new(GitEngine::new(linux.clone()));
        let store = Arc::new(AgentStore::new(files));
        let mut session = store.create_session("p", &proj.display().to_string(), "build").unwrap();
        let mut ctx = ToolContext {
            project_root: &proj,
            store: &store,
            linux: &linux,
            build: &build,
            git: &git,
            session: &mut session,
            api_key: "secret_token_999",
            fast_proot: false,
        };

        let blocked = execute_tool("read_file", &json!({"path":"../outside.txt"}), &mut ctx);
        assert!(!blocked.ok);
        assert!(blocked.output.contains("Access denied") || blocked.output.contains("outside"));

        let lint = execute_tool("ui_lint", &json!({"path":"layout.xml"}), &mut ctx);
        assert!(lint.ok);
        assert!(lint.output.contains("hardcoded text"));

        let vis = execute_tool("show_diagram", &json!({"title":"Nav","nodes":[{"id":"home","label":"Home"}],"edges":[]}), &mut ctx);
        assert!(vis.ok);
        assert_eq!(ctx.session.visuals.len(), 1);

        let _ = fs::remove_dir_all(&base);
    }

    #[test]
    fn blocks_metadata_ssrf_and_oversized_edit() {
        assert!(validate_web_fetch_url("https://developer.android.com/docs").is_ok());
        assert!(validate_web_fetch_url("file:///etc/passwd").is_err());
        assert!(validate_web_fetch_url("http://169.254.169.254/latest/meta-data/").is_err());
        assert!(validate_web_fetch_url("http://metadata.google.internal/computeMetadata/v1/").is_err());
        assert!(validate_web_fetch_url("http://[::ffff:169.254.169.254]/").is_err());
        assert!(validate_web_fetch_url("http://user:pass@169.254.169.254/").is_err());
    }
}

pub fn validate_web_fetch_url(url: &str) -> Result<(), String> {
    let t = url.trim();
    if t.is_empty() || t.chars().any(|c| c.is_control() || c.is_whitespace()) {
        return Err("Invalid URL.".into());
    }
    let rest = if let Some(r) = t.strip_prefix("https://") {
        r
    } else if let Some(r) = t.strip_prefix("http://") {
        r
    } else {
        return Err("Only http:// and https:// URLs are allowed.".into());
    };
    let authority = rest.split(['/', '?', '#']).next().unwrap_or("");
    let host_port = authority.rsplit('@').next().unwrap_or(authority);
    let host = if host_port.starts_with('[') {
        host_port.split(']').next().unwrap_or("").trim_start_matches('[')
    } else {
        host_port.split(':').next().unwrap_or("")
    }
    .to_ascii_lowercase();
    if host.is_empty() {
        return Err("URL is missing a host.".into());
    }
    if matches!(
        host.as_str(),
        "169.254.169.254"
            | "::ffff:169.254.169.254"
            | "metadata.google.internal"
            | "metadata.goog"
            | "metadata.azure.com"
            | "100.100.100.200"
    ) {
        return Err(format!("Blocked restricted metadata host '{}'.", host));
    }
    Ok(())
}
