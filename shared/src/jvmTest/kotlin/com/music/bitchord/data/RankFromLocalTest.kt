package com.music.bitchord.data

import com.music.bitchord.data.model.ArtistRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The row can rank artists before history lands.
 *
 * History is a request; the chart on this device is already in memory. The
 * artist pages are the longest wait in the build, so they are warmed from that
 * ranking while history is still in flight, and the ranking settles onto
 * history's when it arrives. This is the ranking that warm-up uses.
 */
class RankFromLocalTest {

    @Test
    fun thePhonesOwnArtistsRankWithNoHistory() {
        val local = listOf(
            ArtistRef(name = "First", browseId = "UCfirst"),
            ArtistRef(name = "Second", browseId = "UCsecond"),
            ArtistRef(name = "Third", browseId = null),
        )

        val ranked = TopPicks.rankFromLocal(local)

        // The chart order is the ranking: the first artist on it outranks the
        // second. An artist with no channel id has no page to warm, so it is
        // not a place in the row either.
        assertEquals(listOf("First", "Second"), ranked.map { it.name })
        assertTrue(ranked.all { it.name.isNotBlank() }, "a ranking is artists, not empty slots")
    }

    @Test
    fun anEmptyChartRanksNobody() {
        assertEquals(emptyList(), TopPicks.rankFromLocal(emptyList()))
    }
}
