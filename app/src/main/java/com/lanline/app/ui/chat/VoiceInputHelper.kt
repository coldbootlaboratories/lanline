package com.lanline.app.ui.chat

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import java.util.Locale

@Stable
class VoiceDictationController(
    context: Context,
    private val onLiveDraftUpdate: (String) -> Unit,
    private val onFinalDraftUpdate: (String) -> Unit,
    private val onFallbackToSystemDialog: () -> Unit,
    private val onErrorMessage: (String) -> Unit,
    private val onNoMatch: (() -> Unit)? = null,
) {
    private val appContext = context.applicationContext
    private var recognizer: SpeechRecognizer? = null
    private var seedDraft: String = ""
    private var activeAllowSystemFallback: Boolean = true

    var isListening by mutableStateOf(false)
        private set

    fun startInline(
        currentDraft: String,
        allowSystemFallback: Boolean = true,
    ): Boolean {
        if (isListening) {
            stop()
            return false
        }
        activeAllowSystemFallback = allowSystemFallback
        if (!SpeechRecognizer.isRecognitionAvailable(appContext)) {
            if (allowSystemFallback) {
                onFallbackToSystemDialog()
            } else {
                onErrorMessage("No speech recognition service is available on this phone.")
            }
            return false
        }

        seedDraft = currentDraft.trimEnd()
        val instance = ensureRecognizer()
        if (instance == null) {
            if (allowSystemFallback) {
                onFallbackToSystemDialog()
            } else {
                onErrorMessage("Could not start speech recognition on this phone.")
            }
            return false
        }

        val intent = buildSpeechIntent(includePartial = true)
        val started = runCatching {
            isListening = true
            instance.startListening(intent)
        }.isSuccess
        if (!started) {
            isListening = false
            if (allowSystemFallback) {
                onFallbackToSystemDialog()
            } else {
                onErrorMessage("Could not start listening right now.")
            }
            return false
        }
        return true
    }

    fun stop() {
        if (!isListening) return
        isListening = false
        runCatching { recognizer?.stopListening() }
    }

    fun cancel() {
        isListening = false
        runCatching { recognizer?.cancel() }
    }

    fun release() {
        isListening = false
        runCatching { recognizer?.destroy() }
        recognizer = null
    }

    private fun ensureRecognizer(): SpeechRecognizer? {
        recognizer?.let { return it }
        val created = runCatching { SpeechRecognizer.createSpeechRecognizer(appContext) }.getOrNull()
            ?: return null
        created.setRecognitionListener(listener)
        recognizer = created
        return created
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) = Unit
        override fun onBeginningOfSpeech() = Unit
        override fun onRmsChanged(rmsdB: Float) = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEvent(eventType: Int, params: Bundle?) = Unit

        override fun onEndOfSpeech() {
            isListening = false
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val spoken = extractTopTranscript(partialResults) ?: return
            onLiveDraftUpdate(mergeSpokenText(seedDraft, spoken))
        }

        override fun onResults(results: Bundle?) {
            isListening = false
            val spoken = extractTopTranscript(results)
            if (spoken == null) {
                if (onNoMatch != null) {
                    onNoMatch.invoke()
                } else {
                    onErrorMessage("Didn't catch that. Tap the mic to try again.")
                }
                return
            }
            onFinalDraftUpdate(mergeSpokenText(seedDraft, spoken))
        }

        override fun onError(error: Int) {
            isListening = false
            when (error) {
                SpeechRecognizer.ERROR_NO_MATCH,
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
                -> {
                    if (onNoMatch != null) {
                        onNoMatch.invoke()
                    } else {
                        onErrorMessage("Didn't catch that. Tap the mic to try again.")
                    }
                }

                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                    onErrorMessage("Microphone permission is required for voice input.")

                SpeechRecognizer.ERROR_AUDIO ->
                    onErrorMessage("Could not access the microphone right now.")

                SpeechRecognizer.ERROR_NETWORK,
                SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
                -> onErrorMessage("Speech recognition needs a network connection or offline voice pack.")

                SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
                SpeechRecognizer.ERROR_CLIENT,
                -> {
                    release()
                    if (activeAllowSystemFallback) {
                        onFallbackToSystemDialog()
                    } else {
                        onErrorMessage("Voice recognition got busy. Tap Speak to try again.")
                    }
                }

                else -> {
                    if (activeAllowSystemFallback) {
                        onFallbackToSystemDialog()
                    } else {
                        onErrorMessage("Speech recognition stopped unexpectedly. Tap Speak to try again.")
                    }
                }
            }
        }
    }

    companion object {
        fun buildSpeechIntent(includePartial: Boolean): Intent =
            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
                )
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, includePartial)
                putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak your message to LANline")
            }

        fun extractTopTranscript(bundle: Bundle?): String? =
            bundle?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
                ?.takeIf { it.isNotEmpty() }

        fun mergeSpokenText(existing: String, spoken: String): String {
            val cleanSpoken = spoken.trim()
            if (cleanSpoken.isEmpty()) return existing
            val cleanExisting = existing.trimEnd()
            return if (cleanExisting.isEmpty()) cleanSpoken else "$cleanExisting $cleanSpoken"
        }
    }
}

@Composable
fun rememberVoiceDictationController(
    onLiveDraftUpdate: (String) -> Unit,
    onFinalDraftUpdate: (String) -> Unit,
    onFallbackToSystemDialog: () -> Unit,
    onErrorMessage: (String) -> Unit,
    onNoMatch: (() -> Unit)? = null,
): VoiceDictationController {
    val context = LocalContext.current
    val liveCb by rememberUpdatedState(onLiveDraftUpdate)
    val finalCb by rememberUpdatedState(onFinalDraftUpdate)
    val fallbackCb by rememberUpdatedState(onFallbackToSystemDialog)
    val errorCb by rememberUpdatedState(onErrorMessage)
    val noMatchCb by rememberUpdatedState(onNoMatch)

    val controller = remember(context) {
        VoiceDictationController(
            context = context,
            onLiveDraftUpdate = { liveCb(it) },
            onFinalDraftUpdate = { finalCb(it) },
            onFallbackToSystemDialog = { fallbackCb() },
            onErrorMessage = { errorCb(it) },
            onNoMatch = {
                val handler = noMatchCb
                if (handler != null) {
                    handler()
                } else {
                    errorCb("Didn't catch that. Tap the mic to try again.")
                }
            },
        )
    }
    DisposableEffect(controller) {
        onDispose { controller.release() }
    }
    return controller
}
