package com.music.bitchord.diagnostics

import com.music.bitchord.data.TrackLog
import kotlin.time.TimeSource

/**
 * The clocks behind "the Downloads page is slow" and "a downloaded track takes
 * a while to start", and the only place those numbers are written from.
 *
 * The page and the play are each measured from the tap, not from the frame
 * after it: the page's listing starts inside the same call the tap makes, so a
 * clock begun anywhere later measures nothing. [kotlin.time.TimeSource.Monotonic]
 * is the clock, so a mark is a duration and never a timestamp.
 *
 * Every line is one `label=value` at INFO under [TAG], which is what the probe
 * in `.github/workflows/spool-downloads-probe.yml` greps out of logcat on a
 * debug build. The labels are counted as well as timed where a count is what
 * makes the time explicable — `downloads.list.stats` is how many files were
 * read to build the page, and it is the number the fix is about.
 *
 * Deliberately separate from the shared load marks in `LoadMarks`: this is the
 * Downloads lane's own set, and nothing here should be the reason two branches
 * cannot be merged.
 */
object OfflineMarks {

    /** What the probe greps for. */
    const val TAG = "SpoolLoad"

    private val marks = mutableMapOf<String, TimeSource.Monotonic.ValueTimeMark>()

    /** Starts a measurement under [key], replacing any earlier one. */
    @Synchronized
    fun begin(key: String) {
        marks[key] = TimeSource.Monotonic.markNow()
    }

    /** Milliseconds since [key] began, without ending it. Null when it never began. */
    @Synchronized
    fun since(key: String): Long? = marks[key]?.elapsedNow()?.inWholeMilliseconds

    /** Ends [key] and emits `[label]=[ms]ms`. Null when it was never begun. */
    @Synchronized
    fun end(key: String, label: String = key): Long? {
        val mark = marks.remove(key) ?: return null
        val ms = mark.elapsedNow().inWholeMilliseconds
        emit(label, ms)
        return ms
    }

    /** Emits a duration measured elsewhere, on the same clock's terms. */
    fun emit(label: String, ms: Long) {
        TrackLog.i(TAG, "$label=${ms}ms")
    }

    /** Emits a count: how many rows, how many file reads, how many items queued. */
    fun count(label: String, value: Int) {
        TrackLog.i(TAG, "$label=$value")
    }
}
