package com.lanline.app.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.lanline.app.MainActivity
import com.lanline.app.R
import kotlin.math.abs

/**
 * Pure Kotlin text formatter for LANline's streaming progress and completion notifications.
 */
object ReplyNotificationFormatter {

    private const val MAX_TITLE_CHARS = 56
    private const val MAX_PREVIEW_CHARS = 180

    fun formatOngoingTitle(sessionTitle: String, nodeName: String): String {
        val cleanTitle = sessionTitle.replace('\n', ' ').trim()
        val label = cleanTitle.ifEmpty { nodeName.trim().ifEmpty { "LANline" } }
        return clip(label, MAX_TITLE_CHARS)
    }

    fun formatMultiOngoingTitle(
        activeCount: Int,
        singleSessionTitle: String,
        singleNodeName: String,
    ): String = if (activeCount <= 1) {
        formatOngoingTitle(singleSessionTitle, singleNodeName)
    } else {
        "$activeCount chats replying"
    }

    fun formatOngoingBody(
        workingLabel: String?,
        nodeName: String,
        contentChars: Int,
    ): String {
        val cleanNode = nodeName.trim().ifEmpty { "Server" }
        val status = when {
            !workingLabel.isNullOrBlank() -> workingLabel.trim()
            contentChars > 0 -> "Writing reply\u2026"
            else -> "Generating reply\u2026"
        }
        return "$cleanNode \u00B7 $status"
    }

    fun formatMultiOngoingBody(
        activeCount: Int,
        activeNodeNames: List<String>,
        singleWorkingLabel: String?,
        singleNodeName: String,
        singleContentChars: Int,
    ): String {
        if (activeCount <= 1) {
            return formatOngoingBody(singleWorkingLabel, singleNodeName, singleContentChars)
        }
        val distinctNodes = activeNodeNames
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
        return if (distinctNodes.isNotEmpty()) {
            clip(distinctNodes.joinToString(" \u00B7 "), MAX_PREVIEW_CHARS)
        } else {
            "Generating replies in background\u2026"
        }
    }

    fun formatCompletedTitle(sessionTitle: String, isError: Boolean): String {
        val cleanTitle = clip(sessionTitle.replace('\n', ' ').trim().ifEmpty { "Chat" }, 44)
        return if (isError) "Reply failed \u00B7 $cleanTitle" else "Reply ready \u00B7 $cleanTitle"
    }

    fun formatCompletedPreview(
        content: String,
        errorMessage: String?,
        isError: Boolean,
    ): String {
        if (isError) {
            val cleanErr = errorMessage?.replace(Regex("\\s+"), " ")?.trim().orEmpty()
            return if (cleanErr.isNotEmpty()) {
                clip(cleanErr, MAX_PREVIEW_CHARS)
            } else {
                "The server could not finish this reply. Tap to open LANline."
            }
        }

        val cleaned = stripMarkdownForPreview(content)
        return if (cleaned.isNotEmpty()) {
            clip(cleaned, MAX_PREVIEW_CHARS)
        } else {
            "Tap to read your reply in LANline."
        }
    }

