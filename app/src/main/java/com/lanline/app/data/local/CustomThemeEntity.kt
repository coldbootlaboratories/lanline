package com.lanline.app.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "custom_themes")
data class CustomThemeEntity(
    @PrimaryKey val id: String,
    val name: String,
    val author: String,
    val description: String,
    val themeJson: String,
    val createdAt: Long,
    val updatedAt: Long,
)
