package com.sora.ide

import android.os.Build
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
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.text.DateFormat
import java.util.Date
import kotlin.math.roundToInt

@Composable
fun HomeScreen(
    initInfo: InitResult,
    onOpenSetup: () -> Unit,
    onOpenLinux: () -> Unit,
    onOpenTerminal: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenDiagnostics: () -> Unit,
) {
    val linux by Linux.state.collectAsStateWithLifecycle()
    val caps = initInfo.capabilities
    var diagCount by remember { mutableStateOf(NativeCore.diagnosticsList("all").size) }
    LaunchedEffect(linux.phase, linux.error) { diagCount = NativeCore.diagnosticsList("all").size }
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        diagCount = NativeCore.diagnosticsList("all").size
        onPauseOrDispose {}
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
            )
            Text(
                stringResource(R.string.tagline),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
        ) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(R.string.home_env_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    StatusChip(
                        text = stringResource(
                            when {
                                linux.busy -> R.string.status_busy
                                linux.ready -> R.string.status_ready
                                else -> R.string.status_missing
                            },
                        ),
                        tone = when {
                            linux.busy -> StatusTone.Info
                            linux.ready -> StatusTone.Success
                            else -> StatusTone.Warning
                        },
                    )
                }
                Text(
                    stringResource(if (linux.ready) R.string.home_env_ready else R.string.home_env_missing),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.9f),
                )
                Text(
                    stringResource(
                        R.string.home_engine_card,
                        initInfo.coreVersion.ifEmpty { BuildConfig.VERSION_NAME },
                        caps?.abi ?: Build.SUPPORTED_ABIS.firstOrNull().orEmpty(),
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = if (linux.ready) onOpenTerminal else onOpenLinux) {
                        Icon(
                            if (linux.ready) Icons.Rounded.Terminal else Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.size(6.dp))
                        Text(stringResource(if (linux.ready) R.string.open_terminal else R.string.install_linux))
                    }
                    OutlinedButton(onClick = onOpenSetup) {
                        Text(stringResource(R.string.setup_title))
                    }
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

        SectionHeader(stringResource(R.string.home_quick_actions))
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
                subtitle = stringResource(R.string.home_open_linux_desc),
                icon = Icons.Rounded.Terminal,
                trailing = { Icon(Icons.Rounded.ChevronRight, contentDescription = null) },
                onClick = onOpenLinux,
            )
            SegmentedRow(
                title = stringResource(R.string.home_open_terminal),
                subtitle = stringResource(
                    if (linux.ready) R.string.home_open_terminal_desc else R.string.home_open_terminal_locked,
                ),
                icon = Icons.Rounded.Terminal,
                trailing = {
                    if (Terminals.sessions.isNotEmpty()) {
                        StatusChip(
                            text = stringResource(R.string.terminal_active_count, Terminals.sessions.size),
                            tone = StatusTone.Success,
                        )
                    } else {
                        Icon(Icons.Rounded.ChevronRight, contentDescription = null)
                    }
                },
                onClick = onOpenTerminal,
            )
            SegmentedRow(
                title = stringResource(R.string.home_open_diagnostics),
                subtitle = stringResource(R.string.home_open_diagnostics_desc, diagCount),
                icon = Icons.Rounded.BugReport,
                trailing = { Icon(Icons.Rounded.ChevronRight, contentDescription = null) },
                onClick = onOpenDiagnostics,
            )
            SegmentedRow(
                title = stringResource(R.string.home_open_settings),
                subtitle = stringResource(R.string.home_open_settings_desc),
                icon = Icons.Rounded.Settings,
                trailing = { Icon(Icons.Rounded.ChevronRight, contentDescription = null) },
                showDivider = false,
                onClick = onOpenSettings,
            )
        }

        BannerCard(
            title = stringResource(R.string.app_name),
            body = stringResource(R.string.home_milestone_note),
            tone = StatusTone.Info,
            icon = Icons.Rounded.Info,
        )
    }
}

