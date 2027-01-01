package com.sora.ide

import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.text.DateFormat
import java.util.Date
import kotlin.math.roundToInt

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
) {
    val context = LocalContext.current
    val linux by Linux.state.collectAsStateWithLifecycle()
    val caps = initInfo.capabilities
    var diagCount by remember { mutableStateOf(NativeCore.diagnosticsList("all").size) }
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
    LifecycleResumeEffect(Unit) { reload(); onPauseOrDispose {} }

    renameTarget?.let { proj ->
        var value by remember(proj.id) { mutableStateOf(proj.name) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text(stringResource(R.string.home_rename_title)) },
            text = { OutlinedTextField(value = value, onValueChange = { value = it }, singleLine = true, modifier = Modifier.fillMaxWidth()) },
            confirmButton = {
                Button(onClick = {
                    renameTarget = null
                    NativeCore.projectRename(proj.id, value).onFailure { projectError = it.message }
                    reload()
                }) { Text(stringResource(R.string.confirm)) }
            },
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
            confirmButton = {
                Button(onClick = {
                    pkgTarget = null
                    NativeCore.projectChangePackage(proj.id, value).onFailure { projectError = it.message }
                    reload()
                }) { Text(stringResource(R.string.confirm)) }
            },
            dismissButton = { TextButton(onClick = { pkgTarget = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    deleteTarget?.let { proj ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text(stringResource(R.string.home_delete_title, proj.name)) },
            text = { Text(stringResource(R.string.home_delete_body)) },
            confirmButton = {
                Button(onClick = {
                    deleteTarget = null
                    NativeCore.projectDelete(proj.id).onFailure { projectError = it.message }
                    reload()
                }) { Text(stringResource(R.string.home_menu_delete)) }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.tagline), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = onOpenSettings) { Icon(Icons.Rounded.Settings, contentDescription = stringResource(R.string.settings)) }
        }

        // Primary project actions: New, Open, Clone, Import
        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onNewProject) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(4.dp))
                Text(stringResource(R.string.home_action_new))
            }
            OutlinedButton(onClick = onOpenFileManager) {
                Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(4.dp))
                Text(stringResource(R.string.home_action_open))
            }
            OutlinedButton(onClick = onCloneRepo) {
                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(4.dp))
                Text(stringResource(R.string.home_action_clone))
            }
            OutlinedButton(onClick = onImportProject) {
                Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(4.dp))
                Text(stringResource(R.string.home_action_import))
            }
        }

        // Continue card for most recent project
        projects.firstOrNull()?.takeIf { search.isBlank() && filter == "all" && sort == "recent" }?.let { recent ->
            Surface(
                modifier = Modifier.fillMaxWidth().clickable { onOpenProject(recent) },
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.78f),
            ) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    StatusChip(stringResource(R.string.home_continue), StatusTone.Info)
                    Text(recent.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    Text("${recent.packageName} • ${recent.language}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f))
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

        projectError?.let { BannerCard(title = stringResource(R.string.status_error), body = it, tone = StatusTone.Error) }

        // Recent projects search, filter, sort
        SectionHeader(stringResource(R.string.home_recent_projects))
        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            placeholder = { Text(stringResource(R.string.home_search_projects)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("all" to R.string.home_filter_all, "kotlin" to R.string.home_filter_kotlin, "java" to R.string.home_filter_java, "other" to R.string.home_filter_other).forEach { (id, res) ->
                FilterChip(selected = filter == id, onClick = { filter = id }, label = { Text(stringResource(res)) })
            }
            listOf("recent" to R.string.home_sort_recent, "name" to R.string.home_sort_name).forEach { (id, res) ->
                FilterChip(selected = sort == id, onClick = { sort = id }, label = { Text(stringResource(res)) })
            }
        }

        if (projects.isEmpty()) {
            SegmentedCard(contentPadding = PaddingValues(18.dp)) {
                Text(stringResource(R.string.home_no_projects), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            SegmentedCard {
                projects.forEachIndexed { idx, proj ->
                    var menuOpen by remember { mutableStateOf(false) }
                    SegmentedRow(
                        title = proj.name,
                        subtitle = "${proj.packageName} • ${proj.language} • API ${proj.minSdk}–${proj.targetSdk}",
                        icon = Icons.Rounded.Code,
                        showDivider = idx < projects.lastIndex,
                        onClick = { onOpenProject(proj) },
                        trailing = {
                            IconButton(onClick = { menuOpen = true }) { Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.ws_more)) }
                            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                DropdownMenuItem(text = { Text(stringResource(R.string.home_menu_rename)) }, onClick = { menuOpen = false; renameTarget = proj })
                                DropdownMenuItem(text = { Text(stringResource(R.string.home_menu_change_pkg)) }, onClick = { menuOpen = false; pkgTarget = proj })
                                DropdownMenuItem(text = { Text(stringResource(R.string.home_menu_export)) }, onClick = {
                                    menuOpen = false
                                    NativeCore.projectExportZip(proj.id).onSuccess { zipPath ->
                                        Toast.makeText(context, context.getString(R.string.home_export_ready, zipPath), Toast.LENGTH_LONG).show()
                                    }.onFailure { projectError = it.message }
                                })
                                DropdownMenuItem(text = { Text(stringResource(R.string.home_menu_delete)) }, onClick = { menuOpen = false; deleteTarget = proj })
                            }
                        },
                    )
                }
            }
        }

        // Environment & quick tools
        SectionHeader(stringResource(R.string.home_env_title))
        SegmentedCard {
            SegmentedRow(
                title = stringResource(R.string.home_open_setup),
                subtitle = stringResource(R.string.home_open_setup_desc),
                icon = Icons.Rounded.Memory,
                trailing = { Icon(Icons.Rounded.ChevronRight, contentDescription = null) },
                onClick = onOpenSetup,
            )
            SegmentedRow(
                title = stringResource(R.string.home_open_linux),
                subtitle = stringResource(if (linux.ready) R.string.home_env_ready else R.string.home_env_missing),
                icon = Icons.Rounded.Terminal,
                trailing = {
                    StatusChip(stringResource(if (linux.ready) R.string.status_ready else R.string.status_missing), if (linux.ready) StatusTone.Success else StatusTone.Warning)
                },
                onClick = onOpenLinux,
            )
            SegmentedRow(
                title = stringResource(R.string.home_open_terminal),
                subtitle = stringResource(if (linux.ready) R.string.home_open_terminal_desc else R.string.home_open_terminal_locked),
                icon = Icons.Rounded.PlayArrow,
                trailing = { Icon(Icons.Rounded.ChevronRight, contentDescription = null) },
                onClick = onOpenTerminal,
            )
            SegmentedRow(
                title = stringResource(R.string.home_open_diagnostics),
                subtitle = stringResource(R.string.home_open_diagnostics_desc, diagCount),
                icon = Icons.Rounded.BugReport,
                trailing = { Icon(Icons.Rounded.ChevronRight, contentDescription = null) },
                showDivider = false,
                onClick = onOpenDiagnostics,
            )
        }

        BannerCard(title = stringResource(R.string.app_name), body = stringResource(R.string.home_milestone_note), tone = StatusTone.Info, icon = Icons.Rounded.Info)
    }
}

