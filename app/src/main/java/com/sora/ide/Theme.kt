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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Typography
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

val LocalAnimationLevel = compositionLocalOf { "full" }

fun <T> soraSpring(level: String): FiniteAnimationSpec<T> = when (level) {
    "off" -> snap()
    "reduced" -> spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessHigh)
    else -> spring(dampingRatio = 0.80f, stiffness = Spring.StiffnessMediumLow)
}

fun accentSwatch(id: String): Color = when (id) {
    "amber" -> Color(0xFFD97706)
    "green" -> Color(0xFF15803D)
    "rose" -> Color(0xFFBE123C)
    "teal" -> Color(0xFF0F766E)
    "violet" -> Color(0xFF7C3AED)
    else -> Color(0xFF3B82F6)
}

private fun lightSchemeFor(accent: String): ColorScheme = when (accent) {
    "amber" -> lightColorScheme(
        primary = Color(0xFFB45309), onPrimary = Color.White,
        primaryContainer = Color(0xFFFEF3C7), onPrimaryContainer = Color(0xFF451A03),
        secondary = Color(0xFF785A32), secondaryContainer = Color(0xFFF6E7CE),
        tertiary = Color(0xFF0F766E),
        background = Color(0xFFFFFBF5), surface = Color(0xFFFFFBF5),
        surfaceContainerLow = Color(0xFFFDF5EA), surfaceContainer = Color(0xFFF6EBDA), surfaceContainerHigh = Color(0xFFEEE0CA),
        outlineVariant = Color(0xFFE0D2BD),
    )
    "green" -> lightColorScheme(
        primary = Color(0xFF15803D), onPrimary = Color.White,
        primaryContainer = Color(0xFFDCFCE7), onPrimaryContainer = Color(0xFF052E16),
        secondary = Color(0xFF3F6A50), secondaryContainer = Color(0xFFDCEEE2),
        tertiary = Color(0xFF0284C7),
        background = Color(0xFFF5FBF7), surface = Color(0xFFF5FBF7),
        surfaceContainerLow = Color(0xFFECF6EF), surfaceContainer = Color(0xFFE2EFE5), surfaceContainerHigh = Color(0xFFD7E8DB),
        outlineVariant = Color(0xFFC5DACB),
    )
    "rose" -> lightColorScheme(
        primary = Color(0xFFBE123C), onPrimary = Color.White,
        primaryContainer = Color(0xFFFFE4E6), onPrimaryContainer = Color(0xFF4C0519),
        secondary = Color(0xFF7C4D59), secondaryContainer = Color(0xFFF8E1E6),
        tertiary = Color(0xFF7C3AED),
        background = Color(0xFFFFF7F9), surface = Color(0xFFFFF7F9),
        surfaceContainerLow = Color(0xFFFCEEEF), surfaceContainer = Color(0xFFF5E2E6), surfaceContainerHigh = Color(0xFFEDD6DB),
        outlineVariant = Color(0xFFE2C3CA),
    )
    "teal" -> lightColorScheme(
        primary = Color(0xFF0F766E), onPrimary = Color.White,
        primaryContainer = Color(0xFFCCFBF1), onPrimaryContainer = Color(0xFF042F2E),
        secondary = Color(0xFF3E6866), secondaryContainer = Color(0xFFD8EDEC),
        tertiary = Color(0xFF2563EB),
        background = Color(0xFFF3FAFA), surface = Color(0xFFF3FAFA),
        surfaceContainerLow = Color(0xFFEAF5F5), surfaceContainer = Color(0xFFDFEEEE), surfaceContainerHigh = Color(0xFFD4E6E6),
        outlineVariant = Color(0xFFBED8D8),
    )
    "violet" -> lightColorScheme(
        primary = Color(0xFF6D28D9), onPrimary = Color.White,
        primaryContainer = Color(0xFFEDE9FE), onPrimaryContainer = Color(0xFF2E1065),
        secondary = Color(0xFF5D5379), secondaryContainer = Color(0xFFE7E1F6),
        tertiary = Color(0xFF0EA5E9),
        background = Color(0xFFF9F7FF), surface = Color(0xFFF9F7FF),
        surfaceContainerLow = Color(0xFFF1ECFC), surfaceContainer = Color(0xFFE8E1F8), surfaceContainerHigh = Color(0xFFDDD4F2),
        outlineVariant = Color(0xFFCFC4E8),
    )
    else -> lightColorScheme(
        primary = Color(0xFF2563EB), onPrimary = Color.White,
        primaryContainer = Color(0xFFDBEAFE), onPrimaryContainer = Color(0xFF0F2557),
        secondary = Color(0xFF4B5C78), secondaryContainer = Color(0xFFE0E8F6),
        tertiary = Color(0xFF0EA5E9),
        background = Color(0xFFF4F7FC), surface = Color(0xFFF4F7FC),
        surfaceContainerLow = Color(0xFFFFFFFF), surfaceContainer = Color(0xFFEAEFF8), surfaceContainerHigh = Color(0xFFDFE7F4),
        outlineVariant = Color(0xFFC8D4E6),
    )
}

