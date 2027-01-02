package com.sora.ide

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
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
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@Composable
private fun ActionTile(
    title: String,
    icon: ImageVector,
    tint: Color,
    primary: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.heightIn(min = 72.dp),
        shape = MaterialTheme.shapes.large,
        color = if (primary) Color.Transparent else cs.surfaceContainerLow,
        border = BorderStroke(1.dp, if (primary) tint.copy(alpha = 0.45f) else cs.outlineVariant.copy(alpha = 0.55f)),
        onClick = onClick,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (primary) Modifier.background(Brush.linearGradient(listOf(cs.primary, cs.tertiary))) else Modifier)
                .padding(SoraTokens.CardPadding),
            verticalArrangement = Arrangement.spacedBy(SoraTokens.RowGap),
        ) {
            Box(
                modifier = Modifier
                    .size(SoraTokens.IconSize)
                    .clip(CircleShape)
                    .background(if (primary) Color.White.copy(alpha = 0.22f) else tint.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = if (primary) Color.White else tint, modifier = Modifier.size(SoraTokens.IconGlyph))
            }
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = if (primary) Color.White else cs.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    initInfo: InitResult,
    onNewProject: () -> Unit,
    onOpenFileManager: () -> Unit,
    onCloneRepo: () -> Unit,
    onImportProject: () -> Unit,
    onOpenProject: (ProjectRecord) -> Unit,
    onOpenSetup: () -> Unit,
    onOpenLinux: () -> Unit,
    onOpenTerminal: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenStorageSync: () -> Unit = {},
    onOpenAiSettings: () -> Unit = {},
    onOpenSigning: () -> Unit = {},
) {
    val context = LocalContext.current
    val linux by Linux.state.collectAsStateWithLifecycle()
    val toolchain by Toolchain.state.collectAsStateWithLifecycle()
    val caps = initInfo.capabilities
    var diagCount by remember { mutableIntStateOf(NativeCore.diagnosticsList("all").size) }
    var search by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("all") }
    var sort by remember { mutableStateOf("recent") }
    var projects by remember { mutableStateOf<List<ProjectRecord>>(emptyList()) }
    var renameTarget by remember { mutableStateOf<ProjectRecord?>(null) }
    var pkgTarget by remember { mutableStateOf<ProjectRecord?>(null) }
    var deleteTarget by remember { mutableStateOf<ProjectRecord?>(null) }
    var projectError by remember { mutableStateOf<String?>(null) }

    fun reload() {
        projects = NativeCore.projectsList(search, filter, sort)
        diagCount = NativeCore.diagnosticsList("all").size
    }

    LaunchedEffect(search, filter, sort, linux.phase) { reload() }
    LifecycleResumeEffect(Unit) { reload(); Toolchain.refresh(); onPauseOrDispose {} }

    renameTarget?.let { proj ->
        var value by remember(proj.id) { mutableStateOf(proj.name) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text(stringResource(R.string.home_rename_title)) },
            text = { OutlinedTextField(value = value, onValueChange = { value = it }, singleLine = true, modifier = Modifier.fillMaxWidth()) },
            confirmButton = { Button(onClick = { renameTarget = null; NativeCore.projectRename(proj.id, value).onFailure { projectError = it.message }; reload() }) { Text(stringResource(R.string.confirm)) } },
            dismissButton = { TextButton(onClick = { renameTarget = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    pkgTarget?.let { proj ->
        var value by remember(proj.id) { mutableStateOf(proj.packageName) }
        AlertDialog(
            onDismissRequest = { pkgTarget = null },
            title = { Text(stringResource(R.string.home_change_pkg_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.home_change_pkg_hint), style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(value = value, onValueChange = { value = it }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = { Button(onClick = { pkgTarget = null; NativeCore.projectChangePackage(proj.id, value).onFailure { projectError = it.message }; reload() }) { Text(stringResource(R.string.confirm)) } },
            dismissButton = { TextButton(onClick = { pkgTarget = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    deleteTarget?.let { proj ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text(stringResource(R.string.home_delete_title, proj.name)) },
            text = { Text(stringResource(R.string.home_delete_body)) },
            confirmButton = { Button(onClick = { deleteTarget = null; NativeCore.projectDelete(proj.id).onFailure { projectError = it.message }; reload() }) { Text(stringResource(R.string.home_menu_delete)) } },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    ResponsiveColumn(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(SoraTokens.ScreenPadding),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(SoraTokens.CardGap)) {
            // Branded Header
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SoraBrandMark(size = 46.dp)
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold)
                    Text(stringResource(R.string.tagline), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                BadgedBox(
                    badge = {
                        if (diagCount > 0) {
                            Badge(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError) {
                                Text(if (diagCount > 99) "99+" else "$diagCount")
                            }
                        }
                    },
                ) {
                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.size(42.dp)) {
                        IconButton(onClick = onOpenDiagnostics) { Icon(Icons.Rounded.BugReport, contentDescription = stringResource(R.string.diagnostics_title), modifier = Modifier.size(20.dp)) }
                    }
                }
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.size(42.dp)) {
                    IconButton(onClick = onOpenSettings) { Icon(Icons.Rounded.Settings, contentDescription = stringResource(R.string.settings), modifier = Modifier.size(20.dp)) }
                }
            }

            // Environment Hero Card
            HeroGradientCard(contentPadding = PaddingValues(18.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Terminal, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                        Text(stringResource(R.string.home_env_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    StatusChip(
                        stringResource(when { linux.busy -> R.string.status_busy; linux.ready -> R.string.status_ready; else -> R.string.status_missing }),
                        when { linux.busy -> StatusTone.Info; linux.ready -> StatusTone.Success; else -> StatusTone.Warning },
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    stringResource(if (linux.ready) R.string.home_env_ready else R.string.home_env_missing),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    StatusChip("${stringResource(R.string.badge_rust_core)} ${initInfo.coreVersion.ifEmpty { BuildConfig.VERSION_NAME }}", StatusTone.Info)
                    StatusChip(caps?.abi ?: Build.SUPPORTED_ABIS.firstOrNull().orEmpty(), StatusTone.Neutral)
                    val tcCount = toolchain.manifest.installed.size
                    if (tcCount > 0) StatusChip("$tcCount/12", StatusTone.Success)
                }
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = if (linux.ready) onOpenTerminal else onOpenLinux,
                        modifier = Modifier.weight(1f),
                        shape = MaterialTheme.shapes.medium,
                    ) {
                        Icon(if (linux.ready) Icons.Rounded.PlayArrow else Icons.Rounded.Download, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(if (linux.ready) R.string.open_terminal else R.string.install_linux), maxLines = 1)
                    }
                    OutlinedButton(onClick = onOpenSetup, modifier = Modifier.weight(1f), shape = MaterialTheme.shapes.medium) {
                        Icon(Icons.Rounded.Memory, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.setup_title), maxLines = 1)
                    }
                }
            }

            if (caps != null && !caps.fullToolchainSupported) {
                BannerCard(
                    title = stringResource(R.string.home_arch_warning_title),
                    body = buildString {
                        append(stringResource(R.string.home_arch_warning_body))
                        caps.unsupportedItems.forEach { append("\n• ").append(it) }
                    },
                    tone = StatusTone.Warning,
                    icon = Icons.Rounded.WarningAmber,
                )
            }

            // 2x2 Expressive Quick Action Grid
            SectionHeader(stringResource(R.string.home_actions_section))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ActionTile(stringResource(R.string.home_action_new), Icons.Rounded.Add, MaterialTheme.colorScheme.primary, primary = true, modifier = Modifier.weight(1f), onClick = onNewProject)
                ActionTile(stringResource(R.string.home_action_open), Icons.Rounded.FolderOpen, Color(0xFFF59E0B), modifier = Modifier.weight(1f), onClick = onOpenFileManager)
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ActionTile(stringResource(R.string.home_action_clone), Icons.Rounded.Download, Color(0xFF0F766E), modifier = Modifier.weight(1f), onClick = onCloneRepo)
                ActionTile(stringResource(R.string.home_action_import), Icons.Rounded.UploadFile, Color(0xFF7C3AED), modifier = Modifier.weight(1f), onClick = onImportProject)
            }

            // Quick-access M3 tool pill strip
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                HomeToolPill(stringResource(R.string.home_quick_sync), Icons.Rounded.Sync, Color(0xFF0284C7), onOpenStorageSync)
                HomeToolPill(stringResource(R.string.home_quick_ai), Icons.Rounded.AutoAwesome, Color(0xFF2563EB), onOpenAiSettings)
                HomeToolPill(stringResource(R.string.home_quick_signing), Icons.Rounded.Key, Color(0xFF7C3AED), onOpenSigning)
                HomeToolPill(
                    label = if (diagCount > 0) "${stringResource(R.string.home_quick_diag)} ($diagCount)" else stringResource(R.string.home_quick_diag),
                    icon = Icons.Rounded.BugReport,
                    tint = if (diagCount > 0) Color(0xFFD97706) else Color(0xFF0F766E),
                    onClick = onOpenDiagnostics,
                )
            }

            // Continue card
            projects.firstOrNull()?.takeIf { search.isBlank() && filter == "all" && sort == "recent" }?.let { recent ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                    onClick = { onOpenProject(recent) },
                ) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        LanguageBadge(recent.language)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(stringResource(R.string.home_continue).uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                            Text(recent.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(recent.packageName, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = stringResource(R.string.home_open_arrow), tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }

            projectError?.let { BannerCard(stringResource(R.string.status_error), it, StatusTone.Error) }

            // Recent projects
            val hasFilters = search.isNotBlank() || filter != "all"
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SectionHeader(stringResource(R.string.home_recent_projects))
                StatusChip(stringResource(R.string.home_projects_count, projects.size), StatusTone.Neutral)
            }
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    if (search.isNotEmpty()) {
                        IconButton(onClick = { search = "" }) {
                            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.clear))
                        }
                    }
                },
                placeholder = { Text(stringResource(R.string.home_search_projects)) },
                shape = MaterialTheme.shapes.large,
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                listOf("all" to R.string.home_filter_all, "kotlin" to R.string.home_filter_kotlin, "java" to R.string.home_filter_java, "other" to R.string.home_filter_other).forEach { (id, res) ->
                    FilterChip(selected = filter == id, onClick = { filter = id }, label = { Text(stringResource(res)) })
                }
            }
            ConnectedChoiceGroup(
                options = listOf("recent" to stringResource(R.string.home_sort_recent), "name" to stringResource(R.string.home_sort_name)),
                selected = sort,
                onSelect = { sort = it },
            )

            if (projects.isEmpty()) {
                if (hasFilters) {
                    EmptyStateCard(
                        icon = Icons.Rounded.Search,
                        title = stringResource(R.string.home_no_match_title),
                        body = stringResource(R.string.home_no_match_body),
                        actionLabel = stringResource(R.string.home_clear_filters),
                        onAction = { search = ""; filter = "all" },
                    )
                } else {
                    EmptyStateCard(
                        icon = Icons.Rounded.Code,
                        title = stringResource(R.string.no_projects_title),
                        body = stringResource(R.string.home_no_projects),
                        actionLabel = stringResource(R.string.home_action_new),
                        onAction = onNewProject,
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    projects.forEach { proj ->
                        var menuOpen by remember { mutableStateOf(false) }
                        val relTime = formatRelativeTime(proj.lastOpenedMs)
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.large,
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                            onClick = { onOpenProject(proj) },
                        ) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    LanguageBadge(proj.language)
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            proj.name,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            proj.packageName,
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Box {
                                        IconButton(onClick = { menuOpen = true }) {
                                            Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.ws_more))
                                        }
                                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                            DropdownMenuItem(
                                                leadingIcon = { Icon(Icons.Rounded.Edit, null, Modifier.size(18.dp)) },
                                                text = { Text(stringResource(R.string.home_menu_rename)) },
                                                onClick = { menuOpen = false; renameTarget = proj },
                                            )
                                            DropdownMenuItem(
                                                leadingIcon = { Icon(Icons.Rounded.Code, null, Modifier.size(18.dp)) },
                                                text = { Text(stringResource(R.string.home_menu_change_pkg)) },
                                                onClick = { menuOpen = false; pkgTarget = proj },
                                            )
                                            DropdownMenuItem(
                                                leadingIcon = { Icon(Icons.Rounded.ContentCopy, null, Modifier.size(18.dp)) },
                                                text = { Text(stringResource(R.string.home_menu_copy_path)) },
                                                onClick = {
                                                    menuOpen = false
                                                    ShareUtils.copyText(context, "project-path", proj.path)
                                                    Toast.makeText(context, R.string.home_path_copied, Toast.LENGTH_SHORT).show()
                                                },
                                            )
                                            DropdownMenuItem(
                                                leadingIcon = { Icon(Icons.Rounded.Share, null, Modifier.size(18.dp)) },
                                                text = { Text(stringResource(R.string.home_menu_export)) },
                                                onClick = {
                                                    menuOpen = false
                                                    NativeCore.projectExportZip(proj.id).onSuccess { zipPath ->
                                                        Toast.makeText(context, context.getString(R.string.home_export_ready, zipPath), Toast.LENGTH_LONG).show()
                                                    }.onFailure { projectError = it.message }
                                                },
                                            )
                                            HorizontalDivider()
                                            DropdownMenuItem(
                                                leadingIcon = { Icon(Icons.Rounded.DeleteOutline, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp)) },
                                                text = { Text(stringResource(R.string.home_menu_delete), color = MaterialTheme.colorScheme.error) },
                                                onClick = { menuOpen = false; deleteTarget = proj },
                                            )
                                        }
                                    }
                                }
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    StatusChip("API ${proj.minSdk}–${proj.targetSdk}", StatusTone.Info)
                                    StatusChip(proj.buildScript.uppercase(), StatusTone.Neutral)
                                    if (proj.openTabs.isNotEmpty()) {
                                        StatusChip(stringResource(R.string.home_tabs_open, proj.openTabs.size), StatusTone.Success)
                                    }
                                    if (relTime.isNotEmpty()) {
                                        StatusChip(relTime, StatusTone.Neutral)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Diagnostics quick card
            SegmentedCard {
                SegmentedRow(
                    title = stringResource(R.string.home_open_linux),
                    subtitle = stringResource(R.string.home_open_linux_desc),
                    icon = Icons.Rounded.Terminal,
                    iconTint = Color(0xFF0F766E),
                    trailing = { Icon(Icons.Rounded.ChevronRight, null) },
                    onClick = onOpenLinux,
                )
                SegmentedRow(
                    title = stringResource(R.string.home_open_diagnostics),
                    subtitle = stringResource(R.string.home_open_diagnostics_desc, diagCount),
                    icon = Icons.Rounded.BugReport,
                    iconTint = Color(0xFFF59E0B),
                    trailing = { Icon(Icons.Rounded.ChevronRight, null) },
                    showDivider = false,
                    onClick = onOpenDiagnostics,
                )
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun LanguageBadge(lang: String, compact: Boolean = false) {
    val (label, color) = when (lang.lowercase()) {
        "kotlin" -> "KT" to Color(0xFF7C3AED)
        "java" -> "JV" to Color(0xFFEA580C)
        else -> "PR" to Color(0xFF0F766E)
    }
    Box(
        modifier = Modifier
            .size(if (compact) 32.dp else 44.dp)
            .clip(MaterialTheme.shapes.small)
            .background(color.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = color,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.ExtraBold,
            style = if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelLarge,
        )
    }
}

@Composable
private fun HomeToolPill(
    label: String,
    icon: ImageVector,
    tint: Color,
    onClick: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = CircleShape,
        color = cs.surfaceContainerLow,
        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.55f)),
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
            Text(
                label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    coreVersion: String = BuildConfig.VERSION_NAME,
    onBack: () -> Unit,
    onOpenAppearance: () -> Unit,
    onOpenEditor: () -> Unit,
    onOpenLinux: () -> Unit,
    onOpenToolchain: () -> Unit,
    onOpenSigning: () -> Unit = {},
    onOpenStorageSync: () -> Unit = {},
    onOpenAiSettings: () -> Unit = {},
    onOpenAiLibrary: () -> Unit = {},
    onOpenDiagnostics: () -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenAbout: () -> Unit,
    onReplayOnboarding: () -> Unit,
) {
    var diagCount by remember { mutableIntStateOf(NativeCore.diagnosticsList("all").size) }
    LifecycleResumeEffect(Unit) {
        diagCount = NativeCore.diagnosticsList("all").size
        onPauseOrDispose {}
    }

    ResponsiveColumn(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(SoraTokens.ScreenPadding)) {
        Column(verticalArrangement = Arrangement.spacedBy(SoraTokens.CardGap)) {
            SoraTopBar(title = stringResource(R.string.settings), onBack = onBack)

            HeroGradientCard(contentPadding = PaddingValues(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    SoraBrandMark(size = 46.dp)
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            "${stringResource(R.string.app_name)} v${BuildConfig.VERSION_NAME}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            stringResource(R.string.settings_hero_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    StatusChip("${stringResource(R.string.badge_rust_core)} ${coreVersion.ifEmpty { BuildConfig.VERSION_NAME }}", StatusTone.Info)
                    if (diagCount > 0) {
                        StatusChip(stringResource(R.string.home_diag_count_badge, diagCount), StatusTone.Warning)
                    }
                }
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onOpenAppearance,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Rounded.Palette, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.settings_hero_appearance_btn))
                }
            }

            SectionHeader(stringResource(R.string.settings_group_design))
            SegmentedCard {
                SegmentedRow(stringResource(R.string.settings_appearance), stringResource(R.string.settings_appearance_desc), Icons.Rounded.Palette, Color(0xFF7C3AED), { Icon(Icons.Rounded.ChevronRight, null) }, onClick = onOpenAppearance)
                SegmentedRow(stringResource(R.string.settings_editor), stringResource(R.string.settings_editor_desc), Icons.Rounded.Edit, Color(0xFF2563EB), { Icon(Icons.Rounded.ChevronRight, null) }, showDivider = false, onClick = onOpenEditor)
            }

            SectionHeader(stringResource(R.string.settings_group_build_storage))
            SegmentedCard {
                SegmentedRow(stringResource(R.string.settings_linux), stringResource(R.string.settings_linux_desc), Icons.Rounded.Terminal, Color(0xFF0F766E), { Icon(Icons.Rounded.ChevronRight, null) }, onClick = onOpenLinux)
                SegmentedRow(stringResource(R.string.settings_toolchain), stringResource(R.string.settings_toolchain_desc), Icons.Rounded.Memory, Color(0xFFF59E0B), { Icon(Icons.Rounded.ChevronRight, null) }, onClick = onOpenToolchain)
                SegmentedRow(stringResource(R.string.settings_storage_sync), stringResource(R.string.settings_storage_sync_desc), Icons.Rounded.Sync, Color(0xFF0284C7), { Icon(Icons.Rounded.ChevronRight, null) }, onClick = onOpenStorageSync)
                SegmentedRow(stringResource(R.string.signing_title), stringResource(R.string.signing_subtitle), Icons.Rounded.Key, Color(0xFF7C3AED), { Icon(Icons.Rounded.ChevronRight, null) }, showDivider = false, onClick = onOpenSigning)
            }

            SectionHeader(stringResource(R.string.settings_group_ai))
            SegmentedCard {
                SegmentedRow(stringResource(R.string.agent_settings_title), stringResource(R.string.agent_settings_desc), Icons.Rounded.AutoAwesome, Color(0xFF2563EB), { Icon(Icons.Rounded.ChevronRight, null) }, onClick = onOpenAiSettings)
                SegmentedRow(stringResource(R.string.agent_library_title), stringResource(R.string.agent_library_desc), Icons.AutoMirrored.Rounded.MenuBook, Color(0xFF0D9488), { Icon(Icons.Rounded.ChevronRight, null) }, showDivider = false, onClick = onOpenAiLibrary)
            }

            SectionHeader(stringResource(R.string.settings_group_system))
            SegmentedCard {
                SegmentedRow(
                    title = stringResource(R.string.settings_diagnostics),
                    subtitle = stringResource(R.string.settings_diagnostics_desc),
                    icon = Icons.Rounded.BugReport,
                    iconTint = Color(0xFFEF4444),
                    trailing = {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (diagCount > 0) StatusChip("$diagCount", StatusTone.Warning)
                            Icon(Icons.Rounded.ChevronRight, null)
                        }
                    },
                    onClick = onOpenDiagnostics,
                )
                SegmentedRow(stringResource(R.string.settings_permissions), stringResource(R.string.settings_permissions_desc), Icons.Rounded.Security, Color(0xFF10B981), { Icon(Icons.Rounded.ChevronRight, null) }, onClick = onOpenPermissions)
                SegmentedRow(stringResource(R.string.settings_onboarding), stringResource(R.string.settings_onboarding_desc), Icons.Rounded.Refresh, Color(0xFF0284C7), { Icon(Icons.Rounded.ChevronRight, null) }, onClick = onReplayOnboarding)
                SegmentedRow(stringResource(R.string.settings_about), stringResource(R.string.settings_about_desc), Icons.Rounded.Info, MaterialTheme.colorScheme.primary, { Icon(Icons.Rounded.ChevronRight, null) }, showDivider = false, onClick = onOpenAbout)
            }
        }
    }
}

