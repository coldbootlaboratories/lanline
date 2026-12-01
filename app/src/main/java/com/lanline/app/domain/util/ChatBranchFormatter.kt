package com.lanline.app.domain.util

object ChatBranchFormatter {

    const val BRANCH_SUFFIX = " (Branch)"
    const val MAX_BRANCH_TITLE_LENGTH = 60

    private val TRAILING_BRANCH_REGEX = Regex("""(?:\s*\(Branch\))+$""", RegexOption.IGNORE_CASE)

    /**
     * Generates a clean title for a branched chat session without stacking duplicate
     * `(Branch)` suffixes or exceeding [MAX_BRANCH_TITLE_LENGTH].
     */
    fun buildBranchTitle(originalTitle: String): String {
        val collapsed = originalTitle.replace(Regex("\\s+"), " ").trim()
        val base = collapsed.replace(TRAILING_BRANCH_REGEX, "").trim()
        if (base.isEmpty()) return "Branched chat"

        val maxBaseLength = MAX_BRANCH_TITLE_LENGTH - BRANCH_SUFFIX.length
        val clippedBase = if (base.length <= maxBaseLength) {
            base
        } else {
            val cutLength = (maxBaseLength - 1).coerceAtLeast(1)
            val cut = base.take(cutLength).trimEnd()
            val lastSpace = cut.lastIndexOf(' ')
            val cleanCut = if (lastSpace > cutLength / 2) {
                cut.substring(0, lastSpace).trimEnd()
            } else {
                cut
            }
            "$cleanCut\u2026"
        }
        return "$clippedBase$BRANCH_SUFFIX"
    }
}
