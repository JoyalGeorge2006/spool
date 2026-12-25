package com.music.bitchord.data

import android.content.Context
import android.util.Log
import java.io.File

/**
 * What the app's own data directory is made of, written once to the log.
 *
 * Android's Storage page says one number - user data, 81 MB on his phone - and
 * one number cannot tell a working cache from a log nobody trimmed. This walks
 * the directories once, a few milliseconds after the app is up, and writes the
 * size of each part beside the whole. Nothing here deletes or limits anything:
 * it exists so the question "what is it made of" has an answer taken from the
 * phone rather than from a guess about the code.
 */
object StorageReport {
    private const val TAG = "SpoolStorage"

    fun report(context: Context) {
        runCatching {
            val dataDir = File(context.applicationInfo.dataDir)
            val apk = File(context.applicationInfo.sourceDir)
            Log.i(TAG, "apk ${apk.length() / 1024} KB ${apk.name}")
            var total = 0L
            // Depth one is enough to name a culprit: a cache, a database, the
            // WebView profile, downloads. Anything deeper is detail nobody acts on.
            for (child in dataDir.listFiles().orEmpty().sortedBy { it.name }) {
                if (child.name == "lib") continue
                val bytes = sizeOf(child)
                total += bytes
                Log.i(TAG, "data/${child.name} ${bytes / 1024} KB")
                if (child.isDirectory && bytes > 512 * 1024) {
                    for (inner in child.listFiles().orEmpty().sortedBy { it.name }) {
                        Log.i(TAG, "data/${child.name}/${inner.name} ${sizeOf(inner) / 1024} KB")
                    }
                }
            }
            Log.i(TAG, "data total ${total / 1024} KB")
        }.onFailure { Log.w(TAG, "storage report failed: ${it.message}") }
    }

    private fun sizeOf(file: File): Long =
        if (file.isDirectory) file.walkTopDown().filter { it.isFile }.sumOf { it.length() } else file.length()
}
