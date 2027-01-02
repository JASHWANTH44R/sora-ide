package com.sora.ide

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AgentLibraryScreen(
    projectPath: String = "",
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tab by remember { mutableIntStateOf(0) }
    var instructions by remember { mutableStateOf("") }
    var memories by remember { mutableStateOf<List<AgentMemoryEntry>>(emptyList()) }
    var skills by remember { mutableStateOf<List<AgentSkillEntry>>(emptyList()) }
    var editMemory by remember { mutableStateOf<AgentMemoryEntry?>(null) }
    var showNewMemory by remember { mutableStateOf(false) }
    var editSkill by remember { mutableStateOf<AgentSkillEntry?>(null) }
    var showNewSkill by remember { mutableStateOf(false) }
    var zipPreview by remember { mutableStateOf<Pair<String, SkillZipPreview>?>(null) }

    fun reloadAll() {
        scope.launch {
            val (ins, mem, sk) = withContext(Dispatchers.IO) {
                Triple(
                    NativeCore.agentInstructionsGet(),
                    NativeCore.agentMemoryList(),
                    NativeCore.agentSkillsList(projectPath),
                )
            }
            instructions = ins
            memories = mem
            skills = sk
        }
    }

    val zipPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val previewPair = withContext(Dispatchers.IO) {
                runCatching {
                    val tmp = File(context.cacheDir, "skill_import_${System.currentTimeMillis()}.zip")
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        tmp.outputStream().use { out -> input.copyTo(out) }
                    }
                    tmp.absolutePath to NativeCore.agentSkillPreviewZip(tmp.absolutePath)
                }.getOrNull()
            }
            if (previewPair != null) zipPreview = previewPair
        }
    }

    LaunchedEffect(Unit) { reloadAll() }

    if (showNewMemory || editMemory != null) {
        val target = editMemory
        var title by remember(target) { mutableStateOf(target?.title.orEmpty()) }
        var content by remember(target) { mutableStateOf(target?.content.orEmpty()) }
        AlertDialog(
            onDismissRequest = { showNewMemory = false; editMemory = null },
            title = { Text(stringResource(R.string.agent_mem_add)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(title, { title = it }, label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(content, { content = it }, label = { Text("Content") }, minLines = 3, maxLines = 8, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(enabled = title.isNotBlank() && content.isNotBlank(), onClick = {
                    val id = target?.id.orEmpty()
                    showNewMemory = false; editMemory = null
                    scope.launch {
                        withContext(Dispatchers.IO) { NativeCore.agentMemorySave(id, title, content) }
                        reloadAll()
                    }
                }) { Text(stringResource(R.string.ws_save)) }
            },
            dismissButton = { TextButton(onClick = { showNewMemory = false; editMemory = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    if (showNewSkill || editSkill != null) {
        val target = editSkill
        var name by remember(target) { mutableStateOf(target?.name.orEmpty()) }
        var desc by remember(target) { mutableStateOf(target?.description.orEmpty()) }
        var body by remember(target) { mutableStateOf(target?.content.orEmpty()) }
        AlertDialog(
            onDismissRequest = { showNewSkill = false; editSkill = null },
            title = { Text(stringResource(R.string.agent_skill_add)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(desc, { desc = it }, label = { Text("Description") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(body, { body = it }, label = { Text("SKILL.md") }, minLines = 5, maxLines = 10, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(enabled = name.isNotBlank() && body.isNotBlank(), onClick = {
                    showNewSkill = false; editSkill = null
                    scope.launch {
                        withContext(Dispatchers.IO) { NativeCore.agentSkillSave(name, desc, body, projectPath) }
                        reloadAll()
                    }
                }) { Text(stringResource(R.string.ws_save)) }
            },
            dismissButton = { TextButton(onClick = { showNewSkill = false; editSkill = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    zipPreview?.let { (zipPath, preview) ->
        AlertDialog(
            onDismissRequest = { File(zipPath).delete(); zipPreview = null },
            icon = { Icon(Icons.Rounded.Warning, null) },
            title = { Text(preview.skillName.ifBlank { stringResource(R.string.agent_skill_zip) }) },
            text = {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    BannerCard(
                        title = stringResource(R.string.agent_skill_zip_warning),
                        body = preview.warnings.joinToString("\n").ifBlank { preview.error.orEmpty() },
                        tone = StatusTone.Warning,
                        icon = Icons.Rounded.Warning,
                    )
                    if (preview.files.isNotEmpty()) {
                        Text(preview.files.joinToString("\n"), style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace)
                    }
                    if (preview.skillMdPreview.isNotBlank()) {
                        ConsoleLogBox(text = preview.skillMdPreview.take(2000), emptyText = "")
                    }
                }
            },
            confirmButton = {
                Button(enabled = preview.ok, onClick = {
                    zipPreview = null
                    scope.launch {
                        val res = withContext(Dispatchers.IO) { NativeCore.agentSkillInstallZip(zipPath, projectPath) }
                        File(zipPath).delete()
                        res.onSuccess {
                            Toast.makeText(context, "Installed ${it.name}", Toast.LENGTH_SHORT).show()
                            reloadAll()
                        }.onFailure {
                            Toast.makeText(context, it.message ?: "Install failed", Toast.LENGTH_LONG).show()
                        }
                    }
                }) { Text("Install") }
            },
            dismissButton = {
                TextButton(onClick = { File(zipPath).delete(); zipPreview = null }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    ResponsiveColumn(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(SoraTokens.ScreenPadding),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(SoraTokens.CardGap)) {
            SoraTopBar(
                title = stringResource(R.string.agent_library_title),
                subtitle = stringResource(R.string.agent_library_desc),
                onBack = onBack,
            )

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricStatTile(
                    label = stringResource(R.string.agent_lib_instructions),
                    value = stringResource(if (instructions.isNotBlank()) R.string.agent_lib_set else R.string.agent_lib_empty),
                    icon = Icons.Rounded.Edit,
                    accent = MaterialTheme.colorScheme.primary,
                    selected = tab == 0,
                    onClick = { tab = 0 },
                    modifier = Modifier.weight(1f),
                )
                MetricStatTile(
                    label = stringResource(R.string.agent_tab_memory),
                    value = "${memories.size}",
                    icon = Icons.Rounded.Bookmark,
                    accent = androidx.compose.ui.graphics.Color(0xFF0F766E),
                    selected = tab == 1,
                    onClick = { tab = 1 },
                    modifier = Modifier.weight(1f),
                )
                MetricStatTile(
                    label = stringResource(R.string.agent_tab_skills),
                    value = "${skills.size}",
                    icon = Icons.Rounded.Extension,
                    accent = androidx.compose.ui.graphics.Color(0xFF7C3AED),
                    selected = tab == 2,
                    onClick = { tab = 2 },
                    modifier = Modifier.weight(1f),
                )
            }

            ConnectedChoiceGroup(
                options = listOf(
                    0 to stringResource(R.string.agent_tab_instructions),
                    1 to stringResource(R.string.agent_tab_memory),
                    2 to stringResource(R.string.agent_tab_skills),
                ),
                selected = tab,
                onSelect = { tab = it },
            )

            when (tab) {
                0 -> {
                    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = instructions,
                                onValueChange = { instructions = it },
                                placeholder = { Text(stringResource(R.string.agent_instr_hint)) },
                                minLines = 8,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Button(
                                onClick = {
                                    scope.launch {
                                        withContext(Dispatchers.IO) { NativeCore.agentInstructionsSet(instructions) }
                                        Toast.makeText(context, context.getString(R.string.ws_saved), Toast.LENGTH_SHORT).show()
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text(stringResource(R.string.ws_save)) }
                        }
                    }
                }
                1 -> {
                    Button(onClick = { showNewMemory = true }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.agent_mem_add))
                    }
                    if (memories.isEmpty()) {
                        EmptyStateCard(Icons.Rounded.Bookmark, stringResource(R.string.agent_mem_empty), "Save notes, coding conventions, or project reminders.")
                    } else {
                        memories.forEach { m ->
                            Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
                                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.Top) {
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(m.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                        Text(m.content, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    IconButton(onClick = { editMemory = m }) { Icon(Icons.Rounded.Edit, null, Modifier.size(18.dp)) }
                                    IconButton(onClick = {
                                        scope.launch {
                                            withContext(Dispatchers.IO) { NativeCore.agentMemoryDelete(m.id) }
                                            reloadAll()
                                        }
                                    }) { Icon(Icons.Rounded.Delete, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.error) }
                                }
                            }
                        }
                    }
                }
                else -> {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { showNewSkill = true }) {
                            Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.agent_skill_add))
                        }
                        OutlinedButton(onClick = { zipPicker.launch(arrayOf("application/zip", "application/x-zip-compressed", "*/*")) }) {
                            Icon(Icons.Rounded.Archive, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.agent_skill_zip))
                        }
                    }
                    skills.forEach { sk ->
                        Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
                                        Icon(Icons.Rounded.Extension, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                                        Text(sk.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                    }
                                    StatusChip(sk.scope, if (sk.scope == "project") StatusTone.Info else if (sk.scope == "starter") StatusTone.Success else StatusTone.Neutral)
                                }
                                Text(sk.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if (sk.scope != "starter") {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                        TextButton(onClick = { editSkill = sk }) { Text(stringResource(R.string.agent_edit)) }
                                        TextButton(onClick = {
                                            scope.launch {
                                                withContext(Dispatchers.IO) { NativeCore.agentSkillDelete(sk.name, sk.scope, projectPath) }
                                                reloadAll()
                                            }
                                        }) { Text(stringResource(R.string.agent_delete), color = MaterialTheme.colorScheme.error) }
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
    }
}