@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenAppearance: () -> Unit,
    onOpenEditor: () -> Unit,
    onOpenLinux: () -> Unit,
    onOpenToolchain: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenAbout: () -> Unit,
    onReplayOnboarding: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        SoraTopBar(title = stringResource(R.string.settings), onBack = onBack)

        SegmentedCard {
            SegmentedRow(title = stringResource(R.string.settings_appearance), subtitle = stringResource(R.string.settings_appearance_desc), icon = Icons.Rounded.Palette, trailing = { Icon(Icons.Rounded.ChevronRight, null) }, onClick = onOpenAppearance)
            SegmentedRow(title = stringResource(R.string.settings_editor), subtitle = stringResource(R.string.settings_editor_desc), icon = Icons.Rounded.Edit, trailing = { Icon(Icons.Rounded.ChevronRight, null) }, onClick = onOpenEditor)
            SegmentedRow(title = stringResource(R.string.settings_linux), subtitle = stringResource(R.string.settings_linux_desc), icon = Icons.Rounded.Terminal, trailing = { Icon(Icons.Rounded.ChevronRight, null) }, onClick = onOpenLinux)
            SegmentedRow(title = stringResource(R.string.settings_toolchain), subtitle = stringResource(R.string.settings_toolchain_desc), icon = Icons.Rounded.Memory, trailing = { Icon(Icons.Rounded.ChevronRight, null) }, onClick = onOpenToolchain)
            SegmentedRow(title = stringResource(R.string.settings_diagnostics), subtitle = stringResource(R.string.settings_diagnostics_desc), icon = Icons.Rounded.BugReport, trailing = { Icon(Icons.Rounded.ChevronRight, null) }, showDivider = false, onClick = onOpenDiagnostics)
        }

        SegmentedCard {
            SegmentedRow(title = stringResource(R.string.settings_permissions), subtitle = stringResource(R.string.settings_permissions_desc), icon = Icons.Rounded.Security, trailing = { Icon(Icons.Rounded.ChevronRight, null) }, onClick = onOpenPermissions)
            SegmentedRow(title = stringResource(R.string.settings_onboarding), subtitle = stringResource(R.string.settings_onboarding_desc), icon = Icons.Rounded.Refresh, trailing = { Icon(Icons.Rounded.ChevronRight, null) }, onClick = onReplayOnboarding)
            SegmentedRow(title = stringResource(R.string.settings_about), subtitle = stringResource(R.string.settings_about_desc), icon = Icons.Rounded.Info, trailing = { Icon(Icons.Rounded.ChevronRight, null) }, showDivider = false, onClick = onOpenAbout)
        }
    }
}

