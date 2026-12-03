package com.lanline.app.domain.util

enum class HandsFreePhase {
    OFF,
    LISTENING,
    THINKING,
    SPEAKING,
    PAUSED,
}

data class HandsFreeVoiceState(
    val phase: HandsFreePhase = HandsFreePhase.OFF,
    val liveTranscript: String = "",
    val statusDetail: String? = null,
    val consecutiveSilences: Int = 0,
    val speakingMessageId: String? = null,
) {
    val isActive: Boolean
        get() = phase != HandsFreePhase.OFF
}

data class HandsFreeNoMatchOutcome(
    val nextState: HandsFreeVoiceState,
    val shouldAutoRetryListening: Boolean,
)

/**
 * Pure-Kotlin state machine for LANline's Hands-Free Voice Conversation loop:
 * Listen -> auto-send -> stream reply -> read aloud -> brief echo-safe pause -> Listen.
 */
object HandsFreeVoiceReducer {

    const val MAX_CONSECUTIVE_SILENCES = 2
    const val ECHO_AVOIDANCE_DELAY_MS = 450L
    const val INTERRUPT_MIC_SETTLE_DELAY_MS = 150L
    const val SILENCE_RETRY_DELAY_MS = 450L

    fun startSession(): HandsFreeVoiceState = HandsFreeVoiceState(
        phase = HandsFreePhase.LISTENING,
        liveTranscript = "",
        statusDetail = null,
        consecutiveSilences = 0,
        speakingMessageId = null,
    )

    fun onPartialTranscript(
        state: HandsFreeVoiceState,
        transcript: String,
    ): HandsFreeVoiceState {
        if (state.phase != HandsFreePhase.LISTENING) return state
        return state.copy(
            liveTranscript = transcript.trim(),
            statusDetail = null,
        )
    }

    fun onFinalSpeechSubmitted(
        state: HandsFreeVoiceState,
        spokenText: String,
    ): HandsFreeVoiceState {
        if (!state.isActive) return state
        return state.copy(
            phase = HandsFreePhase.THINKING,
            liveTranscript = spokenText.trim(),
            statusDetail = null,
            consecutiveSilences = 0,
            speakingMessageId = null,
        )
    }

    fun onNoMatchTimeout(state: HandsFreeVoiceState): HandsFreeNoMatchOutcome {
        if (state.phase != HandsFreePhase.LISTENING) {
            return HandsFreeNoMatchOutcome(nextState = state, shouldAutoRetryListening = false)
        }
        val nextSilences = state.consecutiveSilences + 1
        return if (nextSilences < MAX_CONSECUTIVE_SILENCES) {
            HandsFreeNoMatchOutcome(
                nextState = state.copy(
                    phase = HandsFreePhase.LISTENING,
                    liveTranscript = "",
                    statusDetail = "Didn't catch that \u2014 listening again\u2026",
                    consecutiveSilences = nextSilences,
                ),
                shouldAutoRetryListening = true,
            )
        } else {
            HandsFreeNoMatchOutcome(
                nextState = state.copy(
                    phase = HandsFreePhase.PAUSED,
                    liveTranscript = "",
                    statusDetail = "Paused after silence. Tap Speak whenever you're ready.",
                    consecutiveSilences = nextSilences,
                    speakingMessageId = null,
                ),
                shouldAutoRetryListening = false,
            )
        }
    }

    fun onReplyCompleted(
        state: HandsFreeVoiceState,
        messageId: String,
        hasSpeakableText: Boolean,
    ): HandsFreeVoiceState {
        if (state.phase != HandsFreePhase.THINKING) return state
        return if (hasSpeakableText) {
            state.copy(
                phase = HandsFreePhase.SPEAKING,
                statusDetail = null,
                speakingMessageId = messageId,
            )
        } else {
            state.copy(
                phase = HandsFreePhase.PAUSED,
                statusDetail = "Reply had no spoken text. Tap Speak to continue.",
                speakingMessageId = null,
            )
        }
    }

    fun onReplyFailedOrStopped(
        state: HandsFreeVoiceState,
        reason: String,
    ): HandsFreeVoiceState {
        if (!state.isActive) return state
        return state.copy(
            phase = HandsFreePhase.PAUSED,
            statusDetail = reason.trim().ifEmpty { "Paused. Tap Speak to try again." },
            speakingMessageId = null,
        )
    }

    fun onSpeechFinished(
        state: HandsFreeVoiceState,
        finishedMessageId: String?,
    ): HandsFreeVoiceState {
        if (state.phase != HandsFreePhase.SPEAKING) return state
        if (state.speakingMessageId != null &&
            finishedMessageId != null &&
            state.speakingMessageId != finishedMessageId
        ) {
            return state
        }
        return state.copy(
            phase = HandsFreePhase.LISTENING,
            liveTranscript = "",
            statusDetail = null,
            consecutiveSilences = 0,
            speakingMessageId = null,
        )
    }

    fun onInterruptToSpeak(state: HandsFreeVoiceState): HandsFreeVoiceState {
        if (!state.isActive) return startSession()
        return state.copy(
            phase = HandsFreePhase.LISTENING,
            liveTranscript = "",
            statusDetail = null,
            consecutiveSilences = 0,
            speakingMessageId = null,
        )
    }

    fun onPause(
        state: HandsFreeVoiceState,
        detail: String? = null,
    ): HandsFreeVoiceState {
        if (!state.isActive) return state
        return state.copy(
            phase = HandsFreePhase.PAUSED,
            liveTranscript = "",
            statusDetail = detail ?: "Paused \u2014 tap Speak whenever you're ready.",
            speakingMessageId = null,
        )
    }

    fun stopSession(): HandsFreeVoiceState = HandsFreeVoiceState(phase = HandsFreePhase.OFF)
}

enum class AssistLaunchAction {
    KEEP_ACTIVE_STREAM,
    START_HANDS_FREE_VOICE,
    START_NEW_TEXT_CHAT,
}

object AssistLaunchPolicy {
    /**
     * Decides what LANline should do when launched via Android's `ACTION_ASSIST` gesture
     * (holding the power button or swiping from a bottom corner).
     */
    fun resolveAction(
        isAnyStreamRunning: Boolean,
        preferHandsFreeVoice: Boolean,
        hasReadyServerAndModel: Boolean,
    ): AssistLaunchAction = when {
        isAnyStreamRunning -> AssistLaunchAction.KEEP_ACTIVE_STREAM
        preferHandsFreeVoice && hasReadyServerAndModel -> AssistLaunchAction.START_HANDS_FREE_VOICE
        else -> AssistLaunchAction.START_NEW_TEXT_CHAT
    }
}
