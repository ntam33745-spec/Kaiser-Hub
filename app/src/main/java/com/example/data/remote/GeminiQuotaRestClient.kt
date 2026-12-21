package com.example.data.remote

import com.example.data.local.MessageEntity
import com.example.data.model.ConnectionTestResult
import com.example.data.model.GeminiProjectEntry
import com.example.data.model.HarnessConfig
import com.example.data.model.ProviderPreset
import com.example.data.model.StreamingStatus
import com.example.data.model.ToolCallTrace
import com.example.data.model.ToolTraceStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class GeminiTurnResult(
    val content: String,
    val traces: List<ToolCallTrace>,
    val modelUsed: String,
)

data class HeaderProbeResult(
    val headerSummary: String,
    val mappedError: MappedGeminiError?,
    val detectedProjectHint: String? = null,
)

/**
 * Direct Gemini REST client used strictly when the operator manually selects a
 * user-registered Google Cloud project with a Keystore-encrypted API key.
 *
 * Security & manual-control guarantees:
 * - API key is sent ONLY via the `x-goog-api-key` HTTP header (never in URL query params).
 * - Raw API keys are redacted from all error messages and never logged.
 * - ZERO key rotation, ZERO project switching, ZERO 429 failover.
 * - Supports optional same-project fallback model switch strictly on transient HTTP 503/504 overload.
 * - Reads response headers honestly: if `x-ratelimit-*` / `ratelimit-*` headers are absent
 *   (standard for `generativelanguage.googleapis.com`), reports that explicitly.
 */
class GeminiQuotaRestClient {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun runChatTurn(
        projectId: String,
        apiKey: String,
        config: HarnessConfig,
        systemPrompt: String,
        history: List<MessageEntity>,
        userPrompt: String,
        openAiToolsJson: JSONArray?,
        maxSteps: Int,
        onStatus: (StreamingStatus) -> Unit,
        onSuccessUsage: (totalTokens: Int, headerSummary: String) -> Unit,
        onError: (MappedGeminiError, headerSummary: String?) -> Unit,
        executeTool: suspend (name: String, argsJson: String) -> Result<String>,
    ): GeminiTurnResult = withContext(Dispatchers.IO) {
        val modelQueue = buildList {
            add(config.activePrimaryModel)
            config.activeFallbackChain.forEach { name ->
                val trimmed = name.trim()
                if (trimmed.isNotBlank() && none { it.equals(trimmed, ignoreCase = true) }) {
                    add(trimmed)
                }
            }
        }
        var fallbackIndex = 0
        var activeModel = modelQueue[fallbackIndex]

        val contents = JSONArray()
        history.takeLast(14).forEach { msg ->
            if (!msg.isError && (msg.role == "user" || msg.role == "assistant") && msg.content.isNotBlank()) {
                val role = if (msg.role == "assistant") "model" else "user"
                contents.put(
                    JSONObject()
                        .put("role", role)
                        .put("parts", JSONArray().put(JSONObject().put("text", msg.content)))
                )
            }
        }
        contents.put(
            JSONObject()
                .put("role", "user")
                .put("parts", JSONArray().put(JSONObject().put("text", userPrompt)))
        )

        val geminiTools = openAiToolsJson?.let { convertOpenAiToolsToRestJson(it) }
        val allTraces = mutableListOf<ToolCallTrace>()
        var finalContent = ""
        val safeMaxSteps = maxSteps.coerceIn(1, 12)

        for (step in 1..safeMaxSteps) {
            var code = 0
            var respBody = ""
            var headerSummary = GeminiProjectEntry.HEADER_QUOTA_NOT_EXPOSED
            var retryAfter: String? = null

            while (true) {
                val endpoint = "$BASE_URL/models/$activeModel:generateContent"
                onStatus(StreamingStatus.Connecting(activeModel))

                val bodyJson = JSONObject().apply {
                    if (systemPrompt.isNotBlank()) {
                        put(
                            "systemInstruction",
                            JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt))),
                        )
                    }
                    put("contents", contents)
                    put(
                        "generationConfig",
                        JSONObject()
                            .put("temperature", config.temperature.coerceIn(0f, 1.5f).toDouble())
                            .put(
                                "thinkingConfig",
                                JSONObject().put("thinkingLevel", config.reasoningEffort.name),
                            ),
                    )
                    if (geminiTools != null && geminiTools.length() > 0) {
                        put("tools", JSONArray().put(JSONObject().put("functionDeclarations", geminiTools)))
                    }
                }

