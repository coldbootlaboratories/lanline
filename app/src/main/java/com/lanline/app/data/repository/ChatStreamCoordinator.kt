package com.lanline.app.data.repository

import android.content.Context
import com.lanline.app.data.local.UserPrefsStore
import com.lanline.app.data.network.TailscaleManager
import com.lanline.app.domain.model.ChatMessage
import com.lanline.app.domain.model.MessageStatus
import com.lanline.app.domain.model.ResolvedGenerationSettings
import com.lanline.app.domain.model.RoutingMode
import com.lanline.app.domain.model.ServerNode
import com.lanline.app.domain.model.StreamEvent
import com.lanline.app.domain.model.TailscaleState
import com.lanline.app.domain.util.TailscaleAddressDetector
import com.lanline.app.domain.util.ThinkTagSplitter
import com.lanline.app.service.AppForegroundTracker
import com.lanline.app.service.ReplyNotificationHelper
import com.lanline.app.service.ReplyStreamService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicLong

data class ActiveStreamOverlay(
    val sessionId: String,
    val sessionTitle: String,
    val nodeName: String,
    val messageId: String,
    val content: String,
    val reasoningContent: String,
    val activityLog: List<String>,
    val thinkingDurationMs: Long?,
    val workingLabel: String?,
)

/**
 * Application-scoped streaming coordinator.
 *
 * Keeping active LLM / Hermes SSE streams here (instead of inside a ViewModel) lets replies
 * continue uninterrupted when the user switches chats, visits Server Nodes, switches apps,
 * or locks the phone screen, backed by the short-lived [ReplyStreamService].
 */
