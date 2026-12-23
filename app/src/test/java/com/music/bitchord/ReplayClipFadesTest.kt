package com.music.bitchord

import com.music.bitchord.ui.replay.ReplayClipFades
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The soundtrack's timing, pinned to the numbers the spec names.
 *
 * These are the values nobody can check by reading a coroutine, and the ones a
 * listener would notice as a click, a gap or a cut. If a fade is retuned it
 * should be retuned here, in one place, with this test saying what changed.
 */
class ReplayClipFadesTest {

    @Test
    fun `an automatic advance crossfades`() {
        assertEquals(700, ReplayClipFades.forAdvance(manual = false, forward = true))
        assertEquals(700, ReplayClipFades.forAdvance(manual = false, forward = false))
    }

    @Test
    fun `a forward tap is quick and a back tap is quicker`() {
        assertEquals(150, ReplayClipFades.forAdvance(manual = true, forward = true))
        assertEquals(120, ReplayClipFades.forAdvance(manual = true, forward = false))
    }

    @Test
    fun `the named fades are the ones the spec asked for`() {
        assertEquals(300, ReplayClipFades.FADE_IN_MS)
        assertEquals(700, ReplayClipFades.CROSSFADE_MS)
        assertEquals(150, ReplayClipFades.FORWARD_MS)
        assertEquals(120, ReplayClipFades.BACK_MS)
        assertEquals(400, ReplayClipFades.RESTORE_MS)
        assertEquals(200, ReplayClipFades.MUTE_MS)
    }

    @Test
    fun `the next clip is prepared two seconds before the card ends`() {
        assertEquals(16_000L, ReplayClipFades.preloadAtMs(18_000L))
        assertEquals(12_000L, ReplayClipFades.preloadAtMs(14_000L))
    }

    @Test
    fun `a card shorter than the lead time prepares immediately rather than going negative`() {
        assertEquals(0L, ReplayClipFades.preloadAtMs(1_000L))
    }
}
