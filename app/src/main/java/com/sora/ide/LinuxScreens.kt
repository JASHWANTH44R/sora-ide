package com.sora.ide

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        SoraTopBar(
            title = stringResource(R.string.linux),
            subtitle = stringResource(
                if (capabilities?.ubuntuArch == "armhf") R.string.linux_size_armhf else R.string.linux_size_arm64,
            ),
            onBack = onBack,
        )

        SegmentedCard(contentPadding = PaddingValues(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = state.statusMessage.ifBlank {
                        stringResource(if (state.ready) R.string.l_ready else R.string.l_idle)
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                StatusChip(statusChip, tone)
            }
            if (state.installedArchive != null) {
                Spacer(Modifier.height(4.dp))
                Text(
                    state.installedArchive.orEmpty(),
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (state.busy) {
                Spacer(Modifier.height(12.dp))
                val p = state.progress
                if (p == null) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape))
                } else {
                    LinearProgressIndicator(
                        progress = { p.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape),
                    )
                }
                if (state.bytesDownloaded > 0L) {
                    Spacer(Modifier.height(6.dp))
                    val dl = ShareUtils.formatBytes(state.bytesDownloaded)
                    val speed = ShareUtils.formatBytes(state.bytesPerSec)
                    val text = state.totalBytes?.let { total ->
                        stringResource(R.string.linux_progress_bytes, dl, ShareUtils.formatBytes(total), speed)
                    } ?: stringResource(R.string.linux_progress_only, dl, speed)
                    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (state.filesExtracted > 0L) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        stringResource(R.string.files_count, state.filesExtracted.toInt()),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            if (state.busy) {
                OutlinedButton(onClick = { Linux.stop() }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.stop))
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (state.ready) {
                        Button(onClick = onOpenTerminal, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Rounded.Terminal, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.open_terminal))
                        }
                    } else {
                        Button(
                            onClick = { Linux.install(context, settings.fastProot) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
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
        SectionHeader(stringResource(R.string.linux_selftest_title))
        if (state.checks.isEmpty()) {
            SegmentedCard(contentPadding = PaddingValues(16.dp)) {
                Text(
                    stringResource(R.string.linux_selftest_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            SegmentedCard {
                state.checks.forEachIndexed { idx, check ->
                    SegmentedRow(
                        title = check.name,
                        subtitle = check.detail,
                        icon = if (check.passed) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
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
        SectionHeader(stringResource(R.string.linux_network_title))
        val net = state.networkReport
        if (net == null) {
            SegmentedCard(contentPadding = PaddingValues(16.dp)) {
                Text(
                    stringResource(R.string.linux_network_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            SegmentedCard {
                net.items.forEachIndexed { idx, item ->
                    SegmentedRow(
                        title = item.name,
                        subtitle = "${item.url}\n${item.detail}",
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

        // Terminal & PRoot options
        SectionHeader(stringResource(R.string.linux_options_title))
        SegmentedCard {
            SegmentedRow(
                title = stringResource(R.string.fast_proot),
                subtitle = stringResource(R.string.fast_proot_desc),
                trailing = {
                    Switch(
                        checked = settings.fastProot,
                        onCheckedChange = { v -> onUpdateSettings { it.copy(fastProot = v) } },
                    )
                },
            )
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(stringResource(R.string.terminal_font_size), style = MaterialTheme.typography.titleSmall)
                    Text(
                        stringResource(R.string.terminal_font_value, settings.terminalFontSp),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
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
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
            )
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.terminal_colours), style = MaterialTheme.typography.titleSmall)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    palettes.forEach { pal ->
                        val selected = settings.terminalScheme == pal.id
                        val bg = runCatching { Color(android.graphics.Color.parseColor(pal.background)) }.getOrDefault(Color.Black)
                        val fg = runCatching { Color(android.graphics.Color.parseColor(pal.foreground)) }.getOrDefault(Color.White)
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
                            Box(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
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
        SegmentedCard(contentPadding = PaddingValues(14.dp)) {
            if (state.output.isBlank()) {
                Text(
                    stringResource(R.string.linux_output_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Text(
                    state.output.trimEnd(),
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                )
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
