package com.sora.ide

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SetupScreen(
    settings: AppSettings,
    capabilities: ArchCapabilities?,
    onBack: () -> Unit,
    onOpenLinux: () -> Unit,
) {
    val context = LocalContext.current
    val linux by Linux.state.collectAsStateWithLifecycle()
    val state by Toolchain.state.collectAsStateWithLifecycle()
    val compat by Toolchain.compat.collectAsStateWithLifecycle()
    val catalog = remember { NativeCore.toolchainCatalog() }
    var pickingTool by remember { mutableStateOf<ToolSpec?>(null) }

    LaunchedEffect(Unit) {
        Linux.refresh()
        Toolchain.refresh()
    }

    val is64 = capabilities?.fullToolchainSupported ?: true

    pickingTool?.let { tool ->
        val selected = state.manifest.selected[tool.id] ?: tool.defaultVersion
        ModalBottomSheet(onDismissRequest = { pickingTool = null }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    "${tool.name} • ${stringResource(R.string.setup_pick_version)}",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                SegmentedCard {
                    tool.versions.forEachIndexed { idx, ver ->
                        SegmentedRow(
                            title = ver.label,
                            subtitle = buildString {
                                append(stringResource(R.string.setup_size_est, ShareUtils.formatBytes(ver.sizeBytes)))
                                append(" • ").append(ver.checksumAlgo.uppercase())
                                ver.note?.let { append("\n").append(it) }
                            },
                            showDivider = idx < tool.versions.lastIndex,
                            onClick = {
                                Toolchain.select(tool.id, ver.version)
                                pickingTool = null
                            },
                            trailing = {
                                if (ver.version == selected) {
                                    StatusChip(stringResource(R.string.status_ready), StatusTone.Success)
                                } else if (ver.recommended) {
                                    StatusChip(stringResource(R.string.setup_recommended), StatusTone.Info)
                                }
                            },
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    val queueAll = remember(catalog, state.manifest) {
        catalog.tools.mapNotNull { spec ->
            if (state.manifest.skipped.contains(spec.id) || state.manifest.installed.containsKey(spec.id)) null
            else spec.id to (state.manifest.selected[spec.id] ?: spec.defaultVersion)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        SoraTopBar(
            title = stringResource(R.string.setup_title),
            subtitle = stringResource(R.string.setup_subtitle),
            onBack = onBack,
        )

        if (!is64) {
            BannerCard(
                title = stringResource(R.string.home_arch_warning_title),
                body = stringResource(R.string.setup_32bit_blocked),
                tone = StatusTone.Warning,
                icon = Icons.Rounded.WarningAmber,
            )
        }

        // Step 0: Ubuntu 24.04 prerequisite
        SegmentedCard(contentPadding = PaddingValues(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(stringResource(R.string.setup_step_ubuntu), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        stringResource(if (linux.ready) R.string.l_ready else R.string.setup_ubuntu_needed),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                StatusChip(
                    text = stringResource(if (linux.ready) R.string.status_ready else R.string.status_missing),
                    tone = if (linux.ready) StatusTone.Success else StatusTone.Warning,
                )
            }
            if (!linux.ready) {
                Spacer(Modifier.height(10.dp))
                Button(onClick = onOpenLinux, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.home_open_linux))
                }
            }
        }

        // Target AGP selector & compatibility status
        if (catalog.agpBands.isNotEmpty()) {
            SectionHeader(stringResource(R.string.setup_agp_target))
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                catalog.agpBands.forEach { band ->
                    FilterChip(
                        selected = state.manifest.targetAgp == band,
                        onClick = { Toolchain.setTargetAgp(band) },
                        label = { Text("AGP $band") },
                    )
                }
            }
        }

        if (compat.blocked) {
            BannerCard(
                title = stringResource(R.string.setup_compat_blocked),
                body = compat.issues.joinToString("\n\n") { "• ${it.title}\n  ${it.detail}" },
                tone = StatusTone.Error,
                icon = Icons.Rounded.Block,
            )
        } else {
            BannerCard(
                title = stringResource(R.string.setup_compat_ok, state.manifest.targetAgp),
                body = if (queueAll.isEmpty()) stringResource(R.string.setup_nothing_queued)
                else stringResource(R.string.setup_size_est, ShareUtils.formatBytes(queueAll.sumOf { (id, ver) ->
                    catalog.tools.find { it.id == id }?.versions?.find { it.version == ver }?.sizeBytes ?: 0L
                })),
                tone = StatusTone.Success,
                icon = Icons.Rounded.CheckCircle,
            )
        }

        // Active progress / Install All bar
        SegmentedCard(contentPadding = PaddingValues(16.dp)) {
            if (state.busy) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        state.statusMessage,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    if (state.queueTotal > 0) {
                        StatusChip(
                            stringResource(R.string.setup_queue_progress, (state.queueDone + 1).coerceAtMost(state.queueTotal), state.queueTotal),
                            StatusTone.Info,
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                val p = state.progress
                if (p == null) {
                    LinearProgressIndicator(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape))
                } else {
                    LinearProgressIndicator(progress = { p.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape))
                }
                if (state.bytesDownloaded > 0L) {
                    Spacer(Modifier.height(6.dp))
                    val dl = ShareUtils.formatBytes(state.bytesDownloaded)
                    val speed = ShareUtils.formatBytes(state.bytesPerSec)
                    Text(
                        state.totalBytes?.let {
                            stringResource(R.string.linux_progress_bytes, dl, ShareUtils.formatBytes(it), speed)
                        } ?: stringResource(R.string.linux_progress_only, dl, speed),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (state.filesExtracted > 0L) {
                    Text(
                        stringResource(R.string.files_count, state.filesExtracted.toInt()),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(12.dp))
                OutlinedButton(onClick = { Toolchain.stop() }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.stop))
                }
            } else {
                Button(
                    onClick = { Toolchain.install(context, queueAll, settings.fastProot) },
                    enabled = is64 && linux.ready && !compat.blocked && queueAll.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                ) {
                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.setup_install_all))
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

        // Tool list
        catalog.tools.forEach { tool ->
            val selectedVer = state.manifest.selected[tool.id] ?: tool.defaultVersion
            val verSpec = tool.versions.find { it.version == selectedVer } ?: tool.versions.first()
            val installed = state.manifest.installed[tool.id]
            val skipped = state.manifest.skipped.contains(tool.id)
            val isActive = state.busy && state.activeToolId == tool.id

            SegmentedCard(contentPadding = PaddingValues(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            "${tool.stepOrder}. ${tool.name}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            tool.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    StatusChip(
                        text = stringResource(
                            when {
                                isActive -> R.string.status_busy
                                installed != null -> R.string.setup_installed
                                skipped -> R.string.setup_skipped
                                !is64 -> R.string.status_warning
                                else -> R.string.status_missing
                            },
                        ),
                        tone = when {
                            isActive -> StatusTone.Info
                            installed != null -> StatusTone.Success
                            skipped -> StatusTone.Neutral
                            !is64 -> StatusTone.Warning
                            else -> StatusTone.Neutral
                        },
                    )
                }

                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "${verSpec.label} • ${stringResource(R.string.setup_size_est, ShareUtils.formatBytes(verSpec.sizeBytes))}",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f),
                    )
                    if (tool.versions.size > 1) {
                        TextButton(
                            enabled = !state.busy,
                            onClick = { pickingTool = tool },
                        ) { Text(stringResource(R.string.setup_pick_version)) }
                    }
                }

                installed?.let {
                    Text(
                        stringResource(R.string.setup_installed_version, it.version, it.filesExtracted.toInt()),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                ) {
                    OutlinedButton(
                        enabled = !state.busy,
                        onClick = { Toolchain.setSkipped(tool.id, !skipped) },
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    ) { Text(stringResource(if (skipped) R.string.setup_unskip else R.string.setup_skip)) }
                    Button(
                        enabled = !state.busy && is64 && linux.ready && !compat.blocked,
                        onClick = { Toolchain.install(context, listOf(tool.id to verSpec.version), settings.fastProot) },
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    ) {
                        Text(
                            stringResource(
                                when {
                                    state.error != null && state.activeToolId == tool.id -> R.string.retry
                                    installed != null -> R.string.setup_reinstall
                                    else -> R.string.setup_install
                                },
                            ),
                        )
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
            SectionHeader(stringResource(R.string.setup_output_title))
            Row {
                IconButton(
                    enabled = state.output.isNotBlank(),
                    onClick = { ShareUtils.copyText(context, "sora-toolchain", state.output) },
                ) { Icon(Icons.Rounded.ContentCopy, contentDescription = stringResource(R.string.copy)) }
                IconButton(
                    enabled = state.output.isNotBlank(),
                    onClick = { ShareUtils.shareLog(context, "sora-toolchain.txt", state.output) },
                ) { Icon(Icons.Rounded.Share, contentDescription = stringResource(R.string.share)) }
            }
        }
        SegmentedCard(contentPadding = PaddingValues(14.dp)) {
            Text(
                text = state.output.ifBlank { stringResource(R.string.setup_output_empty) }.trimEnd(),
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                color = if (state.output.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
fun ToolchainSettingsScreen(
    settings: AppSettings,
    onOpenSetup: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val state by Toolchain.state.collectAsStateWithLifecycle()
    val catalog = remember { NativeCore.toolchainCatalog() }
    var pendingRemove by remember { mutableStateOf<Pair<InstalledTool, List<String>>?>(null) }

    LaunchedEffect(Unit) { Toolchain.refresh() }

    pendingRemove?.let { (entry, deps) ->
        val name = catalog.tools.find { it.id == entry.toolId }?.name ?: entry.toolId
        AlertDialog(
            onDismissRequest = { pendingRemove = null },
            title = { Text(stringResource(R.string.toolchain_remove_title, name)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.toolchain_remove_body, name, entry.version))
                    if (deps.isNotEmpty()) {
                        val depNames = deps.joinToString("\n") { id ->
                            "• " + (catalog.tools.find { it.id == id }?.name ?: id)
                        }
                        Text(
                            stringResource(R.string.toolchain_remove_dependents, depNames),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    pendingRemove = null
                    Toolchain.remove(entry.toolId)
                }) { Text(stringResource(R.string.toolchain_remove)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingRemove = null }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    val installedList = state.manifest.installed.values.toList()
    val totalBytes = installedList.sumOf { it.sizeBytes }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        SoraTopBar(
            title = stringResource(R.string.toolchain_title),
            subtitle = stringResource(R.string.toolchain_installed_count, installedList.size, ShareUtils.formatBytes(totalBytes)),
            onBack = onBack,
        )

        Button(onClick = onOpenSetup, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.toolchain_setup_again))
        }

        if (installedList.isEmpty()) {
            SegmentedCard(contentPadding = PaddingValues(18.dp)) {
                Text(
                    stringResource(R.string.toolchain_none_installed),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            SegmentedCard {
                installedList.forEachIndexed { idx, entry ->
                    val name = catalog.tools.find { it.id == entry.toolId }?.name ?: entry.toolId
                    SegmentedRow(
                        title = "$name (${entry.version})",
                        subtitle = "${stringResource(R.string.files_count, entry.filesExtracted.toInt())} • ${ShareUtils.formatBytes(entry.sizeBytes)}\n${entry.homeDir}",
                        showDivider = idx < installedList.lastIndex,
                        trailing = {
                            IconButton(
                                enabled = !state.busy,
                                onClick = {
                                    pendingRemove = entry to Toolchain.dependents(entry.toolId)
                                },
                            ) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = stringResource(R.string.toolchain_remove))
                            }
                        },
                    )
                }
            }
        }

        SectionHeader(stringResource(R.string.toolchain_lsp_section))
        val lsps = listOf("lsp_kotlin", "lsp_java", "lsp_clangd")
        SegmentedCard {
            lsps.forEachIndexed { idx, id ->
                val spec = catalog.tools.find { it.id == id }
                val installed = state.manifest.installed[id]
                SegmentedRow(
                    title = spec?.name ?: id,
                    subtitle = installed?.let { stringResource(R.string.setup_installed_version, it.version, it.filesExtracted.toInt()) } ?: stringResource(R.string.status_missing),
                    showDivider = idx < lsps.lastIndex,
                    trailing = {
                        OutlinedButton(
                            enabled = !state.busy && installed != null,
                            onClick = { Toolchain.testLsp(context, id, settings.fastProot) },
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.toolchain_test_lsp))
                        }
                    },
                )
            }
        }

        state.lastLspTest?.let { res ->
            BannerCard(
                title = stringResource(R.string.toolchain_lsp_result, res.toolId, res.latencyMs),
                body = res.output.ifBlank { if (res.ok) "OK" else "Failed" },
                tone = if (res.ok) StatusTone.Success else StatusTone.Error,
                icon = if (res.ok) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
            )
        }
    }
}
