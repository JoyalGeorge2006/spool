package com.music.bitchord.data

import com.music.bitchord.data.model.TopPickKind
import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The row's nine places, filled. See [TopPicks.assembleSlots].
 *
 * The point of these is the shape, not the contents: a place keeps its kind and
 * its position whether or not its data has arrived, so a card landing late
 * fills a tile instead of moving the row.
 */
class SlotFillTest {

    private val now = LocalDateTime.of(2026, 12, 28, 9, 0)
    private val slots = TopPicks.daySlots(now)

    @Test
    fun withNoDataEveryPlaceIsStillThereInItsOwnKind() {
        val row = TopPicks.assembleSlots(slots)
        assertEquals(9, row.size)
        assertEquals(slots.map { it.kind }, row.map { it.kind })
    }

    @Test
    fun moodsAreCompleteWithNoDataAndNothingElsePretendsToBe() {
        val row = TopPicks.assembleSlots(slots)
        row.forEachIndexed { index, pick ->
            if (slots[index].kind == TopPickKind.MOOD) {
                assertFalse(pick.pending, "a mood card needs no request")
            } else if (slots[index].kind != TopPickKind.DAILY &&
                slots[index].kind != TopPickKind.FRESH &&
                slots[index].kind != TopPickKind.REPLAY_DAILY &&
                slots[index].kind != TopPickKind.RANDOM_DAILY
            ) {
                assertTrue(pick.pending, "place $index should be reserved, not invented")
            }
        }
    }

    @Test
    fun theSamePlacesComeBackWhenItIsAssembledAgain() {
        val first = TopPicks.assembleSlots(slots)
        val second = TopPicks.assembleSlots(slots)
        assertEquals(first.map { it.kind }, second.map { it.kind })
        assertEquals(first.map { it.pending }, second.map { it.pending })
    }

    @Test
    fun aReservedPlaceCarriesItsOwnKindSoTheFillKnowsWhatToPutThere() {
        val row = TopPicks.assembleSlots(slots)
        row.forEachIndexed { index, pick ->
            if (pick.pending) assertEquals(slots[index].kind, pick.kind)
        }
    }
}
