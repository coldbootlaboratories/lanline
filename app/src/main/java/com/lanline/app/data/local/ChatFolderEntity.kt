package com.lanline.app.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "chat_folders")
data class ChatFolderEntity(
    @PrimaryKey val id: String,
    val name: String,
    val colorHex: String? = null,
    val isPinned: Boolean = false,
    val pinnedAt: Long? = null,
    val createdAt: Long,
    val updatedAt: Long,
)
