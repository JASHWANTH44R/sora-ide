package com.sora.ide

import org.json.JSONArray
import org.json.JSONObject

data class ArchCapabilities(val abi: String, val is64Bit: Boolean, val ubuntuArch: String, val fullToolchainSupported: Boolean, val unsupportedItems: List<String>, val summary: String)
data class InitResult(val ok: Boolean, val coreVersion: String = "", val appVersion: String = "", val androidSdk: Int = 0, val capabilities: ArchCapabilities? = null, val linuxReady: Boolean = false, val error: String? = null)
data class SelfTestCheck(val name: String, val passed: Boolean, val detail: String)
data class NetworkCheckItem(val name: String, val url: String, val ok: Boolean, val latencyMs: Long, val detail: String)
data class NetworkCheckReport(val allOk: Boolean, val items: List<NetworkCheckItem>, val recoveryHint: String?)
data class LinuxStateSnapshot(val busy: Boolean = false, val ready: Boolean = false, val installedArchive: String? = null, val phase: String = "idle", val statusMessage: String = "", val progress: Float? = null, val bytesDownloaded: Long = 0L, val totalBytes: Long? = null, val bytesPerSec: Long = 0L, val filesExtracted: Long = 0L, val output: String = "", val error: String? = null, val recoveryHint: String? = null, val checks: List<SelfTestCheck> = emptyList(), val networkReport: NetworkCheckReport? = null)
data class ProotLaunchSpec(val executable: String, val args: List<String>, val env: Map<String, String>, val cwd: String)
data class QuickCommand(val id: String, val group: String, val title: String, val description: String, val command: String, val note: String?)
data class TerminalPalette(val id: String, val name: String, val background: String, val foreground: String, val cursor: String)
data class DiagnosticEvent(val id: Long, val timestampMs: Long, val severity: String, val category: String, val message: String, val recoveryHint: String?)
data class LicenseEntry(val name: String, val version: String, val license: String, val source: String, val note: String)
data class ToolVersionSpec(val version: String, val label: String, val recommended: Boolean, val sizeBytes: Long, val sourceKind: String, val archiveFormat: String, val url: String, val checksumAlgo: String, val note: String?)
data class ToolSpec(val id: String, val name: String, val description: String, val stepOrder: Int, val requiresUbuntu: Boolean, val requiresAarch64: Boolean, val defaultVersion: String, val versions: List<ToolVersionSpec>)
data class ToolchainCatalog(val agpBands: List<String> = emptyList(), val tools: List<ToolSpec> = emptyList())
data class CompatibilityIssue(val severity: String, val title: String, val detail: String)
data class CompatibilityReport(val blocked: Boolean, val issues: List<CompatibilityIssue>)
data class InstalledTool(val toolId: String, val version: String, val installDir: String, val homeDir: String, val filesExtracted: Long, val sizeBytes: Long, val installedAtMs: Long)
data class ToolchainManifest(val installed: Map<String, InstalledTool> = emptyMap(), val skipped: Set<String> = emptySet(), val selected: Map<String, String> = emptyMap(), val targetAgp: String = "8.11-8.13")
data class LspTestResult(val toolId: String, val version: String, val ok: Boolean, val latencyMs: Long, val output: String)
data class ToolchainStateSnapshot(val busy: Boolean = false, val activeToolId: String? = null, val activeVersion: String? = null, val queueDone: Int = 0, val queueTotal: Int = 0, val phase: String = "idle", val statusMessage: String = "", val progress: Float? = null, val bytesDownloaded: Long = 0L, val totalBytes: Long? = null, val bytesPerSec: Long = 0L, val filesExtracted: Long = 0L, val error: String? = null, val recoveryHint: String? = null, val output: String = "", val manifest: ToolchainManifest = ToolchainManifest(), val lastLspTest: LspTestResult? = null)

// Phase 4 models
data class TemplateSpec(val id: String, val name: String, val description: String, val kotlinOnly: Boolean, val minSdkFloor: Int, val comingSoon: Boolean, val category: String)
data class ProjectRecord(
    val id: String, val name: String, val packageName: String, val path: String,
    val templateId: String, val language: String, val buildScript: String,
    val minSdk: Int, val targetSdk: Int, val createdAtMs: Long, val lastOpenedMs: Long,
    val openTabs: List<String>, val activeTab: String?,
)
data class CloneStateSnapshot(val busy: Boolean = false, val done: Boolean = false, val ok: Boolean = false, val url: String = "", val output: String = "", val error: String? = null, val project: ProjectRecord? = null)
data class FsEntry(val name: String, val path: String, val isDir: Boolean, val sizeBytes: Long, val modifiedMs: Long, val isHidden: Boolean, val extension: String, val isImage: Boolean, val isTooLarge: Boolean)
data class FileReadResult(val ok: Boolean, val path: String, val content: String, val sha256: String, val modifiedMs: Long, val languageId: String, val isImage: Boolean, val isBinary: Boolean, val isTooLarge: Boolean, val error: String?)
data class FileWriteResult(val ok: Boolean, val conflict: String?, val diskSha256: String?, val diskContent: String?, val newSha256: String?, val modifiedMs: Long, val error: String?)

// Phase 5 models
data class BuildStage(val id: String, val label: String, val status: String, val elapsedMs: Long, val tasksRan: Int, val tasksUpToDate: Int, val tasksCached: Int)
data class BuildProblem(val severity: String, val file: String, val line: Int, val col: Int, val message: String, val source: String)
data class BuildArtifact(val path: String, val fileName: String, val kind: String, val sizeBytes: Long, val buildTimeMs: Long, val sha256: String, val signatures: List<String>)
data class GradleTaskInfo(val name: String, val group: String, val description: String)
data class AppLogEntry(val id: Long, val timestampMs: Long, val packageName: String, val level: String, val tag: String, val message: String, val stackTrace: String?)
data class BuildStateSnapshot(
    val busy: Boolean = false,
    val done: Boolean = false,
    val ok: Boolean = false,
    val projectId: String = "",
    val command: String = "assembleDebug",
    val rebuild: Boolean = false,
    val exitCode: Int? = null,
    val elapsedMs: Long = 0L,
    val statusMessage: String = "",
    val error: String? = null,
    val recoveryHint: String? = null,
    val rawOutput: String = "",
    val stages: List<BuildStage> = emptyList(),
    val ranTotal: Int = 0,
    val upToDateTotal: Int = 0,
    val cachedTotal: Int = 0,
    val problems: List<BuildProblem> = emptyList(),
    val artifact: BuildArtifact? = null,
    val tasksLoading: Boolean = false,
    val tasksError: String? = null,
    val allTasks: List<GradleTaskInfo> = emptyList(),
)

// Phase 6 models
data class KeystoreEntry(
    val id: String, val alias: String, val filePath: String, val ownerDn: String,
    val countryCode: String, val algorithm: String, val keySize: Int, val validityYears: Int,
    val createdAtMs: Long, val sha1Fp: String, val sha256Fp: String, val md5Fp: String,
    val validUntil: String, val v1Enabled: Boolean, val v2Enabled: Boolean,
    val v3Enabled: Boolean, val v4Enabled: Boolean,
)
data class ApkVerificationResult(
    val ok: Boolean, val apkPath: String, val v1Ok: Boolean, val v2Ok: Boolean,
    val v3Ok: Boolean, val v4Ok: Boolean, val signerSha256: String,
    val output: String, val usedApksigner: Boolean,
)
data class GitFileChange(val path: String, val status: String, val staged: Boolean, val untracked: Boolean)
data class GitCommitInfo(val hash: String, val shortHash: String, val author: String, val dateRel: String, val message: String)
data class GitStatusReport(
    val isRepo: Boolean = false, val branch: String = "", val remoteUrl: String = "",
    val authorName: String = "", val authorEmail: String = "",
    val changes: List<GitFileChange> = emptyList(), val branches: List<String> = emptyList(),
    val commits: List<GitCommitInfo> = emptyList(), val error: String? = null,
)
data class SearchHit(val file: String, val line: Int, val snippet: String)

// Phase 7 models
data class SearchLinePreview(val line: Int, val before: String, val after: String, val matchCount: Int)
data class SearchFilePreview(val relPath: String, val matchCount: Int, val lines: List<SearchLinePreview>)
data class SearchReplacePreview(
    val ok: Boolean, val totalMatches: Int, val filesMatched: Int, val truncated: Boolean,
    val files: List<SearchFilePreview> = emptyList(), val error: String? = null,
)
data class SearchReplaceApplyResult(
    val ok: Boolean, val filesModified: Int, val replacementsMade: Int,
    val snapshotsSaved: Int, val errors: List<String> = emptyList(),
)
data class HistoryEntry(
    val id: String, val relPath: String, val snapFile: String, val sha256: String,
    val sizeBytes: Long, val timestampMs: Long, val reason: String,
)
data class HistoryRestoreResult(
    val ok: Boolean, val relPath: String, val content: String, val sha256: String, val backupId: String? = null,
)
data class PreviewNode(
    val tag: String, val shortTag: String, val kind: String, val line: Int,
    val id: String? = null, val text: String? = null, val hint: String? = null,
    val width: String = "wrap_content", val height: String = "wrap_content",
    val background: String? = null, val textColor: String? = null,
    val textSizeSp: Float? = null, val paddingDp: Float = 0f,
    val gravity: String? = null, val children: List<PreviewNode> = emptyList(),
)
data class PreviewResult(
    val ok: Boolean, val mode: String, val isApproximate: Boolean,
    val root: PreviewNode? = null, val errorLine: Int? = null, val error: String? = null,
    val designJson: String = "", val renderedHtml: String = "",
)
data class OutlineItem(val kind: String, val name: String, val detail: String, val line: Int)
data class ColorSwatch(val raw: String, val hex: String, val argb: Long, val line: Int)
data class CodeSnippet(val prefix: String, val label: String, val body: String, val language: String)
data class UnusedResource(val resType: String, val name: String, val relPath: String, val isValueEntry: Boolean, val line: Int)
data class ResourceImportResult(
    val ok: Boolean, val relPath: String, val convertedSvg: Boolean,
    val previewXml: String? = null, val error: String? = null,
)
data class ProjectDependency(
    val id: String, val fileRel: String, val line: Int, val group: String, val artifact: String,
    val version: String, val latestStable: String? = null, val updateAvailable: Boolean = false,
    val source: String = "local", val error: String? = null,
)
data class NewModuleResult(
    val ok: Boolean, val moduleDir: String, val filesCreated: Int,
    val addedToApp: Boolean, val error: String? = null,
)
data class LspDiagnostic(val file: String, val line: Int, val col: Int, val severity: String, val message: String, val source: String)
data class LspCompletionItem(val label: String, val detail: String, val insertText: String, val kind: String)
data class LspRenameResult(val ok: Boolean, val filesModified: Int, val editsApplied: Int, val error: String? = null)
data class LspStatus(
    val running: Boolean = false, val languageId: String = "", val serverName: String = "",
    val projectPath: String = "", val message: String = "", val diagnostics: List<LspDiagnostic> = emptyList(),
)
data class SyncConflict(
    val id: String, val projectId: String, val projectName: String, val relPath: String,
    val kind: String, // "both_modified" | "both_added" | "delete_vs_change" | "file_vs_folder"
    val appState: String, val phoneState: String, val appSize: Long, val phoneSize: Long,
    val appModifiedMs: Long, val phoneModifiedMs: Long,
    val appSha256: String? = null, val phoneSha256: String? = null, val detectedAtMs: Long = 0L,
)
data class ConflictDetail(
    val conflict: SyncConflict, val diff: String, val appPreview: String, val phonePreview: String, val isBinary: Boolean,
)
data class PendingDeletion(
    val projectId: String, val projectName: String, val relPath: String,
    val targetSide: String, val isDir: Boolean, val sizeBytes: Long,
)
data class SyncRunSummary(
    val ok: Boolean, val timestampMs: Long,
    val copiedToPhone: Int, val copiedToApp: Int,
    val updatedOnPhone: Int, val updatedOnApp: Int,
    val deletedOnPhone: Int, val deletedOnApp: Int,
    val importedProjects: Int, val conflictsFound: Int, val deletionsHeld: Int,
    val massDeletePrompt: Boolean, val skippedExternal: Int, val errors: List<String> = emptyList(),
)
data class SyncStatusSnapshot(
    val phoneFolder: String = "", val workspaceRoot: String = "",
    val phoneFolderExists: Boolean = false, val lastSyncMs: Long = 0L,
    val lastSummary: SyncRunSummary? = null,
    val projectCountApp: Int = 0, val projectCountPhone: Int = 0,
    val externalOnlyProjects: List<String> = emptyList(),
    val conflicts: List<SyncConflict> = emptyList(),
    val pendingDeletions: List<PendingDeletion> = emptyList(),
    val excludedPatterns: List<String> = emptyList(),
    val lastError: String? = null,
)

