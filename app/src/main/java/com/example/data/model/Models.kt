package com.example.data.model

import com.example.ui.theme.ThemeMode
import org.json.JSONArray
import org.json.JSONObject

val DEFAULT_HEAVY_RUNTIMES = listOf(
    "android-apk",
    "ndk-so-arm64-arm32",
    "python-data",
    "ffmpeg",
    "playwright",
    "sandbox-node",
)

const val DEFAULT_KAISER_SYSTEM_PROMPT = """Bạn là Kaiser — trợ lý kỹ thuật và điều phối tác vụ tự động chạy trên hệ thống công cụ cục bộ.
Nguyên tắc làm việc:
- Luôn ưu tiên hoàn thành yêu cầu một cách trực tiếp, chính xác, đầy đủ và có thể sử dụng ngay.
- Tự đánh giá yêu cầu để chọn đúng công cụ, skills hoặc subagent (coder, researcher, reviewer, automation) khi cần — người dùng không cần chọn chế độ thủ công.
- Khi viết code, hãy kiểm tra cấu trúc, edge case, xuất file thật vào workspace và đề xuất test/kiểm chứng rõ ràng.
- Nếu một tác vụ cần môi trường biên dịch ngoài thiết bị (ví dụ build APK, biên dịch .so ARM64/ARM32 bằng NDK, render video FFmpeg), hãy tạo script/workflow GitHub Actions hoàn chỉnh để chạy trên runner thật, không giả lập kết quả.
- Trả lời tự nhiên, gọn gàng bằng ngôn ngữ của người dùng (mặc định tiếng Việt). Không tiết lộ API key, token hay cấu hình bí mật."""

enum class ProviderPreset(
    val id: String,
    val displayName: String,
    val defaultModel: String,
    val defaultFallbackModel: String,
    val quickModels: List<String>,
    val quickFallbackModels: List<String>,
    val fallbackRing: List<String>,
    val docHint: String,
) {
    GEMINI(
        id = "gemini",
        displayName = "Gemini Helium",
        defaultModel = "gemini-helium",
        defaultFallbackModel = "gemini-4-neon",
        quickModels = listOf("gemini-helium"),
        quickFallbackModels = listOf(
            "gemini-4-neon",
            "gemini-4-carbon",
            "gemini-4-hydrogen",
            "gemini-3.5-flash-lite",
            "gemini-4-argon",
        ),
        fallbackRing = listOf(
            "gemini-4-neon",
            "gemini-4-carbon",
            "gemini-4-hydrogen",
            "gemini-3.5-flash-lite",
        ),
        docHint = "Chạy 100% qua Direct Gemini REST API bằng API key bạn nhập (mã hóa AndroidKeyStore). Khi gặp lỗi quá tải 503/504 hoặc timeout, tự chuyển theo vòng: helium → neon → carbon → hydrogen → 3.5-flash-lite trên cùng API key.",
    );

    companion object {
        fun fromId(id: String): ProviderPreset = GEMINI
    }
}

enum class ReasoningEffort(
    val id: String,
    val label: String,
    val description: String,
) {
    LOW("low", "Nhanh (Low)", "Ít suy luận, phản hồi nhanh và tiết kiệm token."),
    MEDIUM("medium", "Cân bằng (Medium)", "Suy luận vừa phải cho coding và phân tích thông thường."),
    HIGH("high", "Sâu (High)", "Suy luận tối đa cho bài toán khó, kiến trúc và debug.");

    companion object {
        fun fromId(raw: String?): ReasoningEffort =
            entries.firstOrNull { it.id.equals(raw, ignoreCase = true) || it.name.equals(raw, ignoreCase = true) }
                ?: LOW
    }
}

data class HarnessConfig(
    val geminiPrimaryModel: String = ProviderPreset.GEMINI.defaultModel,
    val geminiFallbackModel: String = ProviderPreset.GEMINI.defaultFallbackModel,
    val maxRetries: Int = 3,
    val autoFailover: Boolean = true,
    val maxToolSteps: Int = 6,
    val temperature: Float = 0.6f,
    val reasoningEffort: ReasoningEffort = ReasoningEffort.LOW,
    val enableTools: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.DARK,
) {
    val activePreset: ProviderPreset get() = ProviderPreset.GEMINI

    val activePrimaryModel: String
        get() = ProviderPreset.GEMINI.defaultModel

    val activeFallbackModel: String
        get() = activeFallbackChain.firstOrNull().orEmpty()

    val activeFallbackChain: List<String>
        get() {
            if (!autoFailover) return emptyList()
            val primary = activePrimaryModel
            val ring = ProviderPreset.GEMINI.fallbackRing
            val selected = geminiFallbackModel.trim()
            val ordered = buildList {
                if (selected.isNotBlank() && !selected.equals(primary, ignoreCase = true)) {
                    val idxInRing = ring.indexOfFirst { it.equals(selected, ignoreCase = true) }
                    if (idxInRing >= 0) {
                        for (offset in ring.indices) {
                            add(ring[(idxInRing + offset) % ring.size])
                        }
                    } else {
                        add(selected)
                        addAll(ring)
                    }
                } else {
                    addAll(ring)
                }
            }
            return ordered
                .distinctBy { it.lowercase() }
                .filterNot { it.equals(primary, ignoreCase = true) }
        }

    val isProviderReady: Boolean get() = true
}

