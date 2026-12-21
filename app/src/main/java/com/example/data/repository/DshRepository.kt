package com.example.data.repository

import android.content.Context
import com.example.data.local.AndroidKeystoreApiKeyVault
import com.example.data.local.DefaultHarnessSeeds
import com.example.data.local.DshDatabase
import com.example.data.local.MemoryEntity
import com.example.data.local.MessageEntity
import com.example.data.local.ProjectQuotaRegistry
import com.example.data.local.ScheduleEntity
import com.example.data.local.ScheduleLogEntity
import com.example.data.local.SessionEntity
import com.example.data.local.SettingsStore
import com.example.data.local.SkillEntity
import com.example.data.local.SubagentEntity
import com.example.data.model.BridgeActionResult
import com.example.data.model.ConnectionTestResult
import com.example.data.model.GeminiProjectEntry
import com.example.data.model.HarnessConfig
import com.example.data.model.ProjectTier
import com.example.data.model.RuntimeToolDescriptor
import com.example.data.model.SandboxFile
import com.example.data.model.StreamingStatus
import com.example.data.model.TelegramBridgeConfig
import com.example.data.model.ToolCallTrace
import com.example.data.remote.GeminiErrorMapper
import com.example.data.remote.GeminiQuotaRestClient
import com.example.data.remote.TelegramBridgeClient
import com.example.data.runtime.AgentOrchestrator
import com.example.data.runtime.AgentRunResult
import com.example.data.runtime.RuntimeToolRegistry
import com.example.data.runtime.WorkspaceManager
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.firstOrNull

data class QuickApiKeyAddResult(
    val entry: GeminiProjectEntry,
    val activated: Boolean,
    val detectedProjectHint: String?,
    val probeErrorLabel: String?,
)

class DshRepository(context: Context) {
    private val db = DshDatabase.getInstance(context)
    private val dao = db.dshDao()
    private val settingsStore = SettingsStore(context)
    private val workspace = WorkspaceManager(context)
    private val projectRegistry = ProjectQuotaRegistry(context)
    private val geminiRestClient = GeminiQuotaRestClient()
    private val telegramBridgeClient = TelegramBridgeClient()
    private val toolRegistry = RuntimeToolRegistry(dao, workspace)
    private val orchestrator = AgentOrchestrator(
        dao = dao,
        restClient = geminiRestClient,
        projectRegistry = projectRegistry,
        toolRegistry = toolRegistry,
        systemPromptProvider = { settingsStore.getTelegramBridgeConfig().systemPrompt },
    )

    val configFlow: Flow<HarnessConfig> = settingsStore.configFlow
    val projectsFlow: StateFlow<List<GeminiProjectEntry>> = projectRegistry.projectsFlow
    val activeProjectIdFlow: StateFlow<String> = projectRegistry.activeProjectIdFlow
    val lastQuotaRefreshAtMsFlow: StateFlow<Long?> = projectRegistry.lastRefreshAtMsFlow
    val telegramBridgeFlow: Flow<TelegramBridgeConfig> = settingsStore.telegramBridgeFlow
    val sessionsFlow: Flow<List<SessionEntity>> = dao.observeSessions()
    val skillsFlow: Flow<List<SkillEntity>> = dao.observeSkills()
    val subagentsFlow: Flow<List<SubagentEntity>> = dao.observeSubagents()
    val memoriesFlow: Flow<List<MemoryEntity>> = dao.observeMemories()
    val schedulesFlow: Flow<List<ScheduleEntity>> = dao.observeSchedules()
    val scheduleLogsFlow: Flow<List<ScheduleLogEntity>> = dao.observeScheduleLogs()

    val toolDescriptors: List<RuntimeToolDescriptor> = toolRegistry.descriptors

    suspend fun initializeDefaults() {
        dao.insertSkillsIfMissing(DefaultHarnessSeeds.skills)
        dao.insertSubagentsIfMissing(DefaultHarnessSeeds.subagents)
        workspace.ensureSeeded()
        if (dao.getLatestSession() == null) {
            dao.insertSession(
                SessionEntity(
                    title = "Main Agent Session",
                    subagentId = "orchestrator",
                    activeSkillSlugsJson = """["code-architect","memory-curator"]""",
                )
            )
        }
    }

    fun observeMessages(sessionId: Long): Flow<List<MessageEntity>> = dao.observeMessages(sessionId)

