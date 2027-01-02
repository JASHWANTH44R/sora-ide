package com.sora.ide

import android.graphics.Color as AndroidColor
import android.os.StatFs
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Cached
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.roundToInt

@Composable
fun LinuxScreen(
    settings: AppSettings,
    capabilities: ArchCapabilities?,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onBack: () -> Unit,
    onOpenTerminal: () -> Unit,
) {
    val context = LocalContext.current
    val state by Linux.state.collectAsStateWithLifecycle()
    val palettes = remember { NativeCore.terminalPalettes() }
    var confirmReinstall by remember { mutableStateOf(false) }
    val freeBytes = remember(state.ready, state.busy) {
        runCatching { StatFs(context.filesDir.absolutePath).availableBytes }.getOrDefault(0L)
    }

    LaunchedEffect(Unit) { Linux.refresh() }

    if (confirmReinstall) {
        AlertDialog(
            onDismissRequest = { confirmReinstall = false },
            title = { Text(stringResource(R.string.reinstall_confirm_title)) },
            text = { Text(stringResource(R.string.reinstall_confirm_body)) },
            confirmButton = {
                Button(onClick = {
                    confirmReinstall = false
                    Linux.install(context, settings.fastProot)
                }) { Text(stringResource(R.string.confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmReinstall = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    val tone = when {
        state.busy -> StatusTone.Info
        state.error != null -> StatusTone.Error
        state.ready -> StatusTone.Success
        else -> StatusTone.Warning
    }
    val statusChip = stringResource(
        when {
            state.busy -> R.string.status_busy
            state.error != null -> R.string.status_error
            state.ready -> R.string.status_ready
            else -> R.string.status_missing
        },
    )
    val stageIndex = when (state.phase) {
        "checking", "downloading" -> 0
        "verifying" -> 1
        "extracting" -> 2
        "configuring" -> 3
        "testing" -> 4
        "ready" -> 5
        else -> -1
    }
    val steps = listOf(
        stringResource(R.string.step_download),
        stringResource(R.string.step_verify),
        stringResource(R.string.step_extract),
        stringResource(R.string.step_config),
        stringResource(R.string.step_test),
    )
    val activePalette = palettes.find { it.id == settings.terminalScheme } ?: palettes.firstOrNull()
    val previewBg = remember(activePalette) {
        runCatching { Color(AndroidColor.parseColor(activePalette?.background ?: "#0B1020")) }.getOrDefault(Color(0xFF0B1020))
    }
    val previewFg = remember(activePalette) {
        runCatching { Color(AndroidColor.parseColor(activePalette?.foreground ?: "#E6ECFF")) }.getOrDefault(Color(0xFFE6ECFF))
    }
    val previewCursor = remember(activePalette) {
        runCatching { Color(AndroidColor.parseColor(activePalette?.cursor ?: "#93BAFD")) }.getOrDefault(Color(0xFF93BAFD))
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(SoraTokens.ScreenPadding),
    ) {
        ResponsiveColumn {
            Column(verticalArrangement = Arrangement.spacedBy(SoraTokens.CardGap)) {
                SoraTopBar(
                    title = stringResource(R.string.linux),
                    subtitle = stringResource(
                        if (capabilities?.ubuntuArch == "armhf") R.string.linux_size_armhf else R.string.linux_size_arm64,
                    ),
                    onBack = onBack,
                )

                HeroGradientCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(50.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.linearGradient(
                                        listOf(
                                            Color(0xFFE95420),
                                            MaterialTheme.colorScheme.primary,
                                        ),
                                    ),
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Rounded.Terminal,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(26.dp),
                            )
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                stringResource(R.string.linux_ubuntu_title),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = state.statusMessage.ifBlank {
                                    stringResource(if (state.ready) R.string.l_ready else R.string.l_idle)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        StatusChip(statusChip, tone)
                    }

                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        StatusChip(capabilities?.ubuntuArch ?: "arm64", StatusTone.Info)
                        if (freeBytes > 0L) {
                            StatusChip(
                                stringResource(R.string.setup_free_space, ShareUtils.formatBytes(freeBytes)),
                                if (freeBytes < 1_500_000_000L) StatusTone.Warning else StatusTone.Neutral,
                            )
                        }
                        if (state.checks.isNotEmpty()) {
                            val passCnt = state.checks.count { it.passed }
                            StatusChip(
                                stringResource(R.string.linux_checks_passed, passCnt, state.checks.size),
                                if (passCnt == state.checks.size) StatusTone.Success else StatusTone.Warning,
                            )
                        }
                    }

                    state.installedArchive?.let { archive ->
                        Spacer(Modifier.height(8.dp))
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.55f),
                        ) {
                            Text(
                                archive,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            )
                        }
                    }

                    Spacer(Modifier.height(16.dp))
                    StepRail(
                        steps = steps,
                        activeIndex = stageIndex,
                        allDone = state.ready && !state.busy,
                    )

                    if (state.busy) {
                        Spacer(Modifier.height(16.dp))
                        val p = state.progress?.coerceIn(0f, 1f)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Bottom,
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.weight(1f)) {
                                if (state.bytesDownloaded > 0L) {
                                    val dl = ShareUtils.formatBytes(state.bytesDownloaded)
                                    val speed = ShareUtils.formatBytes(state.bytesPerSec)
                                    Text(
                                        text = state.totalBytes?.let { total ->
                                            stringResource(R.string.linux_progress_bytes, dl, ShareUtils.formatBytes(total), speed)
                                        } ?: stringResource(R.string.linux_progress_only, dl, speed),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (state.filesExtracted > 0L) {
                                    Text(
                                        stringResource(R.string.files_count, state.filesExtracted.toInt()),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                            if (p != null) {
                                Text(
                                    stringResource(R.string.linux_stage_percent, (p * 100f).roundToInt()),
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        if (p == null) {
                            LinearProgressIndicator(
                                modifier = Modifier.fillMaxWidth().height(10.dp).clip(CircleShape),
                            )
                        } else {
                            LinearProgressIndicator(
                                progress = { p },
                                modifier = Modifier.fillMaxWidth().height(10.dp).clip(CircleShape),
                            )
                        }
                    }

                    Spacer(Modifier.height(16.dp))
                    if (state.busy) {
                        OutlinedButton(
                            onClick = { Linux.stop() },
                            modifier = Modifier.fillMaxWidth().heightIn(min = SoraTokens.PrimaryCtaHeight),
                        ) {
                            Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.stop))
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (state.ready) {
                                Button(
                                    onClick = onOpenTerminal,
                                    modifier = Modifier.fillMaxWidth().heightIn(min = SoraTokens.PrimaryCtaHeight),
                                ) {
                                    Icon(Icons.Rounded.Terminal, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(stringResource(R.string.open_terminal))
                                }
                            } else {
                                Button(
                                    onClick = { Linux.install(context, settings.fastProot) },
                                    modifier = Modifier.fillMaxWidth().heightIn(min = SoraTokens.PrimaryCtaHeight),
                                ) {
                                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(stringResource(if (state.error == null) R.string.install_linux else R.string.retry))
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (state.ready) {
                                    OutlinedButton(onClick = { Linux.selfTest(context, settings.fastProot) }) {
                                        Icon(Icons.Rounded.VerifiedUser, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(stringResource(R.string.selftest))
                                    }
                                }
                                OutlinedButton(onClick = { Linux.networkCheck(context) }) {
                                    Icon(Icons.Rounded.NetworkCheck, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(stringResource(R.string.network_check))
                                }
                                if (state.ready) {
                                    OutlinedButton(onClick = { confirmReinstall = true }) {
                                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(stringResource(R.string.reinstall_linux))
                                    }
                                }
                            }
                        }
                    }
                }

                state.error?.let { err ->
                    BannerCard(
                        title = stringResource(R.string.status_error),
                        body = buildString {
                            append(err)
                            state.recoveryHint?.let { append("\n").append(it) }
                        },
                        tone = StatusTone.Error,
                        icon = Icons.Rounded.ErrorOutline,
                    )
                }

                // Self-test checks
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SectionHeader(stringResource(R.string.linux_selftest_title))
                    if (state.checks.isNotEmpty()) {
                        val passed = state.checks.count { it.passed }
                        StatusChip(
                            stringResource(R.string.linux_checks_passed, passed, state.checks.size),
                            if (passed == state.checks.size) StatusTone.Success else StatusTone.Warning,
                        )
                    }
                }
                if (state.checks.isEmpty()) {
                    EmptyStateCard(
                        icon = Icons.Rounded.VerifiedUser,
                        title = stringResource(R.string.linux_selftest_title),
                        body = stringResource(R.string.linux_selftest_empty),
                        actionLabel = if (state.ready && !state.busy) stringResource(R.string.selftest) else null,
                        onAction = if (state.ready && !state.busy) ({ Linux.selfTest(context, settings.fastProot) }) else null,
                    )
                } else {
                    SegmentedCard {
                        state.checks.forEachIndexed { idx, check ->
                            SegmentedRow(
                                title = check.name,
                                subtitle = check.detail,
                                icon = if (check.passed) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                                iconTint = if (check.passed) Color(0xFF16A34A) else MaterialTheme.colorScheme.error,
                                showDivider = idx < state.checks.lastIndex,
                                trailing = {
                                    StatusChip(
                                        text = stringResource(if (check.passed) R.string.status_pass else R.string.status_fail),
                                        tone = if (check.passed) StatusTone.Success else StatusTone.Error,
                                    )
                                },
                            )
                        }
                    }
                }

                // Network check report
                val net = state.networkReport
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SectionHeader(stringResource(R.string.linux_network_title))
                    if (net != null && net.items.isNotEmpty()) {
                        val okItems = net.items.filter { it.ok && it.latencyMs > 0L }
                        if (okItems.isNotEmpty()) {
                            val avg = okItems.map { it.latencyMs }.average().roundToInt()
                            StatusChip(stringResource(R.string.linux_avg_latency, avg), StatusTone.Info)
                        }
                    }
                }
                if (net == null) {
                    EmptyStateCard(
                        icon = Icons.Rounded.Public,
                        title = stringResource(R.string.linux_network_title),
                        body = stringResource(R.string.linux_network_empty),
                        actionLabel = if (!state.busy) stringResource(R.string.network_check) else null,
                        onAction = if (!state.busy) ({ Linux.networkCheck(context) }) else null,
                    )
                } else {
                    SegmentedCard {
                        net.items.forEachIndexed { idx, item ->
                            SegmentedRow(
                                title = item.name,
                                subtitle = "${item.url}\n${item.detail}",
                                icon = if (item.ok) Icons.Rounded.NetworkCheck else Icons.Rounded.ErrorOutline,
                                iconTint = if (item.ok) Color(0xFF0F766E) else MaterialTheme.colorScheme.error,
                                showDivider = idx < net.items.lastIndex,
                                trailing = {
                                    StatusChip(
                                        text = stringResource(if (item.ok) R.string.status_pass else R.string.status_fail),
                                        tone = if (item.ok) StatusTone.Success else StatusTone.Error,
                                    )
                                },
                            )
                        }
                    }
                }

                // PRoot & Build Speed
                SectionHeader(stringResource(R.string.linux_section_speed))
                SegmentedCard {
                    SegmentedRow(
                        title = stringResource(R.string.fast_proot),
                        subtitle = stringResource(R.string.fast_proot_desc),
                        icon = Icons.Rounded.Bolt,
                        iconTint = Color(0xFFD97706),
                        trailing = { Switch(settings.fastProot, { v -> onUpdateSettings { it.copy(fastProot = v) } }) },
                    )
                    SegmentedRow(
                        title = stringResource(R.string.speed_warmup),
                        subtitle = stringResource(R.string.speed_warmup_desc),
                        icon = Icons.Rounded.Speed,
                        iconTint = Color(0xFF2563EB),
                        trailing = { Switch(settings.gradleWarmup, { v -> onUpdateSettings { it.copy(gradleWarmup = v) } }) },
                    )
                    SegmentedRow(
                        title = stringResource(R.string.speed_config_cache),
                        subtitle = stringResource(R.string.speed_config_cache_desc),
                        icon = Icons.Rounded.Cached,
                        iconTint = Color(0xFF0F766E),
                        trailing = { Switch(settings.gradleConfigCache, { v -> onUpdateSettings { it.copy(gradleConfigCache = v) } }) },
                    )
                    SegmentedRow(
                        title = stringResource(R.string.speed_skip_lint),
                        subtitle = stringResource(R.string.speed_skip_lint_desc),
                        icon = Icons.Rounded.CheckCircle,
                        iconTint = Color(0xFF16A34A),
                        trailing = { Switch(settings.skipReleaseLint, { v -> onUpdateSettings { it.copy(skipReleaseLint = v) } }) },
                    )
                    SegmentedRow(
                        title = stringResource(R.string.speed_kotlin_inproc),
                        subtitle = stringResource(R.string.speed_kotlin_inproc_desc),
                        icon = Icons.Rounded.Memory,
                        iconTint = Color(0xFF7C3AED),
                        showDivider = false,
                        trailing = { Switch(settings.kotlinInProcess, { v -> onUpdateSettings { it.copy(kotlinInProcess = v) } }) },
                    )
                }

                // Terminal Style
                SectionHeader(stringResource(R.string.linux_section_terminal_style))
                SegmentedCard {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(Icons.Rounded.TextFields, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                                Text(stringResource(R.string.terminal_font_size), style = MaterialTheme.typography.titleSmall)
                            }
                            StatusChip(stringResource(R.string.terminal_font_value, settings.terminalFontSp), StatusTone.Info)
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(12, 14, 16, 18).forEach { spVal ->
                                FilterChip(
                                    selected = settings.terminalFontSp == spVal,
                                    onClick = { onUpdateSettings { it.copy(terminalFontSp = spVal) } },
                                    label = { Text("${spVal}sp") },
                                )
                            }
                        }
                        Slider(
                            value = settings.terminalFontSp.toFloat(),
                            onValueChange = { v -> onUpdateSettings { it.copy(terminalFontSp = v.roundToInt()) } },
                            valueRange = 10f..24f,
                            steps = 13,
                        )
                    }
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                    )
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(Icons.Rounded.Palette, null, tint = Color(0xFF7C3AED), modifier = Modifier.size(20.dp))
                            Text(stringResource(R.string.terminal_colours), style = MaterialTheme.typography.titleSmall)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            palettes.forEach { pal ->
                                val selected = settings.terminalScheme == pal.id
                                val bg = runCatching { Color(AndroidColor.parseColor(pal.background)) }.getOrDefault(Color.Black)
                                val fg = runCatching { Color(AndroidColor.parseColor(pal.foreground)) }.getOrDefault(Color.White)
                                Surface(
                                    shape = MaterialTheme.shapes.medium,
                                    color = bg,
                                    modifier = Modifier
                                        .clip(MaterialTheme.shapes.medium)
                                        .border(
                                            width = if (selected) 2.5.dp else 1.dp,
                                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                            shape = MaterialTheme.shapes.medium,
                                        )
                                        .clickable { onUpdateSettings { it.copy(terminalScheme = pal.id) } },
                                ) {
                                    Row(
                                        Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Box(Modifier.size(10.dp).clip(CircleShape).background(fg))
                                        Text(
                                            paletteDisplayName(pal.id, pal.name),
                                            color = fg,
                                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                        )
                                    }
                                }
                            }
                        }
                        // Live multi-line terminal preview
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.medium,
                            color = previewBg,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    stringResource(R.string.linux_palette_preview).uppercase(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = previewFg.copy(alpha = 0.55f),
                                    letterSpacing = 0.8.sp,
                                )
                                Text(
                                    "$ ${stringResource(R.string.linux_preview_cmd)}",
                                    color = previewCursor,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = settings.terminalFontSp.coerceIn(11, 18).sp,
                                )
                                Text(
                                    stringResource(R.string.linux_preview_out),
                                    color = previewFg.copy(alpha = 0.85f),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = (settings.terminalFontSp.coerceIn(11, 18) - 1).sp,
                                )
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        stringResource(R.string.linux_preview_sample),
                                        color = previewFg,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = settings.terminalFontSp.coerceIn(11, 18).sp,
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Box(Modifier.size(width = 7.dp, height = 14.dp).background(previewCursor))
                                }
                            }
                        }
                    }
                }

                // Output log
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SectionHeader(stringResource(R.string.linux_output_title))
                    Row {
                        IconButton(
                            enabled = state.output.isNotBlank(),
                            onClick = { ShareUtils.copyText(context, "sora-linux-output", state.output) },
                        ) { Icon(Icons.Rounded.ContentCopy, contentDescription = stringResource(R.string.copy)) }
                        IconButton(
                            enabled = state.output.isNotBlank(),
                            onClick = { ShareUtils.shareLog(context, "sora-linux-output.txt", state.output) },
                        ) { Icon(Icons.Rounded.Share, contentDescription = stringResource(R.string.share)) }
                        IconButton(
                            enabled = state.output.isNotBlank(),
                            onClick = { Linux.clearOutput() },
                        ) { Icon(Icons.Rounded.DeleteOutline, contentDescription = stringResource(R.string.clear)) }
                    }
                }
                ConsoleLogBox(
                    text = state.output,
                    emptyText = stringResource(R.string.linux_output_empty),
                )
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun paletteDisplayName(id: String, fallback: String): String = when (id) {
    "midnight" -> stringResource(R.string.palette_midnight)
    "true_black" -> stringResource(R.string.palette_true_black)
    "dracula" -> stringResource(R.string.palette_dracula)
    "solarized_dark" -> stringResource(R.string.palette_solarized_dark)
    "light_paper" -> stringResource(R.string.palette_light_paper)
    else -> fallback
}