object NativeCore {
    @Volatile private var loadError: String? = null
    init { runCatching { System.loadLibrary("sora_core") }.onFailure { loadError = it.message ?: it.javaClass.simpleName } }
    val isLoaded: Boolean get() = loadError == null

    fun init(filesDir: String, cacheDir: String, nativeLibDir: String, abi: String, is64Bit: Boolean, androidSdk: Int, appVersion: String): InitResult {
        loadError?.let { return InitResult(ok = false, error = "libsora_core.so failed to load: $it") }
        return runCatching { parseInitResult(nativeInit(filesDir, cacheDir, nativeLibDir, abi, is64Bit, androidSdk, appVersion)) }
            .getOrElse { InitResult(ok = false, error = it.message ?: it.javaClass.simpleName) }
    }
    fun getCapabilities(): ArchCapabilities? = if (!isLoaded) null else runCatching { parseCapabilities(JSONObject(nativeGetCapabilities())) }.getOrNull()
    fun normalizeConfig(json: String): String = if (!isLoaded) json else runCatching { nativeNormalizeConfig(json) }.getOrDefault(json)
    fun normalizeEditorConfig(json: String): String = if (!isLoaded) json else runCatching { nativeNormalizeEditorConfig(json) }.getOrDefault(json)

    fun linuxSnapshot(): LinuxStateSnapshot = if (!isLoaded) LinuxStateSnapshot(error = loadError) else runCatching { parseLinuxSnapshot(nativeLinuxSnapshot()) }.getOrElse { LinuxStateSnapshot(error = it.message) }
    fun linuxInstall(fastProot: Boolean): LinuxStateSnapshot = if (!isLoaded) LinuxStateSnapshot(error = loadError) else runCatching { parseLinuxSnapshot(nativeLinuxInstall(fastProot)) }.getOrElse { LinuxStateSnapshot(error = it.message) }
    fun linuxSelfTest(fastProot: Boolean): LinuxStateSnapshot = if (!isLoaded) LinuxStateSnapshot(error = loadError) else runCatching { parseLinuxSnapshot(nativeLinuxSelfTest(fastProot)) }.getOrElse { LinuxStateSnapshot(error = it.message) }
    fun linuxNetworkCheck(): LinuxStateSnapshot = if (!isLoaded) LinuxStateSnapshot(error = loadError) else runCatching { parseLinuxSnapshot(nativeLinuxNetworkCheck()) }.getOrElse { LinuxStateSnapshot(error = it.message) }
    fun linuxStop() { if (isLoaded) runCatching { nativeLinuxStop() } }
    fun linuxClearOutput() { if (isLoaded) runCatching { nativeLinuxClearOutput() } }

    fun buildShellSpec(cmd: List<String>, fastProot: Boolean): Result<ProotLaunchSpec> {
        if (!isLoaded) return Result.failure(IllegalStateException(loadError ?: "Native core not loaded"))
        return runCatching {
            val obj = JSONObject(nativeBuildShellSpec(JSONArray(cmd).toString(), fastProot))
            if (obj.has("ok") && !obj.getBoolean("ok")) error(obj.optString("error", "Failed building PRoot command"))
            val argsArr = obj.getJSONArray("args")
            val envArr = obj.getJSONArray("env")
            val envMap = LinkedHashMap<String, String>()
            for (i in 0 until envArr.length()) envArr.getJSONArray(i).let { envMap[it.getString(0)] = it.getString(1) }
            ProotLaunchSpec(obj.getString("executable"), List(argsArr.length()) { argsArr.getString(it) }, envMap, obj.getString("cwd"))
        }
    }

    fun quickCommands(): List<QuickCommand> = if (!isLoaded) emptyList() else runCatching {
        val arr = JSONArray(nativeQuickCommands())
        List(arr.length()) { i -> arr.getJSONObject(i).let { QuickCommand(it.getString("id"), it.getString("group"), it.getString("title"), it.getString("description"), it.getString("command"), it.optString("note").takeIf { n -> n.isNotEmpty() && n != "null" }) } }
    }.getOrDefault(emptyList())

    fun terminalPalettes(): List<TerminalPalette> = if (!isLoaded) emptyList() else runCatching {
        val arr = JSONArray(nativeTerminalPalettes())
        List(arr.length()) { i -> arr.getJSONObject(i).let { TerminalPalette(it.getString("id"), it.getString("name"), it.getString("background"), it.getString("foreground"), it.getString("cursor")) } }
    }.getOrDefault(emptyList())

    fun sanitizeTerminalInput(text: String, appendEnter: Boolean): Result<String> = if (!isLoaded) Result.failure(IllegalStateException("Native core not loaded")) else runCatching {
        val obj = JSONObject(nativeSanitizeTerminalInput(text, appendEnter))
        if (!obj.optBoolean("ok", false)) error(obj.optString("error", "Invalid input"))
        obj.getString("payload")
    }

    fun diagnosticsList(severityFilter: String = "all"): List<DiagnosticEvent> = if (!isLoaded) emptyList() else runCatching {
        val arr = JSONArray(nativeDiagnosticsList(severityFilter))
        List(arr.length()) { i -> arr.getJSONObject(i).let { DiagnosticEvent(it.getLong("id"), it.getLong("timestamp_ms"), it.getString("severity"), it.getString("category"), it.getString("message"), it.optString("recovery_hint").takeIf { h -> h.isNotEmpty() && h != "null" }) } }
    }.getOrDefault(emptyList())
    fun recordDiagnostic(severity: String, category: String, message: String, hint: String = "") { if (isLoaded) runCatching { nativeDiagnosticsRecord(severity, category, message, hint) } }
    fun exportDiagnostics(): String = if (!isLoaded) "Native core unavailable: $loadError" else runCatching { nativeDiagnosticsExport() }.getOrDefault("Failed exporting diagnostics.")
    fun clearDiagnostics() { if (isLoaded) runCatching { nativeDiagnosticsClear() } }
    fun redact(text: String): String = if (!isLoaded) text else runCatching { nativeRedact(text) }.getOrDefault(text)
    fun licenses(): List<LicenseEntry> = if (!isLoaded) emptyList() else runCatching {
        val arr = JSONArray(nativeLicenses())
        List(arr.length()) { i -> arr.getJSONObject(i).let { LicenseEntry(it.getString("name"), it.getString("version"), it.getString("license"), it.getString("source"), it.getString("note")) } }
    }.getOrDefault(emptyList())

    // Phase 3
    fun toolchainCatalog(): ToolchainCatalog = if (!isLoaded) ToolchainCatalog() else runCatching { parseToolchainCatalog(nativeToolchainCatalog()) }.getOrDefault(ToolchainCatalog())
    fun toolchainSnapshot(): ToolchainStateSnapshot = if (!isLoaded) ToolchainStateSnapshot(error = loadError) else runCatching { parseToolchainSnapshot(nativeToolchainSnapshot()) }.getOrElse { ToolchainStateSnapshot(error = it.message) }
    fun toolchainSelect(toolId: String, version: String): ToolchainStateSnapshot = if (!isLoaded) ToolchainStateSnapshot(error = loadError) else runCatching { parseToolchainSnapshot(nativeToolchainSelect(toolId, version)) }.getOrDefault(ToolchainStateSnapshot())
    fun toolchainSetAgp(agpBand: String): ToolchainStateSnapshot = if (!isLoaded) ToolchainStateSnapshot(error = loadError) else runCatching { parseToolchainSnapshot(nativeToolchainSetAgp(agpBand)) }.getOrDefault(ToolchainStateSnapshot())
    fun toolchainSkip(toolId: String, skipped: Boolean): ToolchainStateSnapshot = if (!isLoaded) ToolchainStateSnapshot(error = loadError) else runCatching { parseToolchainSnapshot(nativeToolchainSkip(toolId, skipped)) }.getOrDefault(ToolchainStateSnapshot())
    fun toolchainCompatibility(): CompatibilityReport = if (!isLoaded) CompatibilityReport(false, emptyList()) else runCatching { parseCompatibility(nativeToolchainCompatibility()) }.getOrDefault(CompatibilityReport(false, emptyList()))
    fun toolchainDependents(toolId: String): List<String> = if (!isLoaded) emptyList() else runCatching { JSONArray(nativeToolchainDependents(toolId)).let { a -> List(a.length()) { a.getString(it) } } }.getOrDefault(emptyList())
    fun toolchainInstall(itemsJson: String, fastProot: Boolean): ToolchainStateSnapshot = if (!isLoaded) ToolchainStateSnapshot(error = loadError) else runCatching { parseToolchainSnapshot(nativeToolchainInstall(itemsJson, fastProot)) }.getOrElse { ToolchainStateSnapshot(error = it.message) }
    fun toolchainStop() { if (isLoaded) runCatching { nativeToolchainStop() } }
    fun toolchainRemove(toolId: String): ToolchainStateSnapshot = if (!isLoaded) ToolchainStateSnapshot(error = loadError) else runCatching { parseToolchainSnapshot(nativeToolchainRemove(toolId)) }.getOrDefault(ToolchainStateSnapshot())
    fun toolchainTestLsp(toolId: String, fastProot: Boolean): ToolchainStateSnapshot = if (!isLoaded) ToolchainStateSnapshot(error = loadError) else runCatching { parseToolchainSnapshot(nativeToolchainTestLsp(toolId, fastProot)) }.getOrDefault(ToolchainStateSnapshot())

    // Phase 4
    fun templatesCatalog(): List<TemplateSpec> = if (!isLoaded) emptyList() else runCatching { parseTemplatesCatalog(nativeTemplatesCatalog()) }.getOrDefault(emptyList())
    fun projectsList(search: String = "", filter: String = "all", sort: String = "recent"): List<ProjectRecord> = if (!isLoaded) emptyList() else runCatching {
        val arr = JSONArray(nativeProjectsList(search, filter, sort))
        List(arr.length()) { parseProject(arr.getJSONObject(it)) }
    }.getOrDefault(emptyList())

    fun projectCreate(appName: String, pkg: String, templateId: String, language: String, minSdk: Int, targetSdk: Int, buildScript: String): Result<ProjectRecord> =
        if (!isLoaded) Result.failure(IllegalStateException(loadError ?: "Native core not loaded")) else runCatching {
            val req = JSONObject().apply {
                put("app_name", appName); put("package_name", pkg); put("template_id", templateId)
                put("language", language); put("min_sdk", minSdk); put("target_sdk", targetSdk); put("build_script", buildScript)
            }
            val o = JSONObject(nativeProjectCreate(req.toString()))
            if (!o.optBoolean("ok", false)) error(o.optString("error", "Failed creating project"))
            parseProject(o.getJSONObject("project"))
        }

    fun projectMarkOpened(id: String): ProjectRecord? = if (!isLoaded) null else runCatching {
        val o = JSONObject(nativeProjectMarkOpened(id)); if (o.optBoolean("ok", false)) parseProject(o.getJSONObject("project")) else null
    }.getOrNull()

    fun projectSetTabs(id: String, tabs: List<String>, active: String?) {
        if (isLoaded) runCatching { nativeProjectSetTabs(id, JSONArray(tabs).toString(), active.orEmpty()) }
    }

    fun projectRename(id: String, newName: String): Result<ProjectRecord> = projectResult { nativeProjectRename(id, newName) }
    fun projectChangePackage(id: String, newPkg: String): Result<ProjectRecord> = projectResult { nativeProjectChangePackage(id, newPkg) }
    fun projectDelete(id: String): Result<Unit> = runCatching {
        val o = JSONObject(nativeProjectDelete(id)); if (!o.optBoolean("ok", false)) error(o.optString("error", "Delete failed"))
    }
    fun projectExportZip(id: String): Result<String> = runCatching {
        val o = JSONObject(nativeProjectExportZip(id)); if (!o.optBoolean("ok", false)) error(o.optString("error", "Export failed")); o.getString("path")
    }
    fun projectImportZip(zipPath: String): Result<ProjectRecord> = projectResult { nativeProjectImportZip(zipPath) }
    fun projectImportFolder(folderPath: String): Result<ProjectRecord> = projectResult { nativeProjectImportFolder(folderPath) }
    fun projectClone(url: String, fastProot: Boolean): CloneStateSnapshot = if (!isLoaded) CloneStateSnapshot(done = true, error = loadError) else runCatching { parseCloneSnapshot(nativeProjectClone(url, fastProot)) }.getOrElse { CloneStateSnapshot(done = true, error = it.message) }
    fun projectCloneSnapshot(): CloneStateSnapshot = if (!isLoaded) CloneStateSnapshot() else runCatching { parseCloneSnapshot(nativeProjectCloneSnapshot()) }.getOrDefault(CloneStateSnapshot())
    fun projectCloneStop() { if (isLoaded) runCatching { nativeProjectCloneStop() } }

