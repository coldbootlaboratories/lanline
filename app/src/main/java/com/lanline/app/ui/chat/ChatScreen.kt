package com.lanline.app.ui.chat

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.speech.RecognizerIntent
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallSplit
import androidx.compose.material.icons.automirrored.rounded.ScheduleSend
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lanline.app.AssistLaunchRequest
import com.lanline.app.OpenSessionRequest
import com.lanline.app.R
import com.lanline.app.data.network.NodeWakeProgress
import com.lanline.app.data.network.WakePhase
import com.lanline.app.data.repository.ActiveStreamOverlay
import com.lanline.app.domain.model.AttachmentType
import com.lanline.app.domain.model.BuiltInThemes
import com.lanline.app.domain.model.ChatAttachment
import com.lanline.app.domain.model.ChatFolder
import com.lanline.app.domain.model.ChatMessage
import com.lanline.app.domain.model.DefaultPromptShortcuts
import com.lanline.app.domain.model.MessageRole
import com.lanline.app.domain.model.MessageStatus
import com.lanline.app.domain.model.NodeHealth
import com.lanline.app.domain.model.NodeReachability
import com.lanline.app.domain.model.PromptShortcut
import com.lanline.app.domain.model.QueuedFollowUp
import com.lanline.app.domain.model.ResolvedGenerationSettings
import com.lanline.app.domain.model.ServerNode
import com.lanline.app.domain.model.ThemePackCodec
import com.lanline.app.domain.util.AssistLaunchAction
import com.lanline.app.domain.util.AssistLaunchPolicy
import com.lanline.app.domain.util.HandsFreePhase
import com.lanline.app.domain.util.HandsFreeVoiceReducer
import com.lanline.app.domain.util.HandsFreeVoiceState
import com.lanline.app.domain.util.IncomingShareParser
import com.lanline.app.domain.util.IncomingSharePayload
import com.lanline.app.domain.util.ReplyStatsFormatter
import com.lanline.app.ui.theme.LocalLanlineThemeStyle
import com.lanline.app.ui.theme.LanlineTheme
import com.lanline.app.ui.theme.NodeStatusDot
import com.lanline.app.ui.theme.RetroJiggleBadgeContainer
import com.lanline.app.ui.theme.ThemePickerSheet
import com.lanline.app.ui.theme.Win98ButtonFace
import com.lanline.app.ui.theme.Win98SquareIconButton
import com.lanline.app.ui.theme.lanlinePanelChrome
import com.lanline.app.ui.theme.nodeStatusShortLabel
import com.lanline.app.ui.theme.nodeStatusTextColor
import com.lanline.app.ui.theme.rememberRetroBadgeJiggleState
import com.lanline.app.ui.theme.topBarBrush
import com.lanline.app.ui.theme.win98Bevel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private data class HandsFreeMicRequest(
    val token: Long,
    val delayMs: Long,
)

