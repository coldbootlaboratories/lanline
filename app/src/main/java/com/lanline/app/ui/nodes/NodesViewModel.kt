package com.lanline.app.ui.nodes

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.lanline.app.data.local.BackupArchiveCodec
import com.lanline.app.data.local.BackupPreviewSummary
import com.lanline.app.data.local.BackupRestoreMode
import com.lanline.app.data.local.LocalBackupManager
import com.lanline.app.data.local.UserPreferences
import com.lanline.app.data.local.UserPrefsStore
import com.lanline.app.data.network.NodeWakeManager
import com.lanline.app.data.network.NodeWakeProgress
import com.lanline.app.data.network.TailscaleManager
import com.lanline.app.data.repository.ApiKeyUpdate
import com.lanline.app.data.repository.DualConnectionTestOutcome
import com.lanline.app.data.repository.NodeHealthMonitor
import com.lanline.app.data.repository.NodeRepository
import com.lanline.app.domain.model.ActiveRoute
import com.lanline.app.domain.model.GenerationSettings
import com.lanline.app.domain.model.NodeHealth
import com.lanline.app.domain.model.RoutingMode
import com.lanline.app.domain.model.ServerNode
import com.lanline.app.domain.model.ServerPreset
import com.lanline.app.domain.model.TailscalePeer
import com.lanline.app.domain.model.TailscaleState
import com.lanline.app.domain.util.TailscaleAddressDetector
import com.lanline.app.domain.util.UrlNormalizer
import com.lanline.app.domain.util.WakeOnLanPacket
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong

sealed interface ConnectionTestResult {
    data class Success(
        val models: List<String>,
        val activeRoute: ActiveRoute? = null,
        val routeSummary: String? = null,
    ) : ConnectionTestResult

    data class Failure(val message: String) : ConnectionTestResult
}

data class NodeEditorState(
    val editingNodeId: String? = null,
    val name: String = "",
    val tailscaleUrlInput: String = "",
    val localWifiUrlInput: String = "",
    val routingMode: RoutingMode = RoutingMode.AUTO,
    val apiKeyInput: String = "",
    val hasExistingApiKey: Boolean = false,
    val clearExistingApiKey: Boolean = false,
    val defaultSystemPromptInput: String = "",
    val useDefaultTemperature: Boolean = false,
    val defaultTemperatureInput: Double = GenerationSettings.DEFAULT_TEMPERATURE_SLIDER,
    val defaultMaxTokensInput: String = "",
    val wakeMacAddressInput: String = "",
    val wakeWebhookUrlInput: String = "",
    val selectedPresetId: String? = null,
    val presetHint: String? = null,
    val isTesting: Boolean = false,
    val testResult: ConnectionTestResult? = null,
    val discoveredModels: List<String>? = null,
    val lastTestedAt: Long? = null,
    val isSaving: Boolean = false,
    val showPeerPicker: Boolean = false,
    val hasUnsavedChanges: Boolean = false,
) {
    val isEditing: Boolean get() = editingNodeId != null

    val normalizedTailscalePreview: String
        get() = if (tailscaleUrlInput.isBlank()) "" else UrlNormalizer.normalizeBaseUrl(tailscaleUrlInput)

    val normalizedWifiPreview: String
        get() = if (localWifiUrlInput.isBlank()) "" else UrlNormalizer.normalizeBaseUrl(localWifiUrlInput)

    val tailscaleUrlValidationError: String?
        get() = if (tailscaleUrlInput.isBlank()) null else UrlNormalizer.validateBaseUrl(tailscaleUrlInput)

    val wifiUrlValidationError: String?
        get() = if (localWifiUrlInput.isBlank()) null else UrlNormalizer.validateBaseUrl(localWifiUrlInput)

    val wakeMacValidationError: String?
        get() = WakeOnLanPacket.validateMacAddress(wakeMacAddressInput)

    val wakeWebhookValidationError: String?
        get() = WakeOnLanPacket.validateWebhookUrl(wakeWebhookUrlInput)

    val hasAnyWakeConfig: Boolean
        get() = wakeMacAddressInput.isNotBlank() || wakeWebhookUrlInput.isNotBlank()

    val isDualPaired: Boolean
        get() = tailscaleUrlInput.isNotBlank() && localWifiUrlInput.isNotBlank()

    val hasAnyAddress: Boolean
        get() = tailscaleUrlInput.isNotBlank() || localWifiUrlInput.isNotBlank()

    val willUseTailscale: Boolean
        get() = when {
            isDualPaired -> routingMode != RoutingMode.DIRECT_LAN
            routingMode == RoutingMode.DIRECT_LAN -> false
            routingMode == RoutingMode.TAILSCALE -> true
            tailscaleUrlInput.isNotBlank() -> true
            else -> TailscaleAddressDetector.isTailscaleAddress(localWifiUrlInput)
        }

    val defaultMaxTokensValidationError: String?
        get() {
            val trimmed = defaultMaxTokensInput.trim()
            if (trimmed.isEmpty()) return null
            val parsed = trimmed.toIntOrNull()
                ?: return "Enter a whole number (e.g. 2048) or leave blank for default."
            if (parsed < GenerationSettings.MIN_MAX_TOKENS || parsed > GenerationSettings.MAX_TOKENS_LIMIT) {
                return "Enter a value between ${GenerationSettings.MIN_MAX_TOKENS} and ${GenerationSettings.MAX_TOKENS_LIMIT}."
            }
            return null
        }

    val hasAnyDefaultTuning: Boolean
        get() = defaultSystemPromptInput.isNotBlank() ||
            useDefaultTemperature ||
            defaultMaxTokensInput.isNotBlank()

    val canTest: Boolean
        get() = !isTesting &&
            hasAnyAddress &&
            tailscaleUrlValidationError == null &&
            wifiUrlValidationError == null

    val canSave: Boolean
        get() = !isSaving &&
            hasAnyAddress &&
            tailscaleUrlValidationError == null &&
            wifiUrlValidationError == null &&
            defaultMaxTokensValidationError == null &&
            wakeMacValidationError == null &&
            wakeWebhookValidationError == null
}

