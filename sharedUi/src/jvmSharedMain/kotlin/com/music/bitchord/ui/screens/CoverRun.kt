package com.music.bitchord.ui.screens

import com.music.bitchord.data.LoadMarks

/**
 * Times one pass of covers on a page: from the first request to the last cover
 * that was asked for being drawn.
 *
 * Two of the five load measurements come from here, because a page's covers are
 * the part a listener actually waits on and the layout finishing means nothing
 * if the artwork is still grey:
 *
 *  - `listen.covers`, the first pass over a page nobody has seen yet.
 *  - `listen.revisit`, a cover asked for again that this process has already
 *    fetched — scrolling back over a row, which is the case the memory cache
 *    exists for.
 *
 * Both are emitted once, through [LoadMarks], so this never logs per cell.
 */
internal class CoverRun {
    private val seen = mutableSetOf<String>()
    private var started = 0
    private var settled = 0
    private var firstPass = false
    private var firstPassDone = false
    private var revisit = false
    private var revisitDone = false
    private var drawnOnce = false

    /** A cover is about to be requested. */
    @Synchronized
    fun request(url: String?) {
        started++
        val known = url != null && !seen.add(url)
        if (known) {
            if (!revisit) {
                revisit = true
                LoadMarks.begin("listen.revisit")
            }
        } else if (!firstPass) {
            firstPass = true
            LoadMarks.begin("listen.covers")
        }
    }

    /**
     * A cover actually drew - the first real picture on the page, which on a
     * cold start is the 64px copy rather than the size the tile draws. Timed
     * from the process start, the same clock the recording was measured on.
     */
    @Synchronized
    fun drawn() {
        if (drawnOnce) return
        drawnOnce = true
        LoadMarks.emit("listen.first-cover", LoadMarks.since("app.start") ?: 0L)
    }

    /** A cover finished: drawn, or failed and settled into its tone. */
    @Synchronized
    fun settled() {
        settled++
        if (revisit && !revisitDone) {
            revisitDone = true
            LoadMarks.end("listen.revisit", "listen.revisit")
        }
        if (firstPass && !firstPassDone && settled >= started) {
            firstPassDone = true
            LoadMarks.end("listen.covers", "listen.covers")
            // The whole grid has settled: every cover asked for is drawn or has
            // given up, which is what "the grid finished filling" means.
            LoadMarks.emit("listen.all-covers", LoadMarks.since("app.start") ?: 0L)
        }
    }
}
