package com.sora.ide

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Difference
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AgentChatScreen(
    project: ProjectRecord,
    appSettings: AppSettings,
    initialPrompt: String? = null,
    onConsumeInitialPrompt: () -> Unit = {},
    onOpenSettings: () -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenReview: () -> Unit,
    onOpenVisual: (AgentVisual) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val turn by AgentController.turn.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()

    var agentSettings by remember { mutableStateOf(AgentSettings()) }
    var session by remember { mutableStateOf<AgentSession?>(null) }
    var sessions by remember { mutableStateOf<List<AgentSessionSummary>>(emptyList()) }
    var changeCount by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    var inputText by remember { mutableStateOf("") }
    var attachments by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) } // path to label
    var showHistory by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var showFilePicker by remember { mutableStateOf(false) }
    var showTodos by remember { mutableStateOf(true) }
    var historyQuery by remember { mutableStateOf("") }
    var renameTarget by remember { mutableStateOf<AgentSessionSummary?>(null) }
    var editMsgTarget by remember { mutableStateOf<AgentChatMessage?>(null) }
    var planFeedback by remember { mutableStateOf("") }

    fun refreshSession() {
        val sid = session?.id ?: return
        scope.launch {
            val loaded = withContext(Dispatchers.IO) { NativeCore.agentSessionLoad(sid).getOrNull() }
            val cnt = withContext(Dispatchers.IO) { NativeCore.agentChangesList(project.path).count { it.status == "pending" || it.status == "partial" } }
            if (loaded != null) session = loaded
            changeCount = cnt
        }
    }

    fun loadSessionsList(q: String = historyQuery) {
        scope.launch {
            sessions = withContext(Dispatchers.IO) { NativeCore.agentSessionsList(project.id, q) }
        }
    }

    fun createNewSession(mode: String = "build") {
        scope.launch {
            val res = withContext(Dispatchers.IO) { NativeCore.agentSessionCreate(project.id, project.path, mode) }
            res.onSuccess {
                session = it
                loadSessionsList()
            }
        }
    }

    LaunchedEffect(project.id) {
        agentSettings = withContext(Dispatchers.IO) { NativeCore.agentSettingsGet() }
        val existing = withContext(Dispatchers.IO) { NativeCore.agentSessionsList(project.id) }
        sessions = existing
        changeCount = withContext(Dispatchers.IO) { NativeCore.agentChangesList(project.path).count { it.status == "pending" || it.status == "partial" } }
        val s = if (existing.isNotEmpty()) {
            withContext(Dispatchers.IO) { NativeCore.agentSessionLoad(existing.first().id).getOrNull() }
        } else {
            withContext(Dispatchers.IO) { NativeCore.agentSessionCreate(project.id, project.path, "build").getOrNull() }
        }
        session = s
        if (!initialPrompt.isNullOrBlank()) {
            inputText = initialPrompt
            onConsumeInitialPrompt()
        }
        AgentController.refresh()
    }

    LaunchedEffect(turn.busy, turn.updatedAtMs) {
        refreshSession()
    }

    val fileAttachLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris: List<Uri> ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            val added = withContext(Dispatchers.IO) {
                uris.take(6).mapNotNull { uri ->
                    runCatching {
                        val name = uri.lastPathSegment?.substringAfterLast('/')?.replace(Regex("[^a-zA-Z0-9._-]"), "_") ?: "attach"
                        val dst = File(context.cacheDir, "agent_att_${System.currentTimeMillis()}_$name")
                        context.contentResolver.openInputStream(uri)?.use { inp -> dst.outputStream().use { out -> inp.copyTo(out) } }
                        dst.absolutePath to name
                    }.getOrNull()
                }
            }
            attachments = (attachments + added).distinctBy { it.first }
        }
    }

    fun sendText(raw: String) {
        val trimmed = raw.trim()
        val cur = session ?: return
        if (trimmed.isEmpty() && attachments.isEmpty()) return

        // Handle slash commands locally
        if (trimmed.startsWith("/")) {
            when (trimmed.lowercase().substringBefore(' ')) {
                "/plan" -> {
                    scope.launch {
                        withContext(Dispatchers.IO) { NativeCore.agentSessionSetMode(cur.id, "plan") }.onSuccess { session = it }
                    }
                    inputText = ""; return
                }
                "/build" -> {
                    scope.launch {
                        withContext(Dispatchers.IO) { NativeCore.agentSessionSetMode(cur.id, "build") }.onSuccess { session = it }
                    }
                    inputText = ""; return
                }
                "/compact" -> {
                    scope.launch {
                        withContext(Dispatchers.IO) { NativeCore.agentSessionCompact(cur.id) }.onSuccess { session = it }
                        Toast.makeText(context, "Conversation compacted", Toast.LENGTH_SHORT).show()
                    }
                    inputText = ""; return
                }
                "/review" -> { inputText = ""; onOpenReview(); return }
                "/skills", "/memory" -> { inputText = ""; onOpenLibrary(); return }
                "/settings" -> { inputText = ""; onOpenSettings(); return }
                "/clear" -> { inputText = ""; createNewSession(cur.mode); return }
                "/help" -> {
                    Toast.makeText(context, "/plan /build /compact /review /skills /memory /settings /clear", Toast.LENGTH_LONG).show()
                    inputText = ""; return
                }
            }
        }

        val key = SecretStore.getAiApiKey(context, agentSettings.providerId)
        val attPaths = attachments.map { it.first }
        inputText = ""
        attachments = emptyList()
        AgentController.send(
            context = context,
            sessionId = cur.id,
            projectPath = project.path,
            text = trimmed,
            attachments = attPaths,
            apiKey = key,
            fastProot = appSettings.fastProot,
            onError = { err -> Toast.makeText(context, err, Toast.LENGTH_LONG).show() },
        )
    }

    if (showHistory) {
        AlertDialog(
            onDismissRequest = { showHistory = false },
            title = {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.agent_history))
                    TextButton(onClick = { showHistory = false; createNewSession() }) {
                        Icon(Icons.Rounded.Add, null, Modifier.size(16.dp))
                        Text(stringResource(R.string.agent_new_chat))
                    }
                }
            },
            text = {
                Column(Modifier.fillMaxWidth().heightIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = historyQuery,
                        onValueChange = { historyQuery = it; loadSessionsList(it) },
                        placeholder = { Text(stringResource(R.string.agent_search_chats)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        sessions.forEach { s ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (s.id == session?.id) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier.fillMaxWidth().clickable {
                                    showHistory = false
                                    scope.launch {
                                        withContext(Dispatchers.IO) { NativeCore.agentSessionLoad(s.id) }.onSuccess { session = it }
                                    }
                                },
                            ) {
                                Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(s.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("${s.mode.uppercase()} • ${s.messageCount} msgs", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    IconButton(onClick = {
                                        scope.launch {
                                            withContext(Dispatchers.IO) { NativeCore.agentSessionTogglePin(s.id) }
                                            loadSessionsList()
                                        }
                                    }) { Icon(Icons.Rounded.PushPin, null, Modifier.size(16.dp), tint = if (s.pinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant) }
                                    IconButton(onClick = { renameTarget = s }) { Icon(Icons.Rounded.Edit, null, Modifier.size(16.dp)) }
                                    IconButton(onClick = {
                                        scope.launch {
                                            withContext(Dispatchers.IO) { NativeCore.agentSessionDelete(s.id) }
                                            if (session?.id == s.id) createNewSession()
                                            loadSessionsList()
                                        }
                                    }) { Icon(Icons.Rounded.Delete, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.error) }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showHistory = false }) { Text(stringResource(R.string.close)) } },
        )
    }

    renameTarget?.let { target ->
        var draft by remember(target) { mutableStateOf(target.title) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text(stringResource(R.string.agent_rename)) },
            text = { OutlinedTextField(draft, { draft = it }, singleLine = true, modifier = Modifier.fillMaxWidth()) },
            confirmButton = {
                Button(onClick = {
                    renameTarget = null
                    scope.launch {
                        withContext(Dispatchers.IO) { NativeCore.agentSessionRename(target.id, draft) }.onSuccess {
                            if (session?.id == it.id) session = it
                        }
                        loadSessionsList()
                    }
                }) { Text(stringResource(R.string.ws_save)) }
            },
            dismissButton = { TextButton(onClick = { renameTarget = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    editMsgTarget?.let { target ->
        var draft by remember(target) { mutableStateOf(target.text) }
        AlertDialog(
            onDismissRequest = { editMsgTarget = null },
            title = { Text(stringResource(R.string.agent_edit)) },
            text = { OutlinedTextField(draft, { draft = it }, minLines = 3, maxLines = 8, modifier = Modifier.fillMaxWidth()) },
            confirmButton = {
                Button(onClick = {
                    val sid = session?.id ?: return@Button
                    editMsgTarget = null
                    scope.launch {
                        withContext(Dispatchers.IO) { NativeCore.agentMessageEdit(sid, target.id, draft) }.onSuccess { session = it }
                    }
                }) { Text(stringResource(R.string.ws_save)) }
            },
            dismissButton = { TextButton(onClick = { editMsgTarget = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    if (showFilePicker) {
        val projectFiles = remember(project.path) {
            runCatching {
                File(project.path).walkTopDown()
                    .onEnter { it.name != ".git" && it.name != ".gradle" && it.name != "build" && it.name != ".soraide" }
                    .filter { it.isFile }
                    .take(80)
                    .map { it.relativeTo(File(project.path)).path.replace('\\', '/') }
                    .sorted()
                    .toList()
            }.getOrDefault(emptyList())
        }
        AlertDialog(
            onDismissRequest = { showFilePicker = false },
            title = { Text(stringResource(R.string.agent_pick_file)) },
            text = {
                Column(Modifier.fillMaxWidth().heightIn(max = 320.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    projectFiles.forEach { rel ->
                        Text(
                            "@$rel",
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.fillMaxWidth().clickable {
                                showFilePicker = false
                                inputText = "$inputText @$rel ".trimStart()
                            }.padding(vertical = 8.dp, horizontal = 4.dp),
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showFilePicker = false }) { Text(stringResource(R.string.close)) } },
        )
    }

    val cur = session
    val totalTokens = (cur?.inputTokens ?: 0) + (cur?.outputTokens ?: 0)
    val ctxWindow = agentSettings.contextWindow.coerceAtLeast(1)
    val ctxFraction = (totalTokens.toFloat() / ctxWindow.toFloat()).coerceIn(0f, 1f)

    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SoraTopBar(
            title = cur?.title ?: stringResource(R.string.agent_chat_title),
            subtitle = "${project.name} • ${agentSettings.modelId}",
            onBack = onBack,
            actions = {
                if (changeCount > 0) {
                    TextButton(onClick = onOpenReview) {
                        Icon(Icons.Rounded.Difference, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(3.dp))
                        Text("$changeCount")
                    }
                }
                IconButton(onClick = { createNewSession(cur?.mode ?: "build") }) {
                    Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.agent_new_chat))
                }
                IconButton(onClick = { loadSessionsList(); showHistory = true }) {
                    Icon(Icons.Rounded.History, contentDescription = stringResource(R.string.agent_history))
                }
                Box {
                    IconButton(onClick = { showMenu = true }) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = null)
                    }
                    DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.agent_review)) }, leadingIcon = { Icon(Icons.Rounded.Difference, null) }, onClick = { showMenu = false; onOpenReview() })
                        DropdownMenuItem(text = { Text(stringResource(R.string.agent_library)) }, leadingIcon = { Icon(Icons.AutoMirrored.Rounded.MenuBook, null) }, onClick = { showMenu = false; onOpenLibrary() })
                        DropdownMenuItem(text = { Text(stringResource(R.string.agent_settings)) }, leadingIcon = { Icon(Icons.Rounded.Settings, null) }, onClick = { showMenu = false; onOpenSettings() })
                        DropdownMenuItem(text = { Text(stringResource(R.string.agent_compact)) }, leadingIcon = { Icon(Icons.Rounded.Refresh, null) }, onClick = { showMenu = false; sendText("/compact") })
                    }
                }
            },
        )

        // Quick AI shortcut strip (New chat, Compact, Review, Library, Settings)
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            CompactOutlinedButton(
                text = stringResource(R.string.agent_quick_new),
                icon = Icons.Rounded.Add,
                onClick = { createNewSession(cur?.mode ?: "build") },
            )
            CompactOutlinedButton(
                text = stringResource(R.string.agent_quick_compact),
                icon = Icons.Rounded.Refresh,
                enabled = (cur?.messages?.isNotEmpty() == true) && !turn.busy,
                onClick = { sendText("/compact") },
            )
            CompactOutlinedButton(
                text = if (changeCount > 0) "${stringResource(R.string.agent_quick_review)} ($changeCount)" else stringResource(R.string.agent_quick_review),
                icon = Icons.Rounded.Difference,
                onClick = onOpenReview,
            )
            CompactOutlinedButton(
                text = stringResource(R.string.agent_quick_library),
                icon = Icons.AutoMirrored.Rounded.MenuBook,
                onClick = onOpenLibrary,
            )
            CompactOutlinedButton(
                text = stringResource(R.string.agent_quick_settings),
                icon = Icons.Rounded.Settings,
                onClick = onOpenSettings,
            )
        }

        // Mode & context meter row
        val ctxColor = when {
            ctxFraction >= 0.85f -> MaterialTheme.colorScheme.error
            ctxFraction >= 0.65f -> Color(0xFFD97706)
            else -> MaterialTheme.colorScheme.primary
        }
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Row(Modifier.padding(3.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        val isPlan = cur?.mode == "plan"
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = if (isPlan) MaterialTheme.colorScheme.primary else Color.Transparent,
                            onClick = {
                                val sid = cur?.id ?: return@Surface
                                scope.launch { withContext(Dispatchers.IO) { NativeCore.agentSessionSetMode(sid, "plan") }.onSuccess { session = it } }
                            },
                        ) {
                            Row(
                                Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    Icons.Rounded.AutoAwesome,
                                    null,
                                    Modifier.size(14.dp),
                                    tint = if (isPlan) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    stringResource(R.string.agent_mode_plan),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (isPlan) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isPlan) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = if (!isPlan) MaterialTheme.colorScheme.primary else Color.Transparent,
                            onClick = {
                                val sid = cur?.id ?: return@Surface
                                scope.launch { withContext(Dispatchers.IO) { NativeCore.agentSessionSetMode(sid, "build") }.onSuccess { session = it } }
                            },
                        ) {
                            Row(
                                Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    Icons.Rounded.Build,
                                    null,
                                    Modifier.size(14.dp),
                                    tint = if (!isPlan) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    stringResource(R.string.agent_mode_build),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (!isPlan) FontWeight.Bold else FontWeight.Medium,
                                    color = if (!isPlan) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        stringResource(R.string.agent_tokens_fmt, totalTokens / 1000, ctxWindow / 1000) +
                            if ((cur?.estimatedCostUsd ?: 0.0) > 0.0) " • ${stringResource(R.string.agent_cost_fmt, cur?.estimatedCostUsd ?: 0.0)}" else "",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (ctxFraction >= 0.85f) ctxColor else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    LinearProgressIndicator(
                        progress = { ctxFraction },
                        color = ctxColor,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.width(104.dp).height(6.dp).clip(RoundedCornerShape(50)),
                    )
                }
            }
        }

        // Todo checklist card
        val todos = cur?.todos.orEmpty()
        if (todos.isNotEmpty()) {
            val done = todos.count { it.status == "completed" }
            Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(10.dp)) {
                    Row(Modifier.fillMaxWidth().clickable { showTodos = !showTodos }, horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.agent_todos, done, todos.size), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                        Icon(if (showTodos) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, Modifier.size(18.dp))
                    }
                    AnimatedVisibility(showTodos) {
                        Column(Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            todos.forEach { t ->
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(
                                        Icons.Rounded.CheckCircle,
                                        null,
                                        Modifier.size(14.dp),
                                        tint = if (t.status == "completed") Color(0xFF15803D) else if (t.status == "in_progress") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                    )
                                    Text(t.content, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Main chat feed
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxWidth().weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (cur == null || (cur.messages.isEmpty() && !turn.busy)) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        EmptyStateCard(
                            icon = Icons.Rounded.AutoAwesome,
                            title = stringResource(R.string.agent_empty_title),
                            body = stringResource(R.string.agent_empty_body),
                            actionLabel = stringResource(R.string.agent_settings),
                            onAction = onOpenSettings,
                        )
                        val starters = listOf(
                            stringResource(R.string.agent_starter_explain),
                            stringResource(R.string.agent_starter_build),
                            stringResource(R.string.agent_starter_a11y),
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                stringResource(R.string.agent_starter_label).uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(start = 4.dp),
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                starters.forEach { prompt ->
                                    FilterChip(
                                        selected = false,
                                        onClick = {
                                            val isLocal = agentSettings.baseUrl.contains("localhost", ignoreCase = true) ||
                                                agentSettings.baseUrl.contains("127.0.0.1")
                                            if (SecretStore.hasAiApiKey(context, agentSettings.providerId) || isLocal) {
                                                sendText(prompt)
                                            } else {
                                                inputText = prompt
                                            }
                                        },
                                        leadingIcon = { Icon(Icons.Rounded.AutoAwesome, null, Modifier.size(15.dp)) },
                                        label = { Text(prompt) },
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                items(cur.messages, key = { it.id }) { msg ->
                    ChatMessageCard(
                        msg = msg,
                        onCopy = { ShareUtils.copyText(context, "sora-ai-msg", msg.text) },
                        onEdit = { editMsgTarget = msg },
                        onResend = { sendText(msg.text) },
                        onDelete = {
                            scope.launch {
                                withContext(Dispatchers.IO) { NativeCore.agentMessageDelete(cur.id, msg.id) }.onSuccess { session = it }
                            }
                        },
                    )
                }
            }

            // Native visuals emitted in this session
            cur?.visuals?.takeIf { it.isNotEmpty() }?.let { visList ->
                item {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        visList.forEach { v ->
                            OutlinedButton(onClick = { onOpenVisual(v) }) {
                                Icon(Icons.Rounded.Visibility, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("${v.kind.uppercase()}: ${v.title}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }

            // Active streaming bubble
            if (turn.busy && turn.sessionId == cur?.id) {
                item {
                    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                                Text(turn.statusLine.ifBlank { "Thinking…" }, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                            }
                            if (turn.streamingReasoning.isNotBlank()) {
                                Text(turn.streamingReasoning, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, fontFamily = FontFamily.Monospace)
                            }
                            if (turn.streamingText.isNotBlank()) {
                                MarkdownMessageBody(turn.streamingText)
                            }
                        }
                    }
                }
            }

            turn.error?.let { err ->
                item {
                    BannerCard(stringResource(R.string.status_error), err, StatusTone.Error)
                }
            }

            // Permission prompt card
            val perm = turn.waitingPermission ?: cur?.pendingPermission
            if (perm != null) {
                item {
                    BannerCard(
                        title = stringResource(R.string.agent_perm_title),
                        body = "${perm.summary}\n${perm.detail}",
                        tone = StatusTone.Warning,
                        action = {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = { AgentController.answerPermission(context, "allow") { Toast.makeText(context, it, Toast.LENGTH_LONG).show() } }) {
                                    Text(stringResource(R.string.agent_allow))
                                }
                                OutlinedButton(onClick = { AgentController.answerPermission(context, "always") { Toast.makeText(context, it, Toast.LENGTH_LONG).show() } }) {
                                    Text(stringResource(R.string.agent_always))
                                }
                                OutlinedButton(
                                    onClick = { AgentController.answerPermission(context, "deny") { Toast.makeText(context, it, Toast.LENGTH_LONG).show() } },
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                ) {
                                    Text(stringResource(R.string.agent_deny))
                                }
                            }
                        },
                    )
                }
            }

            // Plan approval card
            val plan = cur?.pendingPlan?.takeIf { it.status == "pending" }
            if (plan != null) {
                item {
                    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(plan.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            MarkdownMessageBody(plan.markdown)
                            OutlinedTextField(
                                value = planFeedback,
                                onValueChange = { planFeedback = it },
                                placeholder = { Text(stringResource(R.string.agent_plan_feedback_hint)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = {
                                    val key = SecretStore.getAiApiKey(context, agentSettings.providerId)
                                    val fb = planFeedback; planFeedback = ""
                                    AgentController.respondPlan(context, cur.id, project.path, true, fb, key, appSettings.fastProot)
                                }) {
                                    Icon(Icons.Rounded.Build, null, Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(stringResource(R.string.agent_plan_approve))
                                }
                                OutlinedButton(onClick = {
                                    val key = SecretStore.getAiApiKey(context, agentSettings.providerId)
                                    val fb = planFeedback; planFeedback = ""
                                    AgentController.respondPlan(context, cur.id, project.path, false, fb, key, appSettings.fastProot)
                                }) { Text(stringResource(R.string.agent_plan_revise)) }
                            }
                        }
                    }
                }
            }

            // Ask user card
            val question = cur?.pendingQuestion
            if (question != null) {
                item {
                    BannerCard(
                        title = question.question,
                        body = if (question.options.isEmpty()) "Reply below to continue." else "Choose an option:",
                        tone = StatusTone.Info,
                        action = {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                question.options.forEach { opt ->
                                    OutlinedButton(onClick = { sendText(opt) }) { Text(opt) }
                                }
                            }
                        },
                    )
                }
            }
        }

        // Attachment pills
        if (attachments.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                attachments.forEach { (path, label) ->
                    Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
                        Row(Modifier.padding(start = 8.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            IconButton(onClick = { attachments = attachments.filterNot { it.first == path } }, modifier = Modifier.size(20.dp)) {
                                Icon(Icons.Rounded.Close, null, Modifier.size(12.dp))
                            }
                        }
                    }
                }
            }
        }

        // Slash command chips while typing "/"
        if (inputText.startsWith("/") && !inputText.contains(" ")) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("/plan", "/build", "/compact", "/review", "/skills", "/memory", "/settings", "/clear", "/help").forEach { cmd ->
                    FilterChip(
                        selected = false,
                        onClick = { sendText(cmd) },
                        label = { Text(cmd, style = MaterialTheme.typography.labelMedium, maxLines = 1) },
                        modifier = Modifier.heightIn(min = SoraTokens.ChipMinHeight),
                    )
                }
            }
        }

        // Composer bar
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            IconButton(onClick = { fileAttachLauncher.launch(arrayOf("*/*")) }) {
                Icon(Icons.Rounded.AttachFile, contentDescription = stringResource(R.string.agent_attach))
            }
            TextButton(onClick = { showFilePicker = true }, modifier = Modifier.heightIn(min = 40.dp)) { Text("@") }
            OutlinedTextField(
                value = inputText,
                onValueChange = { inputText = it },
                placeholder = { Text(stringResource(R.string.agent_input_hint), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                maxLines = 4,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(20.dp),
            )
            if (turn.busy) {
                IconButton(onClick = { AgentController.stop() }) {
                    Icon(Icons.Rounded.Stop, contentDescription = stringResource(R.string.agent_stop), tint = MaterialTheme.colorScheme.error)
                }
            } else {
                IconButton(onClick = { sendText(inputText) }) {
                    Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = stringResource(R.string.agent_send), tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

@Composable
private fun ChatMessageCard(
    msg: AgentChatMessage,
    onCopy: () -> Unit,
    onEdit: () -> Unit,
    onResend: () -> Unit,
    onDelete: () -> Unit,
) {
    val isUser = msg.role == "user"
    val isSys = msg.role == "system"
    var showReasoning by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = when {
            isUser -> MaterialTheme.colorScheme.primaryContainer
            isSys -> MaterialTheme.colorScheme.surfaceContainerHighest
            else -> MaterialTheme.colorScheme.surfaceContainer
        },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(
                    when {
                        isUser -> "You"
                        isSys -> "Summary"
                        else -> "sora.ide"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    IconButton(onClick = onCopy, modifier = Modifier.size(26.dp)) { Icon(Icons.Rounded.ContentCopy, null, Modifier.size(14.dp)) }
                    if (isUser) {
                        IconButton(onClick = onEdit, modifier = Modifier.size(26.dp)) { Icon(Icons.Rounded.Edit, null, Modifier.size(14.dp)) }
                        IconButton(onClick = onResend, modifier = Modifier.size(26.dp)) { Icon(Icons.Rounded.Refresh, null, Modifier.size(14.dp)) }
                    }
                    IconButton(onClick = onDelete, modifier = Modifier.size(26.dp)) { Icon(Icons.Rounded.Delete, null, Modifier.size(14.dp)) }
                }
            }

            if (msg.reasoning.isNotBlank()) {
                Row(Modifier.clickable { showReasoning = !showReasoning }, verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.agent_reasoning), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    Icon(if (showReasoning) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                }
                AnimatedVisibility(showReasoning) {
                    Text(msg.reasoning, style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            if (msg.attachments.isNotEmpty()) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    msg.attachments.forEach { a -> StatusChip(a.name, StatusTone.Neutral) }
                }
            }

            if (msg.text.isNotBlank()) {
                MarkdownMessageBody(msg.text)
            }

            msg.toolSteps.forEach { step ->
                ToolStepRow(step)
            }
        }
    }
}

@Composable
private fun ToolStepRow(step: AgentToolStep) {
    var expanded by remember { mutableStateOf(false) }
    val tone = when (step.status) {
        "done" -> StatusTone.Success
        "denied" -> StatusTone.Warning
        "error" -> StatusTone.Error
        "waiting_permission" -> StatusTone.Warning
        else -> StatusTone.Info
    }
    Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.clickable { expanded = !expanded }.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(step.toolName, style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (step.durationMs > 0L) Text("${step.durationMs}ms", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    StatusChip(step.status, tone)
                }
            }
            AnimatedVisibility(expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    Text(step.argsJson, style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (step.output.isNotBlank()) {
                        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Color(0xFF0F172A)).padding(8.dp)) {
                            Text(step.output.take(2000), color = Color(0xFFE2E8F0), style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MarkdownMessageBody(text: String) {
    val parts = remember(text) { text.split("```") }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        parts.forEachIndexed { idx, part ->
            if (idx % 2 == 1) {
                val code = part.substringAfter('\n', part).trimEnd()
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF0F172A))
                        .horizontalScroll(rememberScrollState())
                        .padding(10.dp),
                ) {
                    Text(code, color = Color(0xFFE2E8F0), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                }
            } else {
                part.trim().lines().forEach { line ->
                    val trimmed = line.trim()
                    if (trimmed.isNotEmpty()) {
                        when {
                            trimmed.startsWith("### ") -> Text(trimmed.drop(4), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            trimmed.startsWith("## ") -> Text(trimmed.drop(3), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            trimmed.startsWith("# ") -> Text(trimmed.drop(2), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            else -> Text(trimmed, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }
    }
}
