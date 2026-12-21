package com.example.data.remote

import android.util.Log
import com.example.data.local.MessageEntity
import com.example.data.model.ConnectionTestResult
import com.example.data.model.HarnessConfig
import com.example.data.model.ProviderPreset
import com.example.data.model.ReasoningEffort
import com.example.data.model.StreamingStatus
import com.example.data.model.ToolCallTrace
import com.example.data.model.ToolTraceStatus
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.FunctionCallPart
import com.google.firebase.ai.type.FunctionDeclaration
import com.google.firebase.ai.type.FunctionResponsePart
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.Tool
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.json.JSONArray
import org.json.JSONObject

private const val TAG = "FirebaseGeminiClient"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403|429)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "deadline exceeded",
    "try again later",
)

data class FirebaseTurnResult(
    val content: String,
    val traces: List<ToolCallTrace>,
    val modelUsed: String,
)

/**
 * Keyless built-in Gemini client backed by Firebase AI Logic (`Firebase.ai`) and App Check.
 * Uses `gemini-helium` by default and sequentially rotates through the configured same-project
 * fallback ring (`neon → carbon → hydrogen → 3.5-flash-lite`) on transient HTTP 503/504 overload
 * or timeout errors only (never rotates projects or bypasses 429 quotas).
 */
class FirebaseGeminiClient {

    private fun resolveThinkingLevel(effort: ReasoningEffort): ThinkingLevel = when (effort) {
        ReasoningEffort.LOW -> ThinkingLevel.LOW
        ReasoningEffort.MEDIUM -> ThinkingLevel.MEDIUM
        ReasoningEffort.HIGH -> ThinkingLevel.HIGH
    }