@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenAppearance: () -> Unit,
    onOpenLinux: () -> Unit,
    onOpenToolchain: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenAbout: () -> Unit,
    onReplayOnboarding: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        SoraTopBar(title = stringResource(R.string.settings), onBack = onBack)

        SegmentedCard {
            SegmentedRow(
                title = stringResource(R.string.settings_appearance),
                subtitle = stringResource(R.string.settings_appearance_desc),
                icon = Icons.Rounded.Palette,
                trailing = { Icon(Icons.Rounded.ChevronRight, contentDescription = null) },
                onClick = onOpenAppearance,
            )
            SegmentedRow(
                title = stringResource(R.string.settings_linux),
                subtitle = stringResource(R.string.settings_linux_desc),
                icon = Icons.Rounded.Terminal,
                trailing = { Icon(Icons.Rounded.ChevronRight, contentDescription = null) },
                onClick = onOpenLinux,
            )
            SegmentedRow(
                title = stringResource(R.string.settings_toolchain),
                subtitle = stringResource(R.string.settings_toolchain_desc),
                icon = Icons.Rounded.Memory,
                trailing = { Icon(Icons.Rounded.ChevronRight, contentDescription = null) },
                onClick = onOpenToolchain,
            )
            SegmentedRow(
                title = stringResource(R.string.settings_diagnostics),
                subtitle = stringResource(R.string.settings_diagnostics_desc),
                icon = Icons.Rounded.BugReport,
                trailing = { Icon(Icons.Rounded.ChevronRight, contentDescription = null) },
                showDivider = false,
                onClick = onOpenDiagnostics,
            )
        }

        SegmentedCard {
            SegmentedRow(
                title = stringResource(R.string.settings_permissions),
                subtitle = stringResource(R.string.settings_permissions_desc),
                icon = Icons.Rounded.Security,
                trailing = { Icon(Icons.Rounded.ChevronRight, contentDescription = null) },
                onClick = onOpenPermissions,
            )
            SegmentedRow(
                title = stringResource(R.string.settings_onboarding),
                subtitle = stringResource(R.string.settings_onboarding_desc),
                icon = Icons.Rounded.Refresh,
                trailing = { Icon(Icons.Rounded.ChevronRight, contentDescription = null) },
                onClick = onReplayOnboarding,
            )
            SegmentedRow(
                title = stringResource(R.string.settings_about),
                subtitle = stringResource(R.string.settings_about_desc),
                icon = Icons.Rounded.Info,
                trailing = { Icon(Icons.Rounded.ChevronRight, contentDescription = null) },
                showDivider = false,
                onClick = onOpenAbout,
            )
        }
    }
}

