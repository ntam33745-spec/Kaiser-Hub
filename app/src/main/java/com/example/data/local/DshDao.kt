package com.example.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface DshDao {
    // Sessions
    @Query("SELECT * FROM sessions ORDER BY updatedAt DESC")
    fun observeSessions(): Flow<List<SessionEntity>>

    @Query("SELECT * FROM sessions ORDER BY updatedAt DESC LIMIT 1")
    suspend fun getLatestSession(): SessionEntity?

    @Query("SELECT * FROM sessions WHERE id = :id LIMIT 1")
    suspend fun getSessionById(id: Long): SessionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSession(session: SessionEntity): Long

    @Update
    suspend fun updateSession(session: SessionEntity)

    @Query("DELETE FROM sessions WHERE id = :id")
    suspend fun deleteSessionById(id: Long)

    // Messages
    @Query("SELECT * FROM messages WHERE sessionId = :sessionId ORDER BY createdAt ASC, id ASC")
    fun observeMessages(sessionId: Long): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE sessionId = :sessionId ORDER BY createdAt ASC, id ASC")
    suspend fun getMessagesForSession(sessionId: Long): List<MessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: MessageEntity): Long

    @Query("DELETE FROM messages WHERE sessionId = :sessionId")
    suspend fun clearMessages(sessionId: Long)

    // Skills
    @Query("SELECT * FROM skills ORDER BY isBuiltIn DESC, isEnabled DESC, name ASC")
    fun observeSkills(): Flow<List<SkillEntity>>

    @Query("SELECT * FROM skills ORDER BY name ASC")
    suspend fun getAllSkillsOnce(): List<SkillEntity>

    @Query("SELECT * FROM skills WHERE slug = :slug LIMIT 1")
    suspend fun getSkillBySlug(slug: String): SkillEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSkill(skill: SkillEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSkillsIfMissing(skills: List<SkillEntity>)

    @Query("UPDATE skills SET isEnabled = :enabled, updatedAt = :now WHERE slug = :slug")
    suspend fun setSkillEnabled(slug: String, enabled: Boolean, now: Long = System.currentTimeMillis())

    @Query("DELETE FROM skills WHERE slug = :slug")
    suspend fun deleteSkillBySlug(slug: String)

    // Subagents
    @Query("SELECT * FROM subagents ORDER BY isBuiltIn DESC, name ASC")
    fun observeSubagents(): Flow<List<SubagentEntity>>

    @Query("SELECT * FROM subagents WHERE id = :id LIMIT 1")
    suspend fun getSubagentById(id: String): SubagentEntity?

    @Query("SELECT * FROM subagents")
    suspend fun getAllSubagentsOnce(): List<SubagentEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSubagent(subagent: SubagentEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSubagentsIfMissing(subagents: List<SubagentEntity>)

    @Query("DELETE FROM subagents WHERE id = :id")
    suspend fun deleteSubagentById(id: String)

    // Memory
    @Query("SELECT * FROM memory_entries ORDER BY isPinned DESC, importance DESC, lastAccessedAt DESC")
    fun observeMemories(): Flow<List<MemoryEntity>>

    @Query("SELECT * FROM memory_entries ORDER BY isPinned DESC, importance DESC, lastAccessedAt DESC")
    suspend fun getAllMemoriesOnce(): List<MemoryEntity>

    @Query("SELECT * FROM memory_entries WHERE isPinned = 1 ORDER BY importance DESC, lastAccessedAt DESC LIMIT :limit")
    suspend fun getPinnedMemories(limit: Int = 6): List<MemoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMemory(memory: MemoryEntity): Long

    @Query("UPDATE memory_entries SET lastAccessedAt = :now WHERE id = :id")
    suspend fun touchMemory(id: Long, now: Long = System.currentTimeMillis())

    @Query("DELETE FROM memory_entries WHERE id = :id")
    suspend fun deleteMemoryById(id: Long)

    // Schedules
    @Query("SELECT * FROM schedules ORDER BY isEnabled DESC, createdAt DESC")
    fun observeSchedules(): Flow<List<ScheduleEntity>>

    @Query("SELECT * FROM schedules ORDER BY isEnabled DESC, createdAt DESC")
    suspend fun getAllSchedulesOnce(): List<ScheduleEntity>

    @Query("SELECT * FROM schedules WHERE id = :id LIMIT 1")
    suspend fun getScheduleById(id: Long): ScheduleEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSchedule(schedule: ScheduleEntity): Long

    @Query("DELETE FROM schedules WHERE id = :id")
    suspend fun deleteScheduleById(id: Long)

    // Schedule Logs
    @Query("SELECT * FROM schedule_logs ORDER BY executedAt DESC LIMIT 50")
    fun observeScheduleLogs(): Flow<List<ScheduleLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertScheduleLog(log: ScheduleLogEntity): Long

    @Delete
    suspend fun deleteScheduleLog(log: ScheduleLogEntity)

    // Maintenance
    @Query("DELETE FROM sessions")
    suspend fun deleteAllSessions()

    @Query("DELETE FROM memory_entries")
    suspend fun deleteAllMemories()

    @Query("DELETE FROM schedule_logs")
    suspend fun deleteAllScheduleLogs()
}
