package com.lanline.app

import com.lanline.app.domain.util.AssistLaunchAction
import com.lanline.app.domain.util.AssistLaunchPolicy
import com.lanline.app.domain.util.HandsFreePhase
import com.lanline.app.domain.util.HandsFreeVoiceReducer
import com.lanline.app.domain.util.HandsFreeVoiceState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HandsFreeVoiceStateTest {

    @Test
    fun `full hands-free turn cycles listening to thinking to speaking and back to listening`() {
        val listening = HandsFreeVoiceReducer.startSession()
        assertEquals(HandsFreePhase.LISTENING, listening.phase)
        assertTrue(listening.isActive)

        val partial = HandsFreeVoiceReducer.onPartialTranscript(listening, "what's the weather")
        assertEquals("what's the weather", partial.liveTranscript)

        val thinking = HandsFreeVoiceReducer.onFinalSpeechSubmitted(partial, "What's the weather?")
        assertEquals(HandsFreePhase.THINKING, thinking.phase)
        assertEquals("What's the weather?", thinking.liveTranscript)
        assertEquals(0, thinking.consecutiveSilences)

        val speaking = HandsFreeVoiceReducer.onReplyCompleted(
            state = thinking,
            messageId = "msg-42",
            hasSpeakableText = true,
        )
        assertEquals(HandsFreePhase.SPEAKING, speaking.phase)
        assertEquals("msg-42", speaking.speakingMessageId)

        // Unrelated utterance ID does not prematurely reopen the mic.
        val ignoredDone = HandsFreeVoiceReducer.onSpeechFinished(speaking, finishedMessageId = "msg-old")
        assertEquals(HandsFreePhase.SPEAKING, ignoredDone.phase)

        val backToListening = HandsFreeVoiceReducer.onSpeechFinished(speaking, finishedMessageId = "msg-42")
        assertEquals(HandsFreePhase.LISTENING, backToListening.phase)
        assertNull(backToListening.speakingMessageId)
        assertEquals("", backToListening.liveTranscript)
    }

    @Test
    fun `retries once on silence then pauses cleanly on second consecutive timeout`() {
        val started = HandsFreeVoiceReducer.startSession()

        val firstSilence = HandsFreeVoiceReducer.onNoMatchTimeout(started)
        assertTrue(firstSilence.shouldAutoRetryListening)
        assertEquals(HandsFreePhase.LISTENING, firstSilence.nextState.phase)
        assertEquals(1, firstSilence.nextState.consecutiveSilences)

        val secondSilence = HandsFreeVoiceReducer.onNoMatchTimeout(firstSilence.nextState)
        assertFalse(secondSilence.shouldAutoRetryListening)
        assertEquals(HandsFreePhase.PAUSED, secondSilence.nextState.phase)
        assertEquals(2, secondSilence.nextState.consecutiveSilences)
    }

    @Test
    fun `barge-in interrupt resets silence counter and returns straight to listening`() {
        val speaking = HandsFreeVoiceState(
            phase = HandsFreePhase.SPEAKING,
            consecutiveSilences = 1,
            speakingMessageId = "msg-9",
        )
        val interrupted = HandsFreeVoiceReducer.onInterruptToSpeak(speaking)
        assertEquals(HandsFreePhase.LISTENING, interrupted.phase)
        assertEquals(0, interrupted.consecutiveSilences)
        assertNull(interrupted.speakingMessageId)
    }

    @Test
    fun `non-speakable reply pauses instead of looping silently`() {
        val thinking = HandsFreeVoiceState(phase = HandsFreePhase.THINKING)
        val paused = HandsFreeVoiceReducer.onReplyCompleted(
            state = thinking,
            messageId = "msg-empty",
            hasSpeakableText = false,
        )
        assertEquals(HandsFreePhase.PAUSED, paused.phase)
        assertNull(paused.speakingMessageId)
    }

    @Test
    fun `assist launch policy preserves active stream and respects voice preference`() {
        assertEquals(
            AssistLaunchAction.KEEP_ACTIVE_STREAM,
            AssistLaunchPolicy.resolveAction(
                isAnyStreamRunning = true,
                preferHandsFreeVoice = true,
                hasReadyServerAndModel = true,
            ),
        )
        assertEquals(
            AssistLaunchAction.START_HANDS_FREE_VOICE,
            AssistLaunchPolicy.resolveAction(
                isAnyStreamRunning = false,
                preferHandsFreeVoice = true,
                hasReadyServerAndModel = true,
            ),
        )
        assertEquals(
            AssistLaunchAction.START_NEW_TEXT_CHAT,
            AssistLaunchPolicy.resolveAction(
                isAnyStreamRunning = false,
                preferHandsFreeVoice = true,
                hasReadyServerAndModel = false,
            ),
        )
        assertEquals(
            AssistLaunchAction.START_NEW_TEXT_CHAT,
            AssistLaunchPolicy.resolveAction(
                isAnyStreamRunning = false,
                preferHandsFreeVoice = false,
                hasReadyServerAndModel = true,
            ),
        )
    }
}
