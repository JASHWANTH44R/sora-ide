package com.sora.ide

import org.json.JSONArray
import org.json.JSONObject

data class AgentModelSpec(
    val id: String,
    val label: String,
    val contextWindow: Int,
    val supportsImages: Boolean,
    val supportsReasoning: Boolean,
)

data class AgentProviderSpec(
    val id: String,
    val name: String,
    val protocol: String,
    val defaultBaseUrl: String,
    val requiresKey: Boolean,
    val models: List<AgentModelSpec>,
)

data class SavedPermission(
    val id: String,
    val action: String,
    val pattern: String,
    val createdAtMs: Long,
)

data class AgentSettings(
    val providerId: String = "anthropic",
    val protocol: String = "anthropic",
    val baseUrl: String = "https://api.anthropic.com",
    val modelId: String = "claude-sonnet-4-20250514",
    val contextWindow: Int = 200_000,
    val maxTokens: Int = 8_192,
    val reasoningLevel: String = "auto",
    val autoCompactPct: Int = 80,
    val inputPricePerM: Double? = null,
    val outputPricePerM: Double? = null,
    val runCommandsWithoutAsking: Boolean = false,
    val deleteWithoutAsking: Boolean = false,
    val savedPermissions: List<SavedPermission> = emptyList(),
) {
    fun toJson(): String = JSONObject().apply {
        put("provider_id", providerId)
        put("protocol", protocol)
        put("base_url", baseUrl)
        put("model_id", modelId)
        put("context_window", contextWindow)
        put("max_tokens", maxTokens)
        put("reasoning_level", reasoningLevel)
        put("auto_compact_pct", autoCompactPct)
        put("input_price_per_m", inputPricePerM ?: JSONObject.NULL)
        put("output_price_per_m", outputPricePerM ?: JSONObject.NULL)
        put("run_commands_without_asking", runCommandsWithoutAsking)
        put("delete_without_asking", deleteWithoutAsking)
        val perms = JSONArray()
        savedPermissions.forEach { p ->
            perms.put(JSONObject().apply {
                put("id", p.id)
                put("action", p.action)
                put("pattern", p.pattern)
                put("created_at_ms", p.createdAtMs)
            })
        }
        put("saved_permissions", perms)
    }.toString()
}

data class ConnectionTestResult(
    val ok: Boolean,
    val message: String,
    val latencyMs: Long,
    val models: List<AgentModelSpec>,
)

data class AgentMemoryEntry(val id: String, val title: String, val content: String, val updatedAtMs: Long)
data class AgentSkillEntry(val name: String, val description: String, val content: String, val scope: String, val path: String)
data class SkillZipPreview(
    val ok: Boolean,
    val skillName: String,
    val files: List<String>,
    val skillMdPreview: String,
    val warnings: List<String>,
    val error: String? = null,
)

