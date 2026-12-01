package com.lanline.app.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "prompt_shortcuts")
data class PromptShortcutEntity(
    @PrimaryKey val id: String,
    val title: String,
    val promptText: String,
    val createdAt: Long,
    val updatedAt: Long,
)
