package com.sora.ide

import android.os.StatFs
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.roundToInt

private fun toolAccent(id: String): Color = when {
    id.startsWith("jdk") -> Color(0xFFD97706)
    id.startsWith("gradle") -> Color(0xFF0F766E)
    id.startsWith("kotlin") -> Color(0xFF7C3AED)
    id.startsWith("lsp") -> Color(0xFF2563EB)
    id.startsWith("ndk") || id.startsWith("cmake") || id.startsWith("ninja") -> Color(0xFFBE123C)
    else -> Color(0xFF15803D)
}

private fun toolCategory(id: String): String = when {
    id.startsWith("jdk") || id.startsWith("gradle") || id.startsWith("kotlin") -> "build"
    id.startsWith("lsp") -> "lsp"
    id.startsWith("ndk") || id.startsWith("cmake") || id.startsWith("ninja") -> "native"
    else -> "sdk"
}

private fun isOptionalTool(id: String): Boolean =
    id.startsWith("lsp") || id.startsWith("ndk") || id.startsWith("cmake") || id.startsWith("ninja")

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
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
    var categoryFilter by remember { mutableStateOf("all") }
    var searchQuery by remember { mutableStateOf("") }
    val freeBytes = remember(state.manifest.installed.size, state.busy) {
        runCatching { StatFs(context.filesDir.absolutePath).availableBytes }.getOrDefault(0L)
    }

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
                    .padding(horizontal = SoraTokens.ScreenPadding, vertical = SoraTokens.CardGap),
                verticalArrangement = Arrangement.spacedBy(SoraTokens.CardGap),
            ) {
                Text(
                    "${tool.name} • ${stringResource(R.string.setup_pick_version)}",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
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
    val queueSizeBytes = remember(catalog, queueAll) {
        queueAll.sumOf { (id, ver) ->
            catalog.tools.find { it.id == id }?.versions?.find { it.version == ver }?.sizeBytes ?: 0L
        }
    }
    val installedCount = state.manifest.installed.size
    val totalCount = catalog.tools.size.coerceAtLeast(1)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(SoraTokens.ScreenPadding),
    ) {
        ResponsiveColumn {
            Column(verticalArrangement = Arrangement.spacedBy(SoraTokens.CardGap)) {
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

                // Compact Summary Hero Card
                HeroGradientCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            stringResource(R.string.setup_installed_summary, installedCount, catalog.tools.size),
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        StatusChip("AGP ${state.manifest.targetAgp}", if (compat.blocked) StatusTone.Error else StatusTone.Info)
                    }

                    Spacer(Modifier.height(SoraTokens.RowGap))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (queueAll.isEmpty()) stringResource(R.string.setup_nothing_queued)
                            else stringResource(R.string.setup_size_est, ShareUtils.formatBytes(queueSizeBytes)),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (freeBytes > 0L) {
                            Spacer(Modifier.width(8.dp))
                            val lowSpace = queueSizeBytes > 0L && freeBytes < queueSizeBytes + 500_000_000L
                            StatusChip(
                                stringResource(
                                    if (lowSpace) R.string.setup_low_space else R.string.setup_free_space,
                                    ShareUtils.formatBytes(freeBytes),
                                ),
                                if (lowSpace) StatusTone.Warning else StatusTone.Neutral,
                            )
                        }
                    }

                    Spacer(Modifier.height(SoraTokens.CardGap))
                    val barFrac = if (state.busy) state.progress?.coerceIn(0f, 1f) else (installedCount.toFloat() / totalCount.toFloat())
                    if (barFrac == null) {
                        LinearProgressIndicator(Modifier.fillMaxWidth().height(SoraTokens.ProgressThin).clip(CircleShape))
                    } else {
                        LinearProgressIndicator(
                            progress = { barFrac },
                            modifier = Modifier.fillMaxWidth().height(SoraTokens.ProgressThin).clip(CircleShape),
                        )
                    }

                    Spacer(Modifier.height(SoraTokens.CardGap))
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.6f),
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    Icons.Rounded.Terminal,
                                    contentDescription = null,
                                    tint = if (linux.ready) Color(0xFF16A34A) else Color(0xFFD97706),
                                    modifier = Modifier.size(16.dp),
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        stringResource(R.string.setup_step_ubuntu),
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        stringResource(if (linux.ready) R.string.l_ready else R.string.setup_ubuntu_needed),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (linux.ready) {
                                    StatusChip(stringResource(R.string.status_ready), StatusTone.Success)
                                }
                            }
                            if (!linux.ready) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                    CompactOutlinedButton(
                                        text = stringResource(R.string.home_open_linux),
                                        onClick = onOpenLinux,
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(SoraTokens.CardGap))
                    if (state.busy) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                state.statusMessage,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (state.queueTotal > 0) {
                                Spacer(Modifier.width(6.dp))
                                StatusChip(
                                    stringResource(R.string.setup_queue_progress, (state.queueDone + 1).coerceAtMost(state.queueTotal), state.queueTotal),
                                    StatusTone.Info,
                                )
                            }
                        }
                        if (state.bytesDownloaded > 0L) {
                            Spacer(Modifier.height(2.dp))
                            val dl = ShareUtils.formatBytes(state.bytesDownloaded)
                            val speed = ShareUtils.formatBytes(state.bytesPerSec)
                            val pct = state.progress?.let { " • " + stringResource(R.string.linux_stage_percent, (it * 100f).roundToInt()) }.orEmpty()
                            Text(
                                (state.totalBytes?.let {
                                    stringResource(R.string.linux_progress_bytes, dl, ShareUtils.formatBytes(it), speed)
                                } ?: stringResource(R.string.linux_progress_only, dl, speed)) + pct,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (state.filesExtracted > 0L) {
                            Text(
                                stringResource(R.string.files_count, state.filesExtracted.toInt()),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Spacer(Modifier.height(SoraTokens.RowGap))
                        OutlinedButton(
                            onClick = { Toolchain.stop() },
                            modifier = Modifier.fillMaxWidth().heightIn(min = SoraTokens.PrimaryCtaHeight),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        ) {
                            Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.stop), style = MaterialTheme.typography.labelLarge, maxLines = 1)
                        }
                    } else {
                        Button(
                            onClick = { Toolchain.install(context, queueAll, settings.fastProot) },
                            enabled = is64 && linux.ready && !compat.blocked && queueAll.isNotEmpty(),
                            modifier = Modifier.fillMaxWidth().heightIn(min = SoraTokens.PrimaryCtaHeight),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        ) {
                            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                if (queueAll.isNotEmpty()) {
                                    stringResource(R.string.setup_install_all_size, ShareUtils.formatBytes(queueSizeBytes))
                                } else {
                                    stringResource(R.string.setup_install_all)
                                },
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                // Target AGP selector & quick preset buttons (separate rows to prevent 1-letter wrap)
                if (catalog.agpBands.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CompactTextButton(
                            text = stringResource(R.string.setup_skip_optional),
                            enabled = !state.busy,
                            onClick = {
                                catalog.tools.filter { isOptionalTool(it.id) }.forEach { Toolchain.setSkipped(it.id, true) }
                            },
                        )
                        CompactTextButton(
                            text = stringResource(R.string.setup_restore_optional),
                            enabled = !state.busy && state.manifest.skipped.isNotEmpty(),
                            onClick = {
                                catalog.tools.forEach { Toolchain.setSkipped(it.id, false) }
                            },
                        )
                    }
                    SectionHeader(stringResource(R.string.setup_agp_target))
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        catalog.agpBands.forEach { band ->
                            FilterChip(
                                selected = state.manifest.targetAgp == band,
                                onClick = { Toolchain.setTargetAgp(band) },
                                label = { Text("AGP $band", style = MaterialTheme.typography.labelMedium, maxLines = 1) },
                                modifier = Modifier.heightIn(min = SoraTokens.ChipMinHeight),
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
                        else stringResource(R.string.setup_size_est, ShareUtils.formatBytes(queueSizeBytes)),
                        tone = StatusTone.Success,
                        icon = Icons.Rounded.CheckCircle,
                    )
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

                // Tool search & queue summary
                val skippedCount = state.manifest.skipped.size
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text(stringResource(R.string.setup_search_hint)) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.clear), modifier = Modifier.size(18.dp))
                            }
                        }
                    },
                    singleLine = true,
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth(),
                )
                StatusChip(
                    stringResource(R.string.setup_queue_summary, queueAll.size, skippedCount, installedCount),
                    StatusTone.Neutral,
                )

                // Category filter chips
                val categories = listOf(
                    "all" to R.string.setup_filter_all,
                    "build" to R.string.setup_filter_build,
                    "sdk" to R.string.setup_filter_sdk,
                    "native" to R.string.setup_filter_native,
                    "lsp" to R.string.setup_filter_lsp,
                )
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    categories.forEach { (id, res) ->
                        val count = if (id == "all") catalog.tools.size else catalog.tools.count { toolCategory(it.id) == id }
                        FilterChip(
                            selected = categoryFilter == id,
                            onClick = { categoryFilter = id },
                            label = { Text("${stringResource(res)} ($count)", style = MaterialTheme.typography.labelMedium, maxLines = 1) },
                            modifier = Modifier.heightIn(min = SoraTokens.ChipMinHeight),
                        )
                    }
                }

                // Compact 4-row Tool Cards
                val qNorm = searchQuery.trim().lowercase()
                val visibleTools = catalog.tools.filter { tool ->
                    (categoryFilter == "all" || toolCategory(tool.id) == categoryFilter) &&
                        (qNorm.isEmpty() || tool.name.lowercase().contains(qNorm) || tool.description.lowercase().contains(qNorm) || tool.id.lowercase().contains(qNorm))
                }
                if (visibleTools.isEmpty()) {
                    EmptyStateCard(
                        icon = Icons.Rounded.Search,
                        title = stringResource(R.string.setup_title),
                        body = stringResource(R.string.setup_no_matches),
                        actionLabel = stringResource(R.string.templates_clear_filters),
                        onAction = { searchQuery = ""; categoryFilter = "all" },
                    )
                }
                visibleTools.forEach { tool ->
                    val selectedVer = state.manifest.selected[tool.id] ?: tool.defaultVersion
                    val verSpec = tool.versions.find { it.version == selectedVer } ?: tool.versions.first()
                    val installed = state.manifest.installed[tool.id]
                    val skipped = state.manifest.skipped.contains(tool.id)
                    val isActive = state.busy && state.activeToolId == tool.id
                    val accent = toolAccent(tool.id)
                    val catIcon = when (toolCategory(tool.id)) {
                        "build" -> Icons.Rounded.Build
                        "lsp" -> Icons.Rounded.Code
                        "native" -> Icons.Rounded.Memory
                        else -> Icons.Rounded.Terminal
                    }

                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(
                            width = if (isActive) 1.5.dp else 1.dp,
                            color = if (isActive) accent else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                        ),
                    ) {
                        Column(
                            Modifier.padding(
                                start = SoraTokens.CardPadding,
                                end = SoraTokens.CardPadding,
                                top = SoraTokens.CardPadding,
                                bottom = 4.dp,
                            ),
                            verticalArrangement = Arrangement.spacedBy(SoraTokens.RowGap),
                        ) {
                            // Row 1: 32dp icon, title, small status chip
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(SoraTokens.IconSize)
                                        .clip(CircleShape)
                                        .background(accent.copy(alpha = 0.16f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(catIcon, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
                                }
                                Text(
                                    "${tool.stepOrder}. ${tool.name}",
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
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

                            // Row 2: full-width description (max 2 lines)
                            Text(
                                tool.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )

                            if (isActive) {
                                val p = state.progress?.coerceIn(0f, 1f)
                                if (p == null) {
                                    LinearProgressIndicator(Modifier.fillMaxWidth().height(SoraTokens.ProgressThin).clip(CircleShape))
                                } else {
                                    LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth().height(SoraTokens.ProgressThin).clip(CircleShape))
                                }
                            }

                            // Row 3: version dropdown and download size (no separate "N versions" chip)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Surface(
                                    shape = MaterialTheme.shapes.small,
                                    color = accent.copy(alpha = 0.10f),
                                    modifier = Modifier.weight(1f, fill = false).heightIn(min = SoraTokens.ChipMinHeight),
                                    onClick = { if (!state.busy && tool.versions.size > 1) pickingTool = tool },
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                                    ) {
                                        Text(
                                            verSpec.label,
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                            color = accent,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (tool.versions.size > 1) {
                                            Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null, tint = accent, modifier = Modifier.size(14.dp))
                                        }
                                    }
                                }
                                StatusChip(ShareUtils.formatBytes(verSpec.sizeBytes), StatusTone.Neutral)
                            }

                            installed?.let {
                                Text(
                                    stringResource(R.string.setup_installed_version, it.version, it.filesExtracted.toInt()),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }

                            // Row 4: Skip and Install aligned right (32dp visible pill, 48dp touch target)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                CompactOutlinedButton(
                                    text = stringResource(if (skipped) R.string.setup_unskip else R.string.setup_skip),
                                    enabled = !state.busy,
                                    onClick = { Toolchain.setSkipped(tool.id, !skipped) },
                                )
                                CompactPrimaryButton(
                                    text = stringResource(
                                        when {
                                            state.error != null && state.activeToolId == tool.id -> R.string.retry
                                            installed != null -> R.string.setup_reinstall
                                            else -> R.string.setup_install
                                        },
                                    ),
                                    enabled = !state.busy && is64 && linux.ready && !compat.blocked,
                                    onClick = { Toolchain.install(context, listOf(tool.id to verSpec.version), settings.fastProot) },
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
                        ) { Icon(Icons.Rounded.ContentCopy, contentDescription = stringResource(R.string.copy), modifier = Modifier.size(18.dp)) }
                        IconButton(
                            enabled = state.output.isNotBlank(),
                            onClick = { ShareUtils.shareLog(context, "sora-toolchain.txt", state.output) },
                        ) { Icon(Icons.Rounded.Share, contentDescription = stringResource(R.string.share), modifier = Modifier.size(18.dp)) }
                    }
                }
                ConsoleLogBox(
                    text = state.output,
                    emptyText = stringResource(R.string.setup_output_empty),
                )
                Spacer(Modifier.height(SoraTokens.CardGap))
            }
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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(SoraTokens.ScreenPadding),
    ) {
        ResponsiveColumn {
            Column(verticalArrangement = Arrangement.spacedBy(SoraTokens.CardGap)) {
                SoraTopBar(
                    title = stringResource(R.string.toolchain_title),
                    subtitle = stringResource(R.string.toolchain_installed_count, installedList.size, ShareUtils.formatBytes(totalBytes)),
                    onBack = onBack,
                )

                HeroGradientCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        ExpressiveIconBadge(
                            icon = Icons.Rounded.Build,
                            tint = MaterialTheme.colorScheme.primary,
                            size = SoraTokens.IconSize,
                        )
                        Column(Modifier.weight(1f)) {
                            Text(
                                stringResource(R.string.setup_installed_summary, installedList.size, catalog.tools.size),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                ShareUtils.formatBytes(totalBytes),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Spacer(Modifier.height(SoraTokens.CardGap))
                    Button(
                        onClick = onOpenSetup,
                        modifier = Modifier.fillMaxWidth().heightIn(min = SoraTokens.PrimaryCtaHeight),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.toolchain_setup_again), style = MaterialTheme.typography.labelLarge, maxLines = 1)
                    }
                }

                if (installedList.isEmpty()) {
                    EmptyStateCard(
                        icon = Icons.Rounded.Memory,
                        title = stringResource(R.string.toolchain_empty_title),
                        body = stringResource(R.string.toolchain_none_installed),
                        actionLabel = stringResource(R.string.setup_title),
                        onAction = onOpenSetup,
                    )
                } else {
                    SegmentedCard {
                        installedList.forEachIndexed { idx, entry ->
                            val name = catalog.tools.find { it.id == entry.toolId }?.name ?: entry.toolId
                            SegmentedRow(
                                title = "$name (${entry.version})",
                                subtitle = "${stringResource(R.string.files_count, entry.filesExtracted.toInt())} • ${ShareUtils.formatBytes(entry.sizeBytes)}\n${entry.homeDir}",
                                icon = Icons.Rounded.Code,
                                iconTint = toolAccent(entry.toolId),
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
                            icon = Icons.Rounded.Memory,
                            iconTint = toolAccent(id),
                            showDivider = idx < lsps.lastIndex,
                            trailing = {
                                CompactOutlinedButton(
                                    text = stringResource(R.string.toolchain_test_lsp),
                                    icon = Icons.Rounded.PlayArrow,
                                    enabled = !state.busy && installed != null,
                                    onClick = { Toolchain.testLsp(context, id, settings.fastProot) },
                                )
                            },
                        )
                    }
                }

                state.lastLspTest?.let { res ->
                    BannerCard(
                        title = stringResource(R.string.toolchain_lsp_result, res.toolId, res.latencyMs),
                        body = res.output.ifBlank { if (res.ok) stringResource(R.string.status_pass) else stringResource(R.string.status_fail) },
                        tone = if (res.ok) StatusTone.Success else StatusTone.Error,
                        icon = if (res.ok) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                    )
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}