@Composable
fun AppearanceScreen(
    settings: AppSettings,
    onUpdate: ((AppSettings) -> AppSettings) -> Unit,
    onReset: () -> Unit,
    onBack: () -> Unit,
) {
    val dynamicSupported = Build.VERSION.SDK_INT >= 31
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        SoraTopBar(title = stringResource(R.string.appearance_title), onBack = onBack)

        SectionHeader(stringResource(R.string.section_theme))
        ConnectedChoiceGroup(
            options = listOf(
                "system" to stringResource(R.string.system),
                "light" to stringResource(R.string.light),
                "dark" to stringResource(R.string.dark),
            ),
            selected = settings.themeMode,
            onSelect = { mode -> onUpdate { it.copy(themeMode = mode) } },
        )
        SegmentedCard {
            SegmentedRow(
                title = stringResource(R.string.black),
                subtitle = stringResource(R.string.black_desc),
                trailing = {
                    Switch(
                        checked = settings.trueBlack,
                        onCheckedChange = { v -> onUpdate { it.copy(trueBlack = v) } },
                    )
                },
            )
            SegmentedRow(
                title = stringResource(R.string.dynamic),
                subtitle = stringResource(if (dynamicSupported) R.string.dynamic_desc else R.string.dynamic_unavailable),
                showDivider = false,
                trailing = {
                    Switch(
                        checked = settings.dynamicColor && dynamicSupported,
                        enabled = dynamicSupported,
                        onCheckedChange = { v -> onUpdate { it.copy(dynamicColor = v) } },
                    )
                },
            )
        }

        SectionHeader(stringResource(R.string.section_accent))
        val accents = listOf(
            "amber" to R.string.accent_amber,
            "blue" to R.string.accent_blue,
            "green" to R.string.accent_green,
            "rose" to R.string.accent_rose,
            "teal" to R.string.accent_teal,
            "violet" to R.string.accent_violet,
        )
        SegmentedCard(contentPadding = PaddingValues(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                accents.forEach { (id, labelRes) ->
                    val selected = settings.accent == id
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .clip(MaterialTheme.shapes.medium)
                            .clickable { onUpdate { it.copy(accent = id) } }
                            .padding(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(accentSwatch(id))
                                .then(
                                    if (selected) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                    else Modifier,
                                ),
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            stringResource(labelRes),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        )
                    }
                }
            }
        }

        SectionHeader(stringResource(R.string.section_corners))
        ConnectedChoiceGroup(
            options = listOf(
                "sharp" to stringResource(R.string.corners_sharp),
                "normal" to stringResource(R.string.corners_normal),
                "round" to stringResource(R.string.corners_round),
            ),
            selected = settings.corners,
            onSelect = { c -> onUpdate { it.copy(corners = c) } },
        )

        SectionHeader(stringResource(R.string.section_text_size))
        SegmentedCard(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(stringResource(R.string.section_text_size), style = MaterialTheme.typography.titleSmall)
                Text(
                    stringResource(R.string.text_scale_label, (settings.textScale * 100).roundToInt()),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Slider(
                value = settings.textScale,
                onValueChange = { v -> onUpdate { it.copy(textScale = v) } },
                valueRange = 0.85f..1.4f,
                steps = 10,
            )
        }

        SectionHeader(stringResource(R.string.section_animations))
        ConnectedChoiceGroup(
            options = listOf(
                "full" to stringResource(R.string.anim_full),
                "reduced" to stringResource(R.string.anim_reduced),
                "off" to stringResource(R.string.anim_off),
            ),
            selected = settings.animations,
            onSelect = { a -> onUpdate { it.copy(animations = a) } },
        )

        SectionHeader(stringResource(R.string.section_behavior))
        SegmentedCard {
            SegmentedRow(
                title = stringResource(R.string.predictive_back),
                subtitle = stringResource(R.string.predictive_back_desc),
                trailing = {
                    Switch(
                        checked = settings.predictiveBack,
                        onCheckedChange = { v -> onUpdate { it.copy(predictiveBack = v) } },
                    )
                },
            )
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.apk_dialog_style), style = MaterialTheme.typography.titleSmall)
                ConnectedChoiceGroup(
                    options = listOf(
                        "compact" to stringResource(R.string.apk_style_compact),
                        "detail" to stringResource(R.string.apk_style_detail),
                        "hero" to stringResource(R.string.apk_style_hero),
                    ),
                    selected = settings.apkDialogStyle,
                    onSelect = { st -> onUpdate { it.copy(apkDialogStyle = st) } },
                )
            }
        }

        OutlinedButton(onClick = onReset, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.reset_appearance))
        }
    }
}

