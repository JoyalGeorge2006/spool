package com.music.bitchord.data

import kotlin.test.*

class CrashPolicyTest {
    private val now = 10_000_000L

    @Test fun threeCrashesInTheWindowTurnSafeModeOn() {
        val t = listOf(now - 1_000, now - 60_000, now - 300_000)
        assertTrue(CrashPolicy.safeMode(t, now))
    }

    @Test fun twoCrashesDoNot() {
        assertFalse(CrashPolicy.safeMode(listOf(now - 1_000, now - 2_000), now))
    }

    @Test fun oldCrashesFallOutOfTheWindow() {
        val old = now - CrashPolicy.WINDOW_MS - 1
        assertFalse(CrashPolicy.safeMode(listOf(old, old - 10, now - 5), now))
        assertEquals(listOf(now - 5), CrashPolicy.recent(listOf(old, now - 5), now))
    }

    @Test fun crashTimesRoundTripAndBadTextIsDropped() {
        assertEquals(listOf(1L, 2L, 3L), CrashPolicy.decode(CrashPolicy.encode(listOf(1, 2, 3))))
        assertEquals(listOf(5L), CrashPolicy.decode("x, 5 ,,"))
        assertEquals(emptyList(), CrashPolicy.decode(null))
    }

    @Test fun smallTextIsKeptAndBigTextKeepsItsNewestLines() {
        assertEquals("a\nb\n", CrashPolicy.trimmed("a\nb\n"))
        val big = (1..40_000).joinToString("") { "line $it\n" }
        val cut = CrashPolicy.trimmed(big)
        assertTrue(cut.length <= CrashPolicy.MAX_LOG_CHARS)
        assertTrue(cut.endsWith("line 40000\n"))
        assertTrue(cut.startsWith("line "))
    }

    @Test fun aLineCarriesLevelTagAndMessage() {
        val l = CrashPolicy.line(0, 'W', "Tag", "hello")
        assertTrue(l.contains("W/Tag: hello"))
        assertTrue(l.endsWith("\n"))
    }
}
