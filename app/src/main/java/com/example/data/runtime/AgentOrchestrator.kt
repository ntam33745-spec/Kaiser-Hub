package com.example.data.runtime

import com.example.data.local.DshDao
import com.example.data.local.MessageEntity
import com.example.data.local.SessionEntity
import com.example.data.local.SkillEntity
import com.example.data.local.SubagentEntity
import com.example.data.local.ProjectQuotaRegistry
import com.example.data.model.GeminiProjectEntry
import com.example.data.model.HarnessConfig
import com.example.data.model.StreamingStatus
import com.example.data.model.ToolCallTrace
import com.example.data.model.ToolTraceStatus
import com.example.data.remote.FirebaseGeminiClient
import com.example.data.remote.FirebaseTurnResult
import com.example.data.remote.GeminiErrorMapper
import com.example.data.remote.GeminiProjectHttpException
import com.example.data.remote.GeminiQuotaRestClient
import org.json.JSONObject

data class AgentRunResult(
    val content: String,
    val reasoningContent: String,
    val traces: List<ToolCallTrace>,
    val modelUsed: String,
    val totalLatencyMs: Long,
)

class AgentOrchestrator(
    private val dao: DshDao,
    private val firebaseGeminiClient: FirebaseGeminiClient,
    private val restClient: GeminiQuotaRestClient,
    private val projectRegistry: ProjectQuotaRegistry,
    private val toolRegistry: RuntimeToolRegistry,
    private val systemPromptProvider: suspend () -> String = { "" },
) {
    /**
     * Handles instant zero-API-key slash commands right on device.
     * Returns null if input is a normal Gemini agent prompt.
     */
    suspend fun tryHandleSlashCommand(input: String): Pair<String, ToolCallTrace>? {
        val trimmed = input.trim()
        if (!trimmed.startsWith("/")) return null
        val cmd = trimmed.substringBefore(" ").lowercase()
        val arg = trimmed.substringAfter(" ", "").trim()

        val startNs = System.nanoTime()
        return when (cmd) {
            "/help" -> {
                val out = """
                    **Lệnh cục bộ chạy trực tiếp trên thiết bị:**
                    - `/skills` — Liệt kê toàn bộ Runtime Skills
                    - `/files` — Xem file trong `dsh_workspace/`
                    - `/mem [từ khóa]` — Tìm bộ nhớ cục bộ
                    - `/calc <biểu thức>` — Tính toán an toàn (vd: `/calc sqrt(144)*5`)
                    - `/fetch <url>` — Gọi HTTP GET thật tới URL/API
                    - `/install <github-url>` — Cài động Skill từ repo GitHub
                    - `/json <chuỗi>` — Kiểm tra & format JSON
                    - `/time` — Xem ngày giờ & múi giờ
                    - `/device` — Xem thông số runtime Android
                """.trimIndent()
                val trace = ToolCallTrace("local_help", "help", "{}", "OK", ToolTraceStatus.SUCCESS, 1L)
                out to trace
            }
            "/skills" -> runLocalSlash("skill_list", "{}", "Danh sách Runtime Skills cục bộ:", startNs)
            "/files" -> runLocalSlash("workspace_list_files", "{}", "File trong sandbox `dsh_workspace/`:", startNs)
            "/time" -> runLocalSlash("datetime_now", "{}", "Thời gian thiết bị hiện tại:", startNs)
            "/device" -> runLocalSlash("device_info", "{}", "Thông số môi trường Kaiser On-Device:", startNs)
            "/mem" -> {
                val args = JSONObject().put("query", arg).toString()
                runLocalSlash("memory_search", args, "Kết quả tìm kiếm Memory:", startNs)
            }
            "/calc" -> {
                val args = JSONObject().put("expression", arg).toString()
                runLocalSlash("calculator_eval", args, "Kết quả tính toán:", startNs)
            }
            "/fetch" -> {
                val args = JSONObject().put("url", arg).toString()
                runLocalSlash("http_fetch", args, "Phản hồi HTTP GET:", startNs)
            }
            "/json" -> {
                val args = JSONObject().put("json", arg).toString()
                runLocalSlash("json_format", args, "Kết quả kiểm tra JSON:", startNs)
            }
            "/install" -> {
                val args = JSONObject().put("repo_url", arg).toString()
                runLocalSlash("github_install_skill", args, "Kết quả cài Skill động từ GitHub:", startNs)
            }
            else -> null
        }
    }

    private suspend fun runLocalSlash(
        toolName: String,
        argsJson: String,
        title: String,
        startNs: Long,
    ): Pair<String, ToolCallTrace> {
        val res = toolRegistry.execute(toolName, argsJson)
        val elapsed = (System.nanoTime() - startNs) / 1_000_000L
        val output = res.getOrElse { "Error: ${it.localizedMessage}" }
        val status = if (res.isSuccess) ToolTraceStatus.SUCCESS else ToolTraceStatus.ERROR
        val trace = ToolCallTrace(
            id = "slash_${System.currentTimeMillis()}",
            name = toolName,
            argumentsJson = argsJson,
            output = output,
            status = status,
            durationMs = elapsed,
        )
        val message = "$title\n```json\n$output\n```"
        return message to trace
    }

    private val simpleGreetingRegex = Regex(
        "^(hi|hello|hey|yo|alo|chào|xin chào|chao|xin chao|good morning|good afternoon|good evening|cảm ơn|cam on|thanks|thank you|ok|okay|oke|ừ|ư|vâng|dạ|tạm biệt|bye|goodbye)[\\s!?.…,:;~]*$",
        RegexOption.IGNORE_CASE,
    )

    /**
     * Unified auto-runtime router: no specialized mode switching required.
     * Every non-greeting prompt exposes the full local runtime tools, skills, and subagent delegation
     * so the model itself decides whether to call tools or answer directly.
     */
    fun shouldUseRuntime(
        userPrompt: String,
        pinnedSkillSlugs: Set<String>,
        enableToolsSetting: Boolean,
    ): Boolean {
        if (!enableToolsSetting) return false
        val trimmed = userPrompt.trim()
        if (trimmed.isEmpty()) return false
        if (pinnedSkillSlugs.isNotEmpty()) return true
        return !simpleGreetingRegex.matches(trimmed)
    }

    suspend fun runAgentTurn(
        config: HarnessConfig,
        session: SessionEntity,
        history: List<MessageEntity>,
        userPrompt: String,
        subagent: SubagentEntity,
        allSkills: List<SkillEntity>,
        pinnedSkillSlugs: Set<String>,
        onStatus: (StreamingStatus) -> Unit,
    ): AgentRunResult {
        val startAllNs = System.nanoTime()
        val useRuntime = shouldUseRuntime(userPrompt, pinnedSkillSlugs, config.enableTools)
        val pinnedMemories = if (useRuntime) dao.getPinnedMemories(limit = 6) else emptyList()
        val customSystemPrompt = systemPromptProvider().trim()

        val systemPrompt = if (useRuntime) {
            buildSystemPrompt(
                customOperatorPrompt = customSystemPrompt,
                subagent = subagent,
                allSkills = allSkills,
                pinnedSkillSlugs = pinnedSkillSlugs,
                pinnedMemoryText = if (pinnedMemories.isEmpty()) {
                    ""
                } else {
                    pinnedMemories.joinToString("\n") { "- [${it.tags}] ${it.title}: ${it.content}" }
                },
            )
        } else {
            buildString {
                if (customSystemPrompt.isNotBlank()) {
                    appendLine(customSystemPrompt)
                    appendLine()
                }
                append("Respond naturally and concisely in the user's language (Vietnamese when addressed in Vietnamese).")
            }
        }

        val toolsJson = if (useRuntime) toolRegistry.toOpenAiToolsJson() else null
        val maxSteps = if (useRuntime) config.maxToolSteps.coerceIn(1, 12) else 1

        val activeProject = projectRegistry.getActiveProject()
        if (!activeProject.enabled) {
            throw IllegalStateException(
                "Active project \"${activeProject.label}\" is disabled. Open Quota Dashboard to enable it or switch manually."
            )
        }

        val fbResult: FirebaseTurnResult = if (activeProject.isBuiltIn) {
            try {
                firebaseGeminiClient.runChatTurn(
                    config = config,
                    systemPrompt = systemPrompt,
                    history = history,
                    userPrompt = userPrompt,
                    openAiToolsJson = toolsJson,
                    maxSteps = maxSteps,
                    onStatus = onStatus,
                    onUsageTokens = { tokens ->
                        projectRegistry.recordSuccess(
                            projectId = activeProject.id,
                            totalTokens = tokens,
                            headerRateLimitInfo = "Firebase AI Logic (App Check) — quota headers not exposed; tracking local usage.",
                        )
                    },
                    executeTool = { name, argsJson ->
                        toolRegistry.execute(
                            toolName = name,
                            argumentsJson = argsJson,
                            subagentRunner = { subId, task ->
                                runSubagentTask(config, activeProject, subId, task)
                            },
                        )
                    },
                )
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                val mapped = GeminiErrorMapper.mapThrowable(e)
                projectRegistry.recordError(activeProject.id, mapped)
                throw GeminiProjectHttpException(activeProject.id, mapped)
            }
        } else {
            val apiKey = projectRegistry.getDecryptedApiKey(activeProject.id)
                ?: throw IllegalStateException(
                    "Stored API key missing for \"${activeProject.label}\". Edit this project in Quota Dashboard or switch manually."
                )
            restClient.runChatTurn(
                projectId = activeProject.id,
                apiKey = apiKey,
                config = config,
                systemPrompt = systemPrompt,
                history = history,
                userPrompt = userPrompt,
                openAiToolsJson = toolsJson,
                maxSteps = maxSteps,
                onStatus = onStatus,
                onSuccessUsage = { tokens, headerSummary ->
                    projectRegistry.recordSuccess(activeProject.id, tokens, headerSummary)
                },
                onError = { mapped, headerSummary ->
                    projectRegistry.recordError(activeProject.id, mapped, headerSummary)
                },
                executeTool = { name, argsJson ->
                    toolRegistry.execute(
                        toolName = name,
                        argumentsJson = argsJson,
                        subagentRunner = { subId, task ->
                            runSubagentTask(config, activeProject, subId, task)
                        },
                    )
                },
            )
        }
        val totalMs = (System.nanoTime() - startAllNs) / 1_000_000L
        val modeTag = if (useRuntime) "runtime" else "direct"
        return AgentRunResult(
            content = fbResult.content,
            reasoningContent = "",
            traces = fbResult.traces,
            modelUsed = "${fbResult.modelUsed} ($modeTag · ${activeProject.label})",
            totalLatencyMs = totalMs,
        )
    }

    private suspend fun runSubagentTask(
        config: HarnessConfig,
        activeProject: GeminiProjectEntry,
        subagentId: String,
        task: String,
    ): String {
        val sub = dao.getSubagentById(subagentId)
            ?: dao.getSubagentById("researcher")
        val sysPrompt = normalizeLegacyBranding(
            sub?.systemPrompt ?: "You are a focused specialist subagent inside Amen. Answer concisely."
        )
        return if (activeProject.isBuiltIn) {
            firebaseGeminiClient.runSubagentTask(
                config = config,
                systemPrompt = sysPrompt,
                task = task,
            )
        } else {
            val apiKey = projectRegistry.getDecryptedApiKey(activeProject.id)
                ?: throw IllegalStateException("Stored API key missing for \"${activeProject.label}\".")
            restClient.runSubagentTask(
                projectId = activeProject.id,
                apiKey = apiKey,
                config = config,
                systemPrompt = sysPrompt,
                task = task,
                onSuccessUsage = { tokens, headerSummary ->
                    projectRegistry.recordSuccess(activeProject.id, tokens, headerSummary)
                },
                onError = { mapped, headerSummary ->
                    projectRegistry.recordError(activeProject.id, mapped, headerSummary)
                },
            )
        }
    }

    private fun buildSystemPrompt(
        customOperatorPrompt: String,
        subagent: SubagentEntity,
        allSkills: List<SkillEntity>,
        pinnedSkillSlugs: Set<String>,
        pinnedMemoryText: String,
    ): String {
        val enabledSkills = allSkills.filter { it.isEnabled }
        val activeSkills = enabledSkills.filter { it.slug in pinnedSkillSlugs }
        val lazySkillIndex = enabledSkills.joinToString("\n") {
            "- `${it.slug}` (${it.category}): ${it.description}"
        }

        return buildString {
            if (customOperatorPrompt.isNotBlank()) {
                appendLine("## Operator System Prompt")
                appendLine(customOperatorPrompt.trim())
                appendLine()
            }
            appendLine(normalizeLegacyBranding(subagent.systemPrompt.trim()))
            appendLine()
            appendLine("Runtime Environment: Amen Android (Gemini + 21 local runtime tools including dynamic GitHub Skill install, Skills, Memory, Subagents, and real GitHub Actions workflow export for APK/NDK .so/Python/FFmpeg builds).")
            if (activeSkills.isNotEmpty()) {
                appendLine()
                appendLine("## Active Pinned Runtime Skills")
                activeSkills.forEach { sk ->
                    appendLine("### ${sk.name} (`${sk.slug}`)")
                    appendLine(sk.systemPrompt.trim())
                    appendLine()
                }
            }
            if (lazySkillIndex.isNotBlank()) {
                appendLine()
                appendLine("## Available Runtime Skills (lazy-load via `skill_load`)")
                appendLine(lazySkillIndex)
            }
            if (pinnedMemoryText.isNotBlank()) {
                appendLine()
                appendLine("## Pinned Cross-Session Memory")
                appendLine(pinnedMemoryText)
            }
        }.trim()
    }

    private fun normalizeLegacyBranding(text: String): String = text
        .replace("Deepsheek Hanlless (DSH-Mobile)", "Amen")
        .replace("Deepsheek Hanlless", "Amen")
        .replace("inspired by deepseek-harness", "powered by Gemini and modular Runtime Tools")
}
