package com.sora.ide

import android.content.Intent
import android.os.Environment
import android.os.StatFs
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.NoteAdd
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DataObject
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import java.io.File
import java.text.DateFormat
import java.util.Date

private fun isAndroidProjectDir(path: String): Boolean {
    val dir = File(path)
    if (!dir.isDirectory) return false
    return File(dir, "settings.gradle.kts").isFile ||
        File(dir, "settings.gradle").isFile ||
        File(dir, "app/build.gradle.kts").isFile ||
        File(dir, "app/build.gradle").isFile
}

internal fun fileEntryStyle(entry: FsEntry): Pair<ImageVector, Color> {
    if (entry.isDir) return Icons.Rounded.Folder to Color(0xFFD97706)
    if (entry.isImage) return Icons.Rounded.Image to Color(0xFF06B6D4)
    return when (entry.name.substringAfterLast('.', "").lowercase()) {
        "kt", "kts" -> Icons.Rounded.Code to Color(0xFF7C3AED)
        "java" -> Icons.Rounded.Code to Color(0xFFEA580C)
        "xml", "html", "svg" -> Icons.Rounded.Code to Color(0xFF2563EB)
        "c", "cpp", "cc", "h", "hpp", "cmake" -> Icons.Rounded.Code to Color(0xFFBE123C)
        "rs" -> Icons.Rounded.Code to Color(0xFFD97706)
        "json", "yaml", "yml", "toml", "gradle", "properties" -> Icons.Rounded.DataObject to Color(0xFF15803D)
        "sh", "bash", "zsh" -> Icons.Rounded.Terminal to Color(0xFF0F766E)
        else -> Icons.Rounded.Description to Color(0xFF64748B)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FileManagerScreen(
    initialPath: String? = null,
    pickFolderMode: Boolean = false,
    onBack: () -> Unit,
    onOpenAsProject: (ProjectRecord) -> Unit,
    onFolderPicked: ((String) -> Unit)? = null,
) {
    val context = LocalContext.current
    val workspaceRoot = remember { File(context.filesDir, "projects").apply { mkdirs() }.absolutePath }
    val phoneRoot = remember { Environment.getExternalStorageDirectory().absolutePath }

    var activeRoot by remember { mutableStateOf(if (initialPath?.startsWith(phoneRoot) == true) "phone" else "workspace") }
    var currentDir by remember { mutableStateOf(initialPath ?: workspaceRoot) }
    var filter by remember { mutableStateOf("") }
    var sortBy by remember { mutableStateOf("name") }
    var showHidden by remember { mutableStateOf(false) }
    var entries by remember { mutableStateOf<List<FsEntry>>(emptyList()) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var clipboard by remember { mutableStateOf<Pair<String, Boolean>?>(null) } // path to isMove
    var inputDialog by remember { mutableStateOf<Triple<String, String, ((String) -> Unit)>?>(null) }
    var confirmDelete by remember { mutableStateOf<FsEntry?>(null) }
    var detailsEntry by remember { mutableStateOf<FsEntry?>(null) }
    val dateFmt = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }

    fun reload() {
        NativeCore.fsList(currentDir, filter, sortBy, showHidden)
            .onSuccess { entries = it; errorMsg = null }
            .onFailure { errorMsg = it.message }
    }

    LaunchedEffect(currentDir, filter, sortBy, showHidden) { reload() }

    val activeRootPath = if (activeRoot == "phone") phoneRoot else workspaceRoot
    val freeBytes = remember(activeRootPath, entries.size) {
        runCatching { StatFs(activeRootPath).availableBytes }.getOrDefault(0L)
    }
    val currentIsProject = remember(currentDir, entries.size) {
        currentDir != workspaceRoot && currentDir != phoneRoot && isAndroidProjectDir(currentDir)
    }
    val dirProjectSet = remember(entries) {
        entries.filter { it.isDir && isAndroidProjectDir(it.path) }.map { it.path }.toSet()
    }
    val folderCount = remember(entries) { entries.count { it.isDir } }
    val fileCount = entries.size - folderCount
    val breadcrumbs = remember(currentDir, activeRootPath) {
        val rootLabel = if (activeRoot == "phone") "Phone" else "Workspace"
        val rel = currentDir.removePrefix(activeRootPath).trim('/')
        buildList {
            add(rootLabel to activeRootPath)
            if (rel.isNotEmpty()) {
                var acc = activeRootPath
                rel.split('/').forEach { seg ->
                    acc = "$acc/$seg"
                    add(seg to acc)
                }
            }
        }
    }

    inputDialog?.let { (title, seed, onSubmit) ->
        var value by remember(title, seed) { mutableStateOf(seed) }
        AlertDialog(
            onDismissRequest = { inputDialog = null },
            title = { Text(title) },
            text = { OutlinedTextField(value = value, onValueChange = { value = it }, singleLine = true, modifier = Modifier.fillMaxWidth()) },
            confirmButton = {
                Button(onClick = { inputDialog = null; onSubmit(value) }) { Text(stringResource(R.string.confirm)) }
            },
            dismissButton = { TextButton(onClick = { inputDialog = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    confirmDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text(stringResource(R.string.fm_delete_confirm, target.name)) },
            confirmButton = {
                Button(onClick = {
                    confirmDelete = null
                    NativeCore.fsDelete(target.path).onFailure { errorMsg = it.message }
                    reload()
                }) { Text(stringResource(R.string.home_menu_delete)) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    detailsEntry?.let { entry ->
        AlertDialog(
            onDismissRequest = { detailsEntry = null },
            title = { Text(entry.name) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(entry.path, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                    Text(ShareUtils.formatBytes(entry.sizeBytes), style = MaterialTheme.typography.bodySmall)
                    Text(dateFmt.format(Date(entry.modifiedMs)), style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = { TextButton(onClick = { detailsEntry = null }) { Text(stringResource(R.string.close)) } },
        )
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
                    title = stringResource(R.string.fm_title),
                    subtitle = stringResource(R.string.fm_summary_counts, folderCount, fileCount),
                    onBack = onBack,
                    actions = {
                        IconButton(onClick = {
                            val parent = File(currentDir).parentFile?.absolutePath
                            if (parent != null && (parent.startsWith(workspaceRoot) || parent.startsWith(phoneRoot))) {
                                currentDir = parent
                            }
                        }) { Icon(Icons.Rounded.ArrowUpward, contentDescription = stringResource(R.string.fm_up), modifier = Modifier.size(20.dp)) }
                        IconButton(onClick = {
                            inputDialog = Triple(context.getString(R.string.fm_new_file), "") { name ->
                                NativeCore.fsCreateFile(currentDir, name).onFailure { errorMsg = it.message }
                                reload()
                            }
                        }) { Icon(Icons.AutoMirrored.Rounded.NoteAdd, contentDescription = stringResource(R.string.fm_new_file), modifier = Modifier.size(20.dp)) }
                        IconButton(onClick = {
                            inputDialog = Triple(context.getString(R.string.fm_new_folder), "") { name ->
                                NativeCore.fsCreateDir(currentDir, name).onFailure { errorMsg = it.message }
                                reload()
                            }
                        }) { Icon(Icons.Rounded.CreateNewFolder, contentDescription = stringResource(R.string.fm_new_folder), modifier = Modifier.size(20.dp)) }
                    },
                )

                // Root toggle & free space badge
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ConnectedChoiceGroup(
                        options = listOf(
                            "workspace" to stringResource(R.string.fm_root_workspace),
                            "phone" to stringResource(R.string.fm_root_phone),
                        ),
                        selected = activeRoot,
                        onSelect = {
                            activeRoot = it
                            currentDir = if (it == "phone") phoneRoot else workspaceRoot
                        },
                        modifier = Modifier.weight(1f),
                    )
                    if (freeBytes > 0L) {
                        StatusChip(stringResource(R.string.fm_free_space, ShareUtils.formatBytes(freeBytes)), StatusTone.Neutral)
                    }
                }

                // Clickable breadcrumb bar
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    breadcrumbs.forEachIndexed { idx, (label, path) ->
                        val isLast = idx == breadcrumbs.lastIndex
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = if (isLast) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                            onClick = { currentDir = path },
                            modifier = Modifier.heightIn(min = SoraTokens.ChipMinHeight),
                        ) {
                            Box(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), contentAlignment = Alignment.Center) {
                                Text(
                                    label,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                    color = if (isLast) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        if (!isLast) {
                            Icon(Icons.Rounded.ChevronRight, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }

                if (currentIsProject) {
                    BannerCard(
                        title = stringResource(R.string.fm_project_detected_title),
                        body = stringResource(R.string.fm_project_detected_body),
                        tone = StatusTone.Success,
                        icon = Icons.Rounded.Android,
                        action = {
                            CompactPrimaryButton(
                                text = stringResource(R.string.fm_open_as_project),
                                icon = Icons.Rounded.Android,
                                onClick = {
                                    if (pickFolderMode && onFolderPicked != null) {
                                        onFolderPicked(currentDir)
                                    } else {
                                        NativeCore.projectImportFolder(currentDir)
                                            .onSuccess(onOpenAsProject)
                                            .onFailure { errorMsg = it.message }
                                    }
                                },
                            )
                        },
                    )
                }

                OutlinedTextField(
                    value = filter,
                    onValueChange = { filter = it },
                    placeholder = { Text(stringResource(R.string.fm_filter_hint)) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    trailingIcon = {
                        if (filter.isNotEmpty()) {
                            IconButton(onClick = { filter = "" }) {
                                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.clear), modifier = Modifier.size(18.dp))
                            }
                        }
                    },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                )

                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    listOf("name" to R.string.fm_sort_name, "date" to R.string.fm_sort_date, "size" to R.string.fm_sort_size).forEach { (id, res) ->
                        FilterChip(
                            selected = sortBy == id,
                            onClick = { sortBy = id },
                            label = { Text(stringResource(res), style = MaterialTheme.typography.labelMedium, maxLines = 1) },
                            modifier = Modifier.heightIn(min = SoraTokens.ChipMinHeight),
                        )
                    }
                    FilterChip(
                        selected = showHidden,
                        onClick = { showHidden = !showHidden },
                        label = { Text(stringResource(R.string.fm_hidden), style = MaterialTheme.typography.labelMedium, maxLines = 1) },
                        modifier = Modifier.heightIn(min = SoraTokens.ChipMinHeight),
                    )
                }

                if (pickFolderMode && onFolderPicked != null && !currentIsProject) {
                    Button(
                        onClick = { onFolderPicked(currentDir) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = SoraTokens.PrimaryCtaHeight),
                    ) {
                        Text(stringResource(R.string.fm_select_this_folder))
                    }
                }

                clipboard?.let { (srcPath, isMove) ->
                    BannerCard(
                        title = stringResource(if (isMove) R.string.fm_clipboard_move else R.string.fm_clipboard_copy, File(srcPath).name),
                        body = srcPath,
                        tone = StatusTone.Info,
                        icon = Icons.Rounded.ContentPaste,
                        action = {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                CompactPrimaryButton(
                                    text = stringResource(R.string.fm_paste),
                                    onClick = {
                                        val res = if (isMove) NativeCore.fsMove(srcPath, currentDir) else NativeCore.fsCopy(srcPath, currentDir)
                                        res.onFailure { errorMsg = it.message }
                                        clipboard = null
                                        reload()
                                    },
                                )
                                CompactOutlinedButton(
                                    text = stringResource(R.string.cancel),
                                    onClick = { clipboard = null },
                                )
                            }
                        },
                    )
                }

                errorMsg?.let {
                    BannerCard(title = stringResource(R.string.status_error), body = it, tone = StatusTone.Error)
                }

                if (entries.isEmpty()) {
                    EmptyStateCard(
                        icon = Icons.Rounded.Folder,
                        title = stringResource(R.string.fm_empty_title),
                        body = stringResource(R.string.fm_empty),
                        actionLabel = if (filter.isNotEmpty()) stringResource(R.string.fm_clear_filter) else null,
                        onAction = if (filter.isNotEmpty()) ({ filter = "" }) else null,
                    )
                } else {
                    SegmentedCard {
                        entries.forEachIndexed { idx, entry ->
                            var menuOpen by remember { mutableStateOf(false) }
                            val isProj = entry.path in dirProjectSet
                            val (icon, tint) = if (isProj) Icons.Rounded.Android to Color(0xFF15803D) else fileEntryStyle(entry)
                            SegmentedRow(
                                title = entry.name,
                                subtitle = if (entry.isDir) dateFmt.format(Date(entry.modifiedMs))
                                else "${ShareUtils.formatBytes(entry.sizeBytes)} • ${dateFmt.format(Date(entry.modifiedMs))}",
                                icon = icon,
                                iconTint = tint,
                                showDivider = idx < entries.lastIndex,
                                onClick = {
                                    if (entry.isDir) {
                                        currentDir = entry.path
                                    } else {
                                        openWithSystem(context, entry.path)
                                    }
                                },
                                trailing = {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                        if (isProj) {
                                            StatusChip(stringResource(R.string.fm_project_badge), StatusTone.Success)
                                        }
                                        Box {
                                            IconButton(onClick = { menuOpen = true }) {
                                                Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.ws_more))
                                            }
                                            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                                if (entry.isDir) {
                                                    DropdownMenuItem(text = { Text(stringResource(R.string.fm_open_as_project)) }, onClick = {
                                                        menuOpen = false
                                                        NativeCore.projectImportFolder(entry.path)
                                                            .onSuccess(onOpenAsProject)
                                                            .onFailure { errorMsg = it.message }
                                                    })
                                                } else {
                                                    DropdownMenuItem(text = { Text(stringResource(R.string.fm_open_with)) }, onClick = {
                                                        menuOpen = false
                                                        openWithSystem(context, entry.path)
                                                    })
                                                }
                                                DropdownMenuItem(text = { Text(stringResource(R.string.fm_details)) }, onClick = { menuOpen = false; detailsEntry = entry })
                                                DropdownMenuItem(text = { Text(stringResource(R.string.fm_copy_path)) }, onClick = { menuOpen = false; ShareUtils.copyText(context, "path", entry.path) })
                                                DropdownMenuItem(text = { Text(stringResource(R.string.fm_copy)) }, onClick = { menuOpen = false; clipboard = entry.path to false })
                                                DropdownMenuItem(text = { Text(stringResource(R.string.fm_move)) }, onClick = { menuOpen = false; clipboard = entry.path to true })
                                                DropdownMenuItem(text = { Text(stringResource(R.string.fm_rename)) }, onClick = {
                                                    menuOpen = false
                                                    inputDialog = Triple(context.getString(R.string.fm_rename), entry.name) { name ->
                                                        NativeCore.fsRename(entry.path, name).onFailure { errorMsg = it.message }
                                                        reload()
                                                    }
                                                })
                                                DropdownMenuItem(text = { Text(stringResource(R.string.home_menu_delete)) }, onClick = { menuOpen = false; confirmDelete = entry })
                                            }
                                        }
                                    }
                                },
                            )
                        }
                    }
                }
                Spacer(Modifier.height(SoraTokens.CardGap))
            }
        }
    }
}

private fun openWithSystem(context: android.content.Context, path: String) {
    runCatching {
        val file = File(path)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val ext = file.extension.lowercase()
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "text/plain"
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, context.getString(R.string.fm_open_with)))
    }.onFailure {
        Toast.makeText(context, context.getString(R.string.unavailable), Toast.LENGTH_LONG).show()
    }
}