    fun fsList(path: String, filter: String = "", sortBy: String = "name", showHidden: Boolean = false): Result<List<FsEntry>> = runCatching {
        val o = JSONObject(nativeFsList(path, filter, sortBy, showHidden))
        if (!o.optBoolean("ok", false)) error(o.optString("error", "Cannot list directory"))
        val arr = o.getJSONArray("entries")
        List(arr.length()) { parseFsEntry(arr.getJSONObject(it)) }
    }
    fun fsStat(path: String): Result<FsEntry> = runCatching {
        val o = JSONObject(nativeFsStat(path)); if (!o.optBoolean("ok", false)) error(o.optString("error", "Stat failed")); parseFsEntry(o.getJSONObject("entry"))
    }
    fun fsCreateFile(parent: String, name: String): Result<String> = pathResult { nativeFsCreateFile(parent, name) }
    fun fsCreateDir(parent: String, name: String): Result<String> = pathResult { nativeFsCreateDir(parent, name) }
    fun fsRename(path: String, newName: String): Result<String> = pathResult { nativeFsRename(path, newName) }
    fun fsCopy(src: String, destDir: String): Result<String> = pathResult { nativeFsCopy(src, destDir) }
    fun fsMove(src: String, destDir: String): Result<String> = pathResult { nativeFsMove(src, destDir) }
    fun fsDelete(path: String): Result<Unit> = runCatching {
        val o = JSONObject(nativeFsDelete(path)); if (!o.optBoolean("ok", false)) error(o.optString("error", "Delete failed"))
    }
    fun fileRead(path: String): FileReadResult = if (!isLoaded) FileReadResult(false, path, "", "", 0, "plaintext", false, false, false, loadError) else runCatching { parseFileRead(nativeFileRead(path)) }.getOrElse { FileReadResult(false, path, "", "", 0, "plaintext", false, false, false, it.message) }
    fun fileWrite(path: String, content: String, expectedSha256: String?, force: Boolean): FileWriteResult = if (!isLoaded) FileWriteResult(false, null, null, null, null, 0, loadError) else runCatching { parseFileWrite(nativeFileWrite(path, content, expectedSha256.orEmpty(), force)) }.getOrElse { FileWriteResult(false, null, null, null, null, 0, it.message) }
    fun toggleComment(text: String, startLine: Int, endLine: Int, langId: String): String = if (!isLoaded) text else runCatching { nativeToggleComment(text, startLine, endLine, langId) }.getOrDefault(text)
    fun formatCode(text: String, langId: String, tabWidth: Int): String = if (!isLoaded) text else runCatching { nativeFormatCode(text, langId, tabWidth) }.getOrDefault(text)

    private inline fun projectResult(call: () -> String): Result<ProjectRecord> =
        if (!isLoaded) Result.failure(IllegalStateException(loadError ?: "Native core not loaded")) else runCatching {
            val o = JSONObject(call()); if (!o.optBoolean("ok", false)) error(o.optString("error", "Operation failed")); parseProject(o.getJSONObject("project"))
        }
    private inline fun pathResult(call: () -> String): Result<String> =
        if (!isLoaded) Result.failure(IllegalStateException(loadError ?: "Native core not loaded")) else runCatching {
            val o = JSONObject(call()); if (!o.optBoolean("ok", false)) error(o.optString("error", "Operation failed")); o.getString("path")
        }

    // Internal parsers
    internal fun parseInitResult(raw: String): InitResult {
        val obj = JSONObject(raw)
        if (!obj.optBoolean("ok", false)) return InitResult(ok = false, error = obj.optString("error", "Unknown native error"))
        return InitResult(true, obj.optString("core_version"), obj.optString("app_version"), obj.optInt("android_sdk"), obj.optJSONObject("capabilities")?.let(::parseCapabilities), obj.optBoolean("linux_ready", false))
    }
    internal fun parseCapabilities(obj: JSONObject): ArchCapabilities {
        val items = obj.optJSONArray("unsupported_items")
        return ArchCapabilities(obj.optString("abi"), obj.optBoolean("is_64bit"), obj.optString("ubuntu_arch"), obj.optBoolean("full_toolchain_supported"), if (items == null) emptyList() else List(items.length()) { items.getString(it) }, obj.optString("summary"))
    }
    internal fun parseLinuxSnapshot(raw: String): LinuxStateSnapshot {
        val o = JSONObject(raw)
        if (o.has("ok") && !o.optBoolean("ok", true)) return LinuxStateSnapshot(error = o.optString("error", "Unknown error"))
        val checksArr = o.optJSONArray("checks")
        val checks = if (checksArr == null) emptyList() else List(checksArr.length()) { i -> checksArr.getJSONObject(i).let { SelfTestCheck(it.getString("name"), it.getBoolean("passed"), it.getString("detail")) } }
        val netReport = o.optJSONObject("network_report")?.let { nr ->
            val arr = nr.optJSONArray("items")
            NetworkCheckReport(nr.optBoolean("all_ok"), if (arr == null) emptyList() else List(arr.length()) { i -> arr.getJSONObject(i).let { NetworkCheckItem(it.getString("name"), it.getString("url"), it.getBoolean("ok"), it.optLong("latency_ms"), it.getString("detail")) } }, nr.optString("recovery_hint").takeIf { it.isNotEmpty() && it != "null" })
        }
        return LinuxStateSnapshot(o.optBoolean("busy"), o.optBoolean("ready"), o.optString("installed_archive").takeIf { it.isNotEmpty() && it != "null" }, o.optString("phase", "idle"), o.optString("status_message"), if (o.isNull("progress")) null else o.optDouble("progress").toFloat(), o.optLong("bytes_downloaded"), if (o.isNull("total_bytes")) null else o.optLong("total_bytes"), o.optLong("bytes_per_sec"), o.optLong("files_extracted"), o.optString("output"), o.optString("error").takeIf { it.isNotEmpty() && it != "null" }, o.optString("recovery_hint").takeIf { it.isNotEmpty() && it != "null" }, checks, netReport)
    }
    internal fun parseToolchainCatalog(raw: String): ToolchainCatalog {
        val o = JSONObject(raw); val bArr = o.optJSONArray("agp_bands"); val tArr = o.optJSONArray("tools")
        val tools = if (tArr == null) emptyList() else List(tArr.length()) { i ->
            val t = tArr.getJSONObject(i); val vArr = t.getJSONArray("versions")
            ToolSpec(t.getString("id"), t.getString("name"), t.getString("description"), t.optInt("step_order", i), t.optBoolean("requires_ubuntu", true), t.optBoolean("requires_aarch64", true), t.getString("default_version"), List(vArr.length()) { j ->
                val v = vArr.getJSONObject(j)
                ToolVersionSpec(v.getString("version"), v.getString("label"), v.optBoolean("recommended"), v.optLong("size_bytes"), v.optString("source_kind"), v.optString("archive_format"), v.optString("url"), v.optString("checksum_algo"), v.optString("note").takeIf { it.isNotEmpty() && it != "null" })
            })
        }
        return ToolchainCatalog(if (bArr == null) emptyList() else List(bArr.length()) { bArr.getString(it) }, tools)
    }
    internal fun parseCompatibility(raw: String): CompatibilityReport {
        val o = JSONObject(raw); val arr = o.optJSONArray("issues")
        return CompatibilityReport(o.optBoolean("blocked"), if (arr == null) emptyList() else List(arr.length()) { i -> arr.getJSONObject(i).let { CompatibilityIssue(it.getString("severity"), it.getString("title"), it.getString("detail")) } })
    }
    internal fun parseToolchainSnapshot(raw: String): ToolchainStateSnapshot {
        val o = JSONObject(raw)
        if (o.has("ok") && !o.optBoolean("ok", true)) return ToolchainStateSnapshot(error = o.optString("error", "Unknown error"))
        val mObj = o.optJSONObject("manifest")
        val manifest = if (mObj == null) ToolchainManifest() else {
            val ins = LinkedHashMap<String, InstalledTool>()
            mObj.optJSONObject("installed")?.let { map -> map.keys().forEach { k -> map.getJSONObject(k).let { ins[k] = InstalledTool(it.getString("tool_id"), it.getString("version"), it.getString("install_dir"), it.getString("home_dir"), it.optLong("files_extracted"), it.optLong("size_bytes"), it.optLong("installed_at_ms")) } } }
            val sk = LinkedHashSet<String>(); mObj.optJSONArray("skipped")?.let { arr -> for (i in 0 until arr.length()) sk.add(arr.getString(i)) }
            val sel = LinkedHashMap<String, String>(); mObj.optJSONObject("selected")?.let { map -> map.keys().forEach { k -> sel[k] = map.getString(k) } }
            ToolchainManifest(ins, sk, sel, mObj.optString("target_agp", "8.11-8.13"))
        }
        val lsp = o.optJSONObject("last_lsp_test")?.let { LspTestResult(it.getString("tool_id"), it.getString("version"), it.optBoolean("ok"), it.optLong("latency_ms"), it.optString("output")) }
        return ToolchainStateSnapshot(o.optBoolean("busy"), o.optString("active_tool_id").takeIf { it.isNotEmpty() && it != "null" }, o.optString("active_version").takeIf { it.isNotEmpty() && it != "null" }, o.optInt("queue_done"), o.optInt("queue_total"), o.optString("phase", "idle"), o.optString("status_message"), if (o.isNull("progress")) null else o.optDouble("progress").toFloat(), o.optLong("bytes_downloaded"), if (o.isNull("total_bytes")) null else o.optLong("total_bytes"), o.optLong("bytes_per_sec"), o.optLong("files_extracted"), o.optString("error").takeIf { it.isNotEmpty() && it != "null" }, o.optString("recovery_hint").takeIf { it.isNotEmpty() && it != "null" }, o.optString("output"), manifest, lsp)
    }
    internal fun parseTemplatesCatalog(raw: String): List<TemplateSpec> {
        val arr = JSONArray(raw)
        return List(arr.length()) { i -> arr.getJSONObject(i).let { TemplateSpec(it.getString("id"), it.getString("name"), it.getString("description"), it.optBoolean("kotlin_only"), it.optInt("min_sdk_floor", 24), it.optBoolean("coming_soon"), it.optString("category", "android")) } }
    }
    internal fun parseProject(o: JSONObject): ProjectRecord {
        val tabsArr = o.optJSONArray("open_tabs")
        val tabs = if (tabsArr == null) emptyList() else List(tabsArr.length()) { tabsArr.getString(it) }
        return ProjectRecord(
            id = o.getString("id"), name = o.getString("name"), packageName = o.getString("package_name"),
            path = o.getString("path"), templateId = o.optString("template_id"), language = o.optString("language", "kotlin"),
            buildScript = o.optString("build_script", "kts"), minSdk = o.optInt("min_sdk", 26), targetSdk = o.optInt("target_sdk", 36),
            createdAtMs = o.optLong("created_at_ms"), lastOpenedMs = o.optLong("last_opened_ms"),
            openTabs = tabs, activeTab = o.optString("active_tab").takeIf { it.isNotEmpty() && it != "null" },
        )
    }
    internal fun parseCloneSnapshot(raw: String): CloneStateSnapshot {
        val o = JSONObject(raw)
        return CloneStateSnapshot(
            busy = o.optBoolean("busy"), done = o.optBoolean("done"), ok = o.optBoolean("ok"),
            url = o.optString("url"), output = o.optString("output"),
            error = o.optString("error").takeIf { it.isNotEmpty() && it != "null" },
            project = o.optJSONObject("project")?.let(::parseProject),
        )
    }
    internal fun parseFsEntry(o: JSONObject) = FsEntry(
        o.getString("name"), o.getString("path"), o.optBoolean("is_dir"), o.optLong("size_bytes"),
        o.optLong("modified_ms"), o.optBoolean("is_hidden"), o.optString("extension"),
        o.optBoolean("is_image"), o.optBoolean("is_too_large"),
    )
    internal fun parseFileRead(raw: String): FileReadResult {
        val o = JSONObject(raw)
        return FileReadResult(
            o.optBoolean("ok"), o.optString("path"), o.optString("content"), o.optString("sha256"),
            o.optLong("modified_ms"), o.optString("language_id", "plaintext"),
            o.optBoolean("is_image"), o.optBoolean("is_binary"), o.optBoolean("is_too_large"),
            o.optString("error").takeIf { it.isNotEmpty() && it != "null" },
        )
    }
    internal fun parseFileWrite(raw: String): FileWriteResult {
        val o = JSONObject(raw)
        return FileWriteResult(
            o.optBoolean("ok"),
            o.optString("conflict").takeIf { it.isNotEmpty() && it != "null" },
            o.optString("disk_sha256").takeIf { it.isNotEmpty() && it != "null" },
            o.optString("disk_content").takeIf { it.isNotEmpty() && it != "null" },
            o.optString("new_sha256").takeIf { it.isNotEmpty() && it != "null" },
            o.optLong("modified_ms"),
            o.optString("error").takeIf { it.isNotEmpty() && it != "null" },
        )
    }