    suspend fun getOrCreateLatestSession(): SessionEntity {
        return dao.getLatestSession() ?: run {
            val id = dao.insertSession(SessionEntity(title = "New Session"))
            SessionEntity(id = id, title = "New Session")
        }
    }

    suspend fun createSession(title: String = "New Session", subagentId: String = "orchestrator"): SessionEntity {
        val id = dao.insertSession(SessionEntity(title = title, subagentId = subagentId))
        return dao.getSessionById(id) ?: SessionEntity(id = id, title = title, subagentId = subagentId)
    }

    suspend fun updateSession(session: SessionEntity) = dao.updateSession(session)

    suspend fun deleteSession(id: Long) = dao.deleteSessionById(id)

    suspend fun clearMessages(sessionId: Long) = dao.clearMessages(sessionId)

    suspend fun insertMessage(msg: MessageEntity): Long = dao.insertMessage(msg)

    suspend fun getMessages(sessionId: Long): List<MessageEntity> = dao.getMessagesForSession(sessionId)

    // Skills
    suspend fun setSkillEnabled(slug: String, enabled: Boolean) = dao.setSkillEnabled(slug, enabled)
    suspend fun upsertSkill(skill: SkillEntity) = dao.upsertSkill(skill)
    suspend fun deleteSkill(slug: String) = dao.deleteSkillBySlug(slug)

    // Subagents
    suspend fun upsertSubagent(subagent: SubagentEntity) = dao.upsertSubagent(subagent)
    suspend fun deleteSubagent(id: String) = dao.deleteSubagentById(id)
    suspend fun getSubagent(id: String): SubagentEntity =
        dao.getSubagentById(id) ?: DefaultHarnessSeeds.subagents.first()

    // Memory
    suspend fun upsertMemory(memory: MemoryEntity): Long = dao.upsertMemory(memory)
    suspend fun deleteMemory(id: Long) = dao.deleteMemoryById(id)

    // Workspace files
    suspend fun listWorkspaceFiles(): List<SandboxFile> = workspace.listFiles()
    suspend fun readWorkspaceFile(name: String): String = workspace.readFile(name)
    suspend fun writeWorkspaceFile(name: String, content: String): SandboxFile =
        workspace.writeFile(name, content, append = false)
    suspend fun deleteWorkspaceFile(name: String): Boolean = workspace.deleteFile(name)

    // Schedules
    suspend fun upsertSchedule(schedule: ScheduleEntity): Long = dao.upsertSchedule(schedule)
    suspend fun deleteSchedule(id: Long) = dao.deleteScheduleById(id)
    suspend fun insertScheduleLog(log: ScheduleLogEntity): Long = dao.insertScheduleLog(log)

    // Settings (Gemini + Runtime only)
    suspend fun getConfig(): HarnessConfig = settingsStore.getConfig()
    suspend fun saveConfig(config: HarnessConfig) = settingsStore.saveConfig(config)
    suspend fun setThemeMode(mode: ThemeMode) = settingsStore.setThemeMode(mode)
    suspend fun testConnection(config: HarnessConfig): ConnectionTestResult {
        val activeProject = projectRegistry.getActiveProject()
            ?: return ConnectionTestResult(
                success = false,
                model = "Direct Gemini API",
                latencyMs = 0L,
                statusCode = 401,
                message = "Chưa có Gemini API key nào được chọn. Hãy mở API Keys → nhấn \"Nhập Key\" để dán key của bạn.",
            )
        if (!activeProject.enabled) {
            return ConnectionTestResult(
                success = false,
                model = activeProject.label,
                latencyMs = 0L,
                statusCode = 403,
                message = "API key \"${activeProject.label}\" đang bị tắt. Hãy bật lại hoặc chọn key khác.",
            )
        }
        val apiKey = projectRegistry.getDecryptedApiKey(activeProject.id)
            ?: return ConnectionTestResult(
                success = false,
                model = activeProject.label,
                latencyMs = 0L,
                statusCode = 401,
                message = "Không đọc được API key cho \"${activeProject.label}\". Hãy nhập lại trong mục API Keys.",
            )
        return geminiRestClient.testProjectConnection(
            projectId = activeProject.id,
            projectLabel = activeProject.label,
            apiKey = apiKey,
            config = config,
            onSuccessUsage = { tokens, headerSummary ->
                projectRegistry.recordSuccess(activeProject.id, tokens, headerSummary)
            },
            onError = { mapped, headerSummary ->
                projectRegistry.recordError(activeProject.id, mapped, headerSummary)
            },
        )
    }

