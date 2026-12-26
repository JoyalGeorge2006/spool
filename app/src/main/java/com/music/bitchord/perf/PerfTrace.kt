package com.music.bitchord.perf

import android.util.Log

/**
 * Timing marks for the two things that have to feel instant: a tap turning into
 * sound, and the player coming up.
 *
 * Nothing here measures itself. A mark is dropped where the work starts and
 * where it is done, and the span between them is one line in logcat:
 *
 *     adb logcat -s SpoolPerf
 *
 * Cheap enough to leave in a release build — a map write and one log line — so
 * the same numbers can be read from his phone as from a debug build. The log
 * tag is the only contract; nothing reads these marks back in code.
 */
object PerfTrace {
    private const val TAG = "SpoolPerf"

    private val marks = HashMap<String, Long>()
    private val logged = HashSet<String>()

    /** Where a span starts, in nanoseconds. Re-marking moves the start. */
    fun mark(name: String) {
        synchronized(marks) { marks[name] = System.nanoTime() }
        Log.i(TAG, "mark $name")
    }

    /** How long ago [from] was marked, as one line. Silent if it never was. */
    fun span(from: String, label: String) {
        val start = synchronized(marks) { marks[from] } ?: return
        val ms = (System.nanoTime() - start) / 1_000_000
        Log.i(TAG, "$label: ${ms}ms after $from")
    }

    /** [span], but only the first time for [key] — for marks a frame repeats. */
    fun once(key: String, from: String, label: String) {
        synchronized(logged) { if (!logged.add(key)) return }
        span(from, label)
    }

    /** Lets the next [once] for these keys log again. */
    fun reset(vararg keys: String) {
        synchronized(logged) { keys.forEach(logged::remove) }
    }
}