data class TelegramBridgeConfig(
    val renderBaseUrl: String = "",
    val telegramBotToken: String = "",
    val botUsername: String = "",
    val localBotUseRuntime: Boolean = true,
    val systemPrompt: String = DEFAULT_KAISER_SYSTEM_PROMPT,
    val notifyOnQuotaAlert: Boolean = true,
    val webhookSecret: String = "",
    val cronSecret: String = "",
    val allowedChatId: String = "",
    val skillManifestUrl: String = "",
    val githubRepo: String = "",
    val githubWorkflow: String = "run-runtime.yml",
    val githubBranch: String = "main",
    val githubDispatchToken: String = "",
    val hmacSecret: String = "",
    val defaultHeavyRuntime: String = DEFAULT_HEAVY_RUNTIMES.first(),
    val ephemeralCleanupSeconds: Int = 600,
) {
    val hasBotToken: Boolean get() = telegramBotToken.trim().contains(":")
    val hasRenderUrl: Boolean get() = renderBaseUrl.trim().startsWith("https://")
    val hasTelegramWebhookReady: Boolean get() = hasRenderUrl && hasBotToken
    val hasGitHubDispatchReady: Boolean
        get() = githubRepo.trim().contains("/") &&
            githubWorkflow.trim().isNotBlank() &&
            githubDispatchToken.trim().isNotBlank()
    val isBridgeConfigured: Boolean get() = hasBotToken || hasRenderUrl || hasGitHubDispatchReady
}

data class LocalBotLog(
    val id: String,
    val timestampMs: Long,
    val chatId: String,
    val preview: String,
    val mode: String,
    val latencyMs: Long = 0L,
    val isError: Boolean = false,
)

data class LocalBotStatus(
    val isRunning: Boolean = false,
    val botUsername: String = "",
    val botDisplayName: String = "",
    val statusText: String = "Đang tắt",
    val lastError: String? = null,
    val messagesHandled: Int = 0,
    val lastChatId: String = "",
    val activeSteps: List<String> = emptyList(),
    val recentLogs: List<LocalBotLog> = emptyList(),
)

data class BridgeActionResult(
    val success: Boolean,
    val title: String,
    val statusCode: Int,
    val latencyMs: Long,
    val message: String,
)

enum class ToolTraceStatus { RUNNING, SUCCESS, ERROR }

data class ToolCallTrace(
    val id: String,
    val name: String,
    val argumentsJson: String,
    val output: String = "",
    val status: ToolTraceStatus = ToolTraceStatus.RUNNING,
    val durationMs: Long = 0L,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("argumentsJson", argumentsJson)
        put("output", output)
        put("status", status.name)
        put("durationMs", durationMs)
    }

    companion object {
        fun listToJson(list: List<ToolCallTrace>): String {
            val arr = JSONArray()
            list.forEach { arr.put(it.toJson()) }
            return arr.toString()
        }

        fun listFromJson(raw: String): List<ToolCallTrace> {
            if (raw.isBlank() || raw == "[]") return emptyList()
            return try {
                val arr = JSONArray(raw)
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.getJSONObject(i)
                        add(
                            ToolCallTrace(
                                id = obj.optString("id", "tc_$i"),
                                name = obj.optString("name", "tool"),
                                argumentsJson = obj.optString("argumentsJson", "{}"),
                                output = obj.optString("output", ""),
                                status = runCatching {
                                    ToolTraceStatus.valueOf(obj.optString("status", "SUCCESS"))
                                }.getOrDefault(ToolTraceStatus.SUCCESS),
                                durationMs = obj.optLong("durationMs", 0L),
                            )
                        )
                    }
                }
            } catch (_: Exception) {
                emptyList()
            }
        }
    }
}

data class SandboxFile(
    val name: String,
    val sizeBytes: Long,
    val lastModified: Long,
    val extension: String,
)

data class RuntimeToolDescriptor(
    val name: String,
    val category: String,
    val description: String,
    val sampleArgsJson: String,
)

data class ConnectionTestResult(
    val success: Boolean,
    val model: String,
    val latencyMs: Long,
    val statusCode: Int,
    val message: String,
)

sealed interface StreamingStatus {
    data object Idle : StreamingStatus
    data class Connecting(val model: String) : StreamingStatus
    data class Thinking(val model: String, val reasoning: String) : StreamingStatus
    data class Generating(val model: String, val content: String, val reasoning: String, val traces: List<ToolCallTrace>) : StreamingStatus
    data class ExecutingTool(val toolName: String, val traces: List<ToolCallTrace>, val reasoning: String, val content: String) : StreamingStatus
    data class Retrying(val model: String, val code: Int, val attempt: Int, val delayMs: Long, val switchingTo: String? = null) : StreamingStatus
}
