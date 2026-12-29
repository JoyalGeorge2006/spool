package com.music.bitchord.data

import com.music.bitchord.data.model.TopPick
import com.music.bitchord.data.model.TopPickKind
import com.music.bitchord.data.model.TopPickMood
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * A saved row can carry a mood tile that never got its cover, because a mood's
 * art is only fetched during a build. [TopPicks.moodTilesMissingArt] is what
 * tells the saved-row path to fill it behind the paint.
 */
class MoodArtMissingTest {

    private fun pick(kind: TopPickKind, vararg images: String, pending: Boolean = false) =
        TopPick(kind = kind, title = "t", mood = TopPickMood.CHILL, images = images.toList(), pending = pending)

    @Test
    fun aMoodWithNoCoverIsWaiting() {
        assertTrue(TopPicks.moodTilesMissingArt(listOf(pick(TopPickKind.MOOD))))
    }

    @Test
    fun aMoodWithACoverIsNot() {
        assertFalse(TopPicks.moodTilesMissingArt(listOf(pick(TopPickKind.MOOD, "https://x/cover.jpg"))))
    }

    @Test
    fun aReservedPlaceIsNotAMoodWaiting() {
        assertFalse(TopPicks.moodTilesMissingArt(listOf(pick(TopPickKind.MOOD, pending = true))))
    }

    @Test
    fun anotherKindWithNoCoverIsNotAMood() {
        assertFalse(TopPicks.moodTilesMissingArt(listOf(pick(TopPickKind.DAILY), pick(TopPickKind.FRESH))))
    }

    @Test
    fun oneWaitingMoodIsEnough() {
        assertTrue(
            TopPicks.moodTilesMissingArt(
                listOf(
                    pick(TopPickKind.MOOD, "https://x/one.jpg"),
                    pick(TopPickKind.ARTIST_AND_SIMILAR),
                    pick(TopPickKind.MOOD),
                ),
            ),
        )
    }
}