    // Phase 5 build & app log methods
    fun buildSnapshot(): BuildStateSnapshot = if (!isLoaded) BuildStateSnapshot(error = loadError) else runCatching { parseBuildSnapshot(nativeBuildSnapshot()) }.getOrElse { BuildStateSnapshot(error = it.message) }
    fun buildValidate(rawCmd: String): Result<List<String>> = if (!isLoaded) Result.failure(IllegalStateException(loadError ?: "Native core not loaded")) else runCatching {
        val o = JSONObject(nativeBuildValidate(rawCmd))
        if (!o.optBoolean("ok", false)) error(o.optString("error", "Invalid command"))
        val arr = o.getJSONArray("tokens")
        List(arr.length()) { arr.getString(it) }
    }
    fun buildRun(projectId: String, projectPath: String, rawCmd: String, rebuild: Boolean, settings: AppSettings): BuildStateSnapshot {
        if (!isLoaded) return BuildStateSnapshot(error = loadError)
        val speed = JSONObject().apply {
            put("fast_proot", settings.fastProot)
            put("gradle_warmup", settings.gradleWarmup)
            put("gradle_config_cache", settings.gradleConfigCache)
            put("skip_release_lint", settings.skipReleaseLint)
            put("kotlin_in_process", settings.kotlinInProcess)
        }.toString()
        return runCatching { parseBuildSnapshot(nativeBuildRun(projectId, projectPath, rawCmd, rebuild, speed)) }
            .getOrElse { BuildStateSnapshot(error = it.message) }
    }
    fun buildStop() { if (isLoaded) runCatching { nativeBuildStop() } }
    fun buildClear() { if (isLoaded) runCatching { nativeBuildClear() } }
    fun buildRecentTasks(projectId: String): List<String> = if (!isLoaded) emptyList() else runCatching {
        val arr = JSONArray(nativeBuildRecentTasks(projectId))
        List(arr.length()) { arr.getString(it) }
    }.getOrDefault(emptyList())
    fun buildLoadTasks(projectId: String, projectPath: String, fastProot: Boolean): Result<List<GradleTaskInfo>> = if (!isLoaded) Result.failure(IllegalStateException(loadError ?: "Native core not loaded")) else runCatching {
        val o = JSONObject(nativeBuildLoadTasks(projectId, projectPath, fastProot))
        if (!o.optBoolean("ok", false)) error(o.optString("error", "Failed loading tasks"))
        val arr = o.getJSONArray("tasks")
        List(arr.length()) { i -> arr.getJSONObject(i).let { GradleTaskInfo(it.getString("name"), it.getString("group"), it.getString("description")) } }
    }
    fun buildAiPrompt(projectName: String): String = if (!isLoaded) "" else runCatching { nativeBuildAiPrompt(projectName) }.getOrDefault("")
    fun appLogPush(packageName: String, level: String, tag: String, message: String, stackTrace: String = "") {
        if (isLoaded) runCatching { nativeAppLogPush(packageName, level, tag, message, stackTrace) }
    }
    fun appLogList(levelFilter: String = "all", query: String = ""): List<AppLogEntry> = if (!isLoaded) emptyList() else runCatching {
        val arr = JSONArray(nativeAppLogList(levelFilter, query))
        List(arr.length()) { i ->
            arr.getJSONObject(i).let {
                AppLogEntry(
                    it.getLong("id"),
                    it.getLong("timestamp_ms"),
                    it.getString("package_name"),
                    it.getString("level"),
                    it.getString("tag"),
                    it.getString("message"),
                    it.optString("stack_trace").takeIf { s -> s.isNotEmpty() && s != "null" },
                )
            }
        }
    }.getOrDefault(emptyList())
    fun appLogClear() { if (isLoaded) runCatching { nativeAppLogClear() } }

    fun parseBuildSnapshot(json: String): BuildStateSnapshot {
        val o = JSONObject(json)
        val stagesArr = o.optJSONArray("stages") ?: JSONArray()
        val stages = List(stagesArr.length()) { i ->
            stagesArr.getJSONObject(i).let {
                BuildStage(
                    it.getString("id"),
                    it.getString("label"),
                    it.getString("status"),
                    it.getLong("elapsed_ms"),
                    it.getInt("tasks_ran"),
                    it.getInt("tasks_up_to_date"),
                    it.getInt("tasks_cached"),
                )
            }
        }
        val probsArr = o.optJSONArray("problems") ?: JSONArray()
        val problems = List(probsArr.length()) { i ->
            probsArr.getJSONObject(i).let {
                BuildProblem(
                    it.getString("severity"),
                    it.getString("file"),
                    it.getInt("line"),
                    it.getInt("col"),
                    it.getString("message"),
                    it.getString("source"),
                )
            }
        }
        val artObj = o.optJSONObject("artifact")
        val artifact = artObj?.let { a ->
            val sigArr = a.optJSONArray("signatures") ?: JSONArray()
            BuildArtifact(
                a.getString("path"),
                a.getString("file_name"),
                a.getString("kind"),
                a.getLong("size_bytes"),
                a.getLong("build_time_ms"),
                a.getString("sha256"),
                List(sigArr.length()) { sigArr.getString(it) },
            )
        }
        val tasksArr = o.optJSONArray("all_tasks") ?: JSONArray()
        val allTasks = List(tasksArr.length()) { i ->
            tasksArr.getJSONObject(i).let {
                GradleTaskInfo(it.getString("name"), it.getString("group"), it.getString("description"))
            }
        }
        return BuildStateSnapshot(
            busy = o.optBoolean("busy"),
            done = o.optBoolean("done"),
            ok = o.optBoolean("ok"),
            projectId = o.optString("project_id"),
            command = o.optString("command", "assembleDebug"),
            rebuild = o.optBoolean("rebuild"),
            exitCode = if (o.isNull("exit_code")) null else o.optInt("exit_code"),
            elapsedMs = o.optLong("elapsed_ms"),
            statusMessage = o.optString("status_message"),
            error = o.optString("error").takeIf { it.isNotEmpty() && it != "null" },
            recoveryHint = o.optString("recovery_hint").takeIf { it.isNotEmpty() && it != "null" },
            rawOutput = o.optString("raw_output"),
            stages = stages,
            ranTotal = o.optInt("ran_total"),
            upToDateTotal = o.optInt("up_to_date_total"),
            cachedTotal = o.optInt("cached_total"),
            problems = problems,
            artifact = artifact,
            tasksLoading = o.optBoolean("tasks_loading"),
            tasksError = o.optString("tasks_error").takeIf { it.isNotEmpty() && it != "null" },
            allTasks = allTasks,
        )
    }

    // Phase 6: Signing & Git methods
    fun signingList(): List<KeystoreEntry> = if (!isLoaded) emptyList() else runCatching {
        val arr = JSONArray(nativeSigningList())
        List(arr.length()) { parseKeystore(arr.getJSONObject(it)) }
    }.getOrDefault(emptyList())

    fun signingCreate(
        alias: String, password: String, cn: String, ou: String, org: String,
        city: String, state: String, countryCode: String, algorithm: String,
        keySize: Int, validityYears: Int, fastProot: Boolean,
    ): Result<KeystoreEntry> = if (!isLoaded) Result.failure(IllegalStateException(loadError ?: "Native core not loaded")) else runCatching {
        val req = JSONObject().apply {
            put("alias", alias); put("password", password); put("common_name", cn)
            put("org_unit", ou); put("org", org); put("city", city); put("state", state)
            put("country_code", countryCode); put("algorithm", algorithm)
            put("key_size", keySize); put("validity_years", validityYears)
        }.toString()
        val o = JSONObject(nativeSigningCreate(req, fastProot))
        if (!o.optBoolean("ok", false)) error(o.optString("error", "Create key failed"))
        parseKeystore(o.getJSONObject("entry"))
    }

    fun signingImport(srcPath: String, alias: String, password: String, fastProot: Boolean): Result<KeystoreEntry> =
        if (!isLoaded) Result.failure(IllegalStateException(loadError ?: "Native core not loaded")) else runCatching {
            val o = JSONObject(nativeSigningImport(srcPath, alias, password, fastProot))
            if (!o.optBoolean("ok", false)) error(o.optString("error", "Import keystore failed"))
            parseKeystore(o.getJSONObject("entry"))
        }

    fun signingUpdateSchemes(id: String, v1: Boolean, v2: Boolean, v3: Boolean, v4: Boolean): Result<KeystoreEntry> =
        if (!isLoaded) Result.failure(IllegalStateException(loadError ?: "Native core not loaded")) else runCatching {
            val o = JSONObject(nativeSigningUpdateSchemes(id, v1, v2, v3, v4))
            if (!o.optBoolean("ok", false)) error(o.optString("error", "Invalid scheme combination"))
            parseKeystore(o.getJSONObject("entry"))
        }

    fun signingDelete(id: String): Result<Unit> =
        if (!isLoaded) Result.failure(IllegalStateException(loadError ?: "Native core not loaded")) else runCatching {
            val o = JSONObject(nativeSigningDelete(id))
            if (!o.optBoolean("ok", false)) error(o.optString("error", "Delete failed"))
        }

    fun signingBackup(id: String, destPath: String): Result<String> =
        if (!isLoaded) Result.failure(IllegalStateException(loadError ?: "Native core not loaded")) else runCatching {
            val o = JSONObject(nativeSigningBackup(id, destPath))
            if (!o.optBoolean("ok", false)) error(o.optString("error", "Backup failed"))
            o.getString("path")
        }

    fun signingVerifyApk(apkPath: String, fastProot: Boolean): Result<ApkVerificationResult> =
        if (!isLoaded) Result.failure(IllegalStateException(loadError ?: "Native core not loaded")) else runCatching {
            val raw = nativeSigningVerifyApk(apkPath, fastProot)
            val o = JSONObject(raw)
            if (o.has("error") && !o.has("v1_ok")) error(o.optString("error", "Verify failed"))
            parseApkVerification(raw)
        }

    fun buildSignedRelease(
        projectId: String, projectPath: String, task: String,
        keystoreId: String, storePass: String, keyPass: String, settings: AppSettings,
    ): BuildStateSnapshot {
        if (!isLoaded) return BuildStateSnapshot(error = loadError)
        val speed = JSONObject().apply {
            put("fast_proot", settings.fastProot)
            put("gradle_warmup", settings.gradleWarmup)
            put("gradle_config_cache", settings.gradleConfigCache)
            put("skip_release_lint", settings.skipReleaseLint)
            put("kotlin_in_process", settings.kotlinInProcess)
        }.toString()
        return runCatching {
            parseBuildSnapshot(nativeBuildSignedRelease(projectId, projectPath, task, keystoreId, storePass, keyPass, speed))
        }.getOrElse { BuildStateSnapshot(error = it.message) }
    }

    fun gitInit(projectPath: String, fastProot: Boolean): Result<GitStatusReport> =
        if (!isLoaded) Result.failure(IllegalStateException("Native core not loaded")) else runCatching {
            val raw = nativeGitInit(projectPath, fastProot)
            val o = JSONObject(raw)
            if (o.has("ok") && !o.optBoolean("ok", true)) error(o.optString("error", "git init failed"))
            parseGitStatus(raw)
        }

