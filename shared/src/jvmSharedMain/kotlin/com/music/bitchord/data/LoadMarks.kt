package com.music.bitchord.data

import kotlin.time.TimeSource

/**
 * The five load measurements that answer "is the new build faster", and the
 * only place they are written from.
 *
 * One tag, one clock, one line per mark. [kotlin.time.TimeSource.Monotonic] is
 * the clock: it cannot jump with the wall clock, so a mark is a duration and
 * never a timestamp, and nothing here formats a date. Every mark is emitted at
 * most once per process unless a caller asks otherwise, so none of this can
 * turn into logging on a hot path.
 *
 * The app persists these lines in the diagnostics file as well as logcat — see
 * the `TrackLog.echo` installation in `AndroidStreamHooks`, which keeps INFO
 * lines carrying [TAG] — so a build in his hands reports its own numbers
 * without a debugger attached.
 */
object LoadMarks {
    const val TAG = "SpoolLoad"

    private val marks = mutableMapOf<String, TimeSource.Monotonic.ValueTimeMark>()
    private val done = mutableSetOf<String>()

    /**
     * Everything emitted this process, in order. The startup file writes these
     * beside its own marks, so a probe that reads one file gets the whole
     * timeline: first frame, cache painted, fetch, row composed, covers.
     */
    private val emitted = mutableListOf<Pair<String, Long>>()

    /** What has been emitted so far, oldest first. */
    @Synchronized
    fun snapshot(): List<Pair<String, Long>> = emitted.toList()

    /** Starts a measurement under [key]. Cheap: one monotonic read. */
    @Synchronized
    fun begin(key: String) {
        marks[key] = TimeSource.Monotonic.markNow()
    }

    /** Milliseconds since [key] began, without ending it. Null when it never began. */
    @Synchronized
    fun since(key: String): Long? = marks[key]?.elapsedNow()?.inWholeMilliseconds

    /** Ends [key] and emits `label=<ms>ms`, or null when it was never begun. */
    @Synchronized
    fun end(key: String, label: String = key, once: Boolean = true): Long? {
        val mark = marks.remove(key) ?: return null
        val ms = mark.elapsedNow().inWholeMilliseconds
        emit(label, ms, once)
        return ms
    }

    /** Emits a duration measured elsewhere, on the same clock's terms. */
    fun emit(label: String, ms: Long, once: Boolean = true) {
        if (once) {
            val first = synchronized(done) { done.add(label) }
            if (!first) return
        }
        synchronized(emitted) { emitted.add(label to ms) }
        TrackLog.i(TAG, "$label=${ms}ms")
    }

    /**
     * The fifth measurement's other half: a count rather than a duration, for
     * saying how many covers were asked for in a stretch of the page.
     */
    fun count(label: String, value: Int, once: Boolean = true) {
        if (once) {
            val first = synchronized(done) { done.add(label) }
            if (!first) return
        }
        synchronized(emitted) { emitted.add(label to value.toLong()) }
        TrackLog.i(TAG, "$label=$value")
    }

    /**
     * A line of fact rather than a duration: what an endpoint actually
     * returned, recorded on the phone that asked, so a question about an
     * account's own answer is read from the device instead of guessed at from
     * here. Persisted in the diagnostics file the same way a mark is.
     */
    fun note(label: String, detail: String) {
        synchronized(emitted) { emitted.add(label to 0L) }
        TrackLog.i(TAG, if (detail.isEmpty()) label else "$label $detail")
    }

    /** Forgets one measurement, so a repeat of the same action can be timed again. */
    @Synchronized
    fun reset(key: String) {
        marks.remove(key)
        synchronized(done) { done.remove(key) }
    }
}
