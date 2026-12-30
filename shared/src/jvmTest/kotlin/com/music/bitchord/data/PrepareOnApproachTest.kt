package com.music.bitchord.data

import com.music.bitchord.data.model.TopPick
import com.music.bitchord.data.model.TopPickKind
import com.music.bitchord.data.model.WatchTarget
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * The row prepares the places it can show, not the whole row.
 *
 * Preparing every station at once spent a queue request per card, most of them
 * for places nobody had scrolled to. The row now asks for the cards at rest and
 * for each place as it is approached; a place that has not been asked for must
 * come back exactly as it went in, with nothing published.
 */
class PrepareOnApproachTest {

    private fun row() = listOf(
        TopPick(kind = TopPickKind.PERSONAL_STATION, title = "One", watch = WatchTarget(playlistId = "RDone")),
        TopPick(kind = TopPickKind.DISCOVERY_STATION, title = "Two", watch = WatchTarget(playlistId = "RDtwo")),
        TopPick(kind = TopPickKind.DAILY, title = "Three", watch = WatchTarget(playlistId = "RDthree")),
    )

    @Test
    fun aPlaceThatWasNotAskedForIsNotTouched() = runBlocking {
        val row = row()
        var published = 0

        val prepared = TopPicks.prepareStations(row, keys = emptySet(), onProgress = { published++ })

        assertEquals(row.size, prepared.size)
        row.indices.forEach { index ->
            assertSame(row[index], prepared[index], "place $index must come back as it went in")
        }
        assertEquals(0, published, "nothing was prepared, so the row must not be republished")
    }

    @Test
    fun theKeysNameThePlacesTheRowAskedFor() {
        val row = row()

        assertEquals(
            setOf(TopPicks.stationKey(row[2])),
            TopPicks.prepareKeysFor(row, listOf(2)),
        )
        // A scroll position can name a place the row does not have: past the end
        // while a pass is landing, or before it, at minus one. Neither is a key.
        assertEquals(
            setOf(TopPicks.stationKey(row[0])),
            TopPicks.prepareKeysFor(row, listOf(-1, 0, 99)),
        )
        assertTrue(TopPicks.prepareKeysFor(row, emptyList()).isEmpty())
    }
}
