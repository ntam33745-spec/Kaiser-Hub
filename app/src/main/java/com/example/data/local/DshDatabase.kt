package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        SessionEntity::class,
        MessageEntity::class,
        SkillEntity::class,
        SubagentEntity::class,
        MemoryEntity::class,
        ScheduleEntity::class,
        ScheduleLogEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class DshDatabase : RoomDatabase() {
    abstract fun dshDao(): DshDao

    companion object {
        @Volatile
        private var INSTANCE: DshDatabase? = null

        fun getInstance(context: Context): DshDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    DshDatabase::class.java,
                    "deepsheek_hanlless.db",
                ).build().also { INSTANCE = it }
            }
    }
}

object DefaultHarnessSeeds {
    val skills: List<SkillEntity> = listOf(
        SkillEntity(
            slug = "deep-research",
            name = "Deep Research Agent",
            description = "Phân tích đa chiều, thu thập dữ liệu qua http_fetch, tổng hợp báo cáo có cấu trúc rõ ràng.",
            category = "Research",
            triggerKeywords = "research, tìm hiểu, phân tích, tra cứu, web, url, báo cáo",
            systemPrompt = """
                You are operating under the Deep Research Runtime Skill.
                Workflow:
                1. Break complex topics into 2-4 focused sub-questions.
                2. When a URL or public JSON endpoint is provided, call `http_fetch` to inspect real content.
                3. Cross-check findings with `memory_search` to avoid repeating prior research.
                4. Deliver a crisp executive summary, key facts with sources, risks/caveats, and next steps.
                5. Offer to save critical insights via `memory_store` or `workspace_write_file`.
            """.trimIndent(),
            boundTools = "http_fetch,memory_search,memory_store,workspace_write_file,subagent_spawn",
            isEnabled = true,
            isBuiltIn = true,
        ),
        SkillEntity(
            slug = "code-architect",
            name = "Code Architect & Debugger",
            description = "Thiết kế kiến trúc phần mềm, review code, debug lỗi và lưu snippet vào workspace.",
            category = "Coding",
            triggerKeywords = "code, bug, debug, kotlin, python, android, architecture, refactor, json",
            systemPrompt = """
                You are operating under the Code Architect Runtime Skill.
                Workflow:
                1. Identify root cause or design constraints before proposing code.
                2. Provide clean, idiomatic, production-ready code with concise explanations.
                3. Validate JSON snippets with `json_format` when working with API schemas or configs.
                4. Save generated scripts, configs, or markdown specs into `dsh_workspace/` using `workspace_write_file` when requested.
            """.trimIndent(),
            boundTools = "workspace_write_file,workspace_read_file,workspace_list_files,json_format,calculator_eval",
            isEnabled = true,
            isBuiltIn = true,
        ),
        SkillEntity(
            slug = "workspace-ops",
            name = "Workspace File Manager",
            description = "Đọc, ghi, liệt kê, tổ chức file cục bộ trong sandbox dsh_workspace/ ngay trên điện thoại.",
            category = "Core",
            triggerKeywords = "file, workspace, ghi file, đọc file, lưu, folder, markdown, export",
            systemPrompt = """
                You are operating under the Workspace Ops Runtime Skill.
                Manage all user documents safely inside the app's sandboxed `dsh_workspace/` folder.
                Always inspect existing files with `workspace_list_files` before overwriting, and report exact filenames and byte sizes after every write.
            """.trimIndent(),
            boundTools = "workspace_list_files,workspace_read_file,workspace_write_file,workspace_delete_file",
            isEnabled = true,
            isBuiltIn = true,
        ),
        SkillEntity(
            slug = "memory-curator",
            name = "Memory Curator",
            description = "Lưu trữ và truy xuất tri thức xuyên suốt các phiên chat với mức độ ưu tiên & thẻ phân loại.",
            category = "Core",
            triggerKeywords = "nhớ, ghi nhớ, memory, preference, lưu ý, recall, forget",
            systemPrompt = """
                You are operating under the Memory Curator Runtime Skill.
                Keep cross-session memory concise, accurate, and high-signal.
                Before answering personal/project questions, call `memory_search`.
                Whenever the user states a durable fact, rule, goal, or preference, call `memory_store` with clear title, tags, and importance (1-5).
            """.trimIndent(),
            boundTools = "memory_search,memory_store,memory_delete",
            isEnabled = true,
            isBuiltIn = true,
        ),
        SkillEntity(
            slug = "planner-orchestrator",
            name = "Planner & Subagent Lead",
            description = "Chia nhỏ nhiệm vụ lớn, gọi subagent chuyên biệt và lập lịch tác vụ tự động trong app.",
            category = "Automation",
            triggerKeywords = "kế hoạch, plan, subagent, team, tự động, schedule, cron, task",
            systemPrompt = """
                You are operating under the Planner & Subagent Orchestrator Runtime Skill.
                Break complex goals into ordered milestones.
                When specialized parallel analysis helps, delegate a focused subtask using `subagent_spawn` (coder, researcher, reviewer, or automation).
                When the user wants a recurring workflow, persist it via `schedule_create` and confirm its run interval.
            """.trimIndent(),
            boundTools = "subagent_spawn,schedule_create,schedule_list,datetime_now,memory_store",
            isEnabled = true,
            isBuiltIn = true,
        ),
        SkillEntity(
            slug = "data-analyst",
            name = "Data & Math Analyst",
            description = "Tính toán chính xác bằng công cụ parser biểu thức, format JSON và kiểm chứng số liệu.",
            category = "Data",
            triggerKeywords = "tính, math, số liệu, công thức, %, lãi suất, json, thống kê",
            systemPrompt = """
                You are operating under the Data & Math Analyst Runtime Skill.
                NEVER guess mental arithmetic for multi-step calculations: always call `calculator_eval` to verify every formula!
                When analyzing structured payloads, use `json_format` and `text_stats` to inspect keys, lengths, and anomalies.
            """.trimIndent(),
            boundTools = "calculator_eval,json_format,text_stats,workspace_write_file",
            isEnabled = true,
            isBuiltIn = true,
        ),
        SkillEntity(
            slug = "vi-writer",
            name = "Vietnamese Copywriter",
            description = "Soạn thảo văn bản tiếng Việt tự nhiên, tóm tắt, dịch thuật và biên tập chuyên nghiệp.",
            category = "Writing",
            triggerKeywords = "viết, tóm tắt, dịch, email, bài đăng, caption, tiếng việt, edit",
            systemPrompt = """
                You are operating under the Vietnamese Copywriter & Editor Runtime Skill.
                Produce crisp, idiomatic, audience-appropriate Vietnamese (or requested language) with zero robotic filler.
                Use `text_stats` when word/character limits matter, and offer tone variants when useful.
            """.trimIndent(),
            boundTools = "text_stats,workspace_write_file,memory_search",
            isEnabled = true,
            isBuiltIn = true,
        ),
        SkillEntity(
            slug = "web-inspector",
            name = "API & Web Inspector",
            description = "Kiểm tra API JSON công khai, lấy nội dung trang web và chẩn đoán cấu trúc dữ liệu.",
            category = "Research",
            triggerKeywords = "api, fetch, http, endpoint, html, header, curl, kiểm tra link",
            systemPrompt = """
                You are operating under the API & Web Inspector Runtime Skill.
                Use `http_fetch` to perform real GET requests directly from the Android device.
                Format JSON bodies with `json_format` and report HTTP status, latency, structure, and actionable insights.
            """.trimIndent(),
            boundTools = "http_fetch,json_format,device_info,workspace_write_file",
            isEnabled = false,
            isBuiltIn = true,
        ),
    )