data class AgentTodo(val id: String, val content: String, val status: String)
data class AgentToolStep(
    val id: String,
    val toolName: String,
    val argsJson: String,
    val status: String,
    val output: String,
    val durationMs: Long,
)
data class AgentVisual(
    val id: String,
    val kind: String,
    val title: String,
    val payloadJson: String,
    val createdAtMs: Long,
)
data class PendingPermission(
    val id: String,
    val action: String,
    val summary: String,
    val detail: String,
    val rulePattern: String,
)
data class PendingPlan(
    val id: String,
    val title: String,
    val markdown: String,
    val steps: List<String>,
    val status: String,
)
data class PendingQuestion(val id: String, val question: String, val options: List<String>)
data class ChatAttachmentRef(val name: String, val path: String, val kind: String, val sizeBytes: Long)
data class AgentChatMessage(
    val id: String,
    val role: String,
    val text: String,
    val reasoning: String,
    val toolSteps: List<AgentToolStep>,
    val attachments: List<ChatAttachmentRef>,
    val timestampMs: Long,
)
data class AgentSessionSummary(
    val id: String,
    val projectId: String,
    val title: String,
    val pinned: Boolean,
    val mode: String,
    val messageCount: Int,
    val updatedAtMs: Long,
)
data class AgentSession(
    val id: String = "",
    val projectId: String = "",
    val projectPath: String = "",
    val title: String = "New chat",
    val pinned: Boolean = false,
    val mode: String = "build",
    val createdAtMs: Long = 0L,
    val updatedAtMs: Long = 0L,
    val messages: List<AgentChatMessage> = emptyList(),
    val todos: List<AgentTodo> = emptyList(),
    val visuals: List<AgentVisual> = emptyList(),
    val inputTokens: Int = 0,
    val outputTokens: Int = 0,
    val estimatedCostUsd: Double = 0.0,
    val pendingPermission: PendingPermission? = null,
    val pendingPlan: PendingPlan? = null,
    val pendingQuestion: PendingQuestion? = null,
)
data class AgentTurnSnapshot(
    val busy: Boolean = false,
    val sessionId: String = "",
    val streamingText: String = "",
    val streamingReasoning: String = "",
    val activeTool: String? = null,
    val waitingPermission: PendingPermission? = null,
    val error: String? = null,
    val statusLine: String = "",
    val updatedAtMs: Long = 0L,
)
data class AgentDiffHunk(
    val index: Int,
    val header: String,
    val oldStart: Int,
    val oldCount: Int,
    val newStart: Int,
    val newCount: Int,
    val lines: List<String>,
    val status: String,
)
data class AgentFileChange(
    val id: String,
    val relPath: String,
    val oldRelPath: String? = null,
    val op: String,
    val beforeExists: Boolean,
    val afterExists: Boolean,
    val diff: String,
    val hunks: List<AgentDiffHunk>,
    val status: String,
    val timestampMs: Long,
)

internal object AgentParsers {
    private fun optNullableStr(o: JSONObject, key: String): String? =
        if (!o.has(key) || o.isNull(key)) null else o.optString(key).takeIf { it.isNotEmpty() && it != "null" }

    fun parseModel(o: JSONObject) = AgentModelSpec(
        id = o.getString("id"),
        label = o.optString("label", o.getString("id")),
        contextWindow = o.optInt("context_window", 128_000),
        supportsImages = o.optBoolean("supports_images"),
        supportsReasoning = o.optBoolean("supports_reasoning"),
    )

