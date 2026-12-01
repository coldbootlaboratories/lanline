package com.lanline.app.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Stores conversation metadata. [nodeId] is intentionally a soft reference (no foreign key
 * cascade) so deleting a saved server node never deletes past chat transcripts.
 */
@Entity(tableName = "chat_sessions")
data class ChatSessionEntity(
    @PrimaryKey val id: String,
    val title: String,
    val nodeId: String?,
    val nodeNameSnapshot: String,
    val modelName: String,
    val systemPromptOverride: String? = null,
    val temperatureOverride: Double? = null,
    val maxTokensOverride: Int? = null,
    val folderId: String? = null,
    val isPinned: Boolean = false,
    val pinnedAt: Long? = null,
    val createdAt: Long,
    val updatedAt: Long,
)
