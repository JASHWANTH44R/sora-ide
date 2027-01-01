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
import org.json.JSONObject

private val Context.settingsStore by preferencesDataStore("sora_settings")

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
    // Backward compatibility with legacy phase-2 int mode key
    val LEGACY_MODE = intPreferencesKey("mode")
}

class SettingsRepository(private val context: Context) {
    val settings: Flow<AppSettings> = context.settingsStore.data
        .catch { emit(emptyPreferences()) }
        .map { p -> readNormalized(p) }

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
        )
        return AppSettings.fromJson(NativeCore.normalizeConfig(raw.toJson()), raw)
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
        }
    }

    suspend fun resetAppearance() {
        update { s ->
            val defaults = AppSettings()
            s.copy(
                themeMode = defaults.themeMode,
                trueBlack = defaults.trueBlack,
                dynamicColor = defaults.dynamicColor,
                accent = defaults.accent,
                corners = defaults.corners,
                textScale = defaults.textScale,
                animations = defaults.animations,
                predictiveBack = defaults.predictiveBack,
                apkDialogStyle = defaults.apkDialogStyle,
            )
        }
    }
}
