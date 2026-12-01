package com.lanline.app.domain.util

/**
 * Helper for preparing local SQLite LIKE search patterns safely.
 */
object ChatSearchQuery {

    /**
     * Escapes SQLite LIKE wildcards (`\`, `%`, `_`) and wraps the trimmed query in `%...%`.
     * Returns null when the input is blank.
     */
    fun toSqlLikePattern(rawQuery: String): String? {
        val trimmed = rawQuery.trim()
        if (trimmed.isEmpty()) return null
        val escaped = buildString(trimmed.length + 8) {
            append('%')
            for (ch in trimmed) {
                when (ch) {
                    '\\', '%', '_' -> {
                        append('\\')
                        append(ch)
                    }

                    else -> append(ch)
                }
            }
            append('%')
        }
        return escaped
    }
}
