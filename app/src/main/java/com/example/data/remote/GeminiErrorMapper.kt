package com.example.data.remote

import com.example.data.model.QuotaErrorCategory
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import org.json.JSONObject
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.util.Calendar
import java.util.TimeZone

data class MappedGeminiError(
    val httpCode: Int?,
    val category: QuotaErrorCategory,
    val label: String,
    val detail: String,
    val cooldownUntilMs: Long? = null,
    val parsedLimitValue: Int? = null,
    val parsedMetricKind: String? = null, // "rpm" | "rpd" | "tpm"
)

object GeminiErrorMapper {
    const val LABEL_RATE_LIMITED_MINUTE = "rate limited (per-minute)"
    const val LABEL_DAILY_QUOTA_EXHAUSTED = "daily quota exhausted"
    const val LABEL_BILLING_OR_QUOTA_403 = "project quota or billing issue"
    const val LABEL_TRANSIENT_SERVER = "transient server error — retry"
    const val LABEL_INVALID_KEY_OR_API = "project key invalid or API disabled"
    const val LABEL_UNKNOWN = "unknown error — see logs"

    private val RETRY_DELAY_SECONDS_REGEX = Regex("([0-9]+(?:\\.[0-9]+)?)\\s*s", RegexOption.IGNORE_CASE)
    private val HTTP_CODE_REGEX = Regex("\\b(400|401|403|404|429|500|502|503|504)\\b")

    fun nextMinuteResetMs(nowMs: Long = System.currentTimeMillis()): Long {
        return ((nowMs / 60_000L) + 1L) * 60_000L
    }

