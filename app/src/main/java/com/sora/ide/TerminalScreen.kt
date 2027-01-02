package com.sora.ide

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.termux.terminal.TextStyle
import com.termux.view.TerminalView

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TerminalScreen(
    settings: AppSettings,
    onBack: () -> Unit,
    onOpenLinux: () -> Unit,
) {
    val context = LocalContext.current
    val linux by Linux.state.collectAsStateWithLifecycle()
    val palettes = remember { NativeCore.terminalPalettes() }
    val palette = palettes.find { it.id == settings.terminalScheme } ?: palettes.firstOrNull()
    val bgInt = remember(palette) {
        runCatching { AndroidColor.parseColor(palette?.background ?: "#0B1020") }.getOrDefault(AndroidColor.BLACK)
    }
    val fgInt = remember(palette) {
        runCatching { AndroidColor.parseColor(palette?.foreground ?: "#E6ECFF") }.getOrDefault(AndroidColor.WHITE)
    }
    val cursorInt = remember(palette) {
        runCatching { AndroidColor.parseColor(palette?.cursor ?: "#93BAFD") }.getOrDefault(AndroidColor.CYAN)
    }

    var showPanel by remember { mutableStateOf(false) }
    var panelTab by remember { mutableIntStateOf(1) } // 0 = Shells, 1 = Quick commands
    val quickCommands = remember { NativeCore.quickCommands() }

    LaunchedEffect(Unit) {
        Linux.refresh()
        if (Linux.ready() && Terminals.sessions.isEmpty()) {
            Terminals.add(context, settings.fastProot)
        }
    }

    if (!linux.ready) {
        Box(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            ResponsiveColumn {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(SoraTokens.CardGap),
                ) {
                    EmptyStateCard(
                        icon = Icons.Rounded.Terminal,
                        title = stringResource(R.string.terminal_not_ready_title),
                        body = stringResource(R.string.terminal_not_ready_body),
                        actionLabel = stringResource(R.string.terminal_go_linux),
                        onAction = onOpenLinux,
                    )
                    TextButton(onClick = onBack) { Text(stringResource(R.string.back)) }
                }
            }
        }
        return
    }

    if (showPanel) {
        ModalBottomSheet(
            onDismissRequest = { showPanel = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            Column(modifier = Modifier.fillMaxWidth().fillMaxHeight(0.85f).padding(horizontal = 16.dp)) {
                Text(
                    stringResource(R.string.terminal_panel),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(10.dp))
                PrimaryTabRow(selectedTabIndex = panelTab) {
                    Tab(
                        selected = panelTab == 0,
                        onClick = { panelTab = 0 },
                        text = { Text(stringResource(R.string.terminal_tab_shells)) },
                    )
                    Tab(
                        selected = panelTab == 1,
                        onClick = { panelTab = 1 },
                        text = { Text(stringResource(R.string.terminal_tab_commands)) },
                    )
                }
                Spacer(Modifier.height(14.dp))
                Column(
                    modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (panelTab == 0) {
                        Button(
                            onClick = { Terminals.add(context, settings.fastProot); showPanel = false },
                            modifier = Modifier.fillMaxWidth().heightIn(min = SoraTokens.PrimaryCtaHeight),
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.terminal_new_shell))
                        }
                        if (Terminals.sessions.isEmpty()) {
                            EmptyStateCard(
                                icon = Icons.Rounded.Terminal,
                                title = stringResource(R.string.terminal_no_shells),
                                body = stringResource(R.string.terminal_tab_shells),
                            )
                        } else {
                            SegmentedCard {
                                Terminals.sessions.forEachIndexed { idx, shell ->
                                    SegmentedRow(
                                        title = stringResource(R.string.terminal_shell_name, shell.id),
                                        subtitle = if (shell.exited) stringResource(R.string.terminal_exited) else "/root",
                                        icon = Icons.Rounded.Terminal,
                                        iconTint = if (shell.exited) MaterialTheme.colorScheme.outline else Color(0xFF16A34A),
                                        showDivider = idx < Terminals.sessions.lastIndex,
                                        onClick = { Terminals.current = shell; showPanel = false },
                                        trailing = {
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                if (shell == Terminals.current) {
                                                    StatusChip(stringResource(R.string.terminal_active_label), StatusTone.Success)
                                                }
                                                IconButton(onClick = { Terminals.close(context, shell) }) {
                                                    Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.close))
                                                }
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    } else {
                        val groups = listOf(
                            "get_ready" to R.string.terminal_group_get_ready,
                            "ai_tools" to R.string.terminal_group_ai_tools,
                            "handy" to R.string.terminal_group_handy,
                        )
                        groups.forEach { (groupKey, titleRes) ->
                            val items = quickCommands.filter { it.group == groupKey }
                            if (items.isNotEmpty()) {
                                SectionHeader(stringResource(titleRes))
                                SegmentedCard {
                                    items.forEachIndexed { idx, cmd ->
                                        Column(
                                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                Text(cmd.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                                Text(
                                                    cmd.description,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                            ConsoleLogBox(text = cmd.command, emptyText = "")
                                            cmd.note?.let { note ->
                                                StatusChip(note, StatusTone.Info)
                                            }
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                                            ) {
                                                OutlinedButton(
                                                    onClick = {
                                                        Terminals.send(cmd.command, appendEnter = false)
                                                        showPanel = false
                                                    },
                                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                                ) { Text(stringResource(R.string.insert)) }
                                                Button(
                                                    onClick = {
                                                        Terminals.send(cmd.command, appendEnter = true)
                                                        showPanel = false
                                                    },
                                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                                ) {
                                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                                    Spacer(Modifier.width(4.dp))
                                                    Text(stringResource(R.string.run))
                                                }
                                            }
                                        }
                                        if (idx < items.lastIndex) {
                                            HorizontalDivider(
                                                modifier = Modifier.padding(horizontal = 14.dp),
                                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    val cs = MaterialTheme.colorScheme
    Column(modifier = Modifier.fillMaxSize()) {
        // Top session strip
        Surface(color = cs.surfaceContainerLow, border = BorderStroke(0.5.dp, cs.outlineVariant.copy(alpha = 0.4f))) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Surface(shape = CircleShape, color = cs.surfaceContainer, modifier = Modifier.size(36.dp)) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back), modifier = Modifier.size(18.dp))
                    }
                }
                Terminals.sessions.forEach { shell ->
                    val active = shell == Terminals.current
                    Surface(
                        shape = CircleShape,
                        color = if (active) cs.primaryContainer else cs.surfaceContainer,
                        border = BorderStroke(1.dp, if (active) cs.primary.copy(alpha = 0.6f) else cs.outlineVariant.copy(alpha = 0.4f)),
                        onClick = { Terminals.current = shell },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(
                                Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(if (shell.exited) cs.outline else Color(0xFF22C55E)),
                            )
                            Text(
                                stringResource(R.string.terminal_shell_name, shell.id),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                color = if (active) cs.onPrimaryContainer else cs.onSurface,
                                maxLines = 1,
                            )
                        }
                    }
                }
                IconButton(onClick = { Terminals.add(context, settings.fastProot) }) {
                    Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.terminal_new_shell))
                }
                IconButton(onClick = { showPanel = true }) {
                    Icon(Icons.Rounded.Tune, contentDescription = stringResource(R.string.terminal_panel))
                }
                IconButton(
                    enabled = Terminals.current != null,
                    onClick = {
                        Terminals.current?.let { Terminals.close(context, it) }
                        if (Terminals.sessions.isEmpty()) onBack()
                    },
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.close))
                }
            }
        }

        Terminals.lastError?.let { err ->
            Box(Modifier.padding(12.dp)) {
                BannerCard(
                    title = stringResource(R.string.terminal_error_title),
                    body = err,
                    tone = StatusTone.Error,
                    icon = Icons.Rounded.ErrorOutline,
                )
            }
        }

        if (Terminals.sessions.isEmpty()) {
            Box(
                modifier = Modifier.weight(1f).fillMaxWidth().padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                EmptyStateCard(
                    icon = Icons.Rounded.Terminal,
                    title = stringResource(R.string.terminal_no_shells),
                    body = stringResource(R.string.terminal_tab_commands),
                    actionLabel = stringResource(R.string.terminal_new_shell),
                    onAction = { Terminals.add(context, settings.fastProot) },
                )
            }
        } else {
            AndroidView(
                factory = { ctx ->
                    TerminalView(ctx, null).apply {
                        setTerminalViewClient(Terminals)
                        setBackgroundColor(bgInt)
                        isFocusable = true
                        isFocusableInTouchMode = true
                        Terminals.view = this
                    }
                },
                update = { view ->
                    view.setBackgroundColor(bgInt)
                    val pxSize = android.util.TypedValue.applyDimension(
                        android.util.TypedValue.COMPLEX_UNIT_SP,
                        settings.terminalFontSp.toFloat(),
                        view.resources.displayMetrics,
                    ).toInt()
                    view.setTextSize(pxSize)
                    Terminals.current?.session?.let { session ->
                        session.emulator?.mColors?.mCurrentColors?.let { colors ->
                            colors[TextStyle.COLOR_INDEX_BACKGROUND] = bgInt
                            colors[TextStyle.COLOR_INDEX_FOREGROUND] = fgInt
                            colors[TextStyle.COLOR_INDEX_CURSOR] = cursorInt
                        }
                        if (view.mTermSession != session) {
                            view.attachSession(session)
                        }
                        view.onScreenUpdated()
                    }
                },
                onRelease = { Terminals.view = null },
                modifier = Modifier.fillMaxWidth().weight(1f).background(Color(bgInt)),
            )
        }

        // Extra keys bar with lit modifier toggles
        Surface(color = cs.surfaceContainerHigh, border = BorderStroke(0.5.dp, cs.outlineVariant.copy(alpha = 0.4f))) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                listOf("CTRL" to Terminals.ctrl, "ALT" to Terminals.alt).forEach { (label, active) ->
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = if (active) cs.primary else cs.surfaceContainerLow,
                        contentColor = if (active) cs.onPrimary else cs.onSurface,
                        border = BorderStroke(1.dp, if (active) cs.primary else cs.outlineVariant.copy(alpha = 0.5f)),
                        onClick = {
                            if (label == "CTRL") Terminals.ctrl = !Terminals.ctrl
                            else Terminals.alt = !Terminals.alt
                        },
                    ) {
                        Text(
                            label,
                            style = MaterialTheme.typography.labelMedium,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        )
                    }
                }
                listOf(
                    "ESC" to "\u001b",
                    "TAB" to "\t",
                    "/" to "/",
                    "-" to "-",
                    "|" to "|",
                    "↑" to "\u001b[A",
                    "↓" to "\u001b[B",
                    "←" to "\u001b[D",
                    "→" to "\u001b[C",
                ).forEach { (label, code) ->
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = cs.surfaceContainerLow,
                        onClick = { Terminals.send(code, appendEnter = false) },
                    ) {
                        Text(
                            label,
                            style = MaterialTheme.typography.labelMedium,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        )
                    }
                }
                IconButton(onClick = { Terminals.pasteFromClipboard(context) }, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Rounded.ContentPaste, contentDescription = stringResource(R.string.terminal_paste), modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = { Terminals.showKeyboard(context) }, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Rounded.Keyboard, contentDescription = stringResource(R.string.terminal_keyboard), modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}
