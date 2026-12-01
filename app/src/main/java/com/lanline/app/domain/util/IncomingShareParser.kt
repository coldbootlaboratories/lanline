package com.lanline.app.domain.util

import android.content.Intent
import android.net.Uri
import androidx.core.content.IntentCompat
import java.util.UUID

/**
 * Snapshot of content shared into LANline from another Android app via ACTION_SEND
 * or ACTION_SEND_MULTIPLE.
 */
data class IncomingSharePayload(
    val id: String = UUID.randomUUID().toString(),
    val combinedText: String = "",
    val uris: List<Uri> = emptyList(),
    val mimeType: String? = null,
) {
    val hasContent: Boolean
        get() = combinedText.isNotBlank() || uris.isNotEmpty()
}

object IncomingShareParser {

    /**
     * Extracts text, subject, and file/photo URIs from an incoming Android share intent.
     * Returns null if the intent is not a share action or contains no usable content.
     */
    fun parseIntent(intent: Intent?): IncomingSharePayload? {
        if (intent == null) return null
        val action = intent.action ?: return null
        if (action != Intent.ACTION_SEND && action != Intent.ACTION_SEND_MULTIPLE) {
            return null
        }

        val subject = intent.getCharSequenceExtra(Intent.EXTRA_SUBJECT)?.toString()
        val rawText = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
            ?: intent.getStringArrayListExtra(Intent.EXTRA_TEXT)
                ?.filter { it.isNotBlank() }
                ?.joinToString("\n")
        val combinedText = combineSubjectAndText(subject = subject, text = rawText)

        val uriSet = LinkedHashSet<Uri>()
        when (action) {
            Intent.ACTION_SEND -> {
                IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                    ?.let { uriSet.add(it) }
            }

            Intent.ACTION_SEND_MULTIPLE -> {
                IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                    ?.forEach { uri -> if (uri != null) uriSet.add(uri) }
            }
        }

        // Some Android apps deliver shared files/photos via ClipData instead of EXTRA_STREAM.
        if (uriSet.isEmpty()) {
            val clipData = intent.clipData
            if (clipData != null) {
                for (i in 0 until clipData.itemCount) {
                    clipData.getItemAt(i)?.uri?.let { uriSet.add(it) }
                }
            }
        }

        val payload = IncomingSharePayload(
            combinedText = combinedText,
            uris = uriSet.toList(),
            mimeType = intent.type,
        )
        return payload.takeIf { it.hasContent }
    }

    /**
     * Combines an optional share subject (e.g. a webpage title from Chrome) and share body/URL
     * without duplicating text when the body already includes the subject.
     */
    fun combineSubjectAndText(subject: String?, text: String?): String {
        val cleanSubject = subject?.trim().orEmpty()
        val cleanText = text?.trim().orEmpty()
        return when {
            cleanSubject.isEmpty() -> cleanText
            cleanText.isEmpty() -> cleanSubject
            cleanText.contains(cleanSubject, ignoreCase = true) -> cleanText
            else -> "$cleanSubject\n$cleanText"
        }
    }

    /**
     * Appends newly shared text onto an existing prompt draft with a clean blank-line separator.
     */
    fun mergeWithDraft(existingDraft: String, sharedText: String): String {
        val cleanShared = sharedText.trim()
        if (cleanShared.isEmpty()) return existingDraft
        val cleanExisting = existingDraft.trimEnd()
        return if (cleanExisting.isEmpty()) {
            cleanShared
        } else {
            "$cleanExisting\n\n$cleanShared"
        }
    }
}
