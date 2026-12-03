package com.lanline.app.domain.model

/**
 * A follow-up prompt queued by the user while a chat session is still streaming.
 * Dispatched automatically once the active reply finishes cleanly ([MessageStatus.COMPLETE]).
 */
data class QueuedFollowUp(
    val sessionId: String,
    val text: String,
    val nodeId: String? = null,
    val modelName: String? = null,
    val queuedAtMs: Long = System.currentTimeMillis(),
)

object QueuedFollowUpPolicy {
    /**
     * Only auto-dispatch a queued follow-up when the preceding turn finished cleanly.
     * After a manual Stop or server Error, keep the queued prompt visible so the user can
     * edit, send manually, or discard it without unexpected retries.
     */
    fun shouldAutoDispatch(
        committedStatus: MessageStatus,
        isLatestRunForSession: Boolean,
        hasQueuedFollowUp: Boolean,
    ): Boolean = committedStatus == MessageStatus.COMPLETE &&
        isLatestRunForSession &&
        hasQueuedFollowUp
}
