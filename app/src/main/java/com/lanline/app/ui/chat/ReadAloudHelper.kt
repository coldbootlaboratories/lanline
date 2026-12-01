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
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var engine: TextToSpeech? = null
    private var engineReady = false
    private var pendingUtterance: Pair<String, String>? = null
    private var activeFinalUtteranceId: String? = null

    var speakingMessageId by mutableStateOf<String?>(null)
        private set

    init {
        val appCtx = context.applicationContext
        engine = TextToSpeech(appCtx) { status ->
            mainHandler.post {
                if (status == TextToSpeech.SUCCESS) {
                    engineReady = true
                    engine?.let { tts ->
                        tts.language = Locale.getDefault()
                        tts.setOnUtteranceProgressListener(
                            object : UtteranceProgressListener() {
                                override fun onStart(utteranceId: String?) = Unit

                                override fun onDone(utteranceId: String?) {
                                    mainHandler.post {
                                        if (utteranceId == activeFinalUtteranceId) {
                                            speakingMessageId = null
                                            activeFinalUtteranceId = null
                                        }
                                    }
                                }

                                @Deprecated("Deprecated in Android SDK")
                                override fun onError(utteranceId: String?) {
                                    mainHandler.post { clearSpeakingState() }
                                }

                                override fun onError(utteranceId: String?, errorCode: Int) {
                                    mainHandler.post { clearSpeakingState() }
                                }
                            },
                        )
                    }
                    val queued = pendingUtterance
                    pendingUtterance = null
                    if (queued != null) {
                        speakInternal(queued.first, queued.second)
                    }
                } else {
                    engineReady = false
                    pendingUtterance = null
                    clearSpeakingState()
                }
            }
        }
    }

    fun toggleRead(messageId: String, markdownContent: String) {
        if (speakingMessageId == messageId) {
            stop()
            return
        }
        val cleanText = SpeechTextSanitizer.sanitizeForSpeech(markdownContent)
        if (cleanText.isBlank()) {
            onUnavailable("There is no spoken text in this reply.")
            return
        }
        if (!engineReady) {
            pendingUtterance = messageId to cleanText
            speakingMessageId = messageId
            return
        }
        speakInternal(messageId, cleanText)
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

    private fun speakInternal(messageId: String, cleanText: String) {
        val tts = engine
        if (tts == null || !engineReady) {
            clearSpeakingState()
            onUnavailable("Text-to-speech is not available on this phone.")
            return
        }
        val maxLen = TextToSpeech.getMaxSpeechInputLength().coerceIn(500, 3_500)
        val chunks = SpeechTextSanitizer.splitIntoChunks(cleanText, maxChunkChars = maxLen)
        if (chunks.isEmpty()) {
            clearSpeakingState()
            return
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
                return
            }
        }
    }

    private fun clearSpeakingState() {
        speakingMessageId = null
        activeFinalUtteranceId = null
    }
}

@Composable
fun rememberReadAloudController(
    onUnavailable: (String) -> Unit,
): ReadAloudController {
    val context = LocalContext.current
    val latestErrorCallback by rememberUpdatedState(onUnavailable)
    val controller = remember(context) {
        ReadAloudController(
            context = context,
            onUnavailable = { latestErrorCallback(it) },
        )
    }
    DisposableEffect(controller) {
        onDispose { controller.release() }
    }
    return controller
}