private fun darkSchemeFor(accent: String): ColorScheme = when (accent) {
    "amber" -> darkColorScheme(
        primary = Color(0xFFFBBF24), onPrimary = Color(0xFF2B1600),
        primaryContainer = Color(0xFF523002), onPrimaryContainer = Color(0xFFFDE68A),
        tertiary = Color(0xFF5EEAD4),
        background = Color(0xFF0E0C08), surface = Color(0xFF0E0C08),
        surfaceContainerLow = Color(0xFF17140E), surfaceContainer = Color(0xFF201C14), surfaceContainerHigh = Color(0xFF2A241A),
        outlineVariant = Color(0xFF3E3526),
    )
    "green" -> darkColorScheme(
        primary = Color(0xFF86EFAC), onPrimary = Color(0xFF052E16),
        primaryContainer = Color(0xFF134627), onPrimaryContainer = Color(0xFFDCFCE7),
        tertiary = Color(0xFF7DD3FC),
        background = Color(0xFF080E0A), surface = Color(0xFF080E0A),
        surfaceContainerLow = Color(0xFF101813), surfaceContainer = Color(0xFF17221B), surfaceContainerHigh = Color(0xFF202E25),
        outlineVariant = Color(0xFF2C3F33),
    )
    "rose" -> darkColorScheme(
        primary = Color(0xFFFDA4AF), onPrimary = Color(0xFF4C0519),
        primaryContainer = Color(0xFF75122F), onPrimaryContainer = Color(0xFFFFE4E6),
        tertiary = Color(0xFFC4B5FD),
        background = Color(0xFF11090B), surface = Color(0xFF11090B),
        surfaceContainerLow = Color(0xFF1A1013), surfaceContainer = Color(0xFF24161B), surfaceContainerHigh = Color(0xFF2F1D23),
        outlineVariant = Color(0xFF452B34),
    )
    "teal" -> darkColorScheme(
        primary = Color(0xFF5EEAD4), onPrimary = Color(0xFF042F2E),
        primaryContainer = Color(0xFF104F4B), onPrimaryContainer = Color(0xFFCCFBF1),
        tertiary = Color(0xFF93C5FD),
        background = Color(0xFF070E0E), surface = Color(0xFF070E0E),
        surfaceContainerLow = Color(0xFF0F1818), surfaceContainer = Color(0xFF162222), surfaceContainerHigh = Color(0xFF1F2E2E),
        outlineVariant = Color(0xFF2B4141),
    )
    "violet" -> darkColorScheme(
        primary = Color(0xFFC4B5FD), onPrimary = Color(0xFF2E1065),
        primaryContainer = Color(0xFF431C84), onPrimaryContainer = Color(0xFFEDE9FE),
        tertiary = Color(0xFF7DD3FC),
        background = Color(0xFF0B0912), surface = Color(0xFF0B0912),
        surfaceContainerLow = Color(0xFF141120), surfaceContainer = Color(0xFF1D182C), surfaceContainerHigh = Color(0xFF27213B),
        outlineVariant = Color(0xFF393052),
    )
    else -> darkColorScheme(
        primary = Color(0xFF93C5FD), onPrimary = Color(0xFF071A38),
        primaryContainer = Color(0xFF18386D), onPrimaryContainer = Color(0xFFDBEAFE),
        tertiary = Color(0xFF67E8F9),
        background = Color(0xFF070B14), surface = Color(0xFF070B14),
        surfaceContainerLow = Color(0xFF101624), surfaceContainer = Color(0xFF161F33), surfaceContainerHigh = Color(0xFF1E2942),
        outlineVariant = Color(0xFF2A3856),
    )
}

