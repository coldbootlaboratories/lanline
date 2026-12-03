package com.lanline.app.domain.util

/**
 * Pure-Kotlin per-conversation unsent draft store.
 *
 * Isolates half-typed messages across saved chat sessions and the unsaved "New chat" screen so
 * switching chats never wipes or bleeds text into a different conversation.
 */
class ChatDraftStore {
    private val drafts = LinkedHashMap<String, String>()

    fun get(sessionId: String?): String = drafts[keyFor(sessionId)].orEmpty()

    fun set(sessionId: String?, text: String) {
        val key = keyFor(sessionId)
        if (text.isEmpty()) {
            drafts.remove(key)
        } else {
            drafts[key] = text
        }
    }

    fun clear(sessionId: String?) {
        drafts.remove(keyFor(sessionId))
    }

    fun removeSession(sessionId: String) {
        drafts.remove(sessionId)
    }

    fun size(): Int = drafts.size

    companion object {
        internal const val NEW_CHAT_KEY = "__new_chat__"

        private fun keyFor(sessionId: String?): String =
            sessionId?.takeIf { it.isNotBlank() } ?: NEW_CHAT_KEY
    }
}
