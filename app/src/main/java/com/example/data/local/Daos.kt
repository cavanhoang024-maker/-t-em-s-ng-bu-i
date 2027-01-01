package com.example.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ProviderDao {
    @Query("SELECT * FROM providers ORDER BY priority ASC, name ASC")
    fun observeAll(): Flow<List<ProviderConfigEntity>>

    @Query("SELECT * FROM providers ORDER BY priority ASC, name ASC")
    suspend fun getAll(): List<ProviderConfigEntity>

    @Query("SELECT * FROM providers WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): ProviderConfigEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(provider: ProviderConfigEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnore(providers: List<ProviderConfigEntity>)

    @Delete
    suspend fun delete(provider: ProviderConfigEntity)
}

@Dao
interface ApiKeyPoolDao {
    @Query("SELECT * FROM api_key_pool ORDER BY priority ASC, requestsUsedToday ASC, label ASC")
    fun observeAll(): Flow<List<ApiKeyPoolEntity>>

    @Query("SELECT * FROM api_key_pool WHERE enabled = 1 ORDER BY priority ASC, requestsUsedToday ASC")
    suspend fun getEnabled(): List<ApiKeyPoolEntity>

    @Query("SELECT * FROM api_key_pool WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): ApiKeyPoolEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: ApiKeyPoolEntity)

    @Query(
        "UPDATE api_key_pool SET requestsUsedToday = :usedToday, lastResetDayEpoch = :dayEpoch, " +
            "totalRequests = totalRequests + 1, totalTokens = totalTokens + :tokens, " +
            "lastLatencyMs = :latencyMs, errorCount = 0, cooldownUntilMs = 0, lastError = '', status = 'ACTIVE' " +
            "WHERE id = :id"
    )
    suspend fun recordSuccess(id: String, usedToday: Int, dayEpoch: Long, tokens: Long, latencyMs: Long)

    @Query(
        "UPDATE api_key_pool SET errorCount = :errors, cooldownUntilMs = :cooldownUntil, " +
            "lastError = :errorMsg, status = :status WHERE id = :id"
    )
    suspend fun recordFailure(id: String, errors: Int, cooldownUntil: Long, errorMsg: String, status: String)

    @Query("UPDATE api_key_pool SET errorCount = 0, cooldownUntilMs = 0, lastError = '', status = 'ACTIVE' WHERE id = :id")
    suspend fun resetCooldown(id: String)

    @Query("UPDATE api_key_pool SET errorCount = 0, cooldownUntilMs = 0, lastError = '', status = 'ACTIVE' WHERE status != 'PAUSED'")
    suspend fun resetAllCooldowns()

    @Query("UPDATE api_key_pool SET requestsUsedToday = 0, lastResetDayEpoch = :dayEpoch WHERE lastResetDayEpoch != :dayEpoch")
    suspend fun resetDailyCountersIfNeeded(dayEpoch: Long)

    @Delete
    suspend fun delete(entry: ApiKeyPoolEntity)
}

@Dao
interface ContextFileDao {
    @Query("SELECT * FROM context_files WHERE sessionId = :sessionId ORDER BY addedAt ASC")
    fun observeForSession(sessionId: String): Flow<List<ContextFileEntity>>

    @Query("SELECT * FROM context_files WHERE sessionId = :sessionId ORDER BY addedAt ASC")
    suspend fun getForSession(sessionId: String): List<ContextFileEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(file: ContextFileEntity)

    @Query("DELETE FROM context_files WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM context_files WHERE sessionId = :sessionId")
    suspend fun clearSession(sessionId: String)
}

@Dao
interface AgentModuleDao {
    @Query("SELECT * FROM agent_modules ORDER BY orderIndex ASC, name ASC")
    fun observeAll(): Flow<List<AgentModuleEntity>>

    @Query("SELECT * FROM agent_modules WHERE enabled = 1 ORDER BY orderIndex ASC")
    suspend fun getEnabled(): List<AgentModuleEntity>

    @Query("SELECT * FROM agent_modules WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): AgentModuleEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(agent: AgentModuleEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnore(agents: List<AgentModuleEntity>)

    @Query(
        "UPDATE agent_modules SET totalTokensUsed = totalTokensUsed + :tokens, " +
            "totalEstimatedCostUsd = totalEstimatedCostUsd + :cost WHERE id = :id"
    )
    suspend fun recordUsage(id: String, tokens: Long, cost: Double)

    @Query("UPDATE agent_modules SET totalTokensUsed = 0, totalEstimatedCostUsd = 0.0")
    suspend fun resetAllUsage()

    @Delete
    suspend fun delete(agent: AgentModuleEntity)
}

@Dao
interface ChatDao {
    @Query("SELECT * FROM chat_sessions ORDER BY updatedAt DESC")
    fun observeSessions(): Flow<List<ChatSessionEntity>>

    @Query("SELECT * FROM chat_sessions WHERE id = :id LIMIT 1")
    suspend fun getSession(id: String): ChatSessionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSession(session: ChatSessionEntity)

    @Query("UPDATE chat_sessions SET updatedAt = :timestamp, title = :title WHERE id = :id")
    suspend fun touchSession(id: String, title: String, timestamp: Long = System.currentTimeMillis())

    @Query("UPDATE chat_sessions SET memorySummary = :memory, updatedAt = :timestamp WHERE id = :id")
    suspend fun updateSessionMemory(id: String, memory: String, timestamp: Long = System.currentTimeMillis())

    @Query("DELETE FROM chat_sessions WHERE id = :id")
    suspend fun deleteSession(id: String)

    @Query("SELECT * FROM chat_messages WHERE sessionId = :sessionId ORDER BY timestamp ASC")
    fun observeMessages(sessionId: String): Flow<List<ChatMessageEntity>>

    @Query("SELECT * FROM chat_messages WHERE sessionId = :sessionId ORDER BY timestamp ASC")
    suspend fun getMessages(sessionId: String): List<ChatMessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: ChatMessageEntity)

    @Query("DELETE FROM chat_messages WHERE sessionId = :sessionId")
    suspend fun deleteMessagesForSession(sessionId: String)
}

@Dao
interface PatchDao {
    @Query("SELECT * FROM code_patches ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<CodePatchEntity>>

    @Query("SELECT * FROM code_patches WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): CodePatchEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(patch: CodePatchEntity)

    @Query("DELETE FROM code_patches WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface AutoRoomDao {
    @Query("SELECT * FROM auto_rooms ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<AutoRoomEntity>>

    @Query("SELECT * FROM auto_rooms WHERE id = :id LIMIT 1")
    fun observeRoom(id: String): Flow<AutoRoomEntity?>

    @Query("SELECT * FROM auto_rooms WHERE id = :id LIMIT 1")
    suspend fun getRoom(id: String): AutoRoomEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRoom(room: AutoRoomEntity)

    @Query("DELETE FROM auto_rooms WHERE id = :id")
    suspend fun deleteRoom(id: String)

    @Query("SELECT * FROM auto_room_messages WHERE roomId = :roomId ORDER BY timestamp ASC")
    fun observeMessages(roomId: String): Flow<List<AutoRoomMessageEntity>>

    @Query("SELECT * FROM auto_room_messages WHERE roomId = :roomId ORDER BY timestamp ASC")
    suspend fun getMessages(roomId: String): List<AutoRoomMessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(msg: AutoRoomMessageEntity)

    @Query("DELETE FROM auto_room_messages WHERE roomId = :roomId")
    suspend fun deleteMessagesForRoom(roomId: String)
}
