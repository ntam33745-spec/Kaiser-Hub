package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.DEFAULT_HEAVY_RUNTIMES
import com.example.data.model.DEFAULT_KAISER_SYSTEM_PROMPT
import com.example.data.model.HarnessConfig
import com.example.data.model.ProviderPreset
import com.example.data.model.ReasoningEffort
import com.example.data.model.TelegramBridgeConfig
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dshDataStore: DataStore<Preferences> by preferencesDataStore(name = "dsh_settings")

class SettingsStore(private val context: Context) {
    private object Keys {
        val GEMINI_PRIMARY = stringPreferencesKey("gemini_primary_model")
        val GEMINI_FALLBACK = stringPreferencesKey("gemini_fallback_model")
        val MAX_RETRIES = intPreferencesKey("max_retries")
        val AUTO_FAILOVER = booleanPreferencesKey("auto_failover")
        val MAX_TOOL_STEPS = intPreferencesKey("max_tool_steps")
        val TEMPERATURE = floatPreferencesKey("temperature")
        val REASONING_EFFORT = stringPreferencesKey("reasoning_effort")
        val ENABLE_TOOLS = booleanPreferencesKey("enable_tools")
        val THEME_MODE = stringPreferencesKey("theme_mode")

        // 3-tier Telegram + Cloud Runtime Bridge keys
        val TG_RENDER_URL = stringPreferencesKey("tg_render_base_url")
        val TG_BOT_TOKEN = stringPreferencesKey("tg_bot_token")
        val TG_BOT_USERNAME = stringPreferencesKey("tg_bot_username")
        val TG_LOCAL_USE_RUNTIME = booleanPreferencesKey("tg_local_use_runtime")
        val TG_SYSTEM_PROMPT = stringPreferencesKey("tg_system_prompt")
        val TG_NOTIFY_QUOTA_ALERT = booleanPreferencesKey("tg_notify_quota_alert")
        val TG_WEBHOOK_SECRET = stringPreferencesKey("tg_webhook_secret")
        val TG_CRON_SECRET = stringPreferencesKey("tg_cron_secret")
        val TG_ALLOWED_CHAT_ID = stringPreferencesKey("tg_allowed_chat_id")
        val TG_SKILL_MANIFEST_URL = stringPreferencesKey("tg_skill_manifest_url")
        val TG_GH_REPO = stringPreferencesKey("tg_gh_repo")
        val TG_GH_WORKFLOW = stringPreferencesKey("tg_gh_workflow")
        val TG_GH_BRANCH = stringPreferencesKey("tg_gh_branch")
        val TG_GH_DISPATCH_TOKEN = stringPreferencesKey("tg_gh_dispatch_token")
        val TG_HMAC_SECRET = stringPreferencesKey("tg_hmac_secret")
        val TG_DEFAULT_RUNTIME = stringPreferencesKey("tg_default_heavy_runtime")
        val TG_CLEANUP_SECONDS = intPreferencesKey("tg_ephemeral_cleanup_seconds")
    }

    val configFlow: Flow<HarnessConfig> = context.dshDataStore.data.map { prefs ->
        val savedFallback = (prefs[Keys.GEMINI_FALLBACK] ?: "").trim()
        val migratedFallback = when {
            savedFallback.isBlank() ||
                savedFallback.startsWith("gemini-2.0") ||
                savedFallback.startsWith("gemini-2.5") -> ProviderPreset.GEMINI.defaultFallbackModel
            else -> savedFallback
        }
        HarnessConfig(
            geminiPrimaryModel = ProviderPreset.GEMINI.defaultModel,
            geminiFallbackModel = migratedFallback,
            maxRetries = (prefs[Keys.MAX_RETRIES] ?: 3).coerceIn(0, 5),
            autoFailover = prefs[Keys.AUTO_FAILOVER] ?: true,
            maxToolSteps = (prefs[Keys.MAX_TOOL_STEPS] ?: 6).coerceIn(1, 12),
            temperature = (prefs[Keys.TEMPERATURE] ?: 0.6f).coerceIn(0f, 1.5f),
            reasoningEffort = ReasoningEffort.fromId(prefs[Keys.REASONING_EFFORT]),
            enableTools = prefs[Keys.ENABLE_TOOLS] ?: true,
            themeMode = runCatching {
                ThemeMode.valueOf(prefs[Keys.THEME_MODE] ?: ThemeMode.DARK.name)
            }.getOrDefault(ThemeMode.DARK),
        )
    }

