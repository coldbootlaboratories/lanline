package com.lanline.app.domain.model

data class PromptShortcut(
    val id: String,
    val title: String,
    val promptText: String,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
)

object DefaultPromptShortcuts {
    val starterTemplates: List<PromptShortcut> = listOf(
        PromptShortcut(
            id = "starter-summarize",
            title = "Summarize",
            promptText = "Summarize the key points below into clear, concise bullet points:",
            createdAt = 1L,
            updatedAt = 1L,
        ),
        PromptShortcut(
            id = "starter-rewrite",
            title = "Rewrite Clearly",
            promptText = "Rewrite the following so it is clear, natural, and concise while keeping the original meaning:",
            createdAt = 2L,
            updatedAt = 2L,
        ),
        PromptShortcut(
            id = "starter-explain",
            title = "Explain Simply",
            promptText = "Explain this in plain English with a concrete example, avoiding unnecessary jargon:",
            createdAt = 3L,
            updatedAt = 3L,
        ),
        PromptShortcut(
            id = "starter-debug",
            title = "Debug & Fix",
            promptText = "Help me find what's going wrong here and explain the simplest way to fix it:",
            createdAt = 4L,
            updatedAt = 4L,
        ),
    )

    /**
     * Merges a tapped [shortcutPrompt] into the composer's [existingDraft].
     *
     * - When the draft is empty, inserts the shortcut directly (adding a newline if it ends
     *   with `:` so the user can immediately type or paste underneath).
     * - When the user already typed or shared text into the box, prepends the shortcut above
     *   the existing text so nothing is lost.
     * - Avoids duplicating the shortcut if the draft already starts with it.
     */
    fun applyShortcutToDraft(
        existingDraft: String,
        shortcutPrompt: String,
    ): String {
        val cleanShortcut = shortcutPrompt.trim()
        if (cleanShortcut.isEmpty()) return existingDraft

        if (existingDraft.isBlank()) {
            return if (cleanShortcut.endsWith(':')) "$cleanShortcut\n" else cleanShortcut
        }

        val trimmedDraft = existingDraft.trimStart()
        if (trimmedDraft.startsWith(cleanShortcut)) {
            return existingDraft
        }
        return "$cleanShortcut\n\n$trimmedDraft"
    }
}
