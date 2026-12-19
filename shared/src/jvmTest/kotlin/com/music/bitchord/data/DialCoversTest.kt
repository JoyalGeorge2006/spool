package com.music.bitchord.data

import com.music.bitchord.data.model.*
import kotlin.test.*

/**
 * The dial's borrowed covers: what a listener actually sees when the catalogue
 * answers slowly, or with less than a screenful.
 */
class DialCoversTest {
    private fun tile(kind: TopPickKind = TopPickKind.MOOD, images: List<String> = emptyList()) =
        TopPick(kind, title = "Tile ${images.size}", images = images)

    private fun pool(n: Int) = (1..n).map { "https://art/$it" }

    @Test fun noCoverIsDrawnTwiceWhileThePoolHasOneSpare() {
        val pool = pool(6)
        val picks = List(6) { tile() }
        val out = TopPicks.fillCovers(picks, pool, offset = 0)
        val drawn = out.flatMap { it.images }
        assertEquals(drawn.size, drawn.distinct().size, "a cover was lent to two tiles: $drawn")
    }

    @Test fun twoRefreshesDrawDifferentCovers() {
        val pool = pool(12)
        val picks = List(4) { tile() }
        val first = TopPicks.fillCovers(picks, pool, offset = 0).flatMap { it.images }
        val second = TopPicks.fillCovers(picks, pool, offset = 1).flatMap { it.images }
        assertNotEquals(first, second, "the same slice was handed out twice")
    }

    @Test fun aShortPoolRepeatsRatherThanBlanking() {
        // One cover for four tiles is what a signed-out, half-loaded start looks
        // like. Every tile still draws something.
        val out = TopPicks.fillCovers(List(4) { tile() }, listOf("https://art/only"), offset = 3)
        assertTrue(out.all { it.images.isNotEmpty() }, "a tile was left blank: $out")
    }

    @Test fun aCollageBorrowsFourAndNoneOfThemRepeatsWhileThePoolAllows() {
        val pool = pool(10)
        val out = TopPicks.fillCovers(listOf(tile(TopPickKind.DAILY)), pool, offset = 2)
        val images = out.single().images
        assertEquals(4, images.size)
        assertEquals(images.distinct(), images)
    }

    @Test fun aTileWithItsOwnCoverKeepsIt() {
        val own = listOf("https://art/own")
        val out = TopPicks.fillCovers(listOf(tile(images = own)), pool(4), offset = 0)
        assertEquals(own, out.single().images)
    }

    @Test fun theRotationIsKeptAndAdvances() {
        DialCovers.clear()
        val start = DialCovers.rotation
        val first = DialCovers.nextOffset()
        val second = DialCovers.nextOffset()
        assertEquals(start + 1, first)
        assertEquals(start + 2, second)
    }

    @Test fun drawnCoversAreRememberedNewestFirstAndBounded() {
        DialCovers.clear()
        DialCovers.remember(listOf("https://art/a", "https://art/b"))
        DialCovers.remember(listOf("https://art/c"))
        assertEquals(listOf("https://art/c", "https://art/a", "https://art/b"), DialCovers.recent.value)
        DialCovers.remember((1..40).map { "https://art/$it" })
        assertEquals(DialCovers.MAX_RECENT, DialCovers.recent.value.size)
        assertEquals("https://art/1", DialCovers.recent.value.first())
    }

    @Test fun storageIsRestoredAndWrittenBack() {
        var savedRotation = -1
        var savedRecent: List<String> = emptyList()
        DialCovers.attachStorage(
            rotation = 7,
            recent = listOf("https://art/x", "https://art/x", " ", "https://art/y"),
            saveRotation = { savedRotation = it },
            saveRecent = { savedRecent = it },
        )
        assertEquals(7, DialCovers.rotation)
        assertEquals(listOf("https://art/x", "https://art/y"), DialCovers.recent.value)
        DialCovers.nextOffset()
        assertEquals(8, savedRotation, "the offset must survive a restart")
        DialCovers.remember(listOf("https://art/z"))
        assertEquals("https://art/z", savedRecent.first(), "a drawn cover must survive a restart")
        DialCovers.clear()
    }
}
