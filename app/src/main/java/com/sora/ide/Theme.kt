package com.sora.ide

import android.app.Activity
import android.os.Build
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

val LocalAnimationLevel = compositionLocalOf { "full" }

fun <T> soraSpring(level: String): FiniteAnimationSpec<T> = when (level) {
    "off" -> snap()
    "reduced" -> spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessHigh)
    else -> spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow)
}

fun accentSwatch(id: String): Color = when (id) {
    "amber" -> Color(0xFFD97706)
    "green" -> Color(0xFF15803D)
    "rose" -> Color(0xFFBE123C)
    "teal" -> Color(0xFF0F766E)
    "violet" -> Color(0xFF6D28D9)
    else -> Color(0xFF2B5FB8)
}

private fun lightSchemeFor(accent: String): ColorScheme = when (accent) {
    "amber" -> lightColorScheme(
        primary = Color(0xFFB45309),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFFEF3C7),
        onPrimaryContainer = Color(0xFF451A03),
        secondary = Color(0xFF785A32),
        secondaryContainer = Color(0xFFF6E7CE),
        background = Color(0xFFFFFBF5),
        surface = Color(0xFFFFFBF5),
        surfaceContainerLow = Color(0xFFFDF5EA),
        surfaceContainer = Color(0xFFF7EEE0),
        surfaceContainerHigh = Color(0xFFF1E6D4),
    )
    "green" -> lightColorScheme(
        primary = Color(0xFF166534),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFDCFCE7),
        onPrimaryContainer = Color(0xFF052E16),
        secondary = Color(0xFF3F6A50),
        secondaryContainer = Color(0xFFDCEEE2),
        background = Color(0xFFF6FBF7),
        surface = Color(0xFFF6FBF7),
        surfaceContainerLow = Color(0xFFEDF6EF),
        surfaceContainer = Color(0xFFE4F0E7),
        surfaceContainerHigh = Color(0xFFDBE9DE),
    )
    "rose" -> lightColorScheme(
        primary = Color(0xFFBE123C),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFFFE4E6),
        onPrimaryContainer = Color(0xFF4C0519),
        secondary = Color(0xFF7C4D59),
        secondaryContainer = Color(0xFFF8E1E6),
        background = Color(0xFFFFF8F9),
        surface = Color(0xFFFFF8F9),
        surfaceContainerLow = Color(0xFFFDF0F2),
        surfaceContainer = Color(0xFFF7E6EA),
        surfaceContainerHigh = Color(0xFFF0DCE1),
    )
    "teal" -> lightColorScheme(
        primary = Color(0xFF0F766E),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFCCFBF1),
        onPrimaryContainer = Color(0xFF042F2E),
        secondary = Color(0xFF3E6866),
        secondaryContainer = Color(0xFFD8EDEC),
        background = Color(0xFFF5FBFB),
        surface = Color(0xFFF5FBFB),
        surfaceContainerLow = Color(0xFFECF6F6),
        surfaceContainer = Color(0xFFE2F0F0),
        surfaceContainerHigh = Color(0xFFD8E8E8),
    )
    "violet" -> lightColorScheme(
        primary = Color(0xFF6D28D9),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFEDE9FE),
        onPrimaryContainer = Color(0xFF2E1065),
        secondary = Color(0xFF5D5379),
        secondaryContainer = Color(0xFFE7E1F6),
        background = Color(0xFFFAF8FF),
        surface = Color(0xFFFAF8FF),
        surfaceContainerLow = Color(0xFFF3EFFD),
        surfaceContainer = Color(0xFFECE6F9),
        surfaceContainerHigh = Color(0xFFE4DCF4),
    )
    else -> lightColorScheme(
        primary = Color(0xFF2B5FB8),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFDCE7FF),
        onPrimaryContainer = Color(0xFF0A224E),
        secondary = Color(0xFF4F5E78),
        secondaryContainer = Color(0xFFE0E7F4),
        background = Color(0xFFF6F8FC),
        surface = Color(0xFFF6F8FC),
        surfaceContainerLow = Color(0xFFEEF2F9),
        surfaceContainer = Color(0xFFE6ECF6),
        surfaceContainerHigh = Color(0xFFDDE5F2),
    )
}