@Composable
fun DiagnosticsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var filter by remember { mutableStateOf("all") }
    var events by remember { mutableStateOf<List<DiagnosticEvent>>(emptyList()) }
    fun reload() {
        events = NativeCore.diagnosticsList(filter)
    }
    LaunchedEffect(filter) { reload() }
    val fmt = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.MEDIUM) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        SoraTopBar(
            title = stringResource(R.string.diagnostics_title),
            onBack = onBack,
            actions = {
                IconButton(onClick = { ShareUtils.copyText(context, "sora-diagnostics", NativeCore.exportDiagnostics()) }) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = stringResource(R.string.copy))
                }
                IconButton(onClick = { ShareUtils.shareLog(context, "sora-diagnostics.txt", NativeCore.exportDiagnostics()) }) {
                    Icon(Icons.Rounded.Share, contentDescription = stringResource(R.string.share))
                }
                IconButton(onClick = {
                    NativeCore.clearDiagnostics()
                    reload()
                }) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = stringResource(R.string.clear))
                }
            },
        )

        BannerCard(
            title = stringResource(R.string.diagnostics_title),
            body = stringResource(R.string.diagnostics_redaction_note),
            tone = StatusTone.Info,
            icon = Icons.Rounded.Security,
        )

        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf(
                "all" to R.string.diagnostics_filter_all,
                "info" to R.string.diagnostics_filter_info,
                "warn" to R.string.diagnostics_filter_warn,
                "error" to R.string.diagnostics_filter_error,
            ).forEach { (id, labelRes) ->
                FilterChip(
                    selected = filter == id,
                    onClick = { filter = id },
                    label = { Text(stringResource(labelRes)) },
                )
            }
        }

        if (events.isEmpty()) {
            SegmentedCard(contentPadding = PaddingValues(20.dp)) {
                Text(
                    stringResource(R.string.diagnostics_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            SegmentedCard {
                events.forEachIndexed { idx, ev ->
                    val tone = when (ev.severity) {
                        "error" -> StatusTone.Error
                        "warn" -> StatusTone.Warning
                        else -> StatusTone.Info
                    }
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                StatusChip(ev.severity.uppercase(), tone)
                                Text(
                                    ev.category,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontFamily = FontFamily.Monospace,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text(
                                fmt.format(Date(ev.timestampMs)),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(ev.message, style = MaterialTheme.typography.bodyMedium)
                        ev.recoveryHint?.let { hint ->
                            Text(
                                stringResource(R.string.diagnostics_hint_prefix, hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    if (idx < events.lastIndex) {
                        androidx.compose.material3.HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun AboutScreen(initInfo: InitResult, onBack: () -> Unit) {
    val licenses = remember { NativeCore.licenses() }
    val caps = initInfo.capabilities
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        SoraTopBar(title = stringResource(R.string.about_title), onBack = onBack)

        SegmentedCard {
            SegmentedRow(
                title = stringResource(R.string.about_app_version),
                subtitle = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
            )
            SegmentedRow(
                title = stringResource(R.string.about_core_version),
                subtitle = initInfo.coreVersion.ifEmpty { BuildConfig.VERSION_NAME },
            )
            SegmentedRow(
                title = stringResource(R.string.about_android_version),
                subtitle = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            )
            SegmentedRow(
                title = stringResource(R.string.about_abi),
                subtitle = caps?.summary ?: Build.SUPPORTED_ABIS.joinToString(", "),
                showDivider = false,
            )
        }

        SectionHeader(stringResource(R.string.about_credits_title))
        SegmentedCard(contentPadding = PaddingValues(16.dp)) {
            Text(stringResource(R.string.about_credits_body), style = MaterialTheme.typography.bodyMedium)
        }

        SectionHeader(stringResource(R.string.about_licenses_title))
        BannerCard(
            title = stringResource(R.string.about_licenses_title),
            body = stringResource(R.string.about_licenses_note),
            tone = StatusTone.Warning,
            icon = Icons.Rounded.Info,
        )
        SegmentedCard {
            licenses.forEachIndexed { i, lic ->
                SegmentedRow(
                    title = "${lic.name} (${lic.version})",
                    subtitle = "${lic.license} • ${lic.note}\n${lic.source}",
                    showDivider = i < licenses.lastIndex,
                )
            }
        }
    }
}