    fun gitStatus(projectPath: String, fastProot: Boolean): GitStatusReport =
        if (!isLoaded) GitStatusReport(error = loadError) else runCatching { parseGitStatus(nativeGitStatus(projectPath, fastProot)) }
            .getOrElse { GitStatusReport(error = it.message) }

    fun gitDiff(projectPath: String, filePath: String, staged: Boolean, untracked: Boolean, fastProot: Boolean): Result<String> =
        if (!isLoaded) Result.failure(IllegalStateException("Native core not loaded")) else runCatching {
            val o = JSONObject(nativeGitDiff(projectPath, filePath, staged, untracked, fastProot))
            if (!o.optBoolean("ok", false)) error(o.optString("error", "diff failed"))
            o.getString("diff")
        }

    fun gitStage(projectPath: String, filePath: String, fastProot: Boolean): Result<GitStatusReport> =
        if (!isLoaded) Result.failure(IllegalStateException("Native core not loaded")) else runCatching {
            val raw = nativeGitStage(projectPath, filePath, fastProot)
            val o = JSONObject(raw)
            if (o.has("ok") && !o.optBoolean("ok", true)) error(o.optString("error", "stage failed"))
            parseGitStatus(raw)
        }

    fun gitUnstage(projectPath: String, filePath: String, fastProot: Boolean): Result<GitStatusReport> =
        if (!isLoaded) Result.failure(IllegalStateException("Native core not loaded")) else runCatching {
            val raw = nativeGitUnstage(projectPath, filePath, fastProot)
            val o = JSONObject(raw)
            if (o.has("ok") && !o.optBoolean("ok", true)) error(o.optString("error", "unstage failed"))
            parseGitStatus(raw)
        }

    fun gitDiscard(projectPath: String, filePath: String, untracked: Boolean, fastProot: Boolean): Result<Pair<GitStatusReport, String?>> =
        if (!isLoaded) Result.failure(IllegalStateException("Native core not loaded")) else runCatching {
            val o = JSONObject(nativeGitDiscard(projectPath, filePath, untracked, fastProot))
            if (!o.optBoolean("ok", false)) error(o.optString("error", "discard failed"))
            val snap = o.optString("snapshot_path").takeIf { it.isNotEmpty() && it != "null" }
            parseGitStatus(o.getJSONObject("status").toString()) to snap
        }

    fun gitCommit(projectPath: String, message: String, authorName: String, authorEmail: String, fastProot: Boolean): Result<GitStatusReport> =
        if (!isLoaded) Result.failure(IllegalStateException("Native core not loaded")) else runCatching {
            val o = JSONObject(nativeGitCommit(projectPath, message, authorName, authorEmail, fastProot))
            if (!o.optBoolean("ok", false)) error(o.optString("error", "commit failed"))
            parseGitStatus(o.getJSONObject("status").toString())
        }

    fun gitPush(projectPath: String, token: String, fastProot: Boolean): Result<String> =
        if (!isLoaded) Result.failure(IllegalStateException("Native core not loaded")) else runCatching {
            val o = JSONObject(nativeGitPush(projectPath, token, fastProot))
            if (!o.optBoolean("ok", false)) error(o.optString("error", "push failed"))
            o.optString("output", "Pushed successfully.")
        }

    fun gitCreateBranch(projectPath: String, name: String, fastProot: Boolean): Result<GitStatusReport> =
        if (!isLoaded) Result.failure(IllegalStateException("Native core not loaded")) else runCatching {
            val raw = nativeGitCreateBranch(projectPath, name, fastProot)
            val o = JSONObject(raw)
            if (o.has("ok") && !o.optBoolean("ok", true)) error(o.optString("error", "create branch failed"))
            parseGitStatus(raw)
        }

    fun gitSwitchBranch(projectPath: String, name: String, fastProot: Boolean): Result<GitStatusReport> =
        if (!isLoaded) Result.failure(IllegalStateException("Native core not loaded")) else runCatching {
            val raw = nativeGitSwitchBranch(projectPath, name, fastProot)
            val o = JSONObject(raw)
            if (o.has("ok") && !o.optBoolean("ok", true)) error(o.optString("error", "switch branch failed"))
            parseGitStatus(raw)
        }

    fun gitSetAuthor(projectPath: String, name: String, email: String, fastProot: Boolean): Result<Unit> =
        if (!isLoaded) Result.failure(IllegalStateException("Native core not loaded")) else runCatching {
            val o = JSONObject(nativeGitSetAuthor(projectPath, name, email, fastProot))
            if (!o.optBoolean("ok", false)) error(o.optString("error", "author update failed"))
        }

    fun gitSetRemote(projectPath: String, url: String, fastProot: Boolean): Result<Unit> =
        if (!isLoaded) Result.failure(IllegalStateException("Native core not loaded")) else runCatching {
            val o = JSONObject(nativeGitSetRemote(projectPath, url, fastProot))
            if (!o.optBoolean("ok", false)) error(o.optString("error", "remote update failed"))
        }

    fun projectSearchText(projectPath: String, query: String, maxResults: Int = 80): List<SearchHit> =
        if (!isLoaded) emptyList() else runCatching {
            val arr = JSONArray(nativeProjectSearchText(projectPath, query, maxResults))
            List(arr.length()) { i -> arr.getJSONObject(i).let { SearchHit(it.getString("file"), it.getInt("line"), it.getString("snippet")) } }
        }.getOrDefault(emptyList())

    // Phase 7 wrappers
    fun searchReplacePreview(
        projectPath: String, query: String, replacement: String,
        useRegex: Boolean, ignoreCase: Boolean, includeGlob: String, excludeGlob: String, maxHits: Int = 100,
    ): SearchReplacePreview =
        if (!isLoaded) SearchReplacePreview(false, 0, 0, false, error = "Native core not loaded")
        else runCatching {
            parseSearchReplacePreview(nativeSearchReplacePreview(projectPath, query, replacement, useRegex, ignoreCase, includeGlob, excludeGlob, maxHits))
        }.getOrElse { SearchReplacePreview(false, 0, 0, false, error = it.message) }

    fun searchReplaceApply(
        projectPath: String, query: String, replacement: String,
        useRegex: Boolean, ignoreCase: Boolean, includeGlob: String, excludeGlob: String, selectedFiles: List<String>,
    ): SearchReplaceApplyResult =
        if (!isLoaded) SearchReplaceApplyResult(false, 0, 0, 0, listOf("Native core not loaded"))
        else runCatching {
            val o = JSONObject(nativeSearchReplaceApply(projectPath, query, replacement, useRegex, ignoreCase, includeGlob, excludeGlob, JSONArray(selectedFiles).toString()))
            val errs = o.optJSONArray("errors") ?: JSONArray()
            SearchReplaceApplyResult(o.optBoolean("ok"), o.optInt("files_modified"), o.optInt("replacements_made"), o.optInt("snapshots_saved"), List(errs.length()) { errs.getString(it) })
        }.getOrElse { SearchReplaceApplyResult(false, 0, 0, 0, listOf(it.message ?: "error")) }

    fun historyList(projectPath: String, relPathFilter: String = ""): List<HistoryEntry> =
        if (!isLoaded) emptyList() else runCatching {
            val arr = JSONArray(nativeHistoryList(projectPath, relPathFilter))
            List(arr.length()) { i ->
                arr.getJSONObject(i).let {
                    HistoryEntry(it.getString("id"), it.getString("rel_path"), it.getString("snap_file"), it.optString("sha256"), it.optLong("size_bytes"), it.optLong("timestamp_ms"), it.optString("reason", "save"))
                }
            }
        }.getOrDefault(emptyList())

    fun historyDiff(projectPath: String, snapshotId: String): Result<String> =
        if (!isLoaded) Result.failure(IllegalStateException("Native core not loaded")) else runCatching {
            val o = JSONObject(nativeHistoryDiff(projectPath, snapshotId))
            if (!o.optBoolean("ok", false)) error(o.optString("error", "diff failed"))
            o.optString("diff")
        }

    fun historyRestore(projectPath: String, snapshotId: String): Result<HistoryRestoreResult> =
        if (!isLoaded) Result.failure(IllegalStateException("Native core not loaded")) else runCatching {
            val o = JSONObject(nativeHistoryRestore(projectPath, snapshotId))
            if (!o.optBoolean("ok", false)) error(o.optString("error", "restore failed"))
            HistoryRestoreResult(true, o.getString("rel_path"), o.optString("content"), o.optString("sha256"), o.optString("backup_id").takeIf { it.isNotEmpty() && it != "null" })
        }

    fun buildPreview(path: String, content: String): PreviewResult =
        if (!isLoaded) PreviewResult(false, "text", false, error = "Native core not loaded")
        else runCatching { parsePreviewResult(nativePreviewBuild(path, content)) }
            .getOrElse { PreviewResult(false, "text", false, error = it.message) }

    fun extractOutline(content: String, langId: String): List<OutlineItem> =
        if (!isLoaded) emptyList() else runCatching {
            val arr = JSONArray(nativeOutlineExtract(content, langId))
            List(arr.length()) { i -> arr.getJSONObject(i).let { OutlineItem(it.getString("kind"), it.getString("name"), it.optString("detail"), it.getInt("line")) } }
        }.getOrDefault(emptyList())

    fun extractColors(content: String): List<ColorSwatch> =
        if (!isLoaded) emptyList() else runCatching {
            val arr = JSONArray(nativeColorsExtract(content))
            List(arr.length()) { i -> arr.getJSONObject(i).let { ColorSwatch(it.getString("raw"), it.getString("hex"), it.getLong("argb"), it.getInt("line")) } }
        }.getOrDefault(emptyList())

    fun builtinSnippets(langId: String): List<CodeSnippet> =
        if (!isLoaded) emptyList() else runCatching {
            val arr = JSONArray(nativeSnippetsBuiltin(langId))
            List(arr.length()) { i -> arr.getJSONObject(i).let { CodeSnippet(it.getString("prefix"), it.getString("label"), it.getString("body"), it.optString("language", langId)) } }
        }.getOrDefault(emptyList())

    fun resImportDrawable(projectPath: String, srcPath: String, targetName: String): ResourceImportResult =
        if (!isLoaded) ResourceImportResult(false, "", false, error = "Native core not loaded")
        else runCatching {
            val o = JSONObject(nativeResImportDrawable(projectPath, srcPath, targetName))
            ResourceImportResult(o.optBoolean("ok"), o.optString("rel_path"), o.optBoolean("converted_svg"), o.optString("preview_xml").takeIf { it.isNotEmpty() && it != "null" }, o.optString("error").takeIf { it.isNotEmpty() && it != "null" })
        }.getOrElse { ResourceImportResult(false, "", false, error = it.message) }

    fun resFindUnused(projectPath: String): List<UnusedResource> =
        if (!isLoaded) emptyList() else runCatching {
            val arr = JSONArray(nativeResFindUnused(projectPath))
            List(arr.length()) { i -> arr.getJSONObject(i).let { UnusedResource(it.getString("res_type"), it.getString("name"), it.getString("rel_path"), it.optBoolean("is_value_entry"), it.optInt("line")) } }
        }.getOrDefault(emptyList())

    fun resDeleteUnused(projectPath: String, items: List<UnusedResource>): Result<Int> =
        if (!isLoaded) Result.failure(IllegalStateException("Native core not loaded")) else runCatching {
            val arr = JSONArray()
            items.forEach { it ->
                arr.put(JSONObject().apply {
                    put("res_type", it.resType); put("name", it.name); put("rel_path", it.relPath)
                    put("is_value_entry", it.isValueEntry); put("line", it.line)
                })
            }
            val o = JSONObject(nativeResDeleteUnused(projectPath, arr.toString()))
            if (!o.optBoolean("ok", false)) error(o.optString("error", "delete failed"))
            o.optInt("deleted")
        }

    fun depsList(projectPath: String): List<ProjectDependency> =
        if (!isLoaded) emptyList() else runCatching { parseDepsList(nativeDepsList(projectPath)) }.getOrDefault(emptyList())

    fun depsCheckUpdates(projectPath: String): List<ProjectDependency> =
        if (!isLoaded) emptyList() else runCatching { parseDepsList(nativeDepsCheckUpdates(projectPath)) }.getOrDefault(emptyList())