    // Manual Gemini Project Registry & Quota Dashboard (zero auto-failover/rotation)
    fun addProject(
        label: String,
        rawApiKey: String,
        tier: ProjectTier,
        rpmLimit: Int?,
        rpdLimit: Int?,
        tpmLimit: Int?,
    ): Result<GeminiProjectEntry> = projectRegistry.addProject(label, rawApiKey, tier, rpmLimit, rpdLimit, tpmLimit)

    suspend fun addApiKeyQuick(rawApiKey: String): Result<QuickApiKeyAddResult> {
        val cleanKey = rawApiKey.trim()
        if (cleanKey.isEmpty()) {
            return Result.failure(IllegalArgumentException("Vui lòng nhập Gemini API key."))
        }
        if (cleanKey.length < 16) {
            return Result.failure(IllegalArgumentException("API key quá ngắn hoặc không hợp lệ."))
        }

        val probe = geminiRestClient.probeProjectHeaders(cleanKey)
        val probeHttpCode = probe.mappedError?.httpCode
        if (probeHttpCode == 400 || probeHttpCode == 401 || probeHttpCode == 403) {
            val err = probe.mappedError
            return Result.failure(
                IllegalArgumentException(
                    "Key không hợp lệ (HTTP $probeHttpCode): ${err?.detail ?: err?.label ?: "Bị từ chối."}"
                )
            )
        }

        val masked = AndroidKeystoreApiKeyVault.maskKeyLast4(cleanKey)
        val autoLabel = probe.detectedProjectHint?.let { "Project $it ($masked)" } ?: "Gemini $masked"
        val saved = projectRegistry.addProject(
            label = autoLabel,
            rawApiKey = cleanKey,
            tier = ProjectTier.FREE_TIER,
            rpmLimit = null,
            rpdLimit = null,
            tpmLimit = null,
        ).getOrElse { return Result.failure(it) }

        projectRegistry.recordHeaderCheck(
            projectId = saved.id,
            headerRateLimitInfo = probe.headerSummary,
            mappedError = probe.mappedError,
        )

        val activated = probe.mappedError == null && projectRegistry.setActiveProject(saved.id).isSuccess
        return Result.success(
            QuickApiKeyAddResult(
                entry = saved,
                activated = activated,
                detectedProjectHint = probe.detectedProjectHint,
                probeErrorLabel = probe.mappedError?.label,
            )
        )
    }

    fun bulkAddProjects(
        rawList: String,
        tier: ProjectTier,
        rpmLimit: Int?,
        rpdLimit: Int?,
        tpmLimit: Int?,
    ) = projectRegistry.bulkAddProjects(rawList, tier, rpmLimit, rpdLimit, tpmLimit)

    fun updateProject(
        projectId: String,
        label: String,
        tier: ProjectTier,
        enabled: Boolean,
        rpmLimit: Int?,
        rpdLimit: Int?,
        tpmLimit: Int?,
        replacementApiKey: String? = null,
    ): Result<GeminiProjectEntry> =
        projectRegistry.updateProject(projectId, label, tier, enabled, rpmLimit, rpdLimit, tpmLimit, replacementApiKey)

    fun setProjectEnabled(projectId: String, enabled: Boolean) =
        projectRegistry.setProjectEnabled(projectId, enabled)

    fun removeProject(projectId: String): Boolean =
        projectRegistry.removeProject(projectId)

    fun switchActiveProjectManually(projectId: String): Result<GeminiProjectEntry> =
        projectRegistry.setActiveProject(projectId)

    suspend fun refreshAllProjectQuotas() {
        val snapshot = projectRegistry.projectsFlow.value
        for (proj in snapshot) {
            if (!proj.enabled) continue
            val apiKey = projectRegistry.getDecryptedApiKey(proj.id)
            if (apiKey.isNullOrBlank()) {
                val mapped = GeminiErrorMapper.mapHttpError(401, "Stored API key could not be decrypted.")
                projectRegistry.recordHeaderCheck(
                    projectId = proj.id,
                    headerRateLimitInfo = GeminiProjectEntry.HEADER_QUOTA_NOT_EXPOSED,
                    mappedError = mapped,
                )
            } else {
                val probe = geminiRestClient.probeProjectHeaders(apiKey)
                projectRegistry.recordHeaderCheck(
                    projectId = proj.id,
                    headerRateLimitInfo = probe.headerSummary,
                    mappedError = probe.mappedError,
                )
            }
        }
        projectRegistry.markRefreshedNow()
    }