@Composable
fun AppearanceScreen(settings: AppSettings, onUpdate: ((AppSettings) -> AppSettings) -> Unit, onReset: () -> Unit, onBack: () -> Unit) {
    val dynamicSupported = Build.VERSION.SDK_INT >= 31
    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        SoraTopBar(title = stringResource(R.string.appearance_title), onBack = onBack)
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
        SectionHeader(stringResource(R.string.section_accent))
        val accents = listOf("amber" to R.string.accent_amber, "blue" to R.string.accent_blue, "green" to R.string.accent_green, "rose" to R.string.accent_rose, "teal" to R.string.accent_teal, "violet" to R.string.accent_violet)
        SegmentedCard(contentPadding = PaddingValues(14.dp)) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                accents.forEach { (id, res) ->
                    val sel = settings.accent == id
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clip(MaterialTheme.shapes.medium).clickable { onUpdate { it.copy(accent = id) } }.padding(6.dp)) {
                        Box(Modifier.size(38.dp).clip(CircleShape).background(accentSwatch(id)).then(if (sel) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier))
                        Spacer(Modifier.height(4.dp))
                        Text(stringResource(res), style = MaterialTheme.typography.labelSmall, fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal)
                    }
                }
            }
        }
        SectionHeader(stringResource(R.string.section_corners))
        ConnectedChoiceGroup(
            options = listOf("sharp" to stringResource(R.string.corners_sharp), "normal" to stringResource(R.string.corners_normal), "round" to stringResource(R.string.corners_round)),
            selected = settings.corners,
            onSelect = { c -> onUpdate { it.copy(corners = c) } },
        )
        SectionHeader(stringResource(R.string.section_text_size))
        SegmentedCard(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(stringResource(R.string.section_text_size), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(R.string.text_scale_label, (settings.textScale * 100).roundToInt()), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            }
            Slider(settings.textScale, { v -> onUpdate { it.copy(textScale = v) } }, valueRange = 0.85f..1.4f, steps = 10)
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
            }
        }
        OutlinedButton(onClick = onReset, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.reset_appearance)) }
    }
}