    val telegramBridgeFlow: Flow<TelegramBridgeConfig> = context.dshDataStore.data.map { prefs ->
        TelegramBridgeConfig(
            renderBaseUrl = prefs[Keys.TG_RENDER_URL] ?: "",
            telegramBotToken = prefs[Keys.TG_BOT_TOKEN] ?: "",
            botUsername = prefs[Keys.TG_BOT_USERNAME] ?: "",
            localBotUseRuntime = prefs[Keys.TG_LOCAL_USE_RUNTIME] ?: true,
            systemPrompt = prefs[Keys.TG_SYSTEM_PROMPT]?.takeIf { it.isNotBlank() } ?: DEFAULT_KAISER_SYSTEM_PROMPT,
            notifyOnQuotaAlert = prefs[Keys.TG_NOTIFY_QUOTA_ALERT] ?: true,
            webhookSecret = prefs[Keys.TG_WEBHOOK_SECRET] ?: "",
            cronSecret = prefs[Keys.TG_CRON_SECRET] ?: "",
            allowedChatId = prefs[Keys.TG_ALLOWED_CHAT_ID] ?: "",
            skillManifestUrl = prefs[Keys.TG_SKILL_MANIFEST_URL] ?: "",
            githubRepo = prefs[Keys.TG_GH_REPO] ?: "",
            githubWorkflow = prefs[Keys.TG_GH_WORKFLOW] ?: "run-runtime.yml",
            githubBranch = prefs[Keys.TG_GH_BRANCH] ?: "main",
            githubDispatchToken = prefs[Keys.TG_GH_DISPATCH_TOKEN] ?: "",
            hmacSecret = prefs[Keys.TG_HMAC_SECRET] ?: "",
            defaultHeavyRuntime = prefs[Keys.TG_DEFAULT_RUNTIME] ?: DEFAULT_HEAVY_RUNTIMES.first(),
            ephemeralCleanupSeconds = (prefs[Keys.TG_CLEANUP_SECONDS] ?: 600).coerceIn(60, 3600),
        )
    }

    suspend fun getConfig(): HarnessConfig = configFlow.first()

    suspend fun getTelegramBridgeConfig(): TelegramBridgeConfig = telegramBridgeFlow.first()

    suspend fun saveConfig(config: HarnessConfig) {
        context.dshDataStore.edit { prefs ->
            prefs[Keys.GEMINI_PRIMARY] = ProviderPreset.GEMINI.defaultModel
            prefs[Keys.GEMINI_FALLBACK] = config.geminiFallbackModel.trim()
            prefs[Keys.MAX_RETRIES] = config.maxRetries.coerceIn(0, 5)
            prefs[Keys.AUTO_FAILOVER] = config.autoFailover
            prefs[Keys.MAX_TOOL_STEPS] = config.maxToolSteps.coerceIn(1, 12)
            prefs[Keys.TEMPERATURE] = config.temperature.coerceIn(0f, 1.5f)
            prefs[Keys.REASONING_EFFORT] = config.reasoningEffort.id
            prefs[Keys.ENABLE_TOOLS] = config.enableTools
            prefs[Keys.THEME_MODE] = config.themeMode.name
        }
    }

    suspend fun saveTelegramBridgeConfig(bridge: TelegramBridgeConfig) {
        context.dshDataStore.edit { prefs ->
            prefs[Keys.TG_RENDER_URL] = bridge.renderBaseUrl.trim().trimEnd('/')
            prefs[Keys.TG_BOT_TOKEN] = bridge.telegramBotToken.trim()
            prefs[Keys.TG_BOT_USERNAME] = bridge.botUsername.trim()
            prefs[Keys.TG_LOCAL_USE_RUNTIME] = bridge.localBotUseRuntime
            prefs[Keys.TG_SYSTEM_PROMPT] = bridge.systemPrompt.trim().ifBlank { DEFAULT_KAISER_SYSTEM_PROMPT }
            prefs[Keys.TG_NOTIFY_QUOTA_ALERT] = bridge.notifyOnQuotaAlert
            prefs[Keys.TG_WEBHOOK_SECRET] = bridge.webhookSecret.trim()
            prefs[Keys.TG_CRON_SECRET] = bridge.cronSecret.trim()
            prefs[Keys.TG_ALLOWED_CHAT_ID] = bridge.allowedChatId.trim()
            prefs[Keys.TG_SKILL_MANIFEST_URL] = bridge.skillManifestUrl.trim()
            prefs[Keys.TG_GH_REPO] = bridge.githubRepo.trim().trim('/')
            prefs[Keys.TG_GH_WORKFLOW] = bridge.githubWorkflow.trim().ifBlank { "run-runtime.yml" }
            prefs[Keys.TG_GH_BRANCH] = bridge.githubBranch.trim().ifBlank { "main" }
            prefs[Keys.TG_GH_DISPATCH_TOKEN] = bridge.githubDispatchToken.trim()
            prefs[Keys.TG_HMAC_SECRET] = bridge.hmacSecret.trim()
            prefs[Keys.TG_DEFAULT_RUNTIME] = bridge.defaultHeavyRuntime.trim().ifBlank { DEFAULT_HEAVY_RUNTIMES.first() }
            prefs[Keys.TG_CLEANUP_SECONDS] = bridge.ephemeralCleanupSeconds.coerceIn(60, 3600)
        }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dshDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }
}