private fun darkSchemeFor(accent: String): ColorScheme = when (accent) {
    "amber" -> darkColorScheme(
        primary = Color(0xFFFBBF24),
        onPrimary = Color(0xFF2B1600),
        primaryContainer = Color(0xFF5A3300),
        onPrimaryContainer = Color(0xFFFDE68A),
        background = Color(0xFF12100C),
        surface = Color(0xFF12100C),
        surfaceContainerLow = Color(0xFF1A1712),
        surfaceContainer = Color(0xFF221E17),
        surfaceContainerHigh = Color(0xFF2C271E),
    )
    "green" -> darkColorScheme(
        primary = Color(0xFF86EFAC),
        onPrimary = Color(0xFF052E16),
        primaryContainer = Color(0xFF14532D),
        onPrimaryContainer = Color(0xFFDCFCE7),
        background = Color(0xFF0C120E),
        surface = Color(0xFF0C120E),
        surfaceContainerLow = Color(0xFF131B16),
        surfaceContainer = Color(0xFF1A241D),
        surfaceContainerHigh = Color(0xFF222E26),
    )
    "rose" -> darkColorScheme(
        primary = Color(0xFFFDA4AF),
        onPrimary = Color(0xFF4C0519),
        primaryContainer = Color(0xFF881337),
        onPrimaryContainer = Color(0xFFFFE4E6),
        background = Color(0xFF140D0F),
        surface = Color(0xFF140D0F),
        surfaceContainerLow = Color(0xFF1D1417),
        surfaceContainer = Color(0xFF261A1E),
        surfaceContainerHigh = Color(0xFF312227),
    )
    "teal" -> darkColorScheme(
        primary = Color(0xFF5EEAD4),
        onPrimary = Color(0xFF042F2E),
        primaryContainer = Color(0xFF115E59),
        onPrimaryContainer = Color(0xFFCCFBF1),
        background = Color(0xFF0B1212),
        surface = Color(0xFF0B1212),
        surfaceContainerLow = Color(0xFF121B1B),
        surfaceContainer = Color(0xFF182424),
        surfaceContainerHigh = Color(0xFF212F2F),
    )
    "violet" -> darkColorScheme(
        primary = Color(0xFFC4B5FD),
        onPrimary = Color(0xFF2E1065),
        primaryContainer = Color(0xFF4C1D95),
        onPrimaryContainer = Color(0xFFEDE9FE),
        background = Color(0xFF0F0D16),
        surface = Color(0xFF0F0D16),
        surfaceContainerLow = Color(0xFF171421),
        surfaceContainer = Color(0xFF1F1B2C),
        surfaceContainerHigh = Color(0xFF282339),
    )
    else -> darkColorScheme(
        primary = Color(0xFF93BAFD),
        onPrimary = Color(0xFF081A36),
        primaryContainer = Color(0xFF193C75),
        onPrimaryContainer = Color(0xFFDCE7FF),
        background = Color(0xFF090D16),
        surface = Color(0xFF090D16),
        surfaceContainerLow = Color(0xFF111724),
        surfaceContainer = Color(0xFF171F2F),
        surfaceContainerHigh = Color(0xFF202A3E),
    )
}

private fun shapesFor(corners: String): Shapes = when (corners) {
    "sharp" -> Shapes(
        extraSmall = RoundedCornerShape(4.dp),
        small = RoundedCornerShape(6.dp),
        medium = RoundedCornerShape(8.dp),
        large = RoundedCornerShape(10.dp),
        extraLarge = RoundedCornerShape(12.dp),
    )
    "round" -> Shapes(
        extraSmall = RoundedCornerShape(10.dp),
        small = RoundedCornerShape(16.dp),
        medium = RoundedCornerShape(22.dp),
        large = RoundedCornerShape(28.dp),
        extraLarge = RoundedCornerShape(34.dp),
    )
    else -> Shapes(
        extraSmall = RoundedCornerShape(6.dp),
        small = RoundedCornerShape(12.dp),
        medium = RoundedCornerShape(16.dp),
        large = RoundedCornerShape(22.dp),
        extraLarge = RoundedCornerShape(28.dp),
    )
}

