package com.sora.ide

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.settingsStore by preferencesDataStore("sora_settings")

val DEFAULT_ACTION_BAR_ITEMS = listOf(
    "undo", "redo", "cut", "copy", "paste", "select_line", "select_all",
    "duplicate_line", "indent", "outdent", "comment", "format",
)

data class AppSettings(
    val onboarded: Boolean = false,
    val themeMode: String = "system",
    val trueBlack: Boolean = false,
    val dynamicColor: Boolean = false,
    val accent: String = "blue",
    val corners: String = "normal",
    val textScale: Float = 1.0f,
    val animations: String = "full",
    val predictiveBack: Boolean = true,
    val apkDialogStyle: String = "detail",
    val terminalFontSp: Int = 14,
    val terminalScheme: String = "midnight",
    val fastProot: Boolean = false,
    val gradleWarmup: Boolean = true,
    val gradleConfigCache: Boolean = false,
    val skipReleaseLint: Boolean = true,
    val kotlinInProcess: Boolean = true,
) {
    fun toJson(): String = JSONObject().apply {
        put("onboarded", onboarded)
        put("theme_mode", themeMode)
        put("true_black", trueBlack)
        put("dynamic_color", dynamicColor)
        put("accent", accent)
        put("corners", corners)
        put("text_scale", textScale.toDouble())
        put("animations", animations)
        put("predictive_back", predictiveBack)
        put("apk_dialog_style", apkDialogStyle)
        put("terminal_font_sp", terminalFontSp)
        put("terminal_scheme", terminalScheme)
        put("fast_proot", fastProot)
        put("gradle_warmup", gradleWarmup)
        put("gradle_config_cache", gradleConfigCache)
        put("skip_release_lint", skipReleaseLint)
        put("kotlin_in_process", kotlinInProcess)
    }.toString()

    companion object {
        fun fromJson(json: String, fallback: AppSettings = AppSettings()): AppSettings =
            runCatching {
                val o = JSONObject(json)
                AppSettings(
                    onboarded = o.optBoolean("onboarded", fallback.onboarded),
                    themeMode = o.optString("theme_mode", fallback.themeMode),
                    trueBlack = o.optBoolean("true_black", fallback.trueBlack),
                    dynamicColor = o.optBoolean("dynamic_color", fallback.dynamicColor),
                    accent = o.optString("accent", fallback.accent),
                    corners = o.optString("corners", fallback.corners),
                    textScale = o.optDouble("text_scale", fallback.textScale.toDouble()).toFloat(),
                    animations = o.optString("animations", fallback.animations),
                    predictiveBack = o.optBoolean("predictive_back", fallback.predictiveBack),
                    apkDialogStyle = o.optString("apk_dialog_style", fallback.apkDialogStyle),
                    terminalFontSp = o.optInt("terminal_font_sp", fallback.terminalFontSp),
                    terminalScheme = o.optString("terminal_scheme", fallback.terminalScheme),
                    fastProot = o.optBoolean("fast_proot", fallback.fastProot),
                    gradleWarmup = o.optBoolean("gradle_warmup", fallback.gradleWarmup),
                    gradleConfigCache = o.optBoolean("gradle_config_cache", fallback.gradleConfigCache),
                    skipReleaseLint = o.optBoolean("skip_release_lint", fallback.skipReleaseLint),
                    kotlinInProcess = o.optBoolean("kotlin_in_process", fallback.kotlinInProcess),
                )
            }.getOrDefault(fallback)
    }
}