@Composable
fun DiagnosticsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var filter by remember { mutableStateOf("all") }
    var events by remember { mutableStateOf<List<DiagnosticEvent>>(emptyList()) }
    fun reload() { events = NativeCore.diagnosticsList(filter) }
    LaunchedEffect(filter) { reload() }
    val fmt = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.MEDIUM) }
    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SoraTopBar(title = stringResource(R.string.diagnostics_title), onBack = onBack, actions = {
            IconButton(onClick = { ShareUtils.copyText(context, "sora-diagnostics", NativeCore.exportDiagnostics()) }) { Icon(Icons.Rounded.ContentCopy, stringResource(R.string.copy)) }
            IconButton(onClick = { ShareUtils.shareLog(context, "sora-diagnostics.txt", NativeCore.exportDiagnostics()) }) { Icon(Icons.Rounded.Share, stringResource(R.string.share)) }
            IconButton(onClick = { NativeCore.clearDiagnostics(); reload() }) { Icon(Icons.Rounded.DeleteOutline, stringResource(R.string.clear)) }
        })
        BannerCard(stringResource(R.string.diagnostics_title), stringResource(R.string.diagnostics_redaction_note), StatusTone.Info, Icons.Rounded.Security)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("all" to R.string.diagnostics_filter_all, "info" to R.string.diagnostics_filter_info, "warn" to R.string.diagnostics_filter_warn, "error" to R.string.diagnostics_filter_error).forEach { (id, res) ->
                FilterChip(filter == id, { filter = id }, { Text(stringResource(res)) })
            }
        }
        if (events.isEmpty()) {
            SegmentedCard(contentPadding = PaddingValues(20.dp)) { Text(stringResource(R.string.diagnostics_empty), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        } else {
            SegmentedCard {
                events.forEachIndexed { idx, ev ->
                    val tone = when (ev.severity) { "error" -> StatusTone.Error; "warn" -> StatusTone.Warning; else -> StatusTone.Info }
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
                    if (idx < events.lastIndex) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                }
            }
        }
    }
}

@Composable
fun AboutScreen(initInfo: InitResult, onBack: () -> Unit) {
    val licenses = remember { NativeCore.licenses() }
    val caps = initInfo.capabilities
    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        SoraTopBar(title = stringResource(R.string.about_title), onBack = onBack)
        SegmentedCard {
            SegmentedRow(stringResource(R.string.about_app_version), "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            SegmentedRow(stringResource(R.string.about_core_version), initInfo.coreVersion.ifEmpty { BuildConfig.VERSION_NAME })
            SegmentedRow(stringResource(R.string.about_android_version), "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            SegmentedRow(stringResource(R.string.about_abi), caps?.summary ?: Build.SUPPORTED_ABIS.joinToString(", "), showDivider = false)
        }
        SectionHeader(stringResource(R.string.about_credits_title))
        SegmentedCard(contentPadding = PaddingValues(16.dp)) { Text(stringResource(R.string.about_credits_body), style = MaterialTheme.typography.bodyMedium) }
        SectionHeader(stringResource(R.string.about_licenses_title))
        BannerCard(stringResource(R.string.about_licenses_title), stringResource(R.string.about_licenses_note), StatusTone.Warning, Icons.Rounded.Info)
        SegmentedCard {
            licenses.forEachIndexed { i, lic ->
                SegmentedRow("${lic.name} (${lic.version})", "${lic.license} • ${lic.note}\n${lic.source}", showDivider = i < licenses.lastIndex)
            }
        }
    }
}
