package com.lanline.app.ui.chat

import android.app.Activity
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.lanline.app.data.local.AttachmentStorageManager
import com.lanline.app.data.local.UserPreferences
import com.lanline.app.data.local.UserPrefsStore
import com.lanline.app.data.network.NodeWakeManager
import com.lanline.app.data.network.NodeWakeProgress
import com.lanline.app.data.repository.ActiveStreamOverlay
import com.lanline.app.data.repository.ChatRepository
import com.lanline.app.data.repository.ChatStreamCoordinator
import com.lanline.app.data.repository.NodeHealthMonitor
import com.lanline.app.data.repository.NodeRepository
import com.lanline.app.data.repository.PromptShortcutRepository
import com.lanline.app.data.repository.ThemeRepository
import com.lanline.app.domain.billing.ThemeEntitlementPolicy
import com.lanline.app.domain.billing.ThemePackEntitlementManager
import com.lanline.app.domain.billing.ThemePackEntitlementState
import com.lanline.app.domain.model.ActiveRoute
import com.lanline.app.domain.model.ChatAttachment
import com.lanline.app.domain.model.ChatFolder
import com.lanline.app.domain.model.ChatMessage
import com.lanline.app.domain.model.ChatSession
import com.lanline.app.domain.model.EasterEggTapOutcome
import com.lanline.app.domain.model.GenerationSettings
import com.lanline.app.domain.model.LanlineThemePack
import com.lanline.app.domain.model.MessageRole
import com.lanline.app.domain.model.MessageStatus
import com.lanline.app.domain.model.ModelRuntimeInfo
import com.lanline.app.domain.model.NodeHealth
import com.lanline.app.domain.model.NodeReachability
import com.lanline.app.domain.model.PromptShortcut
import com.lanline.app.domain.model.QueuedFollowUp
import com.lanline.app.domain.model.ResolvedGenerationSettings
import com.lanline.app.domain.model.ServerNode
import com.lanline.app.domain.model.Win98EasterEggTapTracker
import com.lanline.app.domain.util.ChatDraftStore
import com.lanline.app.domain.util.ChatMarkdownExporter
import com.lanline.app.domain.util.ConversationContextSummary
import com.lanline.app.domain.util.IncomingSharePayload
import com.lanline.app.domain.util.ReplyStatsFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

data class PendingIncomingShare(
    val id: String,
    val text: String,
    val attachments: List<ChatAttachment>,
    val skippedCount: Int = 0,
    val partialError: String? = null,
)

data class PendingDraftTextUpdate(
    val id: String,
    val text: String,
    val replaceExisting: Boolean,
)

data class ChatUiState(
    val folders: List<ChatFolder> = emptyList(),
    val draftFolderId: String? = null,
    val sessions: List<ChatSession> = emptyList(),
    val totalSessionCount: Int = 0,
    val searchQuery: String = "",
    val nodes: List<ServerNode> = emptyList(),
    val activeRouteByNodeId: Map<String, ActiveRoute> = emptyMap(),
    val nodeHealthByNodeId: Map<String, NodeHealth> = emptyMap(),
    val modelRuntimeByNodeId: Map<String, Map<String, ModelRuntimeInfo>> = emptyMap(),
    val wakeProgressByNodeId: Map<String, NodeWakeProgress> = emptyMap(),
    val activeSessionId: String? = null,
    val activeSessionTitle: String? = null,
    val messages: List<ChatMessage> = emptyList(),
    val promptShortcuts: List<PromptShortcut> = emptyList(),
    val pendingAttachments: List<ChatAttachment> = emptyList(),
    val isProcessingAttachments: Boolean = false,
    val pendingIncomingShare: PendingIncomingShare? = null,
    val pendingDraftTextUpdate: PendingDraftTextUpdate? = null,
    val chatTuningOverrides: GenerationSettings = GenerationSettings(),
    val resolvedGenerationSettings: ResolvedGenerationSettings = ResolvedGenerationSettings(),
    val contextSummary: ConversationContextSummary = ConversationContextSummary(),
    val selectedNodeId: String? = null,
    val selectedNodeName: String? = null,
    val selectedModelName: String? = null,
    val isStreaming: Boolean = false,
    val activeStreamsBySessionId: Map<String, ActiveStreamOverlay> = emptyMap(),
    val queuedFollowUp: QueuedFollowUp? = null,
    val workingStatusLabel: String? = null,
    val refreshingNodeIds: Set<String> = emptySet(),
    val pickerErrorByNodeId: Map<String, String> = emptyMap(),
    val useDynamicColor: Boolean = false,
    val activeThemeId: String? = null,
    val activeThemeName: String = "System Default",
    val win98ThemeUnlocked: Boolean = false,
    val customThemes: List<LanlineThemePack> = emptyList(),
    val themePackEntitlement: ThemePackEntitlementState = ThemePackEntitlementState(),
    val notifyOnBackgroundComplete: Boolean = true,
    val hasPromptedNotifications: Boolean = false,
    val assistantStartsHandsFreeVoice: Boolean = true,
    val hasLoadedInitialData: Boolean = false,
    val snackbarMessage: String? = null,
) {
    val activeNode: ServerNode?
        get() = nodes.firstOrNull { it.id == selectedNodeId }

    val draftFolder: ChatFolder?
        get() = if (activeSessionId == null) folders.firstOrNull { it.id == draftFolderId } else null

    val selectedNodeHealth: NodeHealth
        get() = selectedNodeId?.let { nodeHealthByNodeId[it] } ?: NodeHealth()

    val selectedNodeWakeProgress: NodeWakeProgress?
        get() = selectedNodeId?.let { wakeProgressByNodeId[it] }

    val otherActiveStreamCount: Int
        get() = activeStreamsBySessionId.keys.count { it != activeSessionId }

    val activeStreamingSessionId: String?
        get() = activeStreamsBySessionId.keys.firstOrNull()

    val canSend: Boolean
        get() = !isStreaming && !isProcessingAttachments && activeNode != null && !selectedModelName.isNullOrBlank()

    val canQueueOrSteer: Boolean
        get() = isStreaming && activeSessionId != null && activeNode != null && !selectedModelName.isNullOrBlank()

    val hasActiveTuning: Boolean
        get() = resolvedGenerationSettings.hasAnyValue

    fun canSendPrompt(draft: String): Boolean =
        canSend && (draft.isNotBlank() || pendingAttachments.isNotEmpty())
}

