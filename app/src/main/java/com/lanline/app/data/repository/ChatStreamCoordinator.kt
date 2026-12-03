package com.lanline.app.data.repository

import android.content.Context
import com.lanline.app.data.local.UserPreferences
import com.lanline.app.data.local.UserPrefsStore
import com.lanline.app.data.network.TailscaleManager
import com.lanline.app.domain.model.ChatMessage
import com.lanline.app.domain.model.MessageStatus
import com.lanline.app.domain.model.ModelLoadState
import com.lanline.app.domain.model.QueuedFollowUp
import com.lanline.app.domain.model.QueuedFollowUpPolicy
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
import java.util.concurrent.ConcurrentHashMap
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
 * Application-scoped concurrent streaming coordinator.
 *
 * Supports multiple simultaneous LLM / Hermes SSE streams across different chat sessions so users
 * can run background agent tasks on one server while chatting on another, queue follow-up messages,
 * or interrupt and steer an active agent — backed by the short-lived [ReplyStreamService].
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

    private val _activeStreams = MutableStateFlow<Map<String, ActiveStreamOverlay>>(emptyMap())
    val activeStreams: StateFlow<Map<String, ActiveStreamOverlay>> = _activeStreams.asStateFlow()

    private val _isStreamRunning = MutableStateFlow(false)
    val isStreamRunning: StateFlow<Boolean> = _isStreamRunning.asStateFlow()

    private val _queuedFollowUps = MutableStateFlow<Map<String, QueuedFollowUp>>(emptyMap())
    val queuedFollowUps: StateFlow<Map<String, QueuedFollowUp>> = _queuedFollowUps.asStateFlow()

    private val streamJobs = ConcurrentHashMap<String, Job>()
    private val streamGenerations = ConcurrentHashMap<String, AtomicLong>()
    private val notificationLock = Any()
    private var lastNotificationUpdateAt = 0L
    private var lastNotifiedSummary: String? = null

    @Volatile
    private var healthMonitor: NodeHealthMonitor? = null

    fun attachHealthMonitor(monitor: NodeHealthMonitor) {
        healthMonitor = monitor
    }

    fun isSessionStreaming(sessionId: String): Boolean =
        sessionId in _activeStreams.value || streamJobs[sessionId]?.isActive == true

    fun queueFollowUp(
        sessionId: String,
        rawText: String,
        nodeId: String? = null,
        modelName: String? = null,
    ): Boolean {
        val clean = rawText.trim()
        if (sessionId.isBlank() || clean.isEmpty()) return false
        _queuedFollowUps.update { current ->
            current + (
                sessionId to QueuedFollowUp(
                    sessionId = sessionId,
                    text = clean,
                    nodeId = nodeId,
                    modelName = modelName,
                )
                )
        }
        return true
    }

    fun clearQueuedFollowUp(sessionId: String) {
        if (sessionId.isBlank()) return
        _queuedFollowUps.update { it - sessionId }
    }

    /**
     * Immediately stops the active reply on [sessionId], waits cleanly for any partial output to
     * commit, adds [rawPrompt] as the next user message, and starts streaming the steered turn.
     */
    fun stopAndSteer(
        sessionId: String,
        rawPrompt: String,
        node: ServerNode,
        model: String,
    ): Boolean {
        val cleanPrompt = rawPrompt.trim()
        if (sessionId.isBlank() || cleanPrompt.isEmpty()) return false
        clearQueuedFollowUp(sessionId)

        val previousJob = streamJobs.remove(sessionId)
        _activeStreams.update { current ->
            val existing = current[sessionId] ?: return@update current
            current + (sessionId to existing.copy(workingLabel = "Redirecting\u2026"))
        }
        previousJob?.cancel()

        scope.launch {
            runCatching { previousJob?.join() }
            chatRepository.updateSessionEndpoint(sessionId, node, model)
            userPrefsStore.setLastSelection(node.id, model)
            chatRepository.addUserMessage(
                sessionId = sessionId,
                content = cleanPrompt,
                attachments = emptyList(),
            )
            val session = chatRepository.getSession(sessionId)
            val effectiveSettings = ResolvedGenerationSettings.resolve(
                node = node,
                chatOverrides = session?.tuningOverrides,
            )
            val history = chatRepository.getMessages(sessionId)
            startStream(
                sessionId = sessionId,
                sessionTitle = session?.title ?: "LANline Chat",
                node = node,
                model = model,
                history = history,
                generationSettings = effectiveSettings,
            )
        }
        return true
    }

    fun startStream(
        sessionId: String,
        sessionTitle: String,
        node: ServerNode,
        model: String,
        history: List<ChatMessage>,
        generationSettings: ResolvedGenerationSettings,
    ) {
        val sessionGen = streamGenerations.computeIfAbsent(sessionId) { AtomicLong(0L) }
        val runToken = sessionGen.incrementAndGet()
        val previousJob = streamJobs.remove(sessionId)
        previousJob?.cancel()
        notificationHelper.cancelCompletedNotification(sessionId)

        val safeTitle = sessionTitle.trim().ifEmpty { "LANline Chat" }
        val wasRunningBefore = _isStreamRunning.value
        _isStreamRunning.value = true
        if (!wasRunningBefore) {
            ReplyStreamService.start(
                context = appContext,
                sessionId = sessionId,
                sessionTitle = safeTitle,
                nodeName = node.name,
            )
        }

        val job = scope.launch {
            previousJob?.join()
            val placeholder = chatRepository.createAssistantPlaceholder(sessionId)
            val apiKey = nodeRepository.getApiKey(node.id)
            val readTimeoutSeconds = runCatching {
                userPrefsStore.preferences.first().streamReadTimeoutSeconds
            }.getOrDefault(UserPreferences.DEFAULT_STREAM_READ_TIMEOUT_SECONDS)

            val contentBuffer = StringBuilder()
            val reasoningBuffer = StringBuilder()
            val activitySteps = mutableListOf<String>()
            val thinkSplitter = ThinkTagSplitter()

            var thinkingStartedAtMs: Long? = null
            var finalizedThinkingDurationMs: Long? = null
            var generationStartedAtMs: Long? = null
            var latestFinishReason: String? = null
            var latestPromptTokens: Int? = null
            var latestCompletionTokens: Int? = null
            var lastPersistAt = System.currentTimeMillis()
            var finalStatus = MessageStatus.COMPLETE
            var finalError: String? = null
            var markedNodeOnline = false

            fun markGenerationStarted() {
                if (generationStartedAtMs == null) {
                    generationStartedAtMs = System.currentTimeMillis()
                }
            }

            fun markNodeOnlineOnce() {
                if (!markedNodeOnline) {
                    markedNodeOnline = true
                    healthMonitor?.recordOnline(
                        nodeId = node.id,
                        activeRoute = nodeRepository.activeRouteByNodeId.value[node.id],
                    )
                    nodeRepository.markModelLoadedOptimistically(node.id, model)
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

            suspend fun publishOverlayAndMaybePersist(
                workingLabel: String?,
                forcePersist: Boolean = false,
            ) {
                val currentContent = contentBuffer.toString()
                val currentReasoning = reasoningBuffer.toString()
                val currentSteps = activitySteps.toList()
                val overlay = ActiveStreamOverlay(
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
                _activeStreams.update { it + (sessionId to overlay) }
                refreshOngoingNotification()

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
            val modelLoadState = nodeRepository.getModelRuntimeInfo(node.id, model)?.loadState
            val initialLabel = when {
                needsTailscaleConnect -> "Connecting to Tailscale\u2026"
                modelLoadState == ModelLoadState.NOT_LOADED -> LOADING_MODEL_LABEL
                else -> DEFAULT_WORKING_LABEL
            }

            _activeStreams.update {
                it + (
                    sessionId to ActiveStreamOverlay(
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
                    )
            }
            refreshOngoingNotification(force = true)

            try {
                chatRepository.streamReply(
                    node = node,
                    apiKey = apiKey,
                    model = model,
                    history = history,
                    generationSettings = generationSettings,
                    readTimeoutSeconds = readTimeoutSeconds,
                ).collect { event ->
                    when (event) {
                        is StreamEvent.Token -> {
                            markNodeOnlineOnce()
                            markGenerationStarted()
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
                                else -> _activeStreams.value[sessionId]?.workingLabel
                            }
                            publishOverlayAndMaybePersist(workingLabel = nextLabel)
                        }

                        is StreamEvent.ReasoningToken -> {
                            markNodeOnlineOnce()
                            markGenerationStarted()
                            markThinkingStarted()
                            reasoningBuffer.append(event.text)
                            publishOverlayAndMaybePersist(workingLabel = THINKING_LABEL)
                        }

                        is StreamEvent.ToolActivity -> {
                            markNodeOnlineOnce()
                            markGenerationStarted()
                            markThinkingStarted()
                            appendActivityStep(event.summary)
                            publishOverlayAndMaybePersist(workingLabel = event.label)
                        }

                        is StreamEvent.WorkingStatus -> {
                            _activeStreams.update { current ->
                                val existing = current[sessionId]
                                if (existing?.messageId == placeholder.id) {
                                    current + (sessionId to existing.copy(workingLabel = event.label))
                                } else {
                                    current
                                }
                            }
                            refreshOngoingNotification()
                        }

                        is StreamEvent.Metadata -> {
                            markNodeOnlineOnce()
                            event.finishReason?.takeIf { it.isNotBlank() }?.let {
                                latestFinishReason = it
                            }
                            event.promptTokens?.takeIf { it >= 0 }?.let {
                                latestPromptTokens = it
                            }
                            event.completionTokens?.takeIf { it >= 0 }?.let {
                                latestCompletionTokens = it
                            }
                        }

                        is StreamEvent.Done -> {
                            markedNodeOnline = true
                            healthMonitor?.recordOnline(
                                nodeId = node.id,
                                activeRoute = nodeRepository.activeRouteByNodeId.value[node.id],
                            )
                            nodeRepository.markModelLoadedOptimistically(node.id, model)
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
                    val finalGenerationDurationMs = generationStartedAtMs?.let { started ->
                        (System.currentTimeMillis() - started).coerceAtLeast(100L)
                    }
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
                            finishReason = latestFinishReason,
                            promptTokens = latestPromptTokens,
                            completionTokens = latestCompletionTokens,
                            generationDurationMs = finalGenerationDurationMs,
                            status = finalStatus,
                            errorMessage = finalError,
                        )
                    }

                    val isLatestRunForSession = sessionGen.get() == runToken
                    if (isLatestRunForSession) {
                        streamJobs.remove(sessionId)
                    }
                    _activeStreams.update { current ->
                        if (current[sessionId]?.messageId == placeholder.id) {
                            current - sessionId
                        } else {
                            current
                        }
                    }

                    // Auto-dispatch queued follow-up if the turn finished cleanly.
                    val queuedFollowUp = if (
                        QueuedFollowUpPolicy.shouldAutoDispatch(
                            committedStatus = committedStatus,
                            isLatestRunForSession = isLatestRunForSession,
                            hasQueuedFollowUp = sessionId in _queuedFollowUps.value,
                        )
                    ) {
                        var popped: QueuedFollowUp? = null
                        _queuedFollowUps.update { current ->
                            popped = current[sessionId]
                            current - sessionId
                        }
                        popped
                    } else {
                        null
                    }

                    if (queuedFollowUp != null) {
                        dispatchQueuedFollowUp(
                            queued = queuedFollowUp,
                            fallbackNode = node,
                            fallbackModel = model,
                        )
                    } else {
                        val anyRemaining = _activeStreams.value.isNotEmpty()
                        _isStreamRunning.value = anyRemaining
                        if (anyRemaining) {
                            refreshOngoingNotification(force = true)
                        } else {
                            ReplyStreamService.stop(appContext)
                        }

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
        streamJobs[sessionId] = job
    }

    private suspend fun dispatchQueuedFollowUp(
        queued: QueuedFollowUp,
        fallbackNode: ServerNode,
        fallbackModel: String,
    ) {
        val session = chatRepository.getSession(queued.sessionId)
        val targetNode = queued.nodeId?.let { nodeRepository.getNode(it) }
            ?: session?.nodeId?.let { nodeRepository.getNode(it) }
            ?: fallbackNode
        val targetModel = queued.modelName?.takeIf { it.isNotBlank() }
            ?: session?.modelName?.takeIf { it.isNotBlank() }
            ?: fallbackModel

        chatRepository.updateSessionEndpoint(queued.sessionId, targetNode, targetModel)
        chatRepository.addUserMessage(
            sessionId = queued.sessionId,
            content = queued.text,
            attachments = emptyList(),
        )
        val effectiveSettings = ResolvedGenerationSettings.resolve(
            node = targetNode,
            chatOverrides = session?.tuningOverrides,
        )
        val history = chatRepository.getMessages(queued.sessionId)
        startStream(
            sessionId = queued.sessionId,
            sessionTitle = session?.title ?: "LANline Chat",
            node = targetNode,
            model = targetModel,
            history = history,
            generationSettings = effectiveSettings,
        )
    }

    private fun refreshOngoingNotification(force: Boolean = false) {
        val activeList = _activeStreams.value.values.toList()
        if (activeList.isEmpty()) return
        val primary = activeList.last()
        val summaryKey = "${activeList.size}|${primary.sessionId}|${primary.workingLabel.orEmpty()}"
        val now = System.currentTimeMillis()
        synchronized(notificationLock) {
            if (!force && summaryKey == lastNotifiedSummary && now - lastNotificationUpdateAt < NOTIFICATION_UPDATE_INTERVAL_MS) {
                return
            }
            lastNotificationUpdateAt = now
            lastNotifiedSummary = summaryKey
        }
        notificationHelper.updateOngoingNotification(
            sessionId = if (activeList.size > 1) null else primary.sessionId,
            sessionTitle = primary.sessionTitle,
            nodeName = primary.nodeName,
            workingLabel = primary.workingLabel,
            contentChars = primary.content.length,
            activeStreamCount = activeList.size,
            activeNodeNames = activeList.map { it.nodeName },
        )
    }

    fun stopStream(sessionId: String) {
        val job = streamJobs.remove(sessionId)
        _activeStreams.update { current ->
            val existing = current[sessionId] ?: return@update current
            current + (sessionId to existing.copy(workingLabel = "Stopping\u2026"))
        }
        job?.cancel()
    }

    fun stopAllStreams() {
        val jobs = streamJobs.values.toList()
        streamJobs.clear()
        _activeStreams.update { current ->
            current.mapValues { (_, overlay) -> overlay.copy(workingLabel = "Stopping\u2026") }
        }
        jobs.forEach { it.cancel() }
    }

    fun stopStreamIfSession(sessionId: String) {
        clearQueuedFollowUp(sessionId)
        if (sessionId in _activeStreams.value || streamJobs.containsKey(sessionId)) {
            stopStream(sessionId)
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
        private const val LOADING_MODEL_LABEL = "Loading model\u2026"
        private const val THINKING_LABEL = "Thinking\u2026"
    }
}