data class EditorSettings(
    val theme: String = "follow_app",
    val fontFamily: String = "mono",
    val fontSizeSp: Int = 14,
    val lineHeight: Float = 1.35f,
    val ligatures: Boolean = true,
    val wordWrap: Boolean = false,
    val pinLineNumbers: Boolean = true,
    val pinchZoom: Boolean = true,
    val indentGuides: Boolean = true,
    val showWhitespace: Boolean = false,
    val highlightCurrentLine: Boolean = true,
    val highlightBrackets: Boolean = true,
    val tabWidth: Int = 4,
    val actionBarItems: List<String> = DEFAULT_ACTION_BAR_ITEMS,
    val lspEnabled: Boolean = false,
    val customSnippetsJson: String = "",
) {
    fun toJson(): String = JSONObject().apply {
        put("theme", theme)
        put("font_family", fontFamily)
        put("font_size_sp", fontSizeSp)
        put("line_height", lineHeight.toDouble())
        put("ligatures", ligatures)
        put("word_wrap", wordWrap)
        put("pin_line_numbers", pinLineNumbers)
        put("pinch_zoom", pinchZoom)
        put("indent_guides", indentGuides)
        put("show_whitespace", showWhitespace)
        put("highlight_current_line", highlightCurrentLine)
        put("highlight_brackets", highlightBrackets)
        put("tab_width", tabWidth)
        put("action_bar_items", JSONArray(actionBarItems))
        put("lsp_enabled", lspEnabled)
        put("custom_snippets_json", customSnippetsJson)
    }.toString()

    companion object {
        fun fromJson(json: String, fallback: EditorSettings = EditorSettings()): EditorSettings =
            runCatching {
                val o = JSONObject(json)
                val arr = o.optJSONArray("action_bar_items")
                val items = if (arr == null || arr.length() == 0) fallback.actionBarItems
                else List(arr.length()) { arr.getString(it) }
                EditorSettings(
                    theme = o.optString("theme", fallback.theme),
                    fontFamily = o.optString("font_family", fallback.fontFamily),
                    fontSizeSp = o.optInt("font_size_sp", fallback.fontSizeSp),
                    lineHeight = o.optDouble("line_height", fallback.lineHeight.toDouble()).toFloat(),
                    ligatures = o.optBoolean("ligatures", fallback.ligatures),
                    wordWrap = o.optBoolean("word_wrap", fallback.wordWrap),
                    pinLineNumbers = o.optBoolean("pin_line_numbers", fallback.pinLineNumbers),
                    pinchZoom = o.optBoolean("pinch_zoom", fallback.pinchZoom),
                    indentGuides = o.optBoolean("indent_guides", fallback.indentGuides),
                    showWhitespace = o.optBoolean("show_whitespace", fallback.showWhitespace),
                    highlightCurrentLine = o.optBoolean("highlight_current_line", fallback.highlightCurrentLine),
                    highlightBrackets = o.optBoolean("highlight_brackets", fallback.highlightBrackets),
                    tabWidth = o.optInt("tab_width", fallback.tabWidth),
                    actionBarItems = items,
                    lspEnabled = o.optBoolean("lsp_enabled", fallback.lspEnabled),
                    customSnippetsJson = o.optString("custom_snippets_json", fallback.customSnippetsJson),
                )
            }.getOrDefault(fallback)
    }
}

object SettingsKeys {
    val ONBOARDED = booleanPreferencesKey("onboarded")
    val THEME_MODE = stringPreferencesKey("theme_mode")
    val TRUE_BLACK = booleanPreferencesKey("true_black")
    val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
    val ACCENT = stringPreferencesKey("accent")
    val CORNERS = stringPreferencesKey("corners")
    val TEXT_SCALE = floatPreferencesKey("text_scale")
    val ANIMATIONS = stringPreferencesKey("animations")
    val PREDICTIVE_BACK = booleanPreferencesKey("predictive_back")
    val APK_DIALOG_STYLE = stringPreferencesKey("apk_dialog_style")
    val TERMINAL_FONT_SP = intPreferencesKey("terminal_font_sp")
    val TERMINAL_SCHEME = stringPreferencesKey("terminal_scheme")
    val FAST_PROOT = booleanPreferencesKey("fast_proot")
    val GRADLE_WARMUP = booleanPreferencesKey("gradle_warmup")
    val GRADLE_CONFIG_CACHE = booleanPreferencesKey("gradle_config_cache")
    val SKIP_RELEASE_LINT = booleanPreferencesKey("skip_release_lint")
    val KOTLIN_IN_PROCESS = booleanPreferencesKey("kotlin_in_process")
    val EDITOR_JSON = stringPreferencesKey("editor_config_json")
    val LEGACY_MODE = intPreferencesKey("mode")
}

class SettingsRepository(private val context: Context) {
    val settings: Flow<AppSettings> = context.settingsStore.data
        .catch { emit(emptyPreferences()) }
        .map { p -> readNormalized(p) }

    val editorSettings: Flow<EditorSettings> = context.settingsStore.data
        .catch { emit(emptyPreferences()) }
        .map { p -> readEditorNormalized(p) }

