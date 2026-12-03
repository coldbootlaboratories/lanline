package com.lanline.app.ui.chat

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.lanline.app.domain.util.SpeechTextSanitizer
import java.util.Locale

@Stable
class ReadAloudController(
    context: Context,
    private val onUnavailable: (String) -> Unit,
    private val onSpeechFinished: (String) -> Unit = {},
    private val onSpeechError: (String) -> Unit = {},
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var engine: TextToSpeech? = null
    private var engineReady = false
    private var engineFailed = false
    private var unavailableReason: String? = null
    private var pendingUtterance: Pair<String, String>? = null
    private var activeFinalUtteranceId: String? = null

    var speakingMessageId by mutableStateOf<String?>(null)
        private set

    init {
        val appCtx = context.applicationContext
        engine = TextToSpeech(appCtx) { status ->
            mainHandler.post {
                if (status == TextToSpeech.SUCCESS) {
                    val tts = engine
                    val langResult = runCatching {
                        tts?.setLanguage(Locale.getDefault()) ?: TextToSpeech.LANG_NOT_SUPPORTED
                    }.getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)

                    if (tts == null ||
                        langResult == TextToSpeech.LANG_MISSING_DATA ||
                        langResult == TextToSpeech.LANG_NOT_SUPPORTED
                    ) {
                        engineReady = false
                        engineFailed = true
                        val reason = "No text-to-speech voice is installed for this language on your phone."
                        unavailableReason = reason
                        val hadPending = pendingUtterance != null
                        pendingUtterance = null
                        clearSpeakingState()
                        if (hadPending) {
                            onUnavailable(reason)
                        }
                        return@post
                    }

                    engineReady = true
                    engineFailed = false
                    unavailableReason = null
                    tts.setOnUtteranceProgressListener(
                        object : UtteranceProgressListener() {
                            override fun onStart(utteranceId: String?) = Unit

                            override fun onDone(utteranceId: String?) {
                                mainHandler.post {
                                    if (utteranceId == activeFinalUtteranceId) {
                                        val finishedId = speakingMessageId
                                        speakingMessageId = null
                                        activeFinalUtteranceId = null
                                        if (finishedId != null) {
                                            onSpeechFinished(finishedId)
                                        }
                                    }
                                }
                            }

                            @Deprecated("Deprecated in Android SDK")
                            override fun onError(utteranceId: String?) {
                                mainHandler.post {
                                    val failedId = speakingMessageId
                                    clearSpeakingState()
                                    if (failedId != null) {
                                        onSpeechError("Could not finish reading aloud on this phone.")
                                    }
                                }
                            }

                            override fun onError(utteranceId: String?, errorCode: Int) {
                                mainHandler.post {
                                    val failedId = speakingMessageId
                                    clearSpeakingState()
                                    if (failedId != null) {
                                        onSpeechError("Could not finish reading aloud on this phone.")
                                    }
                                }
                            }
                        },
                    )
                    val queued = pendingUtterance
                    pendingUtterance = null
                    if (queued != null) {
                        speakInternal(queued.first, queued.second)
                    }
                } else {
                    engineReady = false
                    engineFailed = true
                    val reason = "Text-to-speech is not available on this phone."
                    unavailableReason = reason
                    val hadPending = pendingUtterance != null
                    pendingUtterance = null
                    clearSpeakingState()
                    if (hadPending) {
                        onUnavailable(reason)
                    }
                }
            }
        }
    }

    fun toggleRead(messageId: String, markdownContent: String) {
        if (speakingMessageId == messageId) {
            stop()
            return
        }
        speakMessage(messageId, markdownContent, notifyIfBlank = true)
    }

    /**
     * Starts reading [markdownContent] aloud for [messageId] without toggling off if called fresh.
     * Returns `true` when playback was started or queued while TTS initializes; `false` if there
     * is no speakable text or TTS is unavailable on the device.
     */
    fun speakMessage(
        messageId: String,
        markdownContent: String,
        notifyIfBlank: Boolean = false,
    ): Boolean {
        val cleanText = SpeechTextSanitizer.sanitizeForSpeech(markdownContent)
        if (cleanText.isBlank()) {
            if (notifyIfBlank) {
                onUnavailable("There is no spoken text in this reply.")
            }
            return false
        }
        if (engineFailed) {
            clearSpeakingState()
            onUnavailable(unavailableReason ?: "Text-to-speech is not available on this phone.")
            return false
        }
        if (!engineReady) {
            pendingUtterance = messageId to cleanText
            speakingMessageId = messageId
            return true
        }
        return speakInternal(messageId, cleanText)
    }

    fun stop() {
        pendingUtterance = null
        activeFinalUtteranceId = null
        speakingMessageId = null
        runCatching { engine?.stop() }
    }

    fun release() {
        stop()
        runCatching { engine?.shutdown() }
        engine = null
        engineReady = false
    }

    private fun speakInternal(messageId: String, cleanText: String): Boolean {
        val tts = engine
        if (tts == null || !engineReady) {
            clearSpeakingState()
            onUnavailable("Text-to-speech is not available on this phone.")
            return false
        }
        val maxLen = TextToSpeech.getMaxSpeechInputLength().coerceIn(500, 3_500)
        val chunks = SpeechTextSanitizer.splitIntoChunks(cleanText, maxChunkChars = maxLen)
        if (chunks.isEmpty()) {
            clearSpeakingState()
            return false
        }

        speakingMessageId = messageId
        val prefix = "lanline_${System.currentTimeMillis()}_"
        activeFinalUtteranceId = "$prefix${chunks.lastIndex}"

        chunks.forEachIndexed { idx, piece ->
            val mode = if (idx == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            val result = tts.speak(piece, mode, null, "$prefix$idx")
            if (result == TextToSpeech.ERROR) {
                clearSpeakingState()
                onUnavailable("Could not start read-aloud on this device.")
                return false
            }
        }
        return true
    }

    private fun clearSpeakingState() {
        speakingMessageId = null
        activeFinalUtteranceId = null
    }
}

@Composable
fun rememberReadAloudController(
    onUnavailable: (String) -> Unit,
    onSpeechFinished: (String) -> Unit = {},
    onSpeechError: (String) -> Unit = {},
): ReadAloudController {
    val context = LocalContext.current
    val latestErrorCallback by rememberUpdatedState(onUnavailable)
    val latestFinishedCallback by rememberUpdatedState(onSpeechFinished)
    val latestSpeechErrorCallback by rememberUpdatedState(onSpeechError)
    val controller = remember(context) {
        ReadAloudController(
            context = context,
            onUnavailable = { latestErrorCallback(it) },
            onSpeechFinished = { latestFinishedCallback(it) },
            onSpeechError = { latestSpeechErrorCallback(it) },
        )
    }
    DisposableEffect(controller) {
        onDispose { controller.release() }
    }
    return controller
}