@Composable
private fun formatRelativeTime(timestampMs: Long): String {
    if (timestampMs <= 0L) return ""
    val deltaSec = ((System.currentTimeMillis() - timestampMs) / 1000L).coerceAtLeast(0L)
    return when {
        deltaSec < 60L -> stringResource(R.string.home_just_now)
        deltaSec < 3600L -> stringResource(R.string.home_mins_ago, (deltaSec / 60L).toInt())
        deltaSec < 86400L -> stringResource(R.string.home_hours_ago, (deltaSec / 3600L).toInt())
        deltaSec < 7L * 86400L -> stringResource(R.string.home_days_ago, (deltaSec / 86400L).toInt())
        else -> SimpleDateFormat("MMM d", Locale.getDefault()).format(Date(timestampMs))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppearanceScreen(settings: AppSettings, onUpdate: ((AppSettings) -> AppSettings) -> Unit, onReset: () -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val dynamicSupported = Build.VERSION.SDK_INT >= 31
    val previewCorner = when (settings.corners) {
        "sharp" -> 6.dp
        "round" -> 22.dp
        else -> 14.dp
    }
    val accentHex = when (settings.accent) {
        "amber" -> "#D97706"
        "green" -> "#16A34A"
        "rose" -> "#E11D48"
        "teal" -> "#0F766E"
        "violet" -> "#7C3AED"
        else -> "#2563EB"
    }

    ResponsiveColumn(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(SoraTokens.ScreenPadding)) {
        Column(verticalArrangement = Arrangement.spacedBy(SoraTokens.CardGap)) {
            SoraTopBar(title = stringResource(R.string.appearance_title), onBack = onBack)

            // Live mini sora.ide theme & corner mockup card
            HeroGradientCard(contentPadding = PaddingValues(16.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        SoraBrandMark(size = 34.dp)
                        Column {
                            Text(stringResource(R.string.appearance_preview_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text(
                                "${settings.themeMode.uppercase()} • ${settings.corners.uppercase()} • ${(settings.textScale * 100).roundToInt()}%",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    StatusChip(stringResource(R.string.appearance_preview_badge), StatusTone.Success)
                }
                Spacer(Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        color = MaterialTheme.colorScheme.primary,
                        shape = RoundedCornerShape(previewCorner),
                        modifier = Modifier.weight(1f),
                    ) {
                        Box(Modifier.padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                            Text(stringResource(R.string.appearance_preview_btn), color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        }
                    }
                    Surface(
                        color = Color.Transparent,
                        shape = RoundedCornerShape(previewCorner),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier.weight(1f),
                    ) {
                        Box(Modifier.padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                            Text(stringResource(R.string.appearance_preview_outline), style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                ConsoleLogBox(text = stringResource(R.string.appearance_preview_sample), emptyText = "")
            }

            SectionHeader(stringResource(R.string.section_theme))
            ConnectedChoiceGroup(
                options = listOf("system" to stringResource(R.string.system), "light" to stringResource(R.string.light), "dark" to stringResource(R.string.dark)),
                selected = settings.themeMode,
                onSelect = { m -> onUpdate { it.copy(themeMode = m) } },
            )
            SegmentedCard {
                SegmentedRow(title = stringResource(R.string.black), subtitle = stringResource(R.string.black_desc), trailing = { Switch(settings.trueBlack, { v -> onUpdate { it.copy(trueBlack = v) } }) })
                SegmentedRow(title = stringResource(R.string.dynamic), subtitle = stringResource(if (dynamicSupported) R.string.dynamic_desc else R.string.dynamic_unavailable), showDivider = false, trailing = { Switch(settings.dynamicColor && dynamicSupported, { v -> onUpdate { it.copy(dynamicColor = v) } }, enabled = dynamicSupported) })
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                SectionHeader(stringResource(R.string.section_accent))
                StatusChip(accentHex, StatusTone.Info)
            }
            val accents = listOf("amber" to R.string.accent_amber, "blue" to R.string.accent_blue, "green" to R.string.accent_green, "rose" to R.string.accent_rose, "teal" to R.string.accent_teal, "violet" to R.string.accent_violet)
            SegmentedCard(contentPadding = PaddingValues(14.dp)) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    accents.forEach { (id, res) ->
                        val sel = settings.accent == id
                        val sw = accentSwatch(id)
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = if (sel) sw.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(if (sel) 1.5.dp else 0.5.dp, if (sel) sw else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                            onClick = { onUpdate { it.copy(accent = id) } },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Box(Modifier.size(22.dp).clip(CircleShape).background(sw), contentAlignment = Alignment.Center) {
                                    if (sel) Icon(Icons.Rounded.Check, null, tint = Color.White, modifier = Modifier.size(14.dp))
                                }
                                Text(stringResource(res), style = MaterialTheme.typography.labelLarge, fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium)
                            }
                        }
                    }
                }
            }

            SectionHeader(stringResource(R.string.section_corners))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    Triple("sharp", R.string.corners_sharp, 4.dp),
                    Triple("normal", R.string.corners_normal, 12.dp),
                    Triple("round", R.string.corners_round, 20.dp),
                ).forEach { (id, res, rad) ->
                    val sel = settings.corners == id
                    Surface(
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(rad),
                        color = if (sel) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(if (sel) 1.5.dp else 1.dp, if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                        onClick = { onUpdate { it.copy(corners = id) } },
                    ) {
                        Column(Modifier.padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Box(
                                Modifier
                                    .size(width = 34.dp, height = 20.dp)
                                    .border(2.dp, if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, RoundedCornerShape(rad)),
                            )
                            Text(stringResource(res), style = MaterialTheme.typography.labelMedium, fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium)
                        }
                    }
                }
            }

            SectionHeader(stringResource(R.string.section_text_size))
            SegmentedCard(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.section_text_size), style = MaterialTheme.typography.titleSmall)
                        StatusChip(stringResource(R.string.text_scale_label, (settings.textScale * 100).roundToInt()), StatusTone.Info)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(0.85f, 1.0f, 1.15f, 1.3f).forEach { scale ->
                            val sel = kotlin.math.abs(settings.textScale - scale) < 0.02f
                            FilterChip(
                                selected = sel,
                                onClick = { onUpdate { it.copy(textScale = scale) } },
                                label = { Text("${(scale * 100).roundToInt()}%") },
                            )
                        }
                    }
                    Slider(settings.textScale, { v -> onUpdate { it.copy(textScale = v) } }, valueRange = 0.85f..1.4f, steps = 10)
                }
            }

            SectionHeader(stringResource(R.string.section_animations))
            ConnectedChoiceGroup(
                options = listOf("full" to stringResource(R.string.anim_full), "reduced" to stringResource(R.string.anim_reduced), "off" to stringResource(R.string.anim_off)),
                selected = settings.animations,
                onSelect = { a -> onUpdate { it.copy(animations = a) } },
            )

            SectionHeader(stringResource(R.string.section_behavior))
            SegmentedCard {
                SegmentedRow(title = stringResource(R.string.predictive_back), subtitle = stringResource(R.string.predictive_back_desc), trailing = { Switch(settings.predictiveBack, { v -> onUpdate { it.copy(predictiveBack = v) } }) })
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.apk_dialog_style), style = MaterialTheme.typography.titleSmall)
                    ConnectedChoiceGroup(
                        options = listOf("compact" to stringResource(R.string.apk_style_compact), "detail" to stringResource(R.string.apk_style_detail), "hero" to stringResource(R.string.apk_style_hero)),
                        selected = settings.apkDialogStyle,
                        onSelect = { st -> onUpdate { it.copy(apkDialogStyle = st) } },
                    )
                    val apkDescRes = when (settings.apkDialogStyle) {
                        "compact" -> R.string.appearance_apk_preview_compact
                        "hero" -> R.string.appearance_apk_preview_hero
                        else -> R.string.appearance_apk_preview_detail
                    }
                    Surface(
                        shape = RoundedCornerShape(previewCorner),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Box(
                                Modifier
                                    .size(if (settings.apkDialogStyle == "hero") 40.dp else 28.dp)
                                    .clip(RoundedCornerShape(previewCorner / 2))
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Rounded.PlayArrow, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            }
                            Column(Modifier.weight(1f)) {
                                Text("app-debug.apk", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                                Text(stringResource(apkDescRes), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
            OutlinedButton(
                onClick = {
                    onReset()
                    Toast.makeText(context, R.string.appearance_reset_confirm, Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = SoraTokens.PrimaryCtaHeight),
            ) { Text(stringResource(R.string.reset_appearance)) }
        }
    }
}

@Composable
fun DiagnosticsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var filter by remember { mutableStateOf("all") }
    var allEvents by remember { mutableStateOf<List<DiagnosticEvent>>(emptyList()) }
    var events by remember { mutableStateOf<List<DiagnosticEvent>>(emptyList()) }
    fun reload() {
        val loaded = NativeCore.diagnosticsList("all")
        allEvents = loaded
        events = if (filter == "all") loaded else loaded.filter { it.severity == filter }
    }
    LaunchedEffect(filter) { reload() }
    val warnCount = remember(allEvents) { allEvents.count { it.severity == "warn" } }
    val errorCount = remember(allEvents) { allEvents.count { it.severity == "error" } }
    val fmt = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.MEDIUM) }
    ResponsiveColumn(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(SoraTokens.ScreenPadding)) {
        Column(verticalArrangement = Arrangement.spacedBy(SoraTokens.CardGap)) {
            SoraTopBar(title = stringResource(R.string.diagnostics_title), onBack = onBack, actions = {
                IconButton(onClick = { ShareUtils.copyText(context, "sora-diagnostics", NativeCore.exportDiagnostics()) }) { Icon(Icons.Rounded.ContentCopy, stringResource(R.string.copy)) }
                IconButton(onClick = { ShareUtils.shareLog(context, "sora-diagnostics.txt", NativeCore.exportDiagnostics()) }) { Icon(Icons.Rounded.Share, stringResource(R.string.share)) }
                IconButton(onClick = { NativeCore.clearDiagnostics(); reload() }) { Icon(Icons.Rounded.DeleteOutline, stringResource(R.string.clear)) }
            })
            BannerCard(stringResource(R.string.badge_redacted), stringResource(R.string.diagnostics_redaction_note), StatusTone.Info, Icons.Rounded.Security)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricStatTile(
                    label = stringResource(R.string.diag_kpi_total),
                    value = "${allEvents.size}",
                    icon = Icons.Rounded.BugReport,
                    accent = MaterialTheme.colorScheme.primary,
                    selected = filter == "all",
                    onClick = { filter = "all" },
                    modifier = Modifier.weight(1f),
                )
                MetricStatTile(
                    label = stringResource(R.string.diag_kpi_warnings),
                    value = "$warnCount",
                    icon = Icons.Rounded.WarningAmber,
                    accent = Color(0xFFD97706),
                    selected = filter == "warn",
                    onClick = { filter = "warn" },
                    modifier = Modifier.weight(1f),
                )
                MetricStatTile(
                    label = stringResource(R.string.diag_kpi_errors),
                    value = "$errorCount",
                    icon = Icons.Rounded.Close,
                    accent = MaterialTheme.colorScheme.error,
                    selected = filter == "error",
                    onClick = { filter = "error" },
                    modifier = Modifier.weight(1f),
                )
            }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("all" to R.string.diagnostics_filter_all, "info" to R.string.diagnostics_filter_info, "warn" to R.string.diagnostics_filter_warn, "error" to R.string.diagnostics_filter_error).forEach { (id, res) ->
                    FilterChip(filter == id, { filter = id }, { Text(stringResource(res)) })
                }
            }
            if (events.isEmpty()) {
                EmptyStateCard(Icons.Rounded.BugReport, stringResource(R.string.diagnostics_title), stringResource(R.string.diagnostics_empty))
            } else {
                SegmentedCard {
                    events.forEachIndexed { idx, ev ->
                        val (tone, barColor) = when (ev.severity) {
                            "error" -> StatusTone.Error to MaterialTheme.colorScheme.error
                            "warn" -> StatusTone.Warning to Color(0xFFF59E0B)
                            else -> StatusTone.Info to MaterialTheme.colorScheme.primary
                        }
                        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                            Box(Modifier.width(4.dp).fillMaxHeight().background(barColor.copy(alpha = 0.75f)))
                            Column(Modifier.weight(1f).padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                        StatusChip(ev.severity.uppercase(), tone)
                                        Text(ev.category, style = MaterialTheme.typography.labelMedium, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Text(fmt.format(Date(ev.timestampMs)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Text(ev.message, style = MaterialTheme.typography.bodyMedium)
                                ev.recoveryHint?.let { Text(stringResource(R.string.diagnostics_hint_prefix, it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
                            }
                        }
                        if (idx < events.lastIndex) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AboutScreen(initInfo: InitResult, onBack: () -> Unit) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val caps = initInfo.capabilities
    val coreVer = initInfo.coreVersion.ifEmpty { BuildConfig.VERSION_NAME }
    val primaryAbi = caps?.abi?.ifBlank { null } ?: Build.SUPPORTED_ABIS.firstOrNull().orEmpty()
    val abiFull = caps?.fullToolchainSupported ?: primaryAbi.contains("64")
    val abiDetails = caps?.summary ?: Build.SUPPORTED_ABIS.joinToString(", ")
    val deviceModel = remember {
        val mfr = Build.MANUFACTURER.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString() }
        if (Build.MODEL.startsWith(mfr, ignoreCase = true)) Build.MODEL else "$mfr ${Build.MODEL}"
    }
    val githubUrl = stringResource(R.string.about_github_url)
    val youtubeUrl = stringResource(R.string.about_youtube_url)
    val linkError = stringResource(R.string.about_open_link_error)
    val shareSubject = stringResource(R.string.about_share_subject)
    val summaryText = remember(coreVer, primaryAbi, abiDetails, deviceModel) {
        buildString {
            appendLine("sora.ide v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            appendLine("Package: ${BuildConfig.APPLICATION_ID}")
            appendLine("Rust core: $coreVer (151 JNI)")
            appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("ABI: $abiDetails")
            appendLine("Device: $deviceModel")
            appendLine("GitHub: $githubUrl")
            append("YouTube: $youtubeUrl")
        }
    }

    fun openExternalUrl(url: String) {
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }.onFailure {
            Toast.makeText(context, linkError, Toast.LENGTH_SHORT).show()
        }
    }

    ResponsiveColumn(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(SoraTokens.ScreenPadding)) {
        Column(verticalArrangement = Arrangement.spacedBy(SoraTokens.CardGap)) {
            SoraTopBar(title = stringResource(R.string.about_title), onBack = onBack)

            // Centered Expressive Hero Card
            HeroGradientCard(contentPadding = PaddingValues(22.dp)) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    SoraBrandMark(size = 72.dp)
                    Text(
                        stringResource(R.string.app_name),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.ExtraBold,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        stringResource(R.string.tagline),
                        style = MaterialTheme.typography.bodyMedium,
                        color = cs.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        StatusChip("v${BuildConfig.VERSION_NAME}", StatusTone.Info)
                        StatusChip("${stringResource(R.string.badge_rust_core)} $coreVer", StatusTone.Success)
                        StatusChip(primaryAbi, if (abiFull) StatusTone.Neutral else StatusTone.Warning)
                        StatusChip(stringResource(R.string.about_chip_api_range), StatusTone.Neutral)
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Button(
                            onClick = { ShareUtils.shareText(context, shareSubject, summaryText) },
                            modifier = Modifier.weight(1f),
                            shape = MaterialTheme.shapes.medium,
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.about_share_btn), maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = { ShareUtils.copyText(context, "sora-about", summaryText) },
                            modifier = Modifier.weight(1f),
                            shape = MaterialTheme.shapes.medium,
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.about_copy_summary_btn), maxLines = 1)
                        }
                    }
                }
            }

            // 2x2 Material 3 Metric Stat Grid
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MetricStatTile(
                    label = stringResource(R.string.about_stat_version),
                    value = "v${BuildConfig.VERSION_NAME}",
                    sublabel = stringResource(R.string.about_stat_build, BuildConfig.VERSION_CODE),
                    icon = Icons.Rounded.Info,
                    accent = cs.primary,
                    modifier = Modifier.weight(1f),
                )
                MetricStatTile(
                    label = stringResource(R.string.about_stat_android),
                    value = Build.VERSION.RELEASE,
                    sublabel = stringResource(R.string.about_stat_api, Build.VERSION.SDK_INT),
                    icon = Icons.Rounded.PhoneAndroid,
                    accent = Color(0xFF0F766E),
                    modifier = Modifier.weight(1f),
                )
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MetricStatTile(
                    label = stringResource(R.string.about_stat_abi),
                    value = primaryAbi,
                    sublabel = stringResource(if (abiFull) R.string.about_stat_64bit else R.string.about_stat_32bit),
                    icon = Icons.Rounded.Memory,
                    accent = if (abiFull) Color(0xFF7C3AED) else Color(0xFFD97706),
                    modifier = Modifier.weight(1f),
                )
                MetricStatTile(
                    label = stringResource(R.string.about_stat_engine),
                    value = stringResource(R.string.about_stat_jni, 151),
                    sublabel = stringResource(R.string.about_stat_core_fmt, coreVer),
                    icon = Icons.Rounded.Layers,
                    accent = Color(0xFF0284C7),
                    modifier = Modifier.weight(1f),
                )
            }

            // Platform Highlights
            SectionHeader(stringResource(R.string.about_highlights_title))
            SegmentedCard {
                SegmentedRow(
                    title = stringResource(R.string.about_hl_linux_title),
                    subtitle = stringResource(R.string.about_hl_linux_desc),
                    icon = Icons.Rounded.Terminal,
                    iconTint = Color(0xFF0F766E),
                )
                SegmentedRow(
                    title = stringResource(R.string.about_hl_editor_title),
                    subtitle = stringResource(R.string.about_hl_editor_desc),
                    icon = Icons.Rounded.Code,
                    iconTint = Color(0xFF2563EB),
                )
                SegmentedRow(
                    title = stringResource(R.string.about_hl_ship_title),
                    subtitle = stringResource(R.string.about_hl_ship_desc),
                    icon = Icons.Rounded.Key,
                    iconTint = Color(0xFF7C3AED),
                )
                SegmentedRow(
                    title = stringResource(R.string.about_hl_ai_title),
                    subtitle = stringResource(R.string.about_hl_ai_desc),
                    icon = Icons.Rounded.AutoAwesome,
                    iconTint = Color(0xFFD97706),
                    showDivider = false,
                )
            }

            // Developer Showcase Card
            SectionHeader(stringResource(R.string.about_developer_title))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.extraLarge,
                color = cs.surfaceContainerLow,
                border = BorderStroke(1.dp, cs.primary.copy(alpha = 0.25f)),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .clip(CircleShape)
                                .background(Brush.linearGradient(listOf(cs.primary, cs.tertiary))),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                "AJ",
                                color = cs.onPrimary,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.ExtraBold,
                            )
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                stringResource(R.string.about_developer_name),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                stringResource(R.string.about_developer_channel),
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant,
                            )
                        }
                        StatusChip(stringResource(R.string.about_developer_badge), StatusTone.Info)
                    }

                    // GitHub link card
                    AboutLinkCard(
                        title = stringResource(R.string.about_github_title),
                        subtitle = stringResource(R.string.about_github_subtitle),
                        icon = Icons.Rounded.Code,
                        accent = cs.primary,
                        onOpen = { openExternalUrl(githubUrl) },
                        onCopy = { ShareUtils.copyText(context, "github-url", githubUrl) },
                    )

                    // YouTube link card
                    AboutLinkCard(
                        title = stringResource(R.string.about_youtube_title),
                        subtitle = stringResource(R.string.about_youtube_subtitle),
                        icon = Icons.Rounded.PlayArrow,
                        accent = Color(0xFFDC2626),
                        onOpen = { openExternalUrl(youtubeUrl) },
                        onCopy = { ShareUtils.copyText(context, "youtube-url", youtubeUrl) },
                    )
                }
            }

            // Tap-to-copy System Info
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SectionHeader(stringResource(R.string.about_system_title))
                Text(
                    stringResource(R.string.about_tap_to_copy),
                    style = MaterialTheme.typography.labelSmall,
                    color = cs.onSurfaceVariant,
                )
            }
            SegmentedCard {
                SegmentedRow(
                    title = stringResource(R.string.about_package_id),
                    subtitle = BuildConfig.APPLICATION_ID,
                    trailing = { Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp), tint = cs.onSurfaceVariant) },
                    onClick = { ShareUtils.copyText(context, "package-id", BuildConfig.APPLICATION_ID) },
                )
                SegmentedRow(
                    title = stringResource(R.string.about_version_code),
                    subtitle = "${BuildConfig.VERSION_CODE} (${BuildConfig.VERSION_NAME})",
                    trailing = { Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp), tint = cs.onSurfaceVariant) },
                    onClick = { ShareUtils.copyText(context, "version-code", "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})") },
                )
                SegmentedRow(
                    title = stringResource(R.string.about_core_version),
                    subtitle = coreVer,
                    trailing = { Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp), tint = cs.onSurfaceVariant) },
                    onClick = { ShareUtils.copyText(context, "core-version", coreVer) },
                )
                SegmentedRow(
                    title = stringResource(R.string.about_abi),
                    subtitle = abiDetails,
                    trailing = { Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp), tint = cs.onSurfaceVariant) },
                    onClick = { ShareUtils.copyText(context, "device-abi", abiDetails) },
                )
                SegmentedRow(
                    title = stringResource(R.string.about_device_model),
                    subtitle = deviceModel,
                    trailing = { Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp), tint = cs.onSurfaceVariant) },
                    showDivider = false,
                    onClick = { ShareUtils.copyText(context, "device-model", deviceModel) },
                )
            }

            Text(
                stringResource(R.string.about_footer),
                style = MaterialTheme.typography.labelSmall,
                color = cs.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun AboutLinkCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    onOpen: () -> Unit,
    onCopy: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = cs.surfaceContainer,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.24f)),
        onClick = onOpen,
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ExpressiveIconBadge(icon = icon, tint = accent, size = 40.dp)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onCopy) {
                Icon(
                    Icons.Rounded.ContentCopy,
                    contentDescription = stringResource(R.string.about_copy_link_desc),
                    modifier = Modifier.size(18.dp),
                    tint = cs.onSurfaceVariant,
                )
            }
            Surface(
                shape = CircleShape,
                color = accent.copy(alpha = 0.14f),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        stringResource(R.string.about_open_btn),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = accent,
                    )
                    Icon(
                        Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(13.dp),
                    )
                }
            }
        }
    }
}

