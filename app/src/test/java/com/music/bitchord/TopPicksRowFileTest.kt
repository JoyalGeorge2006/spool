package com.music.bitchord

import com.music.bitchord.ui.topPicksRowFileName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * One saved row per account: two accounts on a phone must not share a row, and
 * the name has to be a name a file can have. See [topPicksRowFileName].
 */
class TopPicksRowFileTest {

    @Test
    fun twoAccountsGetTwoFiles() {
        assertNotEquals(
            topPicksRowFileName("listener-a"),
            topPicksRowFileName("listener-b"),
        )
    }

    @Test
    fun theSameAccountAlwaysGetsTheSameFile() {
        assertEquals(topPicksRowFileName("listener-a"), topPicksRowFileName("listener-a"))
    }

    @Test
    fun signedOutHasItsOwnRow() {
        val signedOut = topPicksRowFileName(null)
        assertNotEquals(signedOut, topPicksRowFileName("listener-a"))
        assertEquals(signedOut, topPicksRowFileName(""))
    }

    @Test
    fun theNameIsAlwaysAFileName() {
        listOf(null, "", "listener/a", "user@example.com", "उपयोगकर्ता").forEach { identity ->
            val name = topPicksRowFileName(identity)
            assertTrue(name, name.endsWith(".json"))
            assertTrue(name, name.none { it == '/' || it == '\\' || it == ':' || it.isWhitespace() })
        }
    }
}
