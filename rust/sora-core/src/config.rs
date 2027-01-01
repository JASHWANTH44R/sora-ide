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

        let cfg_nan = AppConfig {
            text_scale: f32::NAN,
            terminal_font_sp: 99,
            ..Default::default()
        }
        .normalize();
        assert_eq!(cfg_nan.text_scale, 1.0);
        assert_eq!(cfg_nan.terminal_font_sp, 28);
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
