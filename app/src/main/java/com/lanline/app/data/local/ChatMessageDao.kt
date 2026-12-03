package com.lanline.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ChatMessageDao {
    @Query("SELECT * FROM chat_messages WHERE sessionId = :sessionId ORDER BY orderIndex ASC, createdAt ASC")
    fun observeBySession(sessionId: String): Flow<List<ChatMessageEntity>>

    @Query("SELECT * FROM chat_messages WHERE sessionId = :sessionId ORDER BY orderIndex ASC, createdAt ASC")
    suspend fun getBySession(sessionId: String): List<ChatMessageEntity>

    @Query("SELECT * FROM chat_messages ORDER BY sessionId ASC, orderIndex ASC, createdAt ASC")
    suspend fun getAll(): List<ChatMessageEntity>

    @Query("SELECT * FROM chat_messages WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): ChatMessageEntity?

    @Query("SELECT COALESCE(MAX(orderIndex), -1) FROM chat_messages WHERE sessionId = :sessionId")
    suspend fun getMaxOrderIndex(sessionId: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: ChatMessageEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<ChatMessageEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnoreAll(entities: List<ChatMessageEntity>)

    @Query(
        """
        UPDATE chat_messages
        SET content = :content,
            reasoningContent = :reasoningContent,
            activityLog = :activityLog,
            thinkingDurationMs = :thinkingDurationMs,
            finishReason = :finishReason,
            promptTokens = :promptTokens,
            completionTokens = :completionTokens,
            generationDurationMs = :generationDurationMs,
            status = :status,
            errorMessage = :errorMessage
        WHERE id = :id
        """,
    )
    suspend fun updateAssistantContent(
        id: String,
        content: String,
        reasoningContent: String?,
        activityLog: String?,
        thinkingDurationMs: Long?,
        finishReason: String?,
        promptTokens: Int?,
        completionTokens: Int?,
        generationDurationMs: Long?,
        status: String,
        errorMessage: String?,
    )

    @Query("UPDATE chat_messages SET content = :content WHERE id = :id")
    suspend fun updateUserContent(id: String, content: String)

    @Query("DELETE FROM chat_messages WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("SELECT * FROM chat_messages WHERE sessionId = :sessionId AND orderIndex >= :minOrderIndex")
    suspend fun getFromOrderIndex(sessionId: String, minOrderIndex: Int): List<ChatMessageEntity>

    @Query("SELECT * FROM chat_messages WHERE sessionId = :sessionId AND orderIndex > :afterOrderIndex")
    suspend fun getAfterOrderIndex(sessionId: String, afterOrderIndex: Int): List<ChatMessageEntity>

    @Query("DELETE FROM chat_messages WHERE sessionId = :sessionId AND orderIndex >= :minOrderIndex")
    suspend fun deleteFromOrderIndex(sessionId: String, minOrderIndex: Int)

    @Query("DELETE FROM chat_messages WHERE sessionId = :sessionId AND orderIndex > :afterOrderIndex")
    suspend fun deleteAfterOrderIndex(sessionId: String, afterOrderIndex: Int)

    @Query("UPDATE chat_messages SET status = 'STOPPED' WHERE status = 'STREAMING'")
    suspend fun markStaleStreamingAsStopped()

    @Query("DELETE FROM chat_messages")
    suspend fun deleteAll()
}
