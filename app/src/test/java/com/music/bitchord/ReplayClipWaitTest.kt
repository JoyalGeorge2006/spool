package com.music.bitchord

import com.music.bitchord.data.model.Song
import com.music.bitchord.ui.replay.ClipWait
import com.music.bitchord.ui.replay.ReplayClip
import com.music.bitchord.ui.replay.ReplayStoryPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The clip a card is waiting on a stream for.
 *
 * The card the story opens on has no resolved stream, and the player used to
 * give up there: it drew as silent and stayed silent for its whole eighteen
 * seconds, because the only thing that ever prepared a clip was the preload for
 * the *next* card. The waiting clip is what closes that: a resolution that lands
 * for the card on screen starts it, and one that lands for a card already gone
 * starts nothing.
 */
class ReplayClipWaitTest {

    private fun clip(id: String) = ReplayClip(
        page = ReplayStoryPage.SONGS,
        song = Song(videoId = id, title = "Track $id", artist = "Artist", thumbnailUrl = null),
        durationMs = 18_000L,
    )

    @Test
    fun `a clip waiting on its stream starts when that stream lands`() {
        val wait = ClipWait()
        wait.expect(clip("a"))

        assertNull("a stream for another clip must not start this one", wait.takeIfResolved("b"))
        assertTrue(wait.isWaitingFor("a"))

        assertEquals("a", wait.takeIfResolved("a")?.song?.videoId)
        assertNull("the same resolution must not start the clip twice", wait.takeIfResolved("a"))
        assertFalse(wait.isWaitingFor("a"))
    }

    @Test
    fun `a card change replaces what was being waited for`() {
        val wait = ClipWait()
        wait.expect(clip("a"))
        wait.expect(clip("b"))

        assertNull("the card before it is gone; its stream must not start anything", wait.takeIfResolved("a"))
        assertEquals("b", wait.takeIfResolved("b")?.song?.videoId)
    }

    @Test
    fun `a card that started or closed waits for nothing`() {
        val wait = ClipWait()
        wait.expect(clip("a"))
        wait.clear()

        assertFalse(wait.isWaitingFor("a"))
        assertNull(wait.takeIfResolved("a"))
    }
}
