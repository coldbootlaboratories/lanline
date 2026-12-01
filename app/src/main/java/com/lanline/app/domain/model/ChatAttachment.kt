package com.lanline.app.domain.model

import kotlinx.serialization.Serializable
import java.util.Locale

@Serializable
enum class AttachmentType {
    IMAGE,
    TEXT_FILE,
}

@Serializable
data class ChatAttachment(
    val id: String,
    val type: AttachmentType,
    val displayName: String,
    val mimeType: String,
    val localPath: String,
    val byteSize: Long = 0L,
    val charCount: Int = 0,
    val wasTruncated: Boolean = false,
    val pageCount: Int? = null,
) {
    val isImage: Boolean
        get() = type == AttachmentType.IMAGE

    fun subtitleLabel(): String {
        val parts = mutableListOf<String>()
        if (pageCount != null && pageCount > 0) {
            parts += if (pageCount == 1) "1 page" else "$pageCount pages"
        }
        if (byteSize > 0L) {
            parts += formatAttachmentSize(byteSize)
        }
        if (wasTruncated) {
            parts += "trimmed"
        }
        return parts.joinToString(" \u00B7 ")
    }
}

fun formatAttachmentSize(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.0f KB", kb)
    val mb = kb / 1024.0
    return String.format(Locale.US, "%.1f MB", mb)
}
