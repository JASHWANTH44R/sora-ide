package com.sora.ide

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Difference
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AgentReviewScreen(
    projectPath: String,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var changes by remember { mutableStateOf<List<AgentFileChange>>(emptyList()) }
    var viewMode by remember { mutableIntStateOf(0) } // 0 = full diff, 1 = step by step
    var stepIndex by remember { mutableIntStateOf(0) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    fun reload() {
        scope.launch {
            changes = withContext(Dispatchers.IO) { NativeCore.agentChangesList(projectPath) }
        }
    }

    fun applySingle(id: String, action: String, hunkIdx: Int = -1) {
        scope.launch {
            val res = withContext(Dispatchers.IO) { NativeCore.agentChangesAction(projectPath, id, action, hunkIdx) }
            res.onSuccess { changes = it; errorMsg = null }.onFailure { errorMsg = it.message }
        }
    }

    fun applyAll(action: String) {
        scope.launch {
            val res = withContext(Dispatchers.IO) { NativeCore.agentChangesActionAll(projectPath, action) }
            res.onSuccess { changes = it; errorMsg = null }.onFailure { errorMsg = it.message }
        }
    }

    LaunchedEffect(projectPath) { reload() }

    ResponsiveColumn(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(SoraTokens.ScreenPadding),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(SoraTokens.CardGap)) {
            SoraTopBar(
                title = stringResource(R.string.agent_review_title),
                subtitle = "${changes.size} file(s)",
                onBack = onBack,
            )

            if (changes.isNotEmpty()) {
                val pendingCount = changes.count { it.status == "pending" || it.status == "partial" }
                val keptCount = changes.count { it.status == "kept" }
                val undoneCount = changes.count { it.status == "undone" }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricStatTile(
                        label = stringResource(R.string.agent_review_pending),
                        value = "$pendingCount",
                        icon = Icons.Rounded.Difference,
                        accent = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f),
                    )
                    MetricStatTile(
                        label = stringResource(R.string.agent_review_kept),
                        value = "$keptCount",
                        icon = Icons.Rounded.CheckCircle,
                        accent = Color(0xFF15803D),
                        modifier = Modifier.weight(1f),
                    )
                    MetricStatTile(
                        label = stringResource(R.string.agent_review_undone),
                        value = "$undoneCount",
                        icon = Icons.Rounded.Restore,
                        accent = MaterialTheme.colorScheme.error,
                        modifier = Modifier.weight(1f),
                    )
                }
                ConnectedChoiceGroup(
                    options = listOf(0 to stringResource(R.string.agent_view_full), 1 to stringResource(R.string.agent_view_step)),
                    selected = viewMode,
                    onSelect = { viewMode = it },
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { applyAll("keep_all") }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.Check, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.agent_keep_all))
                    }
                    OutlinedButton(
                        onClick = { applyAll("undo_all") },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Rounded.Restore, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.agent_undo_all))
                    }
                }
            }

            errorMsg?.let {
                BannerCard(stringResource(R.string.status_error), it, StatusTone.Error)
            }

            if (changes.isEmpty()) {
                EmptyStateCard(
                    icon = Icons.Rounded.CheckCircle,
                    title = stringResource(R.string.agent_review_empty),
                    body = "Edits made by the AI agent appear here with per-hunk and per-file Keep or Undo.",
                )
            } else if (viewMode == 1) {
                val safeIdx = stepIndex.coerceIn(0, changes.lastIndex)
                val chg = changes[safeIdx]
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    TextButton(enabled = safeIdx > 0, onClick = { stepIndex = safeIdx - 1 }) { Text("Prev") }
                    Text("${safeIdx + 1} / ${changes.size}", style = MaterialTheme.typography.labelLarge)
                    TextButton(enabled = safeIdx < changes.lastIndex, onClick = { stepIndex = safeIdx + 1 }) { Text("Next") }
                }
                ChangeReviewCard(chg, onAction = { act, hi -> applySingle(chg.id, act, hi) })
            } else {
                changes.forEach { chg ->
                    ChangeReviewCard(chg, onAction = { act, hi -> applySingle(chg.id, act, hi) })
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChangeReviewCard(
    change: AgentFileChange,
    onAction: (String, Int) -> Unit,
) {
    val tone = when (change.status) {
        "kept" -> StatusTone.Success
        "undone" -> StatusTone.Error
        "partial" -> StatusTone.Warning
        else -> StatusTone.Info
    }
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Difference, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                    Column(Modifier.weight(1f)) {
                        Text(change.relPath, style = MaterialTheme.typography.titleSmall, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(change.op.uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                StatusChip(change.status, tone)
            }

            if (change.hunks.isEmpty()) {
                DiffBlockLines(change.diff.lines())
            } else {
                change.hunks.forEach { h ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text(h.header, style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                StatusChip(h.status, if (h.status == "kept") StatusTone.Success else if (h.status == "undone") StatusTone.Error else StatusTone.Neutral)
                            }
                            DiffBlockLines(h.lines)
                            if (h.status == "pending") {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                    TextButton(onClick = { onAction("keep_hunk", h.index) }) { Text(stringResource(R.string.agent_keep_hunk)) }
                                    TextButton(onClick = { onAction("undo_hunk", h.index) }) { Text(stringResource(R.string.agent_undo_hunk), color = MaterialTheme.colorScheme.error) }
                                }
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            FlowRow(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { onAction("keep_file", -1) }) { Text(stringResource(R.string.agent_keep_file)) }
                OutlinedButton(
                    onClick = { onAction("undo_file", -1) },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text(stringResource(R.string.agent_undo_file)) }
            }
        }
    }
}

@Composable
private fun DiffBlockLines(lines: List<String>) {
    Column(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
        lines.take(180).forEach { line ->
            val color = when {
                line.startsWith("+") -> Color(0xFF15803D)
                line.startsWith("-") -> MaterialTheme.colorScheme.error
                line.startsWith("@@") -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            Text(line, color = color, style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace)
        }
    }
}