@Composable
fun ChatScreen(
    viewModel: ChatViewModel,
    incomingShare: IncomingSharePayload? = null,
    onConsumeIncomingShare: (String) -> Unit = {},
    openSessionRequest: OpenSessionRequest? = null,
    onConsumeOpenSessionRequest: (String) -> Unit = {},
    assistLaunchRequest: AssistLaunchRequest? = null,
    onConsumeAssistLaunchRequest: (String) -> Unit = {},
    onNavigateToNodes: () -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val lifecycleOwner = LocalLifecycleOwner.current

    fun checkNotificationPermission(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

    var hasNotificationPermission by remember { mutableStateOf(checkNotificationPermission()) }
    var notificationRequestFromToggle by remember { mutableStateOf(false) }

    var showNodePicker by rememberSaveable { mutableStateOf(false) }
    var showTuningSheet by rememberSaveable { mutableStateOf(false) }
    var showAttachmentSheet by rememberSaveable { mutableStateOf(false) }
    var showPromptShortcutsSheet by rememberSaveable { mutableStateOf(false) }
    var showThemesSheet by rememberSaveable { mutableStateOf(false) }
    var exportTarget by remember { mutableStateOf<ExportChatTarget?>(null) }
    var previewImageAttachment by remember { mutableStateOf<ChatAttachment?>(null) }
    var pendingCameraUriString by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingCameraFilePath by rememberSaveable { mutableStateOf<String?>(null) }
    var draftOwnerSessionId by rememberSaveable { mutableStateOf(uiState.activeSessionId) }
    var promptDraft by rememberSaveable { mutableStateOf(viewModel.getDraft(uiState.activeSessionId)) }

    var handsFreeState by remember { mutableStateOf(HandsFreeVoiceState()) }
    var handsFreeMicRequest by remember { mutableStateOf<HandsFreeMicRequest?>(null) }
    var handsFreeMicTokenCounter by remember { mutableStateOf(0L) }
    var pendingHandsFreeAfterAudioPermission by remember { mutableStateOf(false) }
    var handsFreeTurnBaselineAssistantId by remember { mutableStateOf<String?>(null) }
    var handsFreeSawStreamStart by remember { mutableStateOf(false) }
    var previousSessionIdForHandsFree by remember { mutableStateOf(uiState.activeSessionId) }

    fun scheduleHandsFreeMic(delayMs: Long) {
        handsFreeMicTokenCounter += 1L
        handsFreeMicRequest = HandsFreeMicRequest(
            token = handsFreeMicTokenCounter,
            delayMs = delayMs,
        )
    }

    fun updatePromptDraft(text: String) {
        promptDraft = text
        viewModel.saveDraft(draftOwnerSessionId, text)
    }

    val readAloud = rememberReadAloudController(
        onUnavailable = { reason ->
            if (handsFreeState.isActive) {
                handsFreeMicRequest = null
                handsFreeState = HandsFreeVoiceReducer.onPause(handsFreeState, detail = reason)
            }
            viewModel.showNotice(reason)
        },
        onSpeechFinished = { finishedMsgId ->
            if (handsFreeState.phase == HandsFreePhase.SPEAKING) {
                val next = HandsFreeVoiceReducer.onSpeechFinished(handsFreeState, finishedMsgId)
                handsFreeState = next
                if (next.phase == HandsFreePhase.LISTENING) {
                    scheduleHandsFreeMic(HandsFreeVoiceReducer.ECHO_AVOIDANCE_DELAY_MS)
                }
            }
        },
        onSpeechError = { reason ->
            if (handsFreeState.phase == HandsFreePhase.SPEAKING) {
                handsFreeMicRequest = null
                handsFreeState = HandsFreeVoiceReducer.onPause(handsFreeState, detail = reason)
            }
        },
    )

    val systemVoiceLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                .orEmpty()
            if (spoken.isNotBlank()) {
                updatePromptDraft(VoiceDictationController.mergeSpokenText(promptDraft, spoken))
            }
        }
    }

    fun launchSystemVoiceFallback() {
        val intent = VoiceDictationController.buildSpeechIntent(includePartial = false)
        val launched = runCatching { systemVoiceLauncher.launch(intent) }.isSuccess
        if (!launched) {
            viewModel.showNotice("No speech recognition service is installed on this phone.")
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasNotificationPermission = granted
        val fromToggle = notificationRequestFromToggle
        notificationRequestFromToggle = false
        if (granted) {
            viewModel.setNotifyOnBackgroundComplete(true)
            if (fromToggle) {
                viewModel.showNotice("Reply alerts enabled for background replies.")
            }
        } else if (fromToggle) {
            viewModel.setNotifyOnBackgroundComplete(false)
            viewModel.showNotice("Notifications are blocked. Enable them in Android Settings for LANline to get reply alerts.")
        }
    }

    fun handleToggleReplyAlerts(enable: Boolean) {
        if (!enable) {
            viewModel.setNotifyOnBackgroundComplete(false)
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !checkNotificationPermission()) {
            notificationRequestFromToggle = true
            viewModel.markNotificationsPrompted()
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            hasNotificationPermission = true
            viewModel.setNotifyOnBackgroundComplete(true)
        }
    }

    fun maybePromptNotificationPermissionOnce() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !uiState.hasPromptedNotifications &&
            uiState.notifyOnBackgroundComplete &&
            !checkNotificationPermission()
        ) {
            notificationRequestFromToggle = false
            viewModel.markNotificationsPrompted()
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val voiceDictation = rememberVoiceDictationController(
        onLiveDraftUpdate = { spoken ->
            if (handsFreeState.isActive) {
                handsFreeState = HandsFreeVoiceReducer.onPartialTranscript(handsFreeState, spoken)
            } else {
                updatePromptDraft(spoken)
            }
        },
        onFinalDraftUpdate = { spoken ->
            if (handsFreeState.isActive) {
                val cleanSpoken = spoken.trim()
                if (cleanSpoken.isEmpty()) {
                    val outcome = HandsFreeVoiceReducer.onNoMatchTimeout(handsFreeState)
                    handsFreeState = outcome.nextState
                    if (outcome.shouldAutoRetryListening) {
                        scheduleHandsFreeMic(HandsFreeVoiceReducer.SILENCE_RETRY_DELAY_MS)
                    }
                } else {
                    val baselineId = uiState.messages.lastOrNull { it.role == MessageRole.ASSISTANT }?.id
                    if (viewModel.sendMessage(cleanSpoken)) {
                        handsFreeTurnBaselineAssistantId = baselineId
                        handsFreeSawStreamStart = false
                        handsFreeState = HandsFreeVoiceReducer.onFinalSpeechSubmitted(handsFreeState, cleanSpoken)
                        maybePromptNotificationPermissionOnce()
                    } else {
                        handsFreeState = HandsFreeVoiceReducer.onPause(
                            handsFreeState,
                            detail = "Couldn't send right now. Check your server and tap Speak.",
                        )
                    }
                }
            } else {
                updatePromptDraft(spoken)
            }
        },
        onFallbackToSystemDialog = {
            if (handsFreeState.isActive) {
                handsFreeMicRequest = null
                handsFreeState = HandsFreeVoiceReducer.onPause(
                    handsFreeState,
                    detail = "Speech recognition isn't available inline right now.",
                )
            } else {
                launchSystemVoiceFallback()
            }
        },
        onErrorMessage = { msg ->
            if (handsFreeState.isActive) {
                handsFreeMicRequest = null
                handsFreeState = HandsFreeVoiceReducer.onPause(handsFreeState, detail = msg)
            } else {
                viewModel.showNotice(msg)
            }
        },
        onNoMatch = {
            if (handsFreeState.isActive) {
                val outcome = HandsFreeVoiceReducer.onNoMatchTimeout(handsFreeState)
                handsFreeState = outcome.nextState
                if (outcome.shouldAutoRetryListening) {
                    scheduleHandsFreeMic(HandsFreeVoiceReducer.SILENCE_RETRY_DELAY_MS)
                }
            } else {
                viewModel.showNotice("Didn't catch that. Tap the mic to try again.")
            }
        },
    )

    fun endHandsFreeVoice() {
        handsFreeMicRequest = null
        voiceDictation.cancel()
        readAloud.stop()
        handsFreeState = HandsFreeVoiceReducer.stopSession()
    }

    fun startHandsFreeVoiceInternal() {
        readAloud.stop()
        voiceDictation.cancel()
        handsFreeTurnBaselineAssistantId = uiState.messages.lastOrNull { it.role == MessageRole.ASSISTANT }?.id
        handsFreeSawStreamStart = false
        handsFreeState = HandsFreeVoiceReducer.startSession()
        scheduleHandsFreeMic(delayMs = 0L)
    }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val launchHandsFree = pendingHandsFreeAfterAudioPermission
        pendingHandsFreeAfterAudioPermission = false
        if (granted) {
            if (launchHandsFree) {
                startHandsFreeVoiceInternal()
            } else {
                voiceDictation.startInline(promptDraft)
            }
        } else {
            viewModel.showNotice("Microphone permission was denied. Enable it in Android Settings to use voice input.")
        }
    }

    fun requestStartHandsFreeVoice() {
        if (uiState.activeNode == null || uiState.selectedModelName.isNullOrBlank()) {
            viewModel.showNotice("Add a server and pick a model first to start Hands-Free Voice.")
            return
        }
        if (uiState.isStreaming) {
            viewModel.showNotice("This chat is currently replying. Wait a moment or tap Stop.")
            return
        }
        val hasAudioPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        if (hasAudioPerm) {
            startHandsFreeVoiceInternal()
        } else {
            pendingHandsFreeAfterAudioPermission = true
            audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    fun handleHandsFreePrimaryAction() {
        when (handsFreeState.phase) {
            HandsFreePhase.LISTENING -> {
                handsFreeMicRequest = null
                voiceDictation.cancel()
                handsFreeState = HandsFreeVoiceReducer.onPause(handsFreeState)
            }

            HandsFreePhase.THINKING -> {
                handsFreeMicRequest = null
                viewModel.stopGeneration()
                handsFreeState = HandsFreeVoiceReducer.onReplyFailedOrStopped(
                    handsFreeState,
                    reason = "Reply stopped. Tap Speak when you're ready.",
                )
            }

            HandsFreePhase.SPEAKING -> {
                readAloud.stop()
                handsFreeState = HandsFreeVoiceReducer.onInterruptToSpeak(handsFreeState)
                scheduleHandsFreeMic(HandsFreeVoiceReducer.INTERRUPT_MIC_SETTLE_DELAY_MS)
            }

            HandsFreePhase.PAUSED,
            HandsFreePhase.OFF,
            -> {
                readAloud.stop()
                handsFreeState = HandsFreeVoiceReducer.onInterruptToSpeak(handsFreeState)
                scheduleHandsFreeMic(delayMs = 0L)
            }
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasNotificationPermission = checkNotificationPermission()
            } else if (event == Lifecycle.Event.ON_STOP && handsFreeState.phase == HandsFreePhase.LISTENING) {
                handsFreeMicRequest = null
                voiceDictation.cancel()
                handsFreeState = HandsFreeVoiceReducer.onPause(
                    handsFreeState,
                    detail = "Paused in background \u2014 tap Speak when you're back.",
                )
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    DisposableEffect(handsFreeState.isActive, context) {
        val activity = context.findActivity()
        if (handsFreeState.isActive) {
            activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    LaunchedEffect(handsFreeMicRequest) {
        val req = handsFreeMicRequest ?: return@LaunchedEffect
        if (req.delayMs > 0L) {
            delay(req.delayMs)
        }
        if (handsFreeState.phase != HandsFreePhase.LISTENING) return@LaunchedEffect
        val started = voiceDictation.startInline("", allowSystemFallback = false)
        if (!started && handsFreeState.phase == HandsFreePhase.LISTENING) {
            handsFreeState = HandsFreeVoiceReducer.onPause(
                handsFreeState,
                detail = "Could not open the microphone. Tap Speak to try again.",
            )
        }
    }

    LaunchedEffect(
        handsFreeState.phase,
        uiState.isStreaming,
        uiState.messages,
        uiState.activeSessionId,
    ) {
        if (handsFreeState.phase != HandsFreePhase.THINKING) return@LaunchedEffect
        if (uiState.isStreaming) {
            handsFreeSawStreamStart = true
            return@LaunchedEffect
        }
        val latestAssistant = uiState.messages.lastOrNull { it.role == MessageRole.ASSISTANT }
        if (latestAssistant != null && latestAssistant.id != handsFreeTurnBaselineAssistantId) {
            when (latestAssistant.status) {
                MessageStatus.COMPLETE,
                MessageStatus.STOPPED,
                -> {
                    handsFreeTurnBaselineAssistantId = latestAssistant.id
                    val started = readAloud.speakMessage(latestAssistant.id, latestAssistant.content)
                    handsFreeState = HandsFreeVoiceReducer.onReplyCompleted(
                        state = handsFreeState,
                        messageId = latestAssistant.id,
                        hasSpeakableText = started,
                    )
                }

                MessageStatus.ERROR -> {
                    handsFreeTurnBaselineAssistantId = latestAssistant.id
                    handsFreeState = HandsFreeVoiceReducer.onReplyFailedOrStopped(
                        state = handsFreeState,
                        reason = latestAssistant.errorMessage ?: "Could not reach your server.",
                    )
                }

                MessageStatus.STREAMING -> Unit
            }
        } else if (handsFreeSawStreamStart) {
            handsFreeState = HandsFreeVoiceReducer.onReplyFailedOrStopped(
                state = handsFreeState,
                reason = "Reply stopped. Tap Speak when you're ready.",
            )
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(
            maxItems = ChatViewModel.MAX_ATTACHMENTS_PER_MESSAGE,
        ),
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.addPhotoAttachments(uris)
        }
    }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
    ) { saved ->
        val uriStr = pendingCameraUriString
        val filePath = pendingCameraFilePath
        pendingCameraUriString = null
        pendingCameraFilePath = null
        if (uriStr != null && filePath != null) {
            val uri = runCatching { Uri.parse(uriStr) }.getOrNull()
            val file = File(filePath)
            if (saved && uri != null) {
                viewModel.addCameraPhotoAttachment(uri, file)
            } else {
                runCatching { file.delete() }
            }
        }
    }

    val openDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            viewModel.addFileAttachment(uri)
        }
    }

    val saveMarkdownLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/markdown"),
    ) { uri ->
        val markdown = viewModel.consumeStagedExportMarkdown()
        if (uri != null && markdown != null) {
            scope.launch {
                val res = withContext(Dispatchers.IO) {
                    ChatExportFileHelper.writeMarkdownToUri(context, uri, markdown)
                }
                res.onSuccess {
                    viewModel.showNotice("Saved Markdown file.")
                }.onFailure { err ->
                    viewModel.showNotice(err.message ?: "Could not save Markdown file.")
                }
            }
        } else if (uri != null) {
            viewModel.showNotice("Export expired before saving. Please try exporting again.")
        }
    }

    fun openExportSheetForSession(sessionId: String) {
        scope.launch {
            val target = viewModel.prepareExportTarget(sessionId)
            if (target != null) {
                exportTarget = target
            }
        }
    }

    fun handleMicTap() {
        if (voiceDictation.isListening) {
            voiceDictation.stop()
            return
        }
        readAloud.stop()
        val hasAudioPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        if (hasAudioPerm) {
            voiceDictation.startInline(promptDraft)
        } else {
            pendingHandsFreeAfterAudioPermission = false
            audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    fun handleTakePhoto() {
        val capture = runCatching { viewModel.createTempCameraCapture() }.getOrNull()
        if (capture == null) {
            viewModel.showNotice("Could not prepare camera capture.")
            return
        }
        pendingCameraUriString = capture.first.toString()
        pendingCameraFilePath = capture.second.absolutePath
        val launched = runCatching { takePictureLauncher.launch(capture.first) }.isSuccess
        if (!launched) {
            pendingCameraUriString = null
            pendingCameraFilePath = null
            runCatching { capture.second.delete() }
            viewModel.showNotice("No camera app was found on this phone.")
        }
    }

    LaunchedEffect(openSessionRequest?.eventId) {
        val req = openSessionRequest ?: return@LaunchedEffect
        viewModel.selectSession(req.sessionId)
        onConsumeOpenSessionRequest(req.eventId)
    }

    LaunchedEffect(assistLaunchRequest?.eventId, uiState.hasLoadedInitialData) {
        val req = assistLaunchRequest ?: return@LaunchedEffect
        if (!uiState.hasLoadedInitialData) return@LaunchedEffect
        onConsumeAssistLaunchRequest(req.eventId)
        when (
            AssistLaunchPolicy.resolveAction(
                isAnyStreamRunning = uiState.activeStreamingSessionId != null,
                preferHandsFreeVoice = uiState.assistantStartsHandsFreeVoice,
                hasReadyServerAndModel = uiState.canSend,
            )
        ) {
            AssistLaunchAction.KEEP_ACTIVE_STREAM -> {
                uiState.activeStreamingSessionId?.let(viewModel::selectSession)
            }

            AssistLaunchAction.START_HANDS_FREE_VOICE -> {
                if (uiState.activeSessionId != null) {
                    viewModel.startNewChat()
                }
                requestStartHandsFreeVoice()
            }

            AssistLaunchAction.START_NEW_TEXT_CHAT -> {
                if (uiState.activeSessionId != null) {
                    viewModel.startNewChat()
                }
                if (uiState.nodes.isEmpty()) {
                    viewModel.showNotice("Add a server in Server Nodes to start chatting.")
                }
            }
        }
    }

    LaunchedEffect(incomingShare?.id) {
        val share = incomingShare ?: return@LaunchedEffect
        viewModel.handleIncomingShare(share)
        onConsumeIncomingShare(share.id)
    }

    LaunchedEffect(uiState.pendingDraftTextUpdate?.id) {
        val update = uiState.pendingDraftTextUpdate ?: return@LaunchedEffect
        val targetSessionId = uiState.activeSessionId
        if (draftOwnerSessionId != targetSessionId) {
            viewModel.saveDraft(draftOwnerSessionId, promptDraft)
            draftOwnerSessionId = targetSessionId
            promptDraft = viewModel.getDraft(targetSessionId)
        }
        val merged = if (update.replaceExisting) {
            update.text
        } else {
            IncomingShareParser.mergeWithDraft(promptDraft, update.text)
        }
        updatePromptDraft(merged)
        viewModel.consumePendingDraftTextUpdate(update.id)
    }

    LaunchedEffect(uiState.snackbarMessage) {
        val msg = uiState.snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.dismissSnackbar()
    }

    LaunchedEffect(uiState.activeSessionId, uiState.isStreaming) {
        if (uiState.isStreaming) {
            readAloud.stop()
        }
    }

    LaunchedEffect(uiState.activeSessionId) {
        val createdFirstHandsFreeSession =
            previousSessionIdForHandsFree == null &&
                uiState.activeSessionId != null &&
                handsFreeState.isActive
        previousSessionIdForHandsFree = uiState.activeSessionId

        if (!createdFirstHandsFreeSession) {
            if (handsFreeState.isActive) {
                endHandsFreeVoice()
            } else {
                readAloud.stop()
                voiceDictation.cancel()
            }
        }
        if (draftOwnerSessionId != uiState.activeSessionId) {
            viewModel.saveDraft(draftOwnerSessionId, promptDraft)
            draftOwnerSessionId = uiState.activeSessionId
            promptDraft = viewModel.getDraft(uiState.activeSessionId)
        }
    }

    LaunchedEffect(uiState.selectedNodeId, uiState.selectedNodeHealth.status) {
        val nodeId = uiState.selectedNodeId ?: return@LaunchedEffect
        if (uiState.selectedNodeHealth.status == NodeReachability.ONLINE) {
            viewModel.refreshModelRuntimeQuietly(nodeId)
        }
    }

    LaunchedEffect(drawerState.isClosed) {
        if (drawerState.isClosed && uiState.searchQuery.isNotEmpty()) {
            viewModel.clearSearchQuery()
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ChatDrawerContent(
                folders = uiState.folders,
                sessions = uiState.sessions,
                totalSessionCount = uiState.totalSessionCount,
                searchQuery = uiState.searchQuery,
                activeSessionId = uiState.activeSessionId,
                activeStreamsBySessionId = uiState.activeStreamsBySessionId,
                notifyOnBackgroundComplete = uiState.notifyOnBackgroundComplete && hasNotificationPermission,
                activeThemeName = uiState.activeThemeName,
                win98ThemeUnlocked = uiState.win98ThemeUnlocked,
                useDynamicColor = uiState.useDynamicColor,
                onSearchQueryChange = viewModel::updateSearchQuery,
                onRetroBadgeTap = viewModel::onRetroBadgeTapped,
                onNewChat = {
                    endHandsFreeVoice()
                    viewModel.clearSearchQuery()
                    viewModel.startNewChat()
                    scope.launch { drawerState.close() }
                },
                onNewChatInFolder = { folderId ->
                    endHandsFreeVoice()
                    viewModel.clearSearchQuery()
                    viewModel.startNewChatInFolder(folderId)
                    scope.launch { drawerState.close() }
                },
                onSelectSession = { sessionId ->
                    endHandsFreeVoice()
                    viewModel.clearSearchQuery()
                    viewModel.selectSession(sessionId)
                    scope.launch { drawerState.close() }
                },
                onStopSessionStream = viewModel::stopStreamForSession,
                onRenameSession = viewModel::renameSession,
                onTogglePinSession = viewModel::toggleSessionPinned,
                onMoveSessionToFolder = viewModel::moveSessionToFolder,
                onExportSession = { sessionId ->
                    scope.launch { drawerState.close() }
                    openExportSheetForSession(sessionId)
                },
                onDeleteSession = viewModel::deleteSession,
                onCreateFolder = viewModel::createFolder,
                onUpdateFolder = viewModel::updateFolder,
                onTogglePinFolder = viewModel::toggleFolderPinned,
                onDeleteFolder = viewModel::deleteFolder,
                onOpenServerSettings = {
                    endHandsFreeVoice()
                    viewModel.clearSearchQuery()
                    scope.launch { drawerState.close() }
                    onNavigateToNodes()
                },
                onOpenThemes = {
                    scope.launch { drawerState.close() }
                    showThemesSheet = true
                },
                onToggleReplyAlerts = ::handleToggleReplyAlerts,
                onToggleDynamicColor = viewModel::setUseDynamicColor,
            )
        },
    ) {
        ChatScreenContent(
            uiState = uiState,
            promptDraft = promptDraft,
            snackbarHostState = snackbarHostState,
            isListeningVoice = voiceDictation.isListening,
            speakingMessageId = readAloud.speakingMessageId,
            handsFreeState = handsFreeState,
            onPromptChange = ::updatePromptDraft,
            onOpenDrawer = { scope.launch { drawerState.open() } },
            onOpenNodePicker = {
                viewModel.refreshNodeHealthIfStale()
                viewModel.refreshOnlineNodesModelRuntime()
                showNodePicker = true
            },
            onOpenTuning = { showTuningSheet = true },
            onNewChat = {
                endHandsFreeVoice()
                viewModel.startNewChat()
            },
            onClearDraftFolder = viewModel::clearDraftFolder,
            onOpenAttachments = { showAttachmentSheet = true },
            onOpenPromptShortcuts = { showPromptShortcutsSheet = true },
            onSelectShortcut = { shortcut ->
                updatePromptDraft(DefaultPromptShortcuts.applyShortcutToDraft(promptDraft, shortcut.promptText))
            },
            onRemovePendingAttachment = viewModel::removePendingAttachment,
            onPreviewImage = { previewImageAttachment = it },
            onToggleVoiceInput = ::handleMicTap,
            onStartHandsFreeVoice = ::requestStartHandsFreeVoice,
            onHandsFreePrimaryAction = ::handleHandsFreePrimaryAction,
            onEndHandsFreeVoice = ::endHandsFreeVoice,
            onToggleReadAloud = { message ->
                if (handsFreeState.isActive) {
                    endHandsFreeVoice()
                }
                readAloud.toggleRead(message.id, message.content)
            },
            onSend = {
                val text = promptDraft
                if (viewModel.sendMessage(text)) {
                    voiceDictation.cancel()
                    readAloud.stop()
                    updatePromptDraft("")
                    maybePromptNotificationPermissionOnce()
                }
            },
            onQueueFollowUp = {
                val text = promptDraft
                if (viewModel.queueFollowUpMessage(text)) {
                    voiceDictation.cancel()
                    updatePromptDraft("")
                }
            },
            onCancelQueuedFollowUp = viewModel::cancelQueuedFollowUp,
            onEditQueuedFollowUp = { queuedText ->
                viewModel.cancelQueuedFollowUp()
                updatePromptDraft(queuedText)
            },
            onStopAndSteer = {
                val text = promptDraft
                if (viewModel.stopAndSteer(text)) {
                    voiceDictation.cancel()
                    readAloud.stop()
                    updatePromptDraft("")
                    maybePromptNotificationPermissionOnce()
                }
            },
            onSteerWithQueuedFollowUp = {
                if (viewModel.steerWithQueuedFollowUp()) {
                    readAloud.stop()
                    maybePromptNotificationPermissionOnce()
                }
            },
            onStop = viewModel::stopGeneration,
            onRetryMessage = { id ->
                readAloud.stop()
                viewModel.retryAssistantMessage(id)
            },
            onContinueReply = {
                readAloud.stop()
                if (viewModel.continueTruncatedReply()) {
                    maybePromptNotificationPermissionOnce()
                }
            },
            onEditMessage = { id, newContent ->
                readAloud.stop()
                viewModel.editAndResendUserMessage(id, newContent)
            },
            onBranchMessage = { id ->
                endHandsFreeVoice()
                viewModel.branchFromMessage(id)
            },
            onRetroBadgeTap = viewModel::onRetroBadgeTapped,
            onWakeSelectedNode = { uiState.activeNode?.let(viewModel::wakeNode) },
            onCancelWakeSelectedNode = { uiState.selectedNodeId?.let(viewModel::cancelWakeNode) },
            onDismissWakeStatus = { uiState.selectedNodeId?.let(viewModel::dismissWakeStatus) },
            onManageServers = {
                endHandsFreeVoice()
                onNavigateToNodes()
            },
        )
    }

    if (showNodePicker) {
        NodeModelPickerSheet(
            nodes = uiState.nodes,
            activeRouteByNodeId = uiState.activeRouteByNodeId,
            nodeHealthByNodeId = uiState.nodeHealthByNodeId,
            modelRuntimeByNodeId = uiState.modelRuntimeByNodeId,
            wakeProgressByNodeId = uiState.wakeProgressByNodeId,
            selectedNodeId = uiState.selectedNodeId,
            selectedModelName = uiState.selectedModelName,
            refreshingNodeIds = uiState.refreshingNodeIds,
            errorByNodeId = uiState.pickerErrorByNodeId,
            onSelectModel = viewModel::selectNodeAndModel,
            onRefreshNode = viewModel::refreshNodeModels,
            onWakeNode = viewModel::wakeNode,
            onCancelWakeNode = viewModel::cancelWakeNode,
            onManageServers = onNavigateToNodes,
            onDismiss = { showNodePicker = false },
        )
    }

    if (showTuningSheet) {
        val activeSessionId = uiState.activeSessionId
        ChatTuningSheet(
            activeNode = uiState.activeNode,
            chatOverrides = uiState.chatTuningOverrides,
            contextSummary = uiState.contextSummary,
            canExportChat = activeSessionId != null && uiState.messages.isNotEmpty(),
            onExportChat = {
                if (activeSessionId != null) {
                    openExportSheetForSession(activeSessionId)
                }
            },
            onApply = viewModel::updateChatTuning,
            onReset = viewModel::resetChatTuning,
            onDismiss = { showTuningSheet = false },
        )
    }

    exportTarget?.let { target ->
        ExportChatSheet(
            target = target,
            onShareMarkdown = { includeThinking ->
                exportTarget = null
                scope.launch {
                    val markdown = viewModel.buildExportMarkdown(target.sessionId, includeThinking)
                    if (markdown == null) {
                        viewModel.showNotice("Could not prepare chat export.")
                        return@launch
                    }
                    val intentResult = withContext(Dispatchers.IO) {
                        ChatExportFileHelper.buildShareMarkdownIntent(
                            context = context,
                            filename = target.suggestedFilename,
                            title = target.title,
                            markdown = markdown,
                        )
                    }
                    intentResult.onSuccess { chooserIntent ->
                        runCatching { context.startActivity(chooserIntent) }
                            .onFailure { viewModel.showNotice("No app available to share Markdown.") }
                    }.onFailure { err ->
                        viewModel.showNotice(err.message ?: "Could not prepare Markdown file.")
                    }
                }
            },
            onSaveMarkdownFile = { includeThinking ->
                exportTarget = null
                scope.launch {
                    val markdown = viewModel.buildExportMarkdown(target.sessionId, includeThinking)
                    if (markdown == null) {
                        viewModel.showNotice("Could not prepare chat export.")
                        return@launch
                    }
                    viewModel.stageExportMarkdown(markdown)
                    val launched = runCatching {
                        saveMarkdownLauncher.launch(target.suggestedFilename)
                    }.isSuccess
                    if (!launched) {
                        viewModel.clearStagedExportMarkdown()
                        viewModel.showNotice("Could not open the file picker.")
                    }
                }
            },
            onCopyMarkdown = { includeThinking ->
                exportTarget = null
                scope.launch {
                    val markdown = viewModel.buildExportMarkdown(target.sessionId, includeThinking)
                    if (markdown == null) {
                        viewModel.showNotice("Could not prepare chat export.")
                        return@launch
                    }
                    clipboard.setText(AnnotatedString(markdown))
                    viewModel.showNotice("Copied chat as Markdown.")
                }
            },
            onDismiss = { exportTarget = null },
        )
    }

    uiState.pendingIncomingShare?.let { incoming ->
        IncomingShareDestinationDialog(
            incoming = incoming,
            currentChatTitle = uiState.activeSessionTitle,
            onStartNewChat = viewModel::acceptIncomingShareInNewChat,
            onAddToCurrentChat = viewModel::acceptIncomingShareInCurrentChat,
            onDismiss = viewModel::dismissIncomingShareDialog,
        )
    }

    if (showAttachmentSheet) {
        AttachmentPickerSheet(
            onPickPhotos = {
                photoPickerLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                )
            },
            onTakePhoto = ::handleTakePhoto,
            onPickFile = {
                openDocumentLauncher.launch(
                    arrayOf("text/*", "application/pdf", "application/json", "application/xml", "*/*"),
                )
            },
            onOpenPromptShortcuts = { showPromptShortcutsSheet = true },
            onDismiss = { showAttachmentSheet = false },
        )
    }

    if (showPromptShortcutsSheet) {
        PromptShortcutsSheet(
            shortcuts = uiState.promptShortcuts,
            onSelectShortcut = { shortcut ->
                updatePromptDraft(DefaultPromptShortcuts.applyShortcutToDraft(promptDraft, shortcut.promptText))
            },
            onSaveShortcut = viewModel::savePromptShortcut,
            onDeleteShortcut = viewModel::deletePromptShortcut,
            onDismiss = { showPromptShortcutsSheet = false },
        )
    }

    if (showThemesSheet) {
        ThemePickerSheet(
            activeThemeId = uiState.activeThemeId,
            useDynamicColor = uiState.useDynamicColor,
            win98ThemeUnlocked = uiState.win98ThemeUnlocked,
            customThemes = uiState.customThemes,
            entitlement = uiState.themePackEntitlement,
            onRefreshEntitlement = viewModel::refreshThemePackEntitlement,
            onPurchaseThemePack = viewModel::launchThemePackPurchase,
            onRestoreThemePack = viewModel::restoreThemePackPurchase,
            onClearEntitlementStatus = viewModel::clearThemePackStatusMessage,
            onSelectTheme = viewModel::selectTheme,
            onToggleDynamicColor = viewModel::setUseDynamicColor,
            onImportThemeJson = viewModel::importThemeJson,
            onSaveCustomTheme = viewModel::saveCustomTheme,
            onDuplicateTheme = viewModel::duplicateThemeAsCustom,
            onDeleteCustomTheme = viewModel::deleteCustomTheme,
            onInsertAiThemePrompt = {
                promptDraft = ThemePackCodec.buildAiThemeBuilderPrompt()
                viewModel.showNotice("Added AI theme prompt to your message box — add your vibe and tap Send!")
            },
            onNotice = viewModel::showNotice,
            onDismiss = { showThemesSheet = false },
        )
    }

    previewImageAttachment?.let { attachment ->
        FullScreenImageDialog(
            attachment = attachment,
            onDismiss = { previewImageAttachment = null },
        )
    }
}

@Composable
fun ChatScreenContent(
    uiState: ChatUiState,
    promptDraft: String,
    snackbarHostState: SnackbarHostState,
    isListeningVoice: Boolean = false,
    speakingMessageId: String? = null,
    handsFreeState: HandsFreeVoiceState = HandsFreeVoiceState(),
    onPromptChange: (String) -> Unit,
    onOpenDrawer: () -> Unit,
    onOpenNodePicker: () -> Unit,
    onOpenTuning: () -> Unit = {},
    onNewChat: () -> Unit,
    onClearDraftFolder: () -> Unit = {},
    onOpenAttachments: () -> Unit = {},
    onOpenPromptShortcuts: () -> Unit = {},
    onSelectShortcut: (PromptShortcut) -> Unit = {},
    onRemovePendingAttachment: (String) -> Unit = {},
    onPreviewImage: (ChatAttachment) -> Unit = {},
    onToggleVoiceInput: () -> Unit = {},
    onStartHandsFreeVoice: () -> Unit = {},
    onHandsFreePrimaryAction: () -> Unit = {},
    onEndHandsFreeVoice: () -> Unit = {},
    onToggleReadAloud: (ChatMessage) -> Unit = {},
    onSend: () -> Unit,
    onQueueFollowUp: () -> Unit = {},
    onCancelQueuedFollowUp: () -> Unit = {},
    onEditQueuedFollowUp: (String) -> Unit = {},
    onStopAndSteer: () -> Unit = {},
    onSteerWithQueuedFollowUp: () -> Unit = {},
    onStop: () -> Unit,
    onRetryMessage: (String) -> Unit,
    onContinueReply: () -> Unit = {},
    onEditMessage: (messageId: String, newContent: String) -> Unit = { _, _ -> },
    onBranchMessage: (String) -> Unit = {},
    onRetroBadgeTap: () -> Unit = {},
    onWakeSelectedNode: () -> Unit = {},
    onCancelWakeSelectedNode: () -> Unit = {},
    onDismissWakeStatus: () -> Unit = {},
    onManageServers: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val themeStyle = LocalLanlineThemeStyle.current
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var autoScrollEnabled by remember { mutableStateOf(true) }
    var editingMessageId by rememberSaveable { mutableStateOf<String?>(null) }
    var editDraft by rememberSaveable { mutableStateOf("") }
    var retryConfirmMessageId by rememberSaveable { mutableStateOf<String?>(null) }

    val isAtBottom by remember {
        derivedStateOf {
            val layoutInfo = listState.layoutInfo
            val total = layoutInfo.totalItemsCount
            if (total == 0) {
                true
            } else {
                val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull()
                if (lastVisible == null || lastVisible.index < total - 1) {
                    false
                } else {
                    val itemBottom = lastVisible.offset + lastVisible.size
                    val viewportBottom = layoutInfo.viewportEndOffset - layoutInfo.afterContentPadding
                    itemBottom <= viewportBottom + 48
                }
            }
        }
    }

    // Pause auto-scroll if the user manually scrolls up; resume when they reach the bottom again.
    LaunchedEffect(listState.isScrollInProgress, isAtBottom) {
        if (listState.isScrollInProgress && !isAtBottom) {
            autoScrollEnabled = false
        } else if (isAtBottom) {
            autoScrollEnabled = true
        }
    }

    // Re-enable auto-scroll when switching sessions or starting a new stream.
    LaunchedEffect(uiState.activeSessionId) {
        autoScrollEnabled = true
        if (uiState.messages.isNotEmpty()) {
            listState.scrollToItem(
                index = uiState.messages.lastIndex,
                scrollOffset = Int.MAX_VALUE / 4,
            )
        }
    }

    // Smoothly track incoming tokens, thoughts, and tool updates when auto-scroll is active.
    val lastMsg = uiState.messages.lastOrNull()
    val lastMessageProgress = (lastMsg?.content?.length ?: 0) +
        (lastMsg?.reasoningContent?.length ?: 0) +
        (lastMsg?.activityLog?.size ?: 0)
    LaunchedEffect(uiState.messages.size, lastMessageProgress, uiState.workingStatusLabel) {
        if (autoScrollEnabled && uiState.messages.isNotEmpty()) {
            listState.scrollToItem(
                index = uiState.messages.lastIndex,
                scrollOffset = Int.MAX_VALUE / 4,
            )
        }
    }

    val latestAssistantId = remember(uiState.messages) {
        uiState.messages.lastOrNull { it.role == MessageRole.ASSISTANT }?.id
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            ChatTopBar(
                selectedNodeName = uiState.selectedNodeName,
                selectedModelName = uiState.selectedModelName,
                selectedNodeHealth = uiState.selectedNodeHealth,
                hasNodes = uiState.nodes.isNotEmpty(),
                hasActiveTuning = uiState.hasActiveTuning,
                backgroundActiveStreamCount = uiState.otherActiveStreamCount,
                canStartNewChat = uiState.activeSessionId != null || uiState.messages.isNotEmpty(),
                onOpenDrawer = onOpenDrawer,
                onOpenPicker = onOpenNodePicker,
                onOpenTuning = onOpenTuning,
                onNewChat = onNewChat,
            )
        },
        bottomBar = {
            Column(modifier = Modifier.fillMaxWidth()) {
                val activeNode = uiState.activeNode
                val activeWakeProgress = uiState.selectedNodeWakeProgress
                if (activeNode != null &&
                    activeNode.canWake &&
                    !uiState.isStreaming &&
                    (uiState.selectedNodeHealth.status == NodeReachability.OFFLINE || activeWakeProgress != null)
                ) {
                    SelectedServerWakeBanner(
                        nodeName = activeNode.name,
                        wakeProgress = activeWakeProgress,
                        onWake = onWakeSelectedNode,
                        onCancel = onCancelWakeSelectedNode,
                        onDismiss = onDismissWakeStatus,
                    )
                }
                if (uiState.contextSummary.isLargeContext && !uiState.isStreaming) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 4.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(onClick = onOpenTuning),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                            val warningText = if (uiState.contextSummary.percentFull != null) {
                                "Context memory ${ReplyStatsFormatter.formatContextSummaryLabel(uiState.contextSummary)} \u00B7 Tap to review"
                            } else {
                                "Large context (${ReplyStatsFormatter.formatContextSummaryLabel(uiState.contextSummary)}) \u00B7 Tap to review"
                            }
                            Text(
                                text = warningText,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                uiState.queuedFollowUp?.let { queued ->
                    QueuedFollowUpBanner(
                        queued = queued,
                        isStreaming = uiState.isStreaming,
                        onSteerNow = {
                            autoScrollEnabled = true
                            onSteerWithQueuedFollowUp()
                        },
                        onEdit = { onEditQueuedFollowUp(queued.text) },
                        onCancel = onCancelQueuedFollowUp,
                    )
                }
                if (uiState.canQueueOrSteer && promptDraft.isNotBlank() && !handsFreeState.isActive) {
                    StreamingSteerActionsBar(
                        onQueueNext = onQueueFollowUp,
                        onStopAndSteer = {
                            autoScrollEnabled = true
                            onStopAndSteer()
                        },
                    )
                }
                if (handsFreeState.isActive) {
                    HandsFreeVoiceBar(
                        state = handsFreeState,
                        workingStatusLabel = uiState.workingStatusLabel,
                        serverName = uiState.selectedNodeName,
                        onPrimaryAction = onHandsFreePrimaryAction,
                        onEndSession = onEndHandsFreeVoice,
                    )
                } else {
                    ChatInputBar(
                        value = promptDraft,
                        onValueChange = onPromptChange,
                        promptShortcuts = uiState.promptShortcuts,
                        showQuickShortcuts = uiState.messages.isEmpty() &&
                            uiState.nodes.isNotEmpty() &&
                            !uiState.selectedModelName.isNullOrBlank(),
                        pendingAttachments = uiState.pendingAttachments,
                        isProcessingAttachments = uiState.isProcessingAttachments,
                        isStreaming = uiState.isStreaming,
                        isListeningVoice = isListeningVoice,
                        canSend = uiState.canSendPrompt(promptDraft),
                        canStartHandsFreeVoice = uiState.canSend &&
                            promptDraft.isBlank() &&
                            uiState.pendingAttachments.isEmpty() &&
                            !isListeningVoice,
                        placeholderText = when {
                            isListeningVoice -> "Listening\u2026"
                            uiState.isStreaming -> "Type to queue or steer\u2026"
                            uiState.nodes.isEmpty() -> "Add a server to start chatting\u2026"
                            uiState.selectedModelName.isNullOrBlank() -> "Pick a model above\u2026"
                            else -> "Message ${uiState.selectedNodeName ?: "LANline"}"
                        },
                        onOpenAttachments = onOpenAttachments,
                        onSelectShortcut = onSelectShortcut,
                        onOpenPromptShortcuts = onOpenPromptShortcuts,
                        onRemovePendingAttachment = onRemovePendingAttachment,
                        onPreviewImage = onPreviewImage,
                        onToggleVoiceInput = onToggleVoiceInput,
                        onStartHandsFreeVoice = onStartHandsFreeVoice,
                        onSend = {
                            autoScrollEnabled = true
                            onSend()
                        },
                        onStop = onStop,
                    )
                }
            }
        },
    ) { innerPadding ->
        val bodyBackdrop = when {
            !themeStyle.isCustomTheme -> MaterialTheme.colorScheme.background
            uiState.messages.isEmpty() -> themeStyle.welcomeBackdrop
            themeStyle.isWin98 -> Win98ButtonFace
            else -> themeStyle.chatCanvas
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(bodyBackdrop)
                .padding(innerPadding),
        ) {
            if (uiState.messages.isEmpty()) {
                ChatEmptyState(
                    hasNodes = uiState.nodes.isNotEmpty(),
                    selectedNodeName = uiState.selectedNodeName,
                    selectedModelName = uiState.selectedModelName,
                    selectedNodeHealth = uiState.selectedNodeHealth,
                    draftFolder = uiState.draftFolder,
                    win98ThemeUnlocked = uiState.win98ThemeUnlocked,
                    onRetroBadgeTap = onRetroBadgeTap,
                    onClearDraftFolder = onClearDraftFolder,
                    onManageServers = onManageServers,
                    onOpenPicker = onOpenNodePicker,
                )
            } else {
                val listFrameModifier = if (themeStyle.isWin98) {
                    Modifier
                        .fillMaxSize()
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                        .background(themeStyle.chatCanvas)
                        .win98Bevel(raised = false)
                } else {
                    Modifier.fillMaxSize()
                }
                Box(modifier = listFrameModifier) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = 12.dp,
                            bottom = 24.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(20.dp),
                    ) {
                        items(uiState.messages, key = { it.id }) { message ->
                            when (message.role) {
                                MessageRole.USER -> UserMessageBubble(
                                    content = message.content,
                                    attachments = message.attachments,
                                    showActions = !uiState.isStreaming,
                                    onPreviewImage = onPreviewImage,
                                    onEditClick = {
                                        editDraft = message.content
                                        editingMessageId = message.id
                                    },
                                    onBranchClick = { onBranchMessage(message.id) },
                                )

                                MessageRole.ASSISTANT,
                                MessageRole.SYSTEM,
                                -> AssistantMessageBlock(
                                    message = message,
                                    workingStatusLabel = if (message.status == MessageStatus.STREAMING) {
                                        uiState.workingStatusLabel
                                    } else {
                                        null
                                    },
                                    isSpeaking = speakingMessageId == message.id,
                                    canRegenerate = !uiState.isStreaming &&
                                        (message.id == latestAssistantId || message.status == MessageStatus.STOPPED),
                                    canBranch = !uiState.isStreaming &&
                                        message.status != MessageStatus.STREAMING &&
                                        message.status != MessageStatus.ERROR,
                                    canContinue = !uiState.isStreaming &&
                                        message.id == latestAssistantId &&
                                        message.status == MessageStatus.COMPLETE &&
                                        message.wasTruncatedByLength &&
                                        uiState.canSend,
                                    onToggleReadAloud = { onToggleReadAloud(message) },
                                    onBranch = { onBranchMessage(message.id) },
                                    onContinue = {
                                        autoScrollEnabled = true
                                        onContinueReply()
                                    },
                                    onRetry = {
                                        val hasLaterMessages = uiState.messages.any {
                                            it.orderIndex > message.orderIndex
                                        }
                                        if (hasLaterMessages) {
                                            retryConfirmMessageId = message.id
                                        } else {
                                            autoScrollEnabled = true
                                            onRetryMessage(message.id)
                                        }
                                    },
                                )
                            }
                        }
                    }

                    // Subtle scroll-to-bottom button when user scrolled up
                    AnimatedVisibility(
                        visible = !isAtBottom,
                        enter = fadeIn(),
                        exit = fadeOut(),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 12.dp),
                    ) {
                        SmallFloatingActionButton(
                            onClick = {
                                autoScrollEnabled = true
                                scope.launch {
                                    if (uiState.messages.isNotEmpty()) {
                                        listState.scrollToItem(
                                            index = uiState.messages.lastIndex,
                                            scrollOffset = Int.MAX_VALUE / 4,
                                        )
                                    }
                                }
                            },
                            shape = if (themeStyle.isWin98) RoundedCornerShape(0.dp) else CircleShape,
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ArrowDownward,
                                contentDescription = "Scroll to bottom",
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    val editingMessage = editingMessageId?.let { targetId ->
        uiState.messages.firstOrNull { it.id == targetId }
    }
    editingMessage?.let { target ->
        val hasLaterMessages = uiState.messages.any { it.orderIndex > target.orderIndex }
        EditUserMessageDialog(
            draft = editDraft,
            hasAttachments = target.attachments.isNotEmpty(),
            hasLaterMessages = hasLaterMessages,
            onDraftChange = { editDraft = it },
            onDismiss = { editingMessageId = null },
            onConfirm = {
                val updated = editDraft
                editingMessageId = null
                autoScrollEnabled = true
                onEditMessage(target.id, updated)
            },
        )
    }

    val retryTarget = retryConfirmMessageId?.let { targetId ->
        uiState.messages.firstOrNull { it.id == targetId }
    }
    retryTarget?.let { target ->
        val laterCount = uiState.messages.count { it.orderIndex > target.orderIndex }
        val laterNoun = if (laterCount == 1) "later message" else "later messages"
        AlertDialog(
            onDismissRequest = { retryConfirmMessageId = null },
            title = { Text("Regenerate from here?") },
            text = {
                Text(
                    "Retrying this older reply will replace it and remove $laterCount $laterNoun in this chat. You can use Branch instead if you want to keep the rest of the conversation.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        retryConfirmMessageId = null
                        autoScrollEnabled = true
                        onRetryMessage(target.id)
                    },
                ) {
                    Text("Regenerate")
                }
            },
            dismissButton = {
                TextButton(onClick = { retryConfirmMessageId = null }) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
private fun EditUserMessageDialog(
    draft: String,
    hasAttachments: Boolean,
    hasLaterMessages: Boolean,
    onDraftChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Message") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = onDraftChange,
                    minLines = 2,
                    maxLines = 6,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (hasLaterMessages) {
                    Text(
                        text = "Saving will replace replies after this message.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                enabled = draft.trim().isNotEmpty() || hasAttachments,
            ) {
                Text("Save & Resend")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}

@Composable
private fun IncomingShareDestinationDialog(
    incoming: PendingIncomingShare,
    currentChatTitle: String?,
    onStartNewChat: () -> Unit,
    onAddToCurrentChat: () -> Unit,
    onDismiss: () -> Unit,
) {
    val summary = remember(incoming) {
        buildList {
            if (incoming.attachments.isNotEmpty()) {
                val count = incoming.attachments.size
                val allImages = incoming.attachments.all { it.isImage }
                val label = when {
                    allImages && count == 1 -> "1 photo"
                    allImages -> "$count photos"
                    count == 1 -> incoming.attachments.first().displayName
                    else -> "$count attachments"
                }
                add(label)
            }
            if (incoming.text.isNotBlank()) {
                val snippet = incoming.text.replace('\n', ' ').trim()
                val clipped = if (snippet.length > 90) snippet.take(90).trimEnd() + "\u2026" else snippet
                add("\"$clipped\"")
            }
        }.joinToString(" \u00B7 ")
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Shared to LANline") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Where would you like to send this?",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (summary.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = summary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onStartNewChat,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Start a new chat")
                    }
                    FilledTonalButton(
                        onClick = onAddToCurrentChat,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        val title = currentChatTitle?.takeIf { it.isNotBlank() }
                        Text(
                            text = if (title != null) "Add to \"$title\"" else "Add to current chat",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}

@Composable
private fun ChatTopBar(
    selectedNodeName: String?,
    selectedModelName: String?,
    selectedNodeHealth: NodeHealth,
    hasNodes: Boolean,
    hasActiveTuning: Boolean,
    backgroundActiveStreamCount: Int = 0,
    canStartNewChat: Boolean,
    onOpenDrawer: () -> Unit,
    onOpenPicker: () -> Unit,
    onOpenTuning: () -> Unit,
    onNewChat: () -> Unit,
) {
    val themeStyle = LocalLanlineThemeStyle.current
    val showStatusDot = hasNodes && selectedNodeName != null
    val pillLabel = when {
        !hasNodes -> "Add a server"
        selectedNodeName != null && !selectedModelName.isNullOrBlank() ->
            "$selectedNodeName \u00B7 $selectedModelName"
        selectedNodeName != null -> "$selectedNodeName \u00B7 Pick model"
        else -> "Choose server"
    }

    if (themeStyle.isWin98) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(themeStyle.topBarBrush())
                .statusBarsPadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Win98SquareIconButton(
                    icon = Icons.Rounded.Menu,
                    contentDescription = "Open chat history",
                    onClick = onOpenDrawer,
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .weight(1f)
                        .clickable(onClick = onOpenPicker)
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_lanline_retro_mark),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    if (showStatusDot) {
                        NodeStatusDot(
                            status = selectedNodeHealth.status,
                            size = 7.dp,
                            highContrastOnTitleBar = true,
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text(
                        text = if (hasNodes) pillLabel else "LANline 98",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = themeStyle.onTopBar,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Spacer(modifier = Modifier.width(2.dp))
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = "Switch server or model",
                        modifier = Modifier.size(16.dp),
                        tint = themeStyle.onTopBar,
                    )
                }

                Win98SquareIconButton(
                    icon = Icons.Rounded.Tune,
                    contentDescription = "Chat instructions and tuning",
                    onClick = onOpenTuning,
                    iconTint = if (hasActiveTuning) MaterialTheme.colorScheme.primary else Color.Black,
                )

                Win98SquareIconButton(
                    icon = Icons.Rounded.EditNote,
                    contentDescription = "Start new chat",
                    onClick = onNewChat,
                    enabled = canStartNewChat,
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .background(Win98ButtonFace),
            )
        }
        return
    }

    if (themeStyle.hasStyledTopBar) {
        val pillShape = themeStyle.shapeFor(22.dp)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(themeStyle.topBarBrush())
                .statusBarsPadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(60.dp)
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onOpenDrawer) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Menu,
                            contentDescription = "Open chat history",
                            tint = themeStyle.onTopBar,
                        )
                        if (backgroundActiveStreamCount > 0) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(themeStyle.accentTrim),
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Surface(
                        shape = pillShape,
                        color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.88f),
                        modifier = Modifier
                            .clip(pillShape)
                            .lanlinePanelChrome(
                                style = themeStyle,
                                fallbackBorderColor = themeStyle.accentTrim.copy(alpha = 0.55f),
                                defaultRadius = 22.dp,
                            )
                            .clickable(onClick = onOpenPicker),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (showStatusDot) {
                                NodeStatusDot(
                                    status = selectedNodeHealth.status,
                                    size = 7.dp,
                                )
                                Spacer(modifier = Modifier.width(7.dp))
                            }
                            Text(
                                text = pillLabel,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                contentDescription = "Switch server or model",
                                modifier = Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                IconButton(
                    onClick = onOpenTuning,
                    modifier = Modifier.size(40.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = "Chat instructions and tuning",
                            tint = if (hasActiveTuning) themeStyle.accentTrim else themeStyle.onTopBar,
                        )
                        if (hasActiveTuning) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(themeStyle.accentTrim),
                            )
                        }
                    }
                }

                IconButton(
                    onClick = onNewChat,
                    enabled = canStartNewChat,
                    modifier = Modifier.size(40.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.EditNote,
                        contentDescription = "Start new chat",
                        tint = if (canStartNewChat) {
                            themeStyle.onTopBar
                        } else {
                            themeStyle.onTopBar.copy(alpha = 0.35f)
                        },
                    )
                }
            }
            HorizontalDivider(
                thickness = 1.dp,
                color = themeStyle.accentTrim.copy(alpha = 0.65f),
            )
        }
        return
    }

    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(60.dp)
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onOpenDrawer) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Menu,
                        contentDescription = "Open chat history",
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                    if (backgroundActiveStreamCount > 0) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary),
                        )
                    }
                }
            }

            // Center unified Node & Model pill
            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier
                        .clip(RoundedCornerShape(22.dp))
                        .clickable(onClick = onOpenPicker),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (showStatusDot) {
                            NodeStatusDot(
                                status = selectedNodeHealth.status,
                                size = 7.dp,
                            )
                            Spacer(modifier = Modifier.width(7.dp))
                        }
                        Text(
                            text = pillLabel,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = "Switch server or model",
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // Custom Instructions & Tuning button (with subtle active dot when configured)
            IconButton(
                onClick = onOpenTuning,
                modifier = Modifier.size(40.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = "Chat instructions and tuning",
                        tint = if (hasActiveTuning) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    )
                    if (hasActiveTuning) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary),
                        )
                    }
                }
            }

            IconButton(
                onClick = onNewChat,
                enabled = canStartNewChat,
                modifier = Modifier.size(40.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.EditNote,
                    contentDescription = "Start new chat",
                    tint = if (canStartNewChat) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f)
                    },
                )
            }
        }
    }
}