private data class SelectionOverride(
    val nodeId: String?,
    val modelName: String?,
)

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class ChatViewModel(
    private val chatRepository: ChatRepository,
    private val nodeRepository: NodeRepository,
    private val nodeHealthMonitor: NodeHealthMonitor,
    private val nodeWakeManager: NodeWakeManager,
    private val promptShortcutRepository: PromptShortcutRepository,
    private val themeRepository: ThemeRepository,
    private val themePackEntitlementManager: ThemePackEntitlementManager,
    private val userPrefsStore: UserPrefsStore,
    private val attachmentStorage: AttachmentStorageManager,
    private val streamCoordinator: ChatStreamCoordinator,
) : ViewModel() {

    private val activeSessionId = MutableStateFlow<String?>(null)
    private val draftFolderId = MutableStateFlow<String?>(null)
    private val searchQuery = MutableStateFlow("")
    private val selectionOverride = MutableStateFlow<SelectionOverride?>(null)
    private val refreshingNodeIds = MutableStateFlow<Set<String>>(emptySet())
    private val pickerErrors = MutableStateFlow<Map<String, String>>(emptyMap())
    private val snackbarMessage = MutableStateFlow<String?>(null)
    private val pendingAttachments = MutableStateFlow<List<ChatAttachment>>(emptyList())
    private val isProcessingAttachments = MutableStateFlow(false)
    private val draftTuningOverrides = MutableStateFlow(GenerationSettings())
    private val pendingIncomingShare = MutableStateFlow<PendingIncomingShare?>(null)
    private val pendingDraftTextUpdate = MutableStateFlow<PendingDraftTextUpdate?>(null)

    private var lastHandledShareId: String? = null
    private val easterEggTapTracker = Win98EasterEggTapTracker()
    private val isSubmittingStream = AtomicBoolean(false)
    private var stagedExportMarkdown: String? = null
    private val draftStore = ChatDraftStore()

    fun getDraft(sessionId: String?): String = draftStore.get(sessionId)

    fun saveDraft(sessionId: String?, text: String) {
        draftStore.set(sessionId, text)
    }

    fun clearDraft(sessionId: String?) {
        draftStore.clear(sessionId)
    }

    private val activeSessionMessages = activeSessionId.flatMapLatest { id ->
        if (id == null) flowOf(emptyList()) else chatRepository.observeMessages(id)
    }

    private val filteredSessions = searchQuery
        .debounce { query -> if (query.isBlank()) 0L else 180L }
        .flatMapLatest { query ->
            chatRepository.searchSessions(query)
        }

    private val sessionSearchFlow = combine(
        chatRepository.sessions,
        filteredSessions,
        searchQuery,
        chatRepository.folders,
        draftFolderId,
    ) { allSessions, matchedSessions, query, folders, pendingFolderId ->
        SessionSearchSnapshot(
            allSessions = allSessions,
            filteredSessions = matchedSessions,
            searchQuery = query,
            folders = folders,
            draftFolderId = pendingFolderId,
        )
    }

    private val baseDataFlow = combine(
        sessionSearchFlow,
        nodeRepository.nodes,
        userPrefsStore.preferences,
        activeSessionId,
        activeSessionMessages,
    ) { sessionSearch, nodes, prefs, sessionId, messages ->
        BaseSnapshot(sessionSearch, nodes, prefs, sessionId, messages)
    }

    private val transientFlow = combine(
        selectionOverride,
        streamCoordinator.activeStreams,
        refreshingNodeIds,
        pickerErrors,
        snackbarMessage,
    ) { overrideSel, activeStreams, refreshing, errors, snackbar ->
        TransientSnapshot(overrideSel, activeStreams, refreshing, errors, snackbar)
    }

    private val composerAuxFlow = combine(
        pendingAttachments,
        isProcessingAttachments,
        draftTuningOverrides,
        nodeRepository.activeRouteByNodeId,
        promptShortcutRepository.shortcuts,
    ) { attachments, processing, draftTuning, activeRoutes, shortcuts ->
        ComposerAuxSnapshot(attachments, processing, draftTuning, activeRoutes, shortcuts)
    }

    private val shareUiFlow = combine(
        pendingIncomingShare,
        pendingDraftTextUpdate,
        themeRepository.customThemes,
        themePackEntitlementManager.state,
        nodeHealthMonitor.healthByNodeId,
    ) { incoming, draftUpdate, customThemes, entitlement, nodeHealth ->
        ShareUiSnapshot(incoming, draftUpdate, customThemes, entitlement, nodeHealth)
    }

    private val nodeRuntimeAndWakeFlow = combine(
        nodeRepository.modelRuntimeByNodeId,
        nodeWakeManager.wakeProgressByNodeId,
        streamCoordinator.queuedFollowUps,
    ) { runtime, wake, queued ->
        Triple(runtime, wake, queued)
    }

    val uiState: StateFlow<ChatUiState> = combine(
        baseDataFlow,
        transientFlow,
        composerAuxFlow,
        shareUiFlow,
        nodeRuntimeAndWakeFlow,
    ) { base, transient, aux, shareUi, (modelRuntimeByNodeId, wakeProgressByNodeId, queuedFollowUps) ->
        val (resolvedNode, resolvedModel) = resolveEffectiveSelection(
            nodes = base.nodes,
            overrideSelection = transient.selectionOverride,
            prefs = base.prefs,
        )

        val currentOverlay = base.activeSessionId?.let { transient.activeStreams[it] }
        val mergedMessages = mergeStreamingOverlay(
            sessionId = base.activeSessionId,
            dbMessages = base.messages,
            overlay = currentOverlay,
        )

        val currentSession = base.sessionSearch.allSessions.firstOrNull { it.id == base.activeSessionId }
        val isStreamingCurrent = currentOverlay != null
        val currentQueuedFollowUp = base.activeSessionId?.let { queuedFollowUps[it] }

        val effectiveOverrides = currentSession?.tuningOverrides ?: aux.draftTuningOverrides
        val resolvedTuning = ResolvedGenerationSettings.resolve(
            node = resolvedNode,
            chatOverrides = effectiveOverrides,
        )
        val selectedModelRuntime = if (resolvedNode != null && !resolvedModel.isNullOrBlank()) {
            modelRuntimeByNodeId[resolvedNode.id]?.get(resolvedModel)
        } else {
            null
        }
        val contextSummary = ReplyStatsFormatter.estimateConversationContext(
            messages = mergedMessages,
            systemPrompt = resolvedTuning.systemPrompt,
            pendingAttachments = aux.pendingAttachments,
            contextWindowTokens = selectedModelRuntime?.effectiveContextLength,
            isLoadedContextWindow = selectedModelRuntime?.isLoadedContextExact == true,
        )

        val resolvedActiveTheme = ThemeEntitlementPolicy.resolveActiveTheme(
            themeId = base.prefs.activeThemeId,
            win98ThemeUnlocked = base.prefs.win98ThemeUnlocked,
            customThemesUnlocked = shareUi.themePackEntitlement.isUnlocked,
            installedCustomThemes = shareUi.customThemes,
        )
        val activeThemeId = resolvedActiveTheme?.id
        val activeThemeName = resolvedActiveTheme?.name ?: "System Default"

        ChatUiState(
            folders = base.sessionSearch.folders,
            draftFolderId = base.sessionSearch.draftFolderId,
            sessions = base.sessionSearch.filteredSessions,
            totalSessionCount = base.sessionSearch.allSessions.size,
            searchQuery = base.sessionSearch.searchQuery,
            nodes = base.nodes,
            activeRouteByNodeId = aux.activeRoutes,
            nodeHealthByNodeId = shareUi.nodeHealthByNodeId,
            modelRuntimeByNodeId = modelRuntimeByNodeId,
            wakeProgressByNodeId = wakeProgressByNodeId,
            activeSessionId = base.activeSessionId,
            activeSessionTitle = currentSession?.title,
            messages = mergedMessages,
            promptShortcuts = aux.promptShortcuts,
            pendingAttachments = aux.pendingAttachments,
            isProcessingAttachments = aux.isProcessingAttachments,
            pendingIncomingShare = shareUi.pendingIncomingShare,
            pendingDraftTextUpdate = shareUi.pendingDraftTextUpdate,
            chatTuningOverrides = effectiveOverrides,
            resolvedGenerationSettings = resolvedTuning,
            contextSummary = contextSummary,
            selectedNodeId = resolvedNode?.id,
            selectedNodeName = resolvedNode?.name,
            selectedModelName = resolvedModel,
            isStreaming = isStreamingCurrent,
            activeStreamsBySessionId = transient.activeStreams,
            queuedFollowUp = currentQueuedFollowUp,
            workingStatusLabel = if (isStreamingCurrent) currentOverlay?.workingLabel else null,
            refreshingNodeIds = transient.refreshingNodeIds,
            pickerErrorByNodeId = transient.pickerErrors,
            useDynamicColor = base.prefs.useDynamicColor,
            activeThemeId = activeThemeId,
            activeThemeName = activeThemeName,
            win98ThemeUnlocked = base.prefs.win98ThemeUnlocked,
            customThemes = shareUi.customThemes,
            themePackEntitlement = shareUi.themePackEntitlement,
            notifyOnBackgroundComplete = base.prefs.notifyOnBackgroundComplete,
            hasPromptedNotifications = base.prefs.hasPromptedNotifications,
            assistantStartsHandsFreeVoice = base.prefs.assistantStartsHandsFreeVoice,
            hasLoadedInitialData = true,
            snackbarMessage = transient.snackbarMessage,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ChatUiState(),
    )

    fun updateSearchQuery(query: String) {
        searchQuery.value = query
    }

    fun clearSearchQuery() {
        searchQuery.value = ""
    }

    fun createTempCameraCapture(): Pair<Uri, File> =
        attachmentStorage.createTempCameraCapture()

    fun addPhotoAttachments(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val remainingSlots = MAX_ATTACHMENTS_PER_MESSAGE - pendingAttachments.value.size
        if (remainingSlots <= 0) {
            snackbarMessage.value = "You can attach up to $MAX_ATTACHMENTS_PER_MESSAGE items per message."
            return
        }

        val toImport = uris.take(remainingSlots)
        val skippedCount = uris.size - toImport.size

        viewModelScope.launch {
            isProcessingAttachments.value = true
            try {
                val added = mutableListOf<ChatAttachment>()
                var firstError: String? = null
                for (uri in toImport) {
                    val result = attachmentStorage.importImage(uri = uri)
                    result.onSuccess { added += it }
                        .onFailure { err ->
                            if (firstError == null) firstError = err.message
                        }
                }
                if (added.isNotEmpty()) {
                    pendingAttachments.update { current ->
                        (current + added).take(MAX_ATTACHMENTS_PER_MESSAGE)
                    }
                }
                if (firstError != null) {
                    snackbarMessage.value = firstError
                } else if (skippedCount > 0) {
                    snackbarMessage.value = "Attached ${added.size} photo(s). Limit is $MAX_ATTACHMENTS_PER_MESSAGE per message."
                }
            } finally {
                isProcessingAttachments.value = false
            }
        }
    }

    fun addCameraPhotoAttachment(uri: Uri, tempFile: File) {
        if (pendingAttachments.value.size >= MAX_ATTACHMENTS_PER_MESSAGE) {
            viewModelScope.launch(Dispatchers.IO) { runCatching { tempFile.delete() } }
            snackbarMessage.value = "You can attach up to $MAX_ATTACHMENTS_PER_MESSAGE items per message."
            return
        }

        viewModelScope.launch {
            isProcessingAttachments.value = true
            try {
                val result = attachmentStorage.importImage(
                    uri = uri,
                    fallbackName = "Camera Photo.jpg",
                    tempSourceToDelete = tempFile,
                )
                result.onSuccess { attachment ->
                    pendingAttachments.update { it + attachment }
                }.onFailure { err ->
                    snackbarMessage.value = err.message ?: "Could not attach photo."
                }
            } finally {
                isProcessingAttachments.value = false
            }
        }
    }

    fun addFileAttachment(uri: Uri) {
        if (pendingAttachments.value.size >= MAX_ATTACHMENTS_PER_MESSAGE) {
            snackbarMessage.value = "You can attach up to $MAX_ATTACHMENTS_PER_MESSAGE items per message."
            return
        }

        viewModelScope.launch {
            isProcessingAttachments.value = true
            try {
                val result = attachmentStorage.importFile(uri)
                result.onSuccess { attachment ->
                    pendingAttachments.update { it + attachment }
                    if (attachment.wasTruncated) {
                        snackbarMessage.value = "\"${attachment.displayName}\" was long and trimmed to fit cleanly."
                    }
                }.onFailure { err ->
                    snackbarMessage.value = err.message ?: "Could not attach file."
                }
            } finally {
                isProcessingAttachments.value = false
            }
        }
    }

    fun removePendingAttachment(attachmentId: String) {
        val removed = pendingAttachments.value.firstOrNull { it.id == attachmentId } ?: return
        pendingAttachments.update { list -> list.filterNot { it.id == attachmentId } }
        viewModelScope.launch(Dispatchers.IO) {
            attachmentStorage.deleteAttachments(listOf(removed))
        }
    }

    fun updateChatTuning(settings: GenerationSettings) {
        val normalized = settings.normalized()
        val sessionId = activeSessionId.value
        if (sessionId == null) {
            draftTuningOverrides.value = normalized
        } else {
            viewModelScope.launch {
                chatRepository.updateSessionTuning(sessionId, normalized)
            }
        }
    }

    fun resetChatTuning() {
        updateChatTuning(GenerationSettings())
    }

    fun showNotice(message: String) {
        snackbarMessage.value = message
    }

    fun handleIncomingShare(payload: IncomingSharePayload) {
        if (!payload.hasContent) return
        if (lastHandledShareId == payload.id) return
        lastHandledShareId = payload.id

        viewModelScope.launch {
            val urisToImport = payload.uris.take(MAX_ATTACHMENTS_PER_MESSAGE)
            val skippedCount = (payload.uris.size - urisToImport.size).coerceAtLeast(0)
            val imported = mutableListOf<ChatAttachment>()
            var firstError: String? = null

            if (urisToImport.isNotEmpty()) {
                isProcessingAttachments.value = true
                try {
                    val treatAsImage = payload.mimeType?.startsWith("image/", ignoreCase = true) == true
                    for (uri in urisToImport) {
                        val result = if (treatAsImage) {
                            attachmentStorage.importImage(uri = uri)
                        } else {
                            attachmentStorage.importFile(uri = uri)
                        }
                        result.onSuccess { imported += it }
                            .onFailure { err ->
                                if (firstError == null) firstError = err.message
                            }
                    }
                } finally {
                    isProcessingAttachments.value = false
                }
            }

            if (payload.combinedText.isBlank() && imported.isEmpty()) {
                snackbarMessage.value = firstError ?: "Could not import the shared item."
                return@launch
            }

            val hasActiveConversation = activeSessionId.value != null && uiState.value.messages.isNotEmpty()
            if (hasActiveConversation) {
                val previousStaged = pendingIncomingShare.value?.attachments.orEmpty()
                if (previousStaged.isNotEmpty()) {
                    withContext(Dispatchers.IO) {
                        attachmentStorage.deleteAttachments(previousStaged)
                    }
                }
                pendingIncomingShare.value = PendingIncomingShare(
                    id = payload.id,
                    text = payload.combinedText,
                    attachments = imported,
                    skippedCount = skippedCount,
                    partialError = firstError,
                )
            } else {
                applyShareIntoCurrentDraft(
                    share = PendingIncomingShare(
                        id = payload.id,
                        text = payload.combinedText,
                        attachments = imported,
                        skippedCount = skippedCount,
                        partialError = firstError,
                    ),
                    replaceDraft = false,
                )
            }
        }
    }

    fun acceptIncomingShareInNewChat() {
        val share = pendingIncomingShare.value ?: return
        pendingIncomingShare.value = null
        startNewChat()
        applyShareIntoCurrentDraft(share = share, replaceDraft = true)
    }

    fun acceptIncomingShareInCurrentChat() {
        val share = pendingIncomingShare.value ?: return
        pendingIncomingShare.value = null
        applyShareIntoCurrentDraft(share = share, replaceDraft = false)
    }

    fun dismissIncomingShareDialog() {
        val share = pendingIncomingShare.value ?: return
        pendingIncomingShare.value = null
        if (share.attachments.isNotEmpty()) {
            viewModelScope.launch(Dispatchers.IO) {
                attachmentStorage.deleteAttachments(share.attachments)
            }
        }
    }

    fun consumePendingDraftTextUpdate(id: String) {
        if (pendingDraftTextUpdate.value?.id == id) {
            pendingDraftTextUpdate.value = null
        }
    }

    private fun applyShareIntoCurrentDraft(
        share: PendingIncomingShare,
        replaceDraft: Boolean,
    ) {
        var overflowCount = 0
        if (share.attachments.isNotEmpty()) {
            val remainingSlots = (MAX_ATTACHMENTS_PER_MESSAGE - pendingAttachments.value.size).coerceAtLeast(0)
            val accepted = share.attachments.take(remainingSlots)
            val overflow = share.attachments.drop(remainingSlots)
            overflowCount = overflow.size
            if (accepted.isNotEmpty()) {
                pendingAttachments.update { current ->
                    (current + accepted).take(MAX_ATTACHMENTS_PER_MESSAGE)
                }
            }
            if (overflow.isNotEmpty()) {
                viewModelScope.launch(Dispatchers.IO) {
                    attachmentStorage.deleteAttachments(overflow)
                }
            }
        }

        if (replaceDraft || share.text.isNotBlank()) {
            pendingDraftTextUpdate.value = PendingDraftTextUpdate(
                id = share.id,
                text = share.text,
                replaceExisting = replaceDraft,
            )
        }

        val totalSkipped = share.skippedCount + overflowCount
        when {
            share.partialError != null -> snackbarMessage.value = share.partialError
            totalSkipped > 0 -> snackbarMessage.value =
                "Attached up to $MAX_ATTACHMENTS_PER_MESSAGE items ($totalSkipped extra skipped)."
            share.attachments.any { it.wasTruncated } -> snackbarMessage.value =
                "Shared document was long and trimmed to fit cleanly."
        }
    }

    suspend fun prepareExportTarget(sessionId: String): ExportChatTarget? {
        val session = chatRepository.getSession(sessionId) ?: return null
        val messages = chatRepository.getMessages(sessionId)
        if (messages.isEmpty()) {
            snackbarMessage.value = "This chat doesn't have any messages to export yet."
            return null
        }
        return ExportChatTarget(
            sessionId = session.id,
            title = session.title,
            messageCount = messages.size,
            suggestedFilename = ChatMarkdownExporter.suggestFilename(session.title),
            hasThinkingOrActivity = ChatMarkdownExporter.hasThinkingOrActivity(messages),
        )
    }

    fun stageExportMarkdown(markdown: String) {
        stagedExportMarkdown = markdown
    }

    fun consumeStagedExportMarkdown(): String? {
        val staged = stagedExportMarkdown
        stagedExportMarkdown = null
        return staged
    }

    fun clearStagedExportMarkdown() {
        stagedExportMarkdown = null
    }

    suspend fun buildExportMarkdown(
        sessionId: String,
        includeThinking: Boolean,
    ): String? {
        val session = chatRepository.getSession(sessionId) ?: return null
        val messages = chatRepository.getMessages(sessionId)
        if (messages.isEmpty()) return null
        return ChatMarkdownExporter.formatSession(
            session = session,
            messages = messages,
            includeThinking = includeThinking,
        )
    }

    fun startNewChat() {
        clearPendingAttachments(deleteFiles = true)
        draftTuningOverrides.value = GenerationSettings()
        draftFolderId.value = null
        activeSessionId.value = null
    }

    fun startNewChatInFolder(folderId: String) {
        clearPendingAttachments(deleteFiles = true)
        draftTuningOverrides.value = GenerationSettings()
        draftFolderId.value = folderId
        activeSessionId.value = null
    }

    fun clearDraftFolder() {
        draftFolderId.value = null
    }

    fun selectSession(sessionId: String) {
        streamCoordinator.clearNotificationForSession(sessionId)
        if (activeSessionId.value == sessionId) return
        clearPendingAttachments(deleteFiles = true)
        draftTuningOverrides.value = GenerationSettings()
        draftFolderId.value = null
        activeSessionId.value = sessionId

        viewModelScope.launch {
            val session = chatRepository.getSession(sessionId) ?: return@launch
            val savedNodeId = session.nodeId ?: return@launch
            val existingNode = nodeRepository.getNode(savedNodeId) ?: return@launch
            val restoredModel = session.modelName.takeIf { it.isNotBlank() }
                ?: existingNode.cachedModels.firstOrNull()
            selectionOverride.value = SelectionOverride(existingNode.id, restoredModel)
            userPrefsStore.setLastSelection(existingNode.id, restoredModel)
        }
    }

    fun selectNodeAndModel(nodeId: String, modelName: String) {
        val prevState = uiState.value
        val switchedMidChat = prevState.activeSessionId != null &&
            prevState.messages.isNotEmpty() &&
            (prevState.selectedNodeId != nodeId || prevState.selectedModelName != modelName)
        selectionOverride.value = SelectionOverride(nodeId, modelName)
        viewModelScope.launch {
            userPrefsStore.setLastSelection(nodeId, modelName)
            val currentId = activeSessionId.value
            val node = nodeRepository.getNode(nodeId)
            if (currentId != null && node != null) {
                chatRepository.updateSessionEndpoint(currentId, node, modelName)
            }
            if (switchedMidChat && node != null) {
                snackbarMessage.value = "Switched to ${node.name} \u00B7 $modelName \u2014 chat history kept"
            }
        }
    }

    fun refreshNodeHealthIfStale() {
        nodeHealthMonitor.pingAllIfStale()
    }

    fun wakeNode(node: ServerNode) {
        nodeWakeManager.wakeNode(node)
    }

    fun cancelWakeNode(nodeId: String) {
        nodeWakeManager.cancelWake(nodeId)
    }

    fun dismissWakeStatus(nodeId: String) {
        nodeWakeManager.dismissWakeStatus(nodeId)
    }

    fun refreshModelRuntimeQuietly(nodeId: String) {
        if (nodeId.isBlank()) return
        viewModelScope.launch {
            nodeRepository.refreshModelRuntimeQuietly(nodeId)
        }
    }

    fun refreshOnlineNodesModelRuntime() {
        val state = uiState.value
        val onlineIds = state.nodes
            .filter { node ->
                val status = state.nodeHealthByNodeId[node.id]?.status
                status == NodeReachability.ONLINE || status == null
            }
            .map { it.id }
        if (onlineIds.isEmpty()) return
        onlineIds.forEach { nodeId ->
            viewModelScope.launch {
                nodeRepository.refreshModelRuntimeQuietly(nodeId)
            }
        }
    }

    fun refreshNodeModels(nodeId: String) {
        if (nodeId in refreshingNodeIds.value) return
        refreshingNodeIds.update { it + nodeId }
        pickerErrors.update { it - nodeId }

        viewModelScope.launch {
            val result = nodeRepository.refreshModels(nodeId)
            refreshingNodeIds.update { it - nodeId }

            result.onSuccess { models ->
                if (models.isEmpty()) {
                    pickerErrors.update {
                        it + (nodeId to "Connected, but no models are currently loaded on this server.")
                    }
                } else {
                    val current = uiState.value
                    if (current.selectedNodeId == nodeId && current.selectedModelName.isNullOrBlank()) {
                        selectNodeAndModel(nodeId, models.first())
                    }
                }
            }.onFailure { err ->
                pickerErrors.update {
                    it + (nodeId to (err.message ?: "Could not fetch models from this server."))
                }
            }
        }
    }

    /**
     * Sends a one-tap continuation prompt when the latest assistant reply stopped early
     * because it hit the server's max-token length limit.
     */
    fun continueTruncatedReply(): Boolean =
        sendMessage(ReplyStatsFormatter.CONTINUE_PROMPT_TEXT)

    fun queueFollowUpMessage(rawPrompt: String): Boolean {
        val prompt = rawPrompt.trim()
        if (prompt.isEmpty()) return false
        val state = uiState.value
        val sessionId = state.activeSessionId ?: return false
        if (!state.isStreaming) return sendMessage(prompt)
        val queued = streamCoordinator.queueFollowUp(
            sessionId = sessionId,
            rawText = prompt,
            nodeId = state.selectedNodeId,
            modelName = state.selectedModelName,
        )
        if (queued) {
            snackbarMessage.value = "Queued — will send automatically when this reply finishes."
        }
        return queued
    }

    fun cancelQueuedFollowUp() {
        val sessionId = activeSessionId.value ?: return
        streamCoordinator.clearQueuedFollowUp(sessionId)
    }

    fun stopAndSteer(rawPrompt: String): Boolean {
        val prompt = rawPrompt.trim()
        if (prompt.isEmpty()) return false
        val state = uiState.value
        val sessionId = state.activeSessionId ?: return sendMessage(prompt)
        val node = state.activeNode
        val model = state.selectedModelName
        if (node == null || model.isNullOrBlank()) {
            snackbarMessage.value = "Select a server and model before steering."
            return false
        }
        if (!state.isStreaming) return sendMessage(prompt)
        return streamCoordinator.stopAndSteer(
            sessionId = sessionId,
            rawPrompt = prompt,
            node = node,
            model = model,
        )
    }

    fun steerWithQueuedFollowUp(): Boolean {
        val state = uiState.value
        val queued = state.queuedFollowUp ?: return false
        return if (state.isStreaming) {
            stopAndSteer(queued.text)
        } else {
            cancelQueuedFollowUp()
            sendMessage(queued.text)
        }
    }

    /**
     * Attempts to send [rawPrompt] (plus any pending attachments).
     * Returns `true` only when the message is accepted so the UI never wipes unsent text
     * if this chat is already replying or configuration is incomplete.
     */
    fun sendMessage(rawPrompt: String): Boolean {
        val prompt = rawPrompt.trim()
        val attachmentsToSend = pendingAttachments.value
        if (prompt.isEmpty() && attachmentsToSend.isEmpty()) return false

        val state = uiState.value
        if (state.isStreaming || state.isProcessingAttachments) return false
        if (state.activeSessionId != null && streamCoordinator.isSessionStreaming(state.activeSessionId)) {
            return false
        }

        val node = state.activeNode
        val model = state.selectedModelName
        if (node == null) {
            snackbarMessage.value = "Add a server in Server Nodes first."
            return false
        }
        if (model.isNullOrBlank()) {
            snackbarMessage.value = "Pick a model from the top selector before sending."
            return false
        }

        if (!isSubmittingStream.compareAndSet(false, true)) return false

        // Clear composer attachments immediately so double-taps cannot resend them.
        clearPendingAttachments(deleteFiles = false)

        viewModelScope.launch {
            try {
                val sessionId = state.activeSessionId ?: run {
                    val title = buildAutoTitle(prompt, attachmentsToSend)
                    val targetFolderId = draftFolderId.value?.takeIf { fid ->
                        state.folders.any { it.id == fid }
                    }
                    val created = chatRepository.createSession(
                        title = title,
                        node = node,
                        modelName = model,
                        tuningOverrides = draftTuningOverrides.value,
                        folderId = targetFolderId,
                    )
                    draftTuningOverrides.value = GenerationSettings()
                    draftFolderId.value = null
                    activeSessionId.value = created.id
                    created.id
                }

                // Ensure session endpoint matches the active node/model if changed mid-chat.
                if (state.activeSessionId != null) {
                    chatRepository.updateSessionEndpoint(sessionId, node, model)
                }

                userPrefsStore.setLastSelection(node.id, model)
                chatRepository.addUserMessage(
                    sessionId = sessionId,
                    content = prompt,
                    attachments = attachmentsToSend,
                )
                val session = chatRepository.getSession(sessionId)
                val effectiveSettings = ResolvedGenerationSettings.resolve(
                    node = node,
                    chatOverrides = session?.tuningOverrides,
                )
                val history = chatRepository.getMessages(sessionId)
                streamCoordinator.startStream(
                    sessionId = sessionId,
                    sessionTitle = session?.title ?: "LANline Chat",
                    node = node,
                    model = model,
                    history = history,
                    generationSettings = effectiveSettings,
                )
            } finally {
                isSubmittingStream.set(false)
            }
        }
        return true
    }

    fun retryAssistantMessage(assistantMessageId: String) {
        val state = uiState.value
        if (state.isStreaming) return
        val sessionId = state.activeSessionId ?: return
        if (streamCoordinator.isSessionStreaming(sessionId)) return
        val node = state.activeNode
        val model = state.selectedModelName

        if (node == null || model.isNullOrBlank()) {
            snackbarMessage.value = "Select a server and model to regenerate."
            return
        }

        if (!isSubmittingStream.compareAndSet(false, true)) return

        viewModelScope.launch {
            try {
                val removed = chatRepository.deleteMessageAndFollowing(sessionId, assistantMessageId)
                if (!removed) {
                    chatRepository.deleteMessage(assistantMessageId)
                }
                chatRepository.updateSessionEndpoint(sessionId, node, model)
                userPrefsStore.setLastSelection(node.id, model)
                val session = chatRepository.getSession(sessionId)
                val effectiveSettings = ResolvedGenerationSettings.resolve(
                    node = node,
                    chatOverrides = session?.tuningOverrides,
                )
                val history = chatRepository.getMessages(sessionId)
                if (history.none { it.role == MessageRole.USER }) return@launch
                streamCoordinator.startStream(
                    sessionId = sessionId,
                    sessionTitle = session?.title ?: "LANline Chat",
                    node = node,
                    model = model,
                    history = history,
                    generationSettings = effectiveSettings,
                )
            } finally {
                isSubmittingStream.set(false)
            }
        }
    }

    fun editAndResendUserMessage(userMessageId: String, rawNewContent: String) {
        val newContent = rawNewContent.trim()
        val state = uiState.value
        if (state.isStreaming) return
        val sessionId = state.activeSessionId ?: return
        if (streamCoordinator.isSessionStreaming(sessionId)) return
        val node = state.activeNode
        val model = state.selectedModelName

        if (node == null || model.isNullOrBlank()) {
            snackbarMessage.value = "Select a server and model before resending."
            return
        }

        if (!isSubmittingStream.compareAndSet(false, true)) return

        viewModelScope.launch {
            try {
                val updated = chatRepository.editUserMessageAndTrimAfter(
                    sessionId = sessionId,
                    messageId = userMessageId,
                    newContent = newContent,
                )
                if (!updated) return@launch
                chatRepository.updateSessionEndpoint(sessionId, node, model)
                userPrefsStore.setLastSelection(node.id, model)
                val session = chatRepository.getSession(sessionId)
                val effectiveSettings = ResolvedGenerationSettings.resolve(
                    node = node,
                    chatOverrides = session?.tuningOverrides,
                )
                val history = chatRepository.getMessages(sessionId)
                streamCoordinator.startStream(
                    sessionId = sessionId,
                    sessionTitle = session?.title ?: "LANline Chat",
                    node = node,
                    model = model,
                    history = history,
                    generationSettings = effectiveSettings,
                )
            } finally {
                isSubmittingStream.set(false)
            }
        }
    }

    fun savePromptShortcut(
        existingId: String?,
        title: String,
        promptText: String,
    ) {
        viewModelScope.launch {
            val saved = promptShortcutRepository.saveShortcut(
                existingId = existingId,
                title = title,
                promptText = promptText,
            )
            if (saved != null) {
                snackbarMessage.value = if (existingId == null) {
                    "Saved shortcut \"${saved.title}\"."
                } else {
                    "Updated shortcut \"${saved.title}\"."
                }
            }
        }
    }

    fun deletePromptShortcut(shortcutId: String) {
        viewModelScope.launch {
            promptShortcutRepository.deleteShortcut(shortcutId)
            snackbarMessage.value = "Deleted prompt shortcut."
        }
    }

    fun branchFromMessage(messageId: String) {
        val state = uiState.value
        if (state.isStreaming) return
        val sessionId = state.activeSessionId ?: return

        viewModelScope.launch {
            val branched = runCatching {
                chatRepository.branchSessionAtMessage(
                    sourceSessionId = sessionId,
                    targetMessageId = messageId,
                )
            }.getOrNull()

            if (branched != null) {
                selectSession(branched.id)
                snackbarMessage.value = "Branched into a new chat."
            } else {
                snackbarMessage.value = "Could not branch from that message."
            }
        }
    }

    fun stopGeneration() {
        val currentSessionId = activeSessionId.value ?: return
        streamCoordinator.stopStream(currentSessionId)
    }

    fun stopStreamForSession(sessionId: String) {
        streamCoordinator.stopStream(sessionId)
    }

    fun renameSession(sessionId: String, newTitle: String) {
        val clean = newTitle.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            chatRepository.renameSession(sessionId, clean)
        }
    }

    fun toggleSessionPinned(sessionId: String) {
        val current = uiState.value.sessions.firstOrNull { it.id == sessionId } ?: return
        val nextPinned = !current.isPinned
        viewModelScope.launch {
            chatRepository.setSessionPinned(sessionId, nextPinned)
        }
    }

    fun moveSessionToFolder(sessionId: String, folderId: String?) {
        viewModelScope.launch {
            chatRepository.moveSessionToFolder(sessionId, folderId)
            val folderName = folderId?.let { id -> uiState.value.folders.firstOrNull { it.id == id }?.name }
            snackbarMessage.value = if (folderName != null) {
                "Moved chat to \"$folderName\"."
            } else {
                "Removed chat from folder."
            }
        }
    }

    fun createFolder(
        name: String,
        colorHex: String? = null,
        assignSessionId: String? = null,
    ) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            val created = chatRepository.createFolder(name = clean, colorHex = colorHex) ?: return@launch
            if (assignSessionId != null) {
                chatRepository.moveSessionToFolder(assignSessionId, created.id)
                snackbarMessage.value = "Created \"${created.name}\" and moved chat."
            } else {
                snackbarMessage.value = "Created folder \"${created.name}\"."
            }
        }
    }

    fun updateFolder(
        folderId: String,
        name: String,
        colorHex: String?,
    ) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            chatRepository.updateFolder(folderId = folderId, name = clean, colorHex = colorHex)
        }
    }

    fun toggleFolderPinned(folderId: String) {
        val current = uiState.value.folders.firstOrNull { it.id == folderId } ?: return
        val nextPinned = !current.isPinned
        viewModelScope.launch {
            chatRepository.setFolderPinned(folderId, nextPinned)
        }
    }

    fun deleteFolder(folderId: String) {
        val folderName = uiState.value.folders.firstOrNull { it.id == folderId }?.name
        if (draftFolderId.value == folderId) {
            draftFolderId.value = null
        }
        viewModelScope.launch {
            chatRepository.deleteFolder(folderId)
            snackbarMessage.value = if (folderName != null) {
                "Removed folder \"$folderName\". Chats inside were kept in Recent."
            } else {
                "Removed folder. Chats inside were kept in Recent."
            }
        }
    }

    fun deleteSession(sessionId: String) {
        draftStore.removeSession(sessionId)
        streamCoordinator.stopStreamIfSession(sessionId)
        streamCoordinator.clearNotificationForSession(sessionId)
        if (activeSessionId.value == sessionId) {
            clearPendingAttachments(deleteFiles = true)
            draftTuningOverrides.value = GenerationSettings()
            activeSessionId.value = null
        }
        viewModelScope.launch {
            chatRepository.deleteSession(sessionId)
        }
    }

    fun setUseDynamicColor(enabled: Boolean) {
        viewModelScope.launch {
            userPrefsStore.setUseDynamicColor(enabled)
        }
    }

    fun onRetroBadgeTapped() {
        val unlocked = uiState.value.win98ThemeUnlocked
        when (val outcome = easterEggTapTracker.registerTap(alreadyUnlocked = unlocked)) {
            EasterEggTapOutcome.AlreadyUnlocked -> Unit
            is EasterEggTapOutcome.Silent -> Unit
            is EasterEggTapOutcome.Countdown -> {
                val noun = if (outcome.remaining == 1) "tap" else "taps"
                snackbarMessage.value = "${outcome.remaining} more $noun to boot into 1998\u2026"
            }
            EasterEggTapOutcome.Unlocked -> {
                viewModelScope.launch {
                    themeRepository.unlockAndActivateWin98()
                    snackbarMessage.value = "Welcome to LANline 98! Switch themes anytime in Appearance & Themes."
                }
            }
        }
    }

    fun selectTheme(themeId: String?) {
        viewModelScope.launch {
            themeRepository.selectTheme(themeId)
        }
    }

    fun refreshThemePackEntitlement() {
        themePackEntitlementManager.refreshEntitlement()
    }

    fun launchThemePackPurchase(activity: Activity) {
        themePackEntitlementManager.launchPurchase(activity)
    }

    fun restoreThemePackPurchase() {
        themePackEntitlementManager.restorePurchases()
    }

    fun clearThemePackStatusMessage() {
        themePackEntitlementManager.clearStatusMessage()
    }

    fun importThemeJson(rawJson: String) {
        if (!themePackEntitlementManager.state.value.isUnlocked) {
            snackbarMessage.value = "Unlock the Supporter Theme Pack to install custom themes."
            return
        }
        viewModelScope.launch {
            val result = themeRepository.importThemeJson(rawJson, activate = true)
            result.onSuccess { pack ->
                snackbarMessage.value = "Installed and applied \"${pack.name}\"."
            }.onFailure { err ->
                snackbarMessage.value = err.message ?: "Could not install that theme JSON."
            }
        }
    }

    fun saveCustomTheme(pack: LanlineThemePack) {
        if (!themePackEntitlementManager.state.value.isUnlocked) return
        viewModelScope.launch {
            val saved = themeRepository.saveCustomTheme(pack, activate = true)
            snackbarMessage.value = "Saved and applied \"${saved.name}\"."
        }
    }

    fun duplicateThemeAsCustom(source: LanlineThemePack) {
        if (!themePackEntitlementManager.state.value.isUnlocked) return
        viewModelScope.launch {
            val copy = themeRepository.duplicateThemeAsCustom(source, activate = true)
            snackbarMessage.value = "Created editable copy \"${copy.name}\"."
        }
    }

    fun deleteCustomTheme(themeId: String) {
        viewModelScope.launch {
            themeRepository.deleteCustomTheme(themeId)
            snackbarMessage.value = "Deleted custom theme."
        }
    }

    fun setNotifyOnBackgroundComplete(enabled: Boolean) {
        viewModelScope.launch {
            userPrefsStore.setNotifyOnBackgroundComplete(enabled)
        }
    }

    fun markNotificationsPrompted() {
        viewModelScope.launch {
            userPrefsStore.setHasPromptedNotifications(true)
        }
    }

    fun dismissSnackbar() {
        snackbarMessage.value = null
    }

    private fun clearPendingAttachments(deleteFiles: Boolean) {
        val existing = pendingAttachments.value
        if (existing.isEmpty()) return
        pendingAttachments.value = emptyList()
        if (deleteFiles) {
            viewModelScope.launch(Dispatchers.IO) {
                attachmentStorage.deleteAttachments(existing)
            }
        }
    }

    private fun resolveEffectiveSelection(
        nodes: List<ServerNode>,
        overrideSelection: SelectionOverride?,
        prefs: UserPreferences,
    ): Pair<ServerNode?, String?> {
        if (nodes.isEmpty()) return null to null

        // 1. Explicit in-session selection if the node still exists.
        overrideSelection?.nodeId?.let { id ->
            val match = nodes.firstOrNull { it.id == id }
            if (match != null) {
                val model = overrideSelection.modelName?.takeIf { it.isNotBlank() }
                    ?: match.cachedModels.firstOrNull()
                return match to model
            }
        }

        // 2. Last-used Node + Model remembered in DataStore.
        prefs.lastNodeId?.let { id ->
            val match = nodes.firstOrNull { it.id == id }
            if (match != null) {
                val model = prefs.lastModelName?.takeIf { it.isNotBlank() }
                    ?: match.cachedModels.firstOrNull()
                return match to model
            }
        }

        // 3. Fallback to the first node that already has cached models, else first saved node.
        val firstWithModels = nodes.firstOrNull { it.cachedModels.isNotEmpty() }
        if (firstWithModels != null) {
            return firstWithModels to firstWithModels.cachedModels.first()
        }
        return nodes.first() to null
    }

    private fun mergeStreamingOverlay(
        sessionId: String?,
        dbMessages: List<ChatMessage>,
        overlay: ActiveStreamOverlay?,
    ): List<ChatMessage> {
        if (overlay == null || overlay.sessionId != sessionId) return dbMessages
        val normalizedReasoning = overlay.reasoningContent.takeIf { it.isNotBlank() }
        val existsInDb = dbMessages.any { it.id == overlay.messageId }
        return if (existsInDb) {
            dbMessages.map { msg ->
                if (msg.id == overlay.messageId) {
                    msg.copy(
                        content = overlay.content,
                        reasoningContent = normalizedReasoning,
                        activityLog = overlay.activityLog,
                        thinkingDurationMs = overlay.thinkingDurationMs,
                        status = MessageStatus.STREAMING,
                    )
                } else {
                    msg
                }
            }
        } else {
            dbMessages + ChatMessage(
                id = overlay.messageId,
                sessionId = overlay.sessionId,
                role = MessageRole.ASSISTANT,
                content = overlay.content,
                reasoningContent = normalizedReasoning,
                activityLog = overlay.activityLog,
                thinkingDurationMs = overlay.thinkingDurationMs,
                status = MessageStatus.STREAMING,
                orderIndex = (dbMessages.maxOfOrNull { it.orderIndex } ?: -1) + 1,
            )
        }
    }

    private fun buildAutoTitle(
        prompt: String,
        attachments: List<ChatAttachment>,
    ): String {
        val seed = if (prompt.isNotBlank()) {
            prompt
        } else {
            val first = attachments.firstOrNull()
            when {
                first == null -> "New chat"
                first.isImage -> "Photo: ${first.displayName}"
                else -> "File: ${first.displayName}"
            }
        }
        val singleLine = seed.replace(Regex("\\s+"), " ").trim()
        if (singleLine.length <= MAX_AUTO_TITLE_LENGTH) return singleLine
        val cut = singleLine.take(MAX_AUTO_TITLE_LENGTH)
        val lastSpace = cut.lastIndexOf(' ')
        return if (lastSpace > 20) {
            cut.substring(0, lastSpace) + "\u2026"
        } else {
            cut + "\u2026"
        }
    }

    override fun onCleared() {
        super.onCleared()
        // Keep active streams running in ChatStreamCoordinator across UI lifecycle changes;
        // only clean up uncommitted draft attachments.
        val abandoned = pendingAttachments.value + pendingIncomingShare.value?.attachments.orEmpty()
        if (abandoned.isNotEmpty()) {
            attachmentStorage.deleteAttachments(abandoned)
        }
    }

    private data class SessionSearchSnapshot(
        val allSessions: List<ChatSession>,
        val filteredSessions: List<ChatSession>,
        val searchQuery: String,
        val folders: List<ChatFolder>,
        val draftFolderId: String?,
    )

    private data class BaseSnapshot(
        val sessionSearch: SessionSearchSnapshot,
        val nodes: List<ServerNode>,
        val prefs: UserPreferences,
        val activeSessionId: String?,
        val messages: List<ChatMessage>,
    )

    private data class TransientSnapshot(
        val selectionOverride: SelectionOverride?,
        val activeStreams: Map<String, ActiveStreamOverlay>,
        val refreshingNodeIds: Set<String>,
        val pickerErrors: Map<String, String>,
        val snackbarMessage: String?,
    )

    private data class ComposerAuxSnapshot(
        val pendingAttachments: List<ChatAttachment>,
        val isProcessingAttachments: Boolean,
        val draftTuningOverrides: GenerationSettings,
        val activeRoutes: Map<String, ActiveRoute>,
        val promptShortcuts: List<PromptShortcut>,
    )

    private data class ShareUiSnapshot(
        val pendingIncomingShare: PendingIncomingShare?,
        val pendingDraftTextUpdate: PendingDraftTextUpdate?,
        val customThemes: List<LanlineThemePack>,
        val themePackEntitlement: ThemePackEntitlementState,
        val nodeHealthByNodeId: Map<String, NodeHealth>,
    )

    companion object {
        private const val MAX_AUTO_TITLE_LENGTH = 48
        const val MAX_ATTACHMENTS_PER_MESSAGE = 4

        fun factory(
            chatRepository: ChatRepository,
            nodeRepository: NodeRepository,
            nodeHealthMonitor: NodeHealthMonitor,
            nodeWakeManager: NodeWakeManager,
            promptShortcutRepository: PromptShortcutRepository,
            themeRepository: ThemeRepository,
            themePackEntitlementManager: ThemePackEntitlementManager,
            userPrefsStore: UserPrefsStore,
            attachmentStorage: AttachmentStorageManager,
            streamCoordinator: ChatStreamCoordinator,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                ChatViewModel(
                    chatRepository = chatRepository,
                    nodeRepository = nodeRepository,
                    nodeHealthMonitor = nodeHealthMonitor,
                    nodeWakeManager = nodeWakeManager,
                    promptShortcutRepository = promptShortcutRepository,
                    themeRepository = themeRepository,
                    themePackEntitlementManager = themePackEntitlementManager,
                    userPrefsStore = userPrefsStore,
                    attachmentStorage = attachmentStorage,
                    streamCoordinator = streamCoordinator,
                ) as T
        }
    }
}
