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

    // ---- Covers on the row ----------------------------------------------------

    /**
     * The row's covers, as they land: one line per cover saying where the bytes
     * came from, then the first one drawn and the last one *asked for*.
     *
     * The last cover means the last that was actually requested, not the last
     * in the row: covers off screen wait for a scroll and would never arrive,
     * so counting them would leave the line missing on every run.
     *
     * The source matters because the one-launch switch does not empty the image
     * cache: a cover that arrives fast on a switched run may simply have been
     * on the phone already, and without `source=` that number cannot be read.
     */
    private var coverPass = 0
    private val coverAsked = LinkedHashSet<String>()
    private val coverDone = LinkedHashSet<String>()

    /** A cover this row is about to ask for. */
    fun coverRequested(url: String?) {
        if (url.isNullOrBlank()) return
        synchronized(lock) {
            if (coverAsked.isEmpty() && coverDone.isEmpty()) coverPass++
            coverAsked.add(url)
        }
    }

    /**
     * A cover drew: `source` is coil's own memory, disk or network, and [kind]
     * says what the picture is - a card's own art, or an artist's face from
     * Apple. They are fetched from different places and fail differently, so a
     * line that does not say which cannot be read.
     */
    fun coverDrawn(url: String?, source: String, kind: String = ART) {
        if (url.isNullOrBlank()) return
        synchronized(lock) {
            if (coverAsked.isEmpty() && coverDone.isEmpty()) coverPass++
            coverAsked.add(url)
            if (!coverDone.add(url)) return
            val at = offset()
            add("cover #$coverPass ${coverName(url)} kind=$kind source=$source @${at}ms")
            if (coverDone.size == 1) add("cover-first #$coverPass source=$source @${at}ms")
            if (coverDone.containsAll(coverAsked)) {
                add("cover-last #$coverPass covers=${coverDone.size}/${coverAsked.size} source=$source @${at}ms")
                coverAsked.clear()
                coverDone.clear()
            }
        }
    }

    /** A cover gave up: the tile keeps its flat tone rather than a hole. */
    fun coverFailed(url: String?, reason: String, kind: String = ART) {
        if (url.isNullOrBlank()) return
        synchronized(lock) {
            if (coverAsked.isEmpty() && coverDone.isEmpty()) coverPass++
            coverAsked.add(url)
            if (!coverDone.add(url)) return
            val at = offset()
            add("cover #$coverPass ${coverName(url)} kind=$kind failed=$reason @${at}ms")
            if (coverDone.size == 1) add("cover-first #$coverPass failed=$reason @${at}ms")
            if (coverDone.containsAll(coverAsked)) {
                add("cover-last #$coverPass covers=${coverDone.size}/${coverAsked.size} @${at}ms")
                coverAsked.clear()
                coverDone.clear()
            }
        }
    }

    /**
     * A tile with nothing to fetch: the code-drawn stations and dials. Said out
     * loud, so a signed-out run full of drawn tiles does not read as a cover
     * timing that failed to record.
     */
    fun coverNone(card: String, kind: String = ART) {
        synchronized(lock) {
            add("cover none card=$card kind=$kind no-remote-cover @${offset()}ms")
        }
    }

    /** A card's own artwork. */
    const val ART = "art"

    /** An artist's face, from Apple. */
    const val FACE = "face"

    /** Enough of a URL to tell two covers apart in the log. */
    private fun coverName(url: String): String {
        val tail = url.substringAfterLast('/').substringBefore('?')
        return if (tail.length <= 14) tail else tail.takeLast(14)
    }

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
