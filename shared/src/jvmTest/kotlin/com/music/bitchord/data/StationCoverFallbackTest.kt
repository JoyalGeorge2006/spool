package com.music.bitchord.data

import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.TopPick
import com.music.bitchord.data.model.TopPickKind
import com.music.bitchord.data.model.WatchTarget
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * What a station tile does when its cover is slow, when it fails, and when the
 * lookup behind it runs out of time.
 *
 * All three used to end the same way on screen, with the plain note, and two of
 * them did it permanently. On a slow connection that is the difference between a
 * card that fills in and a card that never does.
 */
class StationCoverFallbackTest {

    private fun pick(kind: TopPickKind, images: List<String> = emptyList()) =
        TopPick(kind, images = images, watch = WatchTarget("queue:${kind.name}"))

    @Test
    fun `only a failed cover moves the tile on, and only while there is another`() {
        val covers = listOf("https://art/1", "https://art/2", "https://art/3")
        assertEquals(1, nextStationCoverIndex(covers, 0))
        assertEquals(2, nextStationCoverIndex(covers, 1))
        // The last one failing stops here instead of looping back to the first.
        assertNull(nextStationCoverIndex(covers, 2))
        assertNull(nextStationCoverIndex(listOf("https://art/only"), 0))
        assertNull(nextStationCoverIndex(emptyList(), 0))
    }

    @Test
    fun `a lookup that runs out of time keeps the covers already on the tile`() = runBlocking {
        val stored = pick(TopPickKind.DISCOVERY_STATION, listOf("https://art/kept.jpg"))
        val out = TopPicks.prepareStations(listOf(stored), timeoutMs = 50) {
            delay(5_000)
            Result.success(emptyList())
        }
        assertEquals(listOf("https://art/kept.jpg"), out.single().images)
    }

    @Test
    fun `a lookup that answers with nothing still clears them`() = runBlocking {
        // The timeout keeps what it had; an answer that says there is nothing
        // does not, which is the rule prepareStationArtwork already had.
        val stored = pick(TopPickKind.DISCOVERY_STATION, listOf("https://art/stale.jpg"))
        val out = TopPicks.prepareStations(listOf(stored), timeoutMs = 5_000) {
            Result.success(listOf(Song("no-art", "No art", "Artist", null)))
        }
        assertEquals(emptyList(), out.single().images)
    }
}
