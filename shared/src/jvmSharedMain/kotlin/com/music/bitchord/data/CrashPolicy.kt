package com.music.bitchord.data

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The rules behind the crash log and safe mode, kept free of Android so they
 * can be tested: when a run of crashes counts as a loop, and how a log file
 * is kept to a bounded size.
 */
object CrashPolicy {
    /** Crashes this close together count as one run. */
    const val WINDOW_MS = 15 * 60_000L

    /** This many crashes inside [WINDOW_MS] switch safe mode on. */
    const val LIMIT = 3

    /** A log file is cut back once it passes this many characters. */
    const val MAX_LOG_CHARS = 200_000

    /** The crashes, from [times], that still fall inside the window ending at [now]. */
    fun recent(times: List<Long>, now: Long): List<Long> =
        times.filter { it in (now - WINDOW_MS)..now }

    /** Three crashes in fifteen minutes: the app starts with the risky extras off. */
    fun safeMode(times: List<Long>, now: Long): Boolean = recent(times, now).size >= LIMIT

    /** [text] kept to its newest half once it is over the limit, cut on a line boundary. */
    fun trimmed(text: String): String {
        if (text.length <= MAX_LOG_CHARS) return text
        val tail = text.takeLast(MAX_LOG_CHARS / 2)
        val cut = tail.indexOf('\n')
        return if (cut >= 0) tail.substring(cut + 1) else tail
    }

    /** One log line: time, level, tag, message. */
    fun line(nowMs: Long, level: Char, tag: String, message: String): String {
        val stamp = SimpleDateFormat("MM-dd HH:mm:ss", Locale.US).format(Date(nowMs))
        return "$stamp $level/$tag: $message\n"
    }

    /** Stored crash times, as one comma-separated string. */
    fun encode(times: List<Long>): String = times.joinToString(",")

    /** The inverse of [encode]; anything unreadable is dropped rather than thrown. */
    fun decode(text: String?): List<Long> =
        text.orEmpty().split(',').mapNotNull { it.trim().toLongOrNull() }
}