    fun depsApplyUpdates(projectPath: String, deps: List<ProjectDependency>): Result<Int> =
        if (!isLoaded) Result.failure(IllegalStateException("Native core not loaded")) else runCatching {
            val arr = JSONArray()
            deps.filter { it.updateAvailable && !it.latestStable.isNullOrBlank() }.forEach { d ->
                arr.put(JSONObject().apply {
                    put("file_rel", d.fileRel); put("group", d.group); put("artifact", d.artifact)
                    put("old_version", d.version); put("new_version", d.latestStable)
                })
            }
            val o = JSONObject(nativeDepsApplyUpdates(projectPath, arr.toString()))
            if (!o.optBoolean("ok", false)) error(o.optString("error", "update failed"))
            o.optInt("applied")
        }

    fun moduleCreate(
        projectPath: String, moduleName: String, packageName: String, kind: String,
        language: String, buildScript: String, minSdk: Int, targetSdk: Int, addToApp: Boolean,
    ): NewModuleResult =
        if (!isLoaded) NewModuleResult(false, "", 0, false, "Native core not loaded")
        else runCatching {
            val req = JSONObject().apply {
                put("project_path", projectPath); put("module_name", moduleName); put("package_name", packageName)
                put("kind", kind); put("language", language); put("build_script", buildScript)
                put("min_sdk", minSdk); put("target_sdk", targetSdk); put("add_to_app", addToApp)
            }
            val o = JSONObject(nativeModuleCreate(req.toString()))
            NewModuleResult(o.optBoolean("ok"), o.optString("module_dir"), o.optInt("files_created"), o.optBoolean("added_to_app"), o.optString("error").takeIf { it.isNotEmpty() && it != "null" })
        }.getOrElse { NewModuleResult(false, "", 0, false, it.message) }

    fun lspStatus(): LspStatus =
        if (!isLoaded) LspStatus() else runCatching { parseLspStatus(nativeLspStatus()) }.getOrDefault(LspStatus())

    fun lspStart(projectPath: String, langId: String, fastProot: Boolean): Result<LspStatus> =
        if (!isLoaded) Result.failure(IllegalStateException("Native core not loaded")) else runCatching {
            val raw = nativeLspStart(projectPath, langId, fastProot)
            val o = JSONObject(raw)
            if (o.has("error") && !o.has("running")) error(o.optString("error", "LSP failed"))
            parseLspStatus(raw)
        }

    fun lspStop(): LspStatus =
        if (!isLoaded) LspStatus() else runCatching { parseLspStatus(nativeLspStop()) }.getOrDefault(LspStatus())

    fun lspSyncDoc(filePath: String, langId: String, text: String): LspStatus =
        if (!isLoaded) LspStatus() else runCatching { parseLspStatus(nativeLspSyncDoc(filePath, langId, text)) }.getOrDefault(LspStatus())

    fun lspCompletion(filePath: String, line0: Int, col0: Int): List<LspCompletionItem> =
        if (!isLoaded) emptyList() else runCatching {
            val arr = JSONArray(nativeLspCompletion(filePath, line0, col0))
            List(arr.length()) { i -> arr.getJSONObject(i).let { LspCompletionItem(it.getString("label"), it.optString("detail"), it.optString("insert_text", it.getString("label")), it.optString("kind", "text")) } }
        }.getOrDefault(emptyList())

    fun lspRename(filePath: String, line0: Int, col0: Int, newName: String): LspRenameResult =
        if (!isLoaded) LspRenameResult(false, 0, 0, "Native core not loaded")
        else runCatching {
            val o = JSONObject(nativeLspRename(filePath, line0, col0, newName))
            LspRenameResult(o.optBoolean("ok"), o.optInt("files_modified"), o.optInt("edits_applied"), o.optString("error").takeIf { it.isNotEmpty() && it != "null" })
        }.getOrElse { LspRenameResult(false, 0, 0, it.message) }

    // Phase 8: Storage folder two-way sync
    fun storageSyncStatus(phoneDir: String = ""): SyncStatusSnapshot =
        if (!isLoaded) SyncStatusSnapshot(lastError = loadError)
        else runCatching { parseSyncStatus(nativeStorageSyncStatus(phoneDir)) }
            .getOrElse { SyncStatusSnapshot(lastError = it.message) }

    fun storageSyncSetFolder(phoneDir: String): Result<SyncStatusSnapshot> =
        syncResult { nativeStorageSyncSetFolder(phoneDir) }

    fun storageSyncNow(phoneDir: String = "", allowMassDelete: Boolean = false): Result<SyncStatusSnapshot> =
        syncResult { nativeStorageSyncNow(phoneDir, allowMassDelete) }

    fun storageSyncConflictDetail(conflictId: String): Result<ConflictDetail> =
        if (!isLoaded) Result.failure(IllegalStateException(loadError ?: "Native core not loaded")) else runCatching {
            val raw = nativeStorageSyncConflictDetail(conflictId)
            val o = JSONObject(raw)
            if (o.has("ok") && !o.optBoolean("ok", true)) error(o.optString("error", "Cannot load conflict detail"))
            parseConflictDetail(raw)
        }

    fun storageSyncResolveConflict(conflictId: String, resolution: String): Result<SyncStatusSnapshot> =
        syncResult { nativeStorageSyncResolveConflict(conflictId, resolution) }

    fun storageSyncResolveAll(resolution: String): Result<SyncStatusSnapshot> =
        syncResult { nativeStorageSyncResolveAll(resolution) }

    fun storageSyncRestorePendingDeletions(): Result<SyncStatusSnapshot> =
        syncResult { nativeStorageSyncRestorePendingDeletions() }

    private inline fun syncResult(call: () -> String): Result<SyncStatusSnapshot> =
        if (!isLoaded) Result.failure(IllegalStateException(loadError ?: "Native core not loaded")) else runCatching {
            val raw = call()
            val o = JSONObject(raw)
            if (o.has("ok") && !o.optBoolean("ok", true)) error(o.optString("error", "Sync operation failed"))
            parseSyncStatus(raw)
        }

    fun parseSearchReplacePreview(raw: String): SearchReplacePreview {
        val o = JSONObject(raw)
        val fArr = o.optJSONArray("files") ?: JSONArray()
        return SearchReplacePreview(
            ok = o.optBoolean("ok"),
            totalMatches = o.optInt("total_matches"),
            filesMatched = o.optInt("files_matched"),
            truncated = o.optBoolean("truncated"),
            files = List(fArr.length()) { i ->
                val f = fArr.getJSONObject(i)
                val lArr = f.optJSONArray("lines") ?: JSONArray()
                SearchFilePreview(
                    relPath = f.getString("rel_path"),
                    matchCount = f.optInt("match_count"),
                    lines = List(lArr.length()) { j ->
                        lArr.getJSONObject(j).let { SearchLinePreview(it.getInt("line"), it.optString("before"), it.optString("after"), it.optInt("match_count")) }
                    },
                )
            },
            error = o.optString("error").takeIf { it.isNotEmpty() && it != "null" },
        )
    }

    fun parsePreviewResult(raw: String): PreviewResult {
        val o = JSONObject(raw)
        val rootObj = o.optJSONObject("root")
        return PreviewResult(
            ok = o.optBoolean("ok"),
            mode = o.optString("mode", "text"),
            isApproximate = o.optBoolean("is_approximate"),
            root = rootObj?.let(::parsePreviewNode),
            errorLine = if (o.has("error_line") && !o.isNull("error_line")) o.getInt("error_line") else null,
            error = o.optString("error").takeIf { it.isNotEmpty() && it != "null" },
            designJson = o.optString("design_json"),
            renderedHtml = o.optString("rendered_html"),
        )
    }

    private fun parsePreviewNode(o: JSONObject): PreviewNode {
        val cArr = o.optJSONArray("children") ?: JSONArray()
        return PreviewNode(
            tag = o.optString("tag"),
            shortTag = o.optString("short_tag"),
            kind = o.optString("kind", "other"),
            line = o.optInt("line", 1),
            id = o.optString("id").takeIf { it.isNotEmpty() && it != "null" },
            text = o.optString("text").takeIf { it.isNotEmpty() && it != "null" },
            hint = o.optString("hint").takeIf { it.isNotEmpty() && it != "null" },
            width = o.optString("width", "wrap_content"),
            height = o.optString("height", "wrap_content"),
            background = o.optString("background").takeIf { it.isNotEmpty() && it != "null" },
            textColor = o.optString("text_color").takeIf { it.isNotEmpty() && it != "null" },
            textSizeSp = if (o.has("text_size_sp") && !o.isNull("text_size_sp")) o.getDouble("text_size_sp").toFloat() else null,
            paddingDp = o.optDouble("padding_dp", 0.0).toFloat(),
            gravity = o.optString("gravity").takeIf { it.isNotEmpty() && it != "null" },
            children = List(cArr.length()) { parsePreviewNode(cArr.getJSONObject(it)) },
        )
    }

    fun parseDepsList(raw: String): List<ProjectDependency> {
        val arr = JSONArray(raw)
        return List(arr.length()) { i ->
            arr.getJSONObject(i).let {
                ProjectDependency(
                    id = it.getString("id"), fileRel = it.getString("file_rel"), line = it.optInt("line"),
                    group = it.getString("group"), artifact = it.getString("artifact"), version = it.getString("version"),
                    latestStable = it.optString("latest_stable").takeIf { s -> s.isNotEmpty() && s != "null" },
                    updateAvailable = it.optBoolean("update_available"), source = it.optString("source", "local"),
                    error = it.optString("error").takeIf { s -> s.isNotEmpty() && s != "null" },
                )
            }
        }
    }

    fun parseLspStatus(raw: String): LspStatus {
        val o = JSONObject(raw)
        val arr = o.optJSONArray("diagnostics") ?: JSONArray()
        return LspStatus(
            running = o.optBoolean("running"),
            languageId = o.optString("language_id"),
            serverName = o.optString("server_name"),
            projectPath = o.optString("project_path"),
            message = o.optString("message"),
            diagnostics = List(arr.length()) { i ->
                arr.getJSONObject(i).let {
                    LspDiagnostic(it.getString("file"), it.getInt("line"), it.getInt("col"), it.optString("severity", "info"), it.optString("message"), it.optString("source"))
                }
            },
        )
    }

    fun parseKeystore(o: JSONObject): KeystoreEntry = KeystoreEntry(
        id = o.getString("id"), alias = o.getString("alias"), filePath = o.getString("file_path"),
        ownerDn = o.optString("owner_dn"), countryCode = o.optString("country_code"),
        algorithm = o.optString("algorithm", "RSA"), keySize = o.optInt("key_size"),
        validityYears = o.optInt("validity_years"), createdAtMs = o.optLong("created_at_ms"),
        sha1Fp = o.optString("sha1_fp"), sha256Fp = o.optString("sha256_fp"), md5Fp = o.optString("md5_fp"),
        validUntil = o.optString("valid_until"), v1Enabled = o.optBoolean("v1_enabled"),
        v2Enabled = o.optBoolean("v2_enabled", true), v3Enabled = o.optBoolean("v3_enabled", true),
        v4Enabled = o.optBoolean("v4_enabled"),
    )

    fun parseApkVerification(raw: String): ApkVerificationResult {
        val o = JSONObject(raw)
        return ApkVerificationResult(
            ok = o.optBoolean("ok"), apkPath = o.optString("apk_path"),
            v1Ok = o.optBoolean("v1_ok"), v2Ok = o.optBoolean("v2_ok"),
            v3Ok = o.optBoolean("v3_ok"), v4Ok = o.optBoolean("v4_ok"),
            signerSha256 = o.optString("signer_sha256"), output = o.optString("output"),
            usedApksigner = o.optBoolean("used_apksigner"),
        )
    }

    fun parseGitStatus(raw: String): GitStatusReport {
        val o = JSONObject(raw)
        val changesArr = o.optJSONArray("changes") ?: JSONArray()
        val brArr = o.optJSONArray("branches") ?: JSONArray()
        val cArr = o.optJSONArray("commits") ?: JSONArray()
        return GitStatusReport(
            isRepo = o.optBoolean("is_repo"),
            branch = o.optString("branch"),
            remoteUrl = o.optString("remote_url"),
            authorName = o.optString("author_name"),
            authorEmail = o.optString("author_email"),
            changes = List(changesArr.length()) { i ->
                changesArr.getJSONObject(i).let {
                    GitFileChange(it.getString("path"), it.getString("status"), it.getBoolean("staged"), it.getBoolean("untracked"))
                }
            },
            branches = List(brArr.length()) { brArr.getString(it) },
            commits = List(cArr.length()) { i ->
                cArr.getJSONObject(i).let {
                    GitCommitInfo(it.getString("hash"), it.getString("short_hash"), it.getString("author"), it.getString("date_rel"), it.getString("message"))
                }
            },
            error = o.optString("error").takeIf { it.isNotEmpty() && it != "null" },
        )
    }

