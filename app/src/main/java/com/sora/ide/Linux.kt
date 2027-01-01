package com.sora.ide

import android.content.Context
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
 * Thin Kotlin coordinator for the Rust PRoot/Ubuntu engine (`NativeCore`).
 * Polls Rust snapshots while foreground tasks run inside `TerminalService`.
 */
object Linux {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(LinuxStateSnapshot())
    val state: StateFlow<LinuxStateSnapshot> = _state.asStateFlow()

    private var workerJob: Job? = null
    private var pollJob: Job? = null

    fun refresh() {
        if (NativeCore.isLoaded) {
            _state.value = NativeCore.linuxSnapshot()
        }
    }

    fun ready(): Boolean = _state.value.ready || (NativeCore.isLoaded && NativeCore.linuxSnapshot().ready)

    fun install(context: Context, fastProot: Boolean) = runTask(context) {
        NativeCore.linuxInstall(fastProot)
    }

    fun selfTest(context: Context, fastProot: Boolean) = runTask(context) {
        NativeCore.linuxSelfTest(fastProot)
    }

    fun networkCheck(context: Context) = runTask(context) {
        NativeCore.linuxNetworkCheck()
    }

    fun stop() {
        NativeCore.linuxStop()
    }

    fun clearOutput() {
        NativeCore.linuxClearOutput()
        refresh()
    }

    private fun runTask(context: Context, block: () -> LinuxStateSnapshot) {
        if (workerJob?.isActive == true) return
        val app = context.applicationContext
        TerminalService.start(app, app.getString(R.string.service_installing))
        pollJob?.cancel()
        pollJob = scope.launch {
            while (isActive) {
                _state.value = NativeCore.linuxSnapshot()
                delay(180)
            }
        }
        workerJob = scope.launch {
            try {
                val finalState = block()
                _state.value = finalState
            } finally {
                pollJob?.cancel()
                _state.value = NativeCore.linuxSnapshot()
                TerminalService.release(app)
            }
        }
    }
}
