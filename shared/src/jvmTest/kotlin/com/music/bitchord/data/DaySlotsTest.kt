package com.music.bitchord.data

import com.music.bitchord.data.model.TopPickKind
import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The row's nine places for the day. See [TopPicks.daySlots].
 */
class DaySlotsTest {

    private val morning = LocalDateTime.of(2026, 12, 28, 9, 0)

    @Test
    fun ninePlacesOneForEachPlaceInTheRow() {
        val slots = TopPicks.daySlots(morning)
        assertEquals(9, slots.size)
        assertEquals(TopPickKind.RANDOM_DAILY, slots.last().kind)
    }

    @Test
    fun theMoodsComeFirstSoTheyPaintBeforeAnyRequest() {
        val slots = TopPicks.daySlots(morning)
        assertEquals(TopPickKind.MOOD, slots[0].kind)
        assertEquals(TopPickKind.MOOD, slots[1].kind)
        assertTrue(slots[0].mood != slots[1].mood)
        assertTrue(slots.drop(2).none { it.kind == TopPickKind.MOOD && it.mood == slots[0].mood })
    }

    @Test
    fun theSameDayGivesTheSameRowAllDay() {
        val early = TopPicks.daySlots(LocalDateTime.of(2026, 12, 28, 6, 30))
        val late = TopPicks.daySlots(LocalDateTime.of(2026, 12, 28, 22, 15))
        // The hour's mood changes through the day; the places do not.
        assertEquals(early.drop(1).map { it.kind }, late.drop(1).map { it.kind })
        assertEquals(early.map { it.kind }, late.map { it.kind })
    }

    @Test
    fun aNewDayGivesADifferentOrder() {
        val today = TopPicks.daySlots(LocalDateTime.of(2026, 12, 28, 9, 0))
        val other = (1..7).map { day ->
            TopPicks.daySlots(LocalDateTime.of(2027, 1, day, 9, 0)).drop(2).dropLast(1).map { it.kind }
        }
        assertTrue(other.any { it != today.drop(2).dropLast(1).map { it.kind } })
    }

    @Test
    fun theNinePlacesDoNotDependOnTheHour() {
        // The hour's mood changes through the day by design; the places must
        // not. This is the shape the listener ruled out: a row that is a
        // different row at nine in the evening than it was at nine in the
        // morning. Every hour of one day, and the same answer each time.
        val kinds = (0..23).map { hour ->
            TopPicks.daySlots(LocalDateTime.of(2026, 12, 28, hour, 0)).map { it.kind }
        }
        kinds.forEach { assertEquals(kinds.first(), it) }
    }

    @Test
    fun aMoodIsNeverOnTheRowTwice() {
        (0..23).forEach { hour ->
            val moods = TopPicks.daySlots(LocalDateTime.of(2026, 12, 28, hour, 0))
                .filter { it.kind == TopPickKind.MOOD }
                .mapNotNull { it.mood }
            assertEquals(moods.size, moods.distinct().size, "hour $hour repeated a mood")
        }
    }

    @Test
    fun everyPlaceIsOneTheRowCanDraw() {
        val allowed = setOf(
            TopPickKind.MOOD, TopPickKind.LATEST_RELEASE, TopPickKind.PERSONAL_STATION,
            TopPickKind.NEW_RELEASE_MIX, TopPickKind.DISCOVERY_STATION, TopPickKind.DAILY,
            TopPickKind.FRESH, TopPickKind.REPLAY_DAILY, TopPickKind.ARTIST_AND_SIMILAR,
            TopPickKind.FEATURED_ARTIST, TopPickKind.RANDOM_DAILY,
        )
        TopPicks.daySlots(morning).forEach { assertTrue(it.kind in allowed, "unexpected ${it.kind}") }
    }
}
