package com.music.bitchord.data

import android.content.Context
import android.util.Log
import java.io.File

/**
 * What the app does before it draws anything, and how long each piece took.
 *
 * The startup path is the one place an ANR can hide with no request behind it,
 * and a log line is no use in a release build: R8 strips android.util.Log and
 * logcat is not readable on a phone in someone's hand. So the marks are written
 * to the app's own external files directory, which a probe can read with adb and
 * no root, and which costs one small file per launch.
 *
 * Labels are milliseconds since the process started, on the same clock as
 * [LoadMarks], so they sit beside cold.start and the cover marks rather than in
 * a second timeline.
 */
object StartupTrace {
    private val marks = java.util.Collections.synchronizedList(mutableListOf<Pair<String, Long>>())

    /** Records [label] at the moment it is reached. Cheap: one clock read and an append. */
    fun mark(label: String) {
        val ms = LoadMarks.since("app.start") ?: 0L
        // A label is a moment, so it is recorded once. One of these marks sits
        // inside a composition, which runs again on every recomposition of that
        // scope, and a startup file repeating the same line answers nothing.
        synchronized(marks) {
            if (marks.any { it.first == label }) return
            marks.add(label to ms)
        }
    }

    /** Writes everything recorded so far, replacing the last launch's file. */
    fun dump(context: Context) {
        runCatching {
            val dir = context.getExternalFilesDir("diag") ?: return
            dir.mkdirs()
            val file = File(dir, "startup.txt")
            val lines = synchronized(marks) { marks.toList() }
            file.writeText(
                buildString {
                    append("process=").append(android.os.Process.myPid()).append('\n')
                    for ((label, ms) in lines) append(label).append('=').append(ms).append("ms\n")
                    // The load measurements, on the same clock and in the same
                    // file: first frame, what the cache painted, how long the
                    // fetch took, when the row composed, when a cover landed.
                    for ((label, ms) in com.music.bitchord.data.LoadMarks.snapshot()) {
                        append("load.").append(label).append('=').append(ms).append("ms\n")
                    }
                },
            )
        }.onFailure { Log.w("SpoolStartup", "dump failed: ${it.message}") }
    }
}
