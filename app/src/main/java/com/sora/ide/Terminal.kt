package com.sora.ide

import android.app.*
import android.content.*
import android.os.PowerManager
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.inputmethod.InputMethodManager
import androidx.compose.runtime.*
import com.termux.terminal.TerminalSession
import com.termux.terminal.TerminalSessionClient
import com.termux.view.TerminalView
import com.termux.view.TerminalViewClient

class TerminalService : Service() {
    private var lock: PowerManager.WakeLock? = null
    override fun onBind(intent: Intent?) = null
    override fun onCreate() {
        super.onCreate()
        lock = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "sora:terminal").apply { acquire() }
    }
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel("terminal", getString(R.string.terminal), NotificationManager.IMPORTANCE_LOW))
        startForeground(1, Notification.Builder(this, "terminal").setSmallIcon(R.drawable.ic_notify)
            .setContentTitle(getString(R.string.app_name)).setContentText(getString(R.string.running)).build())
        if (intent?.getBooleanExtra("release", false) == true && Terminals.sessions.isEmpty() && !Linux.state.value.busy) stopSelf()
        return START_NOT_STICKY
    }
    override fun onDestroy() { lock?.release(); super.onDestroy() }

    companion object {
        fun start(c: Context) { c.startForegroundService(Intent(c, TerminalService::class.java)) }
        fun release(c: Context) { runCatching { c.startService(Intent(c, TerminalService::class.java).putExtra("release", true)) } }
    }
}

object Terminals : TerminalSessionClient, TerminalViewClient {
    val sessions = mutableStateListOf<TerminalSession>()
    var current by mutableStateOf<TerminalSession?>(null)
    var ctrl by mutableStateOf(false)
    var alt by mutableStateOf(false)
    var view: TerminalView? = null

    fun add(c: Context) {
        val app = c.applicationContext
        TerminalService.start(app)
        val args = Linux.shell(app, "/bin/bash", "-l")
        val env = (System.getenv() + Linux.env(app)).map { "${it.key}=${it.value}" }.toTypedArray()
        val s = TerminalSession(args[0], app.filesDir.path, args.toTypedArray(), env, 4000, this)
        sessions.add(s)
        current = s
    }
    fun close(c: Context, s: TerminalSession) {
        s.finishIfRunning()
        sessions.remove(s)
        current = sessions.lastOrNull()
        TerminalService.release(c.applicationContext)
    }

    private fun refresh(s: TerminalSession) { if (view?.mTermSession == s) view?.onScreenUpdated() }
    private fun clipboard() = view?.context?.getSystemService(ClipboardManager::class.java)

    override fun onTextChanged(changedSession: TerminalSession) = refresh(changedSession)
    override fun onTitleChanged(changedSession: TerminalSession) {}
    override fun onSessionFinished(finishedSession: TerminalSession) = refresh(finishedSession)
    override fun onCopyTextToClipboard(session: TerminalSession, text: String) {
        clipboard()?.setPrimaryClip(ClipData.newPlainText("terminal", text))
    }
    override fun onPasteTextFromClipboard(session: TerminalSession?) {
        val text = clipboard()?.primaryClip?.getItemAt(0)?.coerceToText(view?.context) ?: return
        current?.emulator?.paste(text.toString())
    }
    override fun onBell(session: TerminalSession) {}
    override fun onColorsChanged(session: TerminalSession) = refresh(session)
    override fun onTerminalCursorStateChange(state: Boolean) {}
    override fun getTerminalCursorStyle(): Int? = null

    override fun onScale(scale: Float) = 1f
    override fun onSingleTapUp(e: MotionEvent) {
        val v = view ?: return
        v.requestFocus()
        v.context.getSystemService(InputMethodManager::class.java).showSoftInput(v, 0)
    }
    override fun shouldBackButtonBeMappedToEscape() = false
    override fun shouldEnforceCharBasedInput() = true
    override fun shouldUseCtrlSpaceWorkaround() = false
    override fun isTerminalViewSelected() = true
    override fun copyModeChanged(copyMode: Boolean) {}
    override fun onKeyDown(keyCode: Int, e: KeyEvent, session: TerminalSession) = false
    override fun onKeyUp(keyCode: Int, e: KeyEvent) = false
    override fun onLongPress(event: MotionEvent) = false
    override fun readControlKey() = ctrl
    override fun readAltKey() = alt
    override fun readShiftKey() = false
    override fun readFnKey() = false
    override fun onCodePoint(codePoint: Int, ctrlDown: Boolean, session: TerminalSession): Boolean {
        ctrl = false; alt = false
        return false
    }
    override fun onEmulatorSet() {}
    override fun logError(tag: String?, message: String?) {}
    override fun logWarn(tag: String?, message: String?) {}
    override fun logInfo(tag: String?, message: String?) {}
    override fun logDebug(tag: String?, message: String?) {}
    override fun logVerbose(tag: String?, message: String?) {}
    override fun logStackTraceWithMessage(tag: String?, message: String?, e: Exception?) {}
    override fun logStackTrace(tag: String?, e: Exception?) {}
}
