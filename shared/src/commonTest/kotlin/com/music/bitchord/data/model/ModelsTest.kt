package com.music.bitchord.data.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ModelsTest {
    @Test
    fun durationIsSharedAcrossTargets() {
        assertEquals(225_000L, "3:45".durationMillis())
        assertEquals(3_723_000L, "1:02:03".durationMillis())
        assertEquals(0L, "not-a-duration".durationMillis())
        assertEquals(0L, null.durationMillis())
    }

    @Test
    fun artworkSizeHintIsSharedAcrossTargets() {
        assertEquals(
            "https://example.test/w720-h720.jpg",
            "https://example.test/w120-h120.jpg".artworkAt(720),
        )
        assertEquals("https://example.test/cover.jpg", "https://example.test/cover.jpg".artworkAt(720))
        assertEquals(
            "https://yt3.ggpht.com/ytc/AIdro_x123=s512-c-k-c0x00ffffff-no-rj",
            "https://yt3.ggpht.com/ytc/AIdro_x123=s88-c-k-c0x00ffffff-no-rj".artworkAt(512),
        )
        assertEquals(
            "https://lh3.googleusercontent.com/a/ACg8oc=s512-c",
            "https://lh3.googleusercontent.com/a/ACg8oc=s96-c".artworkAt(512),
        )
        assertEquals(
            "https://example.test/cover=s88.jpg",
            "https://example.test/cover=s88.jpg".artworkAt(512),
        )
        assertEquals(
            "https://notggpht.com/avatar=s88.jpg",
            "https://notggpht.com/avatar=s88.jpg".artworkAt(512),
        )
    }

    private fun album(id: String) = ShelfItem(id, "", null, null, id)
    private fun song(id: String) = ShelfItem(id, "", null, id, null)

    @Test
    fun aReorderedReleaseShelfUnderAnotherTitleIsARepeat() {
        val albums = HomeShelf("Albums & singles", (1..10).map { album("a$it") })
        val reordered = HomeShelf("New albums & singles", (10 downTo 2).map { album("a$it") } + album("b"))
        val other = HomeShelf("Charts", (1..10).map { album("c$it") } + album("a1"))
        assertEquals(listOf(other), listOf(reordered, other).withoutRepeatsOf(listOf(albums)))
        assertEquals(listOf(albums), listOf(albums, reordered).withoutRepeatsOf(emptyList()))
    }

    @Test
    fun songShelvesAndAFewSharedAlbumsAreKept() {
        val recents = HomeShelf("Recents", (1..10).map { song("s$it") })
        val listenAgain = HomeShelf("Listen again", (1..10).map { song("s$it") } + album("a1") + album("a2"))
        val albums = HomeShelf("Albums & singles", (1..10).map { album("a$it") })
        assertEquals(listOf(listenAgain), listOf(listenAgain).withoutRepeatsOf(listOf(recents, albums)))
    }

    /**
     * One ladder, and every named cover size is a rung of it.
     *
     * The point of the ladder is that two surfaces drawing the same cover share
     * one download. A constant that is not a rung quietly breaks that: it is a
     * size one surface asks for, so it is a cache entry one surface fills, and
     * the same picture comes down the wire twice.
     */
    @Test
    fun everyNamedCoverSizeIsARungOfTheLadder() {
        val rungs = COVER_PX_STEPS.toList()
        val named = listOf(
            "ROW_ART_PX" to ROW_ART_PX,
            "CARD_ART_PX" to CARD_ART_PX,
            "NOTIFICATION_ART_PX" to NOTIFICATION_ART_PX,
            "HEADER_ART_PX" to HEADER_ART_PX,
            "PLAYER_ART_PX" to PLAYER_ART_PX,
        )
        for ((name, px) in named) {
            assertTrue(px in rungs, "$name is $px, which is not on the ladder $rungs")
        }
    }

    /** The ladder rounds up, is idempotent, and has a top that holds. */
    @Test
    fun theLadderRoundsUpAndNeverDown() {
        assertEquals(COVER_PX_STEPS.sorted().toList(), COVER_PX_STEPS.toList(), "ladder out of order")
        for (px in 1..COVER_PX_STEPS.last()) {
            val step = coverStep(px)
            assertTrue(step >= px, "coverStep($px) = $step rounds down")
            assertEquals(step, coverStep(step), "coverStep is not idempotent at $px")
        }
        assertEquals(COVER_PX_STEPS.last(), coverStep(COVER_PX_STEPS.last() * 4))
    }
}
