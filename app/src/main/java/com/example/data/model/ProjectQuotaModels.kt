package com.example.data.model

enum class ProjectTier(val label: String) {
    FREE_TIER("FREE_TIER"),
    PAYG_TIER("PAYG_TIER"),
}

enum class ProjectHealthStatus(val badge: String) {
    HEALTHY("healthy"),
    NEAR_LIMIT("near-limit"),
    EXHAUSTED("exhausted"),
    ERROR("error"),
    DISABLED("disabled"),
}

enum class QuotaErrorCategory {
    NONE,
    RATE_LIMITED_MINUTE,
    DAILY_QUOTA_EXHAUSTED,
    BILLING_OR_QUOTA_403,
    TRANSIENT_SERVER_ERROR,
    INVALID_KEY_OR_API,
    UNKNOWN_ERROR,
}

/**
 * UI-safe metadata record for a registered Gemini Google Cloud project.
 * NEVER stores or exposes raw API keys — only [maskedKeyLast4] and [hasStoredKey].
 */
data class GeminiProjectEntry(
    val id: String,
    val label: String,
    val tier: ProjectTier = ProjectTier.FREE_TIER,
    val enabled: Boolean = true,
    val isBuiltIn: Boolean = false,
    val maskedKeyLast4: String = "",
    val hasStoredKey: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis(),
    val rpmUsed: Int = 0,
    val rpmLimit: Int? = null,
    val rpdUsed: Int = 0,
    val rpdLimit: Int? = null,
    val tpmUsed: Int = 0,
    val tpmLimit: Int? = null,
    val headerRateLimitInfo: String = HEADER_QUOTA_NOT_EXPOSED,
    val lastRefreshAtMs: Long? = null,
    val nextMinuteResetAtMs: Long = 0L,
    val nextUtcMidnightResetAtMs: Long = 0L,
    val lastErrorCode: Int? = null,
    val lastErrorCategory: QuotaErrorCategory = QuotaErrorCategory.NONE,
    val lastErrorLabel: String = "",
    val lastErrorDetail: String = "",
    val cooldownUntilMs: Long? = null,
) {
    fun isInCooldown(nowMs: Long = System.currentTimeMillis()): Boolean {
        val until = cooldownUntilMs ?: return false
        return until > nowMs
    }

    fun remainingCooldownSeconds(nowMs: Long = System.currentTimeMillis()): Long {
        val until = cooldownUntilMs ?: return 0L
        return ((until - nowMs).coerceAtLeast(0L) + 999L) / 1000L
    }

    val rpmRatio: Float?
        get() = rpmLimit?.takeIf { it > 0 }?.let { (rpmUsed.toFloat() / it.toFloat()).coerceIn(0f, 1f) }

    val rpdRatio: Float?
        get() = rpdLimit?.takeIf { it > 0 }?.let { (rpdUsed.toFloat() / it.toFloat()).coerceIn(0f, 1f) }

    val tpmRatio: Float?
        get() = tpmLimit?.takeIf { it > 0 }?.let { (tpmUsed.toFloat() / it.toFloat()).coerceIn(0f, 1f) }

    fun isExhausted(nowMs: Long = System.currentTimeMillis()): Boolean {
        if (!enabled) return false
        val rpmHit = rpmLimit?.let { it > 0 && rpmUsed >= it } == true
        val rpdHit = rpdLimit?.let { it > 0 && rpdUsed >= it } == true
        val cooldownExhausted = isInCooldown(nowMs) && (
            lastErrorCategory == QuotaErrorCategory.RATE_LIMITED_MINUTE ||
                lastErrorCategory == QuotaErrorCategory.DAILY_QUOTA_EXHAUSTED ||
                lastErrorCategory == QuotaErrorCategory.BILLING_OR_QUOTA_403
            )
        return rpmHit || rpdHit || cooldownExhausted
    }

    fun isNearLimit(nowMs: Long = System.currentTimeMillis()): Boolean {
        if (!enabled || isExhausted(nowMs)) return false
        val rpmNear = rpmRatio?.let { it > 0.8f } == true
        val rpdNear = rpdRatio?.let { it > 0.8f } == true
        return rpmNear || rpdNear
    }

    fun healthStatus(nowMs: Long = System.currentTimeMillis()): ProjectHealthStatus {
        if (!enabled) return ProjectHealthStatus.DISABLED
        if (isExhausted(nowMs)) return ProjectHealthStatus.EXHAUSTED
        if (lastErrorCategory == QuotaErrorCategory.INVALID_KEY_OR_API ||
            lastErrorCategory == QuotaErrorCategory.TRANSIENT_SERVER_ERROR ||
            lastErrorCategory == QuotaErrorCategory.UNKNOWN_ERROR
        ) {
            return ProjectHealthStatus.ERROR
        }
        if (isNearLimit(nowMs)) return ProjectHealthStatus.NEAR_LIMIT
        return ProjectHealthStatus.HEALTHY
    }

    companion object {
        const val BUILT_IN_PROJECT_ID = "builtin_firebase_ai"
        const val HEADER_QUOTA_NOT_EXPOSED =
            "Not exposed in Gemini REST headers; tracking local usageMetadata + optional manual limits."
    }
}