    fun parseProviders(raw: String): List<AgentProviderSpec> {
        val arr = JSONArray(raw)
        return List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            val mArr = o.optJSONArray("models") ?: JSONArray()
            AgentProviderSpec(
                id = o.getString("id"),
                name = o.getString("name"),
                protocol = o.optString("protocol", "openai"),
                defaultBaseUrl = o.optString("default_base_url"),
                requiresKey = o.optBoolean("requires_key", true),
                models = List(mArr.length()) { parseModel(mArr.getJSONObject(it)) },
            )
        }
    }

    fun parseSettings(raw: String): AgentSettings {
        val o = JSONObject(raw)
        val pArr = o.optJSONArray("saved_permissions") ?: JSONArray()
        return AgentSettings(
            providerId = o.optString("provider_id", "anthropic"),
            protocol = o.optString("protocol", "anthropic"),
            baseUrl = o.optString("base_url", "https://api.anthropic.com"),
            modelId = o.optString("model_id", "claude-sonnet-4-20250514"),
            contextWindow = o.optInt("context_window", 200_000),
            maxTokens = o.optInt("max_tokens", 8_192),
            reasoningLevel = o.optString("reasoning_level", "auto"),
            autoCompactPct = o.optInt("auto_compact_pct", 80),
            inputPricePerM = if (o.isNull("input_price_per_m") || !o.has("input_price_per_m")) null else o.optDouble("input_price_per_m"),
            outputPricePerM = if (o.isNull("output_price_per_m") || !o.has("output_price_per_m")) null else o.optDouble("output_price_per_m"),
            runCommandsWithoutAsking = o.optBoolean("run_commands_without_asking", false),
            deleteWithoutAsking = o.optBoolean("delete_without_asking", false),
            savedPermissions = List(pArr.length()) { i ->
                pArr.getJSONObject(i).let {
                    SavedPermission(it.getString("id"), it.getString("action"), it.optString("pattern", "*"), it.optLong("created_at_ms"))
                }
            },
        )
    }

    fun parseConnectionTest(raw: String): ConnectionTestResult {
        val o = JSONObject(raw)
        val mArr = o.optJSONArray("models") ?: JSONArray()
        return ConnectionTestResult(
            ok = o.optBoolean("ok"),
            message = o.optString("message"),
            latencyMs = o.optLong("latency_ms"),
            models = List(mArr.length()) { parseModel(mArr.getJSONObject(it)) },
        )
    }

    fun parseTurnSnapshot(raw: String): AgentTurnSnapshot {
        val o = JSONObject(raw)
        val perm = o.optJSONObject("waiting_permission")?.let {
            PendingPermission(it.getString("id"), it.getString("action"), it.optString("summary"), it.optString("detail"), it.optString("rule_pattern", "*"))
        }
        return AgentTurnSnapshot(
            busy = o.optBoolean("busy"),
            sessionId = o.optString("session_id"),
            streamingText = o.optString("streaming_text"),
            streamingReasoning = o.optString("streaming_reasoning"),
            activeTool = optNullableStr(o, "active_tool"),
            waitingPermission = perm,
            error = optNullableStr(o, "error"),
            statusLine = o.optString("status_line"),
            updatedAtMs = o.optLong("updated_at_ms"),
        )
    }

    fun parseSessionSummaries(raw: String): List<AgentSessionSummary> {
        val arr = JSONArray(raw)
        return List(arr.length()) { i ->
            arr.getJSONObject(i).let {
                AgentSessionSummary(
                    id = it.getString("id"),
                    projectId = it.getString("project_id"),
                    title = it.optString("title", "New chat"),
                    pinned = it.optBoolean("pinned"),
                    mode = it.optString("mode", "build"),
                    messageCount = it.optInt("message_count"),
                    updatedAtMs = it.optLong("updated_at_ms"),
                )
            }
        }
    }

    fun parseSession(raw: String): AgentSession {
        val o = JSONObject(raw)
        val mArr = o.optJSONArray("messages") ?: JSONArray()
        val tArr = o.optJSONArray("todos") ?: JSONArray()
        val vArr = o.optJSONArray("visuals") ?: JSONArray()
        return AgentSession(
            id = o.getString("id"),
            projectId = o.optString("project_id"),
            projectPath = o.optString("project_path"),
            title = o.optString("title", "New chat"),
            pinned = o.optBoolean("pinned"),
            mode = o.optString("mode", "build"),
            createdAtMs = o.optLong("created_at_ms"),
            updatedAtMs = o.optLong("updated_at_ms"),
            messages = List(mArr.length()) { i ->
                val m = mArr.getJSONObject(i)
                val tsArr = m.optJSONArray("tool_steps") ?: JSONArray()
                val attArr = m.optJSONArray("attachments") ?: JSONArray()
                AgentChatMessage(
                    id = m.getString("id"),
                    role = m.optString("role", "assistant"),
                    text = m.optString("text"),
                    reasoning = m.optString("reasoning"),
                    toolSteps = List(tsArr.length()) { j ->
                        tsArr.getJSONObject(j).let {
                            AgentToolStep(it.getString("id"), it.getString("tool_name"), it.optString("args_json"), it.optString("status"), it.optString("output"), it.optLong("duration_ms"))
                        }
                    },
                    attachments = List(attArr.length()) { j ->
                        attArr.getJSONObject(j).let {
                            ChatAttachmentRef(it.getString("name"), it.optString("path"), it.optString("kind"), it.optLong("size_bytes"))
                        }
                    },
                    timestampMs = m.optLong("timestamp_ms"),
                )
            },
            todos = List(tArr.length()) { i ->
                tArr.getJSONObject(i).let { AgentTodo(it.getString("id"), it.optString("content"), it.optString("status", "pending")) }
            },
            visuals = List(vArr.length()) { i ->
                vArr.getJSONObject(i).let { AgentVisual(it.getString("id"), it.optString("kind"), it.optString("title"), it.optString("payload_json", "{}"), it.optLong("created_at_ms")) }
            },
            inputTokens = o.optInt("input_tokens"),
            outputTokens = o.optInt("output_tokens"),
            estimatedCostUsd = o.optDouble("estimated_cost_usd", 0.0),
            pendingPermission = o.optJSONObject("pending_permission")?.let {
                PendingPermission(it.getString("id"), it.getString("action"), it.optString("summary"), it.optString("detail"), it.optString("rule_pattern", "*"))
            },
            pendingPlan = o.optJSONObject("pending_plan")?.let {
                val sArr = it.optJSONArray("steps") ?: JSONArray()
                PendingPlan(it.getString("id"), it.optString("title"), it.optString("markdown"), List(sArr.length()) { idx -> sArr.getString(idx) }, it.optString("status", "pending"))
            },
            pendingQuestion = o.optJSONObject("pending_question")?.let {
                val oArr = it.optJSONArray("options") ?: JSONArray()
                PendingQuestion(it.getString("id"), it.optString("question"), List(oArr.length()) { idx -> oArr.getString(idx) })
            },
        )
    }

    fun parseChanges(raw: String): List<AgentFileChange> {
        val arr = JSONArray(raw)
        return List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            val hArr = o.optJSONArray("hunks") ?: JSONArray()
            AgentFileChange(
                id = o.getString("id"),
                relPath = o.getString("rel_path"),
                oldRelPath = optNullableStr(o, "old_rel_path"),
                op = o.optString("op", "edit"),
                beforeExists = o.optBoolean("before_exists"),
                afterExists = o.optBoolean("after_exists"),
                diff = o.optString("diff"),
                hunks = List(hArr.length()) { j ->
                    val h = hArr.getJSONObject(j)
                    val lArr = h.optJSONArray("lines") ?: JSONArray()
                    AgentDiffHunk(
                        index = h.optInt("index", j),
                        header = h.optString("header"),
                        oldStart = h.optInt("old_start"),
                        oldCount = h.optInt("old_count"),
                        newStart = h.optInt("new_start"),
                        newCount = h.optInt("new_count"),
                        lines = List(lArr.length()) { lArr.getString(it) },
                        status = h.optString("status", "pending"),
                    )
                },
                status = o.optString("status", "pending"),
                timestampMs = o.optLong("timestamp_ms"),
            )
        }
    }

    fun parseMemoryList(raw: String): List<AgentMemoryEntry> {
        val arr = JSONArray(raw)
        return List(arr.length()) { i ->
            arr.getJSONObject(i).let { AgentMemoryEntry(it.getString("id"), it.optString("title"), it.optString("content"), it.optLong("updated_at_ms")) }
        }
    }

    fun parseSkillsList(raw: String): List<AgentSkillEntry> {
        val arr = JSONArray(raw)
        return List(arr.length()) { i ->
            arr.getJSONObject(i).let { AgentSkillEntry(it.getString("name"), it.optString("description"), it.optString("content"), it.optString("scope", "global"), it.optString("path")) }
        }
    }

    fun parseSkillZipPreview(raw: String): SkillZipPreview {
        val o = JSONObject(raw)
        val fArr = o.optJSONArray("files") ?: JSONArray()
        val wArr = o.optJSONArray("warnings") ?: JSONArray()
        return SkillZipPreview(
            ok = o.optBoolean("ok"),
            skillName = o.optString("skill_name"),
            files = List(fArr.length()) { fArr.getString(it) },
            skillMdPreview = o.optString("skill_md_preview"),
            warnings = List(wArr.length()) { wArr.getString(it) },
            error = optNullableStr(o, "error"),
        )
    }
}
