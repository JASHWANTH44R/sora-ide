package com.sora.ide

import android.content.Intent
import android.os.Environment
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.NoteAdd
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DataObject
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SoraTopBar(
                    title = stringResource(R.string.fm_title),
                    onBack = onBack,
                    actions = {
                        IconButton(onClick = {
                            val parent = File(currentDir).parentFile?.absolutePath
                            if (parent != null && (parent.startsWith(workspaceRoot) || parent.startsWith(phoneRoot))) {
                                currentDir = parent
                            }
                        }) { Icon(Icons.Rounded.ArrowUpward, contentDescription = stringResource(R.string.fm_up)) }
                        IconButton(onClick = {
                            inputDialog = Triple(context.getString(R.string.fm_new_file), "") { name ->
                                NativeCore.fsCreateFile(currentDir, name).onFailure { errorMsg = it.message }
                                reload()
                            }
                        }) { Icon(Icons.AutoMirrored.Rounded.NoteAdd, contentDescription = stringResource(R.string.fm_new_file)) }
                        IconButton(onClick = {
                            inputDialog = Triple(context.getString(R.string.fm_new_folder), "") { name ->
                                NativeCore.fsCreateDir(currentDir, name).onFailure { errorMsg = it.message }
                                reload()
                            }
                        }) { Icon(Icons.Rounded.CreateNewFolder, contentDescription = stringResource(R.string.fm_new_folder)) }
                    },
                )

                // Monospace path pill
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                ) {
                    Text(
                        currentDir,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }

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
                )

                OutlinedTextField(
                    value = filter,
                    onValueChange = { filter = it },
                    placeholder = { Text(stringResource(R.string.fm_filter_hint)) },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                )

                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    listOf("name" to R.string.fm_sort_name, "date" to R.string.fm_sort_date, "size" to R.string.fm_sort_size).forEach { (id, res) ->
                        FilterChip(selected = sortBy == id, onClick = { sortBy = id }, label = { Text(stringResource(res)) })
                    }
                    FilterChip(selected = showHidden, onClick = { showHidden = !showHidden }, label = { Text(stringResource(R.string.fm_hidden)) })
                }

                if (pickFolderMode && onFolderPicked != null) {
                    Button(onClick = { onFolderPicked(currentDir) }, modifier = Modifier.fillMaxWidth().heightIn(min = SoraTokens.PrimaryCtaHeight)) {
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
                                Button(onClick = {
                                    val res = if (isMove) NativeCore.fsMove(srcPath, currentDir) else NativeCore.fsCopy(srcPath, currentDir)
                                    res.onFailure { errorMsg = it.message }
                                    clipboard = null
                                    reload()
                                }) { Text(stringResource(R.string.fm_paste)) }
                                OutlinedButton(onClick = { clipboard = null }) { Text(stringResource(R.string.cancel)) }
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
                    )
                } else {
                    SegmentedCard {
                        entries.forEachIndexed { idx, entry ->
                            var menuOpen by remember { mutableStateOf(false) }
                            val (icon, tint) = fileEntryStyle(entry)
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
                                },
                            )
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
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
