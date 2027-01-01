package com.sora.ide

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.termux.view.TerminalView

@Composable
fun LinuxScreen(back: () -> Unit, terminal: () -> Unit) {
    val c = LocalContext.current
    val s by Linux.state.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
        TextButton(back) { Text(stringResource(R.string.back)) }
        Text(stringResource(R.string.linux), style = MaterialTheme.typography.headlineMedium)
        val ready = Linux.ready(c)
        Text(stringResource(if (!s.busy && ready) R.string.l_ready else s.step))
        if (s.busy) {
            val p = s.progress
            if (p == null) LinearProgressIndicator(Modifier.fillMaxWidth())
            else LinearProgressIndicator({ p }, Modifier.fillMaxWidth())
        }
        if (s.files > 0) Text(stringResource(R.string.files_count, s.files))
        Text(s.output)
        s.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        when {
            s.busy -> OutlinedButton({ Linux.stop() }) { Text(stringResource(R.string.stop)) }
            ready -> {
                Button(terminal) { Text(stringResource(R.string.terminal)) }
                OutlinedButton({ Linux.selfTest(c) }) { Text(stringResource(R.string.selftest)) }
            }
            else -> Button({ Linux.install(c) }) { Text(stringResource(if (s.error == null) R.string.install_linux else R.string.retry)) }
        }
    }
}

@Composable
fun TerminalScreen(back: () -> Unit) {
    val c = LocalContext.current
    LaunchedEffect(Unit) { if (Terminals.sessions.isEmpty()) Terminals.add(c) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            TextButton(back) { Text(stringResource(R.string.back)) }
            Terminals.sessions.forEachIndexed { i, s ->
                FilterChip(s == Terminals.current, { Terminals.current = s }, { Text("${i + 1}") })
            }
            TextButton({ Terminals.add(c) }) { Text("+") }
            TextButton({
                Terminals.current?.let { Terminals.close(c, it) }
                if (Terminals.sessions.isEmpty()) back()
            }) { Text(stringResource(R.string.close)) }
        }
        AndroidView(
            factory = {
                TerminalView(it, null).apply {
                    setTerminalViewClient(Terminals)
                    setTextSize((14 * resources.displayMetrics.scaledDensity).toInt())
                    setBackgroundColor(android.graphics.Color.BLACK)
                    isFocusable = true
                    isFocusableInTouchMode = true
                    Terminals.view = this
                }
            },
            update = { v -> Terminals.current?.let { v.attachSession(it); v.onScreenUpdated() } },
            onRelease = { Terminals.view = null },
            modifier = Modifier.fillMaxWidth().weight(1f)
        )
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            FilterChip(Terminals.ctrl, { Terminals.ctrl = !Terminals.ctrl }, { Text("CTRL") })
            FilterChip(Terminals.alt, { Terminals.alt = !Terminals.alt }, { Text("ALT") })
            listOf("ESC" to "\u001b", "TAB" to "\t", "↑" to "\u001b[A", "↓" to "\u001b[B", "←" to "\u001b[D", "→" to "\u001b[C")
                .forEach { (label, code) -> TextButton({ Terminals.current?.write(code) }) { Text(label) } }
        }
    }
}
