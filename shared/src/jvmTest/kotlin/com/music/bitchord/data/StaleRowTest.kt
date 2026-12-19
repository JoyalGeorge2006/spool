package com.music.bitchord.data

import com.music.bitchord.data.model.*
import kotlin.test.*

/**
 * A saved row is only ever the art a cold open paints before the catalogue
 * answers. The moment the rules that chose those covers change, the file is a
 * picture of the old rules, and it must not outlive them: the row the shared
 * mood key wrote kept painting one cover across three tiles long after the key
 * was fixed.
 */
class StaleRowTest {
    private fun row() = listOf(
        TopPick(TopPickKind.MOOD, mood = TopPickMood.PARTY, images = listOf("https://art/shared")),
        TopPick(TopPickKind.MOOD, mood = TopPickMood.FOCUS, images = listOf("https://art/shared")),
        TopPick(TopPickKind.MOOD, mood = TopPickMood.CHILL, images = listOf("https://art/shared")),
    )

    @Test fun aRowSavedByOlderRulesIsThrownAway() {
        val old = TopPicks.encode(TopPicks.Stored(null, "2026-12-19T16", row(), version = TopPicks.ROW_VERSION - 1))
        assertNull(TopPicks.decode(old), "a row built by other rules was trusted")
    }

    @Test fun aRowSavedByThisBuildIsKept() {
        val current = TopPicks.encode(TopPicks.Stored(null, "2026-12-19T16", row(), version = TopPicks.ROW_VERSION))
        val restored = TopPicks.decode(current)
        assertNotNull(restored)
        assertEquals(row().map { it.mood }, restored!!.picks.map { it.mood })
    }

    @Test fun aRowSavedBeforeTheVersionFieldExistedIsThrownAway() {
        // The shape on disk before this change: no version key at all, which
        // decodes to 0.
        val legacy = """{"listener":null,"day":"2026-12-19T16","picks":[]}"""
        assertNull(TopPicks.decode(legacy))
    }
}

/**
 * One repaint per tile per build. A tile that already shows a cover is not
 * repainted while the rest of the row settles.
 */
class RepaintCountTest {
    private fun tile(images: List<String>) = TopPick(TopPickKind.MOOD, mood = TopPickMood.CHILL, images = images)

    @Test fun aTileWithArtIsNotRepaintedWhileTheRowSettles() {
        val before = tile(listOf("https://art/saved"))
        val after = tile(listOf("https://art/own"))
        assertFalse(publishesArt(before, after, onlyFillEmpty = true))
    }

    @Test fun aTileWithNoArtIsPaintedWhenItsCoverLands() {
        val before = tile(emptyList())
        val after = tile(listOf("https://art/own"))
        assertTrue(publishesArt(before, after, onlyFillEmpty = true))
    }

    @Test fun aPageWithNothingOnItStillPaintsAsItGoes() {
        assertTrue(publishesArt(tile(emptyList()), tile(listOf("https://art/a")), onlyFillEmpty = false))
    }
}