                val req = Request.Builder()
                    .url(endpoint)
                    .header("x-goog-api-key", apiKey)
                    .post(bodyJson.toString().toRequestBody(jsonMediaType))
                    .build()

                val callQuad = try {
                    client.newCall(req).execute().use { resp ->
                        val summary = extractRateLimitHeadersSummary(resp.headers.names(), resp::header)
                        Quad(resp.code, resp.body?.string().orEmpty(), summary, resp.header("Retry-After"))
                    }
                } catch (e: Exception) {
                    val isTimeout = e is java.net.SocketTimeoutException || e is java.io.InterruptedIOException
                    val hasNext = fallbackIndex < modelQueue.lastIndex
                    if (isTimeout && hasNext) {
                        val nextModel = modelQueue[fallbackIndex + 1]
                        onStatus(
                            StreamingStatus.Retrying(
                                model = activeModel,
                                code = 504,
                                attempt = fallbackIndex + 1,
                                delayMs = 700L,
                                switchingTo = nextModel,
                            )
                        )
                        kotlinx.coroutines.delay(700L)
                        fallbackIndex += 1
                        activeModel = nextModel
                        continue
                    }
                    val mapped = GeminiErrorMapper.mapThrowable(e, secretToRedact = apiKey)
                    onError(mapped, null)
                    throw GeminiProjectHttpException(projectId, mapped)
                }

                code = callQuad.first
                respBody = callQuad.second
                headerSummary = callQuad.third
                retryAfter = callQuad.fourth