/**
 * Shared compact Material 3 sizing & spacing tokens used across all screens.
 * Keep text sizes in sp and heights as minimums (heightIn) so large system fonts wrap cleanly.
 */
object SoraTokens {
    val ScreenPadding = 12.dp
    val CardGap = 8.dp
    val CardPadding = 12.dp
    val RowGap = 6.dp
    val RowVerticalPadding = 10.dp
    val CornerRadius = 16.dp
    val IconSize = 32.dp
    val IconGlyph = 17.dp
    val ChipMinHeight = 28.dp
    val ButtonMinHeight = 32.dp
    val PrimaryCtaHeight = 40.dp
    val TouchTarget = 48.dp
    val ProgressThin = 4.dp
    val BrandMarkDefault = 36.dp
}

val SoraTypography = Typography(
    headlineLarge = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.ExtraBold),
    headlineMedium = TextStyle(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.ExtraBold),
    headlineSmall = TextStyle(fontSize = 20.sp, lineHeight = 25.sp, fontWeight = FontWeight.Bold),
    titleLarge = TextStyle(fontSize = 18.sp, lineHeight = 23.sp, fontWeight = FontWeight.Bold),
    titleMedium = TextStyle(fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.Normal),
    bodyMedium = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Normal),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Normal),
    labelLarge = TextStyle(fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium),
)

private fun shapesFor(corners: String): Shapes = when (corners) {
    "sharp" -> Shapes(
        extraSmall = RoundedCornerShape(4.dp), small = RoundedCornerShape(6.dp),
        medium = RoundedCornerShape(8.dp), large = RoundedCornerShape(10.dp), extraLarge = RoundedCornerShape(12.dp),
    )
    "round" -> Shapes(
        extraSmall = RoundedCornerShape(10.dp), small = RoundedCornerShape(14.dp),
        medium = RoundedCornerShape(18.dp), large = RoundedCornerShape(22.dp), extraLarge = RoundedCornerShape(26.dp),
    )
    else -> Shapes(
        extraSmall = RoundedCornerShape(6.dp), small = RoundedCornerShape(10.dp),
        medium = RoundedCornerShape(12.dp), large = SoraTokens.CornerRadius.let { RoundedCornerShape(it) },
        extraLarge = SoraTokens.CornerRadius.let { RoundedCornerShape(it) },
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
            background = Color.Black, surface = Color.Black,
            surfaceContainerLow = Color(0xFF0A0A0D), surfaceContainer = Color(0xFF121217),
            surfaceContainerHigh = Color(0xFF1B1B22), outlineVariant = Color(0xFF2A2A35),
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
        LocalMinimumInteractiveComponentSize provides SoraTokens.TouchTarget,
    ) {
        MaterialTheme(
            colorScheme = colors,
            shapes = shapesFor(settings.corners),
            typography = SoraTypography,
            content = content,
        )
    }
}

/** Constrains scrollable page content nicely on landscape phones and tablets. */
@Composable
fun ResponsiveColumn(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier.fillMaxWidth().widthIn(max = 680.dp),
            content = content,
        )
    }
}

@Composable
fun SoraBrandMark(size: Dp = SoraTokens.BrandMarkDefault, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(size * 0.28f)
    Surface(
        modifier = modifier.size(size),
        shape = shape,
        color = Color.Transparent,
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.26f)),
    ) {
        Box(
            modifier = Modifier
                .background(
                    Brush.linearGradient(
                        listOf(cs.primary, cs.secondary, cs.tertiary),
                    ),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                ">_",
                color = cs.onPrimary,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.ExtraBold,
                fontSize = (size.value * 0.38f).sp,
            )
        }
    }
}

