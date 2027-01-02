package com.sora.ide

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.provider.MediaStore
import android.provider.Settings
import android.widget.Toast
import androidx.core.content.FileProvider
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
import java.io.File

/**
 * Foreground service that keeps Gradle builds running even with the screen off
 * using a partial WakeLock and live notification with Stop action.
 */
class BuildService : Service() {
    private var lock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?) = null

    override fun onCreate() {
        super.onCreate()
        val pm = getSystemService(PowerManager::class.java)
        lock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "sora.ide:build").apply {
            setReferenceCounted(false)
            acquire(30 * 60 * 1000L) // 30-min safety timeout
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            BuildController.stop()
            stopSelf()
            return START_NOT_STICKY
        }

        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, getString(R.string.build_channel_name), NotificationManager.IMPORTANCE_LOW),
        )
        val status = intent?.getStringExtra(EXTRA_STATUS) ?: getString(R.string.build_running)
        val notif = buildNotification(status)
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIFICATION_ID, notif)
        }

        if (intent?.getBooleanExtra(EXTRA_RELEASE, false) == true && !BuildController.state.value.busy) {
            val doneMsg = intent.getStringExtra(EXTRA_DONE_MSG)
            if (!doneMsg.isNullOrBlank()) {
                val resultNotif = Notification.Builder(this, CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_notify)
                    .setContentTitle(getString(R.string.app_name))
                    .setContentText(doneMsg)
                    .setAutoCancel(true)
                    .setContentIntent(openAppIntent())
                    .build()
                manager.notify(RESULT_NOTIFICATION_ID, resultNotif)
            }
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        lock?.let { if (it.isHeld) it.release() }
        super.onDestroy()
    }

    private fun openAppIntent(): PendingIntent = PendingIntent.getActivity(
        this,
        0,
        Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        },
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun buildNotification(status: String): Notification {
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, BuildService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stopAction = Notification.Action.Builder(
            null,
            getString(R.string.stop),
            stopIntent,
        ).build()
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle(getString(R.string.build_notif_title))
            .setContentText(status)
            .setContentIntent(openAppIntent())
            .addAction(stopAction)
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "sora_build"
        private const val NOTIFICATION_ID = 1002
        private const val RESULT_NOTIFICATION_ID = 1003
        private const val ACTION_STOP = "com.sora.ide.action.STOP_BUILD"
        private const val EXTRA_RELEASE = "release"
        private const val EXTRA_STATUS = "status"
        private const val EXTRA_DONE_MSG = "done_msg"

        fun start(context: Context, status: String) {
            val intent = Intent(context, BuildService::class.java).putExtra(EXTRA_STATUS, status)
            runCatching { context.startForegroundService(intent) }
        }

        fun updateStatus(context: Context, status: String) {
            val manager = context.getSystemService(NotificationManager::class.java)
            val openApp = PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                },
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val stopIntent = PendingIntent.getService(
                context,
                1,
                Intent(context, BuildService::class.java).setAction(ACTION_STOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val notif = Notification.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notify)
                .setContentTitle(context.getString(R.string.build_notif_title))
                .setContentText(status)
                .setContentIntent(openApp)
                .addAction(Notification.Action.Builder(null, context.getString(R.string.stop), stopIntent).build())
                .setOngoing(true)
                .build()
            runCatching { manager.notify(NOTIFICATION_ID, notif) }
        }

        fun release(context: Context, doneMessage: String? = null) {
            val intent = Intent(context, BuildService::class.java).apply {
                putExtra(EXTRA_RELEASE, true)
                if (doneMessage != null) putExtra(EXTRA_DONE_MSG, doneMessage)
            }
            runCatching { context.startService(intent) }
        }
    }
}

/**
 * Receives runtime logs and uncaught crashes broadcast by debug builds of user projects:
 *   action: `com.sora.ide.ACTION_APP_LOG` or `com.sora.ide.ACTION_APP_CRASH`
 *   extras: `package`, `level`, `tag`, `message`, `stack_trace`
 */
class AppLogReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != ACTION_APP_LOG && action != ACTION_APP_CRASH) return
        val pkg = (intent.getStringExtra("package") ?: "user.app").take(120)
        val rawLevel = (intent.getStringExtra("level") ?: if (action == ACTION_APP_CRASH) "F" else "I").uppercase().take(1)
        val level = if (rawLevel in setOf("V", "D", "I", "W", "E", "F")) rawLevel else "I"
        val tag = (intent.getStringExtra("tag") ?: if (action == ACTION_APP_CRASH) "Crash" else "App").take(64)
        val rawMsg = intent.getStringExtra("message") ?: return
        if (rawMsg.isBlank()) return
        val message = NativeCore.redact(rawMsg.take(4_000))
        val stack = NativeCore.redact(intent.getStringExtra("stack_trace").orEmpty().take(16_000))
        NativeCore.appLogPush(pkg, level, tag, message, stack)
        BuildController.refreshAppLogs()
    }

    companion object {
        const val ACTION_APP_LOG = "com.sora.ide.ACTION_APP_LOG"
        const val ACTION_APP_CRASH = "com.sora.ide.ACTION_APP_CRASH"
    }
}

object BuildController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(BuildStateSnapshot())
    val state: StateFlow<BuildStateSnapshot> = _state.asStateFlow()

    private val _appLogs = MutableStateFlow<List<AppLogEntry>>(emptyList())
    val appLogs: StateFlow<List<AppLogEntry>> = _appLogs.asStateFlow()

    private val _pendingArtifact = MutableStateFlow<BuildArtifact?>(null)
    val pendingArtifact: StateFlow<BuildArtifact?> = _pendingArtifact.asStateFlow()

    private var workerJob: Job? = null
    private var pollJob: Job? = null
    private var lastFilter = "all"
    private var lastQuery = ""

    fun refresh() {
        if (NativeCore.isLoaded) {
            _state.value = NativeCore.buildSnapshot()
            refreshAppLogs(lastFilter, lastQuery)
        }
    }

    fun refreshAppLogs(levelFilter: String = lastFilter, query: String = lastQuery) {
        lastFilter = levelFilter
        lastQuery = query
        if (NativeCore.isLoaded) {
            _appLogs.value = NativeCore.appLogList(levelFilter, query)
        }
    }

    fun dismissArtifact() {
        _pendingArtifact.value = null
    }

    fun clearBuildOutput() {
        NativeCore.buildClear()
        refresh()
    }

    fun clearAppLogs() {
        NativeCore.appLogClear()
        refreshAppLogs()
    }

    fun stop() {
        NativeCore.buildStop()
    }

    fun startBuild(
        context: Context,
        project: ProjectRecord,
        command: String,
        rebuild: Boolean,
        settings: AppSettings,
    ) {
        if (workerJob?.isActive == true) return
        val app = context.applicationContext
        _pendingArtifact.value = null
        BuildService.start(app, app.getString(R.string.build_notif_starting, command))
        pollJob?.cancel()
        pollJob = scope.launch {
            var tick = 0
            while (isActive) {
                val snap = NativeCore.buildSnapshot()
                _state.value = snap
                if (tick % 4 == 0 && snap.statusMessage.isNotBlank()) {
                    BuildService.updateStatus(app, snap.statusMessage)
                }
                tick++
                delay(250)
            }
        }
        workerJob = scope.launch {
            var doneMsg: String? = null
            try {
                val finalState = NativeCore.buildRun(project.id, project.path, command, rebuild, settings)
                _state.value = finalState
                doneMsg = if (finalState.ok) {
                    app.getString(R.string.build_succeeded)
                } else {
                    finalState.error ?: app.getString(R.string.build_failed)
                }
                if (finalState.ok && finalState.artifact != null) {
                    _pendingArtifact.value = finalState.artifact
                }
            } finally {
                pollJob?.cancel()
                _state.value = NativeCore.buildSnapshot()
                BuildService.release(app, doneMsg)
            }
        }
    }

    fun startSignedRelease(
        context: Context,
        project: ProjectRecord,
        task: String,
        keystoreId: String,
        storePass: String,
        keyPass: String,
        settings: AppSettings,
    ) {
        if (workerJob?.isActive == true) return
        val app = context.applicationContext
        _pendingArtifact.value = null
        BuildService.start(app, app.getString(R.string.build_notif_starting, task))
        pollJob?.cancel()
        pollJob = scope.launch {
            var tick = 0
            while (isActive) {
                val snap = NativeCore.buildSnapshot()
                _state.value = snap
                if (tick % 4 == 0 && snap.statusMessage.isNotBlank()) {
                    BuildService.updateStatus(app, snap.statusMessage)
                }
                tick++
                delay(250)
            }
        }
        workerJob = scope.launch {
            var doneMsg: String? = null
            try {
                val finalState = NativeCore.buildSignedRelease(project.id, project.path, task, keystoreId, storePass, keyPass, settings)
                _state.value = finalState
                doneMsg = if (finalState.ok) {
                    app.getString(R.string.build_succeeded)
                } else {
                    finalState.error ?: app.getString(R.string.build_failed)
                }
                if (finalState.ok && finalState.artifact != null) {
                    _pendingArtifact.value = finalState.artifact
                }
            } finally {
                pollJob?.cancel()
                _state.value = NativeCore.buildSnapshot()
                BuildService.release(app, doneMsg)
            }
        }
    }

    fun loadAllTasks(project: ProjectRecord, fastProot: Boolean, onDone: (Result<List<GradleTaskInfo>>) -> Unit) {
        scope.launch {
            _state.value = _state.value.copy(tasksLoading = true, tasksError = null)
            val res = NativeCore.buildLoadTasks(project.id, project.path, fastProot)
            _state.value = NativeCore.buildSnapshot()
            launch(Dispatchers.Main) { onDone(res) }
        }
    }
}