                val canFallback503 = (code == 503 || code == 504) && fallbackIndex < modelQueue.lastIndex
                if (canFallback503) {
                    val nextModel = modelQueue[fallbackIndex + 1]
                    onStatus(
                        StreamingStatus.Retrying(
                            model = activeModel,
                            code = code,
                            attempt = fallbackIndex + 1,
                            delayMs = 700L,
                            switchingTo = nextModel,
                        )
                    )
                    kotlinx.coroutines.delay(700L)
                    fallbackIndex += 1
                    activeModel = nextModel
                    continue
                }
                break
            }

            if (code !in 200..299) {
                val mapped = GeminiErrorMapper.mapHttpError(
                    httpCode = code,
                    responseBody = respBody,
                    retryAfterHeader = retryAfter,
                    secretToRedact = apiKey,
                )
                onError(mapped, headerSummary)
                throw GeminiProjectHttpException(projectId, mapped)
            }

            val root = runCatching { JSONObject(respBody) }.getOrNull()
                ?: run {
                    val mapped = GeminiErrorMapper.mapHttpError(502, "Invalid JSON response", secretToRedact = apiKey)
                    onError(mapped, headerSummary)
                    throw GeminiProjectHttpException(projectId, mapped)
                }

            val totalTokens = root.optJSONObject("usageMetadata")?.optInt("totalTokenCount", 0) ?: 0
            onSuccessUsage(totalTokens, headerSummary)

            val candidateContent = root.optJSONArray("candidates")
                ?.optJSONObject(0)
                ?.optJSONObject("content")
            val parts = candidateContent?.optJSONArray("parts") ?: JSONArray()

            val stepText = StringBuilder()
            val pendingCalls = mutableListOf<Pair<String, JSONObject>>()
            for (i in 0 until parts.length()) {
                val part = parts.optJSONObject(i) ?: continue
                val text = part.optString("text", "")
                if (text.isNotEmpty()) stepText.append(text)
                val fc = part.optJSONObject("functionCall")
                if (fc != null) {
                    val name = fc.optString("name", "")
                    if (name.isNotBlank()) {
                        pendingCalls += name to (fc.optJSONObject("args") ?: JSONObject())
                    }
                }
            }

            if (stepText.isNotEmpty()) {
                onStatus(
                    StreamingStatus.Generating(
                        model = activeModel,
                        content = stepText.toString(),
                        reasoning = "",
                        traces = allTraces.toList(),
                    )
                )
            }

            if (pendingCalls.isEmpty()) {
                finalContent = stepText.toString()
                break
            }

            if (candidateContent != null) {
                contents.put(candidateContent)
            }

            val fnParts = JSONArray()
            for ((index, callPair) in pendingCalls.withIndex()) {
                val (callName, callArgs) = callPair
                val argsJson = callArgs.toString()
                val traceId = "rest_${System.currentTimeMillis()}_$index"
                val runningTrace = ToolCallTrace(
                    id = traceId,
                    name = callName,
                    argumentsJson = argsJson,
                    status = ToolTraceStatus.RUNNING,
                )
                allTraces += runningTrace
                onStatus(
                    StreamingStatus.ExecutingTool(
                        toolName = callName,
                        traces = allTraces.toList(),
                        reasoning = "",
                        content = stepText.toString(),
                    )
                )

                val toolStart = System.nanoTime()
                val execResult = executeTool(callName, argsJson)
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

                fnParts.put(
                    JSONObject().put(
                        "functionResponse",
                        JSONObject()
                            .put("name", callName)
                            .put(
                                "response",
                                JSONObject()
                                    .put("result", outText.take(6000))
                                    .put("ok", execResult.isSuccess),
                            ),
                    )
                )
            }
            contents.put(JSONObject().put("role", "function").put("parts", fnParts))

            if (step == safeMaxSteps && finalContent.isBlank()) {
                finalContent = stepText.toString().ifBlank {
                    "Completed $safeMaxSteps local runtime tool steps."
                }
            }
        }

        GeminiTurnResult(
            content = finalContent.ifBlank { "(Empty response)" },
            traces = allTraces.toList(),
            modelUsed = if (fallbackIndex > 0) "$activeModel [503 fallback #$fallbackIndex]" else activeModel,
        )
    }

    suspend fun runSubagentTask(
        projectId: String,
        apiKey: String,
        config: HarnessConfig,
        systemPrompt: String,
        task: String,
        onSuccessUsage: (totalTokens: Int, headerSummary: String) -> Unit,
        onError: (MappedGeminiError, headerSummary: String?) -> Unit,
    ): String {
        val result = runChatTurn(
            projectId = projectId,
            apiKey = apiKey,
            config = config,
            systemPrompt = systemPrompt,
            history = emptyList(),
            userPrompt = task,
            openAiToolsJson = null,
            maxSteps = 1,
            onStatus = {},
            onSuccessUsage = onSuccessUsage,
            onError = onError,
            executeTool = { _, _ -> Result.failure(IllegalStateException("Tools disabled in subagent")) },
        )
        return result.content.take(3500)
    }

    /**
     * Lightweight read-only probe (`GET /v1beta/models?pageSize=1`) that does NOT consume
     * generateContent token quota. Checks API key validity and inspects any rate-limit headers.
     */
    suspend fun probeProjectHeaders(apiKey: String): HeaderProbeResult = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("$BASE_URL/models?pageSize=1")
            .header("x-goog-api-key", apiKey)
            .get()
            .build()
        try {
            client.newCall(req).execute().use { resp ->
                val summary = extractRateLimitHeadersSummary(resp.headers.names(), resp::header)
                val projectHint = extractProjectHint(resp.headers.names(), resp::header)
                val body = resp.body?.string().orEmpty()
                if (resp.isSuccessful) {
                    HeaderProbeResult(
                        headerSummary = summary,
                        mappedError = null,
                        detectedProjectHint = projectHint,
                    )
                } else {
                    val mapped = GeminiErrorMapper.mapHttpError(
                        httpCode = resp.code,
                        responseBody = body,
                        retryAfterHeader = resp.header("Retry-After"),
                        secretToRedact = apiKey,
                    )
                    HeaderProbeResult(
                        headerSummary = summary,
                        mappedError = mapped,
                        detectedProjectHint = projectHint,
                    )
                }
            }
        } catch (e: Exception) {
            HeaderProbeResult(
                headerSummary = GeminiProjectEntry.HEADER_QUOTA_NOT_EXPOSED,
                mappedError = GeminiErrorMapper.mapThrowable(e, secretToRedact = apiKey),
            )
        }
    }

    suspend fun testProjectConnection(
        projectId: String,
        projectLabel: String,
        apiKey: String,
        config: HarnessConfig,
        onSuccessUsage: (totalTokens: Int, headerSummary: String) -> Unit,
        onError: (MappedGeminiError, headerSummary: String?) -> Unit,
    ): ConnectionTestResult {
        val startNs = System.nanoTime()
        return try {
            val res = runChatTurn(
                projectId = projectId,
                apiKey = apiKey,
                config = config.copy(temperature = 0f),
                systemPrompt = "",
                history = emptyList(),
                userPrompt = "Reply with OK",
                openAiToolsJson = null,
                maxSteps = 1,
                onStatus = {},
                onSuccessUsage = onSuccessUsage,
                onError = onError,
                executeTool = { _, _ -> Result.failure(IllegalStateException("No tools")) },
            )
            val elapsed = (System.nanoTime() - startNs) / 1_000_000L
            ConnectionTestResult(
                success = true,
                model = "${res.modelUsed} ($projectLabel)",
                latencyMs = elapsed,
                statusCode = 200,
                message = "Connected to \"$projectLabel\" (${res.modelUsed}) in ${elapsed}ms. Reply: \"${res.content.trim().take(40)}\"",
            )
        } catch (e: GeminiProjectHttpException) {
            val elapsed = (System.nanoTime() - startNs) / 1_000_000L
            ConnectionTestResult(
                success = false,
                model = ProviderPreset.GEMINI.defaultModel,
                latencyMs = elapsed,
                statusCode = e.mappedError.httpCode ?: 500,
                message = "[${e.mappedError.httpCode ?: "ERR"}] ${e.mappedError.label}: ${e.mappedError.detail}",
            )
        } catch (e: Exception) {
            val elapsed = (System.nanoTime() - startNs) / 1_000_000L
            val mapped = GeminiErrorMapper.mapThrowable(e, secretToRedact = apiKey)
            ConnectionTestResult(
                success = false,
                model = ProviderPreset.GEMINI.defaultModel,
                latencyMs = elapsed,
                statusCode = mapped.httpCode ?: 500,
                message = "${mapped.label}: ${mapped.detail}",
            )
        }
    }

    private fun extractRateLimitHeadersSummary(
        headerNames: Set<String>,
        lookup: (String) -> String?,
    ): String {
        val found = headerNames.filter { name ->
            val lower = name.lowercase()
            "ratelimit" in lower || lower == "retry-after"
        }.sorted().mapNotNull { name ->
            val value = lookup(name)?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            "$name: $value"
        }
        return if (found.isEmpty()) {
            GeminiProjectEntry.HEADER_QUOTA_NOT_EXPOSED
        } else {
            found.joinToString(" • ")
        }
    }

    private fun extractProjectHint(
        headerNames: Set<String>,
        lookup: (String) -> String?,
    ): String? {
        val candidateNames = listOf(
            "x-goog-user-project",
            "x-goog-project-id",
            "x-cloud-project-id",
            "x-google-project-id",
        )
        for (name in headerNames) {
            if (name.lowercase() in candidateNames) {
                val value = lookup(name)?.trim()
                if (!value.isNullOrBlank()) return value.take(48)
            }
        }
        return null
    }

    private fun convertOpenAiToolsToRestJson(arr: JSONArray): JSONArray {
        val out = JSONArray()
        for (i in 0 until arr.length()) {
            val fn = arr.optJSONObject(i)?.optJSONObject("function") ?: continue
            val name = fn.optString("name").takeIf { it.isNotBlank() } ?: continue
            val decl = JSONObject()
                .put("name", name)
                .put("description", fn.optString("description", ""))
            fn.optJSONObject("parameters")?.let { params ->
                decl.put("parameters", uppercaseSchemaTypes(params))
            }
            out.put(decl)
        }
        return out
    }

    private fun uppercaseSchemaTypes(obj: JSONObject): JSONObject {
        val copy = JSONObject(obj.toString())
        val rawType = copy.optString("type", "")
        if (rawType.isNotBlank()) copy.put("type", rawType.uppercase())
        copy.optJSONObject("properties")?.let { props ->
            val keys = props.keys()
            val updated = JSONObject()
            while (keys.hasNext()) {
                val k = keys.next()
                val child = props.optJSONObject(k)
                updated.put(k, if (child != null) uppercaseSchemaTypes(child) else props.get(k))
            }
            copy.put("properties", updated)
        }
        return copy
    }

    private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

    companion object {
        private const val BASE_URL = "https://generativelanguage.googleapis.com/v1beta"
    }
}
