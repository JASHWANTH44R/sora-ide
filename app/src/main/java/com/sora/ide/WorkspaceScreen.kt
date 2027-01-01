package com.sora.ide

import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.automirrored.rounded.NoteAdd
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import io.github.rosemoe.sora.event.ContentChangeEvent
import io.github.rosemoe.sora.event.SelectionChangeEvent
import io.github.rosemoe.sora.widget.CodeEditor
import io.github.rosemoe.sora.widget.EditorSearcher
import kotlinx.coroutines.launch
import java.io.File

private class OpenBuffer(
    val path: String,
    var content: String,
    var savedSha256: String,
    var languageId: String,
    var isImage: Boolean = false,
    var errorMsg: String? = null,
    var isTooLarge: Boolean = false,
    var isBinary: Boolean = false,
    var dirty: Boolean = false,
)

@Composable
fun WorkspaceScreen(
    project: ProjectRecord,
    appSettings: AppSettings,
    editorSettings: EditorSettings,
    onBack: () -> Unit,
    onOpenEditorSettings: () -> Unit,
    onOpenFileManager: (String) -> Unit,
    onOpenTerminal: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val darkApp = when (appSettings.themeMode) {
        "light" -> false
        "dark" -> true
        else -> isSystemInDarkTheme()
    }

    val tabs = remember(project.id) { mutableStateListOf<OpenBuffer>() }
    var activePath by remember(project.id) { mutableStateOf<String?>(null) }
    var cursorLine by remember { mutableIntStateOf(1) }
    var cursorCol by remember { mutableIntStateOf(1) }
    var editorRef by remember { mutableStateOf<CodeEditor?>(null) }
    var dirtyTick by remember { mutableIntStateOf(0) }
    var suppressChange by remember { mutableStateOf(false) }

    // Drawer file tree state
    var treeDir by remember(project.id) { mutableStateOf(project.path) }
    var treeEntries by remember { mutableStateOf<List<FsEntry>>(emptyList()) }
    var treeError by remember { mutableStateOf<String?>(null) }
    var treeClipboard by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var treeDialog by remember { mutableStateOf<Triple<String, String, ((String) -> Unit)>?>(null) }
    var treeDeleteTarget by remember { mutableStateOf<FsEntry?>(null) }

    // Find & replace bar
    var showFind by remember { mutableStateOf(false) }
    var findQuery by remember { mutableStateOf("") }
    var replaceText by remember { mutableStateOf("") }
    var moreMenuOpen by remember { mutableStateOf(false) }
    var tabMenuPath by remember { mutableStateOf<String?>(null) }

    // Conflict dialog
    var conflictState by remember { mutableStateOf<Pair<OpenBuffer, FileWriteResult>?>(null) }

    fun persistTabs() {
        NativeCore.projectSetTabs(project.id, tabs.map { it.path }, activePath)
    }

    fun reloadTree() {
        NativeCore.fsList(treeDir, "", "name", true)
            .onSuccess { treeEntries = it; treeError = null }
            .onFailure { treeError = it.message }
    }

    fun openFile(path: String) {
        val existing = tabs.find { it.path == path }
        if (existing != null) {
            activePath = path
            persistTabs()
            return
        }
        val res = NativeCore.fileRead(path)
        val buf = OpenBuffer(
            path = path,
            content = res.content,
            savedSha256 = res.sha256,
            languageId = res.languageId,
            isImage = res.isImage,
            errorMsg = res.error,
            isTooLarge = res.isTooLarge,
            isBinary = res.isBinary,
        )
        tabs.add(buf)
        activePath = path
        persistTabs()
    }

    fun saveBuffer(buf: OpenBuffer, force: Boolean = false) {
        if (buf.isImage || buf.isBinary || buf.isTooLarge) return
        val currentText = if (buf.path == activePath) editorRef?.text?.toString() ?: buf.content else buf.content
        val writeRes = NativeCore.fileWrite(buf.path, currentText, buf.savedSha256, force)
        when {
            writeRes.ok -> {
                buf.content = currentText
                buf.savedSha256 = writeRes.newSha256.orEmpty()
                buf.dirty = false
                dirtyTick++
                Toast.makeText(context, context.getString(R.string.ws_saved), Toast.LENGTH_SHORT).show()
            }
            writeRes.conflict != null -> conflictState = buf to writeRes
            else -> Toast.makeText(context, writeRes.error ?: context.getString(R.string.status_error), Toast.LENGTH_LONG).show()
        }
    }

    val fileImporter = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            val name = uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { "imported_file" } ?: "imported_file"
            val dest = File(treeDir, name)
            context.contentResolver.openInputStream(uri)?.use { input ->
                dest.outputStream().use { out -> input.copyTo(out) }
            }
            reloadTree()
        }.onFailure { treeError = it.message }
    }

    LaunchedEffect(project.id) {
        reloadTree()
        project.openTabs.filter { File(it).isFile }.forEach { openFile(it) }
        project.activeTab?.takeIf { File(it).isFile }?.let { activePath = it }
    }
    LaunchedEffect(treeDir) { reloadTree() }

    // Conflict resolution dialog
    conflictState?.let { (buf, writeRes) ->
        val isDeleted = writeRes.conflict == "deleted"
        AlertDialog(
            onDismissRequest = { conflictState = null },
            title = { Text(stringResource(if (isDeleted) R.string.ws_conflict_deleted_title else R.string.ws_conflict_title)) },
            text = { Text(stringResource(R.string.ws_conflict_body)) },
            confirmButton = {
                Button(onClick = {
                    conflictState = null
                    saveBuffer(buf, force = true)
                }) { Text(stringResource(if (isDeleted) R.string.ws_recreate else R.string.ws_keep_mine)) }
            },
            dismissButton = {
                if (!isDeleted) {
                    TextButton(onClick = {
                        conflictState = null
                        val disk = writeRes.diskContent.orEmpty()
                        buf.content = disk
                        buf.savedSha256 = writeRes.diskSha256.orEmpty()
                        buf.dirty = false
                        dirtyTick++
                        if (activePath == buf.path) {
                            suppressChange = true
                            editorRef?.setText(disk)
                            suppressChange = false
                        }
                    }) { Text(stringResource(R.string.ws_use_disk)) }
                } else {
                    TextButton(onClick = { conflictState = null }) { Text(stringResource(R.string.cancel)) }
                }
            },
        )
    }

    treeDialog?.let { (title, seed, onSubmit) ->
        var value by remember(title, seed) { mutableStateOf(seed) }
        AlertDialog(
            onDismissRequest = { treeDialog = null },
            title = { Text(title) },
            text = { OutlinedTextField(value = value, onValueChange = { value = it }, singleLine = true, modifier = Modifier.fillMaxWidth()) },
            confirmButton = { Button(onClick = { treeDialog = null; onSubmit(value) }) { Text(stringResource(R.string.confirm)) } },
            dismissButton = { TextButton(onClick = { treeDialog = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    treeDeleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { treeDeleteTarget = null },
            title = { Text(stringResource(R.string.fm_delete_confirm, target.name)) },
            confirmButton = {
                Button(onClick = {
                    treeDeleteTarget = null
                    NativeCore.fsDelete(target.path).onFailure { treeError = it.message }
                    tabs.removeAll { it.path == target.path }
                    if (activePath == target.path) activePath = tabs.lastOrNull()?.path
                    reloadTree()
                }) { Text(stringResource(R.string.home_menu_delete)) }
            },
            dismissButton = { TextButton(onClick = { treeDeleteTarget = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    val activeBuffer = remember(activePath, dirtyTick) { tabs.find { it.path == activePath } }

    fun runEditorAction(id: String) {
        val ed = editorRef ?: return
        val buf = activeBuffer ?: return
        when (id) {
            "undo" -> ed.undo()
            "redo" -> ed.redo()
            "cut" -> ed.cutText()
            "copy" -> ed.copyText()
            "paste" -> ed.pasteText()
            "select_line" -> {
                val line = ed.cursor.leftLine
                ed.setSelectionRegion(line, 0, line, ed.text.getColumnCount(line))
            }
            "select_all" -> ed.selectAll()
            "duplicate_line" -> {
                val line = ed.cursor.leftLine
                val text = ed.text.getLineString(line)
                ed.text.insert(line, ed.text.getColumnCount(line), "\n$text")
            }
            "indent" -> ed.indentSelection()
            "outdent" -> ed.unindentSelection()
            "comment" -> {
                val updated = NativeCore.toggleComment(ed.text.toString(), ed.cursor.leftLine, ed.cursor.rightLine, buf.languageId)
                ed.setText(updated)
            }
            "format" -> {
                val formatted = NativeCore.formatCode(ed.text.toString(), buf.languageId, editorSettings.tabWidth)
                ed.setText(formatted)
            }
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(modifier = Modifier.width(300.dp)) {
                Column(modifier = Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.weight(1f)) {
                            Text(project.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text(project.packageName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { onOpenTerminal() }) {
                            Icon(Icons.Rounded.Terminal, contentDescription = stringResource(R.string.fm_open_terminal))
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(enabled = treeDir != project.path, onClick = {
                            File(treeDir).parentFile?.absolutePath?.takeIf { it.startsWith(project.path) }?.let { treeDir = it }
                        }) { Icon(Icons.Rounded.ArrowUpward, contentDescription = stringResource(R.string.fm_up)) }
                        IconButton(onClick = {
                            treeDialog = Triple(context.getString(R.string.fm_new_file), "") { name ->
                                NativeCore.fsCreateFile(treeDir, name).onSuccess { openFile(it) }.onFailure { treeError = it.message }
                                reloadTree()
                            }
                        }) { Icon(Icons.AutoMirrored.Rounded.NoteAdd, contentDescription = stringResource(R.string.fm_new_file)) }
                        IconButton(onClick = {
                            treeDialog = Triple(context.getString(R.string.fm_new_folder), "") { name ->
                                NativeCore.fsCreateDir(treeDir, name).onFailure { treeError = it.message }
                                reloadTree()
                            }
                        }) { Icon(Icons.Rounded.CreateNewFolder, contentDescription = stringResource(R.string.fm_new_folder)) }
                        IconButton(onClick = { fileImporter.launch(arrayOf("*/*")) }) {
                            Icon(Icons.Rounded.UploadFile, contentDescription = stringResource(R.string.fm_import_here))
                        }
                    }
                    treeClipboard?.let { (src, isMove) ->
                        OutlinedButton(onClick = {
                            val r = if (isMove) NativeCore.fsMove(src, treeDir) else NativeCore.fsCopy(src, treeDir)
                            r.onFailure { treeError = it.message }
                            treeClipboard = null
                            reloadTree()
                        }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.fm_paste)) }
                    }
                    treeError?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                    Text(
                        treeDir.removePrefix(project.path).ifBlank { "/" },
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        treeEntries.forEach { entry ->
                            var menu by remember { mutableStateOf(false) }
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                TextButton(
                                    onClick = {
                                        if (entry.isDir) treeDir = entry.path
                                        else {
                                            openFile(entry.path)
                                            scope.launch { drawerState.close() }
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                                ) {
                                    Icon(
                                        when {
                                            entry.isDir -> Icons.Rounded.Folder
                                            entry.isImage -> Icons.Rounded.Image
                                            else -> Icons.Rounded.Description
                                        },
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(entry.name, modifier = Modifier.weight(1f), maxLines = 1)
                                }
                                IconButton(onClick = { menu = true }, modifier = Modifier.size(32.dp)) {
                                    Icon(Icons.Rounded.MoreVert, contentDescription = null, modifier = Modifier.size(16.dp))
                                }
                                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                    DropdownMenuItem(text = { Text(stringResource(R.string.fm_copy_path)) }, onClick = { menu = false; ShareUtils.copyText(context, "path", entry.path) })
                                    DropdownMenuItem(text = { Text(stringResource(R.string.fm_copy)) }, onClick = { menu = false; treeClipboard = entry.path to false })
                                    DropdownMenuItem(text = { Text(stringResource(R.string.fm_move)) }, onClick = { menu = false; treeClipboard = entry.path to true })
                                    DropdownMenuItem(text = { Text(stringResource(R.string.fm_rename)) }, onClick = {
                                        menu = false
                                        treeDialog = Triple(context.getString(R.string.fm_rename), entry.name) { name ->
                                            NativeCore.fsRename(entry.path, name).onFailure { treeError = it.message }
                                            reloadTree()
                                        }
                                    })
                                    DropdownMenuItem(text = { Text(stringResource(R.string.home_menu_delete)) }, onClick = { menu = false; treeDeleteTarget = entry })
                                }
                            }
                        }
                    }
                }
            }
        },
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top bar
            Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, tonalElevation = 1.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back)) }
                    IconButton(onClick = { scope.launch { drawerState.open() } }) { Icon(Icons.Rounded.Menu, contentDescription = stringResource(R.string.ws_files_drawer)) }
                    Text(project.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, modifier = Modifier.weight(1f))
                    IconButton(enabled = activeBuffer != null, onClick = { editorRef?.undo() }) { Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = stringResource(R.string.ws_undo)) }
                    IconButton(enabled = activeBuffer != null, onClick = { editorRef?.redo() }) { Icon(Icons.AutoMirrored.Rounded.Redo, contentDescription = stringResource(R.string.ws_redo)) }
                    IconButton(enabled = activeBuffer != null, onClick = { activeBuffer?.let { saveBuffer(it) } }) { Icon(Icons.Rounded.Save, contentDescription = stringResource(R.string.ws_save)) }
                    IconButton(enabled = activeBuffer != null, onClick = { showFind = !showFind }) { Icon(Icons.Rounded.Search, contentDescription = stringResource(R.string.ws_find)) }
                    IconButton(onClick = { moreMenuOpen = true }) { Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.ws_more)) }
                    DropdownMenu(expanded = moreMenuOpen, onDismissRequest = { moreMenuOpen = false }) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.ws_editor_settings)) }, onClick = { moreMenuOpen = false; onOpenEditorSettings() })
                        DropdownMenuItem(text = { Text(stringResource(R.string.fm_title)) }, onClick = { moreMenuOpen = false; onOpenFileManager(project.path) })
                        DropdownMenuItem(text = { Text(stringResource(R.string.fm_open_terminal)) }, onClick = { moreMenuOpen = false; onOpenTerminal() })
                    }
                }
            }

            // Tabs strip
            if (tabs.isNotEmpty()) {
                Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        tabs.forEach { buf ->
                            val isSel = buf.path == activePath
                            val label = File(buf.path).name + if (buf.dirty) " •" else ""
                            Box {
                                FilterChip(
                                    selected = isSel,
                                    onClick = { activePath = buf.path; persistTabs() },
                                    label = { Text(label, maxLines = 1) },
                                    trailingIcon = {
                                        IconButton(onClick = { tabMenuPath = buf.path }, modifier = Modifier.size(18.dp)) {
                                            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.ws_close_tab), modifier = Modifier.size(14.dp))
                                        }
                                    },
                                )
                                DropdownMenu(expanded = tabMenuPath == buf.path, onDismissRequest = { tabMenuPath = null }) {
                                    DropdownMenuItem(text = { Text(stringResource(R.string.ws_close_tab)) }, onClick = {
                                        tabMenuPath = null; tabs.remove(buf); if (activePath == buf.path) activePath = tabs.lastOrNull()?.path; persistTabs()
                                    })
                                    DropdownMenuItem(text = { Text(stringResource(R.string.ws_close_others)) }, onClick = {
                                        tabMenuPath = null; tabs.retainAll { it.path == buf.path }; activePath = buf.path; persistTabs()
                                    })
                                    DropdownMenuItem(text = { Text(stringResource(R.string.ws_close_all)) }, onClick = {
                                        tabMenuPath = null; tabs.clear(); activePath = null; persistTabs()
                                    })
                                }
                            }
                        }
                    }
                }
            }

            // Find / Replace bar
            if (showFind && activeBuffer != null) {
                Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Column(Modifier.fillMaxWidth().padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = findQuery,
                                onValueChange = {
                                    findQuery = it
                                    if (it.isNotEmpty()) {
                                        editorRef?.searcher?.search(it, EditorSearcher.SearchOptions(true, false))
                                    } else {
                                        editorRef?.searcher?.stopSearch()
                                    }
                                },
                                placeholder = { Text(stringResource(R.string.ws_find_hint)) },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = { editorRef?.searcher?.gotoPrevious() }) { Text(stringResource(R.string.ws_prev)) }
                            TextButton(onClick = { editorRef?.searcher?.gotoNext() }) { Text(stringResource(R.string.next)) }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = replaceText,
                                onValueChange = { replaceText = it },
                                placeholder = { Text(stringResource(R.string.ws_replace_hint)) },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = { editorRef?.searcher?.replaceCurrentMatch(replaceText) }) { Text(stringResource(R.string.ws_replace_one)) }
                            TextButton(onClick = { editorRef?.searcher?.replaceAll(replaceText) }) { Text(stringResource(R.string.ws_replace_all)) }
                        }
                    }
                }
            }

            // Editor / Image viewer / Refusal / Empty state
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when {
                    activeBuffer == null -> Box(Modifier.fillMaxSize().padding(24.dp), Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
                            Text(stringResource(R.string.ws_no_file), style = MaterialTheme.typography.bodyMedium)
                            Button(onClick = { scope.launch { drawerState.open() } }) { Text(stringResource(R.string.ws_files_drawer)) }
                        }
                    }
                    activeBuffer.isTooLarge -> Box(Modifier.fillMaxSize().padding(24.dp), Alignment.Center) {
                        BannerCard(title = File(activeBuffer.path).name, body = stringResource(R.string.ws_too_large_refused), tone = StatusTone.Warning)
                    }
                    activeBuffer.isBinary -> Box(Modifier.fillMaxSize().padding(24.dp), Alignment.Center) {
                        BannerCard(title = File(activeBuffer.path).name, body = stringResource(R.string.ws_binary_refused), tone = StatusTone.Warning)
                    }
                    activeBuffer.isImage -> {
                        val bmp = remember(activeBuffer.path) { BitmapFactory.decodeFile(activeBuffer.path) }
                        Box(Modifier.fillMaxSize().padding(16.dp), Alignment.Center) {
                            if (bmp != null) {
                                Image(bitmap = bmp.asImageBitmap(), contentDescription = File(activeBuffer.path).name, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                            } else {
                                BannerCard(title = File(activeBuffer.path).name, body = stringResource(R.string.status_error), tone = StatusTone.Error)
                            }
                        }
                    }
                    activeBuffer.errorMsg != null -> Box(Modifier.fillMaxSize().padding(24.dp), Alignment.Center) {
                        BannerCard(title = stringResource(R.string.status_error), body = activeBuffer.errorMsg.orEmpty(), tone = StatusTone.Error)
                    }
                    else -> {
                        AndroidView(
                            factory = { ctx ->
                                CodeEditor(ctx).apply {
                                    EditorSupport.applySettings(ctx, this, editorSettings, darkApp)
                                    subscribeEvent(SelectionChangeEvent::class.java) { event, _ ->
                                        cursorLine = event.left.line + 1
                                        cursorCol = event.left.column + 1
                                    }
                                    subscribeEvent(ContentChangeEvent::class.java) { _, _ ->
                                        if (!suppressChange) {
                                            tabs.find { it.path == activePath }?.let { b ->
                                                b.content = text.toString()
                                                if (!b.dirty) {
                                                    b.dirty = true
                                                    dirtyTick++
                                                }
                                            }
                                        }
                                    }
                                    editorRef = this
                                }
                            },
                            update = { ed ->
                                EditorSupport.applySettings(context, ed, editorSettings, darkApp)
                                if (ed.tag != activeBuffer.path) {
                                    suppressChange = true
                                    ed.tag = activeBuffer.path
                                    ed.setEditorLanguage(EditorSupport.languageFor(context, activeBuffer.languageId))
                                    ed.setText(activeBuffer.content)
                                    suppressChange = false
                                }
                            },
                            onRelease = { editorRef = null },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }

            // Status bar + Symbol / Action bar
            if (activeBuffer != null && !activeBuffer.isImage && !activeBuffer.isBinary && !activeBuffer.isTooLarge) {
                Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(activeBuffer.languageId.uppercase(), style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.primary)
                        Text(stringResource(R.string.ws_ln_col, cursorLine, cursorCol), style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace)
                    }
                }
                Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            editorSettings.actionBarItems.forEach { act ->
                                TextButton(onClick = { runEditorAction(act) }, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                                    Text(editorActionLabel(act), style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            listOf("{", "}", "(", ")", "[", "]", ";", "\"", "'", "=", "<", ">", ".", "/", ":", "->").forEach { sym ->
                                TextButton(onClick = { editorRef?.commitText(sym) }, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)) {
                                    Text(sym, fontFamily = FontFamily.Monospace)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
