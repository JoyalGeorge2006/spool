package com.music.bitchord.data

import com.music.bitchord.data.model.ArtistPage
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.TopPickKind
import com.music.bitchord.data.model.WatchTarget
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * A build publishes a pass as each artist page lands, so a card fills in its
 * own time instead of waiting for the slowest page. Two rules have to hold on
 * those passes: the release card never paints before all three pages are in,
 * and a place whose page has not answered stays reserved rather than being
 * filled by the artist behind it.
 */
class EarlyArtistPassTest {

    private fun release() = ShelfItem(
        title = "New record",
        subtitle = "2026",
        thumbnailUrl = null,
        videoId = null,
        browseId = "MPREb_new",
    )

    private fun artist(name: String, browseId: String, releases: List<ShelfItem> = emptyList()) = TopPicks.ArtistCard(
        ArtistPage(
            songs = emptyList(),
            moreSongsBrowseId = null,
            sections = releases.takeIf { it.isNotEmpty() }
                ?.let { listOf(HomeShelf(title = "Albums", items = it)) }
                .orEmpty(),
            name = name,
            radio = WatchTarget(playlistId = "RDAT$browseId"),
            shuffle = WatchTarget(playlistId = "RDAT$browseId"),
        ),
        browseId,
    )

    private val slots = listOf(
        TopPicks.Slot(TopPickKind.LATEST_RELEASE),
        TopPicks.Slot(TopPickKind.ARTIST_AND_SIMILAR),
        TopPicks.Slot(TopPickKind.FEATURED_ARTIST),
    )

    @Test
    fun aPassBeforeAllThreePagesHoldsTheReleaseBack() {
        val row = TopPicks.assembleSlots(
            slots,
            listOf(artist("A", "UCa", listOf(release()))),
            releaseAllowed = false,
        )
        assertTrue(row[0].pending, "the release card painted before all three pages were in")
    }

    @Test
    fun theFinishedRowDrawsTheRelease() {
        val row = TopPicks.assembleSlots(slots, listOf(artist("A", "UCa", listOf(release()))))
        assertEquals(TopPickKind.LATEST_RELEASE, row[0].kind)
        assertFalse(row[0].pending)
        assertEquals("New record", row[0].title)
    }

    @Test
    fun aPlaceWithoutItsPageStaysReservedAndTheNextDoesNotSlide() {
        val row = TopPicks.assembleSlots(slots, listOf(null, artist("B", "UCb")))
        assertTrue(row[1].pending, "the first artist place was filled by somebody else")
        assertFalse(row[2].pending, "the featured artist place waited for a card it had")
        assertEquals("B", row[2].artistName)
    }
}
