package com.example.data.local

import android.content.Context
import com.example.data.model.GeminiProjectEntry
import com.example.data.model.ProjectTier
import com.example.data.model.QuotaErrorCategory
import com.example.data.remote.GeminiErrorMapper
import com.example.data.remote.MappedGeminiError
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Local registry for Gemini projects and per-project rolling usage telemetry.
 *
 * Strictly MANUAL selection only:
 * - Active project ONLY changes when the operator calls [setActiveProject] from the UI
 *   (or reverts to the built-in entry if the active custom entry is explicitly deleted).
 * - NEVER rotates keys or switches projects automatically on errors or quota exhaustion.
 * - API keys are stored exclusively inside [ApiKeyVault] (AndroidKeyStore AES-256-GCM).
 */
data class BulkImportResult(
    val added: Int,
    val skippedDuplicates: Int,
    val skippedInvalid: Int,
    val skippedLimit: Int,
    val totalCount: Int,
)

class ProjectQuotaRegistry(
    context: Context,
    private val keyVault: ApiKeyVault = AndroidKeystoreApiKeyVault(context),
) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private var lastAlertLevelByProject = mutableMapOf<String, String>()

    private class MutableUsageBucket(
        val minuteRequestTimestamps: MutableList<Long> = mutableListOf(),
        val minuteTokenEvents: MutableList<Pair<Long, Int>> = mutableListOf(),
        var utcDayKey: String = GeminiErrorMapper.currentUtcDayKey(),
        var rpdUsed: Int = 0,
    )

    private val lock = Any()
    private val rawEntries = mutableListOf<GeminiProjectEntry>()
    private val usageBuckets = mutableMapOf<String, MutableUsageBucket>()

    private val _projectsFlow = MutableStateFlow<List<GeminiProjectEntry>>(emptyList())
    val projectsFlow: StateFlow<List<GeminiProjectEntry>> = _projectsFlow.asStateFlow()

    private val _activeProjectIdFlow = MutableStateFlow(GeminiProjectEntry.BUILT_IN_PROJECT_ID)
    val activeProjectIdFlow: StateFlow<String> = _activeProjectIdFlow.asStateFlow()

    private val _lastRefreshAtMsFlow = MutableStateFlow<Long?>(null)
    val lastRefreshAtMsFlow: StateFlow<Long?> = _lastRefreshAtMsFlow.asStateFlow()

    init {
        loadFromDisk()
        publishLocked()
    }

    fun getActiveProject(): GeminiProjectEntry {
        synchronized(lock) {
            pruneWindowsLocked(System.currentTimeMillis())
            val activeId = _activeProjectIdFlow.value
            return rawEntries.firstOrNull { it.id == activeId }
                ?: rawEntries.first { it.isBuiltIn }
        }
    }

    fun getProjectById(projectId: String): GeminiProjectEntry? {
        synchronized(lock) {
            pruneWindowsLocked(System.currentTimeMillis())
            return rawEntries.firstOrNull { it.id == projectId }
        }
    }

    fun getDecryptedApiKey(projectId: String): String? {
        return runCatching { keyVault.getKey(projectId) }.getOrNull()
    }

    fun addProject(
        label: String,
        rawApiKey: String,
        tier: ProjectTier,
        rpmLimit: Int?,
        rpdLimit: Int?,
        tpmLimit: Int?,
    ): Result<GeminiProjectEntry> = runCatching {
        val cleanLabel = label.trim()
        val cleanKey = rawApiKey.trim()
        require(cleanLabel.isNotEmpty()) { "Project label is required." }
        require(cleanKey.isNotEmpty()) { "API key is required." }
        synchronized(lock) {
            val customCount = rawEntries.count { !it.isBuiltIn }
            require(customCount < MAX_PROJECTS) { "Đã đạt giới hạn tối đa $MAX_PROJECTS API key Gemini." }
        }

        val id = "proj_${UUID.randomUUID().toString().take(8)}"
        keyVault.putKey(id, cleanKey)
        val now = System.currentTimeMillis()
        val entry = GeminiProjectEntry(
            id = id,
            label = cleanLabel,
            tier = tier,
            enabled = true,
            isBuiltIn = false,
            maskedKeyLast4 = AndroidKeystoreApiKeyVault.maskKeyLast4(cleanKey),
            hasStoredKey = true,
            createdAtMs = now,
            rpmLimit = rpmLimit?.takeIf { it > 0 },
            rpdLimit = rpdLimit?.takeIf { it > 0 },
            tpmLimit = tpmLimit?.takeIf { it > 0 },
            nextMinuteResetAtMs = GeminiErrorMapper.nextMinuteResetMs(now),
            nextUtcMidnightResetAtMs = GeminiErrorMapper.nextUtcMidnightMs(now),
        )
        synchronized(lock) {
            rawEntries += entry
            usageBuckets[id] = MutableUsageBucket(utcDayKey = GeminiErrorMapper.currentUtcDayKey(now))
            saveToDiskLocked()
            publishLocked(now)
        }
        entry
    }

    /**
     * Bulk-imports up to [MAX_PROJECTS] (500) Gemini API keys into AndroidKeyStore.
     * Supports one entry per line: `AIza...` or `Label|AIza...` or comma/semicolon separated.
     * Strictly stores keys for manual operator switching — NEVER auto-rotates keys.
     */
    fun bulkAddProjects(
        rawList: String,
        tier: ProjectTier,
        rpmLimit: Int?,
        rpdLimit: Int?,
        tpmLimit: Int?,
    ): BulkImportResult {
        val lines = rawList
            .split(Regex("[\\r\\n,;]+"))
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }

        val existingKeys = mutableSetOf<String>()
        synchronized(lock) {
            rawEntries.filter { !it.isBuiltIn }.forEach { e ->
                runCatching { keyVault.getKey(e.id) }.getOrNull()?.let { existingKeys.add(it.trim()) }
            }
        }

        val now = System.currentTimeMillis()
        var added = 0
        var skippedDuplicates = 0
        var skippedInvalid = 0
        var skippedLimit = 0

        val newEntries = mutableListOf<GeminiProjectEntry>()
        var customCount: Int
        synchronized(lock) {
            customCount = rawEntries.count { !it.isBuiltIn }
        }

        for (line in lines) {
            val parts = line.split("|").map { it.trim() }
            val label: String
            val rawKey: String
            if (parts.size >= 2 && parts[1].isNotEmpty()) {
                label = parts[0].ifBlank { "Key ${customCount + added + 1}" }.take(64)
                rawKey = parts[1]
            } else {
                label = "Key ${customCount + added + 1}"
                rawKey = line
            }
            if (rawKey.length < 16) {
                skippedInvalid += 1
                continue
            }
            if (!existingKeys.add(rawKey)) {
                skippedDuplicates += 1
                continue
            }
            if (customCount + added >= MAX_PROJECTS) {
                skippedLimit += 1
                continue
            }

            val id = "proj_${UUID.randomUUID().toString().take(8)}"
            keyVault.putKey(id, rawKey)
            newEntries += GeminiProjectEntry(
                id = id,
                label = label,
                tier = tier,
                enabled = true,
                isBuiltIn = false,
                maskedKeyLast4 = AndroidKeystoreApiKeyVault.maskKeyLast4(rawKey),
                hasStoredKey = true,
                createdAtMs = now,
                rpmLimit = rpmLimit?.takeIf { it > 0 },
                rpdLimit = rpdLimit?.takeIf { it > 0 },
                tpmLimit = tpmLimit?.takeIf { it > 0 },
                nextMinuteResetAtMs = GeminiErrorMapper.nextMinuteResetMs(now),
                nextUtcMidnightResetAtMs = GeminiErrorMapper.nextUtcMidnightMs(now),
            )
            added += 1
        }

        val total: Int
        synchronized(lock) {
            newEntries.forEach { entry ->
                rawEntries += entry
                usageBuckets[entry.id] = MutableUsageBucket(utcDayKey = GeminiErrorMapper.currentUtcDayKey(now))
            }
            if (newEntries.isNotEmpty()) {
                saveToDiskLocked()
                publishLocked(now)
            }
            total = rawEntries.count { !it.isBuiltIn }
        }
        return BulkImportResult(
            added = added,
            skippedDuplicates = skippedDuplicates,
            skippedInvalid = skippedInvalid,
            skippedLimit = skippedLimit,
            totalCount = total,
        )
    }

    fun updateProject(
        projectId: String,
        label: String,
        tier: ProjectTier,
        enabled: Boolean,
        rpmLimit: Int?,
        rpdLimit: Int?,
        tpmLimit: Int?,
        replacementApiKey: String? = null,
    ): Result<GeminiProjectEntry> = runCatching {
        val cleanLabel = label.trim()
        require(cleanLabel.isNotEmpty()) { "Project label is required." }

        val cleanedReplacement = replacementApiKey?.trim().orEmpty()
        var newMasked: String? = null
        if (cleanedReplacement.isNotEmpty()) {
            val existing = getProjectById(projectId)
                ?: throw IllegalArgumentException("Project not found.")
            require(!existing.isBuiltIn) { "Built-in Firebase project does not accept an API key." }
            keyVault.putKey(projectId, cleanedReplacement)
            newMasked = AndroidKeystoreApiKeyVault.maskKeyLast4(cleanedReplacement)
        }

        synchronized(lock) {
            val idx = rawEntries.indexOfFirst { it.id == projectId }
            if (idx < 0) throw IllegalArgumentException("Project not found.")
            val current = rawEntries[idx]
            val updated = current.copy(
                label = cleanLabel,
                tier = tier,
                enabled = if (current.isBuiltIn) enabled else enabled,
                maskedKeyLast4 = newMasked ?: current.maskedKeyLast4,
                hasStoredKey = if (newMasked != null) true else current.hasStoredKey,
                rpmLimit = rpmLimit?.takeIf { it > 0 },
                rpdLimit = rpdLimit?.takeIf { it > 0 },
                tpmLimit = tpmLimit?.takeIf { it > 0 },
            )
            rawEntries[idx] = updated
            saveToDiskLocked()
            publishLocked()
            updated
        }
    }

    fun setProjectEnabled(projectId: String, enabled: Boolean) {
        synchronized(lock) {
            val idx = rawEntries.indexOfFirst { it.id == projectId }
            if (idx < 0) return
            rawEntries[idx] = rawEntries[idx].copy(enabled = enabled)
            saveToDiskLocked()
            publishLocked()
        }
    }

    fun removeProject(projectId: String): Boolean {
        if (projectId == GeminiProjectEntry.BUILT_IN_PROJECT_ID) return false
        runCatching { keyVault.removeKey(projectId) }
        synchronized(lock) {
            val removed = rawEntries.removeAll { it.id == projectId }
            usageBuckets.remove(projectId)
            if (removed && _activeProjectIdFlow.value == projectId) {
                _activeProjectIdFlow.value = GeminiProjectEntry.BUILT_IN_PROJECT_ID
            }
            if (removed) {
                saveToDiskLocked()
                publishLocked()
            }
            return removed
        }
    }

    /**
     * Manual operator switch ONLY. Throws if project does not exist or is disabled.
     */
    fun setActiveProject(projectId: String): Result<GeminiProjectEntry> = runCatching {
        synchronized(lock) {
            val entry = rawEntries.firstOrNull { it.id == projectId }
                ?: throw IllegalArgumentException("Project not found.")
            require(entry.enabled) { "Enable this project before setting it active." }
            _activeProjectIdFlow.value = entry.id
            saveToDiskLocked()
            publishLocked()
            entry
        }
    }

    fun recordSuccess(
        projectId: String,
        totalTokens: Int,
        headerRateLimitInfo: String,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        synchronized(lock) {
            val idx = rawEntries.indexOfFirst { it.id == projectId }
            if (idx < 0) return
            val bucket = usageBuckets.getOrPut(projectId) {
                MutableUsageBucket(utcDayKey = GeminiErrorMapper.currentUtcDayKey(nowMs))
            }
            rollBucketIfNeeded(bucket, nowMs)
            bucket.minuteRequestTimestamps += nowMs
            if (totalTokens > 0) {
                bucket.minuteTokenEvents += (nowMs to totalTokens)
            }
            bucket.rpdUsed += 1

            val current = rawEntries[idx]
            rawEntries[idx] = current.copy(
                headerRateLimitInfo = headerRateLimitInfo,
                lastRefreshAtMs = nowMs,
                lastErrorCode = null,
                lastErrorCategory = QuotaErrorCategory.NONE,
                lastErrorLabel = "",
                lastErrorDetail = "",
                cooldownUntilMs = null,
            )
            saveToDiskLocked()
            publishLocked(nowMs)
        }
    }

    fun recordError(
        projectId: String,
        mappedError: MappedGeminiError,
        headerRateLimitInfo: String? = null,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        synchronized(lock) {
            val idx = rawEntries.indexOfFirst { it.id == projectId }
            if (idx < 0) return
            val current = rawEntries[idx]
            val updatedRpmLimit = if (mappedError.parsedMetricKind == "rpm" && mappedError.parsedLimitValue != null) {
                mappedError.parsedLimitValue
            } else current.rpmLimit
            val updatedRpdLimit = if (mappedError.parsedMetricKind == "rpd" && mappedError.parsedLimitValue != null) {
                mappedError.parsedLimitValue
            } else current.rpdLimit
            val updatedTpmLimit = if (mappedError.parsedMetricKind == "tpm" && mappedError.parsedLimitValue != null) {
                mappedError.parsedLimitValue
            } else current.tpmLimit

            rawEntries[idx] = current.copy(
                rpmLimit = updatedRpmLimit,
                rpdLimit = updatedRpdLimit,
                tpmLimit = updatedTpmLimit,
                headerRateLimitInfo = headerRateLimitInfo ?: current.headerRateLimitInfo,
                lastRefreshAtMs = nowMs,
                lastErrorCode = mappedError.httpCode,
                lastErrorCategory = mappedError.category,
                lastErrorLabel = mappedError.label,
                lastErrorDetail = mappedError.detail.take(320),
                cooldownUntilMs = mappedError.cooldownUntilMs ?: current.cooldownUntilMs?.takeIf { it > nowMs },
            )
            saveToDiskLocked()
            publishLocked(nowMs)
        }
    }

    fun recordHeaderCheck(
        projectId: String,
        headerRateLimitInfo: String,
        mappedError: MappedGeminiError?,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        synchronized(lock) {
            val idx = rawEntries.indexOfFirst { it.id == projectId }
            if (idx < 0) return
            val current = rawEntries[idx]
            rawEntries[idx] = if (mappedError == null) {
                val keepCooldown = current.cooldownUntilMs?.takeIf { it > nowMs }
                current.copy(
                    headerRateLimitInfo = headerRateLimitInfo,
                    lastRefreshAtMs = nowMs,
                    lastErrorCode = if (keepCooldown != null) current.lastErrorCode else null,
                    lastErrorCategory = if (keepCooldown != null) current.lastErrorCategory else QuotaErrorCategory.NONE,
                    lastErrorLabel = if (keepCooldown != null) current.lastErrorLabel else "",
                    lastErrorDetail = if (keepCooldown != null) current.lastErrorDetail else "",
                    cooldownUntilMs = keepCooldown,
                )
            } else {
                current.copy(
                    headerRateLimitInfo = headerRateLimitInfo,
                    lastRefreshAtMs = nowMs,
                    lastErrorCode = mappedError.httpCode,
                    lastErrorCategory = mappedError.category,
                    lastErrorLabel = mappedError.label,
                    lastErrorDetail = mappedError.detail.take(320),
                    cooldownUntilMs = mappedError.cooldownUntilMs ?: current.cooldownUntilMs?.takeIf { it > nowMs },
                )
            }
            _lastRefreshAtMsFlow.value = nowMs
            saveToDiskLocked()
            publishLocked(nowMs)
        }
    }

    fun markRefreshedNow(nowMs: Long = System.currentTimeMillis()) {
        synchronized(lock) {
            _lastRefreshAtMsFlow.value = nowMs
            saveToDiskLocked()
            publishLocked(nowMs)
        }
    }

    private fun rollBucketIfNeeded(bucket: MutableUsageBucket, nowMs: Long) {
        val minuteCutoff = nowMs - 60_000L
        bucket.minuteRequestTimestamps.removeAll { it < minuteCutoff }
        bucket.minuteTokenEvents.removeAll { it.first < minuteCutoff }
        val todayKey = GeminiErrorMapper.currentUtcDayKey(nowMs)
        if (bucket.utcDayKey != todayKey) {
            bucket.utcDayKey = todayKey
            bucket.rpdUsed = 0
        }
    }

    private fun pruneWindowsLocked(nowMs: Long) {
        val nextMinute = GeminiErrorMapper.nextMinuteResetMs(nowMs)
        val nextMidnight = GeminiErrorMapper.nextUtcMidnightMs(nowMs)
        for (i in rawEntries.indices) {
            val e = rawEntries[i]
            val bucket = usageBuckets.getOrPut(e.id) {
                MutableUsageBucket(utcDayKey = GeminiErrorMapper.currentUtcDayKey(nowMs))
            }
            rollBucketIfNeeded(bucket, nowMs)
            val cooldownExpired = e.cooldownUntilMs != null && e.cooldownUntilMs <= nowMs
            rawEntries[i] = e.copy(
                rpmUsed = bucket.minuteRequestTimestamps.size,
                tpmUsed = bucket.minuteTokenEvents.sumOf { it.second },
                rpdUsed = bucket.rpdUsed,
                nextMinuteResetAtMs = nextMinute,
                nextUtcMidnightResetAtMs = nextMidnight,
                cooldownUntilMs = if (cooldownExpired) null else e.cooldownUntilMs,
                lastErrorCategory = if (cooldownExpired &&
                    (e.lastErrorCategory == QuotaErrorCategory.RATE_LIMITED_MINUTE ||
                        e.lastErrorCategory == QuotaErrorCategory.DAILY_QUOTA_EXHAUSTED ||
                        e.lastErrorCategory == QuotaErrorCategory.BILLING_OR_QUOTA_403)
                ) QuotaErrorCategory.NONE else e.lastErrorCategory,
                lastErrorLabel = if (cooldownExpired &&
                    (e.lastErrorCategory == QuotaErrorCategory.RATE_LIMITED_MINUTE ||
                        e.lastErrorCategory == QuotaErrorCategory.DAILY_QUOTA_EXHAUSTED ||
                        e.lastErrorCategory == QuotaErrorCategory.BILLING_OR_QUOTA_403)
                ) "" else e.lastErrorLabel,
            )
        }
    }

    fun setQuotaAlertsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_QUOTA_ALERTS_ENABLED, enabled).apply()
    }

    private fun checkActiveProjectAlertLocked(nowMs: Long) {
        if (!prefs.getBoolean(KEY_QUOTA_ALERTS_ENABLED, true)) return
        val active = rawEntries.firstOrNull { it.id == _activeProjectIdFlow.value } ?: return
        val level = when {
            active.isExhausted(nowMs) -> "exhausted"
            active.isNearLimit(nowMs) -> "near_limit"
            else -> "ok"
        }
        val prev = lastAlertLevelByProject[active.id] ?: "ok"
        lastAlertLevelByProject[active.id] = level
        if (level == prev || level == "ok") return

        if (level == "exhausted") {
            val detail = active.lastErrorLabel.ifBlank { "Đã đạt 100% hạn mức RPM/RPD" }
            com.example.service.QuotaAlertNotifier.notifyExhausted(appContext, active.label, detail)
        } else if (level == "near_limit") {
            com.example.service.QuotaAlertNotifier.notifyNearLimit(
                appContext,
                active.label,
                "Đã vượt 80% hạn mức RPM/RPD ước tính",
            )
        }
    }

    private fun publishLocked(nowMs: Long = System.currentTimeMillis()) {
        pruneWindowsLocked(nowMs)
        _projectsFlow.value = rawEntries.toList()
        checkActiveProjectAlertLocked(nowMs)
    }

    private fun loadFromDisk() {
        val now = System.currentTimeMillis()
        val activeId = prefs.getString(KEY_ACTIVE_PROJECT_ID, GeminiProjectEntry.BUILT_IN_PROJECT_ID)
            ?.takeIf { it.isNotBlank() } ?: GeminiProjectEntry.BUILT_IN_PROJECT_ID
        val lastRefresh = prefs.getLong(KEY_LAST_REFRESH_MS, 0L).takeIf { it > 0L }
        _lastRefreshAtMsFlow.value = lastRefresh

        val rawJson = prefs.getString(KEY_PROJECTS_JSON, null)
        if (!rawJson.isNullOrBlank()) {
            runCatching {
                val arr = JSONArray(rawJson)
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val id = obj.getString("id")
                    val isBuiltIn = obj.optBoolean("isBuiltIn", id == GeminiProjectEntry.BUILT_IN_PROJECT_ID)
                    val entry = GeminiProjectEntry(
                        id = id,
                        label = obj.optString("label", if (isBuiltIn) "Built-in Firebase AI" else "Gemini Project"),
                        tier = runCatching {
                            ProjectTier.valueOf(obj.optString("tier", ProjectTier.FREE_TIER.name))
                        }.getOrDefault(ProjectTier.FREE_TIER),
                        enabled = obj.optBoolean("enabled", true),
                        isBuiltIn = isBuiltIn,
                        maskedKeyLast4 = obj.optString("maskedKeyLast4", if (isBuiltIn) "App Check" else "••••"),
                        hasStoredKey = if (isBuiltIn) false else keyVault.hasKey(id),
                        createdAtMs = obj.optLong("createdAtMs", now),
                        rpmLimit = obj.optInt("rpmLimit", -1).takeIf { it > 0 },
                        rpdLimit = obj.optInt("rpdLimit", -1).takeIf { it > 0 },
                        tpmLimit = obj.optInt("tpmLimit", -1).takeIf { it > 0 },
                        headerRateLimitInfo = obj.optString("headerRateLimitInfo", GeminiProjectEntry.HEADER_QUOTA_NOT_EXPOSED),
                        lastRefreshAtMs = obj.optLong("lastRefreshAtMs", 0L).takeIf { it > 0L },
                        lastErrorCode = obj.optInt("lastErrorCode", -1).takeIf { it > 0 },
                        lastErrorCategory = runCatching {
                            QuotaErrorCategory.valueOf(obj.optString("lastErrorCategory", QuotaErrorCategory.NONE.name))
                        }.getOrDefault(QuotaErrorCategory.NONE),
                        lastErrorLabel = obj.optString("lastErrorLabel", ""),
                        lastErrorDetail = obj.optString("lastErrorDetail", ""),
                        cooldownUntilMs = obj.optLong("cooldownUntilMs", 0L).takeIf { it > 0L },
                    )
                    rawEntries += entry
                    usageBuckets[id] = MutableUsageBucket(
                        utcDayKey = obj.optString("utcDayKey", GeminiErrorMapper.currentUtcDayKey(now)),
                        rpdUsed = obj.optInt("rpdUsed", 0),
                    )
                }
            }
        }

        if (rawEntries.none { it.isBuiltIn }) {
            rawEntries.add(0, defaultBuiltInEntry(now))
            usageBuckets[GeminiProjectEntry.BUILT_IN_PROJECT_ID] =
                MutableUsageBucket(utcDayKey = GeminiErrorMapper.currentUtcDayKey(now))
        }

        _activeProjectIdFlow.value = if (rawEntries.any { it.id == activeId }) {
            activeId
        } else {
            GeminiProjectEntry.BUILT_IN_PROJECT_ID
        }
    }

    private fun saveToDiskLocked() {
        val arr = JSONArray()
        rawEntries.forEach { e ->
            val bucket = usageBuckets[e.id]
            arr.put(
                JSONObject().apply {
                    put("id", e.id)
                    put("label", e.label)
                    put("tier", e.tier.name)
                    put("enabled", e.enabled)
                    put("isBuiltIn", e.isBuiltIn)
                    put("maskedKeyLast4", e.maskedKeyLast4)
                    put("createdAtMs", e.createdAtMs)
                    put("rpmLimit", e.rpmLimit ?: -1)
                    put("rpdLimit", e.rpdLimit ?: -1)
                    put("tpmLimit", e.tpmLimit ?: -1)
                    put("headerRateLimitInfo", e.headerRateLimitInfo)
                    put("lastRefreshAtMs", e.lastRefreshAtMs ?: 0L)
                    put("lastErrorCode", e.lastErrorCode ?: -1)
                    put("lastErrorCategory", e.lastErrorCategory.name)
                    put("lastErrorLabel", e.lastErrorLabel)
                    put("lastErrorDetail", e.lastErrorDetail)
                    put("cooldownUntilMs", e.cooldownUntilMs ?: 0L)
                    put("utcDayKey", bucket?.utcDayKey ?: GeminiErrorMapper.currentUtcDayKey())
                    put("rpdUsed", bucket?.rpdUsed ?: 0)
                }
            )
        }
        prefs.edit()
            .putString(KEY_PROJECTS_JSON, arr.toString())
            .putString(KEY_ACTIVE_PROJECT_ID, _activeProjectIdFlow.value)
            .putLong(KEY_LAST_REFRESH_MS, _lastRefreshAtMsFlow.value ?: 0L)
            .apply()
    }

    private fun defaultBuiltInEntry(nowMs: Long): GeminiProjectEntry = GeminiProjectEntry(
        id = GeminiProjectEntry.BUILT_IN_PROJECT_ID,
        label = "Built-in Firebase AI",
        tier = ProjectTier.FREE_TIER,
        enabled = true,
        isBuiltIn = true,
        maskedKeyLast4 = "App Check",
        hasStoredKey = false,
        createdAtMs = nowMs,
        headerRateLimitInfo = "Firebase AI Logic (App Check) — quota headers not exposed; tracking local usage.",
        nextMinuteResetAtMs = GeminiErrorMapper.nextMinuteResetMs(nowMs),
        nextUtcMidnightResetAtMs = GeminiErrorMapper.nextUtcMidnightMs(nowMs),
    )

    companion object {
        const val MAX_PROJECTS = 500
        private const val PREFS_NAME = "amen_project_registry"
        private const val KEY_PROJECTS_JSON = "projects_json"
        private const val KEY_ACTIVE_PROJECT_ID = "active_project_id"
        private const val KEY_LAST_REFRESH_MS = "last_refresh_ms"
        private const val KEY_QUOTA_ALERTS_ENABLED = "quota_alerts_enabled"
    }
}
