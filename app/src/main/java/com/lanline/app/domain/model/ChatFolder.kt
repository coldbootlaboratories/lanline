package com.lanline.app.domain.model

data class ChatFolder(
    val id: String,
    val name: String,
    val colorHex: String? = null,
    val isPinned: Boolean = false,
    val pinnedAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
) {
    companion object {
        const val MAX_NAME_LENGTH = 40
    }
}

data class FolderColorOption(
    val label: String,
    val hex: String?,
)

object FolderColorPresets {
    val all: List<FolderColorOption> = listOf(
        FolderColorOption(label = "Default", hex = null),
        FolderColorOption(label = "Blue", hex = "#5B9BF8"),
        FolderColorOption(label = "Emerald", hex = "#4CC38A"),
        FolderColorOption(label = "Amber", hex = "#E5A84B"),
        FolderColorOption(label = "Rose", hex = "#E86F82"),
        FolderColorOption(label = "Violet", hex = "#A78BFA"),
    )
}
