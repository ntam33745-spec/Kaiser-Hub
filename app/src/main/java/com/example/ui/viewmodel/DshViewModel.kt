package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.MemoryEntity
import com.example.data.local.MessageEntity
import com.example.data.local.ScheduleEntity
import com.example.data.local.ScheduleLogEntity
import com.example.data.local.SessionEntity
import com.example.data.local.SkillEntity
import com.example.data.local.SubagentEntity
import com.example.data.model.BridgeActionResult
import com.example.data.model.ConnectionTestResult
import com.example.data.model.GeminiProjectEntry
import com.example.data.model.HarnessConfig
import com.example.data.model.LocalBotStatus
import com.example.data.model.ProjectTier
import com.example.data.model.ReasoningEffort
import com.example.data.model.RuntimeToolDescriptor
import com.example.data.model.SandboxFile
import com.example.data.model.StreamingStatus
import com.example.data.model.TelegramBridgeConfig
import com.example.data.model.ToolCallTrace
import com.example.data.remote.TelegramLocalBotEngine
import com.example.data.repository.DshRepository
import com.example.service.TelegramBotService
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.json.JSONArray

@OptIn(ExperimentalCoroutinesApi::class)
class DshViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = DshRepository(application.applicationContext)

    val config: StateFlow<HarnessConfig> = repository.configFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = HarnessConfig(),
    )

    val telegramBridgeConfig: StateFlow<TelegramBridgeConfig> = repository.telegramBridgeFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = TelegramBridgeConfig(),
    )

    val projects: StateFlow<List<GeminiProjectEntry>> = repository.projectsFlow
    val activeProjectId: StateFlow<String> = repository.activeProjectIdFlow
    val lastQuotaRefreshAtMs: StateFlow<Long?> = repository.lastQuotaRefreshAtMsFlow

    private val _isRefreshingQuotas = MutableStateFlow(false)
    val isRefreshingQuotas: StateFlow<Boolean> = _isRefreshingQuotas.asStateFlow()

    val localBotStatus: StateFlow<LocalBotStatus> = TelegramLocalBotEngine.status

    val sessions: StateFlow<List<SessionEntity>> = repository.sessionsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList(),
    )

    val skills: StateFlow<List<SkillEntity>> = repository.skillsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList(),
    )

    val subagents: StateFlow<List<SubagentEntity>> = repository.subagentsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList(),
    )

    val memories: StateFlow<List<MemoryEntity>> = repository.memoriesFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList(),
    )

    val schedules: StateFlow<List<ScheduleEntity>> = repository.schedulesFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList(),
    )

    val scheduleLogs: StateFlow<List<ScheduleLogEntity>> = repository.scheduleLogsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList(),
    )

    val toolDescriptors: List<RuntimeToolDescriptor> = repository.toolDescriptors

    private val _activeSessionId = MutableStateFlow<Long?>(null)
    val activeSessionId: StateFlow<Long?> = _activeSessionId.asStateFlow()

    val messages: StateFlow<List<MessageEntity>> = _activeSessionId
        .filterNotNull()
        .flatMapLatest { sid -> repository.observeMessages(sid) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList(),
        )

    private val _streamingStatus = MutableStateFlow<StreamingStatus>(StreamingStatus.Idle)
    val streamingStatus: StateFlow<StreamingStatus> = _streamingStatus.asStateFlow()

    private val _workspaceFiles = MutableStateFlow<List<SandboxFile>>(emptyList())
    val workspaceFiles: StateFlow<List<SandboxFile>> = _workspaceFiles.asStateFlow()

    private val _openedFile = MutableStateFlow<Pair<String, String>?>(null)
    val openedFile: StateFlow<Pair<String, String>?> = _openedFile.asStateFlow()

    private val _toolOutput = MutableStateFlow<Pair<String, String>?>(null)
    val toolOutput: StateFlow<Pair<String, String>?> = _toolOutput.asStateFlow()

    private val _isToolRunning = MutableStateFlow(false)
    val isToolRunning: StateFlow<Boolean> = _isToolRunning.asStateFlow()

    private val _isTestingConnection = MutableStateFlow(false)
    val isTestingConnection: StateFlow<Boolean> = _isTestingConnection.asStateFlow()

    private val _connectionTestResult = MutableStateFlow<ConnectionTestResult?>(null)
    val connectionTestResult: StateFlow<ConnectionTestResult?> = _connectionTestResult.asStateFlow()

    private val _isBridgeBusy = MutableStateFlow(false)
    val isBridgeBusy: StateFlow<Boolean> = _isBridgeBusy.asStateFlow()

    private val _bridgeActionResult = MutableStateFlow<BridgeActionResult?>(null)
    val bridgeActionResult: StateFlow<BridgeActionResult?> = _bridgeActionResult.asStateFlow()

    private val _runningScheduleId = MutableStateFlow<Long?>(null)
    val runningScheduleId: StateFlow<Long?> = _runningScheduleId.asStateFlow()

    private val _isInstallingRepo = MutableStateFlow(false)
    val isInstallingRepo: StateFlow<Boolean> = _isInstallingRepo.asStateFlow()

    private val _repoInstallResult = MutableStateFlow<Pair<Boolean, String>?>(null)
    val repoInstallResult: StateFlow<Pair<Boolean, String>?> = _repoInstallResult.asStateFlow()

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    private var generationJob: Job? = null

    init {
        viewModelScope.launch {
            repository.initializeDefaults()
            val latest = repository.getOrCreateLatestSession()
            _activeSessionId.value = latest.id
            refreshWorkspaceFiles()
        }
    }

    fun clearToast() {
        _toastMessage.value = null
    }

    fun showToast(message: String) {
        _toastMessage.value = message
    }

    // Manual Gemini Project Quota Dashboard actions (zero auto-failover/rotation)
    fun addProject(
        label: String,
        apiKey: String,
        tier: ProjectTier,
        rpmLimit: Int?,
        rpdLimit: Int?,
        tpmLimit: Int?,
    ) {
        repository.addProject(label, apiKey, tier, rpmLimit, rpdLimit, tpmLimit)
            .onSuccess { _toastMessage.value = "Added project \"${it.label}\" (key encrypted in Keystore)." }
            .onFailure { _toastMessage.value = "Failed to add project: ${it.localizedMessage}" }
    }

    fun addApiKeyQuick(apiKey: String) {
        val cleaned = apiKey.trim()
        if (cleaned.isEmpty()) {
            _toastMessage.value = "Vui lòng nhập Gemini API key."
            return
        }
        if (_isRefreshingQuotas.value) return
        viewModelScope.launch {
            _isRefreshingQuotas.value = true
            try {
                repository.addApiKeyQuick(cleaned)
                    .onSuccess { res ->
                        val projectNote = if (!res.detectedProjectHint.isNullOrBlank()) {
                            "Đã nhận diện project \"${res.detectedProjectHint}\""
                        } else {
                            "Đã lưu \"${res.entry.label}\" (API Gemini công khai không trả về Project ID gốc)"
                        }
                        val statusNote = if (res.activated) {
                            "và đã chọn dùng ngay."
                        } else {
                            "nhưng chưa kích hoạt (${res.probeErrorLabel ?: "kiểm tra lại kết nối"})."
                        }
                        _toastMessage.value = "$projectNote $statusNote"
                    }
                    .onFailure { err ->
                        _toastMessage.value = err.localizedMessage ?: "Không thể lưu API key."
                    }
            } finally {
                _isRefreshingQuotas.value = false
            }
        }
    }

    fun bulkAddProjects(
        rawList: String,
        tier: ProjectTier,
        rpmLimit: Int?,
        rpdLimit: Int?,
        tpmLimit: Int?,
    ) {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val res = repository.bulkAddProjects(rawList, tier, rpmLimit, rpdLimit, tpmLimit)
            val details = buildString {
                append("Đã nhập ${res.added} key (${res.totalCount}/500).")
                if (res.skippedDuplicates > 0) append(" Trùng: ${res.skippedDuplicates}.")
                if (res.skippedInvalid > 0) append(" Lỗi: ${res.skippedInvalid}.")
                if (res.skippedLimit > 0) append(" Vượt trần 500: ${res.skippedLimit}.")
            }
            _toastMessage.value = details
        }
    }

    fun updateProject(
        projectId: String,
        label: String,
        tier: ProjectTier,
        enabled: Boolean,
        rpmLimit: Int?,
        rpdLimit: Int?,
        tpmLimit: Int?,
        replacementApiKey: String?,
    ) {
        repository.updateProject(projectId, label, tier, enabled, rpmLimit, rpdLimit, tpmLimit, replacementApiKey)
            .onSuccess { _toastMessage.value = "Updated \"${it.label}\"." }
            .onFailure { _toastMessage.value = "Update failed: ${it.localizedMessage}" }
    }

    fun toggleProjectEnabled(projectId: String, enabled: Boolean) {
        repository.setProjectEnabled(projectId, enabled)
    }

    fun removeProject(projectId: String) {
        if (repository.removeProject(projectId)) {
            _toastMessage.value = "Project removed and encrypted key deleted."
        }
    }

    fun switchActiveProjectManually(projectId: String) {
        repository.switchActiveProjectManually(projectId)
            .onSuccess { _toastMessage.value = "Switched active project to \"${it.label}\"." }
            .onFailure { _toastMessage.value = it.localizedMessage ?: "Cannot switch to this project." }
    }

    fun refreshAllProjectQuotas() {
        if (_isRefreshingQuotas.value) return
        viewModelScope.launch {
            _isRefreshingQuotas.value = true
            try {
                repository.refreshAllProjectQuotas()
            } finally {
                _isRefreshingQuotas.value = false
            }
        }
    }

    // Sessions
    fun selectSession(sessionId: Long) {
        _activeSessionId.value = sessionId
    }

    fun createNewSession(subagentId: String = "orchestrator") {
        viewModelScope.launch {
            val s = repository.createSession(title = "Session ${sessions.value.size + 1}", subagentId = subagentId)
            _activeSessionId.value = s.id
            _toastMessage.value = "Đã tạo phiên mới."
        }
    }

    fun deleteSession(sessionId: Long) {
        viewModelScope.launch {
            repository.deleteSession(sessionId)
            if (_activeSessionId.value == sessionId || sessions.value.size <= 1) {
                val next = repository.getOrCreateLatestSession()
                _activeSessionId.value = next.id
            }
            _toastMessage.value = "Đã xóa cuộc trò chuyện."
        }
    }

    fun clearActiveSessionMessages() {
        val sid = _activeSessionId.value ?: return
        viewModelScope.launch {
            repository.clearMessages(sid)
            _toastMessage.value = "Đã xóa lịch sử trò chuyện trong phiên này."
        }
    }

    fun setSessionSubagent(subagentId: String) {
        val sid = _activeSessionId.value ?: return
        val current = sessions.value.firstOrNull { it.id == sid } ?: return
        viewModelScope.launch {
            repository.updateSession(current.copy(subagentId = subagentId, updatedAt = System.currentTimeMillis()))
        }
    }

    fun toggleSessionPinnedSkill(slug: String) {
        val sid = _activeSessionId.value ?: return
        val current = sessions.value.firstOrNull { it.id == sid } ?: return
        val set = parseSlugSet(current.activeSkillSlugsJson).toMutableSet()
        if (!set.add(slug)) set.remove(slug)
        val arr = JSONArray(set.toList())
        viewModelScope.launch {
            repository.updateSession(
                current.copy(activeSkillSlugsJson = arr.toString(), updatedAt = System.currentTimeMillis())
            )
        }
    }

    fun parseSlugSet(json: String): Set<String> = try {
        val arr = JSONArray(json)
        buildSet {
            for (i in 0 until arr.length()) add(arr.getString(i))
        }
    } catch (_: Exception) {
        emptySet()
    }

    // Chat / Agent execution
    fun stopGeneration() {
        generationJob?.cancel()
        generationJob = null
        _streamingStatus.value = StreamingStatus.Idle
    }

    fun sendMessage(rawInput: String) {
        val text = rawInput.trim()
        if (text.isEmpty() || _streamingStatus.value != StreamingStatus.Idle) return

        generationJob = viewModelScope.launch {
            val sid = _activeSessionId.value ?: repository.getOrCreateLatestSession().also {
                _activeSessionId.value = it.id
            }.id
            val session = sessions.value.firstOrNull { it.id == sid } ?: repository.getOrCreateLatestSession()

            repository.insertMessage(
                MessageEntity(
                    sessionId = sid,
                    role = "user",
                    content = text,
                )
            )
            val autoTitle = if (
                session.title.startsWith("Session ") ||
                session.title == "Main Agent Session" ||
                session.title == "New Session" ||
                session.title == "New Harness Session"
            ) {
                text.replace(Regex("\\s+"), " ").take(36)
            } else {
                session.title
            }
            repository.updateSession(session.copy(title = autoTitle, updatedAt = System.currentTimeMillis()))

            try {
                // 1. Instant local slash command
                val slashResult = repository.tryHandleSlashCommand(text)
                if (slashResult != null) {
                    val (reply, trace) = slashResult
                    repository.insertMessage(
                        MessageEntity(
                            sessionId = sid,
                            role = "assistant",
                            content = reply,
                            toolTracesJson = ToolCallTrace.listToJson(listOf(trace)),
                            modelUsed = "local-runtime",
                            latencyMs = trace.durationMs,
                        )
                    )
                    refreshWorkspaceFiles()
                    _streamingStatus.value = StreamingStatus.Idle
                    return@launch
                }

                // 2. Gemini + Amen Runtime Agent Loop
                val currentConfig = repository.getConfig()
                val subagent = repository.getSubagent(session.subagentId)
                val history = repository.getMessages(sid).dropLast(1)
                val pinnedSkills = parseSlugSet(session.activeSkillSlugsJson)
                _streamingStatus.value = StreamingStatus.Connecting(currentConfig.activePrimaryModel)

                val result = repository.runAgentTurn(
                    config = currentConfig,
                    session = session,
                    history = history,
                    prompt = text,
                    subagent = subagent,
                    allSkills = skills.value,
                    pinnedSkills = pinnedSkills,
                    onStatus = { status -> _streamingStatus.value = status },
                )

                repository.insertMessage(
                    MessageEntity(
                        sessionId = sid,
                        role = "assistant",
                        content = result.content,
                        reasoningContent = result.reasoningContent,
                        toolTracesJson = ToolCallTrace.listToJson(result.traces),
                        modelUsed = result.modelUsed,
                        latencyMs = result.totalLatencyMs,
                    )
                )
                refreshWorkspaceFiles()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                repository.insertMessage(
                    MessageEntity(
                        sessionId = sid,
                        role = "assistant",
                        content = e.localizedMessage ?: "Đã xảy ra lỗi khi gọi Gemini.",
                        modelUsed = config.value.activePrimaryModel,
                        isError = true,
                    )
                )
            } finally {
                _streamingStatus.value = StreamingStatus.Idle
                generationJob = null
            }
        }
    }

    // Skills CRUD
    fun toggleSkill(slug: String, enabled: Boolean) {
        viewModelScope.launch { repository.setSkillEnabled(slug, enabled) }
    }

    fun saveSkill(skill: SkillEntity) {
        viewModelScope.launch {
            repository.upsertSkill(skill.copy(updatedAt = System.currentTimeMillis()))
            _toastMessage.value = "Đã lưu Skill '${skill.name}'."
        }
    }

    fun deleteSkill(slug: String) {
        viewModelScope.launch {
            repository.deleteSkill(slug)
            _toastMessage.value = "Đã xóa Skill."
        }
    }

    fun clearRepoInstallResult() {
        _repoInstallResult.value = null
    }

    fun installToolRepo(repoUrl: String, customName: String = "", customNotes: String = "") {
        if (_isInstallingRepo.value) return
        val cleanedUrl = repoUrl.trim()
        if (cleanedUrl.isEmpty()) {
            _repoInstallResult.value = false to "Hãy dán link GitHub repo (vd: https://github.com/owner/repo)."
            return
        }
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            _isInstallingRepo.value = true
            _repoInstallResult.value = null
            val res = repository.installToolRepoFromGitHub(cleanedUrl, customName, customNotes)
            res.onSuccess { rawJson ->
                refreshWorkspaceFiles()
                val summary = runCatching {
                    val obj = org.json.JSONObject(rawJson)
                    val repo = obj.optString("repo")
                    val src = obj.optString("sourceDoc")
                    val manifest = obj.optString("savedManifestFile")
                    val wfCount = obj.optJSONArray("savedWorkflows")?.length() ?: 0
                    val codeCount = obj.optJSONArray("detectedCodeFiles")?.length() ?: 0
                    buildString {
                        append("Đã cài $repo (từ $src).")
                        if (manifest.isNotBlank()) append(" Manifest: $manifest.")
                        if (wfCount > 0) append(" Workflows: $wfCount.")
                        if (codeCount > 0) append(" File mã tham chiếu: $codeCount.")
                    }
                }.getOrDefault("Đã cài repo công cụ vào Skills Registry.")
                _repoInstallResult.value = true to summary
                _toastMessage.value = summary
            }.onFailure { err ->
                val msg = err.localizedMessage ?: "Không cài được repo GitHub."
                _repoInstallResult.value = false to msg
                _toastMessage.value = "Lỗi cài repo: $msg"
            }
            _isInstallingRepo.value = false
        }
    }

    // Subagents CRUD
    fun saveSubagent(subagent: SubagentEntity) {
        viewModelScope.launch {
            repository.upsertSubagent(subagent)
            _toastMessage.value = "Đã lưu Subagent '${subagent.name}'."
        }
    }

    fun deleteSubagent(id: String) {
        viewModelScope.launch {
            repository.deleteSubagent(id)
            _toastMessage.value = "Đã xóa Subagent."
        }
    }

    // Memory CRUD
    fun saveMemory(memory: MemoryEntity) {
        viewModelScope.launch {
            repository.upsertMemory(memory.copy(lastAccessedAt = System.currentTimeMillis()))
            _toastMessage.value = "Đã lưu ghi nhớ."
        }
    }

    fun toggleMemoryPin(memory: MemoryEntity) {
        viewModelScope.launch {
            repository.upsertMemory(memory.copy(isPinned = !memory.isPinned, lastAccessedAt = System.currentTimeMillis()))
        }
    }

    fun deleteMemory(id: Long) {
        viewModelScope.launch {
            repository.deleteMemory(id)
            _toastMessage.value = "Đã xóa ghi nhớ."
        }
    }

    // Workspace files
    fun refreshWorkspaceFiles() {
        viewModelScope.launch {
            _workspaceFiles.value = repository.listWorkspaceFiles()
        }
    }

    fun openWorkspaceFile(name: String) {
        viewModelScope.launch {
            runCatching { repository.readWorkspaceFile(name) }
                .onSuccess { _openedFile.value = name to it }
                .onFailure { _toastMessage.value = "Không đọc được file: ${it.localizedMessage}" }
        }
    }

    fun closeOpenedFile() {
        _openedFile.value = null
    }

    fun saveWorkspaceFile(name: String, content: String) {
        viewModelScope.launch {
            runCatching { repository.writeWorkspaceFile(name, content) }
                .onSuccess {
                    refreshWorkspaceFiles()
                    _openedFile.value = it.name to content
                    _toastMessage.value = "Đã lưu ${it.name} (${it.sizeBytes} bytes)."
                }
                .onFailure { _toastMessage.value = "Lỗi lưu file: ${it.localizedMessage}" }
        }
    }

    fun deleteWorkspaceFile(name: String) {
        viewModelScope.launch {
            repository.deleteWorkspaceFile(name)
            if (_openedFile.value?.first == name) _openedFile.value = null
            refreshWorkspaceFiles()
            _toastMessage.value = "Đã xóa $name."
        }
    }

    // Tool Sandbox
    fun runSandboxTool(toolName: String, argsJson: String) {
        viewModelScope.launch {
            _isToolRunning.value = true
            val start = System.nanoTime()
            val res = repository.executeToolDirect(toolName, argsJson)
            val ms = (System.nanoTime() - start) / 1_000_000L
            val text = res.getOrElse { "ERROR: ${it.localizedMessage}" }
            _toolOutput.value = "$toolName (${ms}ms)" to text
            refreshWorkspaceFiles()
            _isToolRunning.value = false
        }
    }

    // Schedules
    fun saveSchedule(schedule: ScheduleEntity) {
        viewModelScope.launch {
            repository.upsertSchedule(schedule)
            _toastMessage.value = "Đã lưu tác vụ '${schedule.name}'."
        }
    }

    fun deleteSchedule(id: Long) {
        viewModelScope.launch {
            repository.deleteSchedule(id)
            _toastMessage.value = "Đã xóa tác vụ."
        }
    }

    fun runScheduleNow(schedule: ScheduleEntity) {
        if (_runningScheduleId.value != null) return
        viewModelScope.launch {
            _runningScheduleId.value = schedule.id
            val now = System.currentTimeMillis()
            repository.upsertSchedule(schedule.copy(lastStatus = "Running", lastRunAt = now))
            try {
                val cfg = repository.getConfig()
                val slash = repository.tryHandleSlashCommand(schedule.prompt)
                if (slash != null) {
                    repository.upsertSchedule(schedule.copy(lastStatus = "Success", lastRunAt = System.currentTimeMillis()))
                    repository.insertScheduleLog(
                        ScheduleLogEntity(
                            scheduleId = schedule.id,
                            status = "Success",
                            outputPreview = slash.first.take(800),
                            toolCallsCount = 1,
                            latencyMs = slash.second.durationMs,
                        )
                    )
                    refreshWorkspaceFiles()
                    _toastMessage.value = "Đã chạy '${schedule.name}' (local runtime)."
                } else {
                    val sub = repository.getSubagent(schedule.subagentId)
                    val pinned = if (schedule.skillSlug.isNotBlank()) setOf(schedule.skillSlug) else emptySet()
                    val tempSession = SessionEntity(id = 0, title = schedule.name, subagentId = schedule.subagentId)
                    val res = repository.runAgentTurn(
                        config = cfg,
                        session = tempSession,
                        history = emptyList(),
                        prompt = schedule.prompt,
                        subagent = sub,
                        allSkills = skills.value,
                        pinnedSkills = pinned,
                        onStatus = {},
                    )
                    repository.upsertSchedule(schedule.copy(lastStatus = "Success", lastRunAt = System.currentTimeMillis()))
                    repository.insertScheduleLog(
                        ScheduleLogEntity(
                            scheduleId = schedule.id,
                            status = "Success",
                            outputPreview = res.content.take(800),
                            toolCallsCount = res.traces.size,
                            latencyMs = res.totalLatencyMs,
                        )
                    )
                    refreshWorkspaceFiles()
                    _toastMessage.value = "Hoàn thành '${schedule.name}' (${res.totalLatencyMs}ms)."
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = e.localizedMessage ?: "Lỗi chạy tác vụ."
                repository.upsertSchedule(schedule.copy(lastStatus = "Error", lastRunAt = System.currentTimeMillis()))
                repository.insertScheduleLog(
                    ScheduleLogEntity(
                        scheduleId = schedule.id,
                        status = "Error",
                        outputPreview = msg,
                    )
                )
                _toastMessage.value = "Lỗi '${schedule.name}': $msg"
            } finally {
                _runningScheduleId.value = null
            }
        }
    }

    // Settings (Gemini Helium + Runtime only)
    fun saveConfig(newConfig: HarnessConfig) {
        viewModelScope.launch {
            repository.saveConfig(
                newConfig.copy(
                    geminiPrimaryModel = com.example.data.model.ProviderPreset.GEMINI.defaultModel,
                    geminiFallbackModel = newConfig.geminiFallbackModel.trim(),
                    autoFailover = newConfig.autoFailover,
                )
            )
            _toastMessage.value = if (newConfig.autoFailover && newConfig.geminiFallbackModel.isNotBlank()) {
                "Đã lưu cấu hình (dự phòng 503: ${newConfig.geminiFallbackModel.trim()})."
            } else {
                "Đã lưu cấu hình Gemini & Runtime."
            }
        }
    }

    fun setFallback503Config(enabled: Boolean, fallbackModel: String) {
        viewModelScope.launch {
            val current = repository.getConfig()
            val cleaned = fallbackModel.trim()
            repository.saveConfig(
                current.copy(
                    autoFailover = enabled,
                    geminiFallbackModel = cleaned,
                )
            )
            _toastMessage.value = if (enabled && cleaned.isNotBlank()) {
                "Đã bật dự phòng 503 → $cleaned (cùng project)."
            } else {
                "Đã tắt tự chuyển model khi lỗi 503."
            }
        }
    }

    fun switchModel(@Suppress("UNUSED_PARAMETER") modelId: String) {
        viewModelScope.launch {
            val current = repository.getConfig()
            val lockedModel = com.example.data.model.ProviderPreset.GEMINI.defaultModel
            repository.saveConfig(
                current.copy(
                    geminiPrimaryModel = lockedModel,
                )
            )
            _toastMessage.value = "Đang dùng model chính $lockedModel."
        }
    }

    fun setReasoningEffort(effort: ReasoningEffort) {
        viewModelScope.launch {
            val current = repository.getConfig()
            repository.saveConfig(current.copy(reasoningEffort = effort))
            _toastMessage.value = "Đã đặt mức suy luận chung: ${effort.label}."
        }
    }

    fun exportPythonQuotaMonitorTemplate() {
        viewModelScope.launch {
            val script = """
                #!/usr/bin/env python3
                # Safe read-only Gemini Project monitor & Telegram alert script.
                # Run on your own PC or GitHub Actions schedule (uses env vars, no hardcoded keys).
                # Does NOT automatically rotate API keys across free projects.
                import os
                import sys
                import requests

                GEMINI_API_KEY = os.environ.get("GEMINI_API_KEY", "").strip()
                TG_BOT_TOKEN = os.environ.get("TG_BOT_TOKEN", "").strip()
                TG_CHAT_ID = os.environ.get("TG_CHAT_ID", "").strip()

                def send_telegram(text: str) -> None:
                    if not (TG_BOT_TOKEN and TG_CHAT_ID):
                        return
                    try:
                        requests.post(
                            f"https://api.telegram.org/bot{TG_BOT_TOKEN}/sendMessage",
                            json={"chat_id": TG_CHAT_ID, "text": text},
                            timeout=15,
                        )
                    except Exception as exc:
                        print(f"[warn] telegram notify failed: {exc}", file=sys.stderr)

                def check_project() -> int:
                    if not GEMINI_API_KEY:
                        print("Missing GEMINI_API_KEY env var", file=sys.stderr)
                        return 2
                    resp = requests.get(
                        "https://generativelanguage.googleapis.com/v1beta/models?pageSize=1",
                        headers={"x-goog-api-key": GEMINI_API_KEY},
                        timeout=15,
                    )
                    print(f"HTTP {resp.status_code}")
                    if resp.status_code == 429:
                        msg = "[Gemini Monitor] HTTP 429 quota/rate limit hit. Switch manually or check billing in AI Studio."
                        print(msg)
                        send_telegram(msg)
                        return 1
                    if resp.status_code in (401, 403):
                        msg = f"[Gemini Monitor] HTTP {resp.status_code}: key invalid, restricted, or billing issue."
                        print(msg)
                        send_telegram(msg)
                        return 1
                    if not resp.ok:
                        msg = f"[Gemini Monitor] Unexpected HTTP {resp.status_code}."
                        print(msg)
                        send_telegram(msg)
                        return 1
                    print("OK — project reachable (note: REST headers do not expose live quota totals).")
                    return 0

                if __name__ == "__main__":
                    sys.exit(check_project())
            """.trimIndent()
            runCatching {
                repository.writeWorkspaceFile("gemini_project_monitor.py", script)
            }.onSuccess { file ->
                refreshWorkspaceFiles()
                _toastMessage.value = "Đã xuất ${file.name} vào Runtime Lab → Files (chạy trên PC/GitHub Actions)."
            }.onFailure { e ->
                _toastMessage.value = "Lỗi xuất script Python: ${e.localizedMessage}"
            }
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { repository.setThemeMode(mode) }
    }

    fun testConnection(candidate: HarnessConfig) {
        viewModelScope.launch {
            _isTestingConnection.value = true
            _connectionTestResult.value = null
            val res = repository.testConnection(candidate)
            _connectionTestResult.value = res
            _isTestingConnection.value = false
        }
    }

    // Zero-server on-device Telegram Bot controls
    fun verifyLocalBotToken(bridge: TelegramBridgeConfig) {
        viewModelScope.launch {
            _isBridgeBusy.value = true
            repository.saveTelegramBridgeConfig(bridge)
            val res = TelegramLocalBotEngine.verifyBotToken(bridge.telegramBotToken)
            if (res.success) {
                val username = TelegramLocalBotEngine.status.value.botUsername
                if (username.isNotBlank()) {
                    repository.saveTelegramBridgeConfig(bridge.copy(botUsername = username))
                }
            }
            _bridgeActionResult.value = res
            _isBridgeBusy.value = false
        }
    }

    fun startLocalBot(bridge: TelegramBridgeConfig, useForegroundService: Boolean) {
        viewModelScope.launch {
            if (!bridge.hasBotToken) {
                _toastMessage.value = "Hãy nhập Telegram Bot Token từ @BotFather trước."
                return@launch
            }
            repository.saveTelegramBridgeConfig(bridge)
            val app = getApplication<Application>()
            if (useForegroundService) {
                runCatching {
                    TelegramBotService.start(app)
                }.onFailure {
                    // Fallback gracefully to in-app Long Polling
                    TelegramLocalBotEngine.start(app)
                }
            } else {
                TelegramLocalBotEngine.start(app)
            }
            _toastMessage.value = "Đang khởi động Kaiser-Hub Bot trực tiếp trên máy..."
        }
    }

    fun stopLocalBot() {
        val app = getApplication<Application>()
        runCatching { TelegramBotService.stop(app) }
        TelegramLocalBotEngine.stop()
        _toastMessage.value = "Đã dừng Telegram Bot."
    }

    fun clearLocalBotLogs() {
        TelegramLocalBotEngine.clearLogs()
    }

    // 3-Tier Telegram & Cloud Runtime Bridge (Optional advanced mode)
    fun saveTelegramBridgeConfig(bridge: TelegramBridgeConfig) {
        viewModelScope.launch {
            repository.saveTelegramBridgeConfig(bridge)
            _toastMessage.value = "Đã lưu cấu hình Telegram & Cloud Runtime."
        }
    }

    fun checkRenderHealth(bridge: TelegramBridgeConfig) {
        viewModelScope.launch {
            _isBridgeBusy.value = true
            _bridgeActionResult.value = repository.checkRenderHealth(bridge)
            _isBridgeBusy.value = false
        }
    }

    fun registerTelegramWebhook(bridge: TelegramBridgeConfig) {
        viewModelScope.launch {
            _isBridgeBusy.value = true
            repository.saveTelegramBridgeConfig(bridge)
            _bridgeActionResult.value = repository.registerTelegramWebhook(bridge)
            _isBridgeBusy.value = false
        }
    }

    fun checkSkillManifest(bridge: TelegramBridgeConfig) {
        viewModelScope.launch {
            _isBridgeBusy.value = true
            _bridgeActionResult.value = repository.checkSkillManifest(bridge)
            _isBridgeBusy.value = false
        }
    }

    fun dispatchHeavyRuntime(bridge: TelegramBridgeConfig, runtimeType: String, inputPayload: String) {
        viewModelScope.launch {
            _isBridgeBusy.value = true
            repository.saveTelegramBridgeConfig(bridge)
            _bridgeActionResult.value = repository.dispatchHeavyRuntime(bridge, runtimeType, inputPayload)
            _isBridgeBusy.value = false
        }
    }

    fun exportBridgeStarterTemplates(bridge: TelegramBridgeConfig) {
        viewModelScope.launch {
            _isBridgeBusy.value = true
            runCatching { repository.exportBridgeStarterTemplates(bridge) }
                .onSuccess { files ->
                    refreshWorkspaceFiles()
                    _bridgeActionResult.value = BridgeActionResult(
                        success = true,
                        title = "Export Starter Kit",
                        statusCode = 200,
                        latencyMs = 0L,
                        message = "Đã xuất ${files.size} file vào dsh_workspace/: ${files.joinToString { it.name }}. Mở Lab → Files để xem và sao chép.",
                    )
                    _toastMessage.value = "Đã xuất 3 file mẫu vào Runtime Lab → Files."
                }
                .onFailure { e ->
                    _bridgeActionResult.value = BridgeActionResult(
                        success = false,
                        title = "Export Starter Kit",
                        statusCode = 0,
                        latencyMs = 0L,
                        message = "Lỗi xuất file mẫu: ${e.localizedMessage}",
                    )
                }
            _isBridgeBusy.value = false
        }
    }

    fun clearAllData() {
        viewModelScope.launch {
            repository.clearAllUserData()
            val latest = repository.getOrCreateLatestSession()
            _activeSessionId.value = latest.id
            refreshWorkspaceFiles()
            _toastMessage.value = "Đã đặt lại dữ liệu cục bộ."
        }
    }
}
