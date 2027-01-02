package com.music.bitchord.dj

import java.time.Instant
import java.time.ZoneId
import java.util.Locale

/**
 * What he plays at which weekday and hour, counted on the phone.
 *
 * The DJ's strongest signal about the moment is what the listener himself did at this hour on this
 * weekday over the last weeks, and nothing in the app recorded it by hour before this. Two things feed
 * it, both already on the phone: the last play of every track the play history remembers, and every
 * song the DJ itself starts. No network, no key, no permission, and nothing here leaves the device.
 */
class DjMomentBook {

    /** Key: "weekday|hour|artist" for an artist, "weekday|hour|#theme" for a theme. */
    private val counts = HashMap<String, Int>()

    /** Counts one play at [weekday] (1 = Monday) and [hour] (0..23). */
    fun record(weekday: Int, hour: Int, artist: String?, themeKey: String?) {
        if (hour !in 0..23 || weekday !in 1..7) return
        artist?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }?.let { bump(key(weekday, hour, it)) }
        themeKey?.trim()?.takeIf { it.isNotEmpty() }?.let { bump(key(weekday, hour, "#$it")) }
    }

    /** Plays by artist at this weekday and hour. Empty when nothing has been recorded there. */
    fun artists(weekday: Int, hour: Int): Map<String, Int> =
        counts.filterKeys { it.startsWith("$weekday|$hour|") && !it.substringAfterLast('|').startsWith("#") }
            .mapKeys { it.key.substringAfterLast('|') }

    /** Plays by theme key at this weekday and hour. Empty when nothing has been recorded there. */
    fun themes(weekday: Int, hour: Int): Map<String, Int> =
        counts.filterKeys { it.startsWith("$weekday|$hour|#") }
            .mapKeys { it.key.substringAfterLast('#') }

    /** Adds another book's counts to this one, for two readings of the same history. */
    fun merge(other: DjMomentBook) {
        other.counts.forEach { (key, n) -> counts[key] = minOf((counts[key] ?: 0) + n, CAP) }
    }

    fun isEmpty(): Boolean = counts.isEmpty()

    private fun key(weekday: Int, hour: Int, what: String) = "$weekday|$hour|$what"

    private fun bump(key: String) { counts[key] = minOf((counts[key] ?: 0) + 1, CAP) }

    /** One line per entry, so it survives in a preference without a serialization library. */
    fun encode(): String = counts.entries.joinToString("\n") { "${it.key}=${it.value}" }

    companion object {
        private const val CAP = 99

        fun decode(text: String?): DjMomentBook {
            val book = DjMomentBook()
            text?.lineSequence()?.forEach { line ->
                val key = line.substringBeforeLast('=', "")
                val n = line.substringAfterLast('=', "").toIntOrNull() ?: return@forEach
                if (key.count { it == '|' } == 2 && n > 0) book.counts[key] = n
            }
            return book
        }

        /**
         * A book from the last play of every track the history remembers: the phone already knows what
         * he played, and when he last played it. Tracks with no last play are skipped.
         */
        fun fromLastPlays(plays: List<Pair<String, Long>>, zone: ZoneId = ZoneId.systemDefault()): DjMomentBook {
            val book = DjMomentBook()
            plays.forEach { (artist, last) ->
                if (last > 0L) {
                    val at = Instant.ofEpochMilli(last).atZone(zone)
                    book.record(at.dayOfWeek.value, at.hour, artist, null)
                }
            }
            return book
        }
    }
}
