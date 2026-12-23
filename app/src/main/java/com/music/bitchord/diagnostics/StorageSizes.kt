package com.music.bitchord.diagnostics

import android.content.Context
import java.io.File
import java.util.Locale

/**
 * What the app's user data is actually made of, folder by folder.
 *
 * The question "why is user data 81 MB" has no single answer in the app's own
 * settings screen, which shows one number for everything. Each folder that
 * number is made of gets a row here, so the answer travels with Copy log
 * instead of needing another build to find out.
 *
 * Sizes are the sum of the files' lengths, not the space they occupy on disk,
 * so they add up to what a file manager reports for the same folders rather
 * than to the system's own block-rounded figure. A folder that does not exist
 * is a zero, not an error: several of these only appear once the feature that
 * writes them has been used.
 */
object StorageSizes {

    /**
     * The folders the app writes, in the order the question listed them.
     *
     * audio_cache lives in noBackupFilesDir rather than filesDir (see
     * AudioCache), and the two system-owned ones, app_webview and databases,
     * sit at the data directory's top level rather than inside files/.
     */
    private val FOLDERS = listOf(
        "audio_cache",
        "image_cache",
        "downloads",
        "offline-hls",
        "listening",
        "diagnostics",
        "innertubex_players",
        "app_webview",
        "databases",
    )

    /** One row per folder: its name and the bytes it holds. */
    fun rows(context: Context): List<Pair<String, Long>> {
        val app = context.applicationContext
        val dataDir = runCatching { File(app.applicationInfo.dataDir) }.getOrNull()
        val roots = listOfNotNull(app.filesDir, app.noBackupFilesDir, app.cacheDir, dataDir).distinct()
        return FOLDERS.map { name ->
            val dirs = roots.map { File(it, name) }.filter { it.isDirectory }
            name to dirs.sumOf { sizeOf(it) }
        }
    }

    /** The rows as the block that goes into the diagnostics report. */
    fun block(context: Context): String = buildString {
        appendLine("storage (app user data, by folder):")
        var total = 0L
        rows(context).forEach { (name, bytes) ->
            total += bytes
            appendLine("  " + name.padEnd(18) + human(bytes))
        }
        appendLine("  " + "total".padEnd(18) + human(total))
    }

    /** Bytes as a person reads them: one decimal at most, never a raw count. */
    fun human(bytes: Long): String = when {
        bytes >= (1L shl 30) -> String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024 * 1024))
        bytes >= (1L shl 20) -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024))
        bytes >= (1L shl 10) -> String.format(Locale.US, "%.0f kB", bytes / 1024.0)
        else -> "$bytes B"
    }

    /** Every file under [dir], summed. A folder that cannot be read counts as nothing. */
    private fun sizeOf(dir: File): Long = runCatching {
        var total = 0L
        dir.walkTopDown().forEach { file -> if (file.isFile) total += file.length() }
        total
    }.getOrDefault(0L)
}
