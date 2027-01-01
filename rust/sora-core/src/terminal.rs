use crate::config::TerminalColorScheme;
use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct QuickCommand {
    pub id: String,
    pub group: String,
    pub title: String,
    pub description: String,
    pub command: String,
    pub note: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct TerminalPalette {
    pub id: String,
    pub name: String,
    pub background: String,
    pub foreground: String,
    pub cursor: String,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct TerminalSessionInfo {
    pub id: u64,
    pub title: String,
    pub cwd: String,
}

/// Official quick-command catalog grouped per master prompt section 9:
/// Get ready, AI coding tools (verified official install commands), and Handy.
pub fn quick_commands() -> Vec<QuickCommand> {
    vec![
        // Get ready
        QuickCommand {
            id: "basic_tools".into(),
            group: "get_ready".into(),
            title: "Basic tools".into(),
            description: "Install curl, CA certificates, git, unzip, and xz-utils first.".into(),
            command: "apt-get update && apt-get install -y curl ca-certificates git unzip xz-utils".into(),
            note: Some("Run this before installing any AI CLI or downloading tools.".into()),
        },
        QuickCommand {
            id: "update_system".into(),
            group: "get_ready".into(),
            title: "Update packages".into(),
            description: "Refresh apt index and upgrade installed Ubuntu packages.".into(),
            command: "apt-get update && apt-get upgrade -y".into(),
            note: None,
        },
        QuickCommand {
            id: "install_node".into(),
            group: "get_ready".into(),
            title: "Node.js & npm".into(),
            description: "Install Node.js and npm (required for npm-based CLI tools like Codex CLI).".into(),
            command: "apt-get update && apt-get install -y nodejs npm".into(),
            note: Some("On Ubuntu 24.04, consider NodeSource if a tool needs Node 20+.".into()),
        },
        QuickCommand {
            id: "system_info".into(),
            group: "get_ready".into(),
            title: "System info".into(),
            description: "Check Ubuntu release, kernel, architecture, memory, and free space.".into(),
            command: "grep PRETTY_NAME /etc/os-release && uname -a && free -h && df -h /".into(),
            note: None,
        },
        // AI coding tools (official install commands checked against live docs)
        QuickCommand {
            id: "claude_code".into(),
            group: "ai_tools".into(),
            title: "Claude Code".into(),
            description: "Anthropic's official terminal coding agent.".into(),
            command: "curl -fsSL https://claude.ai/install.sh | bash".into(),
            note: Some("Verified from code.claude.com/docs/en/quickstart. Requires Basic tools.".into()),
        },
        QuickCommand {
            id: "opencode".into(),
            group: "ai_tools".into(),
            title: "OpenCode".into(),
            description: "Open-source terminal coding agent (Anomaly).".into(),
            command: "curl -fsSL https://opencode.ai/v2/install | bash".into(),
            note: Some("Verified from github.com/anomalyco/opencode. Requires Basic tools.".into()),
        },
        QuickCommand {
            id: "codex_cli".into(),
            group: "ai_tools".into(),
            title: "Codex CLI".into(),
            description: "OpenAI's terminal coding agent via npm.".into(),
            command: "npm install -g @openai/codex".into(),
            note: Some("Verified from github.com/openai/codex. Install Node.js & npm first.".into()),
        },
        QuickCommand {
            id: "antigravity_cli".into(),
            group: "ai_tools".into(),
            title: "Antigravity CLI".into(),
            description: "Google Antigravity terminal agent (agy).".into(),
            command: "curl -fsSL https://antigravity.google/cli/install.sh | bash".into(),
            note: Some("Verified from antigravity.google/docs/getting-started/. Installs ~/.local/bin/agy.".into()),
        },
        // Handy
        QuickCommand {
            id: "list_home".into(),
            group: "handy".into(),
            title: "List home folder".into(),
            description: "Show all files including hidden dotfiles in /root.".into(),
            command: "ls -la ~".into(),
            note: None,
        },
        QuickCommand {
            id: "disk_usage".into(),
            group: "handy".into(),
            title: "Disk usage".into(),
            description: "Inspect space used by /root, /tmp, and apt cache.".into(),
            command: "du -sh /root /tmp /var/cache/apt 2>/dev/null".into(),
            note: None,
        },
        QuickCommand {
            id: "clean_apt".into(),
            group: "handy".into(),
            title: "Clean apt cache".into(),
            description: "Free storage by removing cached .deb packages and package lists.".into(),
            command: "apt-get clean && rm -rf /var/lib/apt/lists/*".into(),
            note: None,
        },
        QuickCommand {
            id: "processes".into(),
            group: "handy".into(),
            title: "Running processes".into(),
            description: "List active processes inside the Linux environment.".into(),
            command: "ps aux".into(),
            note: None,
        },
        QuickCommand {
            id: "net_check".into(),
            group: "handy".into(),
            title: "Test Ubuntu network".into(),
            description: "Check HTTPS connectivity to ports.ubuntu.com from inside PRoot.".into(),
            command: "curl -fsSI https://ports.ubuntu.com | head -n 5".into(),
            note: None,
        },
    ]
}

pub fn terminal_palettes() -> Vec<TerminalPalette> {
    vec![
        TerminalPalette {
            id: "midnight".into(),
            name: "Midnight".into(),
            background: "#0B1020".into(),
            foreground: "#E6ECFF".into(),
            cursor: "#93BAFD".into(),
        },
        TerminalPalette {
            id: "true_black".into(),
            name: "True black".into(),
            background: "#000000".into(),
            foreground: "#F2F4F8".into(),
            cursor: "#FFFFFF".into(),
        },
        TerminalPalette {
            id: "dracula".into(),
            name: "Dracula".into(),
            background: "#1E1F29".into(),
            foreground: "#F8F8F2".into(),
            cursor: "#BD93F9".into(),
        },
        TerminalPalette {
            id: "solarized_dark".into(),
            name: "Solarized Dark".into(),
            background: "#002B36".into(),
            foreground: "#93A1A1".into(),
            cursor: "#2AA198".into(),
        },
        TerminalPalette {
            id: "light_paper".into(),
            name: "Paper Light".into(),
            background: "#FAFBFD".into(),
            foreground: "#1B2432".into(),
            cursor: "#2B5FB8".into(),
        },
    ]
}

pub fn palette_for(scheme: TerminalColorScheme) -> TerminalPalette {
    let key = match scheme {
        TerminalColorScheme::Midnight => "midnight",
        TerminalColorScheme::TrueBlack => "true_black",
        TerminalColorScheme::Dracula => "dracula",
        TerminalColorScheme::SolarizedDark => "solarized_dark",
        TerminalColorScheme::LightPaper => "light_paper",
    };
    terminal_palettes()
        .into_iter()
        .find(|p| p.id == key)
        .unwrap()
}

/// Validates a quick-command or typed insert text (rejects NUL bytes).
pub fn sanitize_terminal_payload(text: &str, append_enter: bool) -> Result<String, String> {
    if text.contains('\0') {
        return Err("Terminal input must not contain NUL bytes".to_string());
    }
    if append_enter {
        Ok(format!("{}\r", text))
    } else {
        Ok(text.to_string())
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn quick_commands_cover_all_required_groups_and_ai_clis() {
        let cmds = quick_commands();
        assert!(cmds.iter().any(|c| c.group == "get_ready" && c.id == "basic_tools"));
        assert!(cmds.iter().any(|c| c.group == "handy"));
        for required_ai in ["claude_code", "opencode", "codex_cli", "antigravity_cli"] {
            assert!(cmds.iter().any(|c| c.group == "ai_tools" && c.id == required_ai));
        }
    }

    #[test]
    fn sanitize_rejects_nul_and_appends_cr_for_run() {
        assert!(sanitize_terminal_payload("ls\0-la", true).is_err());
        assert_eq!(sanitize_terminal_payload("ls -la", false).unwrap(), "ls -la");
        assert_eq!(sanitize_terminal_payload("ls -la", true).unwrap(), "ls -la\r");
    }
}
