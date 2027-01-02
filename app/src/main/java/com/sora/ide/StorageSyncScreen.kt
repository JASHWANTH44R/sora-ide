package com.sora.ide

import android.os.Environment
import android.os.StatFs
import android.widget.Toast
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Difference
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Warning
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.io.File
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StorageSyncScreen(
    onBack: () -> Unit,
    onOpenFolder: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val defaultPhoneDir = remember {
        File(Environment.getExternalStorageDirectory(), "SoraIDE-Projects").absolutePath
    }
    val dateFmt = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }

    var snapshot by remember { mutableStateOf<SyncStatusSnapshot?>(null) }
    var busy by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var filterKind by remember { mutableStateOf("all") }
    var showFolderDialog by remember { mutableStateOf(false) }
    var showDeletionsDialog by remember { mutableStateOf(false) }
    var showResolveAllMenu by remember { mutableStateOf(false) }
    var inspectConflict by remember { mutableStateOf<SyncConflict?>(null) }
    var conflictDetail by remember { mutableStateOf<ConflictDetail?>(null) }
    var loadingDetail by remember { mutableStateOf(false) }
    var freeBytes by remember { mutableStateOf<Long?>(null) }

    fun refreshFreeBytes(path: String) {
        val target = generateSequence(File(path)) { it.parentFile }.firstOrNull { it.exists() }
            ?: Environment.getExternalStorageDirectory()
        freeBytes = runCatching { StatFs(target.absolutePath).availableBytes }.getOrNull()
    }

    fun loadStatus() {
        loading = true
        scope.launch {
            val st = withContext(Dispatchers.IO) { NativeCore.storageSyncStatus(defaultPhoneDir) }
            snapshot = st
            errorMsg = st.lastError
            refreshFreeBytes(st.phoneFolder.ifBlank { defaultPhoneDir })
            loading = false
        }
    }

    fun runSync(allowMassDelete: Boolean = false) {
        if (busy) return
        busy = true
        errorMsg = null
        scope.launch {
            val target = snapshot?.phoneFolder?.ifBlank { defaultPhoneDir } ?: defaultPhoneDir
            val res = withContext(Dispatchers.IO) { NativeCore.storageSyncNow(target, allowMassDelete) }
            busy = false
            res.onSuccess { st ->
                snapshot = st
                errorMsg = st.lastError
                refreshFreeBytes(st.phoneFolder.ifBlank { target })
                if (st.lastSummary?.massDeletePrompt == true && st.pendingDeletions.isNotEmpty()) {
                    showDeletionsDialog = true
                } else {
                    Toast.makeText(context, context.getString(R.string.sync_done_toast), Toast.LENGTH_SHORT).show()
                }
            }.onFailure { err ->
                errorMsg = err.message
                snapshot = withContext(Dispatchers.IO) { NativeCore.storageSyncStatus(target) }
            }
        }
    }

    fun openConflict(c: SyncConflict) {
        inspectConflict = c
        conflictDetail = null
        loadingDetail = true
        scope.launch {
            val res = withContext(Dispatchers.IO) { NativeCore.storageSyncConflictDetail(c.id) }
            loadingDetail = false
            res.onSuccess { conflictDetail = it }
                .onFailure {
                    errorMsg = it.message
                    inspectConflict = null
                }
        }
    }

    fun resolveConflict(conflictId: String, mode: String) {
        busy = true
        inspectConflict = null
        conflictDetail = null
        scope.launch {
            val res = withContext(Dispatchers.IO) { NativeCore.storageSyncResolveConflict(conflictId, mode) }
            busy = false
            res.onSuccess { st ->
                snapshot = st
                errorMsg = st.lastError
                Toast.makeText(context, context.getString(R.string.sync_resolved_toast), Toast.LENGTH_SHORT).show()
            }.onFailure { errorMsg = it.message }
        }
    }

    fun resolveAll(mode: String) {
        busy = true
        scope.launch {
            val res = withContext(Dispatchers.IO) { NativeCore.storageSyncResolveAll(mode) }
            busy = false
            res.onSuccess { st ->
                snapshot = st
                errorMsg = st.lastError
                Toast.makeText(context, context.getString(R.string.sync_resolved_toast), Toast.LENGTH_SHORT).show()
            }.onFailure { errorMsg = it.message }
        }
    }

    fun restoreDeletions() {
        busy = true
        showDeletionsDialog = false
        scope.launch {
            val res = withContext(Dispatchers.IO) { NativeCore.storageSyncRestorePendingDeletions() }
            busy = false
            res.onSuccess { st ->
                snapshot = st
                errorMsg = st.lastError
                Toast.makeText(context, context.getString(R.string.sync_restored_toast), Toast.LENGTH_SHORT).show()
            }.onFailure { errorMsg = it.message }
        }
    }

    LaunchedEffect(Unit) { loadStatus() }

    if (showFolderDialog) {
        var draft by remember { mutableStateOf(snapshot?.phoneFolder?.ifBlank { defaultPhoneDir } ?: defaultPhoneDir) }
        AlertDialog(
            onDismissRequest = { showFolderDialog = false },
            title = { Text(stringResource(R.string.sync_folder_dialog_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.sync_title)) },
                    )
                    Text(
                        stringResource(R.string.sync_folder_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = draft.isNotBlank(),
                    onClick = {
                        showFolderDialog = false
                        scope.launch {
                            val res = withContext(Dispatchers.IO) { NativeCore.storageSyncSetFolder(draft.trim()) }
                            res.onSuccess { st ->
                                snapshot = st
                                refreshFreeBytes(st.phoneFolder)
                            }.onFailure { errorMsg = it.message }
                        }
                    },
                ) { Text(stringResource(R.string.ws_save)) }
            },
            dismissButton = {
                TextButton(onClick = { showFolderDialog = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    val pendingDels = snapshot?.pendingDeletions.orEmpty()
    if (showDeletionsDialog && pendingDels.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { showDeletionsDialog = false },
            icon = { Icon(Icons.Rounded.Warning, null, tint = Color(0xFFD97706)) },
            title = { Text(stringResource(R.string.sync_mass_del_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        stringResource(R.string.sync_mass_del_body, pendingDels.size),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(max = 260.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                            .verticalScroll(rememberScrollState())
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        pendingDels.forEach { d ->
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        "${d.projectName}/${d.relPath}",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontFamily = FontFamily.Monospace,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        if (d.targetSide == "app") {
                                            stringResource(R.string.sync_mass_del_side_app)
                                        } else {
                                            stringResource(R.string.sync_mass_del_side_phone)
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                }
                                if (!d.isDir && d.sizeBytes > 0L) {
                                    Text(ShareUtils.formatBytes(d.sizeBytes), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                    OutlinedButton(onClick = ::restoreDeletions, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Rounded.Restore, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.sync_mass_del_restore), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        showDeletionsDialog = false
                        runSync(allowMassDelete = true)
                    },
                ) {
                    Icon(Icons.Rounded.DeleteForever, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.sync_mass_del_apply, pendingDels.size))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeletionsDialog = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    inspectConflict?.let { c ->
        AlertDialog(
            onDismissRequest = { inspectConflict = null; conflictDetail = null },
            title = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(c.relPath, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        StatusChip(text = c.projectName, tone = StatusTone.Info)
                        StatusChip(text = conflictKindLabel(c.kind), tone = conflictKindTone(c.kind))
                    }
                }
            },
            text = {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 380.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SideMetaBox(
                            title = stringResource(R.string.sync_app_label),
                            state = stateLabel(c.appState),
                            size = if (c.appState == "file") ShareUtils.formatBytes(c.appSize) else "—",
                            time = if (c.appModifiedMs > 0L) dateFmt.format(Date(c.appModifiedMs)) else "—",
                            modifier = Modifier.weight(1f),
                        )
                        SideMetaBox(
                            title = stringResource(R.string.sync_phone_label),
                            state = stateLabel(c.phoneState),
                            size = if (c.phoneState == "file") ShareUtils.formatBytes(c.phoneSize) else "—",
                            time = if (c.phoneModifiedMs > 0L) dateFmt.format(Date(c.phoneModifiedMs)) else "—",
                            modifier = Modifier.weight(1f),
                        )
                    }

                    if (loadingDetail) {
                        Box(Modifier.fillMaxWidth().padding(SoraTokens.ScreenPadding), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(Modifier.size(24.dp))
                        }
                    } else {
                        val det = conflictDetail
                        if (det != null && det.diff.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    Modifier
                                        .horizontalScroll(rememberScrollState())
                                        .padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(1.dp),
                                ) {
                                    det.diff.lines().take(240).forEach { line ->
                                        val tint = when {
                                            line.startsWith("+++") || line.startsWith("---") || line.startsWith("@@") -> MaterialTheme.colorScheme.primary
                                            line.startsWith("+") -> Color(0xFF15803D)
                                            line.startsWith("-") -> MaterialTheme.colorScheme.error
                                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                        Text(
                                            text = line,
                                            color = tint,
                                            fontFamily = FontFamily.Monospace,
                                            style = MaterialTheme.typography.labelSmall,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Rounded.History, null, Modifier.size(15.dp), tint = MaterialTheme.colorScheme.primary)
                        Text(
                            stringResource(R.string.sync_history_note),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(onClick = { resolveConflict(c.id, "keep_app") }) {
                            Text(stringResource(R.string.sync_keep_app))
                        }
                        Button(
                            onClick = { resolveConflict(c.id, "keep_phone") },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0F766E)),
                        ) {
                            Text(stringResource(R.string.sync_keep_phone))
                        }
                        OutlinedButton(onClick = { resolveConflict(c.id, "keep_both") }) {
                            Text(stringResource(R.string.sync_keep_both))
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { inspectConflict = null; conflictDetail = null }) { Text(stringResource(R.string.close)) }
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
                title = stringResource(R.string.sync_title),
                subtitle = stringResource(R.string.sync_subtitle),
                onBack = onBack,
                actions = {
                    IconButton(onClick = ::loadStatus, enabled = !busy) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null)
                    }
                },
            )

            if (loading && snapshot == null) {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(Modifier.padding(SoraTokens.ScreenPadding), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        Text(stringResource(R.string.sync_loading), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            } else {
                val st = snapshot ?: SyncStatusSnapshot(phoneFolder = defaultPhoneDir)
                val conflictCount = st.conflicts.size
                val heldCount = st.pendingDeletions.size
                val (statusLabel, statusTone, statusColor) = when {
                    heldCount > 0 -> Triple(stringResource(R.string.sync_status_deletions, heldCount), StatusTone.Warning, Color(0xFFD97706))
                    conflictCount > 0 -> Triple(stringResource(R.string.sync_status_conflicts, conflictCount), StatusTone.Error, MaterialTheme.colorScheme.error)
                    st.lastSyncMs > 0L && st.lastError == null -> Triple(stringResource(R.string.sync_status_synced), StatusTone.Success, Color(0xFF15803D))
                    else -> Triple(stringResource(R.string.sync_status_ready), StatusTone.Info, MaterialTheme.colorScheme.primary)
                }

                HeroGradientCard {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = statusColor.copy(alpha = 0.16f),
                                modifier = Modifier.size(44.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.AutoMirrored.Rounded.CompareArrows, null, tint = statusColor, modifier = Modifier.size(24.dp))
                                }
                            }
                            Column(Modifier.weight(1f)) {
                                Text(
                                    File(st.phoneFolder.ifBlank { defaultPhoneDir }).name,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    stringResource(
                                        R.string.sync_last_sync,
                                        if (st.lastSyncMs > 0L) dateFmt.format(Date(st.lastSyncMs)) else stringResource(R.string.sync_never),
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        StatusChip(text = statusLabel, tone = statusTone)
                    }

                    Spacer(Modifier.height(10.dp))
                    Text(
                        st.phoneFolder.ifBlank { defaultPhoneDir },
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!st.phoneFolderExists) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            stringResource(R.string.sync_folder_missing),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    Spacer(Modifier.height(10.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SyncIconPill(
                            text = stringResource(R.string.sync_projects_app, st.projectCountApp),
                            icon = Icons.Rounded.PhoneAndroid,
                            color = Color(0xFF2563EB),
                        )
                        SyncIconPill(
                            text = stringResource(R.string.sync_projects_phone, st.projectCountPhone),
                            icon = Icons.Rounded.Folder,
                            color = Color(0xFF0F766E),
                        )
                        freeBytes?.let { fb ->
                            SyncIconPill(
                                text = stringResource(R.string.sync_free_space, ShareUtils.formatBytes(fb)),
                                icon = Icons.Rounded.Storage,
                                color = if (fb < 1024L * 1024L * 512L) MaterialTheme.colorScheme.error else Color(0xFF64748B),
                            )
                        }
                    }

                    Spacer(Modifier.height(14.dp))
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(onClick = { runSync(false) }, enabled = !busy) {
                            if (busy) {
                                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.sync_syncing))
                            } else {
                                Icon(Icons.Rounded.Sync, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.sync_now))
                            }
                        }
                        OutlinedButton(onClick = { onOpenFolder(st.phoneFolder.ifBlank { defaultPhoneDir }) }) {
                            Icon(Icons.Rounded.FolderOpen, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.sync_open_folder))
                        }
                        OutlinedButton(onClick = { showFolderDialog = true }, enabled = !busy) {
                            Icon(Icons.Rounded.Edit, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.sync_change_folder))
                        }
                    }
                }

                errorMsg?.let { err ->
                    BannerCard(
                        title = stringResource(R.string.status_error),
                        body = "$err\n${stringResource(R.string.sync_perm_hint)}",
                        tone = StatusTone.Error,
                        icon = Icons.Rounded.Warning,
                    )
                }

                if (st.pendingDeletions.isNotEmpty()) {
                    BannerCard(
                        title = stringResource(R.string.sync_mass_del_title),
                        body = stringResource(R.string.sync_mass_del_body, st.pendingDeletions.size),
                        tone = StatusTone.Warning,
                        icon = Icons.Rounded.Warning,
                        heightSpacer = 4.dp,
                        action = {
                            Button(
                                onClick = { showDeletionsDialog = true },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD97706)),
                            ) {
                                Text(stringResource(R.string.sync_mass_del_review))
                            }
                        },
                    )
                }

                st.lastSummary?.let { sum ->
                    SectionHeader(stringResource(R.string.sync_last_summary_title))
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        FlowRow(
                            modifier = Modifier.padding(14.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            StatusChip(stringResource(R.string.sync_metric_to_phone, sum.copiedToPhone), StatusTone.Info)
                            StatusChip(stringResource(R.string.sync_metric_to_app, sum.copiedToApp), StatusTone.Success)
                            StatusChip(stringResource(R.string.sync_metric_updated, sum.updatedOnApp + sum.updatedOnPhone), StatusTone.Neutral)
                            StatusChip(stringResource(R.string.sync_metric_deleted, sum.deletedOnApp + sum.deletedOnPhone), StatusTone.Neutral)
                            if (sum.importedProjects > 0) {
                                StatusChip(stringResource(R.string.sync_metric_imported, sum.importedProjects), StatusTone.Success)
                            }
                            if (sum.conflictsFound > 0) {
                                StatusChip(stringResource(R.string.sync_metric_conflicts, sum.conflictsFound), StatusTone.Error)
                            }
                            if (sum.deletionsHeld > 0) {
                                StatusChip(stringResource(R.string.sync_metric_held, sum.deletionsHeld), StatusTone.Warning)
                            }
                        }
                    }
                }

                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SectionHeader(stringResource(R.string.sync_conflicts_title, st.conflicts.size))
                    if (st.conflicts.isNotEmpty()) {
                        Box {
                            TextButton(onClick = { showResolveAllMenu = true }, enabled = !busy) {
                                Text(stringResource(R.string.sync_resolve_all))
                                Icon(Icons.Rounded.MoreVert, null, Modifier.size(16.dp))
                            }
                            DropdownMenu(expanded = showResolveAllMenu, onDismissRequest = { showResolveAllMenu = false }) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.sync_keep_app)) },
                                    onClick = { showResolveAllMenu = false; resolveAll("keep_app") },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.sync_keep_phone)) },
                                    onClick = { showResolveAllMenu = false; resolveAll("keep_phone") },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.sync_keep_both)) },
                                    onClick = { showResolveAllMenu = false; resolveAll("keep_both") },
                                )
                            }
                        }
                    }
                }

                if (st.conflicts.isEmpty()) {
                    EmptyStateCard(
                        icon = Icons.Rounded.CheckCircle,
                        title = stringResource(R.string.sync_conflicts_empty_title),
                        body = stringResource(R.string.sync_conflicts_empty_body),
                    )
                } else {
                    val filters = listOf(
                        "all" to stringResource(R.string.sync_filter_all),
                        "both_modified" to stringResource(R.string.sync_kind_both_modified),
                        "both_added" to stringResource(R.string.sync_kind_both_added),
                        "delete_vs_change" to stringResource(R.string.sync_kind_delete_vs_change),
                        "file_vs_folder" to stringResource(R.string.sync_kind_file_vs_folder),
                    )
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        filters.forEach { (id, label) ->
                            val cnt = if (id == "all") st.conflicts.size else st.conflicts.count { it.kind == id }
                            FilterChip(
                                selected = filterKind == id,
                                onClick = { filterKind = id },
                                label = { Text("$label ($cnt)") },
                            )
                        }
                    }

                    val shown = if (filterKind == "all") st.conflicts else st.conflicts.filter { it.kind == filterKind }
                    if (shown.isEmpty()) {
                        Text(
                            stringResource(R.string.sync_no_filter_matches),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                    } else {
                        shown.forEach { c ->
                            ConflictCard(conflict = c, dateFmt = dateFmt, onInspect = { openConflict(c) })
                        }
                    }
                }

                if (st.externalOnlyProjects.isNotEmpty()) {
                    BannerCard(
                        title = stringResource(R.string.sync_external_title),
                        body = stringResource(R.string.sync_external_body, st.externalOnlyProjects.joinToString(", ")),
                        tone = StatusTone.Info,
                        icon = Icons.Rounded.Info,
                    )
                }

                SectionHeader(stringResource(R.string.sync_excluded_title))
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            stringResource(R.string.sync_excluded_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            st.excludedPatterns.forEach { pat ->
                                StatusChip(text = pat, tone = StatusTone.Neutral)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SyncIconPill(text: String, icon: ImageVector, color: Color) {
    Surface(shape = CircleShape, color = color.copy(alpha = 0.14f)) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(14.dp))
            Text(
                text = text,
                color = color,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ConflictCard(
    conflict: SyncConflict,
    dateFmt: DateFormat,
    onInspect: () -> Unit,
) {
    val badgeColor = conflictKindColor(conflict.kind)
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Row(
                    Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Difference, null, tint = badgeColor, modifier = Modifier.size(20.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            conflict.relPath,
                            style = MaterialTheme.typography.titleSmall,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            conflict.projectName,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.width(6.dp))
                StatusChip(text = conflictKindLabel(conflict.kind), tone = conflictKindTone(conflict.kind))
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    "${stringResource(R.string.sync_app_label)}: ${stateLabel(conflict.appState)}" +
                        if (conflict.appState == "file") " (${ShareUtils.formatBytes(conflict.appSize)})" else "",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "${stringResource(R.string.sync_phone_label)}: ${stateLabel(conflict.phoneState)}" +
                        if (conflict.phoneState == "file") " (${ShareUtils.formatBytes(conflict.phoneSize)})" else "",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (conflict.phoneModifiedMs > 0L) {
                    Text(
                        dateFmt.format(Date(conflict.phoneModifiedMs)),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                Button(onClick = onInspect) {
                    Text(stringResource(R.string.sync_inspect_resolve))
                }
            }
        }
    }
}

@Composable
private fun SideMetaBox(
    title: String,
    state: String,
    size: String,
    time: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier,
    ) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
            Text("$state • $size", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(time, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun conflictKindLabel(kind: String): String = when (kind) {
    "both_modified" -> stringResource(R.string.sync_kind_both_modified)
    "both_added" -> stringResource(R.string.sync_kind_both_added)
    "delete_vs_change" -> stringResource(R.string.sync_kind_delete_vs_change)
    "file_vs_folder" -> stringResource(R.string.sync_kind_file_vs_folder)
    else -> kind
}

private fun conflictKindTone(kind: String): StatusTone = when (kind) {
    "both_modified" -> StatusTone.Warning
    "both_added" -> StatusTone.Info
    "delete_vs_change" -> StatusTone.Error
    "file_vs_folder" -> StatusTone.Info
    else -> StatusTone.Neutral
}

private fun conflictKindColor(kind: String): Color = when (kind) {
    "both_modified" -> Color(0xFFD97706)
    "both_added" -> Color(0xFF7C3AED)
    "delete_vs_change" -> Color(0xFFDC2626)
    "file_vs_folder" -> Color(0xFF0284C7)
    else -> Color(0xFF64748B)
}

@Composable
private fun stateLabel(state: String): String = when (state) {
    "missing" -> stringResource(R.string.sync_state_missing)
    "dir" -> stringResource(R.string.sync_state_dir)
    else -> stringResource(R.string.sync_state_file)
}
