package com.sora.ide

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Difference
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun DrawerSearchTab(
    project: ProjectRecord,
    onJumpToHit: (fullPath: String, line: Int) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var hits by remember { mutableStateOf<List<SearchHit>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }

    LaunchedEffect(query) {
        if (query.trim().length < 2) {
            hits = emptyList()
            return@LaunchedEffect
        }
        searching = true
        val res = withContext(Dispatchers.IO) { NativeCore.projectSearchText(project.path, query, 80) }
        hits = res
        searching = false
    }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text(stringResource(R.string.search_hint)) },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { query = "" }, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.clear), modifier = Modifier.size(16.dp))
                    }
                }
            },
            singleLine = true,
            shape = MaterialTheme.shapes.small,
            modifier = Modifier.fillMaxWidth(),
        )
        if (searching) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
        } else if (query.trim().length < 2) {
            Text(stringResource(R.string.search_empty), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else if (hits.isEmpty()) {
            Text(stringResource(R.string.search_no_hits), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                hits.forEach { hit ->
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        onClick = { scope.launch { onJumpToHit(File(project.path, hit.file).absolutePath, hit.line) } },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                "${hit.file}:${hit.line}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                hit.snippet,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DrawerGitTab(
    project: ProjectRecord,
    fastProot: Boolean,
    status: GitStatusReport,
    onStatusChanged: (GitStatusReport) -> Unit,
    onRefresh: () -> Unit,
    onFileReverted: (fullPath: String) -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val cs = MaterialTheme.colorScheme

    var commitMsg by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var diffModal by remember { mutableStateOf<Pair<String, String>?>(null) }
    var discardTarget by remember { mutableStateOf<GitFileChange?>(null) }
    var branchMenu by remember { mutableStateOf(false) }
    var newBranchDialog by remember { mutableStateOf(false) }
    var showGitSettings by remember { mutableStateOf(false) }

    diffModal?.let { (path, diff) ->
        AlertDialog(
            onDismissRequest = { diffModal = null },
            title = { Text(stringResource(R.string.git_diff_title, path), maxLines = 1, overflow = TextOverflow.Ellipsis) },
            text = {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(340.dp)
                        .background(Color(0xFF0A0F1C), RoundedCornerShape(10.dp))
                        .verticalScroll(rememberScrollState())
                        .horizontalScroll(rememberScrollState())
                        .padding(10.dp),
                ) {
                    Column {
                        val lines = diff.lines()
                        if (diff.isBlank()) {
                            Text(stringResource(R.string.git_diff_empty), color = Color(0xFF94A3B8), fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                        } else {
                            lines.forEach { line ->
                                val bg = when {
                                    line.startsWith("+") && !line.startsWith("+++") -> Color(0x3316A34A)
                                    line.startsWith("-") && !line.startsWith("---") -> Color(0x33DC2626)
                                    else -> Color.Transparent
                                }
                                val fg = when {
                                    line.startsWith("+") && !line.startsWith("+++") -> Color(0xFF86EFAC)
                                    line.startsWith("-") && !line.startsWith("---") -> Color(0xFFFCA5A5)
                                    line.startsWith("@@") -> Color(0xFF93C5FD)
                                    else -> Color(0xFFD6E2FF)
                                }
                                Text(
                                    line,
                                    color = fg,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    modifier = Modifier.background(bg).padding(horizontal = 4.dp),
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { diffModal = null }) { Text(stringResource(R.string.close)) } },
        )
    }

    discardTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { discardTarget = null },
            title = { Text(stringResource(R.string.git_discard_title, target.path)) },
            text = { Text(stringResource(R.string.git_discard_body)) },
            confirmButton = {
                Button(onClick = {
                    discardTarget = null
                    busy = true
                    scope.launch(Dispatchers.IO) {
                        val res = NativeCore.gitDiscard(project.path, target.path, target.untracked, fastProot)
                        withContext(Dispatchers.Main) {
                            busy = false
                            res.onSuccess { (st, _) ->
                                onStatusChanged(st)
                                onFileReverted(File(project.path, target.path).absolutePath)
                                Toast.makeText(context, R.string.git_discard_saved, Toast.LENGTH_SHORT).show()
                            }.onFailure { errorMsg = it.message }
                        }
                    }
                }) { Text(stringResource(R.string.git_discard)) }
            },
            dismissButton = { TextButton(onClick = { discardTarget = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    if (newBranchDialog) {
        var bName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { newBranchDialog = false },
            title = { Text(stringResource(R.string.git_new_branch)) },
            text = { OutlinedTextField(bName, { bName = it }, singleLine = true, modifier = Modifier.fillMaxWidth()) },
            confirmButton = {
                Button(onClick = {
                    newBranchDialog = false
                    busy = true
                    scope.launch(Dispatchers.IO) {
                        val res = NativeCore.gitCreateBranch(project.path, bName, fastProot)
                        withContext(Dispatchers.Main) {
                            busy = false
                            res.onSuccess(onStatusChanged).onFailure { errorMsg = it.message }
                        }
                    }
                }) { Text(stringResource(R.string.confirm)) }
            },
            dismissButton = { TextButton(onClick = { newBranchDialog = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    if (showGitSettings) {
        var name by remember(status.authorName) { mutableStateOf(status.authorName) }
        var email by remember(status.authorEmail) { mutableStateOf(status.authorEmail) }
        var remote by remember(status.remoteUrl) { mutableStateOf(status.remoteUrl) }
        var pat by remember { mutableStateOf("") }
        var hasToken by remember { mutableStateOf(SecretStore.hasGithubToken(context)) }

        AlertDialog(
            onDismissRequest = { showGitSettings = false },
            title = { Text(stringResource(R.string.git_settings)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.git_author_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(email, { email = it }, label = { Text(stringResource(R.string.git_author_email)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(remote, { remote = it }, label = { Text(stringResource(R.string.git_remote_url)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    if (hasToken) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            StatusChip(stringResource(R.string.git_token_saved), StatusTone.Success)
                            TextButton(onClick = { SecretStore.clearGithubToken(context); hasToken = false }) { Text(stringResource(R.string.clear)) }
                        }
                    }
                    OutlinedTextField(
                        pat,
                        { pat = it },
                        label = { Text(stringResource(R.string.git_token_label)) },
                        placeholder = { Text(stringResource(R.string.git_token_hint)) },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    showGitSettings = false
                    if (pat.isNotBlank()) SecretStore.setGithubToken(context, pat)
                    scope.launch(Dispatchers.IO) {
                        NativeCore.gitSetAuthor(project.path, name, email, fastProot)
                        if (remote.isNotBlank()) NativeCore.gitSetRemote(project.path, remote, fastProot)
                        val refreshed = NativeCore.gitStatus(project.path, fastProot)
                        withContext(Dispatchers.Main) { onStatusChanged(refreshed) }
                    }
                }) { Text(stringResource(R.string.git_save_config)) }
            },
            dismissButton = { TextButton(onClick = { showGitSettings = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!status.isRepo) {
            if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            errorMsg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = cs.error) }
            EmptyStateCard(
                icon = Icons.Rounded.Difference,
                title = stringResource(R.string.git_not_repo_title),
                body = stringResource(R.string.git_not_repo_body),
                actionLabel = stringResource(R.string.git_init),
                onAction = {
                    busy = true
                    errorMsg = null
                    scope.launch(Dispatchers.IO) {
                        val res = NativeCore.gitInit(project.path, fastProot)
                        withContext(Dispatchers.Main) {
                            busy = false
                            res.onSuccess(onStatusChanged).onFailure { errorMsg = it.message }
                        }
                    }
                },
            )
            return@Column
        }

        // Branch switcher + actions
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Box(Modifier.weight(1f)) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = cs.primaryContainer,
                    onClick = { branchMenu = true },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        "${stringResource(R.string.git_branch)}: ${status.branch.ifBlank { "HEAD" }}",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = cs.onPrimaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    )
                }
                DropdownMenu(expanded = branchMenu, onDismissRequest = { branchMenu = false }) {
                    status.branches.forEach { br ->
                        DropdownMenuItem(text = { Text(br) }, onClick = {
                            branchMenu = false
                            scope.launch(Dispatchers.IO) {
                                val res = NativeCore.gitSwitchBranch(project.path, br, fastProot)
                                withContext(Dispatchers.Main) { res.onSuccess(onStatusChanged).onFailure { errorMsg = it.message } }
                            }
                        })
                    }
                    HorizontalDivider()
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                        text = { Text(stringResource(R.string.git_new_branch)) },
                        onClick = { branchMenu = false; newBranchDialog = true },
                    )
                }
            }
            IconButton(onClick = onRefresh, modifier = Modifier.size(32.dp)) { Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp)) }
            IconButton(onClick = { showGitSettings = true }, modifier = Modifier.size(32.dp)) { Icon(Icons.Rounded.Settings, contentDescription = stringResource(R.string.git_settings), modifier = Modifier.size(18.dp)) }
        }

        errorMsg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = cs.error) }
        if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)

        // Commit box
        OutlinedTextField(
            value = commitMsg,
            onValueChange = { commitMsg = it },
            placeholder = { Text(stringResource(R.string.git_commit_hint)) },
            maxLines = 2,
            shape = MaterialTheme.shapes.small,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(
                enabled = !busy && commitMsg.isNotBlank(),
                onClick = {
                    busy = true; errorMsg = null
                    scope.launch(Dispatchers.IO) {
                        val res = NativeCore.gitCommit(project.path, commitMsg, status.authorName, status.authorEmail, fastProot)
                        withContext(Dispatchers.Main) {
                            busy = false
                            res.onSuccess { commitMsg = ""; onStatusChanged(it) }.onFailure { errorMsg = it.message }
                        }
                    }
                },
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
            ) { Text(stringResource(R.string.git_commit), maxLines = 1) }
            Button(
                enabled = !busy && commitMsg.isNotBlank(),
                onClick = {
                    busy = true; errorMsg = null
                    val tok = SecretStore.getGithubToken(context)
                    scope.launch(Dispatchers.IO) {
                        val cRes = NativeCore.gitCommit(project.path, commitMsg, status.authorName, status.authorEmail, fastProot)
                        if (cRes.isFailure) {
                            withContext(Dispatchers.Main) { busy = false; errorMsg = cRes.exceptionOrNull()?.message }
                            return@launch
                        }
                        val stAfter = cRes.getOrThrow()
                        val pRes = NativeCore.gitPush(project.path, tok, fastProot)
                        withContext(Dispatchers.Main) {
                            busy = false
                            commitMsg = ""
                            onStatusChanged(stAfter)
                            pRes.onSuccess { Toast.makeText(context, R.string.git_push_ok, Toast.LENGTH_SHORT).show() }
                                .onFailure { errorMsg = it.message }
                        }
                    }
                },
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
            ) { Text(stringResource(R.string.git_commit_push), maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }

        // Stage / Unstage all
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(
                enabled = !busy && status.changes.isNotEmpty(),
                onClick = {
                    scope.launch(Dispatchers.IO) {
                        val r = NativeCore.gitStage(project.path, "", fastProot)
                        withContext(Dispatchers.Main) { r.onSuccess(onStatusChanged).onFailure { errorMsg = it.message } }
                    }
                },
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
            ) { Text(stringResource(R.string.git_stage_all), style = MaterialTheme.typography.labelSmall) }
            OutlinedButton(
                enabled = !busy && status.changes.any { it.staged },
                onClick = {
                    scope.launch(Dispatchers.IO) {
                        val r = NativeCore.gitUnstage(project.path, "", fastProot)
                        withContext(Dispatchers.Main) { r.onSuccess(onStatusChanged).onFailure { errorMsg = it.message } }
                    }
                },
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
            ) { Text(stringResource(R.string.git_unstage_all), style = MaterialTheme.typography.labelSmall) }
        }

        if (status.changes.isEmpty()) {
            Text(stringResource(R.string.git_changes_empty), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
        } else {
            status.changes.forEach { ch ->
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = cs.surfaceContainer,
                    border = BorderStroke(0.5.dp, cs.outlineVariant.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        Modifier
                            .clickable {
                                scope.launch(Dispatchers.IO) {
                                    val d = NativeCore.gitDiff(project.path, ch.path, ch.staged, ch.untracked, fastProot)
                                    withContext(Dispatchers.Main) {
                                        d.onSuccess { diffModal = ch.path to it }.onFailure { errorMsg = it.message }
                                    }
                                }
                            }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        StatusChip(
                            ch.status,
                            when {
                                ch.staged -> StatusTone.Success
                                ch.status == "D" -> StatusTone.Error
                                ch.untracked -> StatusTone.Info
                                else -> StatusTone.Warning
                            },
                        )
                        Text(
                            ch.path.substringAfterLast('/'),
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(
                            onClick = { discardTarget = ch },
                            modifier = Modifier.size(28.dp),
                        ) { Icon(Icons.Rounded.DeleteOutline, contentDescription = stringResource(R.string.git_discard), tint = cs.error, modifier = Modifier.size(16.dp)) }
                    }
                }
            }
        }

        if (status.commits.isNotEmpty()) {
            SectionHeader(stringResource(R.string.git_recent_commits))
            status.commits.take(10).forEach { c ->
                Column(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(c.shortHash, style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace), color = cs.primary)
                        Text(c.message, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    }
                    Text("${c.author} • ${c.dateRel}", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                }
            }
        }
    }
}
