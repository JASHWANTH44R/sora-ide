package com.sora.ide

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.provider.Settings as AndroidSettings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.launch

@Composable
fun SplashScreen(
    error: String?,
    onRetry: () -> Unit,
) {
    ResponsiveColumn(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
    ) {
        Spacer(Modifier.height(96.dp))
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (error != null) {
                Box(
                    modifier = Modifier
                        .size(84.dp)
                        .clip(MaterialTheme.shapes.extraLarge)
                        .background(MaterialTheme.colorScheme.errorContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        modifier = Modifier.size(42.dp),
                        tint = MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
            } else {
                SoraBrandMark(size = 84.dp)
            }
            Text(
                stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.ExtraBold,
            )
            StatusChip(
                text = "${stringResource(R.string.badge_rust_core)} • v${BuildConfig.VERSION_NAME}",
                tone = if (error != null) StatusTone.Error else StatusTone.Info,
            )
            Spacer(Modifier.height(8.dp))
            if (error == null) {
                Text(
                    stringResource(R.string.init_loading),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                CircularProgressIndicator(strokeWidth = 3.dp, modifier = Modifier.size(32.dp))
            } else {
                Text(
                    stringResource(R.string.init_failed),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.error,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    stringResource(R.string.init_failed_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                ConsoleLogBox(text = error, emptyText = error)
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = onRetry,
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                    shape = MaterialTheme.shapes.large,
                ) {
                    Text(stringResource(R.string.retry), fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

private data class OnboardPage(
    val icon: ImageVector,
    val titleRes: Int,
    val bodyRes: Int,
    val badges: List<Int>,
    val accentA: Color,
    val accentB: Color,
    val terminalLine: String,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OnboardingScreen(onFinish: () -> Unit) {
    val pages = remember {
        listOf(
            OnboardPage(
                Icons.Rounded.Build,
                R.string.onboard_title_1,
                R.string.onboard_body_1,
                listOf(R.string.badge_9_templates, R.string.badge_36_langs, R.string.badge_rust_core),
                Color(0xFF2563EB),
                Color(0xFF0EA5E9),
                "gradle assembleDebug  // 0 errors",
            ),
            OnboardPage(
                Icons.Rounded.Terminal,
                R.string.onboard_title_2,
                R.string.onboard_body_2,
                listOf(R.string.badge_ubuntu, R.string.badge_proot, R.string.badge_sha256),
                Color(0xFF0F766E),
                Color(0xFF22C55E),
                "root@ubuntu:~# java -version  # Temurin 21",
            ),
            OnboardPage(
                Icons.Rounded.AutoAwesome,
                R.string.onboard_title_3,
                R.string.onboard_body_3,
                listOf(R.string.badge_byok, R.string.badge_redacted, R.string.badge_local),
                Color(0xFF7C3AED),
                Color(0xFFEC4899),
                "redact(\"Bearer sk-***\") -> \"Bearer [REDACTED]\"",
            ),
        )
    }
    val pagerState = rememberPagerState(pageCount = { pages.size })
    val scope = rememberCoroutineScope()
    val animLevel = LocalAnimationLevel.current

    ResponsiveColumn(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = SoraTokens.ScreenPadding, vertical = SoraTokens.CardPadding),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            // Top bar with brand emblem + Skip pill
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SoraBrandMark(size = 34.dp)
                    Text(
                        stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }
                TextButton(onClick = onFinish) {
                    Text(stringResource(R.string.skip), fontWeight = FontWeight.SemiBold)
                }
            }

            // Swipeable Hero Content
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
            ) { index ->
                val page = pages[index]
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 12.dp),
                    verticalArrangement = Arrangement.Center,
                ) {
                    // Rich layered illustration card
                    Surface(
                        modifier = Modifier.fillMaxWidth().height(230.dp),
                        shape = MaterialTheme.shapes.extraLarge,
                        color = Color.Transparent,
                        border = BorderStroke(1.dp, page.accentA.copy(alpha = 0.35f)),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.linearGradient(
                                        listOf(
                                            page.accentA.copy(alpha = 0.24f),
                                            page.accentB.copy(alpha = 0.14f),
                                            MaterialTheme.colorScheme.surfaceContainerLow,
                                        ),
                                    ),
                                )
                                .padding(SoraTokens.ScreenPadding),
                        ) {
                            // Subtle decorative glow orb
                            Box(
                                modifier = Modifier
                                    .size(116.dp)
                                    .align(Alignment.TopEnd)
                                    .clip(CircleShape)
                                    .background(page.accentA.copy(alpha = 0.18f)),
                            )
                            Column(
                                modifier = Modifier.fillMaxSize(),
                                verticalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(64.dp)
                                            .clip(MaterialTheme.shapes.large)
                                            .background(Brush.linearGradient(listOf(page.accentA, page.accentB))),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            page.icon,
                                            contentDescription = null,
                                            modifier = Modifier.size(34.dp),
                                            tint = Color.White,
                                        )
                                    }
                                    StatusChip(
                                        stringResource(R.string.page_indicator, index + 1, pages.size),
                                        StatusTone.Info,
                                    )
                                }
                                // Live mini console preview strip
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = MaterialTheme.shapes.medium,
                                    color = Color(0xFF0A0F1C).copy(alpha = 0.92f),
                                    border = BorderStroke(1.dp, page.accentA.copy(alpha = 0.35f)),
                                ) {
                                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Box(Modifier.size(8.dp).clip(CircleShape).background(Color(0xFFEF4444)))
                                            Box(Modifier.size(8.dp).clip(CircleShape).background(Color(0xFFF59E0B)))
                                            Box(Modifier.size(8.dp).clip(CircleShape).background(Color(0xFF22C55E)))
                                        }
                                        Text(
                                            page.terminalLine,
                                            color = Color(0xFFD6E2FF),
                                            fontFamily = FontFamily.Monospace,
                                            style = MaterialTheme.typography.bodySmall,
                                            maxLines = 2,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(28.dp))
                    Text(
                        stringResource(page.titleRes),
                        style = MaterialTheme.typography.displaySmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        stringResource(page.bodyRes),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(18.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        page.badges.forEach { badgeRes ->
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                            ) {
                                Text(
                                    stringResource(badgeRes),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                )
                            }
                        }
                    }
                }
            }

            // Bottom-docked controls (dots + Back/Next)
            Column(verticalArrangement = Arrangement.spacedBy(SoraTokens.CardGap)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    repeat(pages.size) { index ->
                        val selected = pagerState.currentPage == index
                        val width by animateDpAsState(
                            targetValue = if (selected) 32.dp else 8.dp,
                            animationSpec = soraSpring(animLevel),
                            label = "dotWidth",
                        )
                        val color by animateColorAsState(
                            targetValue = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                            animationSpec = soraSpring(animLevel),
                            label = "dotColor",
                        )
                        Box(
                            modifier = Modifier
                                .padding(horizontal = 4.dp)
                                .height(8.dp)
                                .width(width)
                                .clip(CircleShape)
                                .background(color),
                        )
                    }
                }

                val isFirst = pagerState.currentPage == 0
                val isLast = pagerState.currentPage == pages.lastIndex
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (!isFirst) {
                        FilledTonalIconButton(
                            onClick = {
                                scope.launch {
                                    if (animLevel == "off") pagerState.scrollToPage(pagerState.currentPage - 1)
                                    else pagerState.animateScrollToPage(pagerState.currentPage - 1)
                                }
                            },
                            modifier = Modifier.size(56.dp),
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back))
                        }
                    }
                    Button(
                        onClick = {
                            if (isLast) onFinish()
                            else scope.launch {
                                if (animLevel == "off") pagerState.scrollToPage(pagerState.currentPage + 1)
                                else pagerState.animateScrollToPage(pagerState.currentPage + 1)
                            }
                        },
                        modifier = Modifier.weight(1f).height(56.dp),
                        shape = MaterialTheme.shapes.large,
                    ) {
                        Text(
                            stringResource(if (isLast) R.string.start else R.string.next),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.width(8.dp))
                        Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
    }
}

private fun isPermissionGranted(c: Context, index: Int): Boolean = when (index) {
    0 -> Build.VERSION.SDK_INT < 33 ||
        c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    1 -> if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager()
        else c.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
    2 -> c.packageManager.canRequestPackageInstalls()
    else -> c.getSystemService(PowerManager::class.java)
        ?.isIgnoringBatteryOptimizations(c.packageName) == true
}

fun allPermissionsGranted(c: Context): Boolean = (0..3).all { isPermissionGranted(c, it) }

private data class PermSpec(
    val titleRes: Int,
    val descRes: Int,
    val icon: ImageVector,
    val tint: Color,
)

@Composable
fun PermissionsScreen(
    onBack: (() -> Unit)? = null,
    onContinue: () -> Unit,
) {
    val context = LocalContext.current
    var state by remember { mutableStateOf(List(4) { isPermissionGranted(context, it) }) }
    fun refresh() { state = List(4) { isPermissionGranted(context, it) } }
    LifecycleResumeEffect(Unit) { refresh(); onPauseOrDispose {} }

    val permLauncher = rememberLauncherForActivityResult(RequestMultiplePermissions()) { refresh() }
    val unavailableMsg = stringResource(R.string.unavailable)

    fun openSettings(action: String) {
        runCatching {
            context.startActivity(Intent(action, Uri.parse("package:${context.packageName}")))
        }.onFailure {
            Toast.makeText(context, unavailableMsg, Toast.LENGTH_LONG).show()
            NativeCore.recordDiagnostic("warn", "permissions", "Failed opening settings $action: ${it.message}")
        }
    }

    fun request(index: Int) {
        when {
            index == 0 && Build.VERSION.SDK_INT >= 33 -> permLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
            index == 1 && Build.VERSION.SDK_INT >= 30 -> openSettings(AndroidSettings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION)
            index == 1 -> permLauncher.launch(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE))
            index == 2 -> openSettings(AndroidSettings.ACTION_MANAGE_UNKNOWN_APP_SOURCES)
            index == 3 -> openSettings(AndroidSettings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
        }
    }

    val specs = remember {
        listOf(
            PermSpec(R.string.notif, R.string.notif_desc, Icons.Rounded.Notifications, Color(0xFF3B82F6)),
            PermSpec(R.string.files, R.string.files_desc, Icons.Rounded.FolderOpen, Color(0xFFF59E0B)),
            PermSpec(R.string.install, R.string.install_desc, Icons.Rounded.Security, Color(0xFF10B981)),
            PermSpec(R.string.battery, R.string.battery_desc, Icons.Rounded.BatteryChargingFull, Color(0xFF8B5CF6)),
        )
    }
    val allowedCount = state.count { it }

    ResponsiveColumn(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize().padding(SoraTokens.ScreenPadding), verticalArrangement = Arrangement.spacedBy(SoraTokens.CardGap)) {
            SoraTopBar(
                title = stringResource(R.string.perms),
                subtitle = stringResource(R.string.perms_subtitle),
                onBack = onBack,
            )

            Column(
                modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(SoraTokens.CardGap),
            ) {
                HeroGradientCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(MaterialTheme.shapes.medium)
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Rounded.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(26.dp))
                            }
                            Column {
                                Text(
                                    stringResource(R.string.perms_progress, allowedCount, specs.size),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    stringResource(if (allowedCount == specs.size) R.string.perms_all_ready else R.string.perms_subtitle),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    LinearProgressIndicator(
                        progress = { allowedCount / specs.size.toFloat() },
                        modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape),
                    )
                }

                specs.forEachIndexed { index, spec ->
                    val granted = state[index]
                    val unlocked = !granted && state.take(index).all { it }
                    val alpha = if (granted || unlocked) 1f else 0.62f
                    Surface(
                        modifier = Modifier.fillMaxWidth().alpha(alpha),
                        shape = MaterialTheme.shapes.large,
                        color = if (unlocked) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(
                            width = if (unlocked) 1.5.dp else 1.dp,
                            color = if (unlocked) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                        ),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(MaterialTheme.shapes.medium)
                                    .background(spec.tint.copy(alpha = if (granted || unlocked) 0.16f else 0.08f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(spec.icon, contentDescription = null, tint = spec.tint, modifier = Modifier.size(24.dp))
                            }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        stringResource(spec.titleRes),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    if (!granted && !unlocked) {
                                        Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                Text(
                                    stringResource(spec.descRes),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            when {
                                granted -> StatusChip(stringResource(R.string.done), StatusTone.Success)
                                unlocked -> Button(
                                    onClick = { request(index) },
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                                    shape = MaterialTheme.shapes.medium,
                                ) { Text(stringResource(R.string.allow), fontWeight = FontWeight.SemiBold) }
                                else -> OutlinedButton(
                                    onClick = {},
                                    enabled = false,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                    shape = MaterialTheme.shapes.medium,
                                ) { Text(stringResource(R.string.locked)) }
                            }
                        }
                    }
                }
            }

            Button(
                onClick = onContinue,
                enabled = state.all { it },
                modifier = Modifier.fillMaxWidth().height(56.dp),
                shape = MaterialTheme.shapes.large,
            ) {
                Text(stringResource(R.string.cont), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                if (state.all { it }) {
                    Spacer(Modifier.width(8.dp))
                    Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}
