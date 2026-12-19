package com.music.bitchord.diagnostics

import android.view.Window
import androidx.metrics.performance.JankStats
import com.music.bitchord.ui.screens.PerfCounters

/**
 * How the Listen page behaves while a finger is on it.
 *
 * Jank is measured from the platform's own frame metrics, not from a stopwatch:
 * every frame the page draws while the list is scrolling is counted, and the
 * ones that took longer than a frame budget are reported. The numbers go into
 * the diagnostics text the listener already knows how to share, in plain lines,
 * because the point is that he can send them without a debugger.
 *
 * It measures one scroll at a time and resets at the start of each, so the text
 * is about the scroll he just did.
 */
object ScrollStats {
    private const val FRAME_MS = 16L
    private const val HALF_SECOND_MS = 32L
    private const val MAX_SAMPLES = 4_096

    private var jankStats: JankStats? = null
    private var label: String? = null
    private var frames = 0
    private var over16 = 0
    private var over32 = 0
    private var worstMs = 0L
    private val samples = ArrayList<Long>(512)

    /** Called once, from the activity, with the window the page draws into. */
    fun attach(window: Window) {
        if (jankStats != null) return
        val stats = JankStats.createAndTrack(window) { frame ->
            if (label == null) return@createAndTrack
            val ms = frame.frameDurationUiNanos / 1_000_000L
            frames++
            if (ms > FRAME_MS) over16++
            if (ms > HALF_SECOND_MS) over32++
            if (ms > worstMs) worstMs = ms
            if (samples.size < MAX_SAMPLES) samples += ms
        }
        // No UI-state tag: the window this counts in is the scroll itself, which
        // is stricter than a screen label - frames outside a scroll are not
        // counted at all.
        jankStats = stats
    }

    /** A scroll has started. */
    fun begin(name: String) {
        label = name
        frames = 0
        over16 = 0
        over32 = 0
        worstMs = 0L
        samples.clear()
        PerfCounters.reset()
    }

    /**
     * The scroll has stopped: write what it measured into the diagnostics.
     * Plain lines, milliseconds, nothing to decode.
     */
    fun end(name: String) {
        if (label == null || label != name) return
        label = null
        if (frames == 0) {
            CrashLog.note('I', "SpoolPerf", "$name scroll: no frames measured", null)
            return
        }
        val sorted = samples.sorted()
        val p95 = if (sorted.isEmpty()) 0L else sorted[((sorted.size * 95) / 100).coerceAtMost(sorted.size - 1)]
        val lines = listOf(
            "$name scroll: $frames frames measured",
            "$name scroll: $over16 frames slower than 16 ms, $over32 slower than 32 ms",
            "$name scroll: slowest frame $worstMs ms, 95% of frames under $p95 ms",
            "$name scroll: ${PerfCounters.coversLearned} covers took their colour, " +
                "${PerfCounters.imageRequests} image requests, ${PerfCounters.rowPublishes} row updates",
        )
        lines.forEach { CrashLog.note('I', "SpoolPerf", it, null) }
    }
}
