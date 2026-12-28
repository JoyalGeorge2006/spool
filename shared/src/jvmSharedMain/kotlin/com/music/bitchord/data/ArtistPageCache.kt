package com.music.bitchord.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Artist landing pages, kept on disk so a rebuild or a pull-to-refresh does not
 * fetch the same three pages again.
 *
 * A page is a browse response of a few hundred kB and it is what the row's
 * release card and artist cards are built from. The row itself is kept for a
 * day (see [TopPicksFreshness]), but a rebuild - after the day, after a failed
 * build, or when the row lost a card to a timeout - used to pay for every page
 * again even when nothing about the artist had changed.
 *
 * The cache holds the raw browse answer rather than a parsed page: parsing is
 * cheap and the parser's shape changes far more often than the response's.
 * Pages are kept for three days ([TTL_MS]), per listener ([setListener]).
 *
 * Kept per listener: another account's pages are not ours to show, and the file
 * says which account it was written for.
 *
 * Never throws: a cache that cannot be read is a cache that is not there.
 */
object ArtistPageCache {

    /**
     * How long a page may be served from disk.
     *
     * Three days, not one: an artist's landing page changes when they release
     * something, and a release showing up on the row three days late is a fair
     * price for a rebuild never paying for the same three pages. Anything that
     * must be fresh - the row itself - is kept for a day (see
     * [TopPicksFreshness]) and rebuilt from these pages.
     */
    const val TTL_MS: Long = 3L * 24 * 60 * 60 * 1000

    /** How many pages are kept. Three artists a build, plus room to look back. */
    const val MAX_ENTRIES = 24

    private const val TAG = "ArtistPageCache"

    private val json = Json { ignoreUnknownKeys = true }

    @Serializable
    data class Entry(val browseId: String, val at: Long, val json: String)

    @Serializable
    data class Stored(val listener: String?, val entries: List<Entry> = emptyList())

    private val lock = Any()

    @Volatile
    private var file: File? = null

    @Volatile
    private var listener: String? = null

    /** Points the cache at the app's files directory. Called once at start-up. */
    fun attach(file: File) {
        synchronized(lock) { this.file = file }
    }

    /**
     * Which account the pages belong to. A different listener reads nothing:
     * the file is rewritten for the new one on the next store.
     */
    fun setListener(listener: String?) {
        synchronized(lock) { this.listener = listener }
    }

    /** The raw browse answer for [browseId], or null when it is not there or is too old. */
    fun raw(browseId: String, now: Long = System.currentTimeMillis()): String? {
        val stored = read() ?: return null
        if (stored.listener != listener) return null
        val entry = stored.entries.lastOrNull { it.browseId == browseId } ?: return null
        if (!isFresh(entry.at, now)) return null
        return entry.json
    }

    /** Remembers [json] as the answer for [browseId]. Never throws. */
    fun store(browseId: String, json: String, now: Long = System.currentTimeMillis()) {
        if (browseId.isBlank() || json.isBlank()) return
        synchronized(lock) {
            val target = file ?: return
            val existing = read()?.takeIf { it.listener == listener }?.entries.orEmpty()
            val kept = (existing.filter { it.browseId != browseId && isFresh(it.at, now) } + Entry(browseId, now, json))
                .takeLast(MAX_ENTRIES)
            runCatching {
                target.parentFile?.mkdirs()
                val temp = File.createTempFile(target.name, ".new", target.parentFile)
                try {
                    temp.writeText(json.encodeToString(Stored.serializer(), Stored(listener, kept)))
                    if (!temp.renameTo(target)) temp.copyTo(target, overwrite = true)
                } finally {
                    temp.delete()
                }
            }.onFailure { DebugLog.w(TAG, "artist pages not written", it) }
        }
    }

    /** Whether an entry written at [at] may still be served at [now]. */
    fun isFresh(at: Long, now: Long, ttlMs: Long = TTL_MS): Boolean =
        at > 0L && now >= at && now - at < ttlMs

    private fun read(): Stored? {
        val target = file ?: return null
        if (!target.isFile) return null
        return runCatching { json.decodeFromString(Stored.serializer(), target.readText()) }.getOrNull()
    }
}
