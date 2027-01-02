package com.sora.ide

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.PowerManager
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.inputmethod.InputMethodManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.termux.terminal.TerminalSession
import com.termux.terminal.TerminalSessionClient
import com.termux.view.TerminalView
import com.termux.view.TerminalViewClient

class TerminalService : Service() {
    private var lock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?) = null

    override fun onCreate() {
        super.onCreate()
        val pm = getSystemService(PowerManager::class.java)
        lock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "sora.ide:terminal").apply {
            setReferenceCounted(false)
            acquire(60 * 60 * 1000L)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, getString(R.string.terminal), NotificationManager.IMPORTANCE_LOW),
        )
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val text = intent?.getStringExtra(EXTRA_STATUS)
            ?: when {
                Linux.state.value.busy -> getString(R.string.service_installing)
                Terminals.sessions.isNotEmpty() -> getString(R.string.service_shells_running, Terminals.sessions.size)
                else -> getString(R.string.running)
            }
        val notification = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(text)
            .setContentIntent(openApp)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        if (intent?.getBooleanExtra(EXTRA_RELEASE, false) == true &&
            Terminals.sessions.isEmpty() &&
            !Linux.state.value.busy
        ) {
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        lock?.let { if (it.isHeld) it.release() }
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "sora_terminal"
        private const val NOTIFICATION_ID = 1001
        private const val EXTRA_RELEASE = "release"
        private const val EXTRA_STATUS = "status"

        fun start(context: Context, status: String? = null) {
            val intent = Intent(context, TerminalService::class.java).apply {
                if (status != null) putExtra(EXTRA_STATUS, status)
            }
            runCatching { context.startForegroundService(intent) }
        }

        fun release(context: Context) {
            val intent = Intent(context, TerminalService::class.java).putExtra(EXTRA_RELEASE, true)
            runCatching { context.startService(intent) }
        }
    }
}

class ManagedShell(
    val id: Int,
    val session: TerminalSession,
    var exited: Boolean = false,
)

object Terminals : TerminalSessionClient, TerminalViewClient {
    val sessions = mutableStateListOf<ManagedShell>()
    var current by mutableStateOf<ManagedShell?>(null)
    var ctrl by mutableStateOf(false)
    var alt by mutableStateOf(false)
    var lastError by mutableStateOf<String?>(null)
    var view: TerminalView? = null
    private var nextId = 1

    fun add(context: Context, fastProot: Boolean): Boolean {
        val app = context.applicationContext
        val spec = NativeCore.buildShellSpec(listOf("/bin/bash", "-l"), fastProot).getOrElse { err ->
            lastError = err.message ?: err.javaClass.simpleName
            NativeCore.recordDiagnostic("error", "terminal", lastError.orEmpty(), "Ensure Ubuntu 24.04 is installed.")
            return false
        }
        lastError = null
        val argv = buildList {
            add(spec.executable)
            addAll(spec.args)
        }.toTypedArray()
        val envMap = LinkedHashMap<String, String>()
        envMap.putAll(System.getenv())
        envMap.putAll(spec.env)
        val env = envMap.map { "${it.key}=${it.value}" }.toTypedArray()

        val session = TerminalSession(spec.executable, spec.cwd, argv, env, 4000, this)
        val managed = ManagedShell(id = nextId++, session = session)
        sessions.add(managed)
        current = managed
        TerminalService.start(app, app.getString(R.string.service_shells_running, sessions.size))
        NativeCore.recordDiagnostic("info", "terminal", "Opened shell #${managed.id}")
        return true
    }

    fun close(context: Context, shell: ManagedShell) {
        runCatching { shell.session.finishIfRunning() }
        sessions.remove(shell)
        current = sessions.lastOrNull()
        val app = context.applicationContext
        if (sessions.isEmpty()) {
            TerminalService.release(app)
        } else {
            TerminalService.start(app, app.getString(R.string.service_shells_running, sessions.size))
        }
    }

    fun send(text: String, appendEnter: Boolean): Boolean {
        val target = current?.session ?: return false
        val payload = NativeCore.sanitizeTerminalInput(text, appendEnter).getOrElse {
            lastError = it.message
            return false
        }
        target.write(payload)
        return true
    }

    fun pasteFromClipboard(context: Context) {
        val clip = context.getSystemService(ClipboardManager::class.java)
            ?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()
            ?: return
        current?.session?.emulator?.paste(clip)
    }

    fun showKeyboard(context: Context) {
        val v = view ?: return
        v.requestFocus()
        context.getSystemService(InputMethodManager::class.java)
            ?.showSoftInput(v, InputMethodManager.SHOW_IMPLICIT)
    }

    private fun refresh(changed: TerminalSession) {
        if (view?.mTermSession == changed) {
            view?.onScreenUpdated()
        }
    }

    private fun clipboard() = view?.context?.getSystemService(ClipboardManager::class.java)

    override fun onTextChanged(changedSession: TerminalSession) = refresh(changedSession)
    override fun onTitleChanged(changedSession: TerminalSession) {}
    override fun onSessionFinished(finishedSession: TerminalSession) {
        sessions.find { it.session == finishedSession }?.let {
            it.exited = true
            NativeCore.recordDiagnostic("info", "terminal", "Shell #${it.id} exited")
        }
        refresh(finishedSession)
    }
    override fun onCopyTextToClipboard(session: TerminalSession, text: String) {
        clipboard()?.setPrimaryClip(ClipData.newPlainText("sora-terminal", text))
    }
    override fun onPasteTextFromClipboard(session: TerminalSession?) {
        val ctx = view?.context ?: return
        pasteFromClipboard(ctx)
    }
    override fun onBell(session: TerminalSession) {}
    override fun onColorsChanged(session: TerminalSession) = refresh(session)
    override fun onTerminalCursorStateChange(state: Boolean) {}
    override fun getTerminalCursorStyle(): Int? = null

    override fun onScale(scale: Float) = 1f
    override fun onSingleTapUp(e: MotionEvent) {
        val v = view ?: return
        v.requestFocus()
        v.context.getSystemService(InputMethodManager::class.java)?.showSoftInput(v, 0)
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
        ctrl = false
        alt = false
        return false
    }
    override fun onEmulatorSet() {}
    override fun logError(tag: String?, message: String?) {
        if (!message.isNullOrBlank()) NativeCore.recordDiagnostic("error", tag ?: "termux", message)
    }
    override fun logWarn(tag: String?, message: String?) {
        if (!message.isNullOrBlank()) NativeCore.recordDiagnostic("warn", tag ?: "termux", message)
    }
    override fun logInfo(tag: String?, message: String?) {}
    override fun logDebug(tag: String?, message: String?) {}
    override fun logVerbose(tag: String?, message: String?) {}
    override fun logStackTraceWithMessage(tag: String?, message: String?, e: Exception?) {
        NativeCore.recordDiagnostic("error", tag ?: "termux", "${message.orEmpty()}: ${e?.message.orEmpty()}")
    }
    override fun logStackTrace(tag: String?, e: Exception?) {
        NativeCore.recordDiagnostic("error", tag ?: "termux", e?.message ?: e?.javaClass?.simpleName.orEmpty())
    }
}
