package com.music.bitchord.ui

import android.os.Process
import android.os.SystemClock
import android.util.Log

/**
 * Where a launch's time goes, on the process's own clock.
 *
 * Every mark is milliseconds since the process started, so a line read out of
 * logcat lines up with `am start -W`'s TotalTime and with the marks around it:
 * the feed, the row, and each batch of covers as they land.
 *
 * Always on. A mark is one Log call, and a timing you can only take on a debug
 * build is a timing of a build nobody runs.
 */
object SpoolPerf {
    const val TAG = "SpoolPerf"

    private val start = Process.getStartUptimeMillis()

    fun mark(name: String) {
        Log.i(TAG, "${SystemClock.uptimeMillis() - start}ms $name")
    }
}