@Composable
fun HeroGradientCard(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(SoraTokens.CardPadding),
    content: @Composable ColumnScope.() -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = Color.Transparent,
        border = BorderStroke(1.dp, cs.primary.copy(alpha = 0.25f)),
    ) {
        Column(
            modifier = Modifier
                .background(
                    Brush.linearGradient(
                        listOf(
                            cs.primaryContainer.copy(alpha = 0.92f),
                            cs.surfaceContainerHigh.copy(alpha = 0.95f),
                        ),
                    ),
                )
                .padding(contentPadding),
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
        modifier = Modifier.fillMaxWidth().padding(bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainer,
                onClick = onBack,
                modifier = Modifier.size(34.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.back),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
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
        text = title.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.6.sp,
        modifier = modifier.padding(start = 4.dp, top = 2.dp, bottom = 0.dp),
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
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
    ) {
        Column(modifier = Modifier.padding(contentPadding), content = content)
    }
}

@Composable
fun SegmentedRow(
    title: String,
    subtitle: String? = null,
    icon: ImageVector? = null,
    iconTint: Color? = null,
    trailing: (@Composable () -> Unit)? = null,
    showDivider: Boolean = true,
    onClick: (() -> Unit)? = null,
) {
    val cs = MaterialTheme.colorScheme
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                .padding(horizontal = SoraTokens.CardPadding, vertical = SoraTokens.RowVerticalPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (icon != null) {
                val fg = iconTint ?: cs.primary
                Box(
                    modifier = Modifier
                        .size(SoraTokens.IconSize)
                        .clip(MaterialTheme.shapes.small)
                        .background(fg.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(SoraTokens.IconGlyph))
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                if (!subtitle.isNullOrBlank()) {
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                }
            }
            trailing?.invoke()
        }
        if (showDivider) {
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = SoraTokens.CardPadding),
                color = cs.outlineVariant.copy(alpha = 0.4f),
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
    val cs = MaterialTheme.colorScheme
    val (bg, fg) = when (tone) {
        StatusTone.Success -> Color(0xFF15803D).copy(alpha = 0.16f) to Color(0xFF22C55E)
        StatusTone.Info -> cs.primary.copy(alpha = 0.16f) to cs.primary
        StatusTone.Warning -> Color(0xFFD97706).copy(alpha = 0.18f) to Color(0xFFF59E0B)
        StatusTone.Error -> cs.error.copy(alpha = 0.18f) to cs.error
        StatusTone.Neutral -> cs.surfaceContainerHigh to cs.onSurfaceVariant
    }
    // Improve contrast on light surfaces for success/warning pills
    val lightBg = cs.background.red > 0.5f
    val finalFg = when {
        tone == StatusTone.Success && lightBg -> Color(0xFF166534)
        tone == StatusTone.Warning && lightBg -> Color(0xFF92400E)
        else -> fg
    }
    Surface(
        modifier = modifier.heightIn(min = SoraTokens.ChipMinHeight),
        shape = CircleShape,
        color = bg,
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = text,
                color = finalFg,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun CompactPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = SoraTokens.ButtonMinHeight),
        shape = CircleShape,
        color = if (enabled) cs.primary else cs.onSurface.copy(alpha = 0.12f),
        contentColor = if (enabled) cs.onPrimary else cs.onSurface.copy(alpha = 0.38f),
    ) {
        Row(
            modifier = Modifier.padding(contentPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
        ) {
            if (icon != null) Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun CompactOutlinedButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = SoraTokens.ButtonMinHeight),
        shape = CircleShape,
        color = Color.Transparent,
        contentColor = if (enabled) cs.primary else cs.onSurface.copy(alpha = 0.38f),
        border = BorderStroke(1.dp, if (enabled) cs.outline else cs.onSurface.copy(alpha = 0.12f)),
    ) {
        Row(
            modifier = Modifier.padding(contentPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
        ) {
            if (icon != null) Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun CompactTextButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = SoraTokens.ButtonMinHeight),
        shape = CircleShape,
        color = Color.Transparent,
        contentColor = if (enabled) cs.primary else cs.onSurface.copy(alpha = 0.38f),
    ) {
        Row(
            modifier = Modifier.padding(contentPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
        ) {
            if (icon != null) Icon(icon, contentDescription = null, modifier = Modifier.size(15.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun <T> ConnectedChoiceGroup(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        options.forEachIndexed { index, (value, label) ->
            val isSelected = value == selected
            val shape = when {
                options.size == 1 -> MaterialTheme.shapes.medium
                index == 0 -> RoundedCornerShape(topStart = 14.dp, bottomStart = 14.dp, topEnd = 6.dp, bottomEnd = 6.dp)
                index == options.lastIndex -> RoundedCornerShape(topStart = 6.dp, bottomStart = 6.dp, topEnd = 14.dp, bottomEnd = 14.dp)
                else -> RoundedCornerShape(6.dp)
            }
            Surface(
                modifier = Modifier.weight(1f).heightIn(min = SoraTokens.ButtonMinHeight),
                shape = shape,
                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                onClick = { onSelect(value) },
            ) {
                Box(modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp), contentAlignment = Alignment.Center) {
                    Text(
                        label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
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
    val cs = MaterialTheme.colorScheme
    val lightBg = cs.background.red > 0.5f
    val accent = when (tone) {
        StatusTone.Error -> cs.error
        StatusTone.Warning -> if (lightBg) Color(0xFFB45309) else Color(0xFFF59E0B)
        StatusTone.Success -> if (lightBg) Color(0xFF15803D) else Color(0xFF22C55E)
        else -> cs.primary
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = accent.copy(alpha = if (lightBg) 0.10f else 0.14f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.30f)),
    ) {
        Column(Modifier.padding(SoraTokens.CardPadding), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (icon != null) Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = accent)
            }
            Text(body, style = MaterialTheme.typography.bodySmall, color = cs.onSurface.copy(alpha = 0.88f))
            if (heightSpacer > 0.dp) Spacer(Modifier.height(heightSpacer))
            action?.invoke()
        }
    }
}

@Composable
fun ConsoleLogBox(
    text: String,
    emptyText: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = Color(0xFF0A0F1C),
        border = BorderStroke(1.dp, Color(0xFF1F2B47)),
    ) {
        Text(
            text = text.ifBlank { emptyText }.trimEnd(),
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = FontFamily.Monospace,
                lineHeight = 15.sp,
            ),
            color = if (text.isBlank()) Color(0xFF6B7FA6) else Color(0xFFD6E2FF),
            modifier = Modifier.padding(10.dp),
        )
    }
}

@Composable
fun StepRail(
    steps: List<String>,
    activeIndex: Int,
    allDone: Boolean = false,
) {
    val cs = MaterialTheme.colorScheme
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        steps.forEachIndexed { idx, label ->
            val done = allDone || idx < activeIndex
            val active = !allDone && idx == activeIndex
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                done -> cs.primary
                                active -> cs.primaryContainer
                                else -> cs.surfaceContainerHigh
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    if (done) {
                        Icon(Icons.Rounded.Check, contentDescription = null, tint = cs.onPrimary, modifier = Modifier.size(13.dp))
                    } else {
                        Text(
                            "${idx + 1}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (active) cs.onPrimaryContainer else cs.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.height(3.dp))
                Text(
                    label,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (done || active) cs.primary else cs.onSurfaceVariant,
                    fontWeight = if (active || done) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
fun EmptyStateCard(
    icon: ImageVector,
    title: String,
    body: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    SegmentedCard(contentPadding = PaddingValues(16.dp)) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            }
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            if (actionLabel != null && onAction != null) {
                CompactPrimaryButton(text = actionLabel, onClick = onAction)
            }
        }
    }
}

@Composable
fun ExpressiveIconBadge(
    icon: ImageVector,
    tint: Color,
    size: Dp = SoraTokens.IconSize,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(size * 0.30f)
    Surface(
        modifier = modifier.size(size),
        shape = shape,
        color = tint.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.24f)),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(size * 0.52f))
        }
    }
}

@Composable
fun MetricStatTile(
    label: String,
    value: String,
    icon: ImageVector,
    accent: Color,
    modifier: Modifier = Modifier,
    sublabel: String? = null,
    selected: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val cs = MaterialTheme.colorScheme
    val content: @Composable () -> Unit = {
        Column(
            modifier = Modifier.fillMaxWidth().padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ExpressiveIconBadge(icon = icon, tint = accent, size = 28.dp)
                if (selected) {
                    Icon(
                        Icons.Rounded.Check,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = value,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold,
                    color = cs.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!sublabel.isNullOrBlank()) {
                    Text(
                        text = sublabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
    if (onClick != null) {
        Surface(
            modifier = modifier,
            shape = MaterialTheme.shapes.large,
            color = if (selected) accent.copy(alpha = 0.12f) else cs.surfaceContainerLow,
            border = BorderStroke(
                if (selected) 1.5.dp else 1.dp,
                if (selected) accent.copy(alpha = 0.55f) else cs.outlineVariant.copy(alpha = 0.5f),
            ),
            onClick = onClick,
            content = content,
        )
    } else {
        Surface(
            modifier = modifier,
            shape = MaterialTheme.shapes.large,
            color = cs.surfaceContainerLow,
            border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.5f)),
            content = content,
        )
    }
}


