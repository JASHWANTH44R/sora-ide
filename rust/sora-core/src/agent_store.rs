use crate::agent_safety::{resolve_project_path, MAX_AGENT_READ_BYTES};
use crate::extract::safe_extract_path;
use crate::fs_ops::sha256_bytes;
use crate::git::ensure_git_exclude_soraide;
use crate::projects::now_ms;
use crate::search_history::{record_history_bytes, unified_line_diff};
use serde::{Deserialize, Serialize};
use std::collections::BTreeMap;
use std::fs::{self, File};
use std::io::Read;
use std::path::{Path, PathBuf};
use std::sync::Mutex;
use zip::ZipArchive;

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ModelSpec {
    pub id: String,
    pub label: String,
    pub context_window: usize,
    pub supports_images: bool,
    pub supports_reasoning: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ProviderSpec {
    pub id: String,
    pub name: String,
    pub protocol: String, // "openai" | "anthropic"
    pub default_base_url: String,
    pub requires_key: bool,
    pub models: Vec<ModelSpec>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct SavedPermission {
    pub id: String,
    pub action: String,  // "run_command" | "delete_path" | "move_path" | "install_skill" | "memory_write"
    pub pattern: String, // "*" or command prefix / path prefix
    pub created_at_ms: u64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct AgentSettings {
    pub provider_id: String,
    pub protocol: String, // "openai" | "anthropic"
    pub base_url: String,
    pub model_id: String,
    pub context_window: usize,
    pub max_tokens: usize,
    pub reasoning_level: String, // "auto" | "low" | "medium" | "high"
    pub auto_compact_pct: u32,   // default 80
    pub input_price_per_m: Option<f64>,
    pub output_price_per_m: Option<f64>,
    pub run_commands_without_asking: bool,
    pub delete_without_asking: bool,
    pub saved_permissions: Vec<SavedPermission>,
}

impl Default for AgentSettings {
    fn default() -> Self {
        Self {
            provider_id: "anthropic".into(),
            protocol: "anthropic".into(),
            base_url: "https://api.anthropic.com".into(),
            model_id: "claude-sonnet-4-20250514".into(),
            context_window: 200_000,
            max_tokens: 8_192,
            reasoning_level: "auto".into(),
            auto_compact_pct: 80,
            input_price_per_m: None,
            output_price_per_m: None,
            run_commands_without_asking: false,
            delete_without_asking: false,
            saved_permissions: Vec::new(),
        }
    }
}

impl AgentSettings {
    pub fn normalize(mut self) -> Self {
        if self.protocol != "anthropic" {
            self.protocol = "openai".into();
        }
        self.context_window = self.context_window.clamp(4_096, 2_000_000);
        self.max_tokens = self.max_tokens.clamp(256, 65_536);
        self.auto_compact_pct = self.auto_compact_pct.clamp(50, 95);
        if !matches!(self.reasoning_level.as_str(), "auto" | "low" | "medium" | "high") {
            self.reasoning_level = "auto".into();
        }
        if let Some(p) = self.input_price_per_m {
            if !p.is_finite() || p < 0.0 {
                self.input_price_per_m = None;
            }
        }
        if let Some(p) = self.output_price_per_m {
            if !p.is_finite() || p < 0.0 {
                self.output_price_per_m = None;
            }
        }
        self
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct MemoryEntry {
    pub id: String,
    pub title: String,
    pub content: String,
    pub updated_at_ms: u64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct SkillEntry {
    pub name: String,
    pub description: String,
    pub content: String,
    pub scope: String, // "starter" | "global" | "project"
    pub path: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct SkillZipPreview {
    pub ok: bool,
    pub skill_name: String,
    pub files: Vec<String>,
    pub skill_md_preview: String,
    pub warnings: Vec<String>,
    pub error: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct AgentTodo {
    pub id: String,
    pub content: String,
    pub status: String, // "pending" | "in_progress" | "completed"
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ToolStep {
    pub id: String,
    pub tool_name: String,
    pub args_json: String,
    pub status: String, // "running" | "waiting_permission" | "done" | "denied" | "error"
    pub output: String,
    pub duration_ms: u64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct AgentVisual {
    pub id: String,
    pub kind: String, // "diagram" | "design" | "ui" | "artifact"
    pub title: String,
    pub payload_json: String,
    pub created_at_ms: u64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct PendingPermission {
    pub id: String,
    pub action: String,
    pub summary: String,
    pub detail: String,
    pub rule_pattern: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct PendingPlan {
    pub id: String,
    pub title: String,
    pub markdown: String,
    pub steps: Vec<String>,
    pub status: String, // "pending" | "approved" | "revise"
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct PendingQuestion {
    pub id: String,
    pub question: String,
    pub options: Vec<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ChatAttachmentRef {
    pub name: String,
    pub path: String,
    pub kind: String,
    pub size_bytes: u64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ChatMessage {
    pub id: String,
    pub role: String, // "user" | "assistant" | "system"
    pub text: String,
    pub reasoning: String,
    pub tool_steps: Vec<ToolStep>,
    pub attachments: Vec<ChatAttachmentRef>,
    pub timestamp_ms: u64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct AgentSessionSummary {
    pub id: String,
    pub project_id: String,
    pub title: String,
    pub pinned: bool,
    pub mode: String,
    pub message_count: usize,
    pub updated_at_ms: u64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct AgentSession {
    pub id: String,
    pub project_id: String,
    pub project_path: String,
    pub title: String,
    pub pinned: bool,
    pub mode: String, // "plan" | "build"
    pub created_at_ms: u64,
    pub updated_at_ms: u64,
    pub messages: Vec<ChatMessage>,
    pub todos: Vec<AgentTodo>,
    pub visuals: Vec<AgentVisual>,
    pub input_tokens: usize,
    pub output_tokens: usize,
    pub estimated_cost_usd: f64,
    pub pending_permission: Option<PendingPermission>,
    pub pending_plan: Option<PendingPlan>,
    pub pending_question: Option<PendingQuestion>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct DiffHunk {
    pub index: usize,
    pub header: String,
    pub old_start: usize,
    pub old_count: usize,
    pub new_start: usize,
    pub new_count: usize,
    pub lines: Vec<String>,
    pub status: String, // "pending" | "kept" | "undone"
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct AgentFileChange {
    pub id: String,
    pub rel_path: String,
    pub old_rel_path: Option<String>,
    pub op: String, // "create" | "edit" | "delete" | "move"
    pub before_exists: bool,
    pub after_exists: bool,
    pub before_content: String,
    pub after_content: String,
    pub diff: String,
    pub hunks: Vec<DiffHunk>,
    pub status: String, // "pending" | "kept" | "undone" | "partial"
    pub timestamp_ms: u64,
}

pub fn provider_catalog() -> Vec<ProviderSpec> {
    vec![
        ProviderSpec {
            id: "anthropic".into(),
            name: "Anthropic".into(),
            protocol: "anthropic".into(),
            default_base_url: "https://api.anthropic.com".into(),
            requires_key: true,
            models: vec![
                ModelSpec { id: "claude-sonnet-4-20250514".into(), label: "Claude Sonnet 4".into(), context_window: 200_000, supports_images: true, supports_reasoning: true },
                ModelSpec { id: "claude-opus-4-20250514".into(), label: "Claude Opus 4".into(), context_window: 200_000, supports_images: true, supports_reasoning: true },
                ModelSpec { id: "claude-3-5-haiku-20241022".into(), label: "Claude Haiku 3.5".into(), context_window: 200_000, supports_images: true, supports_reasoning: false },
            ],
        },
        ProviderSpec {
            id: "openai".into(),
            name: "OpenAI".into(),
            protocol: "openai".into(),
            default_base_url: "https://api.openai.com/v1".into(),
            requires_key: true,
            models: vec![
                ModelSpec { id: "gpt-4.1".into(), label: "GPT-4.1".into(), context_window: 1_047_576, supports_images: true, supports_reasoning: false },
                ModelSpec { id: "gpt-4.1-mini".into(), label: "GPT-4.1 Mini".into(), context_window: 1_047_576, supports_images: true, supports_reasoning: false },
                ModelSpec { id: "o4-mini".into(), label: "o4-mini".into(), context_window: 200_000, supports_images: true, supports_reasoning: true },
            ],
        },
        ProviderSpec {
            id: "gemini".into(),
            name: "Google Gemini".into(),
            protocol: "openai".into(),
            default_base_url: "https://generativelanguage.googleapis.com/v1beta/openai".into(),
            requires_key: true,
            models: vec![
                ModelSpec { id: "gemini-2.5-pro".into(), label: "Gemini 2.5 Pro".into(), context_window: 1_048_576, supports_images: true, supports_reasoning: true },
                ModelSpec { id: "gemini-2.5-flash".into(), label: "Gemini 2.5 Flash".into(), context_window: 1_048_576, supports_images: true, supports_reasoning: true },
            ],
        },
        ProviderSpec {
            id: "openrouter".into(),
            name: "OpenRouter".into(),
            protocol: "openai".into(),
            default_base_url: "https://openrouter.ai/api/v1".into(),
            requires_key: true,
            models: vec![
                ModelSpec { id: "anthropic/claude-sonnet-4".into(), label: "Claude Sonnet 4 (OR)".into(), context_window: 200_000, supports_images: true, supports_reasoning: true },
                ModelSpec { id: "google/gemini-2.5-flash".into(), label: "Gemini 2.5 Flash (OR)".into(), context_window: 1_048_576, supports_images: true, supports_reasoning: true },
                ModelSpec { id: "deepseek/deepseek-r1".into(), label: "DeepSeek R1 (OR)".into(), context_window: 128_000, supports_images: false, supports_reasoning: true },
            ],
        },
        ProviderSpec {
            id: "deepseek".into(),
            name: "DeepSeek".into(),
            protocol: "openai".into(),
            default_base_url: "https://api.deepseek.com".into(),
            requires_key: true,
            models: vec![
                ModelSpec { id: "deepseek-chat".into(), label: "DeepSeek Chat (V3)".into(), context_window: 128_000, supports_images: false, supports_reasoning: false },
                ModelSpec { id: "deepseek-reasoner".into(), label: "DeepSeek Reasoner (R1)".into(), context_window: 128_000, supports_images: false, supports_reasoning: true },
            ],
        },
        ProviderSpec {
            id: "groq".into(),
            name: "Groq".into(),
            protocol: "openai".into(),
            default_base_url: "https://api.groq.com/openai/v1".into(),
            requires_key: true,
            models: vec![
                ModelSpec { id: "llama-3.3-70b-versatile".into(), label: "Llama 3.3 70B".into(), context_window: 128_000, supports_images: false, supports_reasoning: false },
                ModelSpec { id: "qwen-qwq-32b".into(), label: "QwQ 32B".into(), context_window: 128_000, supports_images: false, supports_reasoning: true },
            ],
        },
        ProviderSpec {
            id: "mistral".into(),
            name: "Mistral".into(),
            protocol: "openai".into(),
            default_base_url: "https://api.mistral.ai/v1".into(),
            requires_key: true,
            models: vec![
                ModelSpec { id: "codestral-latest".into(), label: "Codestral".into(), context_window: 256_000, supports_images: false, supports_reasoning: false },
                ModelSpec { id: "mistral-large-latest".into(), label: "Mistral Large".into(), context_window: 128_000, supports_images: true, supports_reasoning: false },
            ],
        },
        ProviderSpec {
            id: "ollama".into(),
            name: "Ollama (local)".into(),
            protocol: "openai".into(),
            default_base_url: "http://localhost:11434/v1".into(),
            requires_key: false,
            models: vec![
                ModelSpec { id: "qwen2.5-coder:7b".into(), label: "Qwen 2.5 Coder 7B".into(), context_window: 32_768, supports_images: false, supports_reasoning: false },
                ModelSpec { id: "llama3.2:3b".into(), label: "Llama 3.2 3B".into(), context_window: 16_384, supports_images: false, supports_reasoning: false },
            ],
        },
        ProviderSpec {
            id: "lmstudio".into(),
            name: "LM Studio (local)".into(),
            protocol: "openai".into(),
            default_base_url: "http://localhost:1234/v1".into(),
            requires_key: false,
            models: vec![
                ModelSpec { id: "local-model".into(), label: "Loaded local model".into(), context_window: 32_768, supports_images: false, supports_reasoning: false },
            ],
        },
        ProviderSpec {
            id: "custom_openai".into(),
            name: "Custom (OpenAI-style)".into(),
            protocol: "openai".into(),
            default_base_url: "https://api.example.com/v1".into(),
            requires_key: true,
            models: vec![],
        },
        ProviderSpec {
            id: "custom_anthropic".into(),
            name: "Custom (Anthropic-style)".into(),
            protocol: "anthropic".into(),
            default_base_url: "https://api.example.com".into(),
            requires_key: true,
            models: vec![],
        },
    ]
}

pub fn starter_skills() -> Vec<SkillEntry> {
    vec![
        SkillEntry {
            name: "kotlin-compose".into(),
            description: "Idiomatic Kotlin + Jetpack Compose Material 3 patterns for Android projects.".into(),
            content: "# Kotlin & Compose Material 3\n\n- Keep state hoisted with StateFlow or rememberSaveable.\n- Put every user-visible string in res/values/strings.xml.\n- Handle loading, empty, error, and success states explicitly.\n- Prefer MaterialTheme tokens and Icons.AutoMirrored for directional icons.\n- Run build after edits and inspect Problems for exact line errors.".into(),
            scope: "starter".into(),
            path: "builtin:kotlin-compose".into(),
        },
        SkillEntry {
            name: "android-build-fix".into(),
            description: "Systematic Gradle, Kotlin, resource, and dependency build debugging.".into(),
            content: "# Android Build Troubleshooting\n\n1. Call `build_log` first to read the exact failure stage and compiler/aapt2 lines.\n2. Inspect the offending file with `read_file` before editing.\n3. Apply minimal targeted edits with `edit_file`.\n4. Re-run `build` and verify zero unresolved symbols or resource errors.\n5. Never hardcode secrets or weaken Gradle security checks.".into(),
            scope: "starter".into(),
            path: "builtin:android-build-fix".into(),
        },
        SkillEntry {
            name: "material3-ui".into(),
            description: "Responsive phone-first layout checks using ui_outline, ui_inspect, ui_measure, and ui_lint.".into(),
            content: "# Material 3 UI Audit\n\n- Use `ui_outline` to understand XML or Compose structure.\n- Run `ui_lint` to flag missing content descriptions, small touch targets (<48dp), and hardcoded strings.\n- Emit `show_design` or `show_diagram` when explaining navigation flows or layout hierarchies.".into(),
            scope: "starter".into(),
            path: "builtin:material3-ui".into(),
        },
    ]
}

pub struct AgentStore {
    files_dir: PathBuf,
    lock: Mutex<()>,
}

impl AgentStore {
    pub fn new(files_dir: PathBuf) -> Self {
        Self {
            files_dir,
            lock: Mutex::new(()),
        }
    }

    fn agent_dir(&self) -> PathBuf {
        self.files_dir.join("agent")
    }

    fn settings_path(&self) -> PathBuf {
        self.agent_dir().join("settings.json")
    }

    fn instructions_path(&self) -> PathBuf {
        self.agent_dir().join("global_instructions.md")
    }

    fn memory_path(&self) -> PathBuf {
        self.agent_dir().join("memory.json")
    }

    fn sessions_dir(&self) -> PathBuf {
        self.agent_dir().join("sessions")
    }

    fn global_skills_dir(&self) -> PathBuf {
        self.agent_dir().join("skills")
    }

    pub fn load_settings(&self) -> AgentSettings {
        let _g = self.lock.lock().unwrap_or_else(|e| e.into_inner());
        fs::read_to_string(self.settings_path())
            .ok()
            .and_then(|s| serde_json::from_str::<AgentSettings>(&s).ok())
            .map(AgentSettings::normalize)
            .unwrap_or_default()
    }

    pub fn save_settings(&self, settings: AgentSettings) -> Result<AgentSettings, String> {
        let _g = self.lock.lock().unwrap_or_else(|e| e.into_inner());
        let norm = settings.normalize();
        fs::create_dir_all(self.agent_dir()).map_err(|e| e.to_string())?;
        let json = serde_json::to_string_pretty(&norm).map_err(|e| e.to_string())?;
        fs::write(self.settings_path(), json).map_err(|e| e.to_string())?;
        Ok(norm)
    }

    pub fn add_permission(&self, action: &str, pattern: &str) -> Result<AgentSettings, String> {
        let mut s = self.load_settings();
        if !s
            .saved_permissions
            .iter()
            .any(|p| p.action == action && p.pattern == pattern)
        {
            let id = format!("perm_{}", &sha256_bytes(format!("{}:{}", action, pattern).as_bytes())[..10]);
            s.saved_permissions.push(SavedPermission {
                id,
                action: action.to_string(),
                pattern: pattern.to_string(),
                created_at_ms: now_ms(),
            });
            return self.save_settings(s);
        }
        Ok(s)
    }

    pub fn revoke_permission(&self, perm_id: &str) -> Result<AgentSettings, String> {
        let mut s = self.load_settings();
        s.saved_permissions.retain(|p| p.id != perm_id);
        self.save_settings(s)
    }

    pub fn is_action_allowed(&self, settings: &AgentSettings, action: &str, subject: &str) -> bool {
        if action == "run_command" && settings.run_commands_without_asking {
            return true;
        }
        if action == "delete_path" && settings.delete_without_asking {
            return true;
        }
        settings.saved_permissions.iter().any(|p| {
            p.action == action
                && (p.pattern == "*"
                    || p.pattern == subject
                    || (!p.pattern.is_empty() && subject.starts_with(&p.pattern)))
        })
    }

    // ---- Global instructions & memory ----
    pub fn get_instructions(&self) -> String {
        let _g = self.lock.lock().unwrap_or_else(|e| e.into_inner());
        fs::read_to_string(self.instructions_path()).unwrap_or_default()
    }

    pub fn set_instructions(&self, text: &str) -> Result<(), String> {
        let _g = self.lock.lock().unwrap_or_else(|e| e.into_inner());
        fs::create_dir_all(self.agent_dir()).map_err(|e| e.to_string())?;
        fs::write(self.instructions_path(), text).map_err(|e| e.to_string())
    }

    pub fn list_memory(&self) -> Vec<MemoryEntry> {
        let _g = self.lock.lock().unwrap_or_else(|e| e.into_inner());
        fs::read_to_string(self.memory_path())
            .ok()
            .and_then(|s| serde_json::from_str::<Vec<MemoryEntry>>(&s).ok())
            .unwrap_or_default()
    }

    pub fn save_memory(&self, id: Option<&str>, title: &str, content: &str) -> Result<MemoryEntry, String> {
        let t = title.trim();
        let c = content.trim();
        if t.is_empty() || c.is_empty() {
            return Err("Memory title and content cannot be empty.".into());
        }
        let mut items = self.list_memory();
        let entry = if let Some(existing_id) = id.filter(|s| !s.is_empty()) {
            if let Some(m) = items.iter_mut().find(|x| x.id == existing_id) {
                m.title = t.into();
                m.content = c.into();
                m.updated_at_ms = now_ms();
                m.clone()
            } else {
                let ne = MemoryEntry {
                    id: existing_id.into(),
                    title: t.into(),
                    content: c.into(),
                    updated_at_ms: now_ms(),
                };
                items.push(ne.clone());
                ne
            }
        } else {
            let new_id = format!("mem_{}", now_ms());
            let ne = MemoryEntry {
                id: new_id,
                title: t.into(),
                content: c.into(),
                updated_at_ms: now_ms(),
            };
            items.push(ne.clone());
            ne
        };
        let _g = self.lock.lock().unwrap_or_else(|e| e.into_inner());
        fs::create_dir_all(self.agent_dir()).map_err(|e| e.to_string())?;
        fs::write(self.memory_path(), serde_json::to_string_pretty(&items).map_err(|e| e.to_string())?)
            .map_err(|e| e.to_string())?;
        Ok(entry)
    }

    pub fn delete_memory(&self, id: &str) -> Result<(), String> {
        let mut items = self.list_memory();
        items.retain(|m| m.id != id);
        let _g = self.lock.lock().unwrap_or_else(|e| e.into_inner());
        fs::create_dir_all(self.agent_dir()).map_err(|e| e.to_string())?;
        fs::write(self.memory_path(), serde_json::to_string_pretty(&items).map_err(|e| e.to_string())?)
            .map_err(|e| e.to_string())
    }

    // ---- Skills ----
    pub fn list_skills(&self, project_path: Option<&str>) -> Vec<SkillEntry> {
        let mut out = starter_skills();
        self.read_skills_dir(&self.global_skills_dir(), "global", &mut out);
        if let Some(pp) = project_path.filter(|s| !s.trim().is_empty()) {
            let pdir = Path::new(pp).join(".soraide").join("skills");
            self.read_skills_dir(&pdir, "project", &mut out);
        }
        out
    }

    fn read_skills_dir(&self, dir: &Path, scope: &str, out: &mut Vec<SkillEntry>) {
        let Ok(rd) = fs::read_dir(dir) else { return };
        let mut entries: Vec<_> = rd.flatten().collect();
        entries.sort_by_key(|e| e.file_name());
        for e in entries {
            let p = e.path();
            if !p.is_dir() {
                continue;
            }
            let skill_md = p.join("SKILL.md");
            if !skill_md.is_file() {
                continue;
            }
            let name = e.file_name().to_string_lossy().into_owned();
            let content = fs::read_to_string(&skill_md).unwrap_or_default();
            let desc = parse_skill_description(&content);
            out.retain(|x| !(x.name == name && x.scope == scope));
            out.push(SkillEntry {
                name,
                description: desc,
                content,
                scope: scope.into(),
                path: skill_md.display().to_string(),
            });
        }
    }

    pub fn save_skill(
        &self,
        name_raw: &str,
        description: &str,
        content: &str,
        project_path: Option<&str>,
    ) -> Result<SkillEntry, String> {
        let name = sanitize_skill_name(name_raw)?;
        let (base_dir, scope) = if let Some(pp) = project_path.filter(|s| !s.trim().is_empty()) {
            let root = Path::new(pp);
            ensure_git_exclude_soraide(root);
            (root.join(".soraide").join("skills"), "project")
        } else {
            (self.global_skills_dir(), "global")
        };
        let dir = base_dir.join(&name);
        fs::create_dir_all(&dir).map_err(|e| e.to_string())?;
        let full = if content.trim_start().starts_with("---") {
            content.to_string()
        } else {
            format!("---\nname: {}\ndescription: {}\n---\n\n{}\n", name, description.trim(), content.trim())
        };
        let md_path = dir.join("SKILL.md");
        fs::write(&md_path, &full).map_err(|e| e.to_string())?;
        Ok(SkillEntry {
            name,
            description: if description.trim().is_empty() {
                parse_skill_description(&full)
            } else {
                description.trim().into()
            },
            content: full,
            scope: scope.into(),
            path: md_path.display().to_string(),
        })
    }

    pub fn delete_skill(&self, name_raw: &str, scope: &str, project_path: Option<&str>) -> Result<(), String> {
        if scope == "starter" {
            return Err("Starter skills cannot be deleted.".into());
        }
        let name = sanitize_skill_name(name_raw)?;
        let base_dir = if scope == "project" {
            let pp = project_path.ok_or("Missing project path.")?;
            Path::new(pp).join(".soraide").join("skills")
        } else {
            self.global_skills_dir()
        };
        let dir = base_dir.join(name);
        if dir.is_dir() {
            fs::remove_dir_all(dir).map_err(|e| e.to_string())?;
        }
        Ok(())
    }

    pub fn preview_skill_zip(&self, zip_path: &str) -> SkillZipPreview {
        let p = Path::new(zip_path);
        let fallback_name = p
            .file_stem()
            .map(|s| s.to_string_lossy().into_owned())
            .unwrap_or_else(|| "imported-skill".into());
        let f = match File::open(p) {
            Ok(file) => file,
            Err(e) => {
                return SkillZipPreview {
                    ok: false,
                    skill_name: fallback_name,
                    files: vec![],
                    skill_md_preview: String::new(),
                    warnings: vec![],
                    error: Some(format!("Cannot open zip: {}", e)),
                };
            }
        };
        let mut archive = match ZipArchive::new(f) {
            Ok(a) => a,
            Err(e) => {
                return SkillZipPreview {
                    ok: false,
                    skill_name: fallback_name,
                    files: vec![],
                    skill_md_preview: String::new(),
                    warnings: vec![],
                    error: Some(format!("Invalid zip: {}", e)),
                };
            }
        };
        let mut files = Vec::new();
        let mut warnings = vec!["Skills from third-party zip files can steer agent behavior. Review SKILL.md before installing.".into()];
        let mut skill_md = String::new();
        let mut skill_name = fallback_name;

        for i in 0..archive.len().min(200) {
            let Ok(mut entry) = archive.by_index(i) else { continue };
            let name = entry.name().to_string();
            if safe_extract_path(Path::new("/safe"), Path::new(&name)).is_err() {
                warnings.push(format!("Blocked unsafe entry path: {}", name));
                continue;
            }
            if name.ends_with(".sh") || name.ends_with(".py") || name.ends_with(".js") || name.ends_with(".exe") {
                warnings.push(format!("Contains script/executable file: {}", name));
            }
            if name.ends_with("SKILL.md") && skill_md.is_empty() {
                let mut buf = Vec::new();
                let _ = (&mut entry).take(32_768).read_to_end(&mut buf);
                skill_md = String::from_utf8_lossy(&buf).into_owned();
                if let Some(n) = parse_yaml_field(&skill_md, "name") {
                    skill_name = n;
                }
            }
            files.push(name);
        }
        if skill_md.is_empty() {
            warnings.push("No SKILL.md found in zip archive.".into());
        }
        let has_md = !skill_md.is_empty();
        SkillZipPreview {
            ok: has_md,
            skill_name,
            files,
            skill_md_preview: skill_md,
            warnings,
            error: if has_md {
                None
            } else {
                Some("Zip archive must contain a SKILL.md file.".into())
            },
        }
    }

    pub fn install_skill_zip(&self, zip_path: &str, project_path: Option<&str>) -> Result<SkillEntry, String> {
        let preview = self.preview_skill_zip(zip_path);
        if !preview.ok {
            return Err(preview.error.unwrap_or_else(|| "Invalid skill zip.".into()));
        }
        let name = sanitize_skill_name(&preview.skill_name)?;
        let (base_dir, scope) = if let Some(pp) = project_path.filter(|s| !s.trim().is_empty()) {
            let root = Path::new(pp);
            ensure_git_exclude_soraide(root);
            (root.join(".soraide").join("skills"), "project")
        } else {
            (self.global_skills_dir(), "global")
        };
        let dest = base_dir.join(&name);
        fs::create_dir_all(&dest).map_err(|e| e.to_string())?;
        let f = File::open(zip_path).map_err(|e| e.to_string())?;
        let mut archive = ZipArchive::new(f).map_err(|e| e.to_string())?;
        for i in 0..archive.len().min(200) {
            let Ok(mut entry) = archive.by_index(i) else { continue };
            if entry.is_dir() {
                continue;
            }
            let raw_name = entry.name().to_string();
            let safe_rel = safe_extract_path(&dest, Path::new(&raw_name)).map_err(|e| e.to_string())?;
            if let Some(parent) = safe_rel.parent() {
                fs::create_dir_all(parent).map_err(|e| e.to_string())?;
            }
            let mut buf = Vec::new();
            (&mut entry).take(MAX_AGENT_READ_BYTES).read_to_end(&mut buf).map_err(|e| e.to_string())?;
            fs::write(&safe_rel, &buf).map_err(|e| e.to_string())?;
        }
        // Ensure SKILL.md exists directly inside dest (flatten if zip had a wrapper folder)
        let md_path = dest.join("SKILL.md");
        if !md_path.is_file() {
            fs::write(&md_path, &preview.skill_md_preview).map_err(|e| e.to_string())?;
        }
        Ok(SkillEntry {
            name,
            description: parse_skill_description(&preview.skill_md_preview),
            content: preview.skill_md_preview,
            scope: scope.into(),
            path: md_path.display().to_string(),
        })
    }

    // ---- Chat sessions ----
    pub fn create_session(&self, project_id: &str, project_path: &str, mode: &str) -> Result<AgentSession, String> {
        let ts = now_ms();
        let id = format!("chat_{}_{}", ts, &sha256_bytes(format!("{}{}", project_id, ts).as_bytes())[..6]);
        let session = AgentSession {
            id,
            project_id: project_id.to_string(),
            project_path: project_path.to_string(),
            title: "New chat".into(),
            pinned: false,
            mode: if mode == "plan" { "plan".into() } else { "build".into() },
            created_at_ms: ts,
            updated_at_ms: ts,
            messages: Vec::new(),
            todos: Vec::new(),
            visuals: Vec::new(),
            input_tokens: 0,
            output_tokens: 0,
            estimated_cost_usd: 0.0,
            pending_permission: None,
            pending_plan: None,
            pending_question: None,
        };
        self.save_session(&session)?;
        Ok(session)
    }

    pub fn save_session(&self, session: &AgentSession) -> Result<(), String> {
        let _g = self.lock.lock().unwrap_or_else(|e| e.into_inner());
        let dir = self.sessions_dir();
        fs::create_dir_all(&dir).map_err(|e| e.to_string())?;
        let path = dir.join(format!("{}.json", sanitize_id(&session.id)));
        let json = serde_json::to_string_pretty(session).map_err(|e| e.to_string())?;
        fs::write(path, json).map_err(|e| e.to_string())
    }

    pub fn load_session(&self, session_id: &str) -> Result<AgentSession, String> {
        let _g = self.lock.lock().unwrap_or_else(|e| e.into_inner());
        let path = self.sessions_dir().join(format!("{}.json", sanitize_id(session_id)));
        let raw = fs::read_to_string(&path).map_err(|e| format!("Session not found: {}", e))?;
        serde_json::from_str::<AgentSession>(&raw).map_err(|e| e.to_string())
    }

    pub fn list_sessions(&self, project_id: &str, search: &str) -> Vec<AgentSessionSummary> {
        let _g = self.lock.lock().unwrap_or_else(|e| e.into_inner());
        let Ok(rd) = fs::read_dir(self.sessions_dir()) else { return Vec::new() };
        let q = search.trim().to_ascii_lowercase();
        let mut out = Vec::new();
        for e in rd.flatten() {
            let p = e.path();
            if p.extension().and_then(|s| s.to_str()) != Some("json") {
                continue;
            }
            let Ok(raw) = fs::read_to_string(&p) else { continue };
            let Ok(s) = serde_json::from_str::<AgentSession>(&raw) else { continue };
            if !project_id.is_empty() && s.project_id != project_id {
                continue;
            }
            if !q.is_empty()
                && !s.title.to_ascii_lowercase().contains(&q)
                && !s.messages.iter().any(|m| m.text.to_ascii_lowercase().contains(&q))
            {
                continue;
            }
            out.push(AgentSessionSummary {
                id: s.id,
                project_id: s.project_id,
                title: s.title,
                pinned: s.pinned,
                mode: s.mode,
                message_count: s.messages.len(),
                updated_at_ms: s.updated_at_ms,
            });
        }
        out.sort_by(|a, b| b.pinned.cmp(&a.pinned).then_with(|| b.updated_at_ms.cmp(&a.updated_at_ms)));
        out
    }

    pub fn delete_session(&self, session_id: &str) -> Result<(), String> {
        let _g = self.lock.lock().unwrap_or_else(|e| e.into_inner());
        let path = self.sessions_dir().join(format!("{}.json", sanitize_id(session_id)));
        if path.exists() {
            fs::remove_file(path).map_err(|e| e.to_string())?;
        }
        Ok(())
    }

    pub fn rename_session(&self, session_id: &str, title: &str) -> Result<AgentSession, String> {
        let mut s = self.load_session(session_id)?;
        let t = title.trim();
        if t.is_empty() {
            return Err("Chat title cannot be empty.".into());
        }
        s.title = t.chars().take(80).collect();
        s.updated_at_ms = now_ms();
        self.save_session(&s)?;
        Ok(s)
    }

    pub fn toggle_pin_session(&self, session_id: &str) -> Result<AgentSession, String> {
        let mut s = self.load_session(session_id)?;
        s.pinned = !s.pinned;
        s.updated_at_ms = now_ms();
        self.save_session(&s)?;
        Ok(s)
    }

    pub fn delete_message(&self, session_id: &str, message_id: &str) -> Result<AgentSession, String> {
        let mut s = self.load_session(session_id)?;
        s.messages.retain(|m| m.id != message_id);
        s.updated_at_ms = now_ms();
        self.save_session(&s)?;
        Ok(s)
    }

    pub fn edit_message(&self, session_id: &str, message_id: &str, new_text: &str) -> Result<AgentSession, String> {
        let mut s = self.load_session(session_id)?;
        if let Some(pos) = s.messages.iter().position(|m| m.id == message_id) {
            s.messages[pos].text = new_text.to_string();
            s.messages[pos].timestamp_ms = now_ms();
        }
        s.updated_at_ms = now_ms();
        self.save_session(&s)?;
        Ok(s)
    }

    pub fn set_session_mode(&self, session_id: &str, mode: &str) -> Result<AgentSession, String> {
        let mut s = self.load_session(session_id)?;
        s.mode = if mode == "plan" { "plan".into() } else { "build".into() };
        s.updated_at_ms = now_ms();
        self.save_session(&s)?;
        Ok(s)
    }

    pub fn compact_session(&self, session_id: &str) -> Result<AgentSession, String> {
        let mut s = self.load_session(session_id)?;
        if s.messages.len() <= 4 {
            return Ok(s);
        }
        let keep_tail = 4;
        let cut = s.messages.len() - keep_tail;
        let mut summary_lines = Vec::new();
        for m in &s.messages[..cut] {
            let role = if m.role == "user" { "User" } else { "Assistant" };
            let snippet: String = m.text.chars().take(180).collect::<String>().replace('\n', " ");
            summary_lines.push(format!("- {}: {}", role, snippet));
        }
        let mut tail = s.messages.split_off(cut);
        let summary_msg = ChatMessage {
            id: format!("compact_{}", now_ms()),
            role: "system".into(),
            text: format!(
                "Conversation compacted ({} earlier messages summarized):\n{}",
                cut,
                summary_lines.into_iter().take(20).collect::<Vec<_>>().join("\n")
            ),
            reasoning: String::new(),
            tool_steps: Vec::new(),
            attachments: Vec::new(),
            timestamp_ms: now_ms(),
        };
        s.messages = Vec::with_capacity(tail.len() + 1);
        s.messages.push(summary_msg);
        s.messages.append(&mut tail);
        s.input_tokens = estimate_session_tokens(&s);
        s.updated_at_ms = now_ms();
        self.save_session(&s)?;
        Ok(s)
    }
}

pub fn estimate_session_tokens(s: &AgentSession) -> usize {
    let chars: usize = s
        .messages
        .iter()
        .map(|m| m.text.len() + m.reasoning.len() + m.tool_steps.iter().map(|t| t.output.len() + t.args_json.len()).sum::<usize>())
        .sum();
    (chars / 4).max(1)
}

// ---- Change Review Ledger (per project, hunk-by-hunk keep/undo) ----

fn ledger_path(project_path: &Path) -> PathBuf {
    project_path.join(".soraide").join("agent_changes").join("ledger.json")
}

pub fn load_change_ledger(project_path: &str) -> Vec<AgentFileChange> {
    fs::read_to_string(ledger_path(Path::new(project_path)))
        .ok()
        .and_then(|s| serde_json::from_str::<Vec<AgentFileChange>>(&s).ok())
        .unwrap_or_default()
}

pub fn save_change_ledger(project_path: &str, items: &[AgentFileChange]) -> Result<(), String> {
    let root = Path::new(project_path);
    ensure_git_exclude_soraide(root);
    let lp = ledger_path(root);
    if let Some(parent) = lp.parent() {
        fs::create_dir_all(parent).map_err(|e| e.to_string())?;
    }
    fs::write(lp, serde_json::to_string_pretty(items).map_err(|e| e.to_string())?)
        .map_err(|e| e.to_string())
}

pub fn record_agent_change(
    project_path: &str,
    rel_path: &str,
    old_rel_path: Option<&str>,
    op: &str,
    before_exists: bool,
    after_exists: bool,
    before_content: &str,
    after_content: &str,
) -> Result<AgentFileChange, String> {
    let mut list = load_change_ledger(project_path);
    let diff = unified_line_diff(
        &format!("a/{}", old_rel_path.unwrap_or(rel_path)),
        &format!("b/{}", rel_path),
        before_content,
        after_content,
    );
    let hunks = parse_diff_hunks(&diff);
    let norm_rel = rel_path.replace('\\', "/");

    // Merge consecutive pending edits to the same file so review shows full delta against pre-agent state.
    if let Some(existing) = list.iter_mut().find(|c| c.rel_path == norm_rel && c.status == "pending") {
        existing.after_exists = after_exists;
        existing.after_content = after_content.to_string();
        existing.diff = unified_line_diff(
            &format!("a/{}", existing.old_rel_path.as_deref().unwrap_or(&existing.rel_path)),
            &format!("b/{}", existing.rel_path),
            &existing.before_content,
            &existing.after_content,
        );
        existing.hunks = parse_diff_hunks(&existing.diff);
        existing.timestamp_ms = now_ms();
        let cloned = existing.clone();
        save_change_ledger(project_path, &list)?;
        return Ok(cloned);
    }

    let id = format!(
        "chg_{}_{}",
        now_ms(),
        &sha256_bytes(format!("{}:{}", norm_rel, now_ms()).as_bytes())[..6]
    );
    let entry = AgentFileChange {
        id,
        rel_path: norm_rel,
        old_rel_path: old_rel_path.map(|s| s.replace('\\', "/")),
        op: op.to_string(),
        before_exists,
        after_exists,
        before_content: before_content.to_string(),
        after_content: after_content.to_string(),
        diff,
        hunks,
        status: "pending".into(),
        timestamp_ms: now_ms(),
    };
    list.push(entry.clone());
    const MAX_CHANGE_ENTRIES: usize = 100;
    if list.len() > MAX_CHANGE_ENTRIES {
        let drop = list.len() - MAX_CHANGE_ENTRIES;
        list.drain(0..drop);
    }
    save_change_ledger(project_path, &list)?;
    Ok(entry)
}

pub fn apply_change_action(
    project_path: &str,
    change_id: &str,
    action: &str, // "keep_file" | "undo_file" | "keep_hunk" | "undo_hunk"
    hunk_index: Option<usize>,
) -> Result<Vec<AgentFileChange>, String> {
    let root = Path::new(project_path);
    let mut list = load_change_ledger(project_path);
    let Some(pos) = list.iter().position(|c| c.id == change_id) else {
        return Err("Change entry not found.".into());
    };
    let chg = &mut list[pos];

    match action {
        "keep_file" => {
            chg.status = "kept".into();
            for h in &mut chg.hunks {
                h.status = "kept".into();
            }
        }
        "undo_file" => {
            let abs = resolve_project_path(root, &chg.rel_path)?;
            if abs.is_file() {
                if let Ok(cur) = fs::read(&abs) {
                    let _ = record_history_bytes(root, &chg.rel_path, &cur, "agent_undo");
                }
            }
            if chg.op == "move" {
                if let Some(old_rel) = &chg.old_rel_path {
                    let old_abs = resolve_project_path(root, old_rel)?;
                    if let Some(p) = old_abs.parent() {
                        let _ = fs::create_dir_all(p);
                    }
                    fs::write(&old_abs, &chg.before_content).map_err(|e| e.to_string())?;
                }
                if abs.is_file() {
                    let _ = fs::remove_file(&abs);
                }
            } else if chg.before_exists {
                if let Some(p) = abs.parent() {
                    let _ = fs::create_dir_all(p);
                }
                fs::write(&abs, &chg.before_content).map_err(|e| e.to_string())?;
            } else if abs.is_file() {
                let _ = fs::remove_file(&abs);
            }
            chg.status = "undone".into();
            for h in &mut chg.hunks {
                h.status = "undone".into();
            }
        }
        "keep_hunk" => {
            let idx = hunk_index.ok_or("Missing hunk index.")?;
            if let Some(h) = chg.hunks.get_mut(idx) {
                h.status = "kept".into();
            }
            refresh_change_status(chg);
        }
        "undo_hunk" => {
            let idx = hunk_index.ok_or("Missing hunk index.")?;
            let abs = resolve_project_path(root, &chg.rel_path)?;
            let current = fs::read_to_string(&abs).unwrap_or_default();
            if !current.is_empty() {
                let _ = record_history_bytes(root, &chg.rel_path, current.as_bytes(), "agent_undo_hunk");
            }
            if let Some(h) = chg.hunks.get(idx).cloned() {
                let patched = revert_single_hunk(&current, &h);
                if let Some(p) = abs.parent() {
                    let _ = fs::create_dir_all(p);
                }
                fs::write(&abs, patched).map_err(|e| e.to_string())?;
                if let Some(hm) = chg.hunks.get_mut(idx) {
                    hm.status = "undone".into();
                }
            }
            refresh_change_status(chg);
        }
        _ => return Err("Invalid review action.".into()),
    }

    save_change_ledger(project_path, &list)?;
    Ok(list)
}

pub fn apply_all_changes_action(project_path: &str, action: &str) -> Result<Vec<AgentFileChange>, String> {
    let list = load_change_ledger(project_path);
    let ids: Vec<String> = list
        .iter()
        .filter(|c| c.status == "pending" || c.status == "partial")
        .map(|c| c.id.clone())
        .collect();
    let single = if action == "keep_all" { "keep_file" } else { "undo_file" };
    for id in ids {
        apply_change_action(project_path, &id, single, None)?;
    }
    Ok(load_change_ledger(project_path))
}

fn refresh_change_status(chg: &mut AgentFileChange) {
    if chg.hunks.is_empty() {
        return;
    }
    let kept = chg.hunks.iter().filter(|h| h.status == "kept").count();
    let undone = chg.hunks.iter().filter(|h| h.status == "undone").count();
    let total = chg.hunks.len();
    chg.status = if kept == total {
        "kept".into()
    } else if undone == total {
        "undone".into()
    } else if kept + undone > 0 {
        "partial".into()
    } else {
        "pending".into()
    };
}

pub fn parse_diff_hunks(diff: &str) -> Vec<DiffHunk> {
    let mut hunks = Vec::new();
    let mut cur: Option<DiffHunk> = None;
    for line in diff.lines() {
        if line.starts_with("@@ ") {
            if let Some(h) = cur.take() {
                hunks.push(h);
            }
            let (os, oc, ns, nc) = parse_hunk_header(line);
            cur = Some(DiffHunk {
                index: hunks.len(),
                header: line.to_string(),
                old_start: os,
                old_count: oc,
                new_start: ns,
                new_count: nc,
                lines: Vec::new(),
                status: "pending".into(),
            });
        } else if let Some(ref mut h) = cur {
            h.lines.push(line.to_string());
        }
    }
    if let Some(h) = cur {
        hunks.push(h);
    }
    hunks
}

fn parse_hunk_header(header: &str) -> (usize, usize, usize, usize) {
    // Format: @@ -1,3 +1,4 @@
    let inner = header.trim_start_matches("@@ ").split(" @@").next().unwrap_or("");
    let mut parts = inner.split_whitespace();
    let old = parts.next().unwrap_or("-1,0").trim_start_matches('-');
    let new = parts.next().unwrap_or("+1,0").trim_start_matches('+');
    let parse_pair = |p: &str| -> (usize, usize) {
        let mut it = p.split(',');
        let s = it.next().and_then(|x| x.parse::<usize>().ok()).unwrap_or(1);
        let c = it.next().and_then(|x| x.parse::<usize>().ok()).unwrap_or(1);
        (s, c)
    };
    let (os, oc) = parse_pair(old);
    let (ns, nc) = parse_pair(new);
    (os, oc, ns, nc)
}

fn revert_single_hunk(current: &str, hunk: &DiffHunk) -> String {
    let had_trailing_nl = current.ends_with('\n');
    let mut lines: Vec<String> = current.lines().map(String::from).collect();
    let mut new_block = Vec::new();
    let mut old_block = Vec::new();
    for l in &hunk.lines {
        if let Some(rest) = l.strip_prefix('+') {
            new_block.push(rest.to_string());
        } else if let Some(rest) = l.strip_prefix('-') {
            old_block.push(rest.to_string());
        } else if let Some(rest) = l.strip_prefix(' ') {
            new_block.push(rest.to_string());
            old_block.push(rest.to_string());
        }
    }
    // Search near expected line first, then whole file.
    let hint = hunk.new_start.saturating_sub(1);
    let found = find_slice(&lines, &new_block, hint).or_else(|| find_slice(&lines, &new_block, 0));
    if let Some(pos) = found {
        lines.splice(pos..pos + new_block.len(), old_block);
    }
    let mut out = lines.join("\n");
    if had_trailing_nl && !out.is_empty() {
        out.push('\n');
    }
    out
}

fn find_slice(haystack: &[String], needle: &[String], start_hint: usize) -> Option<usize> {
    if needle.is_empty() {
        return Some(start_hint.min(haystack.len()));
    }
    if needle.len() > haystack.len() {
        return None;
    }
    for i in start_hint..=haystack.len() - needle.len() {
        if haystack[i..i + needle.len()] == *needle {
            return Some(i);
        }
    }
    None
}

fn sanitize_skill_name(raw: &str) -> Result<String, String> {
    let slug: String = raw
        .trim()
        .to_ascii_lowercase()
        .chars()
        .map(|c| if c.is_ascii_alphanumeric() || c == '-' || c == '_' { c } else { '-' })
        .collect();
    let clean = slug.trim_matches('-').to_string();
    if clean.is_empty() {
        return Err("Skill name cannot be empty.".into());
    }
    Ok(clean)
}

fn sanitize_id(raw: &str) -> String {
    raw.chars()
        .filter(|c| c.is_ascii_alphanumeric() || *c == '_' || *c == '-')
        .collect()
}

fn parse_yaml_field(md: &str, key: &str) -> Option<String> {
    let trimmed = md.trim_start();
    if !trimmed.starts_with("---") {
        return None;
    }
    let rest = &trimmed[3..];
    let end = rest.find("---")?;
    let front = &rest[..end];
    let prefix = format!("{}:", key);
    for line in front.lines() {
        let l = line.trim();
        if let Some(v) = l.strip_prefix(&prefix) {
            let val = v.trim().trim_matches('"').trim_matches('\'');
            if !val.is_empty() {
                return Some(val.to_string());
            }
        }
    }
    None
}

fn parse_skill_description(md: &str) -> String {
    if let Some(d) = parse_yaml_field(md, "description") {
        return d;
    }
    md.lines()
        .map(|l| l.trim().trim_start_matches('#').trim())
        .find(|l| !l.is_empty() && *l != "---")
        .unwrap_or("Custom skill")
        .chars()
        .take(120)
        .collect()
}

pub fn serialize_settings_map(m: &BTreeMap<String, String>) -> String {
    serde_json::to_string(m).unwrap_or_else(|_| "{}".into())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn provider_catalog_and_settings_defaults_are_safe() {
        let cats = provider_catalog();
        for id in ["anthropic", "openai", "gemini", "openrouter", "deepseek", "groq", "mistral", "ollama", "lmstudio", "custom_openai", "custom_anthropic"] {
            assert!(cats.iter().any(|p| p.id == id), "missing provider {}", id);
        }
        let def = AgentSettings::default();
        assert!(!def.run_commands_without_asking);
        assert!(!def.delete_without_asking);
        assert_eq!(def.auto_compact_pct, 80);
        assert_eq!(def.reasoning_level, "auto");
    }

    #[test]
    fn session_crud_compact_and_change_review_undo() {
        let base = std::env::temp_dir().join(format!("sora_ag_store_{}", std::process::id()));
        let _ = fs::remove_dir_all(&base);
        let files = base.join("files");
        let proj = base.join("proj");
        fs::create_dir_all(&files).unwrap();
        fs::create_dir_all(&proj).unwrap();

        let store = AgentStore::new(files);
        let mut s = store.create_session("p1", &proj.display().to_string(), "build").unwrap();
        for i in 0..8 {
            s.messages.push(ChatMessage {
                id: format!("m{}", i),
                role: if i % 2 == 0 { "user".into() } else { "assistant".into() },
                text: format!("message {}", i),
                reasoning: String::new(),
                tool_steps: vec![],
                attachments: vec![],
                timestamp_ms: now_ms(),
            });
        }
        store.save_session(&s).unwrap();
        let compacted = store.compact_session(&s.id).unwrap();
        assert_eq!(compacted.messages.len(), 5);
        assert!(compacted.messages[0].text.contains("summarized"));

        let f = proj.join("Main.kt");
        fs::write(&f, "line1\nline2-new\nline3\n").unwrap();
        record_agent_change(
            &proj.display().to_string(),
            "Main.kt",
            None,
            "edit",
            true,
            true,
            "line1\nline2-old\nline3\n",
            "line1\nline2-new\nline3\n",
        )
        .unwrap();
        let ledger = apply_all_changes_action(&proj.display().to_string(), "undo_all").unwrap();
        assert_eq!(ledger[0].status, "undone");
        assert_eq!(fs::read_to_string(&f).unwrap(), "line1\nline2-old\nline3\n");

        let sk = store.save_skill("My Skill", "Test desc", "Do X cleanly", Some(&proj.display().to_string())).unwrap();
        assert_eq!(sk.scope, "project");
        assert!(store.list_skills(Some(&proj.display().to_string())).iter().any(|x| x.name == "my-skill"));

        let _ = fs::remove_dir_all(&base);
    }
}
