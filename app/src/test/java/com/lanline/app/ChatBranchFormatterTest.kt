package com.lanline.app

import com.lanline.app.domain.util.ChatBranchFormatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatBranchFormatterTest {

    @Test
    fun buildBranchTitle_appendsBranchSuffix() {
        assertEquals(
            "Home NAS Backup (Branch)",
            ChatBranchFormatter.buildBranchTitle("Home NAS Backup"),
        )
    }

    @Test
    fun buildBranchTitle_doesNotStackDuplicateBranchSuffixes() {
        assertEquals(
            "Home NAS Backup (Branch)",
            ChatBranchFormatter.buildBranchTitle("Home NAS Backup (Branch)"),
        )
        assertEquals(
            "Home NAS Backup (Branch)",
            ChatBranchFormatter.buildBranchTitle("Home NAS Backup (branch) (BRANCH)"),
        )
    }

    @Test
    fun buildBranchTitle_handlesBlankAndBareSuffixGracefully() {
        assertEquals("Branched chat", ChatBranchFormatter.buildBranchTitle(""))
        assertEquals("Branched chat", ChatBranchFormatter.buildBranchTitle("   "))
        assertEquals("Branched chat", ChatBranchFormatter.buildBranchTitle("(Branch)"))
    }

    @Test
    fun buildBranchTitle_clipsLongTitlesWithinLimit() {
        val longTitle = "Debugging Docker Compose networking across my Proxmox homelab VLANs and Tailscale subnet router"
        val branched = ChatBranchFormatter.buildBranchTitle(longTitle)
        assertTrue("Expected length <= ${ChatBranchFormatter.MAX_BRANCH_TITLE_LENGTH}, got ${branched.length}", branched.length <= ChatBranchFormatter.MAX_BRANCH_TITLE_LENGTH)
        assertTrue(branched.endsWith(ChatBranchFormatter.BRANCH_SUFFIX))
        assertTrue(branched.contains("\u2026"))
    }
}