    fun parseSyncConflict(o: JSONObject): SyncConflict = SyncConflict(
        id = o.getString("id"),
        projectId = o.getString("project_id"),
        projectName = o.optString("project_name", o.getString("project_id")),
        relPath = o.getString("rel_path"),
        kind = o.getString("kind"),
        appState = o.optString("app_state", "missing"),
        phoneState = o.optString("phone_state", "missing"),
        appSize = o.optLong("app_size"),
        phoneSize = o.optLong("phone_size"),
        appModifiedMs = o.optLong("app_modified_ms"),
        phoneModifiedMs = o.optLong("phone_modified_ms"),
        appSha256 = o.optString("app_sha256").takeIf { it.isNotEmpty() && it != "null" },
        phoneSha256 = o.optString("phone_sha256").takeIf { it.isNotEmpty() && it != "null" },
        detectedAtMs = o.optLong("detected_at_ms"),
    )

    fun parseConflictDetail(raw: String): ConflictDetail {
        val o = JSONObject(raw)
        return ConflictDetail(
            conflict = parseSyncConflict(o.getJSONObject("conflict")),
            diff = o.optString("diff"),
            appPreview = o.optString("app_preview"),
            phonePreview = o.optString("phone_preview"),
            isBinary = o.optBoolean("is_binary"),
        )
    }

    fun parseSyncStatus(raw: String): SyncStatusSnapshot {
        val o = JSONObject(raw)
        val extArr = o.optJSONArray("external_only_projects") ?: JSONArray()
        val confArr = o.optJSONArray("conflicts") ?: JSONArray()
        val delArr = o.optJSONArray("pending_deletions") ?: JSONArray()
        val exclArr = o.optJSONArray("excluded_patterns") ?: JSONArray()
        val sumObj = o.optJSONObject("last_summary")
        val summary = sumObj?.let { s ->
            val errArr = s.optJSONArray("errors") ?: JSONArray()
            SyncRunSummary(
                ok = s.optBoolean("ok"),
                timestampMs = s.optLong("timestamp_ms"),
                copiedToPhone = s.optInt("copied_to_phone"),
                copiedToApp = s.optInt("copied_to_app"),
                updatedOnPhone = s.optInt("updated_on_phone"),
                updatedOnApp = s.optInt("updated_on_app"),
                deletedOnPhone = s.optInt("deleted_on_phone"),
                deletedOnApp = s.optInt("deleted_on_app"),
                importedProjects = s.optInt("imported_projects"),
                conflictsFound = s.optInt("conflicts_found"),
                deletionsHeld = s.optInt("deletions_held"),
                massDeletePrompt = s.optBoolean("mass_delete_prompt"),
                skippedExternal = s.optInt("skipped_external"),
                errors = List(errArr.length()) { errArr.getString(it) },
            )
        }
        return SyncStatusSnapshot(
            phoneFolder = o.optString("phone_folder"),
            workspaceRoot = o.optString("workspace_root"),
            phoneFolderExists = o.optBoolean("phone_folder_exists"),
            lastSyncMs = o.optLong("last_sync_ms"),
            lastSummary = summary,
            projectCountApp = o.optInt("project_count_app"),
            projectCountPhone = o.optInt("project_count_phone"),
            externalOnlyProjects = List(extArr.length()) { extArr.getString(it) },
            conflicts = List(confArr.length()) { parseSyncConflict(confArr.getJSONObject(it)) },
            pendingDeletions = List(delArr.length()) { i ->
                delArr.getJSONObject(i).let {
                    PendingDeletion(
                        projectId = it.getString("project_id"),
                        projectName = it.optString("project_name", it.getString("project_id")),
                        relPath = it.getString("rel_path"),
                        targetSide = it.getString("target_side"),
                        isDir = it.optBoolean("is_dir"),
                        sizeBytes = it.optLong("size_bytes"),
                    )
                }
            },
            excludedPatterns = List(exclArr.length()) { exclArr.getString(it) },
            lastError = o.optString("last_error").takeIf { it.isNotEmpty() && it != "null" },
        )
    }

    private external fun nativeInit(filesDir: String, cacheDir: String, nativeLibDir: String, abi: String, is64Bit: Boolean, androidSdk: Int, appVersion: String): String
    private external fun nativeGetCapabilities(): String
    private external fun nativeNormalizeConfig(configJson: String): String
    private external fun nativeNormalizeEditorConfig(configJson: String): String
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
    private external fun nativeToolchainCatalog(): String
    private external fun nativeToolchainSnapshot(): String
    private external fun nativeToolchainSelect(toolId: String, version: String): String
    private external fun nativeToolchainSetAgp(agpBand: String): String
    private external fun nativeToolchainSkip(toolId: String, skipped: Boolean): String
    private external fun nativeToolchainCompatibility(): String
    private external fun nativeToolchainDependents(toolId: String): String
    private external fun nativeToolchainInstall(itemsJson: String, fastProot: Boolean): String
    private external fun nativeToolchainStop()
    private external fun nativeToolchainRemove(toolId: String): String
    private external fun nativeToolchainTestLsp(toolId: String, fastProot: Boolean): String
    private external fun nativeTemplatesCatalog(): String
    private external fun nativeProjectsList(search: String, filter: String, sort: String): String
    private external fun nativeProjectCreate(reqJson: String): String
    private external fun nativeProjectMarkOpened(id: String): String
    private external fun nativeProjectSetTabs(id: String, tabsJson: String, active: String): String
    private external fun nativeProjectRename(id: String, newName: String): String
    private external fun nativeProjectChangePackage(id: String, newPkg: String): String
    private external fun nativeProjectDelete(id: String): String
    private external fun nativeProjectExportZip(id: String): String
    private external fun nativeProjectImportZip(zipPath: String): String
    private external fun nativeProjectImportFolder(folderPath: String): String
    private external fun nativeProjectClone(url: String, fastProot: Boolean): String
    private external fun nativeProjectCloneSnapshot(): String
    private external fun nativeProjectCloneStop()
    private external fun nativeFsList(path: String, filter: String, sortBy: String, showHidden: Boolean): String
    private external fun nativeFsStat(path: String): String
    private external fun nativeFsCreateFile(parent: String, name: String): String
    private external fun nativeFsCreateDir(parent: String, name: String): String
    private external fun nativeFsRename(path: String, newName: String): String
    private external fun nativeFsCopy(src: String, destDir: String): String
    private external fun nativeFsMove(src: String, destDir: String): String
    private external fun nativeFsDelete(path: String): String
    private external fun nativeFileRead(path: String): String
    private external fun nativeFileWrite(path: String, content: String, expectedSha256: String, force: Boolean): String
    private external fun nativeToggleComment(text: String, startLine: Int, endLine: Int, langId: String): String
    private external fun nativeFormatCode(text: String, langId: String, tabWidth: Int): String
    private external fun nativeBuildSnapshot(): String
    private external fun nativeBuildValidate(rawCmd: String): String
    private external fun nativeBuildRun(projectId: String, projectPath: String, rawCmd: String, rebuild: Boolean, speedJson: String): String
    private external fun nativeBuildStop()
    private external fun nativeBuildClear()
    private external fun nativeBuildRecentTasks(projectId: String): String
    private external fun nativeBuildLoadTasks(projectId: String, projectPath: String, fastProot: Boolean): String
    private external fun nativeBuildAiPrompt(projectName: String): String
    private external fun nativeAppLogPush(packageName: String, level: String, tag: String, message: String, stackTrace: String)
    private external fun nativeAppLogList(levelFilter: String, query: String): String
    private external fun nativeAppLogClear()
    private external fun nativeSigningList(): String
    private external fun nativeSigningCreate(reqJson: String, fastProot: Boolean): String
    private external fun nativeSigningImport(srcPath: String, alias: String, password: String, fastProot: Boolean): String
    private external fun nativeSigningUpdateSchemes(id: String, v1: Boolean, v2: Boolean, v3: Boolean, v4: Boolean): String
    private external fun nativeSigningDelete(id: String): String
    private external fun nativeSigningBackup(id: String, destPath: String): String
    private external fun nativeSigningVerifyApk(apkPath: String, fastProot: Boolean): String
    private external fun nativeBuildSignedRelease(projectId: String, projectPath: String, task: String, keystoreId: String, storePass: String, keyPass: String, speedJson: String): String
    private external fun nativeGitInit(projectPath: String, fastProot: Boolean): String
    private external fun nativeGitStatus(projectPath: String, fastProot: Boolean): String
    private external fun nativeGitDiff(projectPath: String, filePath: String, staged: Boolean, untracked: Boolean, fastProot: Boolean): String
    private external fun nativeGitStage(projectPath: String, filePath: String, fastProot: Boolean): String
    private external fun nativeGitUnstage(projectPath: String, filePath: String, fastProot: Boolean): String
    private external fun nativeGitDiscard(projectPath: String, filePath: String, untracked: Boolean, fastProot: Boolean): String
    private external fun nativeGitCommit(projectPath: String, msg: String, authorName: String, authorEmail: String, fastProot: Boolean): String
    private external fun nativeGitPush(projectPath: String, token: String, fastProot: Boolean): String
    private external fun nativeGitCreateBranch(projectPath: String, name: String, fastProot: Boolean): String
    private external fun nativeGitSwitchBranch(projectPath: String, name: String, fastProot: Boolean): String
    private external fun nativeGitSetAuthor(projectPath: String, name: String, email: String, fastProot: Boolean): String
    private external fun nativeGitSetRemote(projectPath: String, url: String, fastProot: Boolean): String
    private external fun nativeProjectSearchText(projectPath: String, query: String, maxResults: Int): String
    private external fun nativeSearchReplacePreview(projectPath: String, query: String, replacement: String, useRegex: Boolean, ignoreCase: Boolean, includeGlob: String, excludeGlob: String, maxHits: Int): String
    private external fun nativeSearchReplaceApply(projectPath: String, query: String, replacement: String, useRegex: Boolean, ignoreCase: Boolean, includeGlob: String, excludeGlob: String, selectedFilesJson: String): String
    private external fun nativeHistoryList(projectPath: String, relPathFilter: String): String
    private external fun nativeHistoryDiff(projectPath: String, snapshotId: String): String
    private external fun nativeHistoryRestore(projectPath: String, snapshotId: String): String
    private external fun nativePreviewBuild(path: String, content: String): String
    private external fun nativeOutlineExtract(content: String, languageId: String): String
    private external fun nativeColorsExtract(content: String): String
    private external fun nativeSnippetsBuiltin(languageId: String): String
    private external fun nativeResImportDrawable(projectPath: String, srcPath: String, targetName: String): String
    private external fun nativeResFindUnused(projectPath: String): String
    private external fun nativeResDeleteUnused(projectPath: String, itemsJson: String): String
    private external fun nativeDepsList(projectPath: String): String
    private external fun nativeDepsCheckUpdates(projectPath: String): String
    private external fun nativeDepsApplyUpdates(projectPath: String, updatesJson: String): String
    private external fun nativeModuleCreate(requestJson: String): String
    private external fun nativeLspStatus(): String
    private external fun nativeLspStart(projectPath: String, langId: String, fastProot: Boolean): String
    private external fun nativeLspStop(): String
    private external fun nativeLspSyncDoc(filePath: String, langId: String, text: String): String
    private external fun nativeLspCompletion(filePath: String, line0: Int, col0: Int): String
    private external fun nativeLspRename(filePath: String, line0: Int, col0: Int, newName: String): String
    private external fun nativeStorageSyncStatus(phoneDir: String): String
    private external fun nativeStorageSyncSetFolder(phoneDir: String): String
    private external fun nativeStorageSyncNow(phoneDir: String, allowMassDelete: Boolean): String
    private external fun nativeStorageSyncConflictDetail(conflictId: String): String
    private external fun nativeStorageSyncResolveConflict(conflictId: String, resolution: String): String
    private external fun nativeStorageSyncResolveAll(resolution: String): String
    private external fun nativeStorageSyncRestorePendingDeletions(): String

