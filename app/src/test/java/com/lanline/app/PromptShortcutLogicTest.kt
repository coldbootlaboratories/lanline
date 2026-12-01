package com.lanline.app

import com.lanline.app.domain.model.DefaultPromptShortcuts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PromptShortcutLogicTest {

    @Test
    fun starterTemplates_haveFourUniqueNonBlankShortcuts() {
        val templates = DefaultPromptShortcuts.starterTemplates
        assertEquals(4, templates.size)
        assertEquals(4, templates.map { it.id }.toSet().size)
        templates.forEach {
            assertTrue(it.title.isNotBlank())
            assertTrue(it.promptText.isNotBlank())
        }
    }

    @Test
    fun applyShortcutToDraft_insertsDirectlyWhenEmpty() {
        assertEquals(
            "Summarize this:\n",
            DefaultPromptShortcuts.applyShortcutToDraft("", "Summarize this:"),
        )
        assertEquals(
            "Give me 3 quick dinner ideas",
            DefaultPromptShortcuts.applyShortcutToDraft("   ", "  Give me 3 quick dinner ideas  "),
        )
    }

    @Test
    fun applyShortcutToDraft_prependsAboveExistingDraftWithoutLosingText() {
        val merged = DefaultPromptShortcuts.applyShortcutToDraft(
            existingDraft = "https://example.com/article",
            shortcutPrompt = "Summarize the key points below:",
        )
        assertEquals(
            "Summarize the key points below:\n\nhttps://example.com/article",
            merged,
        )
    }

    @Test
    fun applyShortcutToDraft_avoidsDuplicatingAlreadyAppliedShortcut() {
        val existing = "Summarize the key points below:\n\nMy notes here"
        val result = DefaultPromptShortcuts.applyShortcutToDraft(
            existingDraft = existing,
            shortcutPrompt = "Summarize the key points below:",
        )
        assertEquals(existing, result)
    }

    @Test
    fun applyShortcutToDraft_ignoresBlankShortcut() {
        assertEquals(
            "Keep my draft",
            DefaultPromptShortcuts.applyShortcutToDraft("Keep my draft", "   "),
        )
    }
}