data class PendingBackupRestore(
    val uri: Uri,
    val summary: BackupPreviewSummary,
)

data class NodesUiState(
    val nodes: List<ServerNode> = emptyList(),
    val activeRouteByNodeId: Map<String, ActiveRoute> = emptyMap(),
    val nodeHealthByNodeId: Map<String, NodeHealth> = emptyMap(),
    val wakeProgressByNodeId: Map<String, NodeWakeProgress> = emptyMap(),
    val editor: NodeEditorState? = null,
    val testingNodeIds: Set<String> = emptySet(),
    val cardFeedbackByNodeId: Map<String, ConnectionTestResult> = emptyMap(),
    val tailscaleState: TailscaleState = TailscaleState.Disconnected,
    val tailscaleHostname: String = UserPreferences.DEFAULT_TAILSCALE_HOSTNAME,
    val hasSavedTailscaleSession: Boolean = false,
    val tailscalePeers: List<TailscalePeer> = emptyList(),
    val isLoadingPeers: Boolean = false,
    val peersError: String? = null,
    val pendingBrowserAuthUrl: String? = null,
    val isBackupBusy: Boolean = false,
    val backupBusyLabel: String? = null,
    val pendingRestore: PendingBackupRestore? = null,
    val streamReadTimeoutSeconds: Int = UserPreferences.DEFAULT_STREAM_READ_TIMEOUT_SECONDS,
    val preferDirectWifiOverTailscale: Boolean = false,
    val assistantStartsHandsFreeVoice: Boolean = true,
    val snackbarMessage: String? = null,
)

