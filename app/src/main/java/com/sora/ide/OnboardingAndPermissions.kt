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
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.draw.clip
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
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Surface(
            modifier = Modifier.size(76.dp),
            shape = MaterialTheme.shapes.extraLarge,
            color = if (error != null) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = if (error != null) Icons.Rounded.ErrorOutline else Icons.Rounded.Terminal,
                    contentDescription = null,
                    modifier = Modifier.size(38.dp),
                    tint = if (error != null) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }
        Spacer(Modifier.height(20.dp))
        Text(
            stringResource(R.string.app_name),
            style = MaterialTheme.typography.headlineLarge,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(6.dp))
        if (error == null) {
            Text(
                stringResource(R.string.init_loading),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(24.dp))
            CircularProgressIndicator(strokeWidth = 3.dp)
        } else {
            Text(
                stringResource(R.string.init_failed),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.error,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                stringResource(R.string.init_failed_hint),
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            SegmentedCard(contentPadding = PaddingValues(14.dp)) {
                Text(
                    error,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Spacer(Modifier.height(20.dp))
            Button(onClick = onRetry, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.retry))
            }
        }
    }
}

private data class OnboardPage(
    val icon: ImageVector,
    val titleRes: Int,
    val bodyRes: Int,
)

@Composable
fun OnboardingScreen(onFinish: () -> Unit) {
    val pages = remember {
        listOf(
            OnboardPage(Icons.Rounded.Build, R.string.onboard_title_1, R.string.onboard_body_1),
            OnboardPage(Icons.Rounded.Terminal, R.string.onboard_title_2, R.string.onboard_body_2),
            OnboardPage(Icons.Rounded.AutoAwesome, R.string.onboard_title_3, R.string.onboard_body_3),
        )
    }
    val pagerState = rememberPagerState(pageCount = { pages.size })
    val scope = rememberCoroutineScope()
    val animLevel = LocalAnimationLevel.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StatusChip(
                text = stringResource(R.string.page_indicator, pagerState.currentPage + 1, pages.size),
                tone = StatusTone.Info,
            )
            TextButton(onClick = onFinish) {
                Text(stringResource(R.string.skip))
            }
        }

        HorizontalPager(
            state = pagerState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) { index ->
            val page = pages[index]
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 24.dp),
                horizontalAlignment = Alignment.Start,
                verticalArrangement = Arrangement.Center,
            ) {
                Surface(
                    modifier = Modifier.size(84.dp),
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.primaryContainer,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            page.icon,
                            contentDescription = null,
                            modifier = Modifier.size(42.dp),
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                }
                Spacer(Modifier.height(28.dp))
                Text(
                    stringResource(page.titleRes),
                    style = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    stringResource(page.bodyRes),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                repeat(pages.size) { index ->
                    val selected = pagerState.currentPage == index
                    val width by animateDpAsState(
                        targetValue = if (selected) 28.dp else 8.dp,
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
            val isLast = pagerState.currentPage == pages.lastIndex
            Button(
                onClick = {
                    if (isLast) {
                        onFinish()
                    } else {
                        scope.launch {
                            if (animLevel == "off") {
                                pagerState.scrollToPage(pagerState.currentPage + 1)
                            } else {
                                pagerState.animateScrollToPage(pagerState.currentPage + 1)
                            }
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth().height(54.dp),
                shape = MaterialTheme.shapes.large,
            ) {
                Text(stringResource(if (isLast) R.string.start else R.string.next))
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
)

@Composable
fun PermissionsScreen(
    onBack: (() -> Unit)? = null,
    onContinue: () -> Unit,
) {
    val context = LocalContext.current
    var state by remember { mutableStateOf(List(4) { isPermissionGranted(context, it) }) }
    fun refresh() {
        state = List(4) { isPermissionGranted(context, it) }
    }
    LifecycleResumeEffect(Unit) {
        refresh()
        onPauseOrDispose {}
    }

    val permLauncher = rememberLauncherForActivityResult(RequestMultiplePermissions()) {
        refresh()
    }
    val unavailableMsg = stringResource(R.string.unavailable)

    fun openSettings(action: String) {
        runCatching {
            val intent = Intent(action, Uri.parse("package:${context.packageName}"))
            context.startActivity(intent)
        }.onFailure {
            Toast.makeText(context, unavailableMsg, Toast.LENGTH_LONG).show()
            NativeCore.recordDiagnostic(
                "warn",
                "permissions",
                "Failed opening system settings intent $action: ${it.message}",
                "Open Android App Info manually and grant the permission.",
            )
        }
    }

    fun request(index: Int) {
        when {
            index == 0 && Build.VERSION.SDK_INT >= 33 ->
                permLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
            index == 1 && Build.VERSION.SDK_INT >= 30 ->
                openSettings(AndroidSettings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION)
            index == 1 ->
                permLauncher.launch(
                    arrayOf(
                        Manifest.permission.READ_EXTERNAL_STORAGE,
                        Manifest.permission.WRITE_EXTERNAL_STORAGE,
                    ),
                )
            index == 2 ->
                openSettings(AndroidSettings.ACTION_MANAGE_UNKNOWN_APP_SOURCES)
            index == 3 ->
                openSettings(AndroidSettings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
        }
    }

    val specs = remember {
        listOf(
            PermSpec(R.string.notif, R.string.notif_desc, Icons.Rounded.Notifications),
            PermSpec(R.string.files, R.string.files_desc, Icons.Rounded.FolderOpen),
            PermSpec(R.string.install, R.string.install_desc, Icons.Rounded.Security),
            PermSpec(R.string.battery, R.string.battery_desc, Icons.Rounded.BatteryChargingFull),
        )
    }
    val allowedCount = state.count { it }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        SoraTopBar(
            title = stringResource(R.string.perms),
            subtitle = stringResource(R.string.perms_subtitle),
            onBack = onBack,
        )

        SegmentedCard(contentPadding = PaddingValues(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.perms_progress, allowedCount, specs.size),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                StatusChip(
                    text = stringResource(if (allowedCount == specs.size) R.string.status_ready else R.string.locked),
                    tone = if (allowedCount == specs.size) StatusTone.Success else StatusTone.Neutral,
                )
            }
            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator(
                progress = { allowedCount / specs.size.toFloat() },
                modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape),
            )
        }

        SegmentedCard {
            specs.forEachIndexed { index, spec ->
                val granted = state[index]
                val unlocked = !granted && state.take(index).all { it }
                SegmentedRow(
                    title = stringResource(spec.titleRes),
                    subtitle = stringResource(spec.descRes),
                    icon = spec.icon,
                    showDivider = index < specs.lastIndex,
                    trailing = {
                        when {
                            granted -> Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    stringResource(R.string.done),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            unlocked -> Button(
                                onClick = { request(index) },
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            ) {
                                Text(stringResource(R.string.allow))
                            }
                            else -> OutlinedButton(
                                onClick = {},
                                enabled = false,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            ) {
                                Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(stringResource(R.string.locked))
                            }
                        }
                    },
                )
            }
        }

        if (allowedCount == specs.size) {
            BannerCard(
                title = stringResource(R.string.perms_all_ready),
                body = stringResource(R.string.home_env_missing),
                tone = StatusTone.Success,
                icon = Icons.Rounded.CheckCircle,
            )
        }

        Button(
            onClick = onContinue,
            enabled = state.all { it },
            modifier = Modifier.fillMaxWidth().height(54.dp),
            shape = MaterialTheme.shapes.large,
        ) {
            Text(stringResource(R.string.cont))
        }
    }
}