class ChatStreamCoordinator(
    context: Context,
    private val chatRepository: ChatRepository,
    private val nodeRepository: NodeRepository,
    private val userPrefsStore: UserPrefsStore,
    private val tailscaleManager: TailscaleManager,
    private val foregroundTracker: AppForegroundTracker,
    private val notificationHelper: ReplyNotificationHelper,
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _activeStream = MutableStateFlow<ActiveStreamOverlay?>(null)
    val activeStream: StateFlow<ActiveStreamOverlay?> = _activeStream.asStateFlow()

    private val _isStreamRunning = MutableStateFlow(false)
    val isStreamRunning: StateFlow<Boolean> = _isStreamRunning.asStateFlow()

    private val streamGeneration = AtomicLong(0L)
    private var streamJob: Job? = null

    @Volatile
    private var healthMonitor: NodeHealthMonitor? = null

    fun attachHealthMonitor(monitor: NodeHealthMonitor) {
        healthMonitor = monitor
    }

    fun startStream(
        sessionId: String,
        sessionTitle: String,
        node: ServerNode,
        model: String,
        history: List<ChatMessage>,
        generationSettings: ResolvedGenerationSettings,
    ) {
        val runToken = streamGeneration.incrementAndGet()
        streamJob?.cancel()
        notificationHelper.cancelCompletedNotification(sessionId)

        val safeTitle = sessionTitle.trim().ifEmpty { "LANline Chat" }
        _isStreamRunning.value = true
        ReplyStreamService.start(
            context = appContext,
            sessionId = sessionId,
            sessionTitle = safeTitle,
            nodeName = node.name,
        )

        streamJob = scope.launch {
            val placeholder = chatRepository.createAssistantPlaceholder(sessionId)
            val apiKey = nodeRepository.getApiKey(node.id)

            val contentBuffer = StringBuilder()
            val reasoningBuffer = StringBuilder()
            val activitySteps = mutableListOf<String>()
            val thinkSplitter = ThinkTagSplitter()

            var thinkingStartedAtMs: Long? = null
            var finalizedThinkingDurationMs: Long? = null
            var lastPersistAt = System.currentTimeMillis()
            var lastNotificationUpdateAt = 0L
            var lastNotifiedLabel: String? = null
            var finalStatus = MessageStatus.COMPLETE
            var finalError: String? = null
            var markedNodeOnline = false

            fun markNodeOnlineOnce() {
                if (!markedNodeOnline) {
                    markedNodeOnline = true
                    healthMonitor?.recordOnline(
                        nodeId = node.id,
                        activeRoute = nodeRepository.activeRouteByNodeId.value[node.id],
                    )
                }
            }

            fun markThinkingStarted() {
                if (thinkingStartedAtMs == null) {
                    thinkingStartedAtMs = System.currentTimeMillis()
                }
            }

            fun markThinkingFinished() {
                val started = thinkingStartedAtMs
                if (started != null && finalizedThinkingDurationMs == null) {
                    finalizedThinkingDurationMs = (System.currentTimeMillis() - started).coerceAtLeast(100L)
                }
            }

            fun appendActivityStep(summary: String) {
                val cleaned = summary.replace('\n', ' ').replace('\r', ' ').trim()
                if (cleaned.isEmpty()) return
                if (activitySteps.size >= MAX_ACTIVITY_STEPS) return
                if (activitySteps.lastOrNull() != cleaned) {
                    activitySteps.add(cleaned)
                }
            }

            fun maybeUpdateOngoingNotification(workingLabel: String?, contentLength: Int) {
                val now = System.currentTimeMillis()
                val labelChanged = workingLabel != lastNotifiedLabel
                if (labelChanged || now - lastNotificationUpdateAt >= NOTIFICATION_UPDATE_INTERVAL_MS) {
                    lastNotificationUpdateAt = now
                    lastNotifiedLabel = workingLabel
                    notificationHelper.updateOngoingNotification(
                        sessionId = sessionId,
                        sessionTitle = safeTitle,
                        nodeName = node.name,
                        workingLabel = workingLabel,
                        contentChars = contentLength,
                    )
                }
            }

            suspend fun publishOverlayAndMaybePersist(
                workingLabel: String?,
                forcePersist: Boolean = false,
            ) {
                val currentContent = contentBuffer.toString()
                val currentReasoning = reasoningBuffer.toString()
                val currentSteps = activitySteps.toList()
                _activeStream.value = ActiveStreamOverlay(
                    sessionId = sessionId,
                    sessionTitle = safeTitle,
                    nodeName = node.name,
                    messageId = placeholder.id,
                    content = currentContent,
                    reasoningContent = currentReasoning,
                    activityLog = currentSteps,
                    thinkingDurationMs = finalizedThinkingDurationMs,
                    workingLabel = workingLabel,
                )

                maybeUpdateOngoingNotification(workingLabel, currentContent.length)

                val now = System.currentTimeMillis()
                if (forcePersist || now - lastPersistAt >= CHECKPOINT_INTERVAL_MS) {
                    lastPersistAt = now
                    chatRepository.updateAssistantMessage(
                        messageId = placeholder.id,
                        sessionId = sessionId,
                        content = currentContent,
                        reasoningContent = currentReasoning,
                        activityLog = currentSteps,
                        thinkingDurationMs = finalizedThinkingDurationMs,
                        status = MessageStatus.STREAMING,
                    )
                }
            }

            fun flushThinkSplitter() {
                val tail = thinkSplitter.flush()
                if (tail.reasoning.isNotEmpty()) {
                    markThinkingStarted()
                    reasoningBuffer.append(tail.reasoning)
                }
                if (tail.content.isNotEmpty()) {
                    markThinkingFinished()
                    contentBuffer.append(tail.content)
                }
                if (reasoningBuffer.isNotEmpty() || activitySteps.isNotEmpty()) {
                    markThinkingFinished()
                }
            }

            val needsTailscaleConnect = usesTailscaleRoute(node) &&
                tailscaleManager.state.value !is TailscaleState.Connected
            val initialLabel = if (needsTailscaleConnect) {
                "Connecting to Tailscale\u2026"
            } else {
                DEFAULT_WORKING_LABEL
            }

            _activeStream.value = ActiveStreamOverlay(
                sessionId = sessionId,
                sessionTitle = safeTitle,
                nodeName = node.name,
                messageId = placeholder.id,
                content = "",
                reasoningContent = "",
                activityLog = emptyList(),
                thinkingDurationMs = null,
                workingLabel = initialLabel,
            )
            maybeUpdateOngoingNotification(initialLabel, 0)

            try {
                chatRepository.streamReply(
                    node = node,
                    apiKey = apiKey,
                    model = model,
                    history = history,
                    generationSettings = generationSettings,
                ).collect { event ->
                    when (event) {
                        is StreamEvent.Token -> {
                            markNodeOnlineOnce()
                            val split = thinkSplitter.feed(event.text)
                            if (split.reasoning.isNotEmpty()) {
                                markThinkingStarted()
                                reasoningBuffer.append(split.reasoning)
                            }
                            if (split.content.isNotEmpty()) {
                                markThinkingFinished()
                                contentBuffer.append(split.content)
                            }
                            val nextLabel = when {
                                split.content.isNotEmpty() -> null
                                split.reasoning.isNotEmpty() || thinkSplitter.isInsideThinkBlock -> THINKING_LABEL
                                else -> _activeStream.value?.workingLabel
                            }
                            publishOverlayAndMaybePersist(workingLabel = nextLabel)
                        }

                        is StreamEvent.ReasoningToken -> {
                            markNodeOnlineOnce()
                            markThinkingStarted()
                            reasoningBuffer.append(event.text)
                            publishOverlayAndMaybePersist(workingLabel = THINKING_LABEL)
                        }

                        is StreamEvent.ToolActivity -> {
                            markNodeOnlineOnce()
                            markThinkingStarted()
                            appendActivityStep(event.summary)
                            publishOverlayAndMaybePersist(workingLabel = event.label)
                        }

                        is StreamEvent.WorkingStatus -> {
                            _activeStream.update { current ->
                                if (current?.messageId == placeholder.id) {
                                    current.copy(workingLabel = event.label)
                                } else {
                                    current
                                }
                            }
                            maybeUpdateOngoingNotification(event.label, contentBuffer.length)
                        }

                        is StreamEvent.Done -> {
                            markedNodeOnline = true
                            healthMonitor?.recordOnline(
                                nodeId = node.id,
                                activeRoute = nodeRepository.activeRouteByNodeId.value[node.id],
                            )
                            flushThinkSplitter()
                            finalStatus = MessageStatus.COMPLETE
                        }

                        is StreamEvent.Error -> {
                            if (event.isConnectivityError) {
                                healthMonitor?.recordOffline(
                                    nodeId = node.id,
                                    detail = event.shortReason ?: "Offline",
                                )
                            }
                            flushThinkSplitter()
                            finalStatus = MessageStatus.ERROR
                            finalError = event.message
                        }
                    }
                }
            } catch (ce: CancellationException) {
                finalStatus = MessageStatus.STOPPED
                throw ce
            } catch (t: Throwable) {
                finalStatus = MessageStatus.ERROR
                finalError = t.message ?: "Streaming failed unexpectedly."
            } finally {
                withContext(NonCancellable) {
                    flushThinkSplitter()
                    val finalText = contentBuffer.toString()
                    val finalReasoning = reasoningBuffer.toString().trim()
                    val finalActivities = activitySteps.toList()
                    val hasAnyOutput = finalText.isNotBlank() ||
                        finalReasoning.isNotBlank() ||
                        finalActivities.isNotEmpty()

                    var committedStatus = finalStatus
                    var committedError = finalError

                    if (finalStatus == MessageStatus.STOPPED && !hasAnyOutput) {
                        chatRepository.deleteMessage(placeholder.id)
                    } else if (finalStatus == MessageStatus.COMPLETE && !hasAnyOutput) {
                        committedStatus = MessageStatus.ERROR
                        committedError = "The server closed the stream without sending any reply text."
                        chatRepository.updateAssistantMessage(
                            messageId = placeholder.id,
                            sessionId = sessionId,
                            content = "",
                            status = MessageStatus.ERROR,
                            errorMessage = committedError,
                        )
                    } else {
                        chatRepository.updateAssistantMessage(
                            messageId = placeholder.id,
                            sessionId = sessionId,
                            content = finalText,
                            reasoningContent = finalReasoning.takeIf { it.isNotBlank() },
                            activityLog = finalActivities,
                            thinkingDurationMs = finalizedThinkingDurationMs,
                            status = finalStatus,
                            errorMessage = finalError,
                        )
                    }

                    val isLatestRun = streamGeneration.get() == runToken
                    if (_activeStream.value?.messageId == placeholder.id) {
                        _activeStream.value = null
                    }
                    if (isLatestRun) {
                        _isStreamRunning.value = false
                        ReplyStreamService.stop(appContext)
                    }

                    // Only send a local "Done" notification if user is away from LANline and alerts are enabled.
                    val shouldNotify = (committedStatus == MessageStatus.COMPLETE || committedStatus == MessageStatus.ERROR) &&
                        !foregroundTracker.isInForeground.value
                    if (shouldNotify) {
                        val alertsEnabled = runCatching {
                            userPrefsStore.preferences.first().notifyOnBackgroundComplete
                        }.getOrDefault(true)
                        if (alertsEnabled) {
                            notificationHelper.notifyReplyFinished(
                                sessionId = sessionId,
                                sessionTitle = safeTitle,
                                content = finalText,
                                errorMessage = committedError,
                                isError = committedStatus == MessageStatus.ERROR,
                            )
                        }
                    }
                }
            }
        }
    }

    fun stopStream() {
        streamJob?.cancel()
        streamJob = null
    }

    fun stopStreamIfSession(sessionId: String) {
        if (_activeStream.value?.sessionId == sessionId) {
            stopStream()
        }
    }

    fun clearNotificationForSession(sessionId: String) {
        notificationHelper.cancelCompletedNotification(sessionId)
    }

    private fun usesTailscaleRoute(node: ServerNode): Boolean = when (node.routingMode) {
        RoutingMode.DIRECT_LAN -> false
        RoutingMode.TAILSCALE -> true
        RoutingMode.AUTO -> !node.isDualPaired && TailscaleAddressDetector.isTailscaleAddress(node.baseUrl)
    }

    companion object {
        private const val CHECKPOINT_INTERVAL_MS = 450L
        private const val NOTIFICATION_UPDATE_INTERVAL_MS = 1_200L
        private const val MAX_ACTIVITY_STEPS = 50
        private const val DEFAULT_WORKING_LABEL = "Working\u2026"
        private const val THINKING_LABEL = "Thinking\u2026"
    }
}
