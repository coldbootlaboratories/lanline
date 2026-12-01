package com.lanline.app

import com.lanline.app.domain.util.ChatSearchQuery
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChatSearchQueryTest {

    @Test
    fun `returns null for blank search input`() {
        assertNull(ChatSearchQuery.toSqlLikePattern(""))
        assertNull(ChatSearchQuery.toSqlLikePattern("   \t\n "))
    }

    @Test
    fun `trims and wraps normal search terms in wildcards`() {
        assertEquals("%python server%", ChatSearchQuery.toSqlLikePattern("  python server  "))
    }

    @Test
    fun `escapes sqlite LIKE special characters safely`() {
        assertEquals("""%100\% \_backup\\file%""", ChatSearchQuery.toSqlLikePattern("""100% _backup\file"""))
    }
}
