package com.sora.ide

import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FindReplace
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ---------------------------------------------------------------------------
// Dependencies Screen
// ---------------------------------------------------------------------------

@Composable
fun DependenciesScreen(
    project: ProjectRecord,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var deps by remember(project.id) { mutableStateOf<List<ProjectDependency>>(emptyList()) }
    var checking by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var statusMsg by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(project.id) {
        deps = withContext(Dispatchers.IO) { NativeCore.depsList(project.path) }
    }

    val updatesCount = deps.count { it.updateAvailable }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(SoraTokens.ScreenPadding), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ResponsiveColumn {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SoraTopBar(
                    title = stringResource(R.string.p7_deps_title),
                    subtitle = stringResource(R.string.p7_deps_subtitle),
                    onBack = onBack,
                )

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        enabled = !checking && !busy,
                        onClick = {
                            checking = true; statusMsg = null
                            scope.launch(Dispatchers.IO) {
                                val checked = NativeCore.depsCheckUpdates(project.path)
                                withContext(Dispatchers.Main) { deps = checked; checking = false }
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        if (checking) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        else Icon(Icons.Rounded.Refresh, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.p7_deps_check))
                    }
                    if (updatesCount > 0) {
                        OutlinedButton(
                            enabled = !busy && !checking,
                            onClick = {
                                busy = true
                                scope.launch(Dispatchers.IO) {
                                    val res = NativeCore.depsApplyUpdates(project.path, deps)
                                    val refreshed = NativeCore.depsList(project.path)
                                    withContext(Dispatchers.Main) {
                                        busy = false
                                        res.onSuccess { n ->
                                            deps = refreshed
                                            statusMsg = context.getString(R.string.p7_deps_updated, n)
                                        }.onFailure { statusMsg = it.message }
                                    }
                                }
                            },
                        ) { Text(stringResource(R.string.p7_deps_update_all, updatesCount)) }
                    }
                }

                statusMsg?.let { BannerCard(stringResource(R.string.p7_deps_title), it, StatusTone.Success) }

                if (deps.isEmpty()) {
                    EmptyStateCard(
                        icon = Icons.Rounded.Code,
                        title = stringResource(R.string.p7_deps_title),
                        body = stringResource(R.string.p7_deps_empty),
                        actionLabel = stringResource(R.string.p7_deps_check),
                        onAction = {
                            scope.launch(Dispatchers.IO) {
                                val checked = NativeCore.depsCheckUpdates(project.path)
                                withContext(Dispatchers.Main) { deps = checked }
                            }
                        },
                    )
                } else {
                    deps.forEach { d ->
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text("${d.group}:${d.artifact}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${d.fileRel}:${d.line} • ${d.version}", style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace), color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    when {
                                        d.updateAvailable && d.latestStable != null -> StatusChip("${d.version} → ${d.latestStable} (${d.source})", StatusTone.Warning)
                                        d.latestStable != null -> StatusChip(stringResource(R.string.p7_deps_up_to_date), StatusTone.Success)
                                        d.error != null -> StatusChip(d.error.take(40), StatusTone.Error)
                                    }
                                }
                                if (d.updateAvailable && d.latestStable != null) {
                                    TextButton(enabled = !busy, onClick = {
                                        busy = true
                                        scope.launch(Dispatchers.IO) {
                                            val res = NativeCore.depsApplyUpdates(project.path, listOf(d))
                                            val refreshed = NativeCore.depsList(project.path)
                                            withContext(Dispatchers.Main) {
                                                busy = false
                                                res.onSuccess { n ->
                                                    deps = refreshed
                                                    statusMsg = context.getString(R.string.p7_deps_updated, n)
                                                }.onFailure { statusMsg = it.message }
                                            }
                                        }
                                    }) { Text(stringResource(R.string.p7_deps_update)) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Project-wide Find & Replace Sheet
// ---------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SearchReplaceSheet(
    project: ProjectRecord,
    onApplied: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var replacement by remember { mutableStateOf("") }
    var useRegex by remember { mutableStateOf(false) }
    var ignoreCase by remember { mutableStateOf(false) }
    var includeGlob by remember { mutableStateOf("") }
    var excludeGlob by remember { mutableStateOf("") }
    var preview by remember { mutableStateOf<SearchReplacePreview?>(null) }
    val selectedFiles = remember { mutableStateListOf<String>() }
    var busy by remember { mutableStateOf(false) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.p7_search_replace), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            OutlinedTextField(query, { query = it }, label = { Text(stringResource(R.string.p7_sr_query)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(replacement, { replacement = it }, label = { Text(stringResource(R.string.p7_sr_replace)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(includeGlob, { includeGlob = it }, label = { Text(stringResource(R.string.p7_sr_include)) }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(excludeGlob, { excludeGlob = it }, label = { Text(stringResource(R.string.p7_sr_exclude)) }, singleLine = true, modifier = Modifier.weight(1f))
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = useRegex, onClick = { useRegex = !useRegex }, label = { Text(stringResource(R.string.p7_sr_regex)) })
                FilterChip(selected = ignoreCase, onClick = { ignoreCase = !ignoreCase }, label = { Text(stringResource(R.string.p7_sr_ignore_case)) })
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    enabled = !busy && query.isNotEmpty(),
                    onClick = {
                        busy = true
                        scope.launch(Dispatchers.IO) {
                            val res = NativeCore.searchReplacePreview(project.path, query, replacement, useRegex, ignoreCase, includeGlob, excludeGlob)
                            withContext(Dispatchers.Main) {
                                busy = false
                                preview = res
                                selectedFiles.clear()
                                selectedFiles.addAll(res.files.map { it.relPath })
                            }
                        }
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.Search, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.p7_sr_preview))
                }
                Button(
                    enabled = !busy && selectedFiles.isNotEmpty(),
                    onClick = {
                        busy = true
                        val targets = selectedFiles.toList()
                        scope.launch(Dispatchers.IO) {
                            val res = NativeCore.searchReplaceApply(project.path, query, replacement, useRegex, ignoreCase, includeGlob, excludeGlob, targets)
                            withContext(Dispatchers.Main) {
                                busy = false
                                Toast.makeText(
                                    context,
                                    context.getString(R.string.p7_sr_applied, res.filesModified, res.replacementsMade, res.snapshotsSaved),
                                    Toast.LENGTH_LONG,
                                ).show()
                                onApplied()
                                onDismiss()
                            }
                        }
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.FindReplace, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.p7_sr_apply, selectedFiles.size))
                }
            }
            if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            preview?.let { p ->
                if (!p.ok && p.error != null) {
                    Text(p.error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                } else {
                    Text(stringResource(R.string.p7_sr_summary, p.totalMatches, p.filesMatched), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    p.files.forEach { f ->
                        val checked = f.relPath in selectedFiles
                        Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(checked = checked, onCheckedChange = {
                                        if (checked) selectedFiles.remove(f.relPath) else selectedFiles.add(f.relPath)
                                    })
                                    Text("${f.relPath} (${f.matchCount})", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                f.lines.take(4).forEach { ln ->
                                    Text("- L${ln.line}: ${ln.before}", fontFamily = FontFamily.Monospace, fontSize = 10.sp, color = Color(0xFFDC2626), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("+ L${ln.line}: ${ln.after}", fontFamily = FontFamily.Monospace, fontSize = 10.sp, color = Color(0xFF16A34A), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            } ?: Text(stringResource(R.string.p7_sr_empty), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(16.dp))
        }
    }
}

// ---------------------------------------------------------------------------
// Local History Sheet
// ---------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistorySheet(
    project: ProjectRecord,
    activeFilePath: String?,
    onRestored: (fullPath: String, content: String, sha256: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val activeRel = remember(activeFilePath, project.path) {
        activeFilePath?.let { File(it).relativeToOrNull(File(project.path))?.path?.replace('\\', '/') } ?: ""
    }
    var onlyCurrent by remember { mutableStateOf(activeRel.isNotEmpty()) }
    var entries by remember { mutableStateOf<List<HistoryEntry>>(emptyList()) }
    var diffModal by remember { mutableStateOf<Pair<String, String>?>(null) }
    val fmt = remember { SimpleDateFormat("MMM d, HH:mm:ss", Locale.getDefault()) }

    LaunchedEffect(project.id, onlyCurrent, activeRel) {
        val filter = if (onlyCurrent) activeRel else ""
        entries = withContext(Dispatchers.IO) { NativeCore.historyList(project.path, filter) }
    }

    diffModal?.let { (label, diff) ->
        AlertDialog(
            onDismissRequest = { diffModal = null },
            title = { Text(stringResource(R.string.p7_history_diff_title, label), maxLines = 1, overflow = TextOverflow.Ellipsis) },
            text = {
                Box(Modifier.fillMaxWidth().height(320.dp).background(Color(0xFF0A0F1C), RoundedCornerShape(10.dp)).verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState()).padding(10.dp)) {
                    Column {
                        if (diff.isBlank()) Text(stringResource(R.string.git_diff_empty), color = Color(0xFF94A3B8), fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                        diff.lines().forEach { line ->
                            val fg = when {
                                line.startsWith("+") && !line.startsWith("+++") -> Color(0xFF86EFAC)
                                line.startsWith("-") && !line.startsWith("---") -> Color(0xFFFCA5A5)
                                line.startsWith("@@") -> Color(0xFF93C5FD)
                                else -> Color(0xFFD6E2FF)
                            }
                            Text(line, color = fg, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { diffModal = null }) { Text(stringResource(R.string.close)) } },
        )
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.History, null, tint = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.p7_history_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            }
            if (activeRel.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = onlyCurrent, onClick = { onlyCurrent = true }, label = { Text(stringResource(R.string.p7_history_this_file)) })
                    FilterChip(selected = !onlyCurrent, onClick = { onlyCurrent = false }, label = { Text(stringResource(R.string.p7_history_all_files)) })
                }
            }
            if (entries.isEmpty()) {
                Text(stringResource(R.string.p7_history_empty), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                entries.forEach { e ->
                    Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Column(Modifier.weight(1f)) {
                                Text(e.relPath, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${fmt.format(Date(e.timestampMs))} • ${e.reason} • ${ShareUtils.formatBytes(e.sizeBytes)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            TextButton(onClick = {
                                scope.launch(Dispatchers.IO) {
                                    val d = NativeCore.historyDiff(project.path, e.id)
                                    withContext(Dispatchers.Main) { d.onSuccess { diffModal = e.relPath to it } }
                                }
                            }) { Text(stringResource(R.string.p7_history_diff)) }
                            TextButton(onClick = {
                                scope.launch(Dispatchers.IO) {
                                    val r = NativeCore.historyRestore(project.path, e.id)
                                    withContext(Dispatchers.Main) {
                                        r.onSuccess { rr ->
                                            onRestored(File(project.path, rr.relPath).absolutePath, rr.content, rr.sha256)
                                            Toast.makeText(context, context.getString(R.string.p7_history_restored, rr.relPath), Toast.LENGTH_SHORT).show()
                                            onDismiss()
                                        }
                                    }
                                }
                            }) { Text(stringResource(R.string.p7_history_restore)) }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

// ---------------------------------------------------------------------------
// Resource Tools Sheet (Import PNG/JPG/WebP/SVG + Scan/Delete Unused)
// ---------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ResourceToolsSheet(
    project: ProjectRecord,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var resName by remember { mutableStateOf("ic_imported") }
    var importStatus by remember { mutableStateOf<String?>(null) }
    var importError by remember { mutableStateOf<String?>(null) }
    var svgPreview by remember { mutableStateOf<String?>(null) }
    var unused by remember { mutableStateOf<List<UnusedResource>>(emptyList()) }
    val selected = remember { mutableStateListOf<UnusedResource>() }
    var scanned by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch(Dispatchers.IO) {
            val fileName = runCatching {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) c.getString(0) else null
                }
            }.getOrNull() ?: "asset.png"
            val tmp = File(context.cacheDir, "res_import_$fileName")
            context.contentResolver.openInputStream(uri)?.use { inp -> tmp.outputStream().use { inp.copyTo(it) } }
            val result = NativeCore.resImportDrawable(project.path, tmp.absolutePath, resName)
            tmp.delete()
            withContext(Dispatchers.Main) {
                if (result.ok) {
                    importStatus = context.getString(R.string.p7_res_imported, result.relPath)
                    importError = null
                    svgPreview = result.previewXml
                } else {
                    importError = result.error
                }
            }
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.Image, null, tint = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.p7_resources_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            }
            Text(stringResource(R.string.p7_res_import_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(resName, { resName = it }, label = { Text(stringResource(R.string.p7_res_name_label)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Button(onClick = { picker.launch(arrayOf("image/*", "image/svg+xml", "*/*")) }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Rounded.UploadFile, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.p7_res_pick_file))
            }
            importStatus?.let { StatusChip(it, StatusTone.Success) }
            importError?.let { StatusChip(it, StatusTone.Error) }
            svgPreview?.let { xml ->
                Text(xml.take(400), fontFamily = FontFamily.Monospace, fontSize = 10.sp, modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(8.dp)).padding(8.dp))
            }

            HorizontalDivider()
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.p7_res_unused_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                OutlinedButton(onClick = {
                    scope.launch(Dispatchers.IO) {
                        val list = NativeCore.resFindUnused(project.path)
                        withContext(Dispatchers.Main) {
                            unused = list
                            selected.clear()
                            selected.addAll(list)
                            scanned = true
                        }
                    }
                }) { Text(stringResource(R.string.p7_res_scan)) }
            }
            if (scanned && unused.isEmpty()) {
                Text(stringResource(R.string.p7_res_unused_empty), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (unused.isNotEmpty()) {
                unused.forEach { u ->
                    val checked = u in selected
                    Row(Modifier.fillMaxWidth().clickable { if (checked) selected.remove(u) else selected.add(u) }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = checked, onCheckedChange = { if (checked) selected.remove(u) else selected.add(u) })
                        Column(Modifier.weight(1f)) {
                            Text("${u.resType}/${u.name}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                            Text(u.relPath, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                Button(
                    enabled = selected.isNotEmpty(),
                    onClick = {
                        val toDel = selected.toList()
                        scope.launch(Dispatchers.IO) {
                            val r = NativeCore.resDeleteUnused(project.path, toDel)
                            val rescan = NativeCore.resFindUnused(project.path)
                            withContext(Dispatchers.Main) {
                                r.onSuccess { n ->
                                    unused = rescan
                                    selected.clear()
                                    Toast.makeText(context, context.getString(R.string.p7_res_deleted, n), Toast.LENGTH_LONG).show()
                                }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Rounded.DeleteOutline, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.p7_res_delete_selected, selected.size))
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

// ---------------------------------------------------------------------------
// Add Module Wizard Sheet
// ---------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AddModuleSheet(
    project: ProjectRecord,
    onCreated: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("core") }
    var pkg by remember { mutableStateOf("${project.packageName}.core") }
    var kind by remember { mutableStateOf("android_lib") }
    var addToApp by remember { mutableStateOf(true) }
    var err by remember { mutableStateOf<String?>(null) }
    val isKts = remember(project.path) { File(project.path, "settings.gradle.kts").isFile }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.p7_module_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            OutlinedTextField(name, { name = it; pkg = "${project.packageName}.${it.lowercase().replace("-", "")}" }, label = { Text(stringResource(R.string.p7_module_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(pkg, { pkg = it }, label = { Text(stringResource(R.string.p7_module_pkg)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = kind == "android_lib", onClick = { kind = "android_lib" }, label = { Text(stringResource(R.string.p7_module_android_lib)) })
                FilterChip(selected = kind == "kotlin_lib", onClick = { kind = "kotlin_lib" }, label = { Text(stringResource(R.string.p7_module_kotlin_lib)) })
                FilterChip(selected = kind == "java_lib", onClick = { kind = "java_lib" }, label = { Text(stringResource(R.string.p7_module_java_lib)) })
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text(stringResource(R.string.p7_module_add_to_app), style = MaterialTheme.typography.bodyMedium)
                Switch(checked = addToApp, onCheckedChange = { addToApp = it })
            }
            err?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            Button(
                onClick = {
                    scope.launch(Dispatchers.IO) {
                        val res = NativeCore.moduleCreate(
                            project.path, name, pkg, kind,
                            if (kind == "java_lib") "java" else project.language,
                            if (isKts) "kts" else "groovy",
                            24, 36, addToApp,
                        )
                        withContext(Dispatchers.Main) {
                            if (res.ok) {
                                Toast.makeText(context, context.getString(R.string.p7_module_created, name, res.filesCreated), Toast.LENGTH_LONG).show()
                                onCreated()
                                onDismiss()
                            } else {
                                err = res.error
                            }
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.p7_module_create)) }
            Spacer(Modifier.height(16.dp))
        }
    }
}

// ---------------------------------------------------------------------------
// Outline, Color Swatches & Snippets Sheets
// ---------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OutlineSheet(
    content: String,
    langId: String,
    onJumpToLine: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var filter by remember { mutableStateOf("") }
    val all = remember(content, langId) { NativeCore.extractOutline(content, langId) }
    val filtered = remember(all, filter) {
        if (filter.isBlank()) all else all.filter { it.name.contains(filter, true) || it.kind.contains(filter, true) }
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.p7_outline_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            OutlinedTextField(filter, { filter = it }, placeholder = { Text(stringResource(R.string.p7_outline_filter)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            if (filtered.isEmpty()) {
                Text(stringResource(R.string.p7_outline_empty), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                filtered.forEach { it ->
                    Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surfaceContainer, onClick = { onJumpToLine(it.line); onDismiss() }, modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatusChip(it.kind.uppercase().take(6), StatusTone.Info)
                            Text(it.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("L${it.line}", style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ColorSwatchesSheet(
    swatches: List<ColorSwatch>,
    onJumpToLine: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.Palette, null, tint = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.p7_colors_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            }
            swatches.forEach { sw ->
                Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surfaceContainer, onClick = { onJumpToLine(sw.line); onDismiss() }, modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(Modifier.size(28.dp).clip(CircleShape).background(Color(sw.argb.toInt())).border(1.dp, MaterialTheme.colorScheme.outline, CircleShape))
                        Column(Modifier.weight(1f)) {
                            Text(sw.hex, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                            Text("${sw.raw} • L${sw.line}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = {
                            ShareUtils.copyText(context, "color", sw.raw)
                            Toast.makeText(context, context.getString(R.string.p7_colors_copied, sw.raw), Toast.LENGTH_SHORT).show()
                        }) { Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp)) }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

fun parseCustomSnippets(json: String): List<CodeSnippet> = runCatching {
    if (json.isBlank()) return emptyList()
    val arr = JSONArray(json)
    List(arr.length()) { i ->
        arr.getJSONObject(i).let { CodeSnippet(it.optString("prefix"), it.optString("label"), it.optString("body"), it.optString("language", "all")) }
    }
}.getOrDefault(emptyList())

fun encodeCustomSnippets(list: List<CodeSnippet>): String {
    val arr = JSONArray()
    list.forEach { s ->
        arr.put(JSONObject().apply {
            put("prefix", s.prefix); put("label", s.label); put("body", s.body); put("language", s.language)
        })
    }
    return arr.toString()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SnippetsSheet(
    langId: String,
    customSnippetsJson: String,
    onUpdateCustomSnippets: (String) -> Unit,
    onInsertSnippet: (body: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val builtins = remember(langId) { NativeCore.builtinSnippets(langId) }
    val custom = remember(customSnippetsJson) { parseCustomSnippets(customSnippetsJson) }
    var showAdd by remember { mutableStateOf(false) }
    var prefix by remember { mutableStateOf("") }
    var label by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text(stringResource(R.string.p7_snippets_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                TextButton(onClick = { showAdd = !showAdd }) {
                    Icon(Icons.Rounded.Add, null, Modifier.size(16.dp))
                    Text(stringResource(R.string.p7_snippets_custom))
                }
            }
            if (showAdd) {
                OutlinedTextField(prefix, { prefix = it }, label = { Text(stringResource(R.string.p7_snippets_prefix)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(label, { label = it }, label = { Text(stringResource(R.string.p7_snippets_label)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(body, { body = it }, label = { Text(stringResource(R.string.p7_snippets_body)) }, minLines = 3, modifier = Modifier.fillMaxWidth())
                Button(enabled = prefix.isNotBlank() && body.isNotBlank(), onClick = {
                    val updated = custom + CodeSnippet(prefix.trim(), label.ifBlank { prefix.trim() }, body, langId)
                    onUpdateCustomSnippets(encodeCustomSnippets(updated))
                    prefix = ""; label = ""; body = ""; showAdd = false
                }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.p7_snippets_add)) }
            }
            (custom + builtins).forEachIndexed { idx, sn ->
                val isCustom = idx < custom.size
                Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surfaceContainer, onClick = { onInsertSnippet(sn.body); onDismiss() }, modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatusChip(sn.prefix, if (isCustom) StatusTone.Success else StatusTone.Info)
                        Column(Modifier.weight(1f)) {
                            Text(sn.label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            Text(sn.body.replace("\n", " "), fontFamily = FontFamily.Monospace, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (isCustom) {
                            IconButton(onClick = {
                                val next = custom.toMutableList().apply { removeAt(idx) }
                                onUpdateCustomSnippets(encodeCustomSnippets(next))
                            }) { Icon(Icons.Rounded.DeleteOutline, contentDescription = stringResource(R.string.p7_snippets_delete), modifier = Modifier.size(18.dp)) }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
fun LspCompletionDialog(
    items: List<LspCompletionItem>,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.p7_lsp_complete)) },
        text = {
            if (items.isEmpty()) Text(stringResource(R.string.p7_lsp_no_completions))
            else Column(Modifier.height(260.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items.forEach { it ->
                    Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surfaceContainer, onClick = { onPick(it.insertText); onDismiss() }, modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            StatusChip(it.kind.uppercase(), StatusTone.Info)
                            Column(Modifier.weight(1f)) {
                                Text(it.label, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (it.detail.isNotBlank()) Text(it.detail, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } },
    )
}

@Composable
fun LspRenameDialog(
    onSubmit: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var newName by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.p7_lsp_rename_title)) },
        text = { OutlinedTextField(newName, { newName = it }, label = { Text(stringResource(R.string.p7_lsp_rename_hint)) }, singleLine = true, modifier = Modifier.fillMaxWidth()) },
        confirmButton = { Button(enabled = newName.isNotBlank(), onClick = { onSubmit(newName.trim()); onDismiss() }) { Text(stringResource(R.string.confirm)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
