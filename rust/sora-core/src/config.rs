use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq, Default)]
#[serde(rename_all = "snake_case")]
pub enum ThemeMode {
    #[default]
    System,
    Light,
    Dark,
}

#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq, Default)]
#[serde(rename_all = "snake_case")]
pub enum AccentColor {
    Amber,
    #[default]
    Blue,
    Green,
    Rose,
    Teal,
    Violet,
}

#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq, Default)]
#[serde(rename_all = "snake_case")]
pub enum CornerStyle {
    Sharp,
    #[default]
    Normal,
    Round,
}

#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq, Default)]
#[serde(rename_all = "snake_case")]
pub enum AnimationLevel {
    #[default]
    Full,
    Reduced,
    Off,
}

#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq, Default)]
#[serde(rename_all = "snake_case")]
pub enum ApkDialogStyle {
    Compact,
    #[default]
    Detail,
    Hero,
}

#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq, Eq, Default)]
#[serde(rename_all = "snake_case")]
pub enum TerminalColorScheme {
    #[default]
    Midnight,
    TrueBlack,
    Dracula,
    SolarizedDark,
    LightPaper,
}

/// Complete Phase 1–2 user settings validated and normalized by Rust.
#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct AppConfig {
    pub onboarded: bool,
    pub theme_mode: ThemeMode,
    pub true_black: bool,
    pub dynamic_color: bool,
    pub accent: AccentColor,
    pub corners: CornerStyle,
    pub text_scale: f32,
    pub animations: AnimationLevel,
    pub predictive_back: bool,
    pub apk_dialog_style: ApkDialogStyle,
    pub terminal_font_sp: u32,
    pub terminal_scheme: TerminalColorScheme,
    pub fast_proot: bool,
    #[serde(default = "default_true")]
    pub gradle_warmup: bool,
    #[serde(default)]
    pub gradle_config_cache: bool,
    #[serde(default = "default_true")]
    pub skip_release_lint: bool,
    #[serde(default = "default_true")]
    pub kotlin_in_process: bool,
}

fn default_true() -> bool {
    true
}

impl Default for AppConfig {
    fn default() -> Self {
        Self {
            onboarded: false,
            theme_mode: ThemeMode::System,
            true_black: false,
            dynamic_color: false,
            accent: AccentColor::Blue,
            corners: CornerStyle::Normal,
            text_scale: 1.0,
            animations: AnimationLevel::Full,
            predictive_back: true,
            apk_dialog_style: ApkDialogStyle::Detail,
            terminal_font_sp: 14,
            terminal_scheme: TerminalColorScheme::Midnight,
            fast_proot: false,
            gradle_warmup: true,
            gradle_config_cache: false,
            skip_release_lint: true,
            kotlin_in_process: true,
        }
    }
}

impl AppConfig {
    /// Clamps numeric preferences to safe UI ranges.
    pub fn normalize(mut self) -> Self {
        if !self.text_scale.is_finite() {
            self.text_scale = 1.0;
        }
        self.text_scale = (self.text_scale.clamp(0.85, 1.4) * 100.0).round() / 100.0;
        self.terminal_font_sp = self.terminal_font_sp.clamp(9, 28);
        self
    }

    pub fn from_json_normalized(raw: &str) -> Result<Self, serde_json::Error> {
        let parsed: Self = serde_json::from_str(raw)?;
        Ok(parsed.normalize())
    }
}

/// Complete Section 11 Editor settings validated and normalized by Rust.
#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct EditorConfig {
    pub theme: String,        // "follow_app", "dark", "light", "dracula", "monokai"
    pub font_family: String,  // "mono", "sans", "serif"
    pub font_size_sp: u32,
    pub line_height: f32,
    pub ligatures: bool,
    pub word_wrap: bool,
    pub pin_line_numbers: bool,
    pub pinch_zoom: bool,
    pub indent_guides: bool,
    pub show_whitespace: bool,
    pub highlight_current_line: bool,
    pub highlight_brackets: bool,
    pub tab_width: u32,
    pub action_bar_items: Vec<String>,
    #[serde(default)]
    pub lsp_enabled: bool,
    #[serde(default)]
    pub custom_snippets_json: String,
}

impl Default for EditorConfig {
    fn default() -> Self {
        Self {
            theme: "follow_app".into(),
            font_family: "mono".into(),
            font_size_sp: 14,
            line_height: 1.35,
            ligatures: true,
            word_wrap: false,
            pin_line_numbers: true,
            pinch_zoom: true,
            indent_guides: true,
            show_whitespace: false,
            highlight_current_line: true,
            highlight_brackets: true,
            tab_width: 4,
            action_bar_items: vec![
                "undo", "redo", "cut", "copy", "paste", "select_line", "select_all",
                "duplicate_line", "indent", "outdent", "comment", "format",
            ]
            .into_iter()
            .map(String::from)
            .collect(),
            lsp_enabled: false,
            custom_snippets_json: String::new(),
        }
    }
}

impl EditorConfig {
    pub fn normalize(mut self) -> Self {
        if !self.line_height.is_finite() {
            self.line_height = 1.35;
        }
        self.line_height = (self.line_height.clamp(1.0, 2.0) * 100.0).round() / 100.0;
        self.font_size_sp = self.font_size_sp.clamp(10, 28);
        self.tab_width = match self.tab_width {
            2 | 4 | 8 => self.tab_width,
            x if x < 3 => 2,
            x if x < 6 => 4,
            _ => 8,
        };
        if self.action_bar_items.is_empty() {
            self.action_bar_items = Self::default().action_bar_items;
        }
        self
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn normalizes_out_of_range_values() {
        let cfg = AppConfig {
            text_scale: 9.0,
            terminal_font_sp: 2,
            ..Default::default()
        }
        .normalize();
        assert_eq!(cfg.text_scale, 1.4);
        assert_eq!(cfg.terminal_font_sp, 9);

        let ed = EditorConfig {
            font_size_sp: 99,
            line_height: 9.0,
            tab_width: 3,
            action_bar_items: vec![],
            ..Default::default()
        }
        .normalize();
        assert_eq!(ed.font_size_sp, 28);
        assert_eq!(ed.line_height, 2.0);
        assert_eq!(ed.tab_width, 4);
        assert!(!ed.action_bar_items.is_empty());
    }

    #[test]
    fn roundtrips_json() {
        let original = AppConfig {
            onboarded: true,
            theme_mode: ThemeMode::Dark,
            true_black: true,
            accent: AccentColor::Violet,
            corners: CornerStyle::Round,
            animations: AnimationLevel::Reduced,
            ..Default::default()
        };
        let json = serde_json::to_string(&original).unwrap();
        let restored = AppConfig::from_json_normalized(&json).unwrap();
        assert_eq!(original, restored);
    }
}
