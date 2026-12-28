package com.music.bitchord.data

import java.io.File

/**
 * What the Top Picks build did on this launch, in milliseconds from process
 * start, kept in memory for the diagnostics screen.
 *
 * It exists so the numbers come off the phone that has the problem. Every line
 * is a span with both ends on the same clock: `history 120-780ms` says the read
 * started 120 ms after the process did and ended at 780, so a wait and an
 * overlap are both visible, not just a duration.
 */
object TopPicksDiag {

    /** Enough for a few builds; the screen shows the newest last. */
    private const val MAX_LINES = 400

    private val lock = Any()
    private val lines = ArrayDeque<String>()
    private val startedAt = System.currentTimeMillis()

    /** Milliseconds since this process started. */
    fun offset(now: Long = System.currentTimeMillis()): Long = now - startedAt

    private fun add(line: String) {
        synchronized(lock) {
            lines.addLast(line)
            while (lines.size > MAX_LINES) lines.removeFirst()
        }
    }

    /** One span: [from] and [to] are wall-clock milliseconds, printed as offsets. */
    fun span(name: String, from: Long, to: Long = System.currentTimeMillis(), detail: String = "") {
        val suffix = if (detail.isEmpty()) "" else " $detail"
        add("$name ${offset(from)}-${offset(to)}ms$suffix")
    }

    /** A single moment, for things that have no start worth naming. */
    fun mark(name: String, detail: String = "") {
        val suffix = if (detail.isEmpty()) "" else " $detail"
        add("$name @${offset()}ms$suffix")
    }

    /** Why the saved row was used or skipped. Logged before anything else runs. */
    fun reason(reason: String) = add("saved-row $reason")

    /** The lines, newest last, for the screen and for a bug report. */
    fun text(): String = synchronized(lock) { lines.joinToString("\n") }

    fun clear() = synchronized(lock) { lines.clear() }

    // ---- The one-launch switch ------------------------------------------------

    private const val SKIP_FILE = "skip_top_picks_row_once"

    /**
     * Asks the next launch to ignore the saved row, without clearing app data:
     * clearing data would sign the listener out and change the case being
     * measured. The file is consumed and deleted by the launch that reads it,
     * so a forgotten switch cannot skew a later run.
     */
    fun requestSkipSavedRowOnce(dir: File) {
        runCatching { File(dir, SKIP_FILE).writeText("1") }
    }

    /** True once, on the launch after [requestSkipSavedRowOnce]; then the switch is gone. */
    fun consumeSkipSavedRowOnce(dir: File): Boolean {
        val file = File(dir, SKIP_FILE)
        if (!file.isFile) return false
        val asked = runCatching { file.readText().isNotBlank() }.getOrDefault(false)
        runCatching { file.delete() }
        return asked
    }
}
