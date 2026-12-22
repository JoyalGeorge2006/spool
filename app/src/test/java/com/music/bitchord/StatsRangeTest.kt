package com.music.bitchord

import com.music.bitchord.data.stats.StatsRange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

/**
 * The windows the stats page offers, against a fixed date.
 *
 * A window is the only thing on that page that can be wrong without looking
 * wrong: a bar chart of the wrong three months is still a bar chart. These
 * check the edges — which month files are read, and which days the one window
 * shorter than a month covers.
 */
class StatsRangeTest {

    private val today = LocalDate.of(2026, 12, 22)

    @Test
    fun weekIsSevenDaysEndingToday() {
        val range = StatsRange.WEEK.dayRange(today)
        assertEquals(LocalDate.of(2026, 12, 16), range?.first)
        assertEquals(today, range?.second)
    }

    @Test
    fun onlyTheWeekIsShorterThanAMonth() {
        StatsRange.values().filter { it != StatsRange.WEEK }.forEach {
            assertNull("$it should be answered from whole months", it.dayRange(today))
        }
    }

    @Test
    fun monthWindowsCoverTheRightMonths() {
        fun covered(range: StatsRange) = listOf(
            YearMonth.of(2026, 6), YearMonth.of(2026, 7), YearMonth.of(2026, 9),
            YearMonth.of(2026, 10), YearMonth.of(2026, 11), YearMonth.of(2026, 12),
            YearMonth.of(2025, 12), YearMonth.of(2025, 11),
        ).filter { range.covers(it, today) }.map { it.toString() }

        assertEquals(listOf("2026-12"), covered(StatsRange.MONTH))
        assertEquals(listOf("2026-10", "2026-11", "2026-12"), covered(StatsRange.THREE_MONTHS))
        assertEquals(
            listOf("2026-07", "2026-09", "2026-10", "2026-11", "2026-12"),
            covered(StatsRange.SIX_MONTHS),
        )
        // Twelve months back from December 2026 is January 2026, so December
        // 2025 is outside it.
        assertFalse(StatsRange.YEAR.covers(YearMonth.of(2025, 12), today))
        assertTrue(StatsRange.YEAR.covers(YearMonth.of(2026, 1), today))
        assertTrue(StatsRange.ALL_TIME.covers(YearMonth.of(2019, 3), today))
    }

    @Test
    fun aMonthWindowNeverReachesIntoTheFuture() {
        StatsRange.values().filter { it != StatsRange.ALL_TIME }.forEach {
            assertFalse("$it must not read a month that has not started", it.covers(YearMonth.of(2027, 1), today))
        }
    }
}