    // Local & Cloud Telegram Bot
    suspend fun getTelegramBridgeConfig(): TelegramBridgeConfig = settingsStore.getTelegramBridgeConfig()

    suspend fun getAllSkillsOnce(): List<SkillEntity> = dao.getAllSkillsOnce()

    suspend fun getOrCreateTelegramSession(chatId: String, senderLabel: String): SessionEntity {
        val tag = "TG #$chatId"
        val existing = dao.getLatestSession()?.takeIf { it.title.startsWith(tag) }
        if (existing != null) return existing
        val recent = sessionsFlow.firstOrNull()?.firstOrNull { it.title.startsWith(tag) }
        if (recent != null) return recent
        val cleanName = senderLabel.trim().take(20).ifBlank { chatId }
        val title = "$tag · $cleanName"
        val id = dao.insertSession(SessionEntity(title = title, subagentId = "orchestrator"))
        return dao.getSessionById(id) ?: SessionEntity(id = id, title = title, subagentId = "orchestrator")
    }

    suspend fun saveTelegramBridgeConfig(bridge: TelegramBridgeConfig) {
        settingsStore.saveTelegramBridgeConfig(bridge)
        projectRegistry.setQuotaAlertsEnabled(bridge.notifyOnQuotaAlert)
    }

    suspend fun checkRenderHealth(bridge: TelegramBridgeConfig): BridgeActionResult =
        telegramBridgeClient.checkRenderHealth(bridge)

    suspend fun registerTelegramWebhook(bridge: TelegramBridgeConfig): BridgeActionResult =
        telegramBridgeClient.registerTelegramWebhook(bridge)

    suspend fun checkSkillManifest(bridge: TelegramBridgeConfig): BridgeActionResult =
        telegramBridgeClient.checkSkillManifest(bridge)

    suspend fun dispatchHeavyRuntime(
        bridge: TelegramBridgeConfig,
        runtimeType: String,
        inputPayload: String,
    ): BridgeActionResult = telegramBridgeClient.dispatchHeavyRuntime(bridge, runtimeType, inputPayload)

    suspend fun exportBridgeStarterTemplates(bridge: TelegramBridgeConfig): List<SandboxFile> {
        val templates = telegramBridgeClient.buildStarterTemplates(bridge)
        return templates.map { (name, content) ->
            workspace.writeFile(name, content, append = false)
        }
    }

    // Tool Sandbox execution
    suspend fun executeToolDirect(toolName: String, argsJson: String): Result<String> =
        toolRegistry.execute(toolName, argsJson, subagentRunner = null)

    suspend fun installToolRepoFromGitHub(
        repoUrl: String,
        customName: String = "",
        customNotes: String = "",
    ): Result<String> {
        val args = org.json.JSONObject()
            .put("repo_url", repoUrl.trim())
            .put("custom_name", customName.trim())
            .put("custom_notes", customNotes.trim())
            .toString()
        return toolRegistry.execute("github_install_skill", args, subagentRunner = null)
    }

    // Agent execution
    suspend fun tryHandleSlashCommand(input: String): Pair<String, ToolCallTrace>? =
        orchestrator.tryHandleSlashCommand(input)

    suspend fun runAgentTurn(
        config: HarnessConfig,
        session: SessionEntity,
        history: List<MessageEntity>,
        prompt: String,
        subagent: SubagentEntity,
        allSkills: List<SkillEntity>,
        pinnedSkills: Set<String>,
        onStatus: (StreamingStatus) -> Unit,
    ): AgentRunResult = orchestrator.runAgentTurn(
        config = config,
        session = session,
        history = history,
        userPrompt = prompt,
        subagent = subagent,
        allSkills = allSkills,
        pinnedSkillSlugs = pinnedSkills,
        onStatus = onStatus,
    )

    suspend fun clearAllUserData() {
        dao.deleteAllSessions()
        dao.deleteAllMemories()
        dao.deleteAllScheduleLogs()
        workspace.clearAll()
        initializeDefaults()
    }
}
