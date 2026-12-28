package com.music.bitchord.data

import com.music.bitchord.data.model.ArtistPage
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.TopPickKind
import com.music.bitchord.data.model.WatchTarget
import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * The row filling in, and the four ways it must not misbehave while it does.
 *
 * A row that moves while its cards land is the one outcome the listener ruled
 * out, so the shape is checked pass by pass rather than only at the end. The
 * rest is what a build that lost something does with it: an empty place is
 * never given somebody else's cover, another account's row is never painted,
 * and a row missing a card is retried on the next open instead of standing for
 * a day.
 */
class TopPicksFillTest {

    private val now = LocalDateTime.of(2026, 12, 28, 9, 0)
    private val slots = TopPicks.daySlots(now)

    private fun artist(name: String, browseId: String) = TopPicks.ArtistCard(
        ArtistPage(
            songs = emptyList(),
            moreSongsBrowseId = null,
            sections = emptyList(),
            name = name,
            radio = WatchTarget(playlistId = "RDAT$browseId"),
            shuffle = WatchTarget(playlistId = "RDAT$browseId"),
        ),
        browseId,
    )

    private fun mix(id: String) = ShelfItem(
        title = id,
        subtitle = "",
        thumbnailUrl = null,
        videoId = null,
        browseId = "VLRDTMAK$id",
    )

    private val mixes = mapOf(
        TopPicks.Mix.SUPERMIX to mix("supermix"),
        TopPicks.Mix.DISCOVER to mix("discover"),
        TopPicks.Mix.NEW_RELEASE to mix("newrelease"),
    )

    private val artists = listOf(artist("First", "UCfirst"), artist("Second", "UCsecond"))
    private val history = listOf(Song("song-1", "A Song", "An Artist", "https://example.test/a.jpg"))

    // ---- The fill ------------------------------------------------------------

    @Test
    fun theSlowFillKeepsEveryPlaceWhereItWas() {
        // The four passes the row publishes, in the order it publishes them:
        // the places and moods, then history, then the artist pages, then the
        // mixes. Nothing but the contents of a place may change.
        val passes = listOf(
            TopPicks.assembleSlots(slots),
            TopPicks.assembleSlots(slots, history = history),
            TopPicks.assembleSlots(slots, artists, history = history),
            TopPicks.assembleSlots(slots, artists, history = history, mixes = mixes),
        )
        passes.forEachIndexed { pass, row ->
            assertEquals(9, row.size, "pass $pass changed the number of places")
            assertEquals(slots.map { it.kind }, row.map { it.kind }, "pass $pass moved a place")
        }
        // And a place that has been filled is never taken back to empty.
        passes.zipWithNext().forEach { (before, after) ->
            before.forEachIndexed { index, pick ->
                if (!pick.pending) assertFalse(after[index].pending, "place $index emptied again")
            }
        }
    }

    @Test
    fun theFillPutsDataInThePlacesThatHoldIt() {
        val row = TopPicks.assembleSlots(slots, artists, history = history, mixes = mixes)
        row.forEachIndexed { index, pick ->
            when (slots[index].kind) {
                // These need nothing but the places themselves.
                TopPickKind.MOOD, TopPickKind.DAILY, TopPickKind.FRESH,
                TopPickKind.REPLAY_DAILY, TopPickKind.RANDOM_DAILY ->
                    assertFalse(pick.pending, "${slots[index].kind} should never be reserved")
                // These are filled by the data in hand.
                TopPickKind.PERSONAL_STATION, TopPickKind.NEW_RELEASE_MIX,
                TopPickKind.DISCOVERY_STATION, TopPickKind.ARTIST_AND_SIMILAR,
                TopPickKind.FEATURED_ARTIST ->
                    assertFalse(pick.pending, "${slots[index].kind} had data and stayed empty")
                // The artist pages here carry no releases, so this one is
                // honestly empty rather than wrong.
                TopPickKind.LATEST_RELEASE -> assertTrue(pick.pending)
            }
        }
    }

    @Test
    fun theOfflineFillIsTheRowWithTheMoodsDrawnAndNothingInvented() {
        val row = TopPicks.assembleSlots(slots)
        assertEquals(9, row.size)
        row.forEachIndexed { index, pick ->
            if (slots[index].kind == TopPickKind.MOOD) {
                assertFalse(pick.pending, "a mood needs no request")
                assertTrue(pick.images.isEmpty(), "a mood with no art is drawn, not borrowed")
            }
        }
        // Nothing off the network means nothing to lend: the row is exactly what
        // the places hold, and no cover appears on a place that is reserved.
        val lent = TopPicks.fillCovers(row, listOf("https://example.test/one.jpg", "https://example.test/two.jpg"))
        lent.forEachIndexed { index, pick ->
            if (row[index].pending) assertTrue(pick.images.isEmpty(), "place $index borrowed a cover it should not")
        }
    }