class NodesViewModel(
    private val nodeRepository: NodeRepository,
    private val nodeHealthMonitor: NodeHealthMonitor,
    private val nodeWakeManager: NodeWakeManager,
    private val userPrefsStore: UserPrefsStore,
    private val tailscaleManager: TailscaleManager,
    private val localBackupManager: LocalBackupManager,
) : ViewModel() {

    private val editorState = MutableStateFlow<NodeEditorState?>(null)
    private val testingNodeIds = MutableStateFlow<Set<String>>(emptySet())
    private val cardFeedback = MutableStateFlow<Map<String, ConnectionTestResult>>(emptyMap())
    private val tailscalePeers = MutableStateFlow<List<TailscalePeer>>(emptyList())
    private val isLoadingPeers = MutableStateFlow(false)
    private val peersError = MutableStateFlow<String?>(null)
    private val pendingBrowserAuthUrl = MutableStateFlow<String?>(null)
    private val isBackupBusy = MutableStateFlow(false)
    private val backupBusyLabel = MutableStateFlow<String?>(null)
    private val pendingRestore = MutableStateFlow<PendingBackupRestore?>(null)
    private val snackbarMessage = MutableStateFlow<String?>(null)

    private var shouldAutoLaunchNextAuthUrl = false
    private var lastLaunchedAuthUrl: String? = null
    private val editorSessionCounter = AtomicLong(0L)
    private val editorTestCounter = AtomicLong(0L)
    private var activeEditorSessionId = 0L
    private var editorTestJob: Job? = null

    init {
        viewModelScope.launch {
            tailscaleManager.state.collect { tsState ->
                when (tsState) {
                    is TailscaleState.NeedsLogin -> {
                        if (shouldAutoLaunchNextAuthUrl &&
                            tsState.authUrl.isNotBlank() &&
                            tsState.authUrl != lastLaunchedAuthUrl
                        ) {
                            shouldAutoLaunchNextAuthUrl = false
                            lastLaunchedAuthUrl = tsState.authUrl
                            pendingBrowserAuthUrl.value = tsState.authUrl
                        }
                    }

                    is TailscaleState.Connected -> {
                        shouldAutoLaunchNextAuthUrl = false
                        lastLaunchedAuthUrl = null
                        refreshTailscalePeers()
                    }

                    is TailscaleState.Disconnected -> {
                        tailscalePeers.value = emptyList()
                        peersError.value = null
                    }

                    else -> Unit
                }
            }
        }
    }

    private val coreFlow = combine(
        nodeRepository.nodes,
        editorState,
        testingNodeIds,
        cardFeedback,
        userPrefsStore.preferences,
    ) { nodes, editor, testingIds, feedback, prefs ->
        CoreSnapshot(nodes, editor, testingIds, feedback, prefs)
    }

    private val tailscaleUiFlow = combine(
        tailscaleManager.state,
        tailscalePeers,
        isLoadingPeers,
        peersError,
        pendingBrowserAuthUrl,
    ) { tsState, peers, loadingPeers, peerErr, pendingUrl ->
        TailscaleUiSnapshot(tsState, peers, loadingPeers, peerErr, pendingUrl)
    }

    private val backupUiFlow = combine(
        isBackupBusy,
        backupBusyLabel,
        pendingRestore,
        snackbarMessage,
        nodeWakeManager.wakeProgressByNodeId,
    ) { busy, busyLabel, restore, snackbar, wakeProgress ->
        BackupUiSnapshot(busy, busyLabel, restore, snackbar, wakeProgress)
    }

    val uiState: StateFlow<NodesUiState> = combine(
        coreFlow,
        tailscaleUiFlow,
        nodeRepository.activeRouteByNodeId,
        nodeHealthMonitor.healthByNodeId,
        backupUiFlow,
    ) { core, ts, activeRoutes, nodeHealth, backup ->
        NodesUiState(
            nodes = core.nodes,
            activeRouteByNodeId = activeRoutes,
            nodeHealthByNodeId = nodeHealth,
            wakeProgressByNodeId = backup.wakeProgressByNodeId,
            editor = core.editor,
            testingNodeIds = core.testingIds,
            cardFeedbackByNodeId = core.feedback,
            tailscaleState = ts.state,
            tailscaleHostname = core.prefs.tailscaleHostname,
            hasSavedTailscaleSession = core.prefs.tailscaleSignedIn && tailscaleManager.hasPersistedSession(),
            tailscalePeers = ts.peers,
            isLoadingPeers = ts.isLoadingPeers,
            peersError = ts.peersError,
            pendingBrowserAuthUrl = ts.pendingBrowserAuthUrl,
            isBackupBusy = backup.isBusy,
            backupBusyLabel = backup.busyLabel,
            pendingRestore = backup.pendingRestore,
            streamReadTimeoutSeconds = core.prefs.streamReadTimeoutSeconds,
            preferDirectWifiOverTailscale = core.prefs.preferDirectWifiOverTailscale,
            assistantStartsHandsFreeVoice = core.prefs.assistantStartsHandsFreeVoice,
            snackbarMessage = backup.snackbarMessage,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = NodesUiState(),
    )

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

    fun updateStreamReadTimeoutSeconds(seconds: Int) {
        viewModelScope.launch {
            userPrefsStore.setStreamReadTimeoutSeconds(seconds)
        }
    }

    fun updatePreferDirectWifiOverTailscale(preferWifi: Boolean) {
        viewModelScope.launch {
            userPrefsStore.setPreferDirectWifiOverTailscale(preferWifi)
            nodeHealthMonitor.pingAllIfStale(maxAgeMs = 0L, offlineMaxAgeMs = 0L)
        }
    }

    fun updateAssistantStartsHandsFreeVoice(enabled: Boolean) {
        viewModelScope.launch {
            userPrefsStore.setAssistantStartsHandsFreeVoice(enabled)
        }
    }

    fun connectTailscale(hostname: String, authKey: String = "") {
        val cleanHost = hostname.trim().ifEmpty { UserPreferences.DEFAULT_TAILSCALE_HOSTNAME }
        shouldAutoLaunchNextAuthUrl = authKey.isBlank()
        lastLaunchedAuthUrl = null
        tailscaleManager.connect(hostname = cleanHost, authKey = authKey)
    }

    fun disconnectTailscale() {
        shouldAutoLaunchNextAuthUrl = false
        tailscaleManager.disconnect()
    }

    fun logoutTailscale() {
        shouldAutoLaunchNextAuthUrl = false
        lastLaunchedAuthUrl = null
        viewModelScope.launch {
            tailscaleManager.logout()
            tailscalePeers.value = emptyList()
            peersError.value = null
        }
    }

    fun consumePendingAuthUrl() {
        pendingBrowserAuthUrl.value = null
    }

    fun refreshTailscalePeers() {
        if (isLoadingPeers.value) return
        isLoadingPeers.value = true
        peersError.value = null

        viewModelScope.launch {
            val result = tailscaleManager.listPeers()
            isLoadingPeers.value = false
            result.onSuccess { peers ->
                tailscalePeers.value = peers
            }.onFailure { err ->
                peersError.value = err.message ?: "Could not load tailnet devices."
            }
        }
    }

    private fun cancelActiveEditorTest() {
        editorTestCounter.incrementAndGet()
        editorTestJob?.cancel()
        editorTestJob = null
    }

    fun openAddNodeDialog() {
        cancelActiveEditorTest()
        activeEditorSessionId = editorSessionCounter.incrementAndGet()
        editorState.value = NodeEditorState()
    }

    fun openEditNodeDialog(node: ServerNode) {
        cancelActiveEditorTest()
        activeEditorSessionId = editorSessionCounter.incrementAndGet()
        editorState.value = NodeEditorState(
            editingNodeId = node.id,
            name = node.name,
            tailscaleUrlInput = node.tailscaleAddress.orEmpty(),
            localWifiUrlInput = node.wifiAddress.orEmpty(),
            routingMode = node.routingMode,
            hasExistingApiKey = node.hasApiKey,
            defaultSystemPromptInput = node.defaultSystemPrompt.orEmpty(),
            useDefaultTemperature = node.defaultTemperature != null,
            defaultTemperatureInput = node.defaultTemperature ?: GenerationSettings.DEFAULT_TEMPERATURE_SLIDER,
            defaultMaxTokensInput = node.defaultMaxTokens?.toString().orEmpty(),
            wakeMacAddressInput = node.wakeMacAddress.orEmpty(),
            wakeWebhookUrlInput = node.wakeWebhookUrl.orEmpty(),
            discoveredModels = node.cachedModels.takeIf { it.isNotEmpty() },
            lastTestedAt = node.lastCheckedAt,
        )
    }

    fun dismissEditor() {
        cancelActiveEditorTest()
        activeEditorSessionId = editorSessionCounter.incrementAndGet()
        editorState.value = null
    }

    fun onNameChanged(value: String) {
        editorState.update { it?.copy(name = value, hasUnsavedChanges = true) }
    }

    fun onTailscaleUrlChanged(value: String) {
        cancelActiveEditorTest()
        editorState.update {
            it?.copy(
                tailscaleUrlInput = value,
                isTesting = false,
                testResult = null,
                hasUnsavedChanges = true,
            )
        }
    }

    fun onLocalWifiUrlChanged(value: String) {
        cancelActiveEditorTest()
        editorState.update {
            it?.copy(
                localWifiUrlInput = value,
                isTesting = false,
                testResult = null,
                hasUnsavedChanges = true,
            )
        }
    }

    fun onRoutingModeChanged(mode: RoutingMode) {
        cancelActiveEditorTest()
        editorState.update {
            it?.copy(
                routingMode = mode,
                isTesting = false,
                testResult = null,
                hasUnsavedChanges = true,
            )
        }
    }

    fun onApiKeyChanged(value: String) {
        cancelActiveEditorTest()
        editorState.update {
            it?.copy(
                apiKeyInput = value,
                clearExistingApiKey = false,
                isTesting = false,
                testResult = null,
                hasUnsavedChanges = true,
            )
        }
    }

    fun onToggleClearExistingApiKey(clear: Boolean) {
        cancelActiveEditorTest()
        editorState.update {
            it?.copy(
                clearExistingApiKey = clear,
                apiKeyInput = if (clear) "" else it.apiKeyInput,
                isTesting = false,
                testResult = null,
                hasUnsavedChanges = true,
            )
        }
    }

    fun onDefaultSystemPromptChanged(value: String) {
        editorState.update { it?.copy(defaultSystemPromptInput = value, hasUnsavedChanges = true) }
    }

    fun onToggleDefaultTemperature(enabled: Boolean) {
        editorState.update { it?.copy(useDefaultTemperature = enabled, hasUnsavedChanges = true) }
    }

    fun onDefaultTemperatureChanged(value: Double) {
        editorState.update {
            it?.copy(
                defaultTemperatureInput = GenerationSettings.sanitizeTemperature(value),
                hasUnsavedChanges = true,
            )
        }
    }

    fun onDefaultMaxTokensChanged(value: String) {
        val digitsOnly = value.filter { it.isDigit() }.take(6)
        editorState.update { it?.copy(defaultMaxTokensInput = digitsOnly, hasUnsavedChanges = true) }
    }

    fun onWakeMacAddressChanged(value: String) {
        editorState.update { it?.copy(wakeMacAddressInput = value.take(24), hasUnsavedChanges = true) }
    }

    fun onWakeWebhookUrlChanged(value: String) {
        editorState.update { it?.copy(wakeWebhookUrlInput = value, hasUnsavedChanges = true) }
    }

    fun applyServerPreset(preset: ServerPreset) {
        cancelActiveEditorTest()
        editorState.update { current ->
            current?.let { applyPresetToState(it, preset) }
        }
    }

    fun openPeerPicker() {
        editorState.update { it?.copy(showPeerPicker = true) }
        refreshTailscalePeers()
    }

    fun dismissPeerPicker() {
        editorState.update { it?.copy(showPeerPicker = false) }
    }

    fun applyTailscalePeer(peer: TailscalePeer, port: Int, presetSuffix: String?) {
        val label = if (presetSuffix.isNullOrBlank()) {
            peer.hostName
        } else {
            "${peer.hostName} $presetSuffix"
        }
        val hostAddress = peer.tailscaleIp.ifBlank { peer.dnsName }
        cancelActiveEditorTest()
        editorState.update { current ->
            current?.copy(
                name = current.name.ifBlank { label },
                tailscaleUrlInput = "$hostAddress:$port",
                routingMode = RoutingMode.AUTO,
                isTesting = false,
                testResult = null,
                showPeerPicker = false,
                hasUnsavedChanges = true,
            )
        }
    }

    fun testEditorConnection() {
        val current = editorState.value ?: return
        if (!current.canTest) return

        val sessionToken = activeEditorSessionId
        val testToken = editorTestCounter.incrementAndGet()
        editorTestJob?.cancel()
        editorState.update { it?.copy(isTesting = true, testResult = null) }

        editorTestJob = viewModelScope.launch {
            val effectiveApiKey: String? = when {
                current.apiKeyInput.isNotBlank() -> current.apiKeyInput.trim()
                current.hasExistingApiKey && !current.clearExistingApiKey && current.editingNodeId != null ->
                    nodeRepository.getApiKey(current.editingNodeId)
                else -> null
            }

            val result = nodeRepository.testConnection(
                name = current.name,
                rawTailscaleUrl = current.tailscaleUrlInput,
                rawLocalWifiUrl = current.localWifiUrlInput,
                routingMode = current.routingMode,
                apiKey = effectiveApiKey,
            )

            // Ignore stale results if the user closed the form, opened another server, or edited URLs.
            if (activeEditorSessionId != sessionToken || editorTestCounter.get() != testToken) {
                return@launch
            }

            result.onSuccess { outcome ->
                val now = System.currentTimeMillis()
                editorState.update {
                    if (activeEditorSessionId != sessionToken || editorTestCounter.get() != testToken) {
                        it
                    } else {
                        it?.copy(
                            isTesting = false,
                            testResult = ConnectionTestResult.Success(
                                models = outcome.models,
                                activeRoute = outcome.activeRoute,
                                routeSummary = formatDualOutcomeSummary(outcome),
                            ),
                            discoveredModels = outcome.models,
                            lastTestedAt = now,
                        )
                    }
                }
            }.onFailure { err ->
                editorState.update {
                    if (activeEditorSessionId != sessionToken || editorTestCounter.get() != testToken) {
                        it
                    } else {
                        it?.copy(
                            isTesting = false,
                            testResult = ConnectionTestResult.Failure(
                                err.message ?: "Could not connect to server.",
                            ),
                        )
                    }
                }
            }
        }
    }

    fun saveEditorNode() {
        val current = editorState.value ?: return
        if (!current.canSave) return

        editorState.update { it?.copy(isSaving = true) }

        viewModelScope.launch {
            val apiKeyUpdate = when {
                current.apiKeyInput.isNotBlank() -> ApiKeyUpdate.Replace(current.apiKeyInput.trim())
                current.clearExistingApiKey -> ApiKeyUpdate.Clear
                current.isEditing -> ApiKeyUpdate.KeepExisting
                else -> ApiKeyUpdate.Clear
            }

            val saved = nodeRepository.saveNode(
                existingId = current.editingNodeId,
                name = current.name,
                rawTailscaleUrl = current.tailscaleUrlInput,
                rawLocalWifiUrl = current.localWifiUrlInput,
                routingMode = current.routingMode,
                defaultSystemPrompt = current.defaultSystemPromptInput.trim().takeIf { it.isNotEmpty() },
                defaultTemperature = if (current.useDefaultTemperature) current.defaultTemperatureInput else null,
                defaultMaxTokens = current.defaultMaxTokensInput.trim().toIntOrNull(),
                wakeMacAddress = current.wakeMacAddressInput.trim().takeIf { it.isNotEmpty() },
                wakeWebhookUrl = current.wakeWebhookUrlInput.trim().takeIf { it.isNotEmpty() },
                apiKeyUpdate = apiKeyUpdate,
                cachedModels = current.discoveredModels,
                lastCheckedAt = current.lastTestedAt,
            )

            val prefs = userPrefsStore.preferences.first()
            if (prefs.lastNodeId.isNullOrBlank() || prefs.lastNodeId == saved.id) {
                val chosenModel = prefs.lastModelName?.takeIf {
                    prefs.lastNodeId == saved.id && it.isNotBlank()
                } ?: saved.cachedModels.firstOrNull()
                userPrefsStore.setLastSelection(saved.id, chosenModel)
            }

            editorState.value = null
        }
    }

    fun testSavedNode(nodeId: String) {
        if (nodeId in testingNodeIds.value) return
        testingNodeIds.update { it + nodeId }
        cardFeedback.update { it - nodeId }

        viewModelScope.launch {
            val result = nodeRepository.refreshModelsWithRoute(nodeId)
            testingNodeIds.update { it - nodeId }

            result.onSuccess { fetch ->
                val countLabel = when (fetch.models.size) {
                    0 -> "0 models loaded"
                    1 -> "1 model available"
                    else -> "${fetch.models.size} models available"
                }
                cardFeedback.update {
                    it + (
                        nodeId to ConnectionTestResult.Success(
                            models = fetch.models,
                            activeRoute = fetch.activeRoute,
                            routeSummary = "Connected via ${fetch.activeRoute.displayName} \u2014 $countLabel",
                        )
                        )
                }
                val prefs = userPrefsStore.preferences.first()
                if ((prefs.lastNodeId == nodeId || prefs.lastNodeId == null) &&
                    prefs.lastModelName.isNullOrBlank() &&
                    fetch.models.isNotEmpty()
                ) {
                    userPrefsStore.setLastSelection(nodeId, fetch.models.first())
                }
            }.onFailure { err ->
                cardFeedback.update {
                    it + (
                        nodeId to ConnectionTestResult.Failure(
                            err.message ?: "Connection failed.",
                        )
                        )
                }
            }
        }
    }

    private fun formatDualOutcomeSummary(outcome: DualConnectionTestOutcome): String {
        val countLabel = when (outcome.models.size) {
            0 -> "no models loaded yet"
            1 -> "1 model available"
            else -> "${outcome.models.size} models available"
        }
        val wifi = outcome.wifiStatus
        val ts = outcome.tailscaleStatus
        if (wifi != null && ts != null) {
            val wifiTag = if (wifi.ok) "Home Wi-Fi \u2713" else "Home Wi-Fi unreachable"
            val tsTag = if (ts.ok) "Tailscale \u2713" else "Tailscale offline"
            return "$wifiTag \u00B7 $tsTag \u2014 $countLabel"
        }
        return "Connected via ${outcome.activeRoute.displayName} \u2014 $countLabel"
    }

    fun deleteNode(nodeId: String) {
        viewModelScope.launch {
            nodeRepository.deleteNode(nodeId)
            cardFeedback.update { it - nodeId }
        }
    }

    fun suggestBackupFilename(): String = BackupArchiveCodec.suggestBackupFilename()

    fun exportBackup(destinationUri: Uri) {
        if (isBackupBusy.value) return
        viewModelScope.launch {
            isBackupBusy.value = true
            backupBusyLabel.value = "Creating backup\u2026"
            try {
                localBackupManager.exportBackup(destinationUri)
                    .onSuccess { res ->
                        val parts = buildList {
                            add("${res.nodeCount} ${if (res.nodeCount == 1) "server" else "servers"}")
                            add("${res.sessionCount} ${if (res.sessionCount == 1) "chat" else "chats"}")
                            if (res.folderCount > 0) {
                                add("${res.folderCount} ${if (res.folderCount == 1) "folder" else "folders"}")
                            }
                            if (res.attachmentCount > 0) {
                                add("${res.attachmentCount} ${if (res.attachmentCount == 1) "attachment" else "attachments"}")
                            }
                            if (res.promptShortcutCount > 0) {
                                add("${res.promptShortcutCount} ${if (res.promptShortcutCount == 1) "shortcut" else "shortcuts"}")
                            }
                            if (res.customThemeCount > 0) {
                                add("${res.customThemeCount} ${if (res.customThemeCount == 1) "theme" else "themes"}")
                            }
                        }
                        snackbarMessage.value = "Backup saved (${parts.joinToString(", ")})."
                    }
                    .onFailure { err ->
                        snackbarMessage.value = err.message ?: "Could not save backup."
                    }
            } finally {
                isBackupBusy.value = false
                backupBusyLabel.value = null
            }
        }
    }

    fun inspectBackupForRestore(sourceUri: Uri) {
        if (isBackupBusy.value) return
        viewModelScope.launch {
            isBackupBusy.value = true
            backupBusyLabel.value = "Checking backup\u2026"
            try {
                localBackupManager.inspectBackup(sourceUri)
                    .onSuccess { summary ->
                        pendingRestore.value = PendingBackupRestore(
                            uri = sourceUri,
                            summary = summary,
                        )
                    }
                    .onFailure { err ->
                        snackbarMessage.value = err.message ?: "Could not read that backup file."
                    }
            } finally {
                isBackupBusy.value = false
                backupBusyLabel.value = null
            }
        }
    }

    fun confirmRestore(mode: BackupRestoreMode) {
        val target = pendingRestore.value ?: return
        if (isBackupBusy.value) return
        pendingRestore.value = null

        viewModelScope.launch {
            isBackupBusy.value = true
            backupBusyLabel.value = if (mode == BackupRestoreMode.REPLACE) {
                "Restoring backup\u2026"
            } else {
                "Merging backup\u2026"
            }
            try {
                localBackupManager.restoreBackup(target.uri, mode)
                    .onSuccess { res ->
                        if (mode == BackupRestoreMode.MERGE &&
                            res.nodesRestored == 0 &&
                            res.foldersRestored == 0 &&
                            res.sessionsRestored == 0 &&
                            res.promptShortcutsRestored == 0 &&
                            res.customThemesRestored == 0
                        ) {
                            snackbarMessage.value = "Everything in that backup is already on this phone."
                        } else {
                            val verb = if (mode == BackupRestoreMode.REPLACE) "Restored" else "Added"
                            val parts = buildList {
                                if (res.nodesRestored > 0 || mode == BackupRestoreMode.REPLACE) {
                                    add("${res.nodesRestored} ${if (res.nodesRestored == 1) "server" else "servers"}")
                                }
                                if (res.sessionsRestored > 0 || mode == BackupRestoreMode.REPLACE) {
                                    add("${res.sessionsRestored} ${if (res.sessionsRestored == 1) "chat" else "chats"}")
                                }
                                if (res.foldersRestored > 0) {
                                    add("${res.foldersRestored} ${if (res.foldersRestored == 1) "folder" else "folders"}")
                                }
                                if (res.attachmentsRestored > 0) {
                                    add("${res.attachmentsRestored} ${if (res.attachmentsRestored == 1) "attachment" else "attachments"}")
                                }
                                if (res.promptShortcutsRestored > 0) {
                                    add("${res.promptShortcutsRestored} ${if (res.promptShortcutsRestored == 1) "shortcut" else "shortcuts"}")
                                }
                                if (res.customThemesRestored > 0) {
                                    add("${res.customThemesRestored} ${if (res.customThemesRestored == 1) "theme" else "themes"}")
                                }
                            }
                            snackbarMessage.value = "$verb ${parts.joinToString(", ")}. Re-enter any server API keys if needed."
                        }
                    }
                    .onFailure { err ->
                        snackbarMessage.value = err.message ?: "Could not restore backup."
                    }
            } finally {
                isBackupBusy.value = false
                backupBusyLabel.value = null
            }
        }
    }

    fun dismissRestoreDialog() {
        pendingRestore.value = null
    }

    fun dismissSnackbar() {
        snackbarMessage.value = null
    }

    private data class CoreSnapshot(
        val nodes: List<ServerNode>,
        val editor: NodeEditorState?,
        val testingIds: Set<String>,
        val feedback: Map<String, ConnectionTestResult>,
        val prefs: UserPreferences,
    )

    private data class TailscaleUiSnapshot(
        val state: TailscaleState,
        val peers: List<TailscalePeer>,
        val isLoadingPeers: Boolean,
        val peersError: String?,
        val pendingBrowserAuthUrl: String?,
    )

    private data class BackupUiSnapshot(
        val isBusy: Boolean,
        val busyLabel: String?,
        val pendingRestore: PendingBackupRestore?,
        val snackbarMessage: String?,
        val wakeProgressByNodeId: Map<String, NodeWakeProgress>,
    )

    companion object {
        internal fun applyPresetToState(
            current: NodeEditorState,
            preset: ServerPreset,
        ): NodeEditorState {
            val existingDefaultNames = com.lanline.app.domain.model.ServerPresets.all.map { it.defaultName }.toSet()
            val nextName = if (current.name.isBlank() || current.name.trim() in existingDefaultNames) {
                preset.defaultName
            } else {
                current.name
            }
            return current.copy(
                name = nextName,
                tailscaleUrlInput = if (preset.isCloudGateway) "" else preset.suggestedTailscaleUrl.ifBlank { current.tailscaleUrlInput },
                localWifiUrlInput = preset.suggestedWifiUrl,
                routingMode = preset.defaultRoutingMode,
                selectedPresetId = preset.id,
                presetHint = preset.helperHint,
                isTesting = false,
                testResult = null,
                hasUnsavedChanges = true,
            )
        }

        fun factory(
            nodeRepository: NodeRepository,
            nodeHealthMonitor: NodeHealthMonitor,
            nodeWakeManager: NodeWakeManager,
            userPrefsStore: UserPrefsStore,
            tailscaleManager: TailscaleManager,
            localBackupManager: LocalBackupManager,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                NodesViewModel(
                    nodeRepository = nodeRepository,
                    nodeHealthMonitor = nodeHealthMonitor,
                    nodeWakeManager = nodeWakeManager,
                    userPrefsStore = userPrefsStore,
                    tailscaleManager = tailscaleManager,
                    localBackupManager = localBackupManager,
                ) as T
        }
    }
}
