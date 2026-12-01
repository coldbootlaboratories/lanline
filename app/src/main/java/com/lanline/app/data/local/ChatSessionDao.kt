package com.lanline.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ChatSessionDao {
    @Query("SELECT * FROM chat_sessions ORDER BY isPinned DESC, COALESCE(pinnedAt, 0) DESC, updatedAt DESC")
    fun observeAll(): Flow<List<ChatSessionEntity>>

    @Query(
        """
        SELECT DISTINCT s.*
        FROM chat_sessions s
        WHERE s.title LIKE :pattern ESCAPE '\'
           OR s.nodeNameSnapshot LIKE :pattern ESCAPE '\'
           OR s.modelName LIKE :pattern ESCAPE '\'
           OR EXISTS (
               SELECT 1 FROM chat_messages m
               WHERE m.sessionId = s.id
                 AND m.content LIKE :pattern ESCAPE '\'
           )
        ORDER BY s.isPinned DESC, COALESCE(s.pinnedAt, 0) DESC, s.updatedAt DESC
        """,
    )
    fun searchSessions(pattern: String): Flow<List<ChatSessionEntity>>

    @Query("SELECT * FROM chat_sessions ORDER BY createdAt ASC")
    suspend fun getAll(): List<ChatSessionEntity>

    @Query("SELECT * FROM chat_sessions WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): ChatSessionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: ChatSessionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<ChatSessionEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnoreAll(entities: List<ChatSessionEntity>)

    @Query("UPDATE chat_sessions SET title = :title, updatedAt = :updatedAt WHERE id = :id")
    suspend fun rename(id: String, title: String, updatedAt: Long)

    @Query(
        """
        UPDATE chat_sessions
        SET nodeId = :nodeId,
            nodeNameSnapshot = :nodeNameSnapshot,
            modelName = :modelName,
            updatedAt = :updatedAt
        WHERE id = :id
        """,
    )
    suspend fun updateEndpoint(
        id: String,
        nodeId: String?,
        nodeNameSnapshot: String,
        modelName: String,
        updatedAt: Long,
    )

    @Query(
        """
        UPDATE chat_sessions
        SET systemPromptOverride = :systemPromptOverride,
            temperatureOverride = :temperatureOverride,
            maxTokensOverride = :maxTokensOverride,
            updatedAt = :updatedAt
        WHERE id = :id
        """,
    )
    suspend fun updateTuning(
        id: String,
        systemPromptOverride: String?,
        temperatureOverride: Double?,
        maxTokensOverride: Int?,
        updatedAt: Long,
    )

    @Query("UPDATE chat_sessions SET folderId = :folderId WHERE id = :id")
    suspend fun setFolder(id: String, folderId: String?)

    @Query("UPDATE chat_sessions SET folderId = NULL WHERE folderId = :folderId")
    suspend fun clearFolderForSessions(folderId: String)

    @Query("UPDATE chat_sessions SET isPinned = :isPinned, pinnedAt = :pinnedAt WHERE id = :id")
    suspend fun setPinned(id: String, isPinned: Boolean, pinnedAt: Long?)

    @Query("UPDATE chat_sessions SET updatedAt = :updatedAt WHERE id = :id")
    suspend fun touch(id: String, updatedAt: Long)

    @Query("DELETE FROM chat_sessions WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM chat_sessions")
    suspend fun deleteAll()
}
