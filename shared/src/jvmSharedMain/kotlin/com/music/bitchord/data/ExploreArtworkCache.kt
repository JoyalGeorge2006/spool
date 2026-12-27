package com.music.bitchord.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/**
 * The cover each Explore category card last resolved to, kept on disk.
 *
 * A category's cover is not in the moods-and-genres answer. It is borrowed from
 * the first playlist behind the category, and that answer is a full browse page
 * - measured at 1.0 to 3.0 MB for one category, about 2.4 MB typical. Filling
 * the whole grid meant asking for every category on the page: thirty-nine of
 * them, roughly 90 MB, to draw the six cards a phone actually shows, and again
 * after every restart because the shelf cache behind it lives in memory only.
 *
 * What a category resolves to barely changes, and it is a cover, not anything
 * about the listener, so it is worth keeping. A visit then paints every card it
 * has seen before without a request, and only pays for the ones it shows for
 * the first time.
 *
 * Never throws: a cache that cannot be read is a cache that is not there.
 */
object ExploreArtworkCache {

    private val json = Json { ignoreUnknownKeys = true }

    @Serializable
    data class Stored(val entries: List<Entry>, val at: Long)

    @Serializable
    data class Entry(val key: String, val url: String)

    /**
     * How many categories are remembered. The service's own page carries
     * thirty-nine in India and a different set in another country, so this holds
     * several countries' worth before anything is dropped.
     */
    const val MAX_ENTRIES = 512

    /** Logged under its own tag so the request ledger (tag BitChord) stays a ledger. */
    private const val TAG = "ExploreArtwork"

    private const val TEMP_SUFFIX = ".new"

    /** One writer at a time: every write merges with the file it is writing over. */
    private val writeLock = Any()

    /** The cache key for one category: the same category in another country is another answer. */
    fun key(region: String, browseId: String, params: String?): String =
        "$region:$browseId:${params.orEmpty()}"

    /** Every cover remembered for [file], or nothing when there is no usable file. */
    fun read(file: File): Map<String, String> {
        if (!file.isFile) return emptyMap()
        val stored = runCatching { json.decodeFromString<Stored>(file.readText()) }.getOrNull() ?: return emptyMap()
        return stored.entries
            .filter { it.key.isNotBlank() && it.url.isNotBlank() }
            .associate { it.key to it.url }
    }

    /**
     * Writes [entries] into [file], keeping everything the file already holds.
     *
     * A write is not a whole picture of what is known: a caller that has
     * resolved one cover this session hands over one entry, and replacing the
     * file with that would throw away every cover an earlier session
     * remembered - which is what the file is for. The file's entries are read
     * back and merged under [entries], so the only thing a write can do is add
     * to what is there or correct a key it already had.
     *
     * Writers are serialised, and each one writes through a temp file of its
     * own: two writers sharing one temp name can rename each other's
     * half-written bytes into place, and the loser can put an older snapshot
     * back over a newer one.
     *
     * A file that cannot be read is treated as a file that is not there, and
     * what this session knows is written over it. Never throws.
     */
    fun write(file: File, entries: Map<String, String>) {
        if (entries.isEmpty()) return
        synchronized(writeLock) {
            val usable = entries.filter { it.key.isNotBlank() && it.value.isNotBlank() }
            if (usable.isEmpty()) return
            val existing = read(file)
            if (file.isFile && existing.isEmpty()) {
                DebugLog.w(TAG, "explore artwork cache unreadable; writing what this session knows (${file.length()} bytes)")
            }
            val merged = LinkedHashMap<String, String>(existing)
            merged.putAll(usable)
            val kept = merged.entries.toList().takeLast(MAX_ENTRIES)
            runCatching {
                val stored = Stored(kept.map { Entry(it.key, it.value) }, System.currentTimeMillis())
                file.parentFile?.mkdirs()
                val temp = File.createTempFile(file.name, TEMP_SUFFIX, file.parentFile)
                try {
                    temp.writeText(json.encodeToString(Stored.serializer(), stored))
                    // Rename is atomic where the filesystem allows it; where it
                    // does not, the copy holds the same merged content and no
                    // other writer can be between the two while the lock is held.
                    if (!temp.renameTo(file)) temp.copyTo(file, overwrite = true)
                } finally {
                    temp.delete()
                }
            }.onFailure { DebugLog.w(TAG, "explore artwork cache not written", it) }
        }
    }
}