    @Test
    fun aReservedPlaceNeverTakesSomebodyElsesCover() {
        val row = TopPicks.assembleSlots(slots)
        val pool = (1..6).map { "https://example.test/$it.jpg" }
        val lent = TopPicks.fillCovers(row, pool)
        row.forEachIndexed { index, pick ->
            if (pick.pending) assertEquals(pick.images, lent[index].images, "a reserved place changed")
        }
        // A card that is real and has no art still gets one: that is the point of
        // the borrowing, and it is what keeps the row from drawing holes.
        assertTrue(lent.any { !it.pending && it.images.isNotEmpty() })
    }

    // ---- The saved row -------------------------------------------------------

    @Test
    fun anAccountSwitchNeverPaintsTheOtherAccountsRow() {
        val saved = TopPicks.encode(
            TopPicks.Stored("account-a", "2026-12-28T9", TopPicks.assembleSlots(slots), emptyMap(), TopPicks.ROW_VERSION, 1_000L),
        )
        assertEquals("another-account", TopPicks.diagnose(saved, "account-b"))
        assertEquals("usable", TopPicks.diagnose(saved, "account-a"))
        assertFalse(TopPicksFreshness.belongsTo("account-a", "account-b"))
        assertTrue(TopPicksFreshness.belongsTo("account-a", "account-a"))
    }

    @Test
    fun anIncompleteRowIsRetriedAfterTheBackoffAndAWholeOneIsNot() {
        val savedAt = 1_000_000L
        // Right after it was built, an incomplete row is painted as it is: the
        // open that follows a failure does not pay for the same fan-out again.
        assertFalse(TopPicksFreshness.shouldRebuild(savedAt, savedAt + 30_000L, partial = true))
        // The next open after the backoff tries again.
        assertTrue(TopPicksFreshness.shouldRebuild(savedAt, savedAt + TopPicksFreshness.RETRY_BACKOFF_MS, partial = true))
        // A complete row is not rebuilt for its day.
        assertFalse(TopPicksFreshness.shouldRebuild(savedAt, savedAt + 60L * 60 * 1000, partial = false))
        assertTrue(TopPicksFreshness.shouldRebuild(savedAt, savedAt + TopPicksFreshness.TTL_MS, partial = false))
    }

    @Test
    fun anIncompleteRowIsNeverFreshForTheDay() {
        val savedAt = 1_000_000L
        // A row missing a card lives fifteen minutes, not twenty-four hours.
        assertTrue(TopPicksFreshness.isFresh(savedAt, savedAt + 14L * 60 * 1000, partial = true))
        assertFalse(TopPicksFreshness.isFresh(savedAt, savedAt + 16L * 60 * 1000, partial = true))
        assertTrue(TopPicksFreshness.isFresh(savedAt, savedAt + 60L * 60 * 1000, partial = false))
    }

    @Test
    fun aReservedPlaceSurvivesTheTripThroughTheStore() {
        val row = TopPicks.assembleSlots(slots)
        val read = TopPicks.decode(
            TopPicks.encode(
                TopPicks.Stored("account-a", "2026-12-28T9", row, emptyMap(), TopPicks.ROW_VERSION, 1_000L, partial = true),
            ),
        )
        assertNotNull(read)
        assertEquals(row.map { it.pending }, read.picks.map { it.pending })
        assertEquals(row.map { it.kind }, read.picks.map { it.kind })
        assertTrue(read.partial)
    }

    // ---- What makes a build incomplete ---------------------------------------

    @Test
    fun aBuildThatLostAnArtistPageIsIncomplete() {
        assertTrue(
            TopPicks.incomplete(listOf(null, artist("Second", "UCsecond").page), Result.success(emptyList<Song>()), Result.success(mixes), signedIn = true),
            "a page that did not answer is a card missing from the row",
        )
        assertFalse(
            TopPicks.incomplete(listOf(artist("First", "UCfirst").page), Result.success(emptyList<Song>()), Result.success(mixes), signedIn = true),
            "every page answered",
        )
    }

    @Test
    fun historyAndMixesOnlyCountAgainstASignedInAccount() {
        val failedHistory: Result<List<Song>> = Result.failure(IllegalStateException("no history"))
        val failedMixes: Result<Map<TopPicks.Mix, ShelfItem>> = Result.failure(IllegalStateException("no mixes"))
        val pages = emptyList<ArtistPage>()

        assertTrue(TopPicks.incomplete(pages, failedHistory, Result.success(mixes), signedIn = true))
        assertTrue(TopPicks.incomplete(pages, Result.success(emptyList<Song>()), failedMixes, signedIn = true))
        // Signed out there is no history and no mixes to have: that is the row,
        // not a fault, and rebuilding it would only produce the same row again.
        assertFalse(TopPicks.incomplete(pages, failedHistory, failedMixes, signedIn = false))
    }
}
