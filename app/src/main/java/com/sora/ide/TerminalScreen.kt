package com.sora.ide

import android.graphics.Color as AndroidColor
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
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
        Column(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                Icons.Rounded.Terminal,
                contentDescription = null,
                modifier = Modifier.size(56.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(16.dp))
            Text(
                stringResource(R.string.terminal_not_ready_title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.terminal_not_ready_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(20.dp))
            Button(onClick = onOpenLinux) { Text(stringResource(R.string.terminal_go_linux)) }
            TextButton(onClick = onBack) { Text(stringResource(R.string.back)) }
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
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(8.dp))
                TabRow(selectedTabIndex = panelTab) {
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
                Spacer(Modifier.height(12.dp))
                Column(
                    modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (panelTab == 0) {
                        Button(
                            onClick = { Terminals.add(context, settings.fastProot); showPanel = false },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.terminal_new_shell))
                        }
                        if (Terminals.sessions.isEmpty()) {
                            Text(
                                stringResource(R.string.terminal_no_shells),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            SegmentedCard {
                                Terminals.sessions.forEachIndexed { idx, shell ->
                                    SegmentedRow(
                                        title = stringResource(R.string.terminal_shell_name, shell.id),
                                        subtitle = if (shell.exited) stringResource(R.string.terminal_exited) else "/root",
                                        icon = Icons.Rounded.Terminal,
                                        showDivider = idx < Terminals.sessions.lastIndex,
                                        onClick = { Terminals.current = shell; showPanel = false },
                                        trailing = {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                if (shell == Terminals.current) {
                                                    StatusChip(stringResource(R.string.status_ready), StatusTone.Success)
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
                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Text(cmd.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                            Text(
                                                cmd.description,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                            Surface(
                                                shape = MaterialTheme.shapes.small,
                                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                                modifier = Modifier.fillMaxWidth(),
                                            ) {
                                                Text(
                                                    cmd.command,
                                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                                    modifier = Modifier.padding(10.dp),
                                                )
                                            }
                                            cmd.note?.let { note ->
                                                Text(
                                                    note,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.primary,
                                                )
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
                                            androidx.compose.material3.HorizontalDivider(
                                                modifier = Modifier.padding(horizontal = 14.dp),
                                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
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

    Column(modifier = Modifier.fillMaxSize()) {
        // Top session strip
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, tonalElevation = 1.dp) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back))
                }
                Terminals.sessions.forEach { shell ->
                    FilterChip(
                        selected = shell == Terminals.current,
                        onClick = { Terminals.current = shell },
                        label = {
                            Text(
                                stringResource(R.string.terminal_shell_name, shell.id),
                                maxLines = 1,
                            )
                        },
                    )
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
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.terminal_no_shells), style = MaterialTheme.typography.bodyMedium)
                    Button(onClick = { Terminals.add(context, settings.fastProot) }) {
                        Text(stringResource(R.string.terminal_new_shell))
                    }
                }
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

        // Extra keys bar
        Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                FilterChip(
                    selected = Terminals.ctrl,
                    onClick = { Terminals.ctrl = !Terminals.ctrl },
                    label = { Text("CTRL", fontFamily = FontFamily.Monospace) },
                )
                FilterChip(
                    selected = Terminals.alt,
                    onClick = { Terminals.alt = !Terminals.alt },
                    label = { Text("ALT", fontFamily = FontFamily.Monospace) },
                )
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
                    TextButton(
                        onClick = { Terminals.send(code, appendEnter = false) },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        Text(label, fontFamily = FontFamily.Monospace)
                    }
                }
                IconButton(onClick = { Terminals.pasteFromClipboard(context) }) {
                    Icon(Icons.Rounded.ContentPaste, contentDescription = stringResource(R.string.terminal_paste))
                }
                IconButton(onClick = { Terminals.showKeyboard(context) }) {
                    Icon(Icons.Rounded.Keyboard, contentDescription = stringResource(R.string.terminal_keyboard))
                }
            }
        }
    }
}
