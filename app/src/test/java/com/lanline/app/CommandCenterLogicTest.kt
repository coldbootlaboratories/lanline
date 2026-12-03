package com.lanline.app

import com.lanline.app.domain.model.MessageStatus
import com.lanline.app.domain.model.QueuedFollowUpPolicy
import com.lanline.app.domain.model.RoutingMode
import com.lanline.app.domain.model.ServerPresets
import com.lanline.app.service.ReplyNotificationFormatter
import com.lanline.app.ui.nodes.NodeEditorState
import com.lanline.app.ui.nodes.NodesViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CommandCenterLogicTest {

    @Test
    fun `queued follow-up auto-dispatches only on clean COMPLETE and never on ERROR or manual STOP`() {
        assertTrue(
            QueuedFollowUpPolicy.shouldAutoDispatch(
                committedStatus = MessageStatus.COMPLETE,
                isLatestRunForSession = true,
                hasQueuedFollowUp = true,
            ),
        )
        assertFalse(
            QueuedFollowUpPolicy.shouldAutoDispatch(
                committedStatus = MessageStatus.STOPPED,
                isLatestRunForSession = true,
                hasQueuedFollowUp = true,
            ),
        )
        assertFalse(
            QueuedFollowUpPolicy.shouldAutoDispatch(
                committedStatus = MessageStatus.ERROR,
                isLatestRunForSession = true,
                hasQueuedFollowUp = true,
            ),
        )
        assertFalse(
            QueuedFollowUpPolicy.shouldAutoDispatch(
                committedStatus = MessageStatus.COMPLETE,
                isLatestRunForSession = false,
                hasQueuedFollowUp = true,
            ),
        )
        assertFalse(
            QueuedFollowUpPolicy.shouldAutoDispatch(
                committedStatus = MessageStatus.COMPLETE,
                isLatestRunForSession = true,
                hasQueuedFollowUp = false,
            ),
        )
    }

    @Test
    fun `multi-session ongoing notification summarizes concurrent streams cleanly`() {
        assertEquals(
            "Docker Compose Setup",
            ReplyNotificationFormatter.formatMultiOngoingTitle(
                activeCount = 1,
                singleSessionTitle = "Docker Compose Setup",
                singleNodeName = "Mac Mini Hermes",
            ),
        )
        assertEquals(
            "3 chats replying",
            ReplyNotificationFormatter.formatMultiOngoingTitle(
                activeCount = 3,
                singleSessionTitle = "Docker Compose Setup",
                singleNodeName = "Mac Mini Hermes",
            ),
        )
        assertEquals(
            "5090 Desktop \u00B7 Mac Mini Hermes",
            ReplyNotificationFormatter.formatMultiOngoingBody(
                activeCount = 2,
                activeNodeNames = listOf("5090 Desktop", "Mac Mini Hermes", "5090 Desktop"),
                singleWorkingLabel = "Thinking\u2026",
                singleNodeName = "5090 Desktop",
                singleContentChars = 0,
            ),
        )
    }

    @Test
    fun `server presets populate local and cloud gateways while preserving custom names`() {
        val openRouter = ServerPresets.all.first { it.id == "openrouter" }
        val lmStudio = ServerPresets.all.first { it.id == "lm_studio" }

        val fromBlank = NodesViewModel.applyPresetToState(NodeEditorState(), openRouter)
        assertEquals("OpenRouter", fromBlank.name)
        assertEquals("", fromBlank.tailscaleUrlInput)
        assertEquals("https://openrouter.ai/api/v1", fromBlank.localWifiUrlInput)
        assertEquals(RoutingMode.DIRECT_LAN, fromBlank.routingMode)
        assertEquals("openrouter", fromBlank.selectedPresetId)

        // Switching presets updates default name, but keeps a user-typed custom name.
        val switchedToLocal = NodesViewModel.applyPresetToState(fromBlank, lmStudio)
        assertEquals("LM Studio PC", switchedToLocal.name)
        assertEquals("192.168.1.50:1234", switchedToLocal.localWifiUrlInput)
        assertEquals(RoutingMode.AUTO, switchedToLocal.routingMode)

        val customNamed = NodesViewModel.applyPresetToState(
            NodeEditorState(name = "My Gaming Rig"),
            openRouter,
        )
        assertEquals("My Gaming Rig", customNamed.name)
    }
}
