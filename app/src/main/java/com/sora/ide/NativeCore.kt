package com.sora.ide

import org.json.JSONArray
import org.json.JSONObject

data class ArchCapabilities(
    val abi: String,
    val is64Bit: Boolean,
    val ubuntuArch: String,
    val fullToolchainSupported: Boolean,
    val unsupportedItems: List<String>,
    val summary: String,
)

data class InitResult(
    val ok: Boolean,
    val coreVersion: String = "",
    val appVersion: String = "",
    val androidSdk: Int = 0,
    val capabilities: ArchCapabilities? = null,
    val linuxReady: Boolean = false,
    val error: String? = null,
)

data class SelfTestCheck(
    val name: String,
    val passed: Boolean,
    val detail: String,
)

data class NetworkCheckItem(
    val name: String,
    val url: String,
    val ok: Boolean,
    val latencyMs: Long,
    val detail: String,
)

data class NetworkCheckReport(
    val allOk: Boolean,
    val items: List<NetworkCheckItem>,
    val recoveryHint: String?,
)

data class LinuxStateSnapshot(
    val busy: Boolean = false,
    val ready: Boolean = false,
    val installedArchive: String? = null,
    val phase: String = "idle",
    val statusMessage: String = "",
    val progress: Float? = null,
    val bytesDownloaded: Long = 0L,
    val totalBytes: Long? = null,
    val bytesPerSec: Long = 0L,
    val filesExtracted: Long = 0L,
    val output: String = "",
    val error: String? = null,
    val recoveryHint: String? = null,
    val checks: List<SelfTestCheck> = emptyList(),
    val networkReport: NetworkCheckReport? = null,
)

data class ProotLaunchSpec(
    val executable: String,
    val args: List<String>,
    val env: Map<String, String>,
    val cwd: String,
)

data class QuickCommand(
    val id: String,
    val group: String,
    val title: String,
    val description: String,
    val command: String,
    val note: String?,
)

data class TerminalPalette(
    val id: String,
    val name: String,
    val background: String,
    val foreground: String,
    val cursor: String,
)

data class DiagnosticEvent(
    val id: Long,
    val timestampMs: Long,
    val severity: String,
    val category: String,
    val message: String,
    val recoveryHint: String?,
)

data class LicenseEntry(
    val name: String,
    val version: String,
    val license: String,
    val source: String,
    val note: String,
)

/**
 * Thin JNI gateway to the Rust `sora-core` library (`libsora_core.so`).
 * All heavy logic (config validation, secret redaction, resumable downloads,
 * SHA-256 verification, PRoot specs, self-test parsing, network checks, and
 * terminal quick-command catalog) lives in Rust.
 */
object NativeCore {
    @Volatile
    private var loadError: String? = null

    init {
        runCatching { System.loadLibrary("sora_core") }
            .onFailure { loadError = it.message ?: it.javaClass.simpleName }
    }

    val isLoaded: Boolean get() = loadError == null

    fun init(
        filesDir: String,
        cacheDir: String,
        nativeLibDir: String,
        abi: String,
        is64Bit: Boolean,
        androidSdk: Int,
        appVersion: String,
    ): InitResult {
        loadError?.let { return InitResult(ok = false, error = "libsora_core.so failed to load: $it") }
        return runCatching {
            val raw = nativeInit(filesDir, cacheDir, nativeLibDir, abi, is64Bit, androidSdk, appVersion)
            parseInitResult(raw)
        }.getOrElse { InitResult(ok = false, error = it.message ?: it.javaClass.simpleName) }
    }

    fun getCapabilities(): ArchCapabilities? =
        if (!isLoaded) null else runCatching { parseCapabilities(JSONObject(nativeGetCapabilities())) }.getOrNull()

    fun normalizeConfig(json: String): String =
        if (!isLoaded) json else runCatching { nativeNormalizeConfig(json) }.getOrDefault(json)

    fun linuxSnapshot(): LinuxStateSnapshot =
        if (!isLoaded) LinuxStateSnapshot(error = loadError)
        else runCatching { parseLinuxSnapshot(nativeLinuxSnapshot()) }
            .getOrElse { LinuxStateSnapshot(error = it.message ?: it.javaClass.simpleName) }

    fun linuxInstall(fastProot: Boolean): LinuxStateSnapshot =
        if (!isLoaded) LinuxStateSnapshot(error = loadError)
        else runCatching { parseLinuxSnapshot(nativeLinuxInstall(fastProot)) }
            .getOrElse { LinuxStateSnapshot(error = it.message ?: it.javaClass.simpleName) }

    fun linuxSelfTest(fastProot: Boolean): LinuxStateSnapshot =
        if (!isLoaded) LinuxStateSnapshot(error = loadError)
        else runCatching { parseLinuxSnapshot(nativeLinuxSelfTest(fastProot)) }
            .getOrElse { LinuxStateSnapshot(error = it.message ?: it.javaClass.simpleName) }

