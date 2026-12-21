package com.example.data.runtime

import android.os.Build
import com.example.data.local.DshDao
import com.example.data.local.MemoryEntity
import com.example.data.local.ScheduleEntity
import com.example.data.local.SkillEntity
import com.example.data.model.RuntimeToolDescriptor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

typealias SubagentRunner = suspend (subagentId: String, task: String) -> String

class RuntimeToolRegistry(
    private val dao: DshDao,
    private val workspace: WorkspaceManager,
) {
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    val descriptors: List<RuntimeToolDescriptor> = listOf(
        RuntimeToolDescriptor(
            name = "skill_list",
            category = "Skills",
            description = "Liệt kê toàn bộ Runtime Skills hiện có và trạng thái bật/tắt.",
            sampleArgsJson = "{}",
        ),
        RuntimeToolDescriptor(
            name = "skill_load",
            category = "Skills",
            description = "Tải hướng dẫn chi tiết (lazy load) của một Runtime Skill theo slug.",
            sampleArgsJson = """{"slug":"code-architect"}""",
        ),
        RuntimeToolDescriptor(
            name = "memory_store",
            category = "Memory",
            description = "Lưu một ghi nhớ bền vững vào cơ sở dữ liệu Room trên thiết bị.",
            sampleArgsJson = """{"title":"Sở thích code","content":"Ưu tiên Kotlin + Jetpack Compose + MVVM","tags":"dev,android","importance":4,"pinned":true}""",
        ),
        RuntimeToolDescriptor(
            name = "memory_search",
            category = "Memory",
            description = "Tìm kiếm ghi nhớ đã lưu theo từ khóa hoặc tag.",
            sampleArgsJson = """{"query":"kotlin"}""",
        ),
        RuntimeToolDescriptor(
            name = "memory_delete",
            category = "Memory",
            description = "Xóa một ghi nhớ theo ID.",
            sampleArgsJson = """{"id":1}""",
        ),
        RuntimeToolDescriptor(
            name = "workspace_list_files",
            category = "Workspace",
            description = "Liệt kê các file trong thư mục sandbox cục bộ dsh_workspace/.",
            sampleArgsJson = "{}",
        ),
        RuntimeToolDescriptor(
            name = "workspace_read_file",
            category = "Workspace",
            description = "Đọc nội dung văn bản của một file trong dsh_workspace/.",
            sampleArgsJson = """{"name":"README.md"}""",
        ),
        RuntimeToolDescriptor(
            name = "workspace_write_file",
            category = "Workspace",
            description = "Tạo mới, ghi đè hoặc ghi nối thêm nội dung vào file trong dsh_workspace/.",
            sampleArgsJson = """{"name":"notes.md","content":"# Quick Note\nSaved directly on-device.","append":false}""",
        ),
        RuntimeToolDescriptor(
            name = "workspace_delete_file",
            category = "Workspace",
            description = "Xóa file trong dsh_workspace/.",
            sampleArgsJson = """{"name":"notes.md"}""",
        ),
        RuntimeToolDescriptor(
            name = "calculator_eval",
            category = "Utility",
            description = "Tính toán biểu thức toán học chính xác (sqrt, sin, cos, log, ^, %, pi, e).",
            sampleArgsJson = """{"expression":"(1250000 * 0.085) + sqrt(144)"}""",
        ),
        RuntimeToolDescriptor(
            name = "http_fetch",
            category = "Network",
            description = "Gửi yêu cầu HTTP GET thực tế tới URL/API JSON công khai từ điện thoại.",
            sampleArgsJson = """{"url":"https://api.github.com/repos/JetBrains/kotlin"}""",
        ),
        RuntimeToolDescriptor(
            name = "json_format",
            category = "Utility",
            description = "Kiểm tra hợp lệ và format đẹp chuỗi JSON kèm thống kê số key.",
            sampleArgsJson = """{"json":"{\"name\":\"Amen\",\"local\":true,\"tools\":18}"}""",
        ),
        RuntimeToolDescriptor(
            name = "text_stats",
            category = "Utility",
            description = "Đếm ký tự, số từ, số dòng và ước lượng số token của đoạn văn bản.",
            sampleArgsJson = """{"text":"Amen chạy trực tiếp trên Android không cần server."}""",
        ),
        RuntimeToolDescriptor(
            name = "datetime_now",
            category = "System",
            description = "Lấy ngày giờ hiện tại và múi giờ của thiết bị.",
            sampleArgsJson = "{}",
        ),
        RuntimeToolDescriptor(
            name = "device_info",
            category = "System",
            description = "Lấy thông tin cơ bản an toàn về môi trường Android (SDK, model, locale, RAM heap).",
            sampleArgsJson = "{}",
        ),
        RuntimeToolDescriptor(
            name = "schedule_list",
            category = "Automation",
            description = "Liệt kê các tác vụ tự động đã lên lịch trong app.",
            sampleArgsJson = "{}",
        ),
        RuntimeToolDescriptor(
            name = "schedule_create",
            category = "Automation",
            description = "Tạo mới một tác vụ tự động định kỳ lưu trong Room.",
            sampleArgsJson = """{"name":"Daily Brief","prompt":"Tóm tắt file README.md và kiểm tra bộ nhớ","interval":"Daily","subagent":"automation"}""",
        ),
        RuntimeToolDescriptor(
            name = "subagent_spawn",
            category = "Multi-Agent",
            description = "Ủy quyền một nhiệm vụ con cho Subagent chuyên biệt (coder, researcher, reviewer, automation).",
            sampleArgsJson = """{"subagent_id":"reviewer","task":"Review checklist bảo mật khi lưu API key."}""",
        ),
        RuntimeToolDescriptor(
            name = "batch_write_files",
            category = "Workspace",
            description = "Tạo cùng lúc nhiều file dự án thật (.py, .kt, .sh, .yml, CMakeLists.txt, .md, .json) vào dsh_workspace/.",
            sampleArgsJson = """{"files":[{"name":"hello.py","content":"print('Kaiser ready')"},{"name":"test_hello.py","content":"assert True"}]}""",
        ),
        RuntimeToolDescriptor(
            name = "export_github_build_workflow",
            category = "CI/CD",
            description = "Sinh file workflow GitHub Actions thật (.yml) cho build APK, thư viện NDK .so (arm64-v8a + armeabi-v7a), Python hoặc FFmpeg.",
            sampleArgsJson = """{"target":"ndk-so-arm64-arm32","filename":"build-ndk-so.yml"}""",
        ),
        RuntimeToolDescriptor(
            name = "github_install_skill",
            category = "Skills",
            description = "Cài động Skill từ repo GitHub (đọc metadata, SKILL.md / skill.json / README.md) vào Skills Registry để dùng ngay trên Telegram & Chat.",
            sampleArgsJson = """{"repo_url":"https://github.com/JetBrains/kotlin","custom_notes":"Ưu tiên idiomatic Kotlin."}""",
        ),
    )

    fun toOpenAiToolsJson(): JSONArray {
        val arr = JSONArray()
        fun addTool(name: String, desc: String, props: JSONObject, required: List<String> = emptyList()) {
            arr.put(
                JSONObject().apply {
                    put("type", "function")
                    put(
                        "function",
                        JSONObject().apply {
                            put("name", name)
                            put("description", desc)
                            put(
                                "parameters",
                                JSONObject().apply {
                                    put("type", "object")
                                    put("properties", props)
                                    if (required.isNotEmpty()) {
                                        put("required", JSONArray(required))
                                    }
                                }
                            )
                        }
                    )
                }
            )
        }

        addTool("skill_list", "List all available on-device runtime skills with slug, category, and enabled state.", JSONObject())
        addTool(
            "skill_load",
            "Dynamically load full instructions of a runtime skill by slug (DSH lazy skill loading).",
            JSONObject().put("slug", propString("Exact skill slug, e.g. code-architect")),
            listOf("slug"),
        )
        addTool(
            "memory_store",
            "Save a durable cross-session memory note into the local Room database.",
            JSONObject()
                .put("title", propString("Short memory title"))
                .put("content", propString("Concise fact, decision, or preference"))
                .put("tags", propString("Comma-separated tags"))
                .put("importance", propInt("Importance score from 1 to 5"))
                .put("pinned", propBool("Pin to always inject into context")),
            listOf("title", "content"),
        )
        addTool(
            "memory_search",
            "Search persistent on-device memories by keyword or tag.",
            JSONObject().put("query", propString("Search keyword (empty returns top memories)")),
        )
        addTool(
            "memory_delete",
            "Delete a memory entry by numeric ID.",
            JSONObject().put("id", propInt("Memory ID")),
            listOf("id"),
        )
        addTool("workspace_list_files", "List files in the sandboxed local folder dsh_workspace/.", JSONObject())
        addTool(
            "workspace_read_file",
            "Read a text file from dsh_workspace/.",
            JSONObject().put("name", propString("Filename inside dsh_workspace/")),
            listOf("name"),
        )
        addTool(
            "workspace_write_file",
            "Write or append text content to a file inside dsh_workspace/.",
            JSONObject()
                .put("name", propString("Filename, e.g. report.md"))
                .put("content", propString("File text content"))
                .put("append", propBool("Append instead of overwriting")),
            listOf("name", "content"),
        )
        addTool(
            "workspace_delete_file",
            "Delete a file inside dsh_workspace/.",
            JSONObject().put("name", propString("Filename to delete")),
            listOf("name"),
        )
        addTool(
            "calculator_eval",
            "Evaluate mathematical expressions accurately (supports + - * / ^ % sqrt sin cos tan log ln abs pi e).",
            JSONObject().put("expression", propString("Math expression")),
            listOf("expression"),
        )
        addTool(
            "http_fetch",
            "Fetch a public HTTPS URL or JSON API directly from the Android device (GET request).",
            JSONObject().put("url", propString("Full http/https URL")),
            listOf("url"),
        )
        addTool(
            "json_format",
            "Validate and pretty-print a JSON string.",
            JSONObject().put("json", propString("Raw JSON text")),
            listOf("json"),
        )
        addTool(
            "text_stats",
            "Count characters, words, lines, and estimated tokens of text.",
            JSONObject().put("text", propString("Text to analyze")),
            listOf("text"),
        )
        addTool("datetime_now", "Get current local date, time, epoch millis, and timezone.", JSONObject())
        addTool("device_info", "Get safe Android runtime info (API level, model, locale, JVM heap).", JSONObject())
        addTool("schedule_list", "List all saved automation schedules.", JSONObject())
        addTool(
            "schedule_create",
            "Create a recurring automation routine saved locally in the app.",
            JSONObject()
                .put("name", propString("Schedule name"))
                .put("prompt", propString("Task prompt executed when the routine runs"))
                .put("interval", propString("Manual, Hourly, Daily, or Weekly"))
                .put("subagent", propString("Optional subagent ID (default: automation)")),
            listOf("name", "prompt"),
        )
        addTool(
            "subagent_spawn",
            "Delegate a focused subtask to a specialized subagent (coder, researcher, reviewer, automation) and return its response.",
            JSONObject()
                .put("subagent_id", propString("Subagent ID: coder | researcher | reviewer | automation"))
                .put("task", propString("Clear self-contained task prompt for the subagent")),
            listOf("subagent_id", "task"),
        )
        addTool(
            "batch_write_files",
            "Create or overwrite multiple real project files inside dsh_workspace/ in a single call.",
            JSONObject().put(
                "files",
                JSONObject()
                    .put("type", "array")
                    .put("description", "List of files to write")
                    .put(
                        "items",
                        JSONObject()
                            .put("type", "object")
                            .put(
                                "properties",
                                JSONObject()
                                    .put("name", propString("Filename relative to dsh_workspace/"))
                                    .put("content", propString("Full file content"))
                                    .put("append", propBool("If true, append instead of overwriting")),
                            )
                            .put("required", JSONArray().put("name").put("content")),
                    ),
            ),
            listOf("files"),
        )
        addTool(
            "export_github_build_workflow",
            "Generate a real GitHub Actions CI/CD workflow YAML for building Android APK, NDK .so (arm64-v8a + armeabi-v7a), Python tests/packaging, or FFmpeg media jobs.",
            JSONObject()
                .put("target", propString("One of: android-apk | ndk-so-arm64-arm32 | python-data | ffmpeg"))
                .put("filename", propString("Optional YAML filename saved in dsh_workspace/")),
            listOf("target"),
        )
        addTool(
            "github_install_skill",
            "Dynamically install a declarative Skill from a public GitHub repository (fetches metadata, SKILL.md, skill.json, or README.md via GitHub API) into the local Skills Registry for immediate use.",
            JSONObject()
                .put("repo_url", propString("GitHub repo URL or owner/repo (e.g. https://github.com/owner/repo)"))
                .put("custom_name", propString("Optional custom display name"))
                .put("custom_notes", propString("Optional custom operator instructions appended to the skill")),
            listOf("repo_url"),
        )
        return arr
    }

    suspend fun execute(
        toolName: String,
        argumentsJson: String,
        subagentRunner: SubagentRunner? = null,
    ): Result<String> = runCatching {
        val args = try {
            if (argumentsJson.isBlank()) JSONObject() else JSONObject(argumentsJson)
        } catch (_: Exception) {
            JSONObject()
        }

        when (toolName) {
            "skill_list" -> {
                val skills = dao.getAllSkillsOnce()
                val arr = JSONArray()
                skills.forEach {
                    arr.put(
                        JSONObject()
                            .put("slug", it.slug)
                            .put("name", it.name)
                            .put("category", it.category)
                            .put("enabled", it.isEnabled)
                            .put("description", it.description)
                    )
                }
                JSONObject().put("count", skills.size).put("skills", arr).toString(2)
            }

            "skill_load" -> {
                val slug = args.optString("slug").trim()
                val skill = dao.getSkillBySlug(slug)
                    ?: error("Skill '$slug' not found. Call skill_list to inspect available slugs.")
                JSONObject()
                    .put("slug", skill.slug)
                    .put("name", skill.name)
                    .put("category", skill.category)
                    .put("boundTools", skill.boundTools)
                    .put("systemPrompt", skill.systemPrompt)
                    .toString(2)
            }

            "memory_store" -> {
                val title = args.optString("title").trim().ifBlank { "Untitled Memory" }
                val content = args.optString("content").trim()
                require(content.isNotEmpty()) { "content is required." }
                val tags = args.optString("tags", "general").trim().ifBlank { "general" }
                val importance = args.optInt("importance", 3).coerceIn(1, 5)
                val pinned = args.optBoolean("pinned", false)
                val id = dao.upsertMemory(
                    MemoryEntity(
                        title = title,
                        content = content,
                        tags = tags,
                        importance = importance,
                        isPinned = pinned,
                    )
                )
                JSONObject()
                    .put("saved", true)
                    .put("id", id)
                    .put("title", title)
                    .put("importance", importance)
                    .toString(2)
            }

            "memory_search" -> {
                val q = args.optString("query").trim().lowercase()
                val all = dao.getAllMemoriesOnce()
                val matches = if (q.isEmpty()) {
                    all.take(10)
                } else {
                    all.filter {
                        it.title.lowercase().contains(q) ||
                            it.content.lowercase().contains(q) ||
                            it.tags.lowercase().contains(q)
                    }.take(10)
                }
                matches.forEach { dao.touchMemory(it.id) }
                val arr = JSONArray()
                matches.forEach {
                    arr.put(
                        JSONObject()
                            .put("id", it.id)
                            .put("title", it.title)
                            .put("content", it.content)
                            .put("tags", it.tags)
                            .put("importance", it.importance)
                            .put("pinned", it.isPinned)
                    )
                }
                JSONObject().put("matches", matches.size).put("memories", arr).toString(2)
            }

            "memory_delete" -> {
                val id = args.optLong("id", -1L)
                require(id > 0) { "Valid numeric id is required." }
                dao.deleteMemoryById(id)
                JSONObject().put("deleted", true).put("id", id).toString(2)
            }

            "workspace_list_files" -> {
                val files = workspace.listFiles()
                val arr = JSONArray()
                files.forEach {
                    arr.put(
                        JSONObject()
                            .put("name", it.name)
                            .put("sizeBytes", it.sizeBytes)
                            .put("extension", it.extension)
                    )
                }
                JSONObject().put("count", files.size).put("files", arr).toString(2)
            }

            "workspace_read_file" -> {
                val name = args.optString("name").trim()
                require(name.isNotEmpty()) { "name is required." }
                val text = workspace.readFile(name)
                val truncated = text.take(8000)
                JSONObject()
                    .put("name", name)
                    .put("lengthChars", text.length)
                    .put("truncated", text.length > truncated.length)
                    .put("content", truncated)
                    .toString(2)
            }

            "workspace_write_file" -> {
                val name = args.optString("name").trim()
                val content = args.optString("content")
                val append = args.optBoolean("append", false)
                require(name.isNotEmpty()) { "name is required." }
                val info = workspace.writeFile(name, content, append)
                JSONObject()
                    .put("saved", true)
                    .put("name", info.name)
                    .put("sizeBytes", info.sizeBytes)
                    .put("append", append)
                    .toString(2)
            }

            "workspace_delete_file" -> {
                val name = args.optString("name").trim()
                require(name.isNotEmpty()) { "name is required." }
                val deleted = workspace.deleteFile(name)
                JSONObject().put("deleted", deleted).put("name", name).toString(2)
            }

            "calculator_eval" -> {
                val expr = args.optString("expression").trim()
                val result = SafeMathEvaluator.evaluate(expr)
                JSONObject()
                    .put("expression", expr)
                    .put("result", result)
                    .toString(2)
            }

            "http_fetch" -> withContext(Dispatchers.IO) {
                val url = args.optString("url").trim()
                require(url.startsWith("https://") || url.startsWith("http://")) {
                    "URL must start with http:// or https://"
                }
                val startNs = System.nanoTime()
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", "Amen-Android/1.0")
                    .get()
                    .build()
                httpClient.newCall(req).execute().use { res ->
                    val latency = (System.nanoTime() - startNs) / 1_000_000L
                    val raw = res.body?.string().orEmpty()
                    val cleaned = if (res.header("Content-Type").orEmpty().contains("html", ignoreCase = true)) {
                        raw.replace(Regex("<script[\\s\\S]*?</script>", RegexOption.IGNORE_CASE), " ")
                            .replace(Regex("<style[\\s\\S]*?</style>", RegexOption.IGNORE_CASE), " ")
                            .replace(Regex("<[^>]+>"), " ")
                            .replace(Regex("\\s+"), " ")
                            .trim()
                    } else {
                        raw
                    }
                    val snippet = cleaned.take(4500)
                    JSONObject()
                        .put("url", url)
                        .put("statusCode", res.code)
                        .put("latencyMs", latency)
                        .put("truncated", cleaned.length > snippet.length)
                        .put("body", snippet)
                        .toString(2)
                }
            }

            "json_format" -> {
                val raw = args.optString("json").trim()
                if (raw.startsWith("[")) {
                    val arr = JSONArray(raw)
                    JSONObject().put("valid", true).put("type", "array").put("items", arr.length())
                        .put("formatted", arr.toString(2)).toString(2)
                } else {
                    val obj = JSONObject(raw)
                    JSONObject().put("valid", true).put("type", "object").put("keys", obj.length())
                        .put("formatted", obj.toString(2)).toString(2)
                }
            }

            "text_stats" -> {
                val text = args.optString("text")
                val words = if (text.isBlank()) 0 else text.trim().split(Regex("\\s+")).size
                val lines = if (text.isEmpty()) 0 else text.lines().size
                val estTokens = ((text.length / 3.8).toInt()).coerceAtLeast(if (text.isBlank()) 0 else 1)
                JSONObject()
                    .put("characters", text.length)
                    .put("words", words)
                    .put("lines", lines)
                    .put("estimatedTokens", estTokens)
                    .toString(2)
            }

            "datetime_now" -> {
                val now = Date()
                val tz = TimeZone.getDefault()
                val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss z", Locale.getDefault()).apply {
                    timeZone = tz
                }
                JSONObject()
                    .put("formatted", fmt.format(now))
                    .put("timezone", tz.id)
                    .put("epochMs", now.time)
                    .toString(2)
            }

            "device_info" -> {
                val rt = Runtime.getRuntime()
                val usedMb = (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024)
                val maxMb = rt.maxMemory() / (1024 * 1024)
                JSONObject()
                    .put("device", "${Build.MANUFACTURER} ${Build.MODEL}")
                    .put("androidSdk", Build.VERSION.SDK_INT)
                    .put("androidRelease", Build.VERSION.RELEASE)
                    .put("locale", Locale.getDefault().toLanguageTag())
                    .put("heapUsedMb", usedMb)
                    .put("heapMaxMb", maxMb)
                    .put("runtime", "Amen On-Device")
                    .toString(2)
            }

            "schedule_list" -> {
                val items = dao.getAllSchedulesOnce()
                val arr = JSONArray()
                items.forEach {
                    arr.put(
                        JSONObject()
                            .put("id", it.id)
                            .put("name", it.name)
                            .put("interval", it.intervalLabel)
                            .put("subagent", it.subagentId)
                            .put("enabled", it.isEnabled)
                            .put("lastStatus", it.lastStatus)
                    )
                }
                JSONObject().put("count", items.size).put("schedules", arr).toString(2)
            }

            "schedule_create" -> {
                val name = args.optString("name").trim().ifBlank { "Agent Routine" }
                val prompt = args.optString("prompt").trim()
                require(prompt.isNotEmpty()) { "prompt is required." }
                val interval = args.optString("interval", "Manual").trim().ifBlank { "Manual" }
                val subagent = args.optString("subagent", "automation").trim().ifBlank { "automation" }
                val id = dao.upsertSchedule(
                    ScheduleEntity(
                        name = name,
                        prompt = prompt,
                        subagentId = subagent,
                        intervalLabel = interval,
                    )
                )
                JSONObject()
                    .put("created", true)
                    .put("id", id)
                    .put("name", name)
                    .put("interval", interval)
                    .toString(2)
            }

            "subagent_spawn" -> {
                val targetId = args.optString("subagent_id", "researcher").trim().ifBlank { "researcher" }
                val task = args.optString("task").trim()
                require(task.isNotEmpty()) { "task is required." }
                if (subagentRunner == null) {
                    error("subagent_spawn requires an active LLM session with an API key configured.")
                }
                val result = subagentRunner(targetId, task)
                JSONObject()
                    .put("subagent", targetId)
                    .put("response", result)
                    .toString(2)
            }

            "batch_write_files" -> {
                val filesArr = args.optJSONArray("files")
                    ?: error("files array is required.")
                require(filesArr.length() > 0) { "files array must not be empty." }
                require(filesArr.length() <= 30) { "Maximum 30 files per batch write." }
                val written = JSONArray()
                for (i in 0 until filesArr.length()) {
                    val item = filesArr.optJSONObject(i)
                        ?: error("files[$i] must be an object with name and content.")
                    val name = item.optString("name").trim()
                    require(name.isNotEmpty()) { "files[$i].name is required." }
                    val content = item.optString("content")
                    val append = item.optBoolean("append", false)
                    val info = workspace.writeFile(name, content, append)
                    written.put(
                        JSONObject()
                            .put("name", info.name)
                            .put("sizeBytes", info.sizeBytes)
                            .put("append", append)
                    )
                }
                JSONObject()
                    .put("saved", true)
                    .put("writtenCount", written.length())
                    .put("files", written)
                    .toString(2)
            }

            "export_github_build_workflow" -> {
                val rawTarget = args.optString("target", "android-apk").trim().lowercase()
                val normalizedTarget = when (rawTarget) {
                    "android-apk", "apk", "android" -> "android-apk"
                    "ndk-so-arm64-arm32", "ndk", "so", "arm64", "arm32" -> "ndk-so-arm64-arm32"
                    "python-data", "python", "py" -> "python-data"
                    "ffmpeg", "video", "media" -> "ffmpeg"
                    else -> error("Unsupported target '$rawTarget'. Use: android-apk | ndk-so-arm64-arm32 | python-data | ffmpeg.")
                }
                val defaultName = when (normalizedTarget) {
                    "android-apk" -> "build-android-apk.yml"
                    "ndk-so-arm64-arm32" -> "build-ndk-so.yml"
                    "python-data" -> "ci-python-tests.yml"
                    else -> "run-ffmpeg-media.yml"
                }
                val requestedName = args.optString("filename", defaultName).trim().ifBlank { defaultName }
                val safeName = if (requestedName.endsWith(".yml") || requestedName.endsWith(".yaml")) {
                    requestedName
                } else {
                    "$requestedName.yml"
                }
                val yaml = buildGitHubWorkflowYaml(normalizedTarget)
                val info = workspace.writeFile(safeName, yaml, append = false)
                JSONObject()
                    .put("saved", true)
                    .put("filename", info.name)
                    .put("sizeBytes", info.sizeBytes)
                    .put("target", normalizedTarget)
                    .put("note", "Đưa file này vào .github/workflows/ trên repo GitHub của bạn để chạy build thật trên ubuntu-latest.")
                    .toString(2)
            }

            "github_install_skill" -> withContext(Dispatchers.IO) {
                installSkillFromGitHub(
                    rawUrl = args.optString("repo_url").ifBlank { args.optString("url") }.trim(),
                    customName = args.optString("custom_name").trim(),
                    customNotes = args.optString("custom_notes").trim(),
                )
            }

            else -> error("Unknown runtime tool: $toolName")
        }
    }

    private suspend fun installSkillFromGitHub(
        rawUrl: String,
        customName: String,
        customNotes: String,
    ): String {
        require(rawUrl.isNotBlank()) { "repo_url is required (e.g. https://github.com/owner/repo)." }
        val parsed = parseGitHubRepoRef(rawUrl)
            ?: error("Không nhận diện được link GitHub hợp lệ. Hãy dùng dạng https://github.com/owner/repo hoặc owner/repo.")

        val repoApiUrl = "https://api.github.com/repos/${parsed.owner}/${parsed.repo}"
        val metaJson = httpGetText(repoApiUrl, accept = "application/vnd.github+json")
            ?: error("Không truy cập được repo GitHub ${parsed.owner}/${parsed.repo} (kiểm tra repo public hoặc kết nối mạng).")
        val meta = runCatching { JSONObject(metaJson) }.getOrNull()
            ?: error("GitHub API trả dữ liệu không hợp lệ cho ${parsed.owner}/${parsed.repo}.")

        val defaultBranch = parsed.branchHint ?: meta.optString("default_branch", "main").ifBlank { "main" }
        val description = meta.optString("description", "").takeIf { it != "null" && it.isNotBlank() }
            ?: "Skill động cài từ GitHub ${parsed.owner}/${parsed.repo}"
        val stars = meta.optInt("stargazers_count", 0)
        val language = meta.optString("language", "").takeIf { it != "null" }.orEmpty()
        val topicsArr = meta.optJSONArray("topics")
        val topics = buildList {
            if (topicsArr != null) {
                for (i in 0 until topicsArr.length()) {
                    val t = topicsArr.optString(i).trim()
                    if (t.isNotEmpty()) add(t)
                }
            }
        }

        // Inspect root contents to discover skill docs & executable files (read-only)
        val rootFiles = mutableListOf<String>()
        val detectedCodeFiles = mutableListOf<String>()
        val contentsBody = httpGetText(
            "https://api.github.com/repos/${parsed.owner}/${parsed.repo}/contents?ref=$defaultBranch",
            accept = "application/vnd.github+json",
        )
        if (!contentsBody.isNullOrBlank() && contentsBody.trimStart().startsWith("[")) {
            val arr = runCatching { JSONArray(contentsBody) }.getOrNull()
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val entry = arr.optJSONObject(i) ?: continue
                    val name = entry.optString("name").trim()
                    if (name.isEmpty()) continue
                    rootFiles += name
                    val lower = name.lowercase()
                    if (lower.endsWith(".py") || lower.endsWith(".js") || lower.endsWith(".ts") ||
                        lower.endsWith(".sh") || lower.endsWith(".go") || lower.endsWith(".rs") ||
                        lower == "dockerfile" || lower == "cmakelists.txt" || lower == "package.json" ||
                        lower == "requirements.txt" || lower == "pyproject.toml"
                    ) {
                        detectedCodeFiles += name
                    }
                }
            }
        }

        val candidates = buildList {
            parsed.fileHint?.let { add(it) }
            add("SKILL.md")
            add("skill.md")
            add("skill.json")
            add("kaiser-tools.json")
            add("tools.json")
            add("README.md")
            add("readme.md")
        }.distinct()

        var chosenSource = ""
        var fetchedDoc = ""
        for (candidate in candidates) {
            val rawEndpoint = "https://raw.githubusercontent.com/${parsed.owner}/${parsed.repo}/$defaultBranch/$candidate"
            val text = httpGetText(rawEndpoint, accept = "text/plain")
            if (!text.isNullOrBlank()) {
                chosenSource = candidate
                fetchedDoc = text.trim()
                break
            }
        }

        // Check optional declarative tool manifests (read-only JSON reference)
        val manifestCandidates = listOf("kaiser-tools.json", "tools.json", "mcp.json", "skill.json")
        var manifestName = ""
        var manifestContent = ""
        for (m in manifestCandidates) {
            if (rootFiles.isNotEmpty() && rootFiles.none { it.equals(m, ignoreCase = true) }) continue
            val rawManifest = httpGetText(
                "https://raw.githubusercontent.com/${parsed.owner}/${parsed.repo}/$defaultBranch/$m",
                accept = "text/plain",
            )
            if (!rawManifest.isNullOrBlank() && rawManifest.trimStart().startsWith("{")) {
                manifestName = m
                manifestContent = rawManifest.trim().take(12_000)
                break
            }
        }

        // Check .github/workflows YAML templates (safe CI/CD definitions, up to 3 files)
        val savedWorkflows = mutableListOf<String>()
        val wfBody = httpGetText(
            "https://api.github.com/repos/${parsed.owner}/${parsed.repo}/contents/.github/workflows?ref=$defaultBranch",
            accept = "application/vnd.github+json",
        )
        if (!wfBody.isNullOrBlank() && wfBody.trimStart().startsWith("[")) {
            val wfArr = runCatching { JSONArray(wfBody) }.getOrNull()
            if (wfArr != null) {
                for (i in 0 until wfArr.length()) {
                    if (savedWorkflows.size >= 3) break
                    val entry = wfArr.optJSONObject(i) ?: continue
                    val wfName = entry.optString("name").trim()
                    if (!wfName.endsWith(".yml", ignoreCase = true) && !wfName.endsWith(".yaml", ignoreCase = true)) continue
                    val wfRaw = httpGetText(
                        "https://raw.githubusercontent.com/${parsed.owner}/${parsed.repo}/$defaultBranch/.github/workflows/$wfName",
                        accept = "text/plain",
                    )
                    if (!wfRaw.isNullOrBlank()) {
                        val safeSlug = "${parsed.repo}_$wfName".lowercase(Locale.ROOT).replace(Regex("[^a-z0-9._-]+"), "-")
                        val outName = "wf_$safeSlug"
                        workspace.writeFile(outName, wfRaw.take(12_000), append = false)
                        savedWorkflows += outName
                    }
                }
            }
        }

        val slug = "gh-${parsed.owner}-${parsed.repo}"
            .lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9-]+"), "-")
            .trim('-')
            .take(48)
        val displayName = customName.ifBlank { parsed.repo }
        val docClipped = fetchedDoc.take(7000)

        var savedManifestFile = ""
        if (manifestContent.isNotBlank()) {
            val mOutName = "manifest_${slug}_${manifestName.lowercase(Locale.ROOT)}"
            workspace.writeFile(mOutName, manifestContent, append = false)
            savedManifestFile = mOutName
        }

        val savedDocName = "skill_${slug}.md"
        val savedDocContent = buildString {
            appendLine("# $displayName (${parsed.owner}/${parsed.repo})")
            appendLine("- Source: https://github.com/${parsed.owner}/${parsed.repo}")
            appendLine("- Branch: $defaultBranch")
            appendLine("- Source doc: ${chosenSource.ifBlank { "(metadata only)" }}")
            if (stars > 0) appendLine("- Stars: $stars")
            if (language.isNotBlank()) appendLine("- Language: $language")
            if (savedManifestFile.isNotBlank()) appendLine("- Declarative manifest: $savedManifestFile")
            if (savedWorkflows.isNotEmpty()) appendLine("- Saved GitHub Actions workflows: ${savedWorkflows.joinToString(", ")}")
            if (rootFiles.isNotEmpty()) appendLine("- Root files: ${rootFiles.take(30).joinToString(", ")}")
            if (detectedCodeFiles.isNotEmpty()) {
                appendLine("- Detected code/tooling files (read-only reference): ${detectedCodeFiles.joinToString(", ")}")
            }
            if (customNotes.isNotBlank()) {
                appendLine()
                appendLine("## Operator Custom Notes")
                appendLine(customNotes)
            }
            if (docClipped.isNotBlank()) {
                appendLine()
                appendLine("## Imported Content ($chosenSource)")
                appendLine(docClipped)
            }
        }
        val docInfo = workspace.writeFile(savedDocName, savedDocContent, append = false)

        val skillPrompt = buildString {
            appendLine("Bạn đang áp dụng Skill/Tool Repo cài động từ GitHub: ${parsed.owner}/${parsed.repo} (branch `$defaultBranch`).")
            appendLine("Source: https://github.com/${parsed.owner}/${parsed.repo}")
            appendLine("Mô tả repo: $description")
            if (savedManifestFile.isNotBlank()) {
                appendLine("Manifest công cụ khai báo đã lưu tại: `dsh_workspace/$savedManifestFile` (đọc bằng `workspace_read_file`).")
            }
            if (savedWorkflows.isNotEmpty()) {
                appendLine("Workflow GitHub Actions đã tải về: ${savedWorkflows.joinToString(", ") { "`dsh_workspace/$it`" }}.")
            }
            if (rootFiles.isNotEmpty()) {
                appendLine("Cấu trúc file gốc: ${rootFiles.take(25).joinToString(", ")}")
            }
            if (detectedCodeFiles.isNotEmpty()) {
                appendLine("File mã/công cụ phát hiện trong repo (chỉ tham chiếu — KHÔNG thực thi trực tiếp trên Android): ${detectedCodeFiles.joinToString(", ")}.")
                appendLine("Nếu người dùng cần chạy mã/script từ repo này, hãy hướng dẫn hoặc xuất workflow GitHub Actions bằng `export_github_build_workflow` / `batch_write_files`.")
            }
            if (customNotes.isNotBlank()) {
                appendLine()
                appendLine("## Tùy biến riêng của người dùng")
                appendLine(customNotes)
            }
            if (docClipped.isNotBlank()) {
                appendLine()
                appendLine("## Hướng dẫn từ `$chosenSource` (trích lược)")
                appendLine(docClipped.take(4500))
            }
            appendLine()
            append("Chi tiết đầy đủ đã lưu tại `dsh_workspace/$savedDocName` (đọc lại bằng `workspace_read_file` khi cần).")
        }

        val keywords = (listOf(parsed.repo.lowercase(), parsed.owner.lowercase()) + topics.map { it.lowercase() })
            .distinct()
            .take(10)
            .joinToString(",")

        val entity = SkillEntity(
            slug = slug,
            name = displayName,
            description = description.take(180),
            category = "GitHub",
            triggerKeywords = keywords,
            systemPrompt = skillPrompt,
            boundTools = "workspace_read_file,workspace_write_file,batch_write_files,export_github_build_workflow,http_fetch",
            isEnabled = true,
            isBuiltIn = false,
            updatedAt = System.currentTimeMillis(),
        )
        dao.upsertSkill(entity)

        return JSONObject()
            .put("installed", true)
            .put("slug", slug)
            .put("name", displayName)
            .put("repo", "${parsed.owner}/${parsed.repo}")
            .put("branch", defaultBranch)
            .put("stars", stars)
            .put("sourceDoc", chosenSource.ifBlank { "metadata-only" })
            .put("savedWorkspaceFile", docInfo.name)
            .put("savedManifestFile", savedManifestFile)
            .put("savedWorkflows", JSONArray(savedWorkflows))
            .put("detectedCodeFiles", JSONArray(detectedCodeFiles))
            .put("note", "Skill/Repo công cụ đã kích hoạt ngay trong Skills Registry (tự dùng được trên Telegram & Chat). File tài liệu, manifest JSON và workflow YAML lưu sẵn trong dsh_workspace/. Lưu ý bảo mật Android: mã thực thi (.py/.js/.sh/.so) không nạp động trực tiếp trên điện thoại mà chạy qua GitHub Actions.")
            .toString(2)
    }

    private data class GitHubRepoRef(
        val owner: String,
        val repo: String,
        val branchHint: String? = null,
        val fileHint: String? = null,
    )

    private fun parseGitHubRepoRef(raw: String): GitHubRepoRef? {
        val cleaned = raw.trim().removeSuffix("/")
        val segmentPattern = "[A-Za-z0-9_.-]+"
        val blobRegex = Regex("^(?:https?://)?github\\.com/($segmentPattern)/($segmentPattern)/(?:blob|tree)/($segmentPattern)/(.+)$", RegexOption.IGNORE_CASE)
        blobRegex.find(cleaned)?.let { m ->
            return GitHubRepoRef(
                owner = m.groupValues[1],
                repo = m.groupValues[2].removeSuffix(".git"),
                branchHint = m.groupValues[3],
                fileHint = m.groupValues[4].trimStart('/'),
            )
        }
        val urlRegex = Regex("^(?:https?://)?github\\.com/($segmentPattern)/($segmentPattern)(?:\\.git)?/?$", RegexOption.IGNORE_CASE)
        urlRegex.find(cleaned)?.let { m ->
            return GitHubRepoRef(owner = m.groupValues[1], repo = m.groupValues[2].removeSuffix(".git"))
        }
        val shortRegex = Regex("^($segmentPattern)/($segmentPattern)$")
        shortRegex.find(cleaned)?.let { m ->
            return GitHubRepoRef(owner = m.groupValues[1], repo = m.groupValues[2].removeSuffix(".git"))
        }
        return null
    }

    private fun httpGetText(url: String, accept: String): String? = runCatching {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "Amen-Android/1.0")
            .header("Accept", accept)
            .get()
            .build()
        httpClient.newCall(req).execute().use { res ->
            if (!res.isSuccessful) return@use null
            res.body?.string()
        }
    }.getOrNull()

    private fun buildGitHubWorkflowYaml(target: String): String = when (target) {
        "android-apk" -> """
            name: Build Android APK
            on:
              workflow_dispatch:
              push:
                branches: [main]

            jobs:
              build-apk:
                runs-on: ubuntu-latest
                steps:
                  - uses: actions/checkout@v4
                  - uses: actions/setup-java@v4
                    with:
                      distribution: temurin
                      java-version: '17'
                  - uses: gradle/actions/setup-gradle@v4
                  - name: Build Debug APK
                    run: chmod +x gradlew && ./gradlew assembleDebug
                  - name: Upload APK artifact
                    uses: actions/upload-artifact@v4
                    with:
                      name: android-debug-apk
                      path: app/build/outputs/apk/debug/*.apk
        """.trimIndent()

        "ndk-so-arm64-arm32" -> """
            name: Build NDK Native .so (arm64-v8a + armeabi-v7a)
            on:
              workflow_dispatch:
              push:
                branches: [main]

            jobs:
              build-so:
                runs-on: ubuntu-latest
                strategy:
                  matrix:
                    abi: [arm64-v8a, armeabi-v7a]
                steps:
                  - uses: actions/checkout@v4
                  - uses: android-actions/setup-android@v3
                  - name: Install NDK & CMake
                    run: sdkmanager "ndk;26.1.10909125" "cmake;3.22.1"
                  - name: Configure and build ${'$'}{{ matrix.abi }}
                    run: |
                      NDK_ROOT="${'$'}ANDROID_HOME/ndk/26.1.10909125"
                      cmake -S . -B "build-${'$'}{{ matrix.abi }}" \
                        -DCMAKE_TOOLCHAIN_FILE="${'$'}NDK_ROOT/build/cmake/android.toolchain.cmake" \
                        -DANDROID_ABI="${'$'}{{ matrix.abi }}" \
                        -DANDROID_PLATFORM=android-24 \
                        -DCMAKE_BUILD_TYPE=Release
                      cmake --build "build-${'$'}{{ matrix.abi }}" --parallel
                  - name: Upload .so artifact (${'$'}{{ matrix.abi }})
                    uses: actions/upload-artifact@v4
                    with:
                      name: native-so-${'$'}{{ matrix.abi }}
                      path: build-${'$'}{{ matrix.abi }}/**/*.so
        """.trimIndent()

        "python-data" -> """
            name: Python CI & Artifact Packaging
            on:
              workflow_dispatch:
              push:
                branches: [main]

            jobs:
              python-ci:
                runs-on: ubuntu-latest
                steps:
                  - uses: actions/checkout@v4
                  - uses: actions/setup-python@v5
                    with:
                      python-version: '3.12'
                  - name: Install dependencies
                    run: |
                      python -m pip install --upgrade pip
                      if [ -f requirements.txt ]; then pip install -r requirements.txt; fi
                      pip install pytest
                  - name: Run tests
                    run: pytest -q
                  - name: Upload workspace output
                    if: always()
                    uses: actions/upload-artifact@v4
                    with:
                      name: python-output
                      path: dist/
                      if-no-files-found: ignore
        """.trimIndent()

        else -> """
            name: FFmpeg Media Job
            on:
              workflow_dispatch:
                inputs:
                  ffmpeg_args:
                    description: 'FFmpeg arguments (safe media processing)'
                    required: false
                    default: '-version'

            jobs:
              media-job:
                runs-on: ubuntu-latest
                steps:
                  - uses: actions/checkout@v4
                  - name: Install FFmpeg
                    run: sudo apt-get update && sudo apt-get install -y ffmpeg
                  - name: Run FFmpeg task
                    run: ffmpeg ${'$'}{{ inputs.ffmpeg_args || '-version' }}
                  - name: Upload media output
                    uses: actions/upload-artifact@v4
                    with:
                      name: ffmpeg-output
                      path: output/*
                      if-no-files-found: ignore
        """.trimIndent()
    }

    private fun propString(desc: String) = JSONObject().put("type", "string").put("description", desc)
    private fun propInt(desc: String) = JSONObject().put("type", "integer").put("description", desc)
    private fun propBool(desc: String) = JSONObject().put("type", "boolean").put("description", desc)
}