object ApkActions {
    fun installApk(context: Context, artifact: BuildArtifact) {
        val file = File(artifact.path)
        if (!file.exists()) {
            Toast.makeText(context, R.string.build_artifact_missing, Toast.LENGTH_LONG).show()
            return
        }
        if (Build.VERSION.SDK_INT >= 26 && !context.packageManager.canRequestPackageInstalls()) {
            runCatching {
                val intent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}"),
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
            }
            Toast.makeText(context, R.string.build_install_perm_hint, Toast.LENGTH_LONG).show()
            return
        }
        runCatching {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }.onFailure {
            Toast.makeText(context, it.message ?: context.getString(R.string.status_error), Toast.LENGTH_LONG).show()
        }
    }

    fun saveToDownloads(context: Context, artifact: BuildArtifact) {
        val file = File(artifact.path)
        if (!file.exists()) {
            Toast.makeText(context, R.string.build_artifact_missing, Toast.LENGTH_LONG).show()
            return
        }
        val mime = if (artifact.kind == "aab") "application/octet-stream" else "application/vnd.android.package-archive"
        val res = runCatching {
            if (Build.VERSION.SDK_INT >= 29) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, artifact.fileName)
                    put(MediaStore.Downloads.MIME_TYPE, mime)
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/sora.ide")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: error("Could not create Downloads entry.")
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    file.inputStream().use { inp -> inp.copyTo(out) }
                } ?: error("Could not write to Downloads.")
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                context.contentResolver.update(uri, values, null, null)
            } else {
                @Suppress("DEPRECATION")
                val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "sora.ide")
                dir.mkdirs()
                file.copyTo(File(dir, artifact.fileName), overwrite = true)
            }
            artifact.fileName
        }
        res.onSuccess { name ->
            Toast.makeText(context, context.getString(R.string.build_saved_downloads, name), Toast.LENGTH_LONG).show()
        }.onFailure { err ->
            Toast.makeText(context, err.message ?: context.getString(R.string.status_error), Toast.LENGTH_LONG).show()
        }
    }

    fun shareArtifact(context: Context, artifact: BuildArtifact) {
        val file = File(artifact.path)
        if (!file.exists()) {
            Toast.makeText(context, R.string.build_artifact_missing, Toast.LENGTH_LONG).show()
            return
        }
        runCatching {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val mime = if (artifact.kind == "aab") "application/octet-stream" else "application/vnd.android.package-archive"
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, context.getString(R.string.share)))
        }.onFailure {
            Toast.makeText(context, it.message ?: context.getString(R.string.status_error), Toast.LENGTH_LONG).show()
        }
    }
}