    fun linuxNetworkCheck(): LinuxStateSnapshot =
        if (!isLoaded) LinuxStateSnapshot(error = loadError)
        else runCatching { parseLinuxSnapshot(nativeLinuxNetworkCheck()) }
            .getOrElse { LinuxStateSnapshot(error = it.message ?: it.javaClass.simpleName) }

    fun linuxStop() {
        if (isLoaded) runCatching { nativeLinuxStop() }
    }

    fun linuxClearOutput() {
        if (isLoaded) runCatching { nativeLinuxClearOutput() }
    }

    fun buildShellSpec(cmd: List<String>, fastProot: Boolean): Result<ProotLaunchSpec> {
        if (!isLoaded) return Result.failure(IllegalStateException(loadError ?: "Native core not loaded"))
        return runCatching {
            val arr = JSONArray()
            cmd.forEach { arr.put(it) }
            val obj = JSONObject(nativeBuildShellSpec(arr.toString(), fastProot))
            if (obj.has("ok") && !obj.getBoolean("ok")) {
                error(obj.optString("error", "Failed building PRoot command"))
            }
            val argsArr = obj.getJSONArray("args")
            val envArr = obj.getJSONArray("env")
            val envMap = LinkedHashMap<String, String>()
            for (i in 0 until envArr.length()) {
                val pair = envArr.getJSONArray(i)
                envMap[pair.getString(0)] = pair.getString(1)
            }
            ProotLaunchSpec(
                executable = obj.getString("executable"),
                args = List(argsArr.length()) { argsArr.getString(it) },
                env = envMap,
                cwd = obj.getString("cwd"),
            )
        }
    }