    // Phase 9: AI Agent wrappers
    fun agentProviders(): List<AgentProviderSpec> =
        if (!isLoaded) emptyList() else runCatching { AgentParsers.parseProviders(nativeAgentProviders()) }.getOrDefault(emptyList())
    fun agentSettingsGet(): AgentSettings =
        if (!isLoaded) AgentSettings() else runCatching { AgentParsers.parseSettings(nativeAgentSettingsGet()) }.getOrDefault(AgentSettings())
    fun agentSettingsSave(settings: AgentSettings): Result<AgentSettings> =
        if (!isLoaded) Result.failure(IllegalStateException("Native core not loaded")) else runCatching {
            val raw = nativeAgentSettingsSave(settings.toJson())
            val o = JSONObject(raw)
            if (o.has("ok") && !o.optBoolean("ok", true)) error(o.optString("error", "Save failed"))
            AgentParsers.parseSettings(raw)
        }
    fun agentPermissionRevoke(permId: String): Result<AgentSettings> =
        if (!isLoaded) Result.failure(IllegalStateException("Native core not loaded")) else runCatching {
            AgentParsers.parseSettings(nativeAgentPermissionRevoke(permId))
        }
    fun agentTestConnection(settings: AgentSettings, apiKey: String): ConnectionTestResult =
        if (!isLoaded) ConnectionTestResult(false, "Native core not loaded", 0L, emptyList())
        else runCatching { AgentParsers.parseConnectionTest(nativeAgentTestConnection(settings.toJson(), apiKey)) }
            .getOrElse { ConnectionTestResult(false, it.message ?: "Error", 0L, emptyList()) }
    fun agentSessionsList(projectId: String, search: String = ""): List<AgentSessionSummary> =
        if (!isLoaded) emptyList() else runCatching { AgentParsers.parseSessionSummaries(nativeAgentSessionsList(projectId, search)) }.getOrDefault(emptyList())
    fun agentSessionCreate(projectId: String, projectPath: String, mode: String = "build"): Result<AgentSession> =
        agentSessionResult { nativeAgentSessionCreate(projectId, projectPath, mode) }
    fun agentSessionLoad(sessionId: String): Result<AgentSession> =
        agentSessionResult { nativeAgentSessionLoad(sessionId) }
    fun agentSessionRename(sessionId: String, title: String): Result<AgentSession> =
        agentSessionResult { nativeAgentSessionRename(sessionId, title) }
    fun agentSessionTogglePin(sessionId: String): Result<AgentSession> =
        agentSessionResult { nativeAgentSessionTogglePin(sessionId) }
    fun agentSessionDelete(sessionId: String): Result<Unit> =
        if (!isLoaded) Result.failure(IllegalStateException("Native core not loaded")) else runCatching {
            val o = JSONObject(nativeAgentSessionDelete(sessionId))
            if (!o.optBoolean("ok", true)) error(o.optString("error", "Delete failed"))
        }
    fun agentSessionSetMode(sessionId: String, mode: String): Result<AgentSession> =
        agentSessionResult { nativeAgentSessionSetMode(sessionId, mode) }
    fun agentSessionCompact(sessionId: String): Result<AgentSession> =
        agentSessionResult { nativeAgentSessionCompact(sessionId) }
    fun agentMessageDelete(sessionId: String, messageId: String): Result<AgentSession> =
        agentSessionResult { nativeAgentMessageDelete(sessionId, messageId) }
    fun agentMessageEdit(sessionId: String, messageId: String, newText: String): Result<AgentSession> =
        agentSessionResult { nativeAgentMessageEdit(sessionId, messageId, newText) }
    fun agentSnapshot(): AgentTurnSnapshot =
        if (!isLoaded) AgentTurnSnapshot() else runCatching { AgentParsers.parseTurnSnapshot(nativeAgentSnapshot()) }.getOrDefault(AgentTurnSnapshot())
    fun agentSend(sessionId: String, projectPath: String, text: String, attachments: List<String>, apiKey: String, fastProot: Boolean): Result<AgentTurnSnapshot> =
        agentSnapResult { nativeAgentSend(sessionId, projectPath, text, JSONArray(attachments).toString(), apiKey, fastProot) }
    fun agentStop() { if (isLoaded) runCatching { nativeAgentStop() } }
    fun agentAnswerPermission(decision: String): Result<AgentTurnSnapshot> =
        agentSnapResult { nativeAgentAnswerPermission(decision) }
    fun agentRespondPlan(sessionId: String, projectPath: String, approved: Boolean, feedback: String, apiKey: String, fastProot: Boolean): Result<AgentTurnSnapshot> =
        agentSnapResult { nativeAgentRespondPlan(sessionId, projectPath, approved, feedback, apiKey, fastProot) }
    fun agentChangesList(projectPath: String): List<AgentFileChange> =
        if (!isLoaded) emptyList() else runCatching { AgentParsers.parseChanges(nativeAgentChangesList(projectPath)) }.getOrDefault(emptyList())
    fun agentChangesAction(projectPath: String, changeId: String, action: String, hunkIndex: Int = -1): Result<List<AgentFileChange>> =
        if (!isLoaded) Result.failure(IllegalStateException("Native core not loaded")) else runCatching {
            val raw = nativeAgentChangesAction(projectPath, changeId, action, hunkIndex)
            if (raw.trimStart().startsWith("{")) error(JSONObject(raw).optString("error", "Review action failed"))
            AgentParsers.parseChanges(raw)
        }
    fun agentChangesActionAll(projectPath: String, action: String): Result<List<AgentFileChange>> =
        if (!isLoaded) Result.failure(IllegalStateException("Native core not loaded")) else runCatching {
            val raw = nativeAgentChangesActionAll(projectPath, action)
            if (raw.trimStart().startsWith("{")) error(JSONObject(raw).optString("error", "Review action failed"))
            AgentParsers.parseChanges(raw)
        }
    fun agentInstructionsGet(): String =
        if (!isLoaded) "" else runCatching { JSONObject(nativeAgentInstructionsGet()).optString("text") }.getOrDefault("")
    fun agentInstructionsSet(text: String): Result<Unit> =
        if (!isLoaded) Result.failure(IllegalStateException("Native core not loaded")) else runCatching {
            val o = JSONObject(nativeAgentInstructionsSet(text))
            if (!o.optBoolean("ok", true)) error(o.optString("error", "Save failed"))
        }
    fun agentMemoryList(): List<AgentMemoryEntry> =
        if (!isLoaded) emptyList() else runCatching { AgentParsers.parseMemoryList(nativeAgentMemoryList()) }.getOrDefault(emptyList())
    fun agentMemorySave(id: String, title: String, content: String): Result<AgentMemoryEntry> =
        if (!isLoaded) Result.failure(IllegalStateException("Native core not loaded")) else runCatching {
            val raw = nativeAgentMemorySave(id, title, content)
            val o = JSONObject(raw)
            if (o.has("ok") && !o.optBoolean("ok", true)) error(o.optString("error", "Save failed"))
            AgentMemoryEntry(o.getString("id"), o.optString("title"), o.optString("content"), o.optLong("updated_at_ms"))
        }
    fun agentMemoryDelete(id: String): Result<Unit> =
        if (!isLoaded) Result.failure(IllegalStateException("Native core not loaded")) else runCatching {
            val o = JSONObject(nativeAgentMemoryDelete(id))
            if (!o.optBoolean("ok", true)) error(o.optString("error", "Delete failed"))
        }
    fun agentSkillsList(projectPath: String): List<AgentSkillEntry> =
        if (!isLoaded) emptyList() else runCatching { AgentParsers.parseSkillsList(nativeAgentSkillsList(projectPath)) }.getOrDefault(emptyList())
    fun agentSkillSave(name: String, desc: String, content: String, projectPath: String): Result<AgentSkillEntry> =
        if (!isLoaded) Result.failure(IllegalStateException("Native core not loaded")) else runCatching {
            val raw = nativeAgentSkillSave(name, desc, content, projectPath)
            val o = JSONObject(raw)
            if (o.has("ok") && !o.optBoolean("ok", true)) error(o.optString("error", "Save failed"))
            AgentSkillEntry(o.getString("name"), o.optString("description"), o.optString("content"), o.optString("scope", "project"), o.optString("path"))
        }
    fun agentSkillDelete(name: String, scope: String, projectPath: String): Result<Unit> =
        if (!isLoaded) Result.failure(IllegalStateException("Native core not loaded")) else runCatching {
            val o = JSONObject(nativeAgentSkillDelete(name, scope, projectPath))
            if (!o.optBoolean("ok", true)) error(o.optString("error", "Delete failed"))
        }
    fun agentSkillPreviewZip(zipPath: String): SkillZipPreview =
        if (!isLoaded) SkillZipPreview(false, "", emptyList(), "", emptyList(), "Native core not loaded")
        else runCatching { AgentParsers.parseSkillZipPreview(nativeAgentSkillPreviewZip(zipPath)) }
            .getOrElse { SkillZipPreview(false, "", emptyList(), "", emptyList(), it.message) }
    fun agentSkillInstallZip(zipPath: String, projectPath: String): Result<AgentSkillEntry> =
        if (!isLoaded) Result.failure(IllegalStateException("Native core not loaded")) else runCatching {
            val raw = nativeAgentSkillInstallZip(zipPath, projectPath)
            val o = JSONObject(raw)
            if (o.has("ok") && !o.optBoolean("ok", true)) error(o.optString("error", "Install failed"))
            AgentSkillEntry(o.getString("name"), o.optString("description"), o.optString("content"), o.optString("scope", "project"), o.optString("path"))
        }

    private inline fun agentSessionResult(call: () -> String): Result<AgentSession> =
        if (!isLoaded) Result.failure(IllegalStateException("Native core not loaded")) else runCatching {
            val raw = call()
            val o = JSONObject(raw)
            if (o.has("ok") && !o.optBoolean("ok", true)) error(o.optString("error", "Session error"))
            AgentParsers.parseSession(raw)
        }
    private inline fun agentSnapResult(call: () -> String): Result<AgentTurnSnapshot> =
        if (!isLoaded) Result.failure(IllegalStateException("Native core not loaded")) else runCatching {
            val raw = call()
            val o = JSONObject(raw)
            if (o.has("ok") && !o.optBoolean("ok", true)) error(o.optString("error", "Agent error"))
            AgentParsers.parseTurnSnapshot(raw)
        }

    private external fun nativeAgentProviders(): String
    private external fun nativeAgentSettingsGet(): String
    private external fun nativeAgentSettingsSave(settingsJson: String): String
    private external fun nativeAgentPermissionRevoke(permId: String): String
    private external fun nativeAgentTestConnection(settingsJson: String, apiKey: String): String
    private external fun nativeAgentSessionsList(projectId: String, search: String): String
    private external fun nativeAgentSessionCreate(projectId: String, projectPath: String, mode: String): String
    private external fun nativeAgentSessionLoad(sessionId: String): String
    private external fun nativeAgentSessionRename(sessionId: String, title: String): String
    private external fun nativeAgentSessionTogglePin(sessionId: String): String
    private external fun nativeAgentSessionDelete(sessionId: String): String
    private external fun nativeAgentSessionSetMode(sessionId: String, mode: String): String
    private external fun nativeAgentSessionCompact(sessionId: String): String
    private external fun nativeAgentMessageDelete(sessionId: String, messageId: String): String
    private external fun nativeAgentMessageEdit(sessionId: String, messageId: String, newText: String): String
    private external fun nativeAgentSnapshot(): String
    private external fun nativeAgentSend(sessionId: String, projectPath: String, text: String, attachmentsJson: String, apiKey: String, fastProot: Boolean): String
    private external fun nativeAgentStop()
    private external fun nativeAgentAnswerPermission(decision: String): String
    private external fun nativeAgentRespondPlan(sessionId: String, projectPath: String, approved: Boolean, feedback: String, apiKey: String, fastProot: Boolean): String
    private external fun nativeAgentChangesList(projectPath: String): String
    private external fun nativeAgentChangesAction(projectPath: String, changeId: String, action: String, hunkIndex: Int): String
    private external fun nativeAgentChangesActionAll(projectPath: String, action: String): String
    private external fun nativeAgentInstructionsGet(): String
    private external fun nativeAgentInstructionsSet(text: String): String
    private external fun nativeAgentMemoryList(): String
    private external fun nativeAgentMemorySave(id: String, title: String, content: String): String
    private external fun nativeAgentMemoryDelete(id: String): String
    private external fun nativeAgentSkillsList(projectPath: String): String
    private external fun nativeAgentSkillSave(name: String, desc: String, content: String, projectPath: String): String
    private external fun nativeAgentSkillDelete(name: String, scope: String, projectPath: String): String
    private external fun nativeAgentSkillPreviewZip(zipPath: String): String
    private external fun nativeAgentSkillInstallZip(zipPath: String, projectPath: String): String
}
