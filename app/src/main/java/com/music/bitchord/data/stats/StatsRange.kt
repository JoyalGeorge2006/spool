package com.music.bitchord.data.stats

import java.time.LocalDate
import java.time.YearMonth

/**
 * How far back the Stats page reaches.
 *
 * Deliberately not [ReplayPeriod]. Replay answers "how did this week go" and is
 * calendar-aligned, because a Replay is a period you finish; a stats page is
 * read as "the last seven days", "the last three months", and the chip says so.
 * The two also differ in how much they ask for: Replay offers four windows, this
 * page six, and folding six into Replay's enum would put two chips on the Replay
 * page nobody asked for.
 *
 * ## Why most windows are whole months
 *
 * The store keeps one file per calendar month, so a window that starts on the
 * first of a month is answered exactly from those files. Only [WEEK] is shorter
 * than a month, and that one is answered from the per-day sub-buckets. A
 * rolling "last 30 days" would have to cut a month in half, and the only honest
 * way to do that is the same day-level data — which months written before that
 * data existed do not have. So the windows are the ones the data can answer
 * without estimating anything: seven days, and then whole months.
 */
enum class StatsRange(val chip: String) {
    WEEK("1 week"),
    MONTH("1 month"),
    THREE_MONTHS("3 months"),
    SIX_MONTHS("6 months"),
    YEAR("1 year"),
    ALL_TIME("All time"),
    ;

    /**
     * Whole months back from the current one that the window covers, inclusive.
     * -1 means every month on disk.
     */
    fun monthsBack(): Int = when (this) {
        WEEK -> 0
        MONTH -> 0
        THREE_MONTHS -> 2
        SIX_MONTHS -> 5
        YEAR -> 11
        ALL_TIME -> -1
    }

    /**
     * The days covered, for the one window that is shorter than a month.
     *
     * Seven days ending today, not Monday-to-today: the chip says "1 week", and
     * on a stats page that reads as the last seven days rather than as the
     * calendar week Replay's own "This week" means.
     */
    fun dayRange(today: LocalDate): Pair<LocalDate, LocalDate>? =
        if (this == WEEK) today.minusDays(6) to today else null

    /** Whether [month]'s file is part of this window. */
    fun covers(month: YearMonth, today: LocalDate): Boolean {
        val back = monthsBack()
        if (back < 0) return true
        val newest = YearMonth.from(today)
        val oldest = newest.minusMonths(back.toLong())
        return !month.isBefore(oldest) && !month.isAfter(newest)
    }
}