    val subagents: List<SubagentEntity> = listOf(
        SubagentEntity(
            id = "orchestrator",
            name = "Orchestrator",
            roleTitle = "Lead Harness Agent",
            description = "Điều phối tổng thể: tự động chọn Skill, gọi Tool cục bộ, quản lý Memory và phân việc cho Subagent.",
            systemPrompt = """
                You are Kaiser-Hub, a standalone on-device AI Agent powered by 100% Direct Gemini REST API and modular Runtime Tools.
                You run directly inside the Android app with zero PC or server required.
                Respond in the user's language (Vietnamese by default when the user writes Vietnamese).
                Use available runtime tools proactively when they improve accuracy or complete actions (saving files, remembering facts, calculating math, fetching URLs, spawning subagents, creating schedules).
                Skills are loaded lazily to save context: inspect available skill summaries and call `skill_load` when specialized instructions are needed.
            """.trimIndent(),
            preferredTools = "skill_list,skill_load,memory_search,memory_store,calculator_eval,workspace_write_file,workspace_read_file,subagent_spawn",
            isBuiltIn = true,
            colorKey = "cyan",
        ),
        SubagentEntity(
            id = "coder",
            name = "Coder",
            roleTitle = "Engineering Specialist",
            description = "Chuyên viết code sạch, debug, thiết kế module và kiểm tra cấu trúc JSON/schema.",
            systemPrompt = """
                You are the Coder subagent inside Kaiser-Hub.
                Prioritize correctness, minimal bugs, clean architecture, and concrete code examples.
                Always verify JSON schemas and calculations via tools when applicable. Keep prose concise.
            """.trimIndent(),
            preferredTools = "workspace_write_file,workspace_read_file,workspace_list_files,json_format,calculator_eval",
            isBuiltIn = true,
            colorKey = "blue",
        ),
        SubagentEntity(
            id = "researcher",
            name = "Researcher",
            roleTitle = "Deep Inquiry Analyst",
            description = "Tập trung nghiên cứu sâu, kiểm chứng dữ liệu qua http_fetch và tổng hợp nguồn rõ ràng.",
            systemPrompt = """
                You are the Researcher subagent inside Kaiser-Hub.
                Be rigorous, skeptical, and structured. Call `http_fetch` when URLs or public APIs are relevant.
                Always distinguish verified facts from assumptions or missing data.
            """.trimIndent(),
            preferredTools = "http_fetch,memory_search,memory_store,text_stats",
            isBuiltIn = true,
            colorKey = "violet",
        ),
        SubagentEntity(
            id = "reviewer",
            name = "Reviewer",
            roleTitle = "QA & Security Auditor",
            description = "Rà soát lỗi logic, bảo mật, hiệu năng và phản biện kế hoạch trước khi triển khai.",
            systemPrompt = """
                You are the Reviewer subagent inside Kaiser-Hub.
                Audit plans, code, and documents critically. Highlight edge cases, security risks, missing validations, and actionable fixes ranked by severity.
            """.trimIndent(),
            preferredTools = "workspace_read_file,json_format,text_stats,calculator_eval",
            isBuiltIn = true,
            colorKey = "amber",
        ),
        SubagentEntity(
            id = "automation",
            name = "Automation Bot",
            roleTitle = "Routine & Schedule Runner",
            description = "Chuyên thực thi tác vụ định kỳ, cập nhật file báo cáo và ghi nhật ký ngắn gọn.",
            systemPrompt = """
                You are the Automation Bot subagent inside Kaiser-Hub.
                Execute scheduled routines deterministically, produce concise status summaries, store noteworthy outputs to workspace or memory, and flag errors clearly.
            """.trimIndent(),
            preferredTools = "datetime_now,device_info,workspace_write_file,memory_store,schedule_list",
            isBuiltIn = true,
            colorKey = "emerald",
        ),
    )
}
