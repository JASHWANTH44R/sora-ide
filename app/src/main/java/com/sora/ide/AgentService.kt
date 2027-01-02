package com.sora.ide

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.PowerManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Foreground service keeping AI agent streaming turns alive when the user switches apps,
 * with a live notification and Stop action.
 */
class AgentService : Service() {
    private var lock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?) = null

    override fun onCreate() {
        super.onCreate()
        val pm = getSystemService(PowerManager::class.java)
        lock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "sora.ide:agent").apply {
            setReferenceCounted(false)
            acquire(15 * 60 * 1000L)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            AgentController.stop()
            stopSelf()
            return START_NOT_STICKY
        }
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, getString(R.string.agent_channel_name), NotificationManager.IMPORTANCE_LOW),
        )
        val status = intent?.getStringExtra(EXTRA_STATUS) ?: getString(R.string.agent_notif_running)
        val notif = buildNotification(status)
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIFICATION_ID, notif)
        }
        if (intent?.getBooleanExtra(EXTRA_RELEASE, false) == true) {
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        lock?.let { if (it.isHeld) it.release() }
        super.onDestroy()
    }

    private fun buildNotification(status: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, AgentService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle(getString(R.string.agent_notif_title))
            .setContentText(status)
            .setContentIntent(openIntent)
            .addAction(Notification.Action.Builder(null, getString(R.string.stop), stopIntent).build())
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "sora_agent"
        private const val NOTIFICATION_ID = 4202
        private const val ACTION_STOP = "com.sora.ide.AGENT_STOP"
        private const val EXTRA_STATUS = "status"
        private const val EXTRA_RELEASE = "release"

        fun start(context: Context, status: String) {
            val i = Intent(context, AgentService::class.java).putExtra(EXTRA_STATUS, status)
            runCatching { context.startForegroundService(i) }
        }

        fun release(context: Context) {
            val i = Intent(context, AgentService::class.java).putExtra(EXTRA_RELEASE, true)
            runCatching { context.stopService(i) }
        }
    }
}

object AgentController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _turn = MutableStateFlow(AgentTurnSnapshot())
    val turn: StateFlow<AgentTurnSnapshot> = _turn.asStateFlow()
    private var pollJob: Job? = null

    fun refresh() {
        _turn.value = NativeCore.agentSnapshot()
    }

    fun startPolling(context: Context) {
        pollJob?.cancel()
        pollJob = scope.launch {
            AgentService.start(context, context.getString(R.string.agent_notif_running))
            while (isActive) {
                val snap = NativeCore.agentSnapshot()
                _turn.value = snap
                if (!snap.busy) {
                    AgentService.release(context)
                    break
                }
                delay(180L)
            }
        }
    }

    fun send(
        context: Context,
        sessionId: String,
        projectPath: String,
        text: String,
        attachments: List<String>,
        apiKey: String,
        fastProot: Boolean,
        onError: (String) -> Unit = {},
    ) {
        scope.launch {
            val res = NativeCore.agentSend(sessionId, projectPath, text, attachments, apiKey, fastProot)
            res.onSuccess {
                _turn.value = it
                startPolling(context)
            }.onFailure { err -> onError(err.message ?: "Agent error") }
        }
    }

    fun answerPermission(context: Context, decision: String, onError: (String) -> Unit = {}) {
        scope.launch {
            val res = NativeCore.agentAnswerPermission(decision)
            res.onSuccess {
                _turn.value = it
                startPolling(context)
            }.onFailure { err -> onError(err.message ?: "Permission error") }
        }
    }

    fun respondPlan(
        context: Context,
        sessionId: String,
        projectPath: String,
        approved: Boolean,
        feedback: String,
        apiKey: String,
        fastProot: Boolean,
        onError: (String) -> Unit = {},
    ) {
        scope.launch {
            val res = NativeCore.agentRespondPlan(sessionId, projectPath, approved, feedback, apiKey, fastProot)
            res.onSuccess {
                _turn.value = it
                startPolling(context)
            }.onFailure { err -> onError(err.message ?: "Plan error") }
        }
    }

    fun stop() {
        NativeCore.agentStop()
    }
}