@Composable
private fun ChatEmptyState(
    hasNodes: Boolean,
    selectedNodeName: String?,
    selectedModelName: String?,
    selectedNodeHealth: NodeHealth,
    draftFolder: ChatFolder? = null,
    win98ThemeUnlocked: Boolean = false,
    onRetroBadgeTap: () -> Unit = {},
    onClearDraftFolder: () -> Unit = {},
    onManageServers: () -> Unit,
    onOpenPicker: () -> Unit,
) {
    val themeStyle = LocalLanlineThemeStyle.current
    val heroJiggleState = rememberRetroBadgeJiggleState()
    val folderAccent = remember(draftFolder?.colorHex) {
        draftFolder?.colorHex?.let { hex ->
            ThemePackCodec.parseHexColor(hex)?.let { argb -> Color(argb.toInt()) }
        }
    }

    if (themeStyle.isWin98) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Win98ButtonFace)
                    .win98Bevel(raised = true)
                    .padding(3.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(themeStyle.topBarBrush())
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_lanline_retro_mark),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Welcome to LANline 98",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = themeStyle.onTopBar,
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    RetroJiggleBadgeContainer(
                        jiggleState = heroJiggleState,
                        win98Unlocked = win98ThemeUnlocked,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .win98Bevel(raised = false)
                                .clickable {
                                    heroJiggleState.triggerTap()
                                    onRetroBadgeTap()
                                }
                                .padding(2.dp),
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.ic_lanline_retro_mark),
                                contentDescription = "LANline",
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    when {
                        !hasNodes -> {
                            Text(
                                text = "LANline 98",
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                color = Color.Black,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "Connect directly over home Wi-Fi or securely via embedded Tailscale.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color(0xFF222222),
                                textAlign = TextAlign.Center,
                            )
                            Spacer(modifier = Modifier.height(18.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .background(Win98ButtonFace)
                                    .win98Bevel(raised = true)
                                    .clickable(onClick = onManageServers)
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                            ) {
                                Text(
                                    text = "Add Your First Server\u2026",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = Color.Black,
                                )
                            }
                        }
                        selectedModelName.isNullOrBlank() -> {
                            Text(
                                text = "Pick a model to begin",
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                color = Color.Black,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(modifier = Modifier.height(14.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .background(Win98ButtonFace)
                                    .win98Bevel(raised = true)
                                    .clickable(onClick = onOpenPicker)
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                            ) {
                                Text(
                                    text = "Choose Server & Model\u2026",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = Color.Black,
                                )
                            }
                        }
                        else -> {
                            Text(
                                text = "What can I help with?",
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                color = Color.Black,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(modifier = Modifier.height(14.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(Color.White)
                                    .win98Bevel(raised = false)
                                    .clickable(onClick = onOpenPicker)
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                            ) {
                                NodeStatusDot(
                                    status = selectedNodeHealth.status,
                                    size = 8.dp,
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "${selectedNodeName.orEmpty()} \u00B7 $selectedModelName",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color.Black,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                if (selectedNodeHealth.isOffline || selectedNodeHealth.isChecking) {
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = nodeStatusShortLabel(selectedNodeHealth),
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = nodeStatusTextColor(selectedNodeHealth.status),
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }

                    if (draftFolder != null) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .background(Win98ButtonFace)
                                .win98Bevel(raised = true)
                                .padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Folder,
                                contentDescription = null,
                                tint = folderAccent ?: Color(0xFFC4922A),
                                modifier = Modifier.size(15.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "New chat in ${draftFolder.name}",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = Color.Black,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 190.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(22.dp)
                                    .clickable(onClick = onClearDraftFolder),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Clear folder",
                                    tint = Color.Black,
                                    modifier = Modifier.size(13.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
        return
    }

    val badgeShape = themeStyle.shapeFor(18.dp)
    val outerModifier = if (themeStyle.isOrnate || themeStyle.isTerminal) {
        Modifier
            .fillMaxSize()
            .padding(horizontal = 22.dp)
    } else {
        Modifier
            .fillMaxSize()
            .padding(horizontal = 28.dp)
    }

    Box(
        modifier = outerModifier,
        contentAlignment = Alignment.Center,
    ) {
        val innerModifier = if (themeStyle.isOrnate || themeStyle.isTerminal) {
            Modifier
                .fillMaxWidth()
                .clip(themeStyle.shapeFor(16.dp))
                .background(MaterialTheme.colorScheme.surface)
                .lanlinePanelChrome(
                    style = themeStyle,
                    fallbackBorderColor = MaterialTheme.colorScheme.outlineVariant,
                    defaultRadius = 16.dp,
                )
                .padding(horizontal = 22.dp, vertical = 28.dp)
        } else {
            Modifier.fillMaxWidth()
        }

        Column(
            modifier = innerModifier,
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            RetroJiggleBadgeContainer(
                jiggleState = heroJiggleState,
                win98Unlocked = win98ThemeUnlocked,
            ) {
                Surface(
                    shape = badgeShape,
                    shadowElevation = 2.dp,
                    modifier = Modifier
                        .size(64.dp)
                        .clip(badgeShape)
                        .border(
                            width = 1.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                            shape = badgeShape,
                        )
                        .clickable {
                            heroJiggleState.triggerTap()
                            onRetroBadgeTap()
                        },
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_lanline_retro_mark),
                        contentDescription = "LANline",
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            if (!hasNodes) {
                Text(
                    text = "Welcome to LANline",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Connect directly over home Wi-Fi or securely from anywhere via embedded Tailscale \u2014 private, fast, and with zero cloud accounts.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(24.dp))
                Button(
                    onClick = onManageServers,
                    shape = themeStyle.shapeFor(24.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Add Your First Server")
                }
            } else if (selectedModelName.isNullOrBlank()) {
                Text(
                    text = "Pick a model to begin",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Tap below to fetch and choose a model from ${selectedNodeName ?: "your servers"}.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(20.dp))
                FilledTonalButton(
                    onClick = onOpenPicker,
                    shape = themeStyle.shapeFor(24.dp),
                ) {
                    Text("Choose Server & Model")
                }
            } else {
                Text(
                    text = "What can I help with?",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(12.dp))
                val statusPillShape = themeStyle.shapeFor(20.dp)
                Surface(
                    shape = statusPillShape,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier
                        .clip(statusPillShape)
                        .then(
                            if (themeStyle.isOrnate || themeStyle.isTerminal) {
                                Modifier.lanlinePanelChrome(
                                    style = themeStyle,
                                    fallbackBorderColor = MaterialTheme.colorScheme.outlineVariant,
                                    defaultRadius = 20.dp,
                                )
                            } else if (selectedNodeHealth.isOffline) {
                                Modifier.border(
                                    width = 1.dp,
                                    color = MaterialTheme.colorScheme.error.copy(alpha = 0.4f),
                                    shape = statusPillShape,
                                )
                            } else {
                                Modifier
                            },
                        )
                        .clickable(onClick = onOpenPicker),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        NodeStatusDot(
                            status = selectedNodeHealth.status,
                            size = 8.dp,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "${selectedNodeName.orEmpty()} \u00B7 $selectedModelName",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (selectedNodeHealth.isOffline || selectedNodeHealth.isChecking) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = nodeStatusShortLabel(selectedNodeHealth),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = if (selectedNodeHealth.isOffline) FontWeight.SemiBold else FontWeight.Medium,
                                ),
                                color = nodeStatusTextColor(selectedNodeHealth.status),
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            if (draftFolder != null) {
                Spacer(modifier = Modifier.height(10.dp))
                val folderChipShape = themeStyle.shapeFor(16.dp)
                val folderTint = folderAccent ?: MaterialTheme.colorScheme.primary
                Surface(
                    shape = folderChipShape,
                    color = folderTint.copy(alpha = 0.14f),
                    modifier = Modifier
                        .clip(folderChipShape)
                        .border(
                            width = 1.dp,
                            color = folderTint.copy(alpha = 0.35f),
                            shape = folderChipShape,
                        ),
                ) {
                    Row(
                        modifier = Modifier.padding(start = 11.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Folder,
                            contentDescription = null,
                            tint = folderTint,
                            modifier = Modifier.size(15.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "In folder: ${draftFolder.name}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 210.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .clickable(onClick = onClearDraftFolder),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Don't save in folder",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UserMessageBubble(
    content: String,
    attachments: List<ChatAttachment> = emptyList(),
    showActions: Boolean,
    onPreviewImage: (ChatAttachment) -> Unit = {},
    onEditClick: () -> Unit,
    onBranchClick: () -> Unit = {},
) {
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(2_000)
            copied = false
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (attachments.isNotEmpty()) {
            MessageAttachmentsView(
                attachments = attachments,
                onImageClick = onPreviewImage,
            )
        }

        if (content.isNotBlank()) {
            val themeStyle = LocalLanlineThemeStyle.current
            val bubbleShape = if (themeStyle.isCustomTheme) {
                themeStyle.shapeFor(22.dp)
            } else {
                RoundedCornerShape(
                    topStart = 22.dp,
                    topEnd = 22.dp,
                    bottomStart = 22.dp,
                    bottomEnd = 6.dp,
                )
            }
            val bubbleBg = if (themeStyle.isCustomTheme) {
                themeStyle.userBubble
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
            }
            val bubbleFg = if (themeStyle.isCustomTheme) {
                themeStyle.onUserBubble
            } else {
                MaterialTheme.colorScheme.onSurface
            }
            Surface(
                color = bubbleBg,
                shape = bubbleShape,
                modifier = Modifier
                    .widthIn(max = 310.dp)
                    .then(
                        if (themeStyle.isCustomTheme) {
                            Modifier.lanlinePanelChrome(
                                style = themeStyle,
                                fallbackBorderColor = MaterialTheme.colorScheme.outlineVariant,
                                defaultRadius = 22.dp,
                            )
                        } else {
                            Modifier
                        },
                    ),
            ) {
                Text(
                    text = content,
                    style = MaterialTheme.typography.bodyLarge,
                    color = bubbleFg,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp),
                )
            }
        }

        if (showActions) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                if (content.isNotBlank()) {
                    TextButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(content))
                            copied = true
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        modifier = Modifier.heightIn(min = 28.dp),
                    ) {
                        Icon(
                            imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                            contentDescription = if (copied) "Copied" else "Copy message",
                            modifier = Modifier.size(14.dp),
                            tint = if (copied) {
                                MaterialTheme.colorScheme.tertiary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
                            },
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (copied) "Copied" else "Copy",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (copied) {
                                MaterialTheme.colorScheme.tertiary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
                            },
                        )
                    }
                }

                TextButton(
                    onClick = onEditClick,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    modifier = Modifier.heightIn(min = 28.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = "Edit message",
                        modifier = Modifier.size(14.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Edit",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                    )
                }

                TextButton(
                    onClick = onBranchClick,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    modifier = Modifier.heightIn(min = 28.dp),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.CallSplit,
                        contentDescription = "Branch from this message",
                        modifier = Modifier.size(14.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Branch",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AssistantMessageBlock(
    message: ChatMessage,
    workingStatusLabel: String?,
    isSpeaking: Boolean = false,
    canRegenerate: Boolean,
    canBranch: Boolean = false,
    canContinue: Boolean = false,
    onToggleReadAloud: () -> Unit = {},
    onBranch: () -> Unit = {},
    onContinue: () -> Unit = {},
    onRetry: () -> Unit,
    initialThinkingExpanded: Boolean = false,
) {
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(2_000)
            copied = false
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = "Assistant",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (message.hasThinkingOrActivity) {
            ThinkingActivityCard(
                messageId = message.id,
                reasoningContent = message.reasoningContent,
                activityLog = message.activityLog,
                thinkingDurationMs = message.thinkingDurationMs,
                liveStatusLabel = if (message.status == MessageStatus.STREAMING) workingStatusLabel else null,
                initialExpanded = initialThinkingExpanded,
            )
        }

        if (message.content.isNotEmpty()) {
            MarkdownText(
                markdown = message.content,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        if (workingStatusLabel != null && !message.hasThinkingOrActivity) {
            WorkingIndicatorPill(label = workingStatusLabel)
        }

        if (message.status == MessageStatus.STOPPED) {
            Text(
                text = "Generation stopped",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (message.wasTruncatedByLength && message.status == MessageStatus.COMPLETE) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                    Text(
                        text = "Reply reached the length limit.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.weight(1f),
                    )
                    if (canContinue) {
                        Button(
                            onClick = onContinue,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            modifier = Modifier.heightIn(min = 34.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Continue",
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    }
                }
            }
        }

        if (message.status == MessageStatus.ERROR && !message.errorMessage.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.Top) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = message.errorMessage,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    TextButton(
                        onClick = onRetry,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Retry",
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }

        val replyStatsText = remember(
            message.status,
            message.completionTokens,
            message.generationDurationMs,
            message.content.length,
            message.reasoningContent?.length,
        ) {
            ReplyStatsFormatter.formatReplyStats(message)
        }
        if (replyStatsText != null) {
            Text(
                text = replyStatsText,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
            )
        }

        // Subtle post-completion action row (Copy / Listen / Branch / Regenerate)
        val showActionRow = message.status != MessageStatus.STREAMING &&
            (message.content.isNotBlank() || canBranch || (canRegenerate && message.status != MessageStatus.ERROR))
        if (showActionRow) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalArrangement = Arrangement.spacedBy(0.dp),
            ) {
                if (message.content.isNotBlank()) {
                    TextButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(message.content))
                            copied = true
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Icon(
                            imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                            contentDescription = if (copied) "Copied" else "Copy reply",
                            modifier = Modifier.size(15.dp),
                            tint = if (copied) {
                                MaterialTheme.colorScheme.tertiary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = if (copied) "Copied" else "Copy",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (copied) {
                                MaterialTheme.colorScheme.tertiary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }

                    TextButton(
                        onClick = onToggleReadAloud,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Icon(
                            imageVector = if (isSpeaking) Icons.Rounded.StopCircle else Icons.AutoMirrored.Rounded.VolumeUp,
                            contentDescription = if (isSpeaking) "Stop reading aloud" else "Listen to reply",
                            modifier = Modifier.size(15.dp),
                            tint = if (isSpeaking) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = if (isSpeaking) "Stop" else "Listen",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isSpeaking) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                }

                if (canBranch) {
                    TextButton(
                        onClick = onBranch,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.CallSplit,
                            contentDescription = "Branch from this reply",
                            modifier = Modifier.size(15.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "Branch",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                if (canRegenerate && message.status != MessageStatus.ERROR) {
                    val regenerateLabel = if (message.status == MessageStatus.STOPPED) "Retry" else "Regenerate"
                    TextButton(
                        onClick = onRetry,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = regenerateLabel,
                            modifier = Modifier.size(15.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = regenerateLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ThinkingActivityCard(
    messageId: String,
    reasoningContent: String?,
    activityLog: List<String>,
    thinkingDurationMs: Long?,
    liveStatusLabel: String?,
    initialExpanded: Boolean = false,
) {
    var expanded by rememberSaveable(messageId) { mutableStateOf(initialExpanded) }
    val isLive = liveStatusLabel != null

    val headerLabel = remember(reasoningContent, activityLog, thinkingDurationMs, liveStatusLabel) {
        buildThinkingHeaderLabel(
            hasReasoning = !reasoningContent.isNullOrBlank(),
            toolStepCount = activityLog.size,
            durationMs = thinkingDurationMs,
            liveStatusLabel = liveStatusLabel,
        )
    }

    val themeStyle = LocalLanlineThemeStyle.current
    val shape = themeStyle.shapeFor(14.dp)
    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .lanlinePanelChrome(
                style = themeStyle,
                fallbackBorderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
                defaultRadius = 14.dp,
            ),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (isLive) {
                    PulsingDot(color = MaterialTheme.colorScheme.primary)
                } else {
                    Icon(
                        imageVector = if (activityLog.isNotEmpty() && reasoningContent.isNullOrBlank()) {
                            Icons.Rounded.Build
                        } else {
                            Icons.Rounded.Psychology
                        },
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                Text(
                    text = headerLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )

                Spacer(modifier = Modifier.width(6.dp))

                Icon(
                    imageVector = if (expanded) {
                        Icons.Rounded.KeyboardArrowUp
                    } else {
                        Icons.Rounded.KeyboardArrowDown
                    },
                    contentDescription = if (expanded) "Collapse thinking" else "Expand thinking",
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                    )

                    if (activityLog.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            activityLog.forEach { step ->
                                Row(
                                    verticalAlignment = Alignment.Top,
                                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Build,
                                        contentDescription = null,
                                        modifier = Modifier
                                            .padding(top = 2.dp)
                                            .size(13.dp),
                                        tint = MaterialTheme.colorScheme.tertiary,
                                    )
                                    Text(
                                        text = step,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }

                    if (activityLog.isNotEmpty() && !reasoningContent.isNullOrBlank()) {
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                        )
                    }

                    if (!reasoningContent.isNullOrBlank()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Min),
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(2.dp)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(1.dp))
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = reasoningContent.trim(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
    }
}

internal fun buildThinkingHeaderLabel(
    hasReasoning: Boolean,
    toolStepCount: Int,
    durationMs: Long?,
    liveStatusLabel: String?,
): String {
    if (!liveStatusLabel.isNullOrBlank()) {
        return liveStatusLabel
    }
    val durationText = durationMs?.let(::formatThinkingDuration)
    val toolText = if (toolStepCount > 0) {
        "$toolStepCount tool ${if (toolStepCount == 1) "step" else "steps"}"
    } else {
        null
    }

    return when {
        hasReasoning && toolText != null && durationText != null ->
            "Thought for $durationText \u00B7 $toolText"
        hasReasoning && toolText != null ->
            "Thinking \u00B7 $toolText"
        hasReasoning && durationText != null ->
            "Thought for $durationText"
        hasReasoning ->
            "Show thinking"
        toolText != null && durationText != null ->
            "Used $toolText \u00B7 $durationText"
        toolText != null ->
            "Used $toolText"
        else ->
            "Thinking"
    }
}

internal fun formatThinkingDuration(durationMs: Long): String {
    if (durationMs < 1_000L) return "<1s"
    val totalSeconds = (durationMs / 1_000L).coerceAtLeast(1L)
    if (totalSeconds < 60L) return "${totalSeconds}s"
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return if (seconds == 0L) "${minutes}m" else "${minutes}m ${seconds}s"
}

@Composable
private fun PulsingDot(color: androidx.compose.ui.graphics.Color) {
    val transition = rememberInfiniteTransition(label = "thinking_dot_pulse")
    val pulseAlpha by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "thinking_dot_alpha",
    )
    Box(
        modifier = Modifier
            .size(8.dp)
            .alpha(pulseAlpha)
            .clip(CircleShape)
            .background(color),
    )
}

@Composable
private fun WorkingIndicatorPill(label: String) {
    val transition = rememberInfiniteTransition(label = "working_pulse")
    val pulseAlpha by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "pulse_alpha",
    )

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .alpha(pulseAlpha)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.alpha(0.65f + 0.35f * pulseAlpha),
        )
    }
}

@Composable
private fun ChatInputBar(
    value: String,
    onValueChange: (String) -> Unit,
    promptShortcuts: List<PromptShortcut> = emptyList(),
    showQuickShortcuts: Boolean = false,
    pendingAttachments: List<ChatAttachment> = emptyList(),
    isProcessingAttachments: Boolean = false,
    isStreaming: Boolean,
    isListeningVoice: Boolean = false,
    canSend: Boolean,
    canStartHandsFreeVoice: Boolean = false,
    placeholderText: String,
    onOpenAttachments: () -> Unit = {},
    onSelectShortcut: (PromptShortcut) -> Unit = {},
    onOpenPromptShortcuts: () -> Unit = {},
    onRemovePendingAttachment: (String) -> Unit = {},
    onPreviewImage: (ChatAttachment) -> Unit = {},
    onToggleVoiceInput: () -> Unit = {},
    onStartHandsFreeVoice: () -> Unit = {},
    onSend: () -> Unit,
    onStop: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            AnimatedVisibility(visible = isListeningVoice) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PulsingDot(color = MaterialTheme.colorScheme.error)
                    Text(
                        text = "Listening\u2026 speak naturally, or tap Stop when finished.",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (showQuickShortcuts && !isStreaming && !isListeningVoice) {
                PromptShortcutsQuickStrip(
                    shortcuts = promptShortcuts,
                    onSelectShortcut = onSelectShortcut,
                    onManageShortcuts = onOpenPromptShortcuts,
                )
            }

            if (pendingAttachments.isNotEmpty() || isProcessingAttachments) {
                PendingAttachmentsStrip(
                    attachments = pendingAttachments,
                    isProcessing = isProcessingAttachments,
                    onRemove = onRemovePendingAttachment,
                    onImageClick = onPreviewImage,
                )
            }

            val themeStyle = LocalLanlineThemeStyle.current
            if (themeStyle.isWin98) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Win98ButtonFace)
                        .win98Bevel(raised = true)
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Win98SquareIconButton(
                        icon = Icons.Rounded.Add,
                        contentDescription = "Attach photo or file",
                        onClick = onOpenAttachments,
                        enabled = !isStreaming,
                        size = 36.dp,
                    )

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .background(Color.White)
                            .win98Bevel(raised = false)
                            .padding(horizontal = 10.dp, vertical = 9.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (value.isEmpty()) {
                            Text(
                                text = placeholderText,
                                style = MaterialTheme.typography.bodyLarge,
                                color = Color(0xFF666666),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        BasicTextField(
                            value = value,
                            onValueChange = onValueChange,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(color = Color.Black),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Sentences,
                            ),
                            maxLines = 5,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    if (isStreaming) {
                        Win98SquareIconButton(
                            icon = Icons.Rounded.Stop,
                            contentDescription = "Stop generation",
                            onClick = onStop,
                            size = 36.dp,
                            iconTint = MaterialTheme.colorScheme.error,
                        )
                    } else {
                        Win98SquareIconButton(
                            icon = if (isListeningVoice) Icons.Rounded.Stop else Icons.Rounded.Mic,
                            contentDescription = if (isListeningVoice) "Stop voice input" else "Voice input",
                            onClick = onToggleVoiceInput,
                            size = 36.dp,
                            iconTint = if (isListeningVoice) MaterialTheme.colorScheme.error else Color.Black,
                        )
                        if (canStartHandsFreeVoice) {
                            Win98SquareIconButton(
                                icon = Icons.Rounded.GraphicEq,
                                contentDescription = "Start hands-free voice conversation",
                                onClick = onStartHandsFreeVoice,
                                size = 36.dp,
                                iconTint = MaterialTheme.colorScheme.primary,
                            )
                        } else {
                            Win98SquareIconButton(
                                icon = Icons.Rounded.ArrowUpward,
                                contentDescription = "Send message",
                                onClick = onSend,
                                enabled = canSend,
                                size = 36.dp,
                                iconTint = if (canSend) MaterialTheme.colorScheme.primary else Color.DarkGray,
                            )
                        }
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    val pillShape = themeStyle.shapeFor(28.dp)
                    val borderColor = if (isListeningVoice) {
                        MaterialTheme.colorScheme.error.copy(alpha = 0.7f)
                    } else {
                        MaterialTheme.colorScheme.outlineVariant
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(pillShape)
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                            .lanlinePanelChrome(
                                style = themeStyle,
                                fallbackBorderColor = borderColor,
                                defaultRadius = 28.dp,
                            )
                            .padding(start = 6.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        IconButton(
                            onClick = onOpenAttachments,
                            enabled = !isStreaming,
                            modifier = Modifier.size(40.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = "Attach photo or file",
                                tint = if (isStreaming) {
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .padding(start = 4.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            if (value.isEmpty()) {
                                Text(
                                    text = placeholderText,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            BasicTextField(
                                value = value,
                                onValueChange = onValueChange,
                                textStyle = MaterialTheme.typography.bodyLarge.copy(
                                    color = MaterialTheme.colorScheme.onSurface,
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                keyboardOptions = KeyboardOptions(
                                    capitalization = KeyboardCapitalization.Sentences,
                                ),
                                maxLines = 5,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }

                        if (isStreaming) {
                            FilledIconButton(
                                onClick = onStop,
                                shape = if (themeStyle.isCustomTheme) themeStyle.shapeFor(20.dp) else CircleShape,
                                colors = IconButtonDefaults.filledIconButtonColors(
                                    containerColor = MaterialTheme.colorScheme.onSurface,
                                    contentColor = MaterialTheme.colorScheme.surface,
                                ),
                                modifier = Modifier.size(40.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Stop,
                                    contentDescription = "Stop generation",
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        } else {
                            if (isListeningVoice) {
                                FilledIconButton(
                                    onClick = onToggleVoiceInput,
                                    shape = if (themeStyle.isCustomTheme) themeStyle.shapeFor(20.dp) else CircleShape,
                                    colors = IconButtonDefaults.filledIconButtonColors(
                                        containerColor = MaterialTheme.colorScheme.errorContainer,
                                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                                    ),
                                    modifier = Modifier.size(40.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Stop,
                                        contentDescription = "Stop voice input",
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            } else {
                                IconButton(
                                    onClick = onToggleVoiceInput,
                                    modifier = Modifier.size(40.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Mic,
                                        contentDescription = "Voice input",
                                        modifier = Modifier.size(20.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.width(4.dp))

                            if (canStartHandsFreeVoice) {
                                FilledIconButton(
                                    onClick = onStartHandsFreeVoice,
                                    shape = if (themeStyle.isCustomTheme) themeStyle.shapeFor(20.dp) else CircleShape,
                                    colors = IconButtonDefaults.filledIconButtonColors(
                                        containerColor = MaterialTheme.colorScheme.primary,
                                        contentColor = MaterialTheme.colorScheme.onPrimary,
                                    ),
                                    modifier = Modifier.size(40.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.GraphicEq,
                                        contentDescription = "Start hands-free voice conversation",
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            } else {
                                FilledIconButton(
                                    onClick = onSend,
                                    enabled = canSend,
                                    shape = if (themeStyle.isCustomTheme) themeStyle.shapeFor(20.dp) else CircleShape,
                                    colors = IconButtonDefaults.filledIconButtonColors(
                                        containerColor = MaterialTheme.colorScheme.primary,
                                        contentColor = MaterialTheme.colorScheme.onPrimary,
                                        disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                        disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                                    ),
                                    modifier = Modifier.size(40.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ArrowUpward,
                                        contentDescription = "Send message",
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private val previewNodes = listOf(
    ServerNode(
        id = "n1",
        name = "5090 Desktop",
        baseUrl = "http://192.168.1.50:1234/v1",
        cachedModels = listOf("qwen2.5-32b-instruct", "deepseek-r1-32b"),
    ),
    ServerNode(
        id = "n2",
        name = "Mac Mini Hermes",
        baseUrl = "http://192.168.1.60:8642/v1",
        cachedModels = listOf("hermes-agent"),
        hasApiKey = true,
    ),
)

@Preview(name = "Chat - No Servers (Dark)", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
fun ChatScreenEmptyWelcomePreview() {
    LanlineTheme(darkTheme = true) {
        ChatScreenContent(
            uiState = ChatUiState(),
            promptDraft = "",
            snackbarHostState = remember { SnackbarHostState() },
            onPromptChange = {},
            onOpenDrawer = {},
            onOpenNodePicker = {},
            onNewChat = {},
            onSend = {},
            onStop = {},
            onRetryMessage = {},
            onManageServers = {},
        )
    }
}

@Preview(name = "Chat - Ready (Light)", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
fun ChatScreenReadyLightPreview() {
    LanlineTheme(darkTheme = false) {
        ChatScreenContent(
            uiState = ChatUiState(
                nodes = previewNodes,
                nodeHealthByNodeId = mapOf(
                    "n1" to NodeHealth(status = NodeReachability.ONLINE, checkedAtMs = 1L, latencyMs = 10L),
                ),
                promptShortcuts = DefaultPromptShortcuts.starterTemplates,
                selectedNodeId = "n1",
                selectedNodeName = "5090 Desktop",
                selectedModelName = "qwen2.5-32b-instruct",
            ),
            promptDraft = "",
            snackbarHostState = remember { SnackbarHostState() },
            onPromptChange = {},
            onOpenDrawer = {},
            onOpenNodePicker = {},
            onNewChat = {},
            onSend = {},
            onStop = {},
            onRetryMessage = {},
            onManageServers = {},
        )
    }
}

@Preview(name = "Chat - Active Conversation (Dark)", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
fun ChatScreenConversationPreview() {
    val sampleMessages = listOf(
        ChatMessage(
            id = "m1",
            sessionId = "s1",
            role = MessageRole.USER,
            content = "Give me a quick Python one-liner to serve the current folder over LAN.",
            orderIndex = 0,
        ),
        ChatMessage(
            id = "m2",
            sessionId = "s1",
            role = MessageRole.ASSISTANT,
            content = """
                You can start Python's built-in HTTP server bound to all local interfaces (`0.0.0.0`):

                ```bash
                python3 -m http.server 8000 --bind 0.0.0.0
                ```

                - Open `http://<your-pc-ip>:8000` on your phone over the same Wi-Fi.
                - Press **Ctrl+C** when you're finished to stop sharing.
            """.trimIndent(),
            reasoningContent = "The user wants a simple Python LAN file server one-liner. Mention --bind 0.0.0.0 so other devices on Wi-Fi can reach it.",
            thinkingDurationMs = 4_200L,
            orderIndex = 1,
        ),
    )
    LanlineTheme(darkTheme = true) {
        ChatScreenContent(
            uiState = ChatUiState(
                nodes = previewNodes,
                activeSessionId = "s1",
                messages = sampleMessages,
                selectedNodeId = "n1",
                selectedNodeName = "5090 Desktop",
                selectedModelName = "deepseek-r1-32b",
            ),
            promptDraft = "",
            snackbarHostState = remember { SnackbarHostState() },
            onPromptChange = {},
            onOpenDrawer = {},
            onOpenNodePicker = {},
            onNewChat = {},
            onSend = {},
            onStop = {},
            onRetryMessage = {},
            onManageServers = {},
        )
    }
}

@Preview(name = "Chat - Thinking & Tool Activity (Dark)", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
fun ChatScreenThinkingPreview() {
    val sampleMessage = ChatMessage(
        id = "m2",
        sessionId = "s2",
        role = MessageRole.ASSISTANT,
        content = "Your largest folders on Mac Mini are **~/Movies (42 GB)** and **~/Models (28 GB)**.",
        reasoningContent = "First check top-level folder sizes with du, then sort descending so the user gets a quick summary.",
        activityLog = listOf(
            "terminal \u2014 Running du -sh ~/* | sort -hr",
            "terminal \u00B7 completed",
        ),
        thinkingDurationMs = 6_400L,
        status = MessageStatus.COMPLETE,
        orderIndex = 1,
    )
    LanlineTheme(darkTheme = true) {
        Surface(color = MaterialTheme.colorScheme.background) {
            Column(modifier = Modifier.padding(16.dp)) {
                AssistantMessageBlock(
                    message = sampleMessage,
                    workingStatusLabel = null,
                    canRegenerate = true,
                    onRetry = {},
                    initialThinkingExpanded = true,
                )
            }
        }
    }
}

@Preview(name = "Chat - Reply Stats & Length Limit (Dark)", showBackground = true, widthDp = 390)
@Composable
fun ChatScreenStatsAndContinuePreview() {
    val sampleMessage = ChatMessage(
        id = "m-stats",
        sessionId = "s-stats",
        role = MessageRole.ASSISTANT,
        content = "Here is step 1 through step 4 of the migration checklist. Let me walk through the final verification step next—",
        finishReason = "length",
        promptTokens = 1_420,
        completionTokens = 512,
        generationDurationMs = 11_400L,
        status = MessageStatus.COMPLETE,
        orderIndex = 1,
    )
    LanlineTheme(darkTheme = true) {
        Surface(color = MaterialTheme.colorScheme.background) {
            Column(modifier = Modifier.padding(16.dp)) {
                AssistantMessageBlock(
                    message = sampleMessage,
                    workingStatusLabel = null,
                    canRegenerate = true,
                    canBranch = true,
                    canContinue = true,
                    onContinue = {},
                    onRetry = {},
                )
            }
        }
    }
}

@Preview(name = "Chat - Streaming Working (Dark)", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
fun ChatScreenStreamingWorkingPreview() {
    val sampleMessages = listOf(
        ChatMessage(
            id = "m1",
            sessionId = "s2",
            role = MessageRole.USER,
            content = "Check my Mac Mini disk usage and summarize the largest folders.",
            orderIndex = 0,
        ),
        ChatMessage(
            id = "m2",
            sessionId = "s2",
            role = MessageRole.ASSISTANT,
            content = "",
            activityLog = listOf("terminal \u2014 Checking disk usage"),
            status = MessageStatus.STREAMING,
            orderIndex = 1,
        ),
    )
    LanlineTheme(darkTheme = true) {
        ChatScreenContent(
            uiState = ChatUiState(
                nodes = previewNodes,
                activeSessionId = "s2",
                messages = sampleMessages,
                selectedNodeId = "n2",
                selectedNodeName = "Mac Mini Hermes",
                selectedModelName = "hermes-agent",
                isStreaming = true,
                workingStatusLabel = "Using terminal\u2026",
            ),
            promptDraft = "",
            snackbarHostState = remember { SnackbarHostState() },
            onPromptChange = {},
            onOpenDrawer = {},
            onOpenNodePicker = {},
            onNewChat = {},
            onSend = {},
            onStop = {},
            onRetryMessage = {},
            onManageServers = {},
        )
    }
}

@Preview(name = "Chat - Attachments, Tuning & Voice (Dark)", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
fun ChatScreenAttachmentsAndVoicePreview() {
    val sampleAttachments = listOf(
        ChatAttachment(
            id = "a1",
            type = AttachmentType.IMAGE,
            displayName = "router_label.jpg",
            mimeType = "image/jpeg",
            localPath = "",
            byteSize = 184_000L,
        ),
        ChatAttachment(
            id = "a2",
            type = AttachmentType.TEXT_FILE,
            displayName = "docker-compose.yml",
            mimeType = "text/yaml",
            localPath = "",
            byteSize = 4_200L,
        ),
    )
    val sampleMessages = listOf(
        ChatMessage(
            id = "m1",
            sessionId = "s3",
            role = MessageRole.USER,
            content = "Summarize the key steps in this manual.",
            attachments = listOf(
                ChatAttachment(
                    id = "a0",
                    type = AttachmentType.TEXT_FILE,
                    displayName = "nas_setup.pdf",
                    mimeType = "application/pdf",
                    localPath = "",
                    byteSize = 312_000L,
                    pageCount = 4,
                ),
            ),
            orderIndex = 0,
        ),
        ChatMessage(
            id = "m2",
            sessionId = "s3",
            role = MessageRole.ASSISTANT,
            content = "Here are the three quick setup steps from **nas_setup.pdf**: connect Ethernet, power on, and open the admin panel.",
            orderIndex = 1,
        ),
    )
    LanlineTheme(darkTheme = true) {
        ChatScreenContent(
            uiState = ChatUiState(
                nodes = previewNodes,
                activeSessionId = "s3",
                messages = sampleMessages,
                pendingAttachments = sampleAttachments,
                resolvedGenerationSettings = ResolvedGenerationSettings(
                    systemPrompt = "Be concise.",
                    temperature = 0.4,
                ),
                selectedNodeId = "n1",
                selectedNodeName = "5090 Desktop",
                selectedModelName = "qwen2.5-vl-32b",
            ),
            promptDraft = "Check if the port forwarding matches",
            snackbarHostState = remember { SnackbarHostState() },
            isListeningVoice = true,
            speakingMessageId = "m2",
            onPromptChange = {},
            onOpenDrawer = {},
            onOpenNodePicker = {},
            onNewChat = {},
            onSend = {},
            onStop = {},
            onRetryMessage = {},
            onManageServers = {},
        )
    }
}

@Preview(name = "Chat - Castle Keep (D&D Theme)", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
fun ChatScreenCastleKeepPreview() {
    val sampleMessages = listOf(
        ChatMessage(
            id = "c1",
            sessionId = "s_dnd",
            role = MessageRole.USER,
            content = "Describe the hidden tavern beneath Ravenhold Keep and give me 3 NPC hooks.",
            orderIndex = 0,
        ),
        ChatMessage(
            id = "c2",
            sessionId = "s_dnd",
            role = MessageRole.ASSISTANT,
            content = """
                Beneath the moss-slick cobbles of Ravenhold lies **The Gutter & Chalice**, lit by tallow sconces and whispered bargains.

                ```text
                DC 14 Investigation -> Loose hearthstone behind the ale cask
                ```

                - **Bramwell the Cooper** trades rumors of a silver key lost in the flooded crypts.
                - **Lady Vespera** seeks an escort past the watchtowers before moonrise.
            """.trimIndent(),
            reasoningContent = "Build an atmospheric candlelit tavern suitable for a level 3-5 D&D party.",
            thinkingDurationMs = 3_100L,
            orderIndex = 1,
        ),
    )
    LanlineTheme(themePack = BuiltInThemes.CastleKeep) {
        ChatScreenContent(
            uiState = ChatUiState(
                nodes = previewNodes,
                activeSessionId = "s_dnd",
                messages = sampleMessages,
                selectedNodeId = "n1",
                selectedNodeName = "5090 Desktop",
                selectedModelName = "qwen2.5-32b-instruct",
            ),
            promptDraft = "",
            snackbarHostState = remember { SnackbarHostState() },
            onPromptChange = {},
            onOpenDrawer = {},
            onOpenNodePicker = {},
            onNewChat = {},
            onSend = {},
            onStop = {},
            onRetryMessage = {},
            onManageServers = {},
        )
    }
}

@Preview(name = "Chat - LANline 98 Welcome", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
fun ChatScreenWin98WelcomePreview() {
    LanlineTheme(themePack = BuiltInThemes.Lanline98) {
        ChatScreenContent(
            uiState = ChatUiState(
                nodes = previewNodes,
                nodeHealthByNodeId = mapOf(
                    "n1" to NodeHealth(status = NodeReachability.ONLINE, checkedAtMs = 1L, latencyMs = 12L),
                ),
                promptShortcuts = DefaultPromptShortcuts.starterTemplates,
                selectedNodeId = "n1",
                selectedNodeName = "5090 Desktop",
                selectedModelName = "qwen2.5-32b-instruct",
            ),
            promptDraft = "",
            snackbarHostState = remember { SnackbarHostState() },
            onPromptChange = {},
            onOpenDrawer = {},
            onOpenNodePicker = {},
            onNewChat = {},
            onSend = {},
            onStop = {},
            onRetryMessage = {},
            onManageServers = {},
        )
    }
}

@Preview(name = "Chat Welcome - Node Offline (Dark)", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
fun ChatScreenWelcomeOfflinePreview() {
    LanlineTheme(darkTheme = true) {
        ChatScreenContent(
            uiState = ChatUiState(
                nodes = previewNodes,
                nodeHealthByNodeId = mapOf(
                    "n1" to NodeHealth(
                        status = NodeReachability.OFFLINE,
                        checkedAtMs = 1L,
                        detail = "Offline",
                    ),
                ),
                promptShortcuts = DefaultPromptShortcuts.starterTemplates,
                selectedNodeId = "n1",
                selectedNodeName = "5090 Desktop",
                selectedModelName = "unsloth/qwen3.8-27b",
            ),
            promptDraft = "",
            snackbarHostState = remember { SnackbarHostState() },
            onPromptChange = {},
            onOpenDrawer = {},
            onOpenNodePicker = {},
            onNewChat = {},
            onSend = {},
            onStop = {},
            onRetryMessage = {},
            onManageServers = {},
        )
    }
}

@Preview(name = "Chat Welcome - Node Checking (Dark)", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
fun ChatScreenWelcomeCheckingPreview() {
    LanlineTheme(darkTheme = true) {
        ChatScreenContent(
            uiState = ChatUiState(
                nodes = previewNodes,
                nodeHealthByNodeId = mapOf(
                    "n1" to NodeHealth(status = NodeReachability.CHECKING),
                ),
                promptShortcuts = DefaultPromptShortcuts.starterTemplates,
                selectedNodeId = "n1",
                selectedNodeName = "5090 Desktop",
                selectedModelName = "unsloth/qwen3.8-27b",
            ),
            promptDraft = "",
            snackbarHostState = remember { SnackbarHostState() },
            onPromptChange = {},
            onOpenDrawer = {},
            onOpenNodePicker = {},
            onNewChat = {},
            onSend = {},
            onStop = {},
            onRetryMessage = {},
            onManageServers = {},
        )
    }
}

@Preview(name = "Chat - LANline 98 Conversation", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
fun ChatScreenWin98ConversationPreview() {
    val sampleMessages = listOf(
        ChatMessage(
            id = "w1",
            sessionId = "s_98",
            role = MessageRole.USER,
            content = "Give me a quick Python one-liner to serve the current folder over LAN.",
            orderIndex = 0,
        ),
        ChatMessage(
            id = "w2",
            sessionId = "s_98",
            role = MessageRole.ASSISTANT,
            content = """
                Run Python's built-in HTTP server bound to all local interfaces:

                ```bash
                python3 -m http.server 8000 --bind 0.0.0.0
                ```

                - Open `http://<your-pc-ip>:8000` on your phone over Wi-Fi.
            """.trimIndent(),
            reasoningContent = "Share a concise Python LAN server command with --bind 0.0.0.0.",
            thinkingDurationMs = 2_400L,
            orderIndex = 1,
        ),
    )
    LanlineTheme(themePack = BuiltInThemes.Lanline98) {
        ChatScreenContent(
            uiState = ChatUiState(
                nodes = previewNodes,
                activeSessionId = "s_98",
                messages = sampleMessages,
                selectedNodeId = "n1",
                selectedNodeName = "5090 Desktop",
                selectedModelName = "deepseek-r1-32b",
            ),
            promptDraft = "",
            snackbarHostState = remember { SnackbarHostState() },
            onPromptChange = {},
            onOpenDrawer = {},
            onOpenNodePicker = {},
            onNewChat = {},
            onSend = {},
            onStop = {},
            onRetryMessage = {},
            onManageServers = {},
        )
    }
}

@Preview(name = "Chat - Hands-Free Voice Active (Dark)", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
fun ChatScreenHandsFreeVoicePreview() {
    val sampleMessages = listOf(
        ChatMessage(
            id = "hf1",
            sessionId = "s_hf",
            role = MessageRole.USER,
            content = "How long should I roast broccoli at 425 degrees so the edges get crispy?",
            orderIndex = 0,
        ),
        ChatMessage(
            id = "hf2",
            sessionId = "s_hf",
            role = MessageRole.ASSISTANT,
            content = "Roast dry florets tossed with olive oil and salt at **425\u00B0F** for **18 to 22 minutes**, flipping halfway through.",
            orderIndex = 1,
        ),
    )
    LanlineTheme(darkTheme = true) {
        ChatScreenContent(
            uiState = ChatUiState(
                nodes = previewNodes,
                nodeHealthByNodeId = mapOf(
                    "n1" to NodeHealth(status = NodeReachability.ONLINE, checkedAtMs = 1L, latencyMs = 12L),
                ),
                activeSessionId = "s_hf",
                messages = sampleMessages,
                selectedNodeId = "n1",
                selectedNodeName = "5090 Desktop",
                selectedModelName = "qwen2.5-32b-instruct",
            ),
            promptDraft = "",
            snackbarHostState = remember { SnackbarHostState() },
            handsFreeState = HandsFreeVoiceState(
                phase = HandsFreePhase.SPEAKING,
                speakingMessageId = "hf2",
            ),
            speakingMessageId = "hf2",
            onPromptChange = {},
            onOpenDrawer = {},
            onOpenNodePicker = {},
            onNewChat = {},
            onSend = {},
            onStop = {},
            onRetryMessage = {},
            onManageServers = {},
        )
    }
}

@Composable
private fun SelectedServerWakeBanner(
    nodeName: String,
    wakeProgress: NodeWakeProgress?,
    onWake: () -> Unit,
    onCancel: () -> Unit,
    onDismiss: () -> Unit,
) {
    val bgColor = when (wakeProgress?.phase) {
        WakePhase.AWAKE -> MaterialTheme.colorScheme.tertiaryContainer
        WakePhase.FAILED -> MaterialTheme.colorScheme.errorContainer
        WakePhase.SENDING,
        WakePhase.WAITING,
        -> MaterialTheme.colorScheme.primaryContainer
        null -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val fgColor = when (wakeProgress?.phase) {
        WakePhase.AWAKE -> MaterialTheme.colorScheme.onTertiaryContainer
        WakePhase.FAILED -> MaterialTheme.colorScheme.onErrorContainer
        WakePhase.SENDING,
        WakePhase.WAITING,
        -> MaterialTheme.colorScheme.onPrimaryContainer
        null -> MaterialTheme.colorScheme.onSurface
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = bgColor,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 4.dp),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.PowerSettingsNew,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = if (wakeProgress == null) MaterialTheme.colorScheme.primary else fgColor,
                )
                Text(
                    text = wakeProgress?.detail ?: "$nodeName appears offline",
                    style = MaterialTheme.typography.bodySmall,
                    color = fgColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                when (wakeProgress?.phase) {
                    null -> {
                        Button(
                            onClick = onWake,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        ) {
                            Text("Wake", style = MaterialTheme.typography.labelMedium)
                        }
                    }

                    WakePhase.SENDING,
                    WakePhase.WAITING,
                    -> {
                        TextButton(onClick = onCancel) {
                            Text("Cancel", color = fgColor)
                        }
                    }

                    WakePhase.FAILED -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            TextButton(onClick = onWake) {
                                Text("Retry", color = fgColor)
                            }
                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier.size(32.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Dismiss wake error",
                                    tint = fgColor,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }

                    WakePhase.AWAKE -> {
                        TextButton(onClick = onDismiss) {
                            Text("OK", color = fgColor)
                        }
                    }
                }
            }
            if (wakeProgress?.isInProgress == true) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

@Preview(name = "Chat - Offline Server Wake Banner (Dark)", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
fun ChatScreenOfflineWakePreview() {
    val wakeNodes = listOf(
        ServerNode(
            id = "n1",
            name = "5090 Desktop",
            baseUrl = "http://100.64.1.20:1234/v1",
            localWifiUrl = "http://192.168.1.50:1234/v1",
            wakeMacAddress = "AA:BB:CC:DD:EE:FF",
            cachedModels = listOf("qwen2.5-32b-instruct"),
        ),
    )
    LanlineTheme(darkTheme = true) {
        ChatScreenContent(
            uiState = ChatUiState(
                nodes = wakeNodes,
                nodeHealthByNodeId = mapOf(
                    "n1" to NodeHealth(status = NodeReachability.OFFLINE, checkedAtMs = 1L, detail = "Offline"),
                ),
                selectedNodeId = "n1",
                selectedNodeName = "5090 Desktop",
                selectedModelName = "qwen2.5-32b-instruct",
            ),
            promptDraft = "",
            snackbarHostState = remember { SnackbarHostState() },
            onPromptChange = {},
            onOpenDrawer = {},
            onOpenNodePicker = {},
            onNewChat = {},
            onSend = {},
            onStop = {},
            onRetryMessage = {},
            onManageServers = {},
        )
    }
}

@Composable
private fun QueuedFollowUpBanner(
    queued: QueuedFollowUp,
    isStreaming: Boolean,
    onSteerNow: () -> Unit,
    onEdit: () -> Unit,
    onCancel: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 4.dp),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ScheduleSend,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                )
                Text(
                    text = if (isStreaming) {
                        "Queued next: \"${queued.text}\""
                    } else {
                        "Ready to send: \"${queued.text}\""
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = onCancel,
                    modifier = Modifier.size(28.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Discard queued message",
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = onEdit,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text("Edit", style = MaterialTheme.typography.labelMedium)
                }
                Button(
                    onClick = onSteerNow,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FastForward,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = if (isStreaming) "Steer Now" else "Send Now",
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
        }
    }
}

@Composable
private fun StreamingSteerActionsBar(
    onQueueNext: () -> Unit,
    onStopAndSteer: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilledTonalButton(
            onClick = onQueueNext,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ScheduleSend,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text("Queue next", style = MaterialTheme.typography.labelMedium)
        }
        Button(
            onClick = onStopAndSteer,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.FastForward,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text("Stop & Steer", style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Preview(name = "Chat - Streaming Queue & Steer (Dark)", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
fun ChatScreenStreamingSteerPreview() {
    val sampleMessages = listOf(
        ChatMessage(
            id = "m1",
            sessionId = "s_steer",
            role = MessageRole.USER,
            content = "Draft a docker-compose file for Ollama and Open WebUI.",
            orderIndex = 0,
        ),
        ChatMessage(
            id = "m2",
            sessionId = "s_steer",
            role = MessageRole.ASSISTANT,
            content = "Sure! Here is a clean `docker-compose.yml` setup starting with the Ollama service...",
            activityLog = listOf("Checking existing compose template"),
            status = MessageStatus.STREAMING,
            orderIndex = 1,
        ),
    )
    LanlineTheme(darkTheme = true) {
        ChatScreenContent(
            uiState = ChatUiState(
                nodes = previewNodes,
                nodeHealthByNodeId = mapOf(
                    "n2" to NodeHealth(status = NodeReachability.ONLINE, checkedAtMs = 1L, latencyMs = 22L),
                ),
                activeSessionId = "s_steer",
                messages = sampleMessages,
                selectedNodeId = "n2",
                selectedNodeName = "Mac Mini Hermes",
                selectedModelName = "hermes-agent",
                isStreaming = true,
                activeStreamsBySessionId = mapOf(
                    "s_steer" to ActiveStreamOverlay(
                        sessionId = "s_steer",
                        sessionTitle = "Docker Compose Setup",
                        nodeName = "Mac Mini Hermes",
                        messageId = "m2",
                        content = sampleMessages[1].content,
                        reasoningContent = "",
                        activityLog = sampleMessages[1].activityLog,
                        thinkingDurationMs = null,
                        workingLabel = "Using terminal\u2026",
                    ),
                    "s_other" to ActiveStreamOverlay(
                        sessionId = "s_other",
                        sessionTitle = "Summarize NAS logs",
                        nodeName = "5090 Desktop",
                        messageId = "m9",
                        content = "",
                        reasoningContent = "",
                        activityLog = emptyList(),
                        thinkingDurationMs = null,
                        workingLabel = "Thinking\u2026",
                    ),
                ),
                queuedFollowUp = QueuedFollowUp(
                    sessionId = "s_steer",
                    text = "Also expose port 11434 only on Tailscale, not 0.0.0.0",
                ),
                workingStatusLabel = "Using terminal\u2026",
            ),
            promptDraft = "Actually use Podman quadlets instead of Docker Compose",
            snackbarHostState = remember { SnackbarHostState() },
            onPromptChange = {},
            onOpenDrawer = {},
            onOpenNodePicker = {},
            onNewChat = {},
            onSend = {},
            onStop = {},
            onRetryMessage = {},
            onManageServers = {},
        )
    }
}
