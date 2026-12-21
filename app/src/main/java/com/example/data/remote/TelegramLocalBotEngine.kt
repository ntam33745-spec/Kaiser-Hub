package com.example.data.remote

import android.content.Context
import com.example.data.local.MessageEntity
import com.example.data.model.BridgeActionResult
import com.example.data.model.LocalBotLog
import com.example.data.model.LocalBotStatus
import com.example.data.model.StreamingStatus
import com.example.data.model.TelegramBridgeConfig
import com.example.data.model.ToolCallTrace
import com.example.data.model.ToolTraceStatus
import com.example.data.repository.DshRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit

private val TG_JSON = "application/json; charset=utf-8".toMediaType()
private const val MAX_TG_LEN = 3900
private const val MAX_LOG_ENTRIES = 25

/**
 * Zero-server on-device Telegram bot runner using HTTPS Long Polling (`getUpdates`).
 * Routes every incoming message straight through Amen's local Gemini + 21 Runtime Tools engine.
 */
object TelegramLocalBotEngine {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var pollingJob: Job? = null

    private val pollClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(38, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    private val apiClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    private val _status = MutableStateFlow(LocalBotStatus())
    val status: StateFlow<LocalBotStatus> = _status.asStateFlow()

    private fun sanitizeToken(text: String, token: String): String {
        if (token.isBlank()) return text
        return text.replace(token, "<token>")
    }

    suspend fun verifyBotToken(rawToken: String): BridgeActionResult = withContext(Dispatchers.IO) {
        val token = rawToken.trim()
        if (!token.contains(":")) {
            return@withContext BridgeActionResult(
                success = false,
                title = "Telegram getMe",
                statusCode = 0,
                latencyMs = 0L,
                message = "Bot Token không hợp lệ (cần định dạng 123456:ABC... từ @BotFather).",
            )
        }
        val startNs = System.nanoTime()
        runCatching {
            val req = Request.Builder()
                .url("https://api.telegram.org/bot$token/getMe")
                .get()
                .build()
            apiClient.newCall(req).execute().use { resp ->
                val ms = (System.nanoTime() - startNs) / 1_000_000L
                val body = resp.body?.string().orEmpty()
                val json = runCatching { JSONObject(body) }.getOrNull()
                val ok = resp.isSuccessful && json?.optBoolean("ok", false) == true
                if (ok) {
                    val result = json!!.optJSONObject("result")
                    val username = result?.optString("username").orEmpty()
                    val firstName = result?.optString("first_name").orEmpty()
                    _status.update {
                        it.copy(
                            botUsername = username,
                            botDisplayName = firstName,
                            lastError = null,
                        )
                    }
                    BridgeActionResult(
                        success = true,
                        title = "Telegram getMe",
                        statusCode = resp.code,
                        latencyMs = ms,
                        message = "Kết nối thành công @$username ($firstName) • ${ms}ms. Sẵn sàng bật bot ngay trên máy!",
                    )
                } else {
                    val desc = json?.optString("description")?.ifBlank { resp.message } ?: resp.message
                    BridgeActionResult(
                        success = false,
                        title = "Telegram getMe",
                        statusCode = resp.code,
                        latencyMs = ms,
                        message = "HTTP ${resp.code}: ${sanitizeToken(desc, token)}",
                    )
                }
            }
        }.getOrElse { e ->
            val ms = (System.nanoTime() - startNs) / 1_000_000L
            BridgeActionResult(
                success = false,
                title = "Telegram getMe",
                statusCode = 0,
                latencyMs = ms,
                message = sanitizeToken(e.localizedMessage ?: "Lỗi mạng khi gọi Telegram API.", token),
            )
        }
    }

    fun start(context: Context, onStatusChanged: ((LocalBotStatus) -> Unit)? = null) {
        if (pollingJob?.isActive == true) return
        val appContext = context.applicationContext
        val repository = DshRepository(appContext)

        pollingJob = scope.launch {
            _status.update {
                it.copy(
                    isRunning = true,
                    statusText = "Đang kết nối Telegram...",
                    lastError = null,
                )
            }
            onStatusChanged?.invoke(_status.value)

            var bridge = repository.getTelegramBridgeConfig()
            val token = bridge.telegramBotToken.trim()
            if (!token.contains(":")) {
                stopWithError("Chưa nhập Telegram Bot Token hợp lệ từ @BotFather.", onStatusChanged)
                return@launch
            }

            // 1. Validate bot identity via getMe
            val meResult = verifyBotToken(token)
            if (!meResult.success) {
                stopWithError(meResult.message, onStatusChanged)
                return@launch
            }

            val botUsername = _status.value.botUsername
            if (botUsername.isNotBlank() && botUsername != bridge.botUsername) {
                bridge = bridge.copy(botUsername = botUsername)
                repository.saveTelegramBridgeConfig(bridge)
            }

            // 2. Clear any old webhook so Long Polling works seamlessly
            deleteWebhook(token)

            _status.update {
                it.copy(
                    isRunning = true,
                    statusText = if (botUsername.isNotBlank()) "Đang lắng nghe @$botUsername" else "Đang lắng nghe Telegram",
                    lastError = null,
                )
            }
            onStatusChanged?.invoke(_status.value)

            var nextOffset = 0L
            var backoffMs = 2000L
            val seenUpdateIds = LinkedHashSet<Long>()

            try {
                while (isActive) {
                    bridge = repository.getTelegramBridgeConfig()
                    val currentToken = bridge.telegramBotToken.trim()
                    if (!currentToken.contains(":")) {
                        stopWithError("Bot Token đã bị xóa.", onStatusChanged)
                        break
                    }

                    val allowed = URLEncodedAllowedUpdates
                    val url = "https://api.telegram.org/bot$currentToken/getUpdates?timeout=25&offset=$nextOffset&allowed_updates=$allowed"
                    val req = Request.Builder().url(url).get().build()

                    val pollResp = try {
                        pollClient.newCall(req).execute().use { resp ->
                            resp.code to (resp.body?.string().orEmpty())
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: IOException) {
                        val msg = sanitizeToken(e.localizedMessage ?: "Mất kết nối mạng", currentToken)
                        _status.update { it.copy(statusText = "Đang thử kết nối lại...", lastError = msg) }
                        onStatusChanged?.invoke(_status.value)
                        delay(backoffMs)
                        backoffMs = (backoffMs * 2).coerceAtMost(12_000L)
                        continue
                    }

                    val (code, body) = pollResp
                    if (code == 401 || code == 404) {
                        stopWithError("Token không hợp lệ hoặc đã bị thu hồi (HTTP $code).", onStatusChanged)
                        break
                    }
                    if (code == 409) {
                        stopWithError("Xung đột HTTP 409: Có bot khác hoặc webhook đang dùng token này.", onStatusChanged)
                        break
                    }
                    if (code !in 200..299) {
                        _status.update {
                            it.copy(
                                statusText = "Đợi kết nối lại (HTTP $code)...",
                                lastError = "Telegram trả HTTP $code",
                            )
                        }
                        delay(backoffMs)
                        backoffMs = (backoffMs * 2).coerceAtMost(12_000L)
                        continue
                    }

                    backoffMs = 2000L
                    _status.update {
                        it.copy(
                            statusText = if (it.botUsername.isNotBlank()) "Đang lắng nghe @${it.botUsername}" else "Đang lắng nghe Telegram",
                            lastError = null,
                        )
                    }

                    val json = runCatching { JSONObject(body) }.getOrNull() ?: continue
                    if (!json.optBoolean("ok", false)) continue
                    val updates = json.optJSONArray("result") ?: continue

                    for (i in 0 until updates.length()) {
                        val upd = updates.optJSONObject(i) ?: continue
                        val updateId = upd.optLong("update_id", -1L)
                        if (updateId >= nextOffset) nextOffset = updateId + 1L
                        if (updateId in seenUpdateIds) continue
                        seenUpdateIds.add(updateId)
                        if (seenUpdateIds.size > 200) {
                            val first = seenUpdateIds.firstOrNull()
                            if (first != null) seenUpdateIds.remove(first)
                        }

                        val msg = upd.optJSONObject("message") ?: continue
                        val text = msg.optString("text").trim()
                        if (text.isEmpty()) continue
                        val chat = msg.optJSONObject("chat") ?: continue
                        val chatId = chat.optLong("id").toString()
                        val sender = msg.optJSONObject("from")?.optString("first_name").orEmpty()
                            .ifBlank { chat.optString("title").ifBlank { chatId } }

                        handleIncomingMessage(
                            repository = repository,
                            bridge = bridge,
                            token = currentToken,
                            chatId = chatId,
                            sender = sender,
                            text = text,
                            onStatusChanged = onStatusChanged,
                        )
                    }
                }
            } catch (_: CancellationException) {
                // Clean stop
            } finally {
                _status.update {
                    it.copy(
                        isRunning = false,
                        statusText = if (it.lastError.isNullOrBlank()) "Đã dừng" else "Đã dừng (có lỗi)",
                    )
                }
                onStatusChanged?.invoke(_status.value)
                pollingJob = null
            }
        }
    }

    fun stop(onStatusChanged: ((LocalBotStatus) -> Unit)? = null) {
        val job = pollingJob
        pollingJob = null
        job?.cancel()
        _status.update {
            it.copy(
                isRunning = false,
                statusText = "Đã dừng",
                lastError = null,
            )
        }
        onStatusChanged?.invoke(_status.value)
    }

    fun clearLogs() {
        _status.update { it.copy(recentLogs = emptyList()) }
    }

    private fun stopWithError(message: String, onStatusChanged: ((LocalBotStatus) -> Unit)?) {
        _status.update {
            it.copy(
                isRunning = false,
                statusText = "Lỗi",
                lastError = message,
            )
        }
        onStatusChanged?.invoke(_status.value)
    }

    private suspend fun handleIncomingMessage(
        repository: DshRepository,
        bridge: TelegramBridgeConfig,
        token: String,
        chatId: String,
        sender: String,
        text: String,
        onStatusChanged: ((LocalBotStatus) -> Unit)?,
    ) {
        val startNs = System.nanoTime()
        _status.update {
            it.copy(
                lastChatId = chatId,
                statusText = "Đang xử lý tin từ $chatId...",
            )
        }
        onStatusChanged?.invoke(_status.value)

        // Enforce whitelist if configured
        val allowed = bridge.allowedChatId.trim()
        if (allowed.isNotBlank() && allowed.split(",").map { it.trim() }.none { it == chatId }) {
            appendLog(chatId, text, "blocked", 0L, isError = true)
            return
        }

        // Instant /start greeting (zero LLM call)
        if (text.startsWith("/start")) {
            val welcome = buildString {
                appendLine("* Kaiser-Hub đang chạy trực tiếp trên điện thoại!")
                appendLine("Chat ID của bạn: $chatId")
                if (allowed.isBlank()) {
                    appendLine("(Bạn có thể dán ID này vào mục Whitelist Chat ID trong app Kaiser-Hub để khóa bot riêng tư.)")
                }
                appendLine()
                appendLine("Lệnh nhanh: /help, /skills, /install <github>, /files, /mem, /calc, /fetch, /json, /time, /device, /reset")
                append("Hoặc nhắn trực tiếp — AI tự chọn 21 tools, Skills, Memory và Subagents phù hợp.")
            }
            sendMessage(token, chatId, welcome)
            val ms = (System.nanoTime() - startNs) / 1_000_000L
            recordHandled(chatId, text, "start", ms, isError = false, onStatusChanged = onStatusChanged)
            return
        }

        val session = repository.getOrCreateTelegramSession(chatId, sender)

        if (text.equals("/reset", ignoreCase = true)) {
            repository.clearMessages(session.id)
            sendMessage(token, chatId, "● Đã xóa lịch sử trò chuyện cho chat #$chatId.")
            val ms = (System.nanoTime() - startNs) / 1_000_000L
            recordHandled(chatId, text, "reset", ms, isError = false, onStatusChanged = onStatusChanged)
            return
        }

        val statusMsgId = sendMessageReturningId(token, chatId, "● Đang xử lý trên máy...")

        try {
            repository.insertMessage(
                MessageEntity(sessionId = session.id, role = "user", content = text)
            )

            // 1. Check instant local slash command
            val slashResult = repository.tryHandleSlashCommand(text)
            if (slashResult != null) {
                val (reply, trace) = slashResult
                repository.insertMessage(
                    MessageEntity(
                        sessionId = session.id,
                        role = "assistant",
                        content = reply,
                        toolTracesJson = ToolCallTrace.listToJson(listOf(trace)),
                        modelUsed = "tg-local-runtime",
                        latencyMs = trace.durationMs,
                    )
                )
                deliverReply(token, chatId, statusMsgId, reply.replace("```json\n", "").replace("```", ""))
                val ms = (System.nanoTime() - startNs) / 1_000_000L
                recordHandled(chatId, text, "slash", ms, isError = false, onStatusChanged = onStatusChanged)
                return
            }

            // 2. Full Gemini + Local Runtime Tools directly on the phone with REAL live progress
            val baseConfig = repository.getConfig()
            val effectiveConfig = baseConfig.copy(enableTools = bridge.localBotUseRuntime && baseConfig.enableTools)
            val subagent = repository.getSubagent(session.subagentId)
            val history = repository.getMessages(session.id).dropLast(1)
            val allSkills = repository.getAllSkillsOnce()

            val liveSteps = mutableListOf<String>()
            var lastProgressEditMs = 0L
            fun pushLiveStep(line: String, forceEdit: Boolean = false) {
                val trimmed = line.trim()
                if (trimmed.isEmpty()) return
                if (liveSteps.lastOrNull() != trimmed) {
                    liveSteps += trimmed
                    if (liveSteps.size > 10) liveSteps.removeAt(0)
                }
                _status.update { it.copy(activeSteps = liveSteps.toList(), statusText = trimmed.take(60)) }
                val now = System.currentTimeMillis()
                if (statusMsgId != null && (forceEdit || now - lastProgressEditMs >= 1300L)) {
                    lastProgressEditMs = now
                    val liveText = buildString {
                        appendLine("● Kaiser đang chạy thực tế (suy luận: ${effectiveConfig.reasoningEffort.id}):")
                        liveSteps.forEach { appendLine("  $it") }
                    }.trim()
                    editMessage(token, chatId, statusMsgId, liveText)
                }
            }

            pushLiveStep("⏳ Chuẩn bị phiên & ngữ cảnh...", forceEdit = false)

            val result = repository.runAgentTurn(
                config = effectiveConfig,
                session = session,
                history = history,
                prompt = text,
                subagent = subagent,
                allSkills = allSkills,
                pinnedSkills = emptySet(),
                onStatus = { st ->
                    when (st) {
                        is StreamingStatus.Connecting -> pushLiveStep("🔌 Kết nối ${st.model}...", forceEdit = false)
                        is StreamingStatus.Thinking -> pushLiveStep("🧠 Đang suy luận (${st.reasoning.length} ký tự)...", forceEdit = false)
                        is StreamingStatus.ExecutingTool -> {
                            val summary = st.traces.joinToString(" · ") { t ->
                                val icon = when (t.status) {
                                    ToolTraceStatus.RUNNING -> "⏳"
                                    ToolTraceStatus.SUCCESS -> "✓"
                                    ToolTraceStatus.ERROR -> "✗"
                                }
                                if (t.durationMs > 0) "$icon ${t.name} (${t.durationMs}ms)" else "$icon ${t.name}"
                            }
                            pushLiveStep("🛠 $summary", forceEdit = true)
                        }
                        is StreamingStatus.Generating -> {
                            if (st.content.length in 1..40) {
                                pushLiveStep("✍️ Đang tạo phản hồi...", forceEdit = false)
                            }
                        }
                        is StreamingStatus.Retrying -> {
                            val label = if (!st.switchingTo.isNullOrBlank()) {
                                "↻ (#${st.attempt}) HTTP ${st.code} · ${st.model} → ${st.switchingTo} (${st.delayMs}ms)..."
                            } else {
                                "↻ HTTP ${st.code} · thử lại lần ${st.attempt} (${st.delayMs}ms)"
                            }
                            pushLiveStep(label, forceEdit = true)
                        }
                        StreamingStatus.Idle -> Unit
                    }
                },
            )

            repository.insertMessage(
                MessageEntity(
                    sessionId = session.id,
                    role = "assistant",
                    content = result.content,
                    reasoningContent = result.reasoningContent,
                    toolTracesJson = ToolCallTrace.listToJson(result.traces),
                    modelUsed = "tg:${result.modelUsed}",
                    latencyMs = result.totalLatencyMs,
                )
            )

            val traceBlock = if (result.traces.isNotEmpty()) {
                buildString {
                    appendLine()
                    appendLine()
                    appendLine("— Hành động thực tế (${result.traces.size} tool • ${result.totalLatencyMs}ms • suy luận: ${effectiveConfig.reasoningEffort.id}):")
                    result.traces.forEach { t ->
                        val icon = if (t.status == ToolTraceStatus.SUCCESS) "✓" else "✗"
                        appendLine("  $icon ${t.name} (${t.durationMs}ms)")
                    }
                }.trimEnd()
            } else {
                "\n\n[suy luận: ${effectiveConfig.reasoningEffort.id} • ${result.totalLatencyMs}ms]"
            }
            _status.update { it.copy(activeSteps = emptyList()) }
            deliverReply(token, chatId, statusMsgId, result.content + traceBlock)
            val mode = if (result.modelUsed.contains("runtime")) "runtime" else "direct"
            recordHandled(chatId, text, mode, result.totalLatencyMs, isError = false, onStatusChanged = onStatusChanged)
        } catch (e: CancellationException) {
            _status.update { it.copy(activeSteps = emptyList()) }
            throw e
        } catch (e: Exception) {
            _status.update { it.copy(activeSteps = emptyList()) }
            val mapped = GeminiErrorMapper.mapThrowable(e, secretToRedact = token)
            val err = formatTelegramError(mapped, sanitizeToken(e.localizedMessage ?: "Lỗi xử lý trên thiết bị.", token))
            repository.insertMessage(
                MessageEntity(
                    sessionId = session.id,
                    role = "assistant",
                    content = err,
                    modelUsed = "tg-error",
                    isError = true,
                )
            )
            deliverReply(token, chatId, statusMsgId, "● Lỗi: $err")
            val ms = (System.nanoTime() - startNs) / 1_000_000L
            recordHandled(chatId, text, "error", ms, isError = true, onStatusChanged = onStatusChanged)
        }
    }

    private fun formatTelegramError(mapped: MappedGeminiError, fallback: String): String {
        val codeTag = mapped.httpCode?.let { "[HTTP $it] " }.orEmpty()
        return when (mapped.httpCode) {
            429 -> "${codeTag}Đã chạm giới hạn quota Gemini (${mapped.label}). Mở Quota Dashboard trong app để xem thời gian hồi hoặc chuyển thủ công sang project khác."
            401, 403 -> "${codeTag}API key không hợp lệ, bị giới hạn quyền hoặc hết quota/billing. Kiểm tra lại trong Quota Dashboard."
            404 -> "${codeTag}Model không tồn tại hoặc không khả dụng cho key hiện tại. Kiểm tra tên model trong app."
            500, 502, 503, 504 -> "${codeTag}Máy chủ Gemini tạm thời quá tải hoặc timeout. Vui lòng thử gửi lại sau ít phút."
            else -> "$codeTag$fallback"
        }
    }

    private fun recordHandled(
        chatId: String,
        text: String,
        mode: String,
        latencyMs: Long,
        isError: Boolean,
        onStatusChanged: ((LocalBotStatus) -> Unit)?,
    ) {
        appendLog(chatId, text, mode, latencyMs, isError)
        _status.update {
            it.copy(
                messagesHandled = it.messagesHandled + 1,
                statusText = if (it.botUsername.isNotBlank()) "Đang lắng nghe @${it.botUsername}" else "Đang lắng nghe Telegram",
            )
        }
        onStatusChanged?.invoke(_status.value)
    }

    private fun appendLog(
        chatId: String,
        preview: String,
        mode: String,
        latencyMs: Long,
        isError: Boolean,
    ) {
        val entry = LocalBotLog(
            id = UUID.randomUUID().toString(),
            timestampMs = System.currentTimeMillis(),
            chatId = chatId,
            preview = preview.replace(Regex("\\s+"), " ").trim().take(64),
            mode = mode,
            latencyMs = latencyMs,
            isError = isError,
        )
        _status.update {
            it.copy(recentLogs = (listOf(entry) + it.recentLogs).take(MAX_LOG_ENTRIES))
        }
    }

    private fun deleteWebhook(token: String) {
        runCatching {
            val payload = JSONObject().put("drop_pending_updates", false)
            val req = Request.Builder()
                .url("https://api.telegram.org/bot$token/deleteWebhook")
                .post(payload.toString().toRequestBody(TG_JSON))
                .build()
            apiClient.newCall(req).execute().close()
        }
    }

    private fun deliverReply(token: String, chatId: String, statusMsgId: Long?, fullText: String) {
        val clean = fullText.ifBlank { "(Không có nội dung phản hồi)" }
        val chunks = clean.chunked(MAX_TG_LEN)
        val first = chunks.firstOrNull().orEmpty()
        if (statusMsgId != null) {
            val edited = editMessage(token, chatId, statusMsgId, first)
            if (!edited) sendMessage(token, chatId, first)
        } else {
            sendMessage(token, chatId, first)
        }
        chunks.drop(1).forEach { chunk ->
            sendMessage(token, chatId, chunk)
        }
    }

    private fun sendMessageReturningId(token: String, chatId: String, text: String): Long? =
        runCatching {
            val payload = JSONObject()
                .put("chat_id", chatId)
                .put("text", text.take(MAX_TG_LEN))
            val req = Request.Builder()
                .url("https://api.telegram.org/bot$token/sendMessage")
                .post(payload.toString().toRequestBody(TG_JSON))
                .build()
            apiClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val json = JSONObject(resp.body?.string().orEmpty())
                json.optJSONObject("result")?.optLong("message_id")?.takeIf { it > 0 }
            }
        }.getOrNull()

    private fun sendMessage(token: String, chatId: String, text: String) {
        runCatching {
            val payload = JSONObject()
                .put("chat_id", chatId)
                .put("text", text.take(MAX_TG_LEN))
            val req = Request.Builder()
                .url("https://api.telegram.org/bot$token/sendMessage")
                .post(payload.toString().toRequestBody(TG_JSON))
                .build()
            apiClient.newCall(req).execute().close()
        }
    }

    private fun editMessage(token: String, chatId: String, messageId: Long, text: String): Boolean =
        runCatching {
            val payload = JSONObject()
                .put("chat_id", chatId)
                .put("message_id", messageId)
                .put("text", text.take(MAX_TG_LEN))
            val req = Request.Builder()
                .url("https://api.telegram.org/bot$token/editMessageText")
                .post(payload.toString().toRequestBody(TG_JSON))
                .build()
            apiClient.newCall(req).execute().use { it.isSuccessful }
        }.getOrDefault(false)

    private val URLEncodedAllowedUpdates =
        java.net.URLEncoder.encode(JSONArray().put("message").toString(), "UTF-8")
}
