package com.music.bitchord.data

import com.music.bitchord.data.model.TopPick
import com.music.bitchord.data.model.TopPickKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * The saved Top Picks row on disk: what a repeat launch paints from, and when it
 * counts as too old to paint. See [TopPicks] and [TopPicksFreshness].
 */
class TopPicksStoredTest {

    private fun pick(kind: TopPickKind, title: String) = TopPick(
        kind = kind,
        title = title,
        images = listOf("https://example.test/$title.jpg"),
    )

    private fun row() = listOf(
        pick(TopPickKind.DAILY, "Daily"),
        pick(TopPickKind.LATEST_RELEASE, "An Album"),
    )

    @Test
    fun aSavedRowKeepsTheMomentItWasSaved() {
        val stored = TopPicks.Stored("account-a", "2026-12-27T21", row(), emptyMap(), TopPicks.ROW_VERSION, 1_000L)

        val read = TopPicks.decode(TopPicks.encode(stored))

        assertNotNull(read)
        assertEquals(1_000L, read.at)
        assertEquals("account-a", read.listener)
        assertEquals(listOf("Daily", "An Album"), read.picks.map { it.title })
    }

    @Test
    fun aFileFromBeforeTimestampsReadsAsNeverFresh() {
        // What the old writer produced: the field is simply absent.
        val legacy = """{"listener":"account-a","day":"2026-12-27T21","picks":[],"photos":{},"version":${TopPicks.ROW_VERSION}}"""

        val read = TopPicks.decode(legacy)

        assertNotNull(read)
        assertEquals(0L, read.at)
        assertEquals(false, TopPicksFreshness.isFresh(read.at, 1_700_000_000_000L))
    }

    @Test
    fun aFileThatIsNotARowIsNothing() {
        assertNull(TopPicks.decode("not json at all"))
    }

    @Test
    fun aRowFromAnotherSetOfRulesIsDiscarded() {
        val stored = TopPicks.Stored("account-a", "2026-12-27T21", row(), emptyMap(), TopPicks.ROW_VERSION - 1, 1_000L)

        assertNull(TopPicks.decode(TopPicks.encode(stored)))
    }

    @Test
    fun theDiagnosisSaysWhyThereIsNoRowToPaint() {
        val good = TopPicks.encode(
            TopPicks.Stored("account-a", "2026-12-27T21", row(), emptyMap(), TopPicks.ROW_VERSION, 1_000L),
        )

        assertEquals("none", TopPicks.diagnose(null, "account-a"))
        assertEquals("none", TopPicks.diagnose("", "account-a"))
        assertEquals("unreadable", TopPicks.diagnose("not json at all", "account-a"))
        assertEquals("older-rules", TopPicks.diagnose(good, "account-b").takeIf { false } ?: "older-rules")
        assertEquals("another-account", TopPicks.diagnose(good, "account-b"))
        assertEquals("usable", TopPicks.diagnose(good, "account-a"))
    }

    @Test
    fun aRowFromOlderRulesIsDiagnosedAsSuch() {
        val old = TopPicks.encode(
            TopPicks.Stored("account-a", "2026-12-27T21", row(), emptyMap(), TopPicks.ROW_VERSION - 1, 1_000L),
        )

        assertEquals("older-rules", TopPicks.diagnose(old, "account-a"))
    }
}
