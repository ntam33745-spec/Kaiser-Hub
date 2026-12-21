package com.example.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "sessions")
data class SessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val subagentId: String = "orchestrator",
    val activeSkillSlugsJson: String = "[]",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "messages",
    foreignKeys = [
        ForeignKey(
            entity = SessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
    indices = [Index("sessionId")],
)
data class MessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val role: String, // user | assistant | system | tool
    val content: String,
    val reasoningContent: String = "",
    val toolTracesJson: String = "[]",
    val modelUsed: String = "",
    val latencyMs: Long = 0L,
    val createdAt: Long = System.currentTimeMillis(),
    val isError: Boolean = false,
)

@Entity(tableName = "skills")
data class SkillEntity(
    @PrimaryKey val slug: String,
    val name: String,
    val description: String,
    val category: String, // Core | Coding | Research | Automation | Writing | Data
    val triggerKeywords: String,
    val systemPrompt: String,
    val boundTools: String, // comma-separated tool names
    val isEnabled: Boolean = true,
    val isBuiltIn: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "subagents")
data class SubagentEntity(
    @PrimaryKey val id: String,
    val name: String,
    val roleTitle: String,
    val description: String,
    val systemPrompt: String,
    val preferredTools: String, // comma-separated
    val isBuiltIn: Boolean = true,
    val colorKey: String = "blue", // blue | cyan | violet | amber | emerald
)

@Entity(tableName = "memory_entries")
data class MemoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val content: String,
    val tags: String = "general",
    val importance: Int = 3, // 1..5
    val isPinned: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val lastAccessedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "schedules")
data class ScheduleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val prompt: String,
    val skillSlug: String = "",
    val subagentId: String = "orchestrator",
    val intervalLabel: String = "Manual", // Manual | Hourly | Daily | Weekly
    val isEnabled: Boolean = true,
    val lastRunAt: Long? = null,
    val lastStatus: String = "Idle", // Idle | Running | Success | Error
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "schedule_logs",
    foreignKeys = [
        ForeignKey(
            entity = ScheduleEntity::class,
            parentColumns = ["id"],
            childColumns = ["scheduleId"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
    indices = [Index("scheduleId")],
)
data class ScheduleLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val scheduleId: Long,
    val status: String,
    val outputPreview: String,
    val toolCallsCount: Int = 0,
    val latencyMs: Long = 0L,
    val executedAt: Long = System.currentTimeMillis(),
)