    private fun stripMarkdownForPreview(raw: String): String {
        if (raw.isBlank()) return ""
        return raw
            // Drop fenced code language labels while preserving inner snippet
            .replace(Regex("```[a-zA-Z0-9_-]*"), " ")
            .replace("```", " ")
            // Markdown links [text](url) -> text
            .replace(Regex("\\[([^\\]]+)]\\([^)]+\\)"), "$1")
            // Strip heading hashes, list bullets, bold/italic/code markers, blockquotes
            .replace(Regex("(?m)^\\s{0,3}(#{1,6}\\s+|>+\\s*|[-*+]\\s+)"), "")
            .replace(Regex("[*_~`]"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun clip(text: String, maxChars: Int): String {
        if (text.length <= maxChars) return text
        val cut = text.take(maxChars)
        val lastSpace = cut.lastIndexOf(' ')
        val trimmed = if (lastSpace > maxChars / 2) cut.substring(0, lastSpace) else cut
        return trimmed.trimEnd() + "\u2026"
    }
}

/**
 * Manages LANline's local Android notification channels, ongoing Foreground Service
 * progress notification, and "Reply ready" background completion alerts.
 */
class ReplyNotificationHelper(context: Context) {

    private val appContext = context.applicationContext
    private val notificationManager: NotificationManager =
        appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    fun ensureChannels() {
        val streamingChannel = NotificationChannel(
            CHANNEL_STREAMING_ID,
            "Active Reply Progress",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Keeps long AI replies running smoothly while your screen is off or you switch apps."
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
        }

        val completedChannel = NotificationChannel(
            CHANNEL_COMPLETED_ID,
            "Completed Replies",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "Notifies you when a reply finishes while LANline is in the background."
        }

        notificationManager.createNotificationChannel(streamingChannel)
        notificationManager.createNotificationChannel(completedChannel)
    }

    fun hasPostNotificationPermission(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }
        return NotificationManagerCompat.from(appContext).areNotificationsEnabled()
    }

    fun buildOngoingNotification(
        sessionId: String?,
        sessionTitle: String,
        nodeName: String,
        workingLabel: String?,
        contentChars: Int,
        activeStreamCount: Int = 1,
        activeNodeNames: List<String> = emptyList(),
    ): Notification {
        ensureChannels()

        val title = ReplyNotificationFormatter.formatMultiOngoingTitle(
            activeCount = activeStreamCount,
            singleSessionTitle = sessionTitle,
            singleNodeName = nodeName,
        )
        val body = ReplyNotificationFormatter.formatMultiOngoingBody(
            activeCount = activeStreamCount,
            activeNodeNames = activeNodeNames,
            singleWorkingLabel = workingLabel,
            singleNodeName = nodeName,
            singleContentChars = contentChars,
        )

        val openIntent = buildOpenChatPendingIntent(sessionId)
        val stopIntent = buildStopStreamPendingIntent()
        val stopActionLabel = if (activeStreamCount > 1) "Stop All" else "Stop"

        return NotificationCompat.Builder(appContext, CHANNEL_STREAMING_ID)
            .setSmallIcon(R.drawable.ic_stat_lanline)
            .setContentTitle(title)
            .setContentText(body)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setProgress(0, 0, true)
            .setContentIntent(openIntent)
            .addAction(
                0,
                stopActionLabel,
                stopIntent,
            )
            .build()
    }

    fun updateOngoingNotification(
        sessionId: String?,
        sessionTitle: String,
        nodeName: String,
        workingLabel: String?,
        contentChars: Int,
        activeStreamCount: Int = 1,
        activeNodeNames: List<String> = emptyList(),
    ) {
        if (!hasPostNotificationPermission()) return
        runCatching {
            val notification = buildOngoingNotification(
                sessionId = sessionId,
                sessionTitle = sessionTitle,
                nodeName = nodeName,
                workingLabel = workingLabel,
                contentChars = contentChars,
                activeStreamCount = activeStreamCount,
                activeNodeNames = activeNodeNames,
            )
            notificationManager.notify(NOTIFICATION_ID_STREAMING, notification)
        }
    }

    fun notifyReplyFinished(
        sessionId: String,
        sessionTitle: String,
        content: String,
        errorMessage: String?,
        isError: Boolean,
    ) {
        if (!hasPostNotificationPermission()) return
        ensureChannels()

        val title = ReplyNotificationFormatter.formatCompletedTitle(sessionTitle, isError)
        val preview = ReplyNotificationFormatter.formatCompletedPreview(content, errorMessage, isError)
        val openIntent = buildOpenChatPendingIntent(sessionId)

        val notification = NotificationCompat.Builder(appContext, CHANNEL_COMPLETED_ID)
            .setSmallIcon(R.drawable.ic_stat_lanline)
            .setContentTitle(title)
            .setContentText(preview)
            .setStyle(NotificationCompat.BigTextStyle().bigText(preview))
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(openIntent)
            .build()

        runCatching {
            notificationManager.notify(completedNotificationId(sessionId), notification)
        }
    }

    fun cancelCompletedNotification(sessionId: String) {
        runCatching {
            notificationManager.cancel(completedNotificationId(sessionId))
        }
    }

    private fun buildOpenChatPendingIntent(sessionId: String?): PendingIntent {
        val intent = Intent(appContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (!sessionId.isNullOrBlank()) {
                putExtra(EXTRA_OPEN_SESSION_ID, sessionId)
            }
        }
        val requestCode = if (sessionId.isNullOrBlank()) 4000 else completedNotificationId(sessionId)
        return PendingIntent.getActivity(
            appContext,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun buildStopStreamPendingIntent(): PendingIntent {
        val intent = Intent(appContext, ReplyStreamService::class.java).apply {
            action = ACTION_STOP_STREAM
        }
        return PendingIntent.getService(
            appContext,
            4001,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    companion object {
        const val CHANNEL_STREAMING_ID = "lanline_reply_progress"
        const val CHANNEL_COMPLETED_ID = "lanline_reply_done"
        const val NOTIFICATION_ID_STREAMING = 4101
        const val EXTRA_OPEN_SESSION_ID = "com.lanline.app.EXTRA_OPEN_SESSION_ID"
        const val ACTION_STOP_STREAM = "com.lanline.app.action.STOP_STREAM"

        fun completedNotificationId(sessionId: String): Int =
            4200 + (abs(sessionId.hashCode()) % 10_000)
    }
}