    private fun readNormalized(p: Preferences): AppSettings {
        val themeMode = p[SettingsKeys.THEME_MODE] ?: when (p[SettingsKeys.LEGACY_MODE]) {
            1 -> "light"
            2 -> "dark"
            else -> "system"
        }
        val raw = AppSettings(
            onboarded = p[SettingsKeys.ONBOARDED] ?: false,
            themeMode = themeMode,
            trueBlack = p[SettingsKeys.TRUE_BLACK] ?: false,
            dynamicColor = p[SettingsKeys.DYNAMIC_COLOR] ?: false,
            accent = p[SettingsKeys.ACCENT] ?: "blue",
            corners = p[SettingsKeys.CORNERS] ?: "normal",
            textScale = p[SettingsKeys.TEXT_SCALE] ?: 1.0f,
            animations = p[SettingsKeys.ANIMATIONS] ?: "full",
            predictiveBack = p[SettingsKeys.PREDICTIVE_BACK] ?: true,
            apkDialogStyle = p[SettingsKeys.APK_DIALOG_STYLE] ?: "detail",
            terminalFontSp = p[SettingsKeys.TERMINAL_FONT_SP] ?: 14,
            terminalScheme = p[SettingsKeys.TERMINAL_SCHEME] ?: "midnight",
            fastProot = p[SettingsKeys.FAST_PROOT] ?: false,
            gradleWarmup = p[SettingsKeys.GRADLE_WARMUP] ?: true,
            gradleConfigCache = p[SettingsKeys.GRADLE_CONFIG_CACHE] ?: false,
            skipReleaseLint = p[SettingsKeys.SKIP_RELEASE_LINT] ?: true,
            kotlinInProcess = p[SettingsKeys.KOTLIN_IN_PROCESS] ?: true,
        )
        return AppSettings.fromJson(NativeCore.normalizeConfig(raw.toJson()), raw)
    }

    private fun readEditorNormalized(p: Preferences): EditorSettings {
        val rawJson = p[SettingsKeys.EDITOR_JSON] ?: return EditorSettings()
        val parsed = EditorSettings.fromJson(rawJson)
        return EditorSettings.fromJson(NativeCore.normalizeEditorConfig(parsed.toJson()), parsed)
    }

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        context.settingsStore.edit { prefs ->
            val current = readNormalized(prefs)
            val next = AppSettings.fromJson(NativeCore.normalizeConfig(transform(current).toJson()), current)
            prefs[SettingsKeys.ONBOARDED] = next.onboarded
            prefs[SettingsKeys.THEME_MODE] = next.themeMode
            prefs[SettingsKeys.TRUE_BLACK] = next.trueBlack
            prefs[SettingsKeys.DYNAMIC_COLOR] = next.dynamicColor
            prefs[SettingsKeys.ACCENT] = next.accent
            prefs[SettingsKeys.CORNERS] = next.corners
            prefs[SettingsKeys.TEXT_SCALE] = next.textScale
            prefs[SettingsKeys.ANIMATIONS] = next.animations
            prefs[SettingsKeys.PREDICTIVE_BACK] = next.predictiveBack
            prefs[SettingsKeys.APK_DIALOG_STYLE] = next.apkDialogStyle
            prefs[SettingsKeys.TERMINAL_FONT_SP] = next.terminalFontSp
            prefs[SettingsKeys.TERMINAL_SCHEME] = next.terminalScheme
            prefs[SettingsKeys.FAST_PROOT] = next.fastProot
            prefs[SettingsKeys.GRADLE_WARMUP] = next.gradleWarmup
            prefs[SettingsKeys.GRADLE_CONFIG_CACHE] = next.gradleConfigCache
            prefs[SettingsKeys.SKIP_RELEASE_LINT] = next.skipReleaseLint
            prefs[SettingsKeys.KOTLIN_IN_PROCESS] = next.kotlinInProcess
        }
    }

    suspend fun updateEditor(transform: (EditorSettings) -> EditorSettings) {
        context.settingsStore.edit { prefs ->
            val current = readEditorNormalized(prefs)
            val next = EditorSettings.fromJson(NativeCore.normalizeEditorConfig(transform(current).toJson()), current)
            prefs[SettingsKeys.EDITOR_JSON] = next.toJson()
        }
    }

    suspend fun resetAppearance() {
        update { s ->
            val d = AppSettings()
            s.copy(
                themeMode = d.themeMode,
                trueBlack = d.trueBlack,
                dynamicColor = d.dynamicColor,
                accent = d.accent,
                corners = d.corners,
                textScale = d.textScale,
                animations = d.animations,
                predictiveBack = d.predictiveBack,
                apkDialogStyle = d.apkDialogStyle,
            )
        }
    }

    suspend fun resetEditor() {
        updateEditor { EditorSettings() }
    }
}
