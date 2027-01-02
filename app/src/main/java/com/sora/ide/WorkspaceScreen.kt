package com.sora.ide

import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.NoteAdd
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.Button
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.rosemoe.sora.event.ContentChangeEvent
import io.github.rosemoe.sora.event.SelectionChangeEvent
import io.github.rosemoe.sora.widget.CodeEditor
import io.github.rosemoe.sora.widget.EditorSearcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkspaceScreen(
    project: ProjectRecord,
    appSettings: AppSettings,
    editorSettings: EditorSettings,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onUpdateEditorSettings: ((EditorSettings) -> EditorSettings) -> Unit = {},
    onBack: () -> Unit,
    onOpenEditorSettings: () -> Unit,
    onOpenFileManager: (String) -> Unit,
    onOpenTerminal: () -> Unit,
    onOpenSigning: () -> Unit = {},
    onOpenPreview: (filePath: String, content: String) -> Unit = { _, _ -> },
    onOpenDependencies: () -> Unit = {},
    onOpenAgent: (String?) -> Unit = {},
    externalJumpLine: Int? = null,
    onConsumeExternalJump: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val darkApp = when (appSettings.themeMode) {
        "light" -> false
        "dark" -> true
        else -> isSystemInDarkTheme()
    }

    val buildState by BuildController.state.collectAsStateWithLifecycle()
    val pendingArtifact by BuildController.pendingArtifact.collectAsStateWithLifecycle()
    var showTaskSheet by remember { mutableStateOf(false) }
    var buildPanelExpanded by remember { mutableStateOf(false) }
    var buildPanelTab by remember { mutableIntStateOf(0) }
    var buildPanelHeight by remember { mutableStateOf(220.dp) }
    var pendingJump by remember { mutableStateOf<Triple<String, Int, Int>?>(null) }

    // Phase 7 sheets & LSP state
    var showSearchReplace by remember { mutableStateOf(false) }
    var showHistory by remember { mutableStateOf(false) }
    var showResources by remember { mutableStateOf(false) }
    var showAddModule by remember { mutableStateOf(false) }
    var showOutline by remember { mutableStateOf(false) }
    var showColors by remember { mutableStateOf(false) }
    var showSnippets by remember { mutableStateOf(false) }
    var lspStatus by remember { mutableStateOf(LspStatus()) }
    var lspCompletions by remember { mutableStateOf<List<LspCompletionItem>?>(null) }
    var showLspRename by remember { mutableStateOf(false) }
    var nextErrCursor by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        BuildController.refresh()
        lspStatus = withContext(Dispatchers.IO) { NativeCore.lspStatus() }
    }

    val tabs = remember(project.id) { mutableStateListOf<OpenBuffer>() }
    var activePath by remember(project.id) { mutableStateOf<String?>(null) }
    var cursorLine by remember { mutableIntStateOf(1) }
    var cursorCol by remember { mutableIntStateOf(1) }
    var editorRef by remember { mutableStateOf<CodeEditor?>(null) }
    var dirtyTick by remember { mutableIntStateOf(0) }
    var suppressChange by remember { mutableStateOf(false) }

    // Drawer file tree, search & git state
    var drawerTab by remember { mutableIntStateOf(0) } // 0=Files, 1=Search, 2=Git
    var gitStatus by remember(project.id) { mutableStateOf(GitStatusReport()) }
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

    fun refreshGit() {
        scope.launch(Dispatchers.IO) {
            val st = NativeCore.gitStatus(project.path, appSettings.fastProot)
            withContext(Dispatchers.Main) { gitStatus = st }
        }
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
                refreshGit()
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
        refreshGit()
        project.openTabs.filter { File(it).isFile }.forEach { openFile(it) }
        project.activeTab?.takeIf { File(it).isFile }?.let { activePath = it }
    }
    LaunchedEffect(treeDir) { reloadTree() }
    LaunchedEffect(drawerState.isOpen) {
        if (drawerState.isOpen) refreshGit()
    }
    LaunchedEffect(externalJumpLine, activePath) {
        val ln = externalJumpLine ?: return@LaunchedEffect
        val cur = activePath ?: return@LaunchedEffect
        val zero = (ln - 1).coerceAtLeast(0)
        pendingJump = Triple(cur, zero, 0)
        editorRef?.let { ed ->
            val safeLine = zero.coerceIn(0, (ed.lineCount - 1).coerceAtLeast(0))
            ed.setSelection(safeLine, 0)
            ed.ensureSelectionVisible()
            pendingJump = null
        }
        onConsumeExternalJump()
    }
    LaunchedEffect(activePath, editorSettings.lspEnabled, lspStatus.running) {
        val buf = tabs.find { it.path == activePath } ?: return@LaunchedEffect
        if (editorSettings.lspEnabled && lspStatus.running && !buf.isBinary && !buf.isImage && !buf.isTooLarge) {
            val st = withContext(Dispatchers.IO) { NativeCore.lspSyncDoc(buf.path, buf.languageId, buf.content) }
            lspStatus = st
        }
    }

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

    val cs = MaterialTheme.colorScheme

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(modifier = Modifier.width(304.dp)) {
                Column(modifier = Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        SoraBrandMark(size = 34.dp)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(project.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                project.packageName,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                color = cs.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(onClick = { scope.launch { drawerState.close() }; onOpenSigning() }) {
                            Icon(Icons.Rounded.Security, contentDescription = stringResource(R.string.drawer_signing))
                        }
                        IconButton(onClick = { onOpenTerminal() }) {
                            Icon(Icons.Rounded.Terminal, contentDescription = stringResource(R.string.fm_open_terminal))
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf(
                            R.string.p7_drawer_quick_replace to { showSearchReplace = true },
                            R.string.p7_drawer_quick_history to { showHistory = true },
                            R.string.p7_drawer_quick_resources to { showResources = true },
                            R.string.p7_drawer_quick_deps to { onOpenDependencies() },
                            R.string.p7_drawer_quick_module to { showAddModule = true },
                        ).forEach { (labelRes, action) ->
                            Surface(
                                shape = CircleShape,
                                color = cs.surfaceContainerHigh,
                                onClick = { scope.launch { drawerState.close() }; action() },
                            ) {
                                Text(
                                    stringResource(labelRes),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                )
                            }
                        }
                    }
                    PrimaryTabRow(selectedTabIndex = drawerTab) {
                        Tab(
                            selected = drawerTab == 0,
                            onClick = { drawerTab = 0 },
                            text = { Text(stringResource(R.string.drawer_tab_files), maxLines = 1) },
                        )
                        Tab(
                            selected = drawerTab == 1,
                            onClick = { drawerTab = 1 },
                            text = { Text(stringResource(R.string.drawer_tab_search), maxLines = 1) },
                        )
                        Tab(
                            selected = drawerTab == 2,
                            onClick = { drawerTab = 2; refreshGit() },
                            text = {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(stringResource(R.string.drawer_tab_git), maxLines = 1)
                                    if (gitStatus.changes.isNotEmpty()) {
                                        Badge { Text(gitStatus.changes.size.toString()) }
                                    }
                                }
                            },
                        )
                    }
                    when (drawerTab) {
                        1 -> Box(Modifier.weight(1f).fillMaxWidth()) {
                            DrawerSearchTab(
                                project = project,
                                onJumpToHit = { fullPath, line ->
                                    openFile(fullPath)
                                    val zeroLine = (line - 1).coerceAtLeast(0)
                                    pendingJump = Triple(fullPath, zeroLine, 0)
                                    if (activePath == fullPath) {
                                        editorRef?.let { ed ->
                                            val safeLine = zeroLine.coerceIn(0, (ed.lineCount - 1).coerceAtLeast(0))
                                            ed.setSelection(safeLine, 0)
                                            ed.ensureSelectionVisible()
                                            pendingJump = null
                                        }
                                    }
                                    scope.launch { drawerState.close() }
                                },
                            )
                        }
                        2 -> Box(Modifier.weight(1f).fillMaxWidth()) {
                            DrawerGitTab(
                                project = project,
                                fastProot = appSettings.fastProot,
                                status = gitStatus,
                                onStatusChanged = { gitStatus = it },
                                onRefresh = ::refreshGit,
                                onFileReverted = { revertedPath ->
                                    reloadTree()
                                    val open = tabs.find { it.path == revertedPath }
                                    if (open != null) {
                                        if (File(revertedPath).isFile) {
                                            val fresh = NativeCore.fileRead(revertedPath)
                                            if (fresh.ok) {
                                                open.content = fresh.content
                                                open.savedSha256 = fresh.sha256
                                                open.dirty = false
                                                dirtyTick++
                                                if (activePath == revertedPath) {
                                                    suppressChange = true
                                                    editorRef?.setText(fresh.content)
                                                    suppressChange = false
                                                }
                                            }
                                        } else {
                                            tabs.remove(open)
                                            if (activePath == revertedPath) activePath = tabs.lastOrNull()?.path
                                            persistTabs()
                                        }
                                    }
                                },
                            )
                        }
                        else -> {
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
                            treeError?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = cs.error) }
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = MaterialTheme.shapes.small,
                                color = cs.surfaceContainerHigh,
                            ) {
                                Text(
                                    treeDir.removePrefix(project.path).ifBlank { "/" },
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                    color = cs.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                )
                            }
                            Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                treeEntries.forEach { entry ->
                                    var menu by remember { mutableStateOf(false) }
                                    val (icon, tint) = fileEntryStyle(entry)
                                    val isActiveFile = entry.path == activePath
                                    Surface(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = MaterialTheme.shapes.small,
                                        color = if (isActiveFile) cs.primaryContainer.copy(alpha = 0.5f) else Color.Transparent,
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    if (entry.isDir) treeDir = entry.path
                                                    else {
                                                        openFile(entry.path)
                                                        scope.launch { drawerState.close() }
                                                    }
                                                }
                                                .padding(start = 8.dp, top = 4.dp, bottom = 4.dp, end = 2.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(28.dp)
                                                    .clip(MaterialTheme.shapes.extraSmall)
                                                    .background(tint.copy(alpha = 0.14f)),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
                                            }
                                            Spacer(Modifier.width(10.dp))
                                            Text(
                                                entry.name,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = if (isActiveFile) FontWeight.SemiBold else FontWeight.Normal,
                                                modifier = Modifier.weight(1f),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            IconButton(onClick = { menu = true }, modifier = Modifier.size(30.dp)) {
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
                    }
                }
            }
        },
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top bar
            Surface(color = cs.surfaceContainerLow, border = BorderStroke(0.5.dp, cs.outlineVariant.copy(alpha = 0.4f))) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onBack, modifier = Modifier.size(38.dp)) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back), modifier = Modifier.size(20.dp))
                    }
                    IconButton(onClick = { scope.launch { drawerState.open() } }, modifier = Modifier.size(38.dp)) {
                        Icon(Icons.Rounded.Menu, contentDescription = stringResource(R.string.ws_files_drawer), modifier = Modifier.size(20.dp))
                    }
                    Spacer(Modifier.width(4.dp))
                    Text(
                        project.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = {
                            if (buildState.busy) {
                                BuildController.stop()
                            } else {
                                buildPanelExpanded = true
                                buildPanelTab = 0
                                BuildController.startBuild(context, project, "assembleDebug", false, appSettings)
                            }
                        },
                        modifier = Modifier.size(38.dp),
                    ) {
                        Icon(
                            if (buildState.busy) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                            contentDescription = stringResource(if (buildState.busy) R.string.build_stop else R.string.build_play),
                            tint = if (buildState.busy) cs.error else Color(0xFF16A34A),
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    IconButton(enabled = activeBuffer != null, onClick = { editorRef?.undo() }, modifier = Modifier.size(38.dp)) {
                        Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = stringResource(R.string.ws_undo), modifier = Modifier.size(20.dp))
                    }
                    IconButton(enabled = activeBuffer != null, onClick = { editorRef?.redo() }, modifier = Modifier.size(38.dp)) {
                        Icon(Icons.AutoMirrored.Rounded.Redo, contentDescription = stringResource(R.string.ws_redo), modifier = Modifier.size(20.dp))
                    }
                    IconButton(enabled = activeBuffer != null, onClick = { activeBuffer?.let { saveBuffer(it) } }, modifier = Modifier.size(38.dp)) {
                        Icon(
                            Icons.Rounded.Save,
                            contentDescription = stringResource(R.string.ws_save),
                            tint = if (activeBuffer?.dirty == true) cs.primary else cs.onSurface,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    IconButton(enabled = activeBuffer != null, onClick = { showFind = !showFind }, modifier = Modifier.size(38.dp)) {
                        Icon(Icons.Rounded.Search, contentDescription = stringResource(R.string.ws_find), modifier = Modifier.size(20.dp))
                    }
                    IconButton(onClick = { onOpenAgent(null) }, modifier = Modifier.size(38.dp)) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = stringResource(R.string.ws_ai), tint = cs.primary, modifier = Modifier.size(20.dp))
                    }
                    IconButton(onClick = { moreMenuOpen = true }, modifier = Modifier.size(38.dp)) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.ws_more), modifier = Modifier.size(20.dp))
                    }
                    DropdownMenu(expanded = moreMenuOpen, onDismissRequest = { moreMenuOpen = false }) {
                        activeBuffer?.takeIf { !it.isBinary && !it.isImage && !it.isTooLarge }?.let { buf ->
                            DropdownMenuItem(text = { Text(stringResource(R.string.p7_preview_title)) }, onClick = {
                                moreMenuOpen = false
                                val cur = if (buf.path == activePath) editorRef?.text?.toString() ?: buf.content else buf.content
                                onOpenPreview(buf.path, cur)
                            })
                            DropdownMenuItem(text = { Text(stringResource(R.string.p7_outline_title)) }, onClick = { moreMenuOpen = false; showOutline = true })
                            DropdownMenuItem(text = { Text(stringResource(R.string.p7_snippets_title)) }, onClick = { moreMenuOpen = false; showSnippets = true })
                            if (editorSettings.lspEnabled) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(if (lspStatus.running) R.string.p7_lsp_stop else R.string.p7_lsp_start)) },
                                    onClick = {
                                        moreMenuOpen = false
                                        scope.launch(Dispatchers.IO) {
                                            val st = if (lspStatus.running) {
                                                Result.success(NativeCore.lspStop())
                                            } else {
                                                NativeCore.lspStart(project.path, buf.languageId, appSettings.fastProot)
                                            }
                                            withContext(Dispatchers.Main) {
                                                st.onSuccess {
                                                    lspStatus = it
                                                    Toast.makeText(context, it.message, Toast.LENGTH_SHORT).show()
                                                }.onFailure { err ->
                                                    Toast.makeText(context, err.message ?: "LSP error", Toast.LENGTH_LONG).show()
                                                }
                                            }
                                        }
                                    },
                                )
                                if (lspStatus.running) {
                                    DropdownMenuItem(text = { Text(stringResource(R.string.p7_lsp_complete)) }, onClick = {
                                        moreMenuOpen = false
                                        scope.launch(Dispatchers.IO) {
                                            val list = NativeCore.lspCompletion(buf.path, (cursorLine - 1).coerceAtLeast(0), (cursorCol - 1).coerceAtLeast(0))
                                            withContext(Dispatchers.Main) { lspCompletions = list }
                                        }
                                    })
                                    DropdownMenuItem(text = { Text(stringResource(R.string.p7_lsp_rename)) }, onClick = { moreMenuOpen = false; showLspRename = true })
                                }
                            }
                            HorizontalDivider()
                        }
                        DropdownMenuItem(text = { Text(stringResource(R.string.p7_search_replace)) }, onClick = { moreMenuOpen = false; showSearchReplace = true })
                        DropdownMenuItem(text = { Text(stringResource(R.string.p7_history_title)) }, onClick = { moreMenuOpen = false; showHistory = true })
                        DropdownMenuItem(text = { Text(stringResource(R.string.p7_resources_title)) }, onClick = { moreMenuOpen = false; showResources = true })
                        DropdownMenuItem(text = { Text(stringResource(R.string.p7_deps_title)) }, onClick = { moreMenuOpen = false; onOpenDependencies() })
                        DropdownMenuItem(text = { Text(stringResource(R.string.p7_module_title)) }, onClick = { moreMenuOpen = false; showAddModule = true })
                        HorizontalDivider()
                        DropdownMenuItem(text = { Text(stringResource(R.string.build_run_task)) }, onClick = { moreMenuOpen = false; showTaskSheet = true })
                        DropdownMenuItem(text = { Text(stringResource(R.string.build_rebuild)) }, onClick = {
                            moreMenuOpen = false
                            buildPanelExpanded = true
                            buildPanelTab = 0
                            BuildController.startBuild(context, project, "assembleDebug", true, appSettings)
                        })
                        DropdownMenuItem(text = { Text(stringResource(R.string.ws_editor_settings)) }, onClick = { moreMenuOpen = false; onOpenEditorSettings() })
                        DropdownMenuItem(text = { Text(stringResource(R.string.fm_title)) }, onClick = { moreMenuOpen = false; onOpenFileManager(project.path) })
                        DropdownMenuItem(text = { Text(stringResource(R.string.fm_open_terminal)) }, onClick = { moreMenuOpen = false; onOpenTerminal() })
                    }
                }
            }

            // Tabs strip with active bottom accent underline
            if (tabs.isNotEmpty()) {
                Surface(color = cs.surfaceContainer) {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        tabs.forEach { buf ->
                            val isSel = buf.path == activePath
                            val name = File(buf.path).name
                            Box(
                                modifier = Modifier
                                    .clickable { activePath = buf.path; persistTabs() }
                                    .background(if (isSel) cs.background else Color.Transparent),
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Row(
                                        modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        if (buf.dirty) {
                                            Box(Modifier.size(7.dp).clip(CircleShape).background(cs.primary))
                                        }
                                        Text(
                                            name,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                            color = if (isSel) cs.onBackground else cs.onSurfaceVariant,
                                            maxLines = 1,
                                        )
                                        IconButton(onClick = { tabMenuPath = buf.path }, modifier = Modifier.size(20.dp)) {
                                            Icon(
                                                Icons.Rounded.Close,
                                                contentDescription = stringResource(R.string.ws_close_tab),
                                                modifier = Modifier.size(14.dp),
                                                tint = cs.onSurfaceVariant,
                                            )
                                        }
                                    }
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(2.5.dp)
                                            .background(if (isSel) cs.primary else Color.Transparent),
                                    )
                                }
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
                Surface(color = cs.surfaceContainerHigh, border = BorderStroke(0.5.dp, cs.outlineVariant.copy(alpha = 0.5f))) {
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
                                shape = MaterialTheme.shapes.small,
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
                                shape = MaterialTheme.shapes.small,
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
                        ResponsiveColumn {
                            EmptyStateCard(
                                icon = Icons.Rounded.FolderOpen,
                                title = stringResource(R.string.ws_no_file_title),
                                body = stringResource(R.string.ws_open_files_hint),
                                actionLabel = stringResource(R.string.ws_files_drawer),
                                onAction = { scope.launch { drawerState.open() } },
                            )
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
                                pendingJump?.takeIf { it.first == activeBuffer.path }?.let { (_, line, col) ->
                                    val safeLine = line.coerceIn(0, (ed.lineCount - 1).coerceAtLeast(0))
                                    val safeCol = col.coerceIn(0, ed.text.getColumnCount(safeLine))
                                    ed.setSelection(safeLine, safeCol)
                                    ed.ensureSelectionVisible()
                                    pendingJump = null
                                }
                            },
                            onRelease = { editorRef = null },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }

            // Problem strip (Build + LSP diagnostics) with Next error jump
            val combinedProblems = remember(buildState.problems, lspStatus.diagnostics) {
                val b = buildState.problems.map { Triple(it.file, it.line, it.severity) }
                val l = lspStatus.diagnostics.map { Triple(it.file, it.line, it.severity) }
                b + l
            }
            val errCount = combinedProblems.count { it.third == "error" }
            val warnCount = combinedProblems.count { it.third == "warn" }
            val fileSwatches = remember(activeBuffer?.path, activeBuffer?.content) {
                val buf = activeBuffer
                if (buf == null || buf.isBinary || buf.isImage || buf.isTooLarge) emptyList()
                else NativeCore.extractColors(buf.content)
            }

            // Status bar + Symbol / Action bar
            if (activeBuffer != null && !activeBuffer.isImage && !activeBuffer.isBinary && !activeBuffer.isTooLarge) {
                if (errCount > 0 || warnCount > 0) {
                    Surface(
                        color = if (errCount > 0) cs.errorContainer.copy(alpha = 0.7f) else Color(0x22F59E0B),
                        border = BorderStroke(0.5.dp, if (errCount > 0) cs.error.copy(alpha = 0.45f) else Color(0xFFF59E0B)),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                stringResource(R.string.p7_problem_strip, errCount, warnCount),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = if (errCount > 0) cs.onErrorContainer else Color(0xFFB45309),
                            )
                            Text(
                                stringResource(R.string.p7_problem_next),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = cs.primary,
                                modifier = Modifier.clickable {
                                    val errs = combinedProblems.filter { it.third == "error" }.ifEmpty { combinedProblems }
                                    if (errs.isNotEmpty()) {
                                        val pick = errs[nextErrCursor % errs.size]
                                        nextErrCursor = (nextErrCursor + 1) % errs.size
                                        val f = File(pick.first)
                                        if (f.isFile) {
                                            openFile(f.absolutePath)
                                            val zl = (pick.second - 1).coerceAtLeast(0)
                                            pendingJump = Triple(f.absolutePath, zl, 0)
                                            if (activePath == f.absolutePath) {
                                                editorRef?.let { ed ->
                                                    val sl = zl.coerceIn(0, (ed.lineCount - 1).coerceAtLeast(0))
                                                    ed.setSelection(sl, 0)
                                                    ed.ensureSelectionVisible()
                                                    pendingJump = null
                                                }
                                            }
                                        }
                                    }
                                }.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
                Surface(color = cs.surfaceContainerLow, border = BorderStroke(0.5.dp, cs.outlineVariant.copy(alpha = 0.4f))) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatusChip(activeBuffer.languageId.uppercase(), StatusTone.Info)
                            if (fileSwatches.isNotEmpty()) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                    modifier = Modifier.clickable { showColors = true }.padding(horizontal = 4.dp, vertical = 2.dp),
                                ) {
                                    fileSwatches.take(4).forEach { sw ->
                                        Box(Modifier.size(12.dp).clip(CircleShape).background(Color(sw.argb.toInt())))
                                    }
                                }
                            }
                        }
                        Text(
                            stringResource(R.string.ws_ln_col, cursorLine, cursorCol),
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = cs.onSurfaceVariant,
                        )
                    }
                }
                Surface(color = cs.surfaceContainer) {
                    Column(Modifier.padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            editorSettings.actionBarItems.forEach { act ->
                                Surface(
                                    shape = CircleShape,
                                    color = cs.surfaceContainerHigh,
                                    onClick = { runEditorAction(act) },
                                ) {
                                    Text(
                                        editorActionLabel(act),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Medium,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    )
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            listOf("{", "}", "(", ")", "[", "]", ";", "\"", "'", "=", "<", ">", ".", "/", ":", "->").forEach { sym ->
                                Surface(
                                    shape = MaterialTheme.shapes.small,
                                    color = cs.surfaceContainerLow,
                                    onClick = { editorRef?.commitText(sym) },
                                ) {
                                    Text(
                                        sym,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.SemiBold,
                                        style = MaterialTheme.typography.labelMedium,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Draggable build / log panel
            BuildBottomPanel(
                project = project,
                buildState = buildState,
                selectedTab = buildPanelTab,
                expanded = buildPanelExpanded,
                panelHeight = buildPanelHeight,
                onSelectTab = { buildPanelTab = it },
                onToggleExpanded = { buildPanelExpanded = !buildPanelExpanded },
                onResizeBy = { delta -> buildPanelHeight = (buildPanelHeight + delta).coerceIn(140.dp, 460.dp) },
                onJumpToProblem = { prob ->
                    val f = File(prob.file)
                    if (f.isFile) {
                        openFile(f.absolutePath)
                        pendingJump = Triple(f.absolutePath, (prob.line - 1).coerceAtLeast(0), (prob.col - 1).coerceAtLeast(0))
                        if (activePath == f.absolutePath) {
                            editorRef?.let { ed ->
                                val safeLine = (prob.line - 1).coerceIn(0, (ed.lineCount - 1).coerceAtLeast(0))
                                val safeCol = (prob.col - 1).coerceIn(0, ed.text.getColumnCount(safeLine))
                                ed.setSelection(safeLine, safeCol)
                                ed.ensureSelectionVisible()
                                pendingJump = null
                            }
                        }
                    }
                },
                onAskAi = { prompt -> onOpenAgent(prompt) },
            )
        }
    }

    if (showTaskSheet) {
        RunGradleTaskSheet(
            project = project,
            settings = appSettings,
            buildState = buildState,
            onUpdateSettings = onUpdateSettings,
            onRun = { cmd, rebuild ->
                buildPanelExpanded = true
                buildPanelTab = 0
                BuildController.startBuild(context, project, cmd, rebuild, appSettings)
            },
            onDismiss = { showTaskSheet = false },
        )
    }

    if (showSearchReplace) {
        SearchReplaceSheet(
            project = project,
            onApplied = {
                reloadTree()
                refreshGit()
                tabs.toList().forEach { buf ->
                    if (!buf.isBinary && !buf.isImage && !buf.isTooLarge && File(buf.path).isFile) {
                        val fresh = NativeCore.fileRead(buf.path)
                        if (fresh.ok && !buf.dirty) {
                            buf.content = fresh.content
                            buf.savedSha256 = fresh.sha256
                            if (activePath == buf.path) {
                                suppressChange = true
                                editorRef?.setText(fresh.content)
                                suppressChange = false
                            }
                        }
                    }
                }
            },
            onDismiss = { showSearchReplace = false },
        )
    }

    if (showHistory) {
        HistorySheet(
            project = project,
            activeFilePath = activePath,
            onRestored = { fullPath, content, sha ->
                tabs.find { it.path == fullPath }?.let { b ->
                    b.content = content
                    b.savedSha256 = sha
                    b.dirty = false
                    dirtyTick++
                    if (activePath == fullPath) {
                        suppressChange = true
                        editorRef?.setText(content)
                        suppressChange = false
                    }
                }
                refreshGit()
            },
            onDismiss = { showHistory = false },
        )
    }

    if (showResources) {
        ResourceToolsSheet(project = project, onDismiss = { showResources = false; reloadTree() })
    }

    if (showAddModule) {
        AddModuleSheet(project = project, onCreated = { reloadTree(); refreshGit() }, onDismiss = { showAddModule = false })
    }

    if (showOutline && activeBuffer != null) {
        val curText = editorRef?.text?.toString() ?: activeBuffer.content
        OutlineSheet(
            content = curText,
            langId = activeBuffer.languageId,
            onJumpToLine = { ln ->
                val zl = (ln - 1).coerceAtLeast(0)
                editorRef?.let { ed ->
                    val sl = zl.coerceIn(0, (ed.lineCount - 1).coerceAtLeast(0))
                    ed.setSelection(sl, 0)
                    ed.ensureSelectionVisible()
                }
            },
            onDismiss = { showOutline = false },
        )
    }

    if (showColors && activeBuffer != null) {
        val swatches = remember(activeBuffer.path, activeBuffer.content) { NativeCore.extractColors(activeBuffer.content) }
        ColorSwatchesSheet(
            swatches = swatches,
            onJumpToLine = { ln ->
                val zl = (ln - 1).coerceAtLeast(0)
                editorRef?.let { ed ->
                    val sl = zl.coerceIn(0, (ed.lineCount - 1).coerceAtLeast(0))
                    ed.setSelection(sl, 0)
                    ed.ensureSelectionVisible()
                }
            },
            onDismiss = { showColors = false },
        )
    }

    if (showSnippets && activeBuffer != null) {
        SnippetsSheet(
            langId = activeBuffer.languageId,
            customSnippetsJson = editorSettings.customSnippetsJson,
            onUpdateCustomSnippets = { json -> onUpdateEditorSettings { it.copy(customSnippetsJson = json) } },
            onInsertSnippet = { body ->
                val ed = editorRef ?: return@SnippetsSheet
                val markerIdx = body.indexOf("$0")
                val clean = if (markerIdx >= 0) body.replace("$0", "") else body
                val startLine = ed.cursor.leftLine
                val startCol = ed.cursor.leftColumn
                ed.commitText(clean)
                if (markerIdx >= 0) {
                    val prefix = body.substring(0, markerIdx)
                    val linesBefore = prefix.count { it == '\n' }
                    val targetLine = (startLine + linesBefore).coerceIn(0, (ed.lineCount - 1).coerceAtLeast(0))
                    val targetCol = if (linesBefore == 0) startCol + prefix.length else prefix.substringAfterLast('\n').length
                    ed.setSelection(targetLine, targetCol.coerceIn(0, ed.text.getColumnCount(targetLine)))
                    ed.ensureSelectionVisible()
                }
            },
            onDismiss = { showSnippets = false },
        )
    }

    lspCompletions?.let { items ->
        LspCompletionDialog(
            items = items,
            onPick = { text -> editorRef?.commitText(text) },
            onDismiss = { lspCompletions = null },
        )
    }

    if (showLspRename && activeBuffer != null) {
        LspRenameDialog(
            onSubmit = { newName ->
                scope.launch(Dispatchers.IO) {
                    val res = NativeCore.lspRename(activeBuffer.path, (cursorLine - 1).coerceAtLeast(0), (cursorCol - 1).coerceAtLeast(0), newName)
                    withContext(Dispatchers.Main) {
                        if (res.ok) {
                            Toast.makeText(context, context.getString(R.string.p7_lsp_renamed, res.filesModified, res.editsApplied), Toast.LENGTH_SHORT).show()
                            val fresh = NativeCore.fileRead(activeBuffer.path)
                            if (fresh.ok) {
                                activeBuffer.content = fresh.content
                                activeBuffer.savedSha256 = fresh.sha256
                                activeBuffer.dirty = false
                                dirtyTick++
                                suppressChange = true
                                editorRef?.setText(fresh.content)
                                suppressChange = false
                            }
                        } else {
                            Toast.makeText(context, res.error ?: "Rename failed", Toast.LENGTH_LONG).show()
                        }
                    }
                }
            },
            onDismiss = { showLspRename = false },
        )
    }

    pendingArtifact?.let { art ->
        ApkReadyDialog(
            artifact = art,
            style = appSettings.apkDialogStyle,
            onDismiss = { BuildController.dismissArtifact() },
        )
    }
}