    private fun createModel(
        modelName: String,
        systemPrompt: String?,
        temperature: Float,
        reasoningEffort: ReasoningEffort,
        tools: List<Tool>?,
    ): GenerativeModel {
        val level = resolveThinkingLevel(reasoningEffort)
        return Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                this.temperature = temperature.coerceIn(0f, 1.5f)
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = systemPrompt?.takeIf { it.isNotBlank() }?.let { sys ->
                content { text(sys) }
            },
            tools = tools,
        )
    }

    private fun isTransient503Failure(e: Exception): Boolean {
        if (e is QuotaExceededException) {
            // Never auto-switch on quota exhaustion (429)
            return false
        }
        if (e is RequestTimeoutException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message ||
                "quota" in message ||
                "resource_exhausted" in message ||
                "resource exhausted" in message ||
                NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)
            ) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primaryName: String,
        fallbackChain: List<String>,
        autoFailover: Boolean,
        systemPrompt: String?,
        temperature: Float,
        reasoningEffort: ReasoningEffort,
        tools: List<Tool>?,
        onSwitching: (from: String, to: String, attempt: Int) -> Unit,
        block: suspend (model: GenerativeModel, activeModelName: String) -> T,
    ): Pair<T, String> {
        val candidates = buildList {
            add(primaryName)
            if (autoFailover) {
                fallbackChain.forEach { name ->
                    val trimmed = name.trim()
                    if (trimmed.isNotBlank() && none { it.equals(trimmed, ignoreCase = true) }) {
                        add(trimmed)
                    }
                }
            }
        }

        var lastError: Throwable? = null
        for ((index, candidate) in candidates.withIndex()) {
            val hasNext = index < candidates.lastIndex
            val timeoutMs = if (index == 0) PRIMARY_TIMEOUT_MS else FALLBACK_TIMEOUT_MS
            try {
                val model = createModel(candidate, systemPrompt, temperature, reasoningEffort, tools)
                val result = withTimeout(timeoutMs) {
                    block(model, candidate)
                }
                val label = if (index == 0) candidate else "$candidate [503 fallback #$index]"
                return result to label
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                lastError = e
                if (!hasNext) throw e
                val nextCandidate = candidates[index + 1]
                Log.w(TAG, "Model $candidate timed out after ${timeoutMs}ms; switching to $nextCandidate (step ${index + 1})", e)
                onSwitching(candidate, nextCandidate, index + 1)
                kotlinx.coroutines.delay(700L)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
                if (!hasNext || !isTransient503Failure(e)) {
                    Log.e(TAG, "Firebase AI non-503 failure on $candidate", e)
                    throw e
                }
                val nextCandidate = candidates[index + 1]
                Log.w(TAG, "Model $candidate hit 503/overload; switching to $nextCandidate (step ${index + 1})", e)
                onSwitching(candidate, nextCandidate, index + 1)
                kotlinx.coroutines.delay(700L)
            }
        }
        throw (lastError ?: IllegalStateException("No available Gemini model in fallback chain"))
    }

    suspend fun runChatTurn(
        config: HarnessConfig,
        systemPrompt: String,
        history: List<MessageEntity>,
        userPrompt: String,
        openAiToolsJson: JSONArray?,
        maxSteps: Int,
        onStatus: (StreamingStatus) -> Unit,
        onUsageTokens: ((Int) -> Unit)? = null,
        executeTool: suspend (name: String, argsJson: String) -> Result<String>,
    ): FirebaseTurnResult {
        val primaryName = config.activePrimaryModel
        val fallbackChain = config.activeFallbackChain
        val firebaseTools = openAiToolsJson?.let { arr ->
            val decls = convertOpenAiToolsToFirebase(arr)
            if (decls.isNotEmpty()) listOf(Tool.functionDeclarations(decls)) else null
        }

        val conversation = mutableListOf<Content>()
        history.takeLast(14).forEach { msg ->
            if (!msg.isError && (msg.role == "user" || msg.role == "assistant") && msg.content.isNotBlank()) {
                val role = if (msg.role == "assistant") "model" else "user"
                conversation += content(role) { text(msg.content) }
            }
        }
        conversation += content("user") { text(userPrompt) }

        val allTraces = mutableListOf<ToolCallTrace>()
        var finalContent = ""
        var lastModel = primaryName
        val safeMaxSteps = maxSteps.coerceIn(1, 12)

        for (step in 1..safeMaxSteps) {
            val stepText = StringBuilder()
            val pendingCalls = mutableListOf<FunctionCallPart>()

            val (_, usedModel) = runWithFallback(
                primaryName = primaryName,
                fallbackChain = fallbackChain,
                autoFailover = config.autoFailover,
                systemPrompt = systemPrompt,
                temperature = config.temperature,
                reasoningEffort = config.reasoningEffort,
                tools = firebaseTools,
                onSwitching = { from, to, attempt ->
                    onStatus(
                        StreamingStatus.Retrying(
                            model = from,
                            code = 503,
                            attempt = attempt,
                            delayMs = 700L,
                            switchingTo = to,
                        )
                    )
                },
            ) { model, activeModelName ->
                stepText.clear()
                pendingCalls.clear()
                lastModel = activeModelName
                onStatus(StreamingStatus.Connecting(activeModelName))

                var lastStepTokens = 0
                model.generateContentStream(conversation.toList()).collect { chunk ->
                    chunk.usageMetadata?.totalTokenCount?.let { tokens ->
                        if (tokens > lastStepTokens) lastStepTokens = tokens
                    }
                    val calls = chunk.functionCalls
                    if (calls.isNotEmpty()) {
                        pendingCalls.addAll(calls)
                    }
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        stepText.append(delta)
                        onStatus(
                            StreamingStatus.Generating(
                                model = activeModelName,
                                content = stepText.toString(),
                                reasoning = "",
                                traces = allTraces.toList(),
                            )
                        )
                    }
                }
                onUsageTokens?.invoke(lastStepTokens)
            }

            lastModel = usedModel

            if (pendingCalls.isEmpty()) {
                finalContent = stepText.toString()
                break
            }

            // Record model turn containing text (if any) + function calls
            conversation += content("model") {
                if (stepText.isNotEmpty()) {
                    text(stepText.toString())
                }
                pendingCalls.forEach { call ->
                    part(call)
                }
            }

            // Execute each requested tool locally and return FunctionResponseParts
            val responseParts = mutableListOf<FunctionResponsePart>()
            for ((index, call) in pendingCalls.withIndex()) {
                val argsJson = jsonElementMapToJsonObject(call.args).toString()
                val traceId = "fb_${System.currentTimeMillis()}_$index"
                val runningTrace = ToolCallTrace(
                    id = traceId,
                    name = call.name,
                    argumentsJson = argsJson,
                    status = ToolTraceStatus.RUNNING,
                )
                allTraces += runningTrace
                onStatus(
                    StreamingStatus.ExecutingTool(
                        toolName = call.name,
                        traces = allTraces.toList(),
                        reasoning = "",
                        content = stepText.toString(),
                    )
                )

                val toolStart = System.nanoTime()
                val execResult = executeTool(call.name, argsJson)
                val toolMs = (System.nanoTime() - toolStart) / 1_000_000L
                val outText = execResult.getOrElse { "Tool error: ${it.localizedMessage}" }

                val idx = allTraces.indexOfLast { it.id == traceId }
                if (idx >= 0) {
                    allTraces[idx] = runningTrace.copy(
                        output = outText.take(4000),
                        status = if (execResult.isSuccess) ToolTraceStatus.SUCCESS else ToolTraceStatus.ERROR,
                        durationMs = toolMs,
                    )
                }

                responseParts += FunctionResponsePart(
                    name = call.name,
                    response = buildJsonObject {
                        put("result", outText.take(6000))
                        put("ok", execResult.isSuccess)
                    },
                )
            }

            conversation += content("function") {
                responseParts.forEach { part(it) }
            }

            if (step == safeMaxSteps && finalContent.isBlank()) {
                finalContent = stepText.toString().ifBlank {
                    "Đã hoàn thành $safeMaxSteps bước thực thi công cụ cục bộ. Xem chi tiết trong các thẻ Tool Trace phía trên."
                }
            }
        }

        return FirebaseTurnResult(
            content = finalContent.ifBlank { "(Không có nội dung phản hồi)" },
            traces = allTraces.toList(),
            modelUsed = lastModel,
        )
    }

    suspend fun runSubagentTask(
        config: HarnessConfig,
        systemPrompt: String,
        task: String,
    ): String {
        val primaryName = config.activePrimaryModel
        val fallbackChain = config.activeFallbackChain
        val (text, _) = runWithFallback(
            primaryName = primaryName,
            fallbackChain = fallbackChain,
            autoFailover = config.autoFailover,
            systemPrompt = systemPrompt,
            temperature = config.temperature,
            reasoningEffort = config.reasoningEffort,
            tools = null,
            onSwitching = { _, _, _ -> },
        ) { model, _ ->
            val buffer = StringBuilder()
            model.generateContentStream(task).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                }
            }
            buffer.toString()
        }
        return text.take(3500)
    }

    suspend fun testConnection(config: HarnessConfig): ConnectionTestResult {
        val primaryName = config.activePrimaryModel
        val fallbackChain = config.activeFallbackChain
        val startNs = System.nanoTime()
        return try {
            val (reply, usedModel) = runWithFallback(
                primaryName = primaryName,
                fallbackChain = fallbackChain,
                autoFailover = config.autoFailover,
                systemPrompt = null,
                temperature = 0.0f,
                reasoningEffort = ReasoningEffort.LOW,
                tools = null,
                onSwitching = { _, _, _ -> },
            ) { model, _ ->
                val buffer = StringBuilder()
                model.generateContentStream("Reply with OK").collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        buffer.append(delta)
                    }
                }
                buffer.toString()
            }
            val elapsed = (System.nanoTime() - startNs) / 1_000_000L
            ConnectionTestResult(
                success = true,
                model = usedModel,
                latencyMs = elapsed,
                statusCode = 200,
                message = "Kết nối Firebase AI Logic ($usedModel) thành công trong ${elapsed}ms — không cần API key! Phản hồi: \"${reply.trim().take(40)}\"",
            )
        } catch (e: TimeoutCancellationException) {
            val elapsed = (System.nanoTime() - startNs) / 1_000_000L
            ConnectionTestResult(
                success = false,
                model = primaryName,
                latencyMs = elapsed,
                statusCode = 408,
                message = "Hết thời gian chờ phản hồi từ Gemini ($primaryName).",
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Connection test failed", e)
            val elapsed = (System.nanoTime() - startNs) / 1_000_000L
            ConnectionTestResult(
                success = false,
                model = primaryName,
                latencyMs = elapsed,
                statusCode = 500,
                message = "Lỗi Firebase AI Logic: ${e.localizedMessage ?: "Không rõ nguyên nhân"}",
            )
        }
    }

    private fun convertOpenAiToolsToFirebase(arr: JSONArray): List<FunctionDeclaration> {
        val result = mutableListOf<FunctionDeclaration>()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val fn = item.optJSONObject("function") ?: continue
            val name = fn.optString("name").takeIf { it.isNotBlank() } ?: continue
            val description = fn.optString("description")
            val paramsObj = fn.optJSONObject("parameters")
            val propsObj = paramsObj?.optJSONObject("properties") ?: JSONObject()
            val reqArr = paramsObj?.optJSONArray("required") ?: JSONArray()
            val requiredSet = buildSet {
                for (r in 0 until reqArr.length()) add(reqArr.optString(r))
            }

            val paramSchemas = mutableMapOf<String, Schema>()
            val optionalParams = mutableListOf<String>()
            val keys = propsObj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val propDef = propsObj.optJSONObject(key) ?: continue
                val type = propDef.optString("type", "string")
                val propDesc = propDef.optString("description").ifBlank { null }
                val schema = when (type) {
                    "integer" -> Schema.integer(description = propDesc)
                    "number" -> Schema.double(description = propDesc)
                    "boolean" -> Schema.boolean(description = propDesc)
                    else -> Schema.string(description = propDesc)
                }
                paramSchemas[key] = schema
                if (key !in requiredSet) {
                    optionalParams += key
                }
            }

            result += FunctionDeclaration(
                name = name,
                description = description,
                parameters = paramSchemas,
                optionalParameters = optionalParams,
            )
        }
        return result
    }

    private fun jsonElementMapToJsonObject(map: Map<String, JsonElement>): JSONObject {
        val obj = JSONObject()
        for ((k, v) in map) {
            obj.put(k, jsonElementToAny(v))
        }
        return obj
    }

    private fun jsonElementToAny(element: JsonElement): Any = when (element) {
        is JsonNull -> JSONObject.NULL
        is JsonPrimitive -> {
            if (element.isString) {
                element.content
            } else {
                element.content.toBooleanStrictOrNull()
                    ?: element.content.toLongOrNull()
                    ?: element.content.toDoubleOrNull()
                    ?: element.content
            }
        }
        is JsonObject -> jsonElementMapToJsonObject(element)
        is JsonArray -> JSONArray().apply {
            element.forEach { put(jsonElementToAny(it)) }
        }
    }
}