@Composable
fun AppTheme(settings: AppSettings, content: @Composable () -> Unit) {
    val dark = when (settings.themeMode) {
        "light" -> false
        "dark" -> true
        else -> isSystemInDarkTheme()
    }
    val context = LocalContext.current
    var colors = if (settings.dynamicColor && Build.VERSION.SDK_INT >= 31) {
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else if (dark) {
        darkSchemeFor(settings.accent)
    } else {
        lightSchemeFor(settings.accent)
    }

    if (dark && settings.trueBlack) {
        colors = colors.copy(
            background = Color.Black,
            surface = Color.Black,
            surfaceContainerLow = Color(0xFF0A0A0A),
            surfaceContainer = Color(0xFF121212),
            surfaceContainerHigh = Color(0xFF1A1A1A),
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val activity = view.context as? Activity ?: return@SideEffect
            val bars = WindowCompat.getInsetsController(activity.window, view)
            bars.isAppearanceLightStatusBars = !dark
            bars.isAppearanceLightNavigationBars = !dark
        }
    }

    val baseDensity = LocalDensity.current
    val scaledDensity = Density(
        density = baseDensity.density,
        fontScale = (baseDensity.fontScale * settings.textScale).coerceIn(0.85f, 2.2f),
    )

    CompositionLocalProvider(
        LocalDensity provides scaledDensity,
        LocalAnimationLevel provides settings.animations,
    ) {
        MaterialTheme(
            colorScheme = colors,
            shapes = shapesFor(settings.corners),
            content = content,
        )
    }
}

@Composable
fun SoraTopBar(
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    actions: @Composable () -> Unit = {},
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.back),
                )
            }
            Spacer(Modifier.width(4.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        actions()
    }
}

@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.SemiBold,
        modifier = modifier.padding(start = 6.dp, top = 8.dp, bottom = 2.dp),
    )
}

@Composable
fun SegmentedCard(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
    ) {
        Column(
            modifier = Modifier.padding(contentPadding),
            content = content,
        )
    }
}

@Composable
fun SegmentedRow(
    title: String,
    subtitle: String? = null,
    icon: ImageVector? = null,
    trailing: (@Composable () -> Unit)? = null,
    showDivider: Boolean = true,
    onClick: (() -> Unit)? = null,
) {
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (icon != null) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(MaterialTheme.shapes.small)
                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            trailing?.invoke()
        }
        if (showDivider) {
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 16.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
            )
        }
    }
}

enum class StatusTone { Neutral, Info, Success, Warning, Error }

@Composable
fun StatusChip(
    text: String,
    tone: StatusTone = StatusTone.Neutral,
    modifier: Modifier = Modifier,
) {
    val (bg, fg) = when (tone) {
        StatusTone.Success -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        StatusTone.Info -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
        StatusTone.Warning -> Color(0xFFFEF3C7) to Color(0xFF78350F)
        StatusTone.Error -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
        StatusTone.Neutral -> MaterialTheme.colorScheme.surfaceContainerHigh to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.small,
        color = bg,
    ) {
        Text(
            text = text,
            color = fg,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun <T> ConnectedChoiceGroup(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        options.forEachIndexed { index, (value, label) ->
            val isSelected = value == selected
            val shape = when {
                options.size == 1 -> MaterialTheme.shapes.medium
                index == 0 -> RoundedCornerShape(
                    topStart = 16.dp, bottomStart = 16.dp, topEnd = 6.dp, bottomEnd = 6.dp,
                )
                index == options.lastIndex -> RoundedCornerShape(
                    topStart = 6.dp, bottomStart = 6.dp, topEnd = 16.dp, bottomEnd = 16.dp,
                )
                else -> RoundedCornerShape(6.dp)
            }
            Surface(
                modifier = Modifier.weight(1f),
                shape = shape,
                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                onClick = { onSelect(value) },
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
fun BannerCard(
    title: String,
    body: String,
    tone: StatusTone = StatusTone.Info,
    icon: ImageVector? = null,
    heightSpacer: Dp = 0.dp,
    action: (@Composable () -> Unit)? = null,
) {
    val container = when (tone) {
        StatusTone.Error -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f)
        StatusTone.Warning -> Color(0xFFFEF3C7).copy(alpha = 0.9f)
        StatusTone.Success -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
        else -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
    }
    val fg = when (tone) {
        StatusTone.Error -> MaterialTheme.colorScheme.onErrorContainer
        StatusTone.Warning -> Color(0xFF78350F)
        StatusTone.Success -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onSecondaryContainer
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = container,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (icon != null) Icon(icon, contentDescription = null, tint = fg)
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = fg)
            }
            Text(body, style = MaterialTheme.typography.bodySmall, color = fg.copy(alpha = 0.92f))
            if (heightSpacer > 0.dp) Spacer(Modifier.height(heightSpacer))
            action?.invoke()
        }
    }
}
