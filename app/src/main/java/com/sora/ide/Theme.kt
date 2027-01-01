package com.sora.ide

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import android.app.Activity
import androidx.datastore.preferences.core.Preferences

@Composable
fun AppTheme(p: Preferences?, content: @Composable () -> Unit) {
    val dark = when (p?.get(MODE) ?: 0) { 1 -> false; 2 -> true; else -> isSystemInDarkTheme() }
    val context = LocalContext.current
    var colors = if (p?.get(DYNAMIC) == true && Build.VERSION.SDK_INT >= 31) {
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else if (dark) {
        darkColorScheme(primary = Color(0xFF93BAFD), onPrimary = Color(0xFF080B14), background = Color(0xFF080B14), surface = Color(0xFF080B14))
    } else {
        lightColorScheme(primary = Color(0xFF2B5FB8))
    }
    if (dark && p?.get(BLACK) == true) colors = colors.copy(background = Color.Black, surface = Color.Black)
    val view = LocalView.current
    SideEffect {
        val bars = WindowCompat.getInsetsController((view.context as Activity).window, view)
        bars.isAppearanceLightStatusBars = !dark
        bars.isAppearanceLightNavigationBars = !dark
    }
    MaterialTheme(colorScheme = colors, content = content)
}
