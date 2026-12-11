package com.music.bitchord.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The station tile's cover walk, driven directly: no clock, no screen, no
 * network. What it pins down is which attempt is allowed to change anything,
 * because that is where a deadline and a late answer can go wrong.
 */
class StationCoverDeadlineTest {

    private val covers = listOf("https://art/1", "https://art/2", "https://art/3")

    @Test
    fun `a cover that lands before its deadline is kept and nothing moves`() {
        val start = StationCoverWalk()
        val landed = start.onLoaded(start.attempt, covers[0])
        assertTrue(landed.loaded)
        assertEquals(0, landed.index)
        assertEquals(covers[0], landed.lastGood)
        // The deadline armed for this cover is now a no-op: it cannot move a tile
        // that already has its artwork.
        val afterDeadline = landed.onDeadline(covers, landed.attempt)
        assertEquals(0, afterDeadline.index)
        assertTrue(afterDeadline.loaded)
        assertEquals(covers[0], afterDeadline.lastGood)
    }

    @Test
    fun `a cover that outlives its deadline moves on and keeps the last good one`() {
        val start = StationCoverWalk()
        val withArt = start.onLoaded(start.attempt, covers[0])
        val second = withArt.onFailed(covers, withArt.attempt)
        assertEquals(1, second.index)
        val afterDeadline = second.onDeadline(covers, second.attempt)
        assertEquals(2, afterDeadline.index)
        assertFalse(afterDeadline.loaded)
        assertEquals(covers[0], afterDeadline.lastGood)
        // The tile still has something to draw while the next cover is fetched.
        assertEquals(covers[0], afterDeadline.held(covers))
        assertEquals(covers[2], afterDeadline.url(covers))
    }

    @Test
    fun `the deadline on the last cover stops the tile instead of looping`() {
        var walk = StationCoverWalk()
        repeat(2) { walk = walk.onFailed(covers, walk.attempt) }
        assertEquals(2, walk.index)
        val stopped = walk.onDeadline(covers, walk.attempt)
        assertTrue(stopped.gaveUp)
        assertEquals(2, stopped.index)
        assertNull(stopped.url(covers))
        // Asking again changes nothing: there is nothing left to walk to.
        assertEquals(stopped.index, stopped.onDeadline(covers, stopped.attempt).index)
    }

    @Test
    fun `a deadline for an attempt the tile has left behind changes nothing`() {
        val start = StationCoverWalk()
        val stale = start.attempt
        val moved = start.onFailed(covers, stale)
        assertEquals(1, moved.index)
        val late = moved.onDeadline(covers, stale)
        assertEquals(1, late.index)
        assertEquals(moved.attempt, late.attempt)
        assertFalse(late.gaveUp)
    }

    @Test
    fun `a late success for a superseded attempt does not mark the new cover loaded`() {
        val start = StationCoverWalk()
        val stale = start.attempt
        val moved = start.onFailed(covers, stale)
        val late = moved.onLoaded(stale, covers[0])
        assertFalse(late.loaded)
        assertNull(late.lastGood)
        assertEquals(1, late.index)
    }

    @Test
    fun `a late failure for a superseded attempt does not advance the list again`() {
        val start = StationCoverWalk()
        val stale = start.attempt
        val moved = start.onFailed(covers, stale)
        val late = moved.onFailed(covers, stale)
        assertEquals(1, late.index)
        assertEquals(moved.attempt, late.attempt)
    }

    @Test
    fun `each new cover gets a fresh deadline of its own`() {
        val start = StationCoverWalk()
        val moved = start.onFailed(covers, start.attempt)
        assertTrue(moved.attempt !== start.attempt)
        val expired = moved.onDeadline(covers, moved.attempt)
        assertEquals(2, expired.index)
        // The deadline that belonged to the previous cover cannot move this one.
        assertEquals(2, expired.onDeadline(covers, start.attempt).index)
    }

    @Test
    fun `a tile with no covers to try says so rather than loading for ever`() {
        val empty = StationCoverWalk()
        assertNull(empty.url(emptyList()))
        assertTrue(empty.onDeadline(emptyList(), empty.attempt).gaveUp)
    }

    @Test
    fun `the cover that loaded stays on screen only while a different one is fetched`() {
        val start = StationCoverWalk()
        val landed = start.onLoaded(start.attempt, covers[0])
        // The same cover is the one on screen, so nothing is held under it.
        assertNull(landed.held(listOf(covers[0])))
        // A different cover being fetched keeps the loaded one up underneath.
        assertEquals(covers[0], landed.held(listOf(covers[1])))
        // Pictures held back while the feed settles are not artwork.
        assertNull(landed.held(listOf(covers[1]), enabled = false))
    }
}
