use serde::{Deserialize, Serialize};
use std::collections::VecDeque;
use std::sync::Mutex;
use std::time::{SystemTime, UNIX_EPOCH};

const MAX_EVENTS: usize = 250;

#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq)]
#[serde(rename_all = "snake_case")]
pub enum Severity {
    Info,
    Warn,
    Error,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct DiagnosticEvent {
    pub id: u64,
    pub timestamp_ms: u64,
    pub severity: Severity,
    pub category: String,
    pub message: String,
    pub recovery_hint: Option<String>,
}

pub struct DiagnosticsLog {
    inner: Mutex<DiagnosticsInner>,
}

struct DiagnosticsInner {
    next_id: u64,
    events: VecDeque<DiagnosticEvent>,
}

impl Default for DiagnosticsLog {
    fn default() -> Self {
        Self::new()
    }
}

impl DiagnosticsLog {
    pub fn new() -> Self {
        Self {
            inner: Mutex::new(DiagnosticsInner {
                next_id: 1,
                events: VecDeque::with_capacity(MAX_EVENTS),
            }),
        }
    }

    pub fn record(
        &self,
        severity: Severity,
        category: impl Into<String>,
        message: impl AsRef<str>,
        recovery_hint: Option<&str>,
    ) -> DiagnosticEvent {
        let now_ms = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .map(|d| d.as_millis() as u64)
            .unwrap_or(0);
        let safe_msg = redact_secrets(message.as_ref());
        let safe_hint = recovery_hint.map(redact_secrets);

        let mut guard = self.inner.lock().unwrap_or_else(|e| e.into_inner());
        let id = guard.next_id;
        guard.next_id += 1;
        let event = DiagnosticEvent {
            id,
            timestamp_ms: now_ms,
            severity,
            category: category.into(),
            message: safe_msg,
            recovery_hint: safe_hint,
        };
        if guard.events.len() >= MAX_EVENTS {
            guard.events.pop_front();
        }
        guard.events.push_back(event.clone());
        event
    }

    pub fn snapshot(&self, severity_filter: Option<Severity>) -> Vec<DiagnosticEvent> {
        let guard = self.inner.lock().unwrap_or_else(|e| e.into_inner());
        guard
            .events
            .iter()
            .rev()
            .filter(|e| severity_filter.map(|f| e.severity == f).unwrap_or(true))
            .cloned()
            .collect()
    }

    pub fn count(&self) -> usize {
        let guard = self.inner.lock().unwrap_or_else(|e| e.into_inner());
        guard.events.len()
    }

    pub fn clear(&self) {
        let mut guard = self.inner.lock().unwrap_or_else(|e| e.into_inner());
        guard.events.clear();
    }