    fun nextUtcMidnightMs(nowMs: Long = System.currentTimeMillis()): Long {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            timeInMillis = nowMs
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.DAY_OF_MONTH, 1)
        }
        return cal.timeInMillis
    }

    fun currentUtcDayKey(nowMs: Long = System.currentTimeMillis()): String {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            timeInMillis = nowMs
        }
        val y = cal.get(Calendar.YEAR)
        val m = cal.get(Calendar.MONTH) + 1
        val d = cal.get(Calendar.DAY_OF_MONTH)
        return "%04d-%02d-%02d".format(y, m, d)
    }

    fun mapHttpError(
        httpCode: Int,
        responseBody: String,
        retryAfterHeader: String? = null,
        secretToRedact: String? = null,
        nowMs: Long = System.currentTimeMillis(),
    ): MappedGeminiError {
        val parsed = parseGeminiErrorBody(responseBody)
        val safeMessage = redactSecret(parsed.message.ifBlank { responseBody.take(300) }, secretToRedact)
        val combined = "${parsed.status} ${parsed.quotaId} ${parsed.quotaMetric} $safeMessage".lowercase()

        return when (httpCode) {
            429 -> {
                val isDaily = "perday" in combined ||
                    "per day" in combined ||
                    "requests_per_day" in combined ||
                    "rpd" in combined ||
                    "daily" in combined
                val metricKind = when {
                    isDaily -> "rpd"
                    "token" in combined || "tpm" in combined -> "tpm"
                    else -> "rpm"
                }
                if (isDaily) {
                    MappedGeminiError(
                        httpCode = 429,
                        category = QuotaErrorCategory.DAILY_QUOTA_EXHAUSTED,
                        label = LABEL_DAILY_QUOTA_EXHAUSTED,
                        detail = safeMessage.ifBlank {
                            "Daily quota exhausted. Resets at next UTC midnight (note: Google RPD officially resets midnight Pacific Time)."
                        },
                        cooldownUntilMs = nextUtcMidnightMs(nowMs),
                        parsedLimitValue = parsed.quotaValue,
                        parsedMetricKind = metricKind,
                    )
                } else {
                    val delayMs = parseRetryDelayMs(parsed.retryDelay)
                        ?: parseRetryDelayMs(retryAfterHeader)
                        ?: (nextMinuteResetMs(nowMs) - nowMs).coerceAtLeast(10_000L)
                    MappedGeminiError(
                        httpCode = 429,
                        category = QuotaErrorCategory.RATE_LIMITED_MINUTE,
                        label = LABEL_RATE_LIMITED_MINUTE,
                        detail = safeMessage.ifBlank { "Per-minute rate limit hit. Wait for cooldown before retrying." },
                        cooldownUntilMs = nowMs + delayMs,
                        parsedLimitValue = parsed.quotaValue,
                        parsedMetricKind = metricKind,
                    )
                }
            }

            403 -> {
                val isQuotaOrBilling = listOf("quota", "billing", "limit", "tier", "suspended", "exceeded", "delinquent")
                    .any { it in combined }
                if (isQuotaOrBilling) {
                    MappedGeminiError(
                        httpCode = 403,
                        category = QuotaErrorCategory.BILLING_OR_QUOTA_403,
                        label = LABEL_BILLING_OR_QUOTA_403,
                        detail = safeMessage.ifBlank { "Project quota or billing issue detected (HTTP 403)." },
                        cooldownUntilMs = nextUtcMidnightMs(nowMs),
                    )
                } else {
                    MappedGeminiError(
                        httpCode = 403,
                        category = QuotaErrorCategory.INVALID_KEY_OR_API,
                        label = LABEL_INVALID_KEY_OR_API,
                        detail = safeMessage.ifBlank { "API key restricted or Generative Language API disabled (HTTP 403)." },
                    )
                }
            }

            500, 502, 503, 504 -> MappedGeminiError(
                httpCode = httpCode,
                category = QuotaErrorCategory.TRANSIENT_SERVER_ERROR,
                label = LABEL_TRANSIENT_SERVER,
                detail = safeMessage.ifBlank { "Upstream Gemini server error (HTTP $httpCode). Safe to retry manually." },
            )

            400, 401 -> MappedGeminiError(
                httpCode = httpCode,
                category = QuotaErrorCategory.INVALID_KEY_OR_API,
                label = LABEL_INVALID_KEY_OR_API,
                detail = safeMessage.ifBlank { "Invalid API key, malformed request, or API disabled (HTTP $httpCode)." },
            )

            else -> MappedGeminiError(
                httpCode = httpCode,
                category = QuotaErrorCategory.UNKNOWN_ERROR,
                label = LABEL_UNKNOWN,
                detail = safeMessage.ifBlank { "Unexpected HTTP $httpCode from Gemini API." },
            )
        }
    }

    fun mapThrowable(
        throwable: Throwable,
        secretToRedact: String? = null,
        nowMs: Long = System.currentTimeMillis(),
    ): MappedGeminiError {
        if (throwable is GeminiProjectHttpException) return throwable.mappedError
        if (throwable is SocketTimeoutException ||
            throwable is InterruptedIOException ||
            throwable is RequestTimeoutException
        ) {
            return MappedGeminiError(
                httpCode = 504,
                category = QuotaErrorCategory.TRANSIENT_SERVER_ERROR,
                label = LABEL_TRANSIENT_SERVER,
                detail = redactSecret(throwable.localizedMessage ?: "Request timed out.", secretToRedact),
            )
        }
        val msg = redactSecret(throwable.localizedMessage ?: throwable.javaClass.simpleName, secretToRedact)
        if (throwable is QuotaExceededException) {
            return mapHttpError(429, msg, secretToRedact = secretToRedact, nowMs = nowMs)
        }
        if (throwable is ServerException) {
            val code = HTTP_CODE_REGEX.find(msg)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 503
            return mapHttpError(code, msg, secretToRedact = secretToRedact, nowMs = nowMs)
        }
        val embeddedCode = HTTP_CODE_REGEX.find(msg)?.groupValues?.getOrNull(1)?.toIntOrNull()
        if (embeddedCode != null) {
            return mapHttpError(embeddedCode, msg, secretToRedact = secretToRedact, nowMs = nowMs)
        }
        return MappedGeminiError(
            httpCode = null,
            category = QuotaErrorCategory.UNKNOWN_ERROR,
            label = LABEL_UNKNOWN,
            detail = msg,
        )
    }

    fun redactSecret(text: String, secret: String?): String {
        if (secret.isNullOrBlank()) return text
        return text.replace(secret, "***")
    }

    private fun parseRetryDelayMs(raw: String?): Long? {
        val cleaned = raw?.trim().orEmpty()
        if (cleaned.isEmpty()) return null
        cleaned.toLongOrNull()?.let { seconds ->
            return (seconds * 1000L).coerceIn(1_000L, 3_600_000L)
        }
        val match = RETRY_DELAY_SECONDS_REGEX.find(cleaned) ?: return null
        val seconds = match.groupValues[1].toDoubleOrNull() ?: return null
        return (seconds * 1000.0).toLong().coerceIn(1_000L, 3_600_000L)
    }

    private data class ParsedErrorBody(
        val status: String = "",
        val message: String = "",
        val quotaId: String = "",
        val quotaMetric: String = "",
        val quotaValue: Int? = null,
        val retryDelay: String? = null,
    )

    private fun parseGeminiErrorBody(rawBody: String): ParsedErrorBody {
        if (rawBody.isBlank() || !rawBody.trimStart().startsWith("{")) {
            return ParsedErrorBody(message = rawBody.take(300))
        }
        return try {
            val root = JSONObject(rawBody)
            val err = root.optJSONObject("error") ?: return ParsedErrorBody(message = rawBody.take(300))
            val status = err.optString("status", "")
            val message = err.optString("message", "")
            var quotaId = ""
            var quotaMetric = ""
            var quotaValue: Int? = null
            var retryDelay: String? = null
            val details = err.optJSONArray("details")
            if (details != null) {
                for (i in 0 until details.length()) {
                    val d = details.optJSONObject(i) ?: continue
                    val type = d.optString("@type", "")
                    if (type.endsWith("QuotaFailure")) {
                        val violations = d.optJSONArray("violations")
                        val first = violations?.optJSONObject(0)
                        if (first != null) {
                            quotaId = first.optString("quotaId", "")
                            quotaMetric = first.optString("quotaMetric", "")
                            quotaValue = first.optString("quotaValue", "").toIntOrNull()
                        }
                    } else if (type.endsWith("RetryInfo")) {
                        retryDelay = d.optString("retryDelay", "").ifBlank { null }
                    }
                }
            }
            ParsedErrorBody(status, message, quotaId, quotaMetric, quotaValue, retryDelay)
        } catch (_: Exception) {
            ParsedErrorBody(message = rawBody.take(300))
        }
    }
}

class GeminiProjectHttpException(
    val projectId: String,
    val mappedError: MappedGeminiError,
) : Exception("[${mappedError.httpCode ?: "ERR"}] ${mappedError.label}: ${mappedError.detail}")
