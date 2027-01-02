package com.sora.ide

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.io.File
import java.text.DateFormat
import java.util.Date

private fun formatElapsedSec(ms: Long): String = String.format(java.util.Locale.US, "%.1f", ms / 1000.0)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BuildBottomPanel(
    project: ProjectRecord,
    buildState: BuildStateSnapshot,
    selectedTab: Int,
    expanded: Boolean,
    panelHeight: Dp,
    onSelectTab: (Int) -> Unit,
    onToggleExpanded: () -> Unit,
    onResizeBy: (Dp) -> Unit,
    onJumpToProblem: (BuildProblem) -> Unit,
    onAskAi: ((String) -> Unit)? = null,
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val appLogs by BuildController.appLogs.collectAsStateWithLifecycle()
    var appLogLevel by remember { mutableStateOf("all") }
    var diagEvents by remember { mutableStateOf<List<DiagnosticEvent>>(emptyList()) }

    LaunchedEffect(selectedTab, appLogLevel, buildState.busy) {
        if (selectedTab == 3) diagEvents = NativeCore.diagnosticsList("all")
        if (selectedTab == 4) BuildController.refreshAppLogs(appLogLevel, "")
    }

    val panelCopyText = remember(selectedTab, buildState, diagEvents, appLogs) {
        when (selectedTab) {
            0 -> buildState.stages.joinToString("\n") {
                "${it.label}: ${it.status} (${formatElapsedSec(it.elapsedMs)}s) ran=${it.tasksRan} up-to-date=${it.tasksUpToDate} cached=${it.tasksCached}"
            }
            1 -> buildState.rawOutput
            2 -> buildState.problems.joinToString("\n") { "[${it.severity.uppercase()}] ${it.file}:${it.line}:${it.col} ${it.message}" }
            3 -> NativeCore.exportDiagnostics()
            else -> appLogs.joinToString("\n") { "[${it.level}/${it.tag}] ${it.message}" + (it.stackTrace?.let { st -> "\n$st" } ?: "") }
        }
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = cs.surfaceContainerLow,
        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.55f)),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Drag handle + status bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(Unit) {
                        detectVerticalDragGestures { _, dragAmount ->
                            val deltaDp = with(density) { (-dragAmount).toDp() }
                            onResizeBy(deltaDp)
                        }
                    }
                    .clickable { onToggleExpanded() }
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    Modifier
                        .size(width = 28.dp, height = 4.dp)
                        .clip(CircleShape)
                        .background(cs.outlineVariant),
                )
                Text(
                    text = buildState.statusMessage.ifBlank { stringResource(R.string.build_panel_title) },
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (buildState.elapsedMs > 0L) {
                    Text(
                        stringResource(R.string.build_elapsed_s, formatElapsedSec(buildState.elapsedMs)),
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = cs.onSurfaceVariant,
                    )
                }
                if (buildState.busy) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                } else if (buildState.done) {
                    StatusChip(
                        text = stringResource(if (buildState.ok) R.string.status_pass else R.string.status_fail),
                        tone = if (buildState.ok) StatusTone.Success else StatusTone.Error,
                    )
                }
                Icon(
                    if (expanded) Icons.Rounded.ExpandMore else Icons.Rounded.ExpandLess,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = cs.onSurfaceVariant,
                )
            }

            if (expanded) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val problemLabel = if (buildState.problems.isEmpty()) {
                        stringResource(R.string.build_tab_problems)
                    } else {
                        "${stringResource(R.string.build_tab_problems)} (${buildState.problems.size})"
                    }
                    PrimaryScrollableTabRow(
                        selectedTabIndex = selectedTab,
                        edgePadding = 4.dp,
                        modifier = Modifier.weight(1f),
                    ) {
                        listOf(
                            stringResource(R.string.build_tab_trace),
                            stringResource(R.string.build_tab_raw),
                            problemLabel,
                            stringResource(R.string.build_tab_ide_log),
                            stringResource(R.string.build_tab_app_log),
                        ).forEachIndexed { idx, label ->
                            Tab(
                                selected = selectedTab == idx,
                                onClick = { onSelectTab(idx) },
                                text = { Text(label, maxLines = 1, style = MaterialTheme.typography.labelMedium) },
                            )
                        }
                    }
                    IconButton(
                        enabled = panelCopyText.isNotBlank(),
                        onClick = { ShareUtils.copyText(context, "sora-build", panelCopyText) },
                        modifier = Modifier.size(34.dp),
                    ) { Icon(Icons.Rounded.ContentCopy, contentDescription = stringResource(R.string.copy), modifier = Modifier.size(16.dp)) }
                    IconButton(
                        enabled = panelCopyText.isNotBlank(),
                        onClick = { ShareUtils.shareLog(context, "sora-log.txt", panelCopyText) },
                        modifier = Modifier.size(34.dp),
                    ) { Icon(Icons.Rounded.Share, contentDescription = stringResource(R.string.share), modifier = Modifier.size(16.dp)) }
                    IconButton(
                        onClick = {
                            when (selectedTab) {
                                3 -> { NativeCore.clearDiagnostics(); diagEvents = emptyList() }
                                4 -> BuildController.clearAppLogs()
                                else -> BuildController.clearBuildOutput()
                            }
                        },
                        modifier = Modifier.size(34.dp),
                    ) { Icon(Icons.Rounded.DeleteOutline, contentDescription = stringResource(R.string.clear), modifier = Modifier.size(16.dp)) }
                    IconButton(
                        onClick = {
                            val prompt = NativeCore.buildAiPrompt(project.name)
                            if (prompt.isNotBlank()) {
                                if (onAskAi != null) {
                                    onAskAi(prompt)
                                } else {
                                    ShareUtils.copyText(context, "sora-ai-prompt", prompt)
                                    Toast.makeText(context, R.string.build_ai_copied, Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        modifier = Modifier.size(34.dp),
                    ) { Icon(Icons.Rounded.AutoAwesome, contentDescription = stringResource(R.string.build_ask_ai), tint = cs.primary, modifier = Modifier.size(16.dp)) }
                }

                HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.4f))

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(panelHeight)
                        .verticalScroll(rememberScrollState())
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    when (selectedTab) {
                        0 -> {
                            buildState.error?.let { err ->
                                BannerCard(
                                    title = stringResource(R.string.build_failed),
                                    body = err + (buildState.recoveryHint?.let { "\n$it" } ?: ""),
                                    tone = StatusTone.Error,
                                    icon = Icons.Rounded.ErrorOutline,
                                )
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                StatusChip(
                                    stringResource(
                                        R.string.build_counts_summary,
                                        buildState.ranTotal,
                                        buildState.upToDateTotal,
                                        buildState.cachedTotal,
                                    ),
                                    StatusTone.Info,
                                )
                            }
                            val stages = buildState.stages.ifEmpty {
                                listOf("Set up", "Resources", "Compile", "Dex", "Package", "Sign and check").map {
                                    BuildStage(it.lowercase(), it, "pending", 0L, 0, 0, 0)
                                }
                            }
                            SegmentedCard {
                                stages.forEachIndexed { idx, st ->
                                    val (tone, icon, statusLabel) = when (st.status) {
                                        "running" -> Triple(StatusTone.Info, Icons.Rounded.Refresh, R.string.build_status_running)
                                        "done" -> Triple(StatusTone.Success, Icons.Rounded.CheckCircle, R.string.build_status_done)
                                        "failed" -> Triple(StatusTone.Error, Icons.Rounded.ErrorOutline, R.string.build_status_failed)
                                        else -> Triple(StatusTone.Neutral, Icons.Rounded.Schedule, R.string.build_status_pending)
                                    }
                                    val tint = when (st.status) {
                                        "done" -> Color(0xFF16A34A)
                                        "failed" -> cs.error
                                        "running" -> cs.primary
                                        else -> cs.onSurfaceVariant
                                    }
                                    SegmentedRow(
                                        title = st.label,
                                        subtitle = stringResource(
                                            R.string.build_stage_counts,
                                            st.tasksRan,
                                            st.tasksUpToDate,
                                            st.tasksCached,
                                        ),
                                        icon = icon,
                                        iconTint = tint,
                                        showDivider = idx < stages.lastIndex,
                                        trailing = {
                                            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                StatusChip(stringResource(statusLabel), tone)
                                                if (st.elapsedMs > 0L) {
                                                    Text(
                                                        stringResource(R.string.build_elapsed_s, formatElapsedSec(st.elapsedMs)),
                                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                                        color = cs.onSurfaceVariant,
                                                    )
                                                }
                                            }
                                        },
                                    )
                                }
                            }
                        }
                        1 -> ConsoleLogBox(
                            text = buildState.rawOutput,
                            emptyText = stringResource(R.string.build_raw_empty),
                        )
                        2 -> {
                            if (buildState.problems.isEmpty()) {
                                EmptyStateCard(
                                    icon = Icons.Rounded.CheckCircle,
                                    title = stringResource(R.string.build_tab_problems),
                                    body = stringResource(R.string.build_problems_empty),
                                )
                            } else {
                                SegmentedCard {
                                    buildState.problems.forEachIndexed { idx, prob ->
                                        val isErr = prob.severity == "error"
                                        SegmentedRow(
                                            title = prob.message,
                                            subtitle = stringResource(
                                                R.string.build_jump_hint,
                                                File(prob.file).name,
                                                prob.line,
                                                prob.col,
                                            ),
                                            icon = if (isErr) Icons.Rounded.ErrorOutline else Icons.Rounded.WarningAmber,
                                            iconTint = if (isErr) cs.error else Color(0xFFD97706),
                                            showDivider = idx < buildState.problems.lastIndex,
                                            onClick = { onJumpToProblem(prob) },
                                            trailing = { StatusChip(prob.source.uppercase(), if (isErr) StatusTone.Error else StatusTone.Warning) },
                                        )
                                    }
                                }
                            }
                        }
                        3 -> {
                            if (diagEvents.isEmpty()) {
                                EmptyStateCard(
                                    icon = Icons.Rounded.BugReport,
                                    title = stringResource(R.string.build_tab_ide_log),
                                    body = stringResource(R.string.diagnostics_empty),
                                )
                            } else {
                                val fmt = remember { DateFormat.getTimeInstance(DateFormat.MEDIUM) }
                                SegmentedCard {
                                    diagEvents.take(80).forEachIndexed { idx, ev ->
                                        SegmentedRow(
                                            title = ev.message,
                                            subtitle = "${ev.category} • ${fmt.format(Date(ev.timestampMs))}",
                                            showDivider = idx < diagEvents.lastIndex.coerceAtMost(79),
                                            trailing = {
                                                StatusChip(
                                                    ev.severity.uppercase(),
                                                    when (ev.severity) {
                                                        "error" -> StatusTone.Error
                                                        "warn" -> StatusTone.Warning
                                                        else -> StatusTone.Info
                                                    },
                                                )
                                            },
                                        )
                                    }
                                }
                            }
                        }
                        else -> {
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                listOf(
                                    "all" to R.string.app_log_all,
                                    "debug" to R.string.app_log_debug,
                                    "info" to R.string.app_log_info,
                                    "warn" to R.string.app_log_warn,
                                    "error" to R.string.app_log_error,
                                ).forEach { (id, res) ->
                                    FilterChip(
                                        selected = appLogLevel == id,
                                        onClick = { appLogLevel = id },
                                        label = { Text(stringResource(res)) },
                                    )
                                }
                            }
                            if (appLogs.isEmpty()) {
                                val snippet = "sendBroadcast(Intent(\"com.sora.ide.ACTION_APP_CRASH\").apply { putExtra(\"package\", packageName); putExtra(\"level\", \"F\"); putExtra(\"tag\", \"Crash\"); putExtra(\"message\", err.message); putExtra(\"stack_trace\", err.stackTraceToString()) })"
                                EmptyStateCard(
                                    icon = Icons.Rounded.BugReport,
                                    title = stringResource(R.string.build_app_log_empty_title),
                                    body = stringResource(R.string.build_app_log_empty_body),
                                    actionLabel = stringResource(R.string.build_copy_snippet),
                                    onAction = { ShareUtils.copyText(context, "sora-app-log-snippet", snippet) },
                                )
                            } else {
                                SegmentedCard {
                                    appLogs.reversed().take(120).forEachIndexed { idx, entry ->
                                        val tone = when (entry.level) {
                                            "F", "E" -> StatusTone.Error
                                            "W" -> StatusTone.Warning
                                            "D" -> StatusTone.Neutral
                                            else -> StatusTone.Info
                                        }
                                        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Row(
                                                Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                                    StatusChip(entry.level, tone)
                                                    Text(entry.tag, style = MaterialTheme.typography.labelMedium, fontFamily = FontFamily.Monospace)
                                                }
                                                Text(entry.packageName, style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                                            }
                                            Text(entry.message, style = MaterialTheme.typography.bodySmall)
                                            entry.stackTrace?.let { st ->
                                                ConsoleLogBox(text = st, emptyText = "")
                                            }
                                        }
                                        if (idx < appLogs.lastIndex.coerceAtMost(119)) {
                                            HorizontalDivider(Modifier.padding(horizontal = 12.dp), color = cs.outlineVariant.copy(alpha = 0.35f))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RunGradleTaskSheet(
    project: ProjectRecord,
    settings: AppSettings,
    buildState: BuildStateSnapshot,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onRun: (command: String, rebuild: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var command by remember { mutableStateOf("assembleDebug") }
    var filter by remember { mutableStateOf("") }
    var rebuild by remember { mutableStateOf(false) }
    var validationError by remember { mutableStateOf<String?>(null) }
    val recent = remember(project.id, buildState.done) { NativeCore.buildRecentTasks(project.id) }

    LaunchedEffect(command) {
        validationError = NativeCore.buildValidate(command).exceptionOrNull()?.message
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = SoraTokens.ScreenPadding, vertical = SoraTokens.CardGap),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.build_run_task), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)

            OutlinedTextField(
                value = command,
                onValueChange = { command = it },
                label = { Text(stringResource(R.string.build_tasks_command)) },
                placeholder = { Text(stringResource(R.string.build_tasks_command_hint)) },
                supportingText = {
                    Text(
                        validationError ?: stringResource(R.string.build_tasks_command_rule),
                        color = if (validationError != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                isError = validationError != null,
                singleLine = true,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth(),
            )

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.build_tasks_rebuild_toggle), style = MaterialTheme.typography.bodyMedium)
                Switch(checked = rebuild, onCheckedChange = { rebuild = it })
            }

            Button(
                onClick = { onRun(command.trim(), rebuild); onDismiss() },
                enabled = validationError == null && command.isNotBlank() && !buildState.busy,
                modifier = Modifier.fillMaxWidth().heightIn(min = SoraTokens.PrimaryCtaHeight),
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.build_tasks_run))
            }

            SectionHeader(stringResource(R.string.build_tasks_recent))
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                recent.forEach { r ->
                    FilterChip(
                        selected = command == r,
                        onClick = { command = r },
                        label = { Text(r, fontFamily = FontFamily.Monospace) },
                    )
                }
            }

            // Build speed toggles
            SectionHeader(stringResource(R.string.build_speed_section))
            SegmentedCard {
                SegmentedRow(
                    title = stringResource(R.string.speed_warmup),
                    subtitle = stringResource(R.string.speed_warmup_desc),
                    trailing = { Switch(settings.gradleWarmup, { v -> onUpdateSettings { it.copy(gradleWarmup = v) } }) },
                )
                SegmentedRow(
                    title = stringResource(R.string.speed_config_cache),
                    subtitle = stringResource(R.string.speed_config_cache_desc),
                    trailing = { Switch(settings.gradleConfigCache, { v -> onUpdateSettings { it.copy(gradleConfigCache = v) } }) },
                )
                SegmentedRow(
                    title = stringResource(R.string.speed_skip_lint),
                    subtitle = stringResource(R.string.speed_skip_lint_desc),
                    trailing = { Switch(settings.skipReleaseLint, { v -> onUpdateSettings { it.copy(skipReleaseLint = v) } }) },
                )
                SegmentedRow(
                    title = stringResource(R.string.speed_kotlin_inproc),
                    subtitle = stringResource(R.string.speed_kotlin_inproc_desc),
                    trailing = { Switch(settings.kotlinInProcess, { v -> onUpdateSettings { it.copy(kotlinInProcess = v) } }) },
                )
                SegmentedRow(
                    title = stringResource(R.string.fast_proot),
                    subtitle = stringResource(R.string.fast_proot_desc),
                    showDivider = false,
                    trailing = { Switch(settings.fastProot, { v -> onUpdateSettings { it.copy(fastProot = v) } }) },
                )
            }

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SectionHeader(stringResource(R.string.build_panel_title))
                OutlinedButton(
                    enabled = !buildState.tasksLoading,
                    onClick = { BuildController.loadAllTasks(project, settings.fastProot) {} },
                ) {
                    if (buildState.tasksLoading) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.build_tasks_load_all))
                }
            }

            buildState.tasksError?.let {
                BannerCard(stringResource(R.string.status_error), it, StatusTone.Error)
            }

            val filtered = remember(buildState.allTasks, filter) {
                val q = filter.trim().lowercase()
                if (q.isEmpty()) buildState.allTasks
                else buildState.allTasks.filter {
                    it.name.lowercase().contains(q) || it.description.lowercase().contains(q) || it.group.lowercase().contains(q)
                }
            }
            if (buildState.allTasks.isEmpty()) {
                Text(
                    stringResource(R.string.build_tasks_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                OutlinedTextField(
                    value = filter,
                    onValueChange = { filter = it },
                    placeholder = { Text(stringResource(R.string.build_tasks_filter)) },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                )
                SegmentedCard {
                    filtered.take(60).forEachIndexed { idx, task ->
                        SegmentedRow(
                            title = task.name,
                            subtitle = if (task.description.isBlank()) task.group else "${task.group} • ${task.description}",
                            showDivider = idx < filtered.lastIndex.coerceAtMost(59),
                            onClick = { command = task.name },
                        )
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
fun ApkReadyDialog(
    artifact: BuildArtifact,
    style: String,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val sigSummary = artifact.signatures.joinToString(", ")

    when (style) {
        "compact" -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(artifact.fileName, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "${ShareUtils.formatBytes(artifact.sizeBytes)} • ${stringResource(R.string.build_elapsed_s, formatElapsedSec(artifact.buildTimeMs))} • $sigSummary",
                    style = MaterialTheme.typography.bodySmall,
                )
            },
            confirmButton = {
                Button(onClick = { ApkActions.installApk(context, artifact) }) {
                    Text(stringResource(R.string.apk_install))
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { ApkActions.saveToDownloads(context, artifact) }) { Text(stringResource(R.string.apk_save_downloads)) }
                    TextButton(onClick = { ApkActions.shareArtifact(context, artifact) }) { Text(stringResource(R.string.share)) }
                }
            },
        )
        "hero" -> Dialog(onDismissRequest = onDismiss) {
            Surface(shape = MaterialTheme.shapes.extraLarge, color = cs.surfaceContainerLow) {
                Column(Modifier.padding(SoraTokens.ScreenPadding), verticalArrangement = Arrangement.spacedBy(SoraTokens.CardGap)) {
                    HeroGradientCard(contentPadding = PaddingValues(18.dp)) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(CircleShape)
                                    .background(Brush.linearGradient(listOf(Color(0xFF15803D), cs.primary))),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Rounded.VerifiedUser, contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
                            }
                            Text(stringResource(R.string.apk_ready_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
                            Text(artifact.fileName, style = MaterialTheme.typography.labelLarge.copy(fontFamily = FontFamily.Monospace), color = cs.primary)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                StatusChip(ShareUtils.formatBytes(artifact.sizeBytes), StatusTone.Info)
                                StatusChip(stringResource(R.string.build_elapsed_s, formatElapsedSec(artifact.buildTimeMs)), StatusTone.Success)
                                StatusChip(sigSummary, if (sigSummary == "Unsigned") StatusTone.Warning else StatusTone.Success)
                            }
                        }
                    }
                    Surface(shape = MaterialTheme.shapes.small, color = cs.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            "${stringResource(R.string.apk_sha_label)}: ${artifact.sha256.take(24)}…",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                    Button(onClick = { ApkActions.installApk(context, artifact) }, modifier = Modifier.fillMaxWidth().heightIn(min = SoraTokens.PrimaryCtaHeight)) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.apk_install))
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { ApkActions.saveToDownloads(context, artifact) }, modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.apk_save_downloads), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(onClick = { ApkActions.shareArtifact(context, artifact) }, modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.share))
                        }
                    }
                    TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) { Text(stringResource(R.string.close)) }
                }
            }
        }
        else -> AlertDialog(
            onDismissRequest = onDismiss,
            icon = { Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = Color(0xFF16A34A)) },
            title = { Text(stringResource(R.string.apk_ready_title), fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(artifact.fileName, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelLarge)
                    SegmentedCard {
                        SegmentedRow(stringResource(R.string.apk_size_label), ShareUtils.formatBytes(artifact.sizeBytes))
                        SegmentedRow(stringResource(R.string.apk_time_label), stringResource(R.string.build_elapsed_s, formatElapsedSec(artifact.buildTimeMs)))
                        SegmentedRow(stringResource(R.string.apk_signature_label), sigSummary)
                        SegmentedRow(stringResource(R.string.apk_sha_label), artifact.sha256.take(24) + "…", showDivider = false)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { ApkActions.saveToDownloads(context, artifact) }, modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.apk_save_downloads), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(onClick = { ApkActions.shareArtifact(context, artifact) }, modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.share))
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = { ApkActions.installApk(context, artifact) }) {
                    Text(stringResource(R.string.apk_install))
                }
            },
            dismissButton = {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) }
            },
        )
    }
}
