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
import org.json.JSONArray

/**
 * Thin foreground-service coordinator for the Rust toolchain engine (`NativeCore`).
 * Polls Rust snapshots while downloads, checksum verification, extraction, or LSP tests run.
 */
object Toolchain {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(ToolchainStateSnapshot())
    val state: StateFlow<ToolchainStateSnapshot> = _state.asStateFlow()

    private val _compat = MutableStateFlow(CompatibilityReport(blocked = false, issues = emptyList()))
    val compat: StateFlow<CompatibilityReport> = _compat.asStateFlow()

    private var workerJob: Job? = null
    private var pollJob: Job? = null

    fun refresh() {
        if (!NativeCore.isLoaded) return
        _state.value = NativeCore.toolchainSnapshot()
        _compat.value = NativeCore.toolchainCompatibility()
    }

    fun select(toolId: String, version: String) {
        if (!NativeCore.isLoaded) return
        _state.value = NativeCore.toolchainSelect(toolId, version)
        _compat.value = NativeCore.toolchainCompatibility()
    }

    fun setTargetAgp(agpBand: String) {
        if (!NativeCore.isLoaded) return
        _state.value = NativeCore.toolchainSetAgp(agpBand)
        _compat.value = NativeCore.toolchainCompatibility()
    }

    fun setSkipped(toolId: String, skipped: Boolean) {
        if (!NativeCore.isLoaded) return
        _state.value = NativeCore.toolchainSkip(toolId, skipped)
        _compat.value = NativeCore.toolchainCompatibility()
    }

    fun dependents(toolId: String): List<String> = NativeCore.toolchainDependents(toolId)

    fun install(context: Context, items: List<Pair<String, String>>, fastProot: Boolean) {
        if (items.isEmpty()) return
        val arr = JSONArray()
        items.forEach { (id, ver) ->
            arr.put(JSONArray().apply {
                put(id)
                put(ver)
            })
        }
        runTask(context, context.getString(R.string.service_installing_tools)) {
            NativeCore.toolchainInstall(arr.toString(), fastProot)
        }
    }

    fun stop() {
        NativeCore.toolchainStop()
    }

    fun remove(toolId: String) {
        if (!NativeCore.isLoaded) return
        _state.value = NativeCore.toolchainRemove(toolId)
        _compat.value = NativeCore.toolchainCompatibility()
    }

    fun testLsp(context: Context, toolId: String, fastProot: Boolean) {
        runTask(context, context.getString(R.string.toolchain_testing_lsp)) {
            NativeCore.toolchainTestLsp(toolId, fastProot)
        }
    }

    private fun runTask(context: Context, label: String, block: () -> ToolchainStateSnapshot) {
        if (workerJob?.isActive == true) return
        val app = context.applicationContext
        TerminalService.start(app, label)
        pollJob?.cancel()
        pollJob = scope.launch {
            while (isActive) {
                _state.value = NativeCore.toolchainSnapshot()
                delay(200)
            }
        }
        workerJob = scope.launch {
            try {
                _state.value = block()
            } finally {
                pollJob?.cancel()
                _state.value = NativeCore.toolchainSnapshot()
                _compat.value = NativeCore.toolchainCompatibility()
                TerminalService.release(app)
            }
        }
    }
}