    fun quickCommands(): List<QuickCommand> {
        if (!isLoaded) return emptyList()
        return runCatching {
            val arr = JSONArray(nativeQuickCommands())
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                QuickCommand(
                    id = o.getString("id"),
                    group = o.getString("group"),
                    title = o.getString("title"),
                    description = o.getString("description"),
                    command = o.getString("command"),
                    note = o.optString("note").takeIf { it.isNotEmpty() && it != "null" },
                )
            }
        }.getOrDefault(emptyList())
    }

    fun terminalPalettes(): List<TerminalPalette> {
        if (!isLoaded) return emptyList()
        return runCatching {
            val arr = JSONArray(nativeTerminalPalettes())
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                TerminalPalette(
                    id = o.getString("id"),
                    name = o.getString("name"),
                    background = o.getString("background"),
                    foreground = o.getString("foreground"),
                    cursor = o.getString("cursor"),
                )
            }
        }.getOrDefault(emptyList())
    }

    fun sanitizeTerminalInput(text: String, appendEnter: Boolean): Result<String> {
        if (!isLoaded) return Result.failure(IllegalStateException("Native core not loaded"))
        return runCatching {
            val obj = JSONObject(nativeSanitizeTerminalInput(text, appendEnter))
            if (!obj.optBoolean("ok", false)) error(obj.optString("error", "Invalid input"))
            obj.getString("payload")
        }
    }

    fun diagnosticsList(severityFilter: String = "all"): List<DiagnosticEvent> {
        if (!isLoaded) return emptyList()
        return runCatching {
            val arr = JSONArray(nativeDiagnosticsList(severityFilter))
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                DiagnosticEvent(
                    id = o.getLong("id"),
                    timestampMs = o.getLong("timestamp_ms"),
                    severity = o.getString("severity"),
                    category = o.getString("category"),
                    message = o.getString("message"),
                    recoveryHint = o.optString("recovery_hint").takeIf { it.isNotEmpty() && it != "null" },
                )
            }
        }.getOrDefault(emptyList())
    }

    fun recordDiagnostic(severity: String, category: String, message: String, hint: String = "") {
        if (isLoaded) runCatching { nativeDiagnosticsRecord(severity, category, message, hint) }
    }

    fun exportDiagnostics(): String =
        if (!isLoaded) "Native core unavailable: $loadError"
        else runCatching { nativeDiagnosticsExport() }.getOrDefault("Failed exporting diagnostics.")

    fun clearDiagnostics() {
        if (isLoaded) runCatching { nativeDiagnosticsClear() }
    }

    fun redact(text: String): String =
        if (!isLoaded) text else runCatching { nativeRedact(text) }.getOrDefault(text)

    fun licenses(): List<LicenseEntry> {
        if (!isLoaded) return emptyList()
        return runCatching {
            val arr = JSONArray(nativeLicenses())
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                LicenseEntry(
                    name = o.getString("name"),
                    version = o.getString("version"),
                    license = o.getString("license"),
                    source = o.getString("source"),
                    note = o.getString("note"),
                )
            }
        }.getOrDefault(emptyList())
    }

    internal fun parseInitResult(raw: String): InitResult {
        val obj = JSONObject(raw)
        if (!obj.optBoolean("ok", false)) {
            return InitResult(ok = false, error = obj.optString("error", "Unknown native error"))
        }
        return InitResult(
            ok = true,
            coreVersion = obj.optString("core_version"),
            appVersion = obj.optString("app_version"),
            androidSdk = obj.optInt("android_sdk"),
            capabilities = obj.optJSONObject("capabilities")?.let(::parseCapabilities),
            linuxReady = obj.optBoolean("linux_ready", false),
        )
    }

    internal fun parseCapabilities(obj: JSONObject): ArchCapabilities {
        val items = obj.optJSONArray("unsupported_items")
        return ArchCapabilities(
            abi = obj.optString("abi"),
            is64Bit = obj.optBoolean("is_64bit"),
            ubuntuArch = obj.optString("ubuntu_arch"),
            fullToolchainSupported = obj.optBoolean("full_toolchain_supported"),
            unsupportedItems = if (items == null) emptyList() else List(items.length()) { items.getString(it) },
            summary = obj.optString("summary"),
        )
    }

    internal fun parseLinuxSnapshot(raw: String): LinuxStateSnapshot {
        val o = JSONObject(raw)
        if (o.has("ok") && !o.optBoolean("ok", true)) {
            return LinuxStateSnapshot(error = o.optString("error", "Unknown error"))
        }
        val checksArr = o.optJSONArray("checks")
        val checks = if (checksArr == null) emptyList() else List(checksArr.length()) { i ->
            val c = checksArr.getJSONObject(i)
            SelfTestCheck(c.getString("name"), c.getBoolean("passed"), c.getString("detail"))
        }
        val netObj = o.optJSONObject("network_report")
        val netReport = netObj?.let { nr ->
            val arr = nr.optJSONArray("items")
            NetworkCheckReport(
                allOk = nr.optBoolean("all_ok"),
                items = if (arr == null) emptyList() else List(arr.length()) { i ->
                    val itObj = arr.getJSONObject(i)
                    NetworkCheckItem(
                        name = itObj.getString("name"),
                        url = itObj.getString("url"),
                        ok = itObj.getBoolean("ok"),
                        latencyMs = itObj.optLong("latency_ms"),
                        detail = itObj.optString("detail"),
                    )
                },
                recoveryHint = nr.optString("recovery_hint").takeIf { it.isNotEmpty() && it != "null" },
            )
        }
        return LinuxStateSnapshot(
            busy = o.optBoolean("busy", false),
            ready = o.optBoolean("ready", false),
            installedArchive = o.optString("installed_archive").takeIf { it.isNotEmpty() && it != "null" },
            phase = o.optString("phase", "idle"),
            statusMessage = o.optString("status_message"),
            progress = if (o.isNull("progress")) null else o.optDouble("progress").toFloat(),
            bytesDownloaded = o.optLong("bytes_downloaded", 0L),
            totalBytes = if (o.isNull("total_bytes")) null else o.optLong("total_bytes"),
            bytesPerSec = o.optLong("bytes_per_sec", 0L),
            filesExtracted = o.optLong("files_extracted", 0L),
            output = o.optString("output"),
            error = o.optString("error").takeIf { it.isNotEmpty() && it != "null" },
            recoveryHint = o.optString("recovery_hint").takeIf { it.isNotEmpty() && it != "null" },
            checks = checks,
            networkReport = netReport,
        )
    }

    private external fun nativeInit(
        filesDir: String,
        cacheDir: String,
        nativeLibDir: String,
        abi: String,
        is64Bit: Boolean,
        androidSdk: Int,
        appVersion: String,
    ): String

    private external fun nativeGetCapabilities(): String
    private external fun nativeNormalizeConfig(configJson: String): String
    private external fun nativeLinuxSnapshot(): String
    private external fun nativeLinuxInstall(fastProot: Boolean): String
    private external fun nativeLinuxSelfTest(fastProot: Boolean): String
    private external fun nativeLinuxNetworkCheck(): String
    private external fun nativeLinuxStop()
    private external fun nativeLinuxClearOutput()
    private external fun nativeBuildShellSpec(cmdJson: String, fastProot: Boolean): String
    private external fun nativeQuickCommands(): String
    private external fun nativeTerminalPalettes(): String
    private external fun nativeSanitizeTerminalInput(text: String, appendEnter: Boolean): String
    private external fun nativeDiagnosticsList(severityFilter: String): String
    private external fun nativeDiagnosticsRecord(severity: String, category: String, message: String, hint: String)
    private external fun nativeDiagnosticsExport(): String
    private external fun nativeDiagnosticsClear()
    private external fun nativeRedact(text: String): String
    private external fun nativeLicenses(): String
}