    pub fn export_text(&self) -> String {
        let events = self.snapshot(None);
        if events.is_empty() {
            return "No diagnostic events recorded.".to_string();
        }
        let mut out = String::new();
        for ev in events.iter().rev() {
            let sev = match ev.severity {
                Severity::Info => "INFO",
                Severity::Warn => "WARN",
                Severity::Error => "ERROR",
            };
            out.push_str(&format!("[{}] [{}] [{}] {}\n", ev.timestamp_ms, sev, ev.category, ev.message));
            if let Some(hint) = &ev.recovery_hint {
                out.push_str(&format!("  Hint: {}\n", hint));
            }
        }
        out
    }
}

/// Redacts common API keys, tokens, credentials in URLs, and key=value secret assignments.
pub fn redact_secrets(input: &str) -> String {
    let mut text = redact_url_userinfo(input);
    text = redact_bearer_tokens(&text);
    text = redact_kv_secrets(&text);
    text = redact_prefixed_tokens(&text);
    text
}

fn is_token_char(b: u8) -> bool {
    b.is_ascii_alphanumeric() || matches!(b, b'_' | b'-' | b'.' | b'+' | b'/' | b'=')
}

fn redact_url_userinfo(input: &str) -> String {
    let mut out = String::with_capacity(input.len());
    let mut rest = input;
    while let Some(scheme_pos) = rest.find("://") {
        let after_scheme = scheme_pos + 3;
        out.push_str(&rest[..after_scheme]);
        let tail = &rest[after_scheme..];
        // Authority ends at '/', '?', '#', whitespace, or quote
        let auth_end = tail
            .find(|c: char| c == '/' || c == '?' || c == '#' || c.is_whitespace() || c == '"' || c == '\'')
            .unwrap_or(tail.len());
        let authority = &tail[..auth_end];
        if let Some(at_pos) = authority.rfind('@') {
            out.push_str("[REDACTED]@");
            out.push_str(&authority[at_pos + 1..]);
        } else {
            out.push_str(authority);
        }
        rest = &tail[auth_end..];
    }
    out.push_str(rest);
    out
}

fn redact_bearer_tokens(input: &str) -> String {
    let lower = input.to_ascii_lowercase();
    let needle = "bearer ";
    let mut out = String::with_capacity(input.len());
    let mut cursor = 0;
    while let Some(rel) = lower[cursor..].find(needle) {
        let start = cursor + rel;
        let val_start = start + needle.len();
        out.push_str(&input[cursor..val_start]);
        let bytes = input.as_bytes();
        let mut end = val_start;
        while end < bytes.len() && is_token_char(bytes[end]) {
            end += 1;
        }
        if end > val_start {
            out.push_str("[REDACTED]");
        }
        cursor = end;
    }
    out.push_str(&input[cursor..]);
    out
}

fn redact_kv_secrets(input: &str) -> String {
    const KEYS: &[&str] = &[
        "api_key",
        "apikey",
        "x-api-key",
        "authorization",
        "password",
        "passwd",
        "secret",
        "access_token",
        "refresh_token",
        "auth_token",
        "storepassword",
        "keypassword",
    ];
    let lower = input.to_ascii_lowercase();
    let mut out = String::with_capacity(input.len());
    let mut cursor = 0;
    while cursor < input.len() {
        let mut next_match: Option<(usize, usize)> = None;
        for key in KEYS {
            if let Some(rel) = lower[cursor..].find(key) {
                let pos = cursor + rel;
                // Ensure key starts at a boundary so "monkeypassword" isn't falsely matched
                let before_ok = pos == 0
                    || !input.as_bytes()[pos - 1].is_ascii_alphanumeric();
                if !before_ok {
                    continue;
                }
                let after_key = pos + key.len();
                let sep_tail = &input[after_key..];
                let trimmed_len = sep_tail.len() - sep_tail.trim_start_matches(' ').len();
                let after_spaces = after_key + trimmed_len;
                if let Some(sep) = input.as_bytes().get(after_spaces) {
                    if *sep == b'=' || *sep == b':' {
                        let cand = (pos, after_spaces + 1);
                        if next_match.map(|m| pos < m.0).unwrap_or(true) {
                            next_match = Some(cand);
                        }
                    }
                }
            }
        }
        let Some((_key_start, mut val_start)) = next_match else {
            out.push_str(&input[cursor..]);
            break;
        };
        let bytes = input.as_bytes();
        while val_start < bytes.len() && (bytes[val_start] == b' ' || bytes[val_start] == b'"' || bytes[val_start] == b'\'') {
            val_start += 1;
        }
        // Keep auth scheme readable when bearer token was already redacted
        if input[val_start..].len() >= 7
            && input[val_start..val_start + 7].eq_ignore_ascii_case("bearer ")
        {
            val_start += 7;
        }
        out.push_str(&input[cursor..val_start]);
        let mut end = val_start;
        while end < bytes.len()
            && !bytes[end].is_ascii_whitespace()
            && !matches!(bytes[end], b'"' | b'\'' | b',' | b';' | b'&' | b'}' | b')')
        {
            end += 1;
        }
        if end > val_start {
            out.push_str("[REDACTED]");
        }
        cursor = end;
    }
    out
}

fn redact_prefixed_tokens(input: &str) -> String {
    const PREFIXES: &[&str] = &[
        "github_pat_",
        "ghp_",
        "gho_",
        "ghu_",
        "ghs_",
        "sk-ant-",
        "sk-proj-",
        "sk-",
        "AIza",
        "glpat-",
        "xoxb-",
        "xoxp-",
    ];
    let mut out = String::with_capacity(input.len());
    let mut cursor = 0;
    let bytes = input.as_bytes();
    while cursor < bytes.len() {
        let mut found: Option<(usize, &str)> = None;
        for prefix in PREFIXES {
            if let Some(rel) = input[cursor..].find(prefix) {
                let pos = cursor + rel;
                let before_ok = pos == 0 || !bytes[pos - 1].is_ascii_alphanumeric();
                if before_ok && found.map(|f| pos < f.0).unwrap_or(true) {
                    found = Some((pos, prefix));
                }
            }
        }
        let Some((pos, prefix)) = found else {
            out.push_str(&input[cursor..]);
            break;
        };
        let mut end = pos + prefix.len();
        while end < bytes.len() && is_token_char(bytes[end]) {
            end += 1;
        }
        let token_len = end - pos;
        // Require realistic secret length to avoid redacting short prose like "sk-1"
        if token_len >= prefix.len() + 12 {
            out.push_str(&input[cursor..pos]);
            out.push_str("[REDACTED]");
        } else {
            out.push_str(&input[cursor..end]);
        }
        cursor = end;
    }
    out
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn redacts_common_secrets() {
        let raw = "Cloning https://user:ghp_1234567890abcdef1234@github.com/org/repo.git Authorization: Bearer eyJhbGciOiJIUzI1NiJ9.abc password=supersecret api_key=\"sk-proj-abcdef12345678901234\"";
        let clean = redact_secrets(raw);
        assert!(!clean.contains("ghp_1234567890"));
        assert!(!clean.contains("eyJhbGciOiJIUzI1NiJ9"));
        assert!(!clean.contains("supersecret"));
        assert!(!clean.contains("sk-proj-abcdef"));
        assert!(clean.contains("https://[REDACTED]@github.com/org/repo.git"));
        assert!(clean.contains("Bearer [REDACTED]"));
    }

    #[test]
    fn keeps_normal_text_intact() {
        let line = "Ubuntu 24.04.5 LTS extracted 4120 files in 6.2s";
        assert_eq!(redact_secrets(line), line);
    }

    #[test]
    fn ring_buffer_caps_and_filters() {
        let log = DiagnosticsLog::new();
        for i in 0..260 {
            let sev = if i % 2 == 0 { Severity::Info } else { Severity::Error };
            log.record(sev, "test", format!("event {}", i), Some("retry"));
        }
        assert_eq!(log.count(), MAX_EVENTS);
        let errs = log.snapshot(Some(Severity::Error));
        assert!(!errs.is_empty());
        assert!(errs.iter().all(|e| e.severity == Severity::Error));
        log.clear();
        assert_eq!(log.count(), 0);
    }
}
