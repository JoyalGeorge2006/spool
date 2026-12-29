package com.music.bitchord.ui.screens

import com.music.bitchord.data.model.TopPick
import com.music.bitchord.data.model.TopPickKind
import com.music.bitchord.data.model.TopPickMood
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/**
 * A card in the row is identified by its place, not by what it is showing.
 *
 * The row is published again every time something fills, and a key built from
 * the title changed on each of those passes, so the card was thrown away and
 * rebuilt and its cover request started again. See [topPickKey].
 */
class TopPickKeyTest {

    private fun pick(kind: TopPickKind, title: String, pending: Boolean = false) =
        TopPick(kind = kind, title = title, mood = TopPickMood.CHILL, pending = pending)

    @Test
    fun aPlaceKeepsItsKeyWhenItsCardFills() {
        val reserved = pick(TopPickKind.ARTIST_AND_SIMILAR, "", pending = true)
        val filled = pick(TopPickKind.ARTIST_AND_SIMILAR, "Anuv Jain")

        assertEquals(topPickKey(3, reserved), topPickKey(3, filled))
    }

    @Test
    fun aDifferentPlaceHasADifferentKey() {
        val card = pick(TopPickKind.MOOD, "Chill")

        assertNotEquals(topPickKey(0, card), topPickKey(1, card))
    }

    @Test
    fun aDifferentKindAtTheSamePlaceHasADifferentKey() {
        assertNotEquals(
            topPickKey(2, pick(TopPickKind.DAILY, "Daily")),
            topPickKey(2, pick(TopPickKind.FRESH, "Fresh")),
        )
    }
}
