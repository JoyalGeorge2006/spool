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
     * Writes [entries], newest last, dropping the oldest when there are more
     * than [MAX_ENTRIES]. Never throws.
     */
    fun write(file: File, entries: Map<String, String>) {
        if (entries.isEmpty()) return
        runCatching {
            val kept = entries.entries
                .filter { it.key.isNotBlank() && it.value.isNotBlank() }
                .toList()
                .takeLast(MAX_ENTRIES)
            if (kept.isEmpty()) return
            val stored = Stored(kept.map { Entry(it.key, it.value) }, System.currentTimeMillis())
            file.parentFile?.mkdirs()
            // Written beside the real file and moved over it, so a process that
            // dies mid-write cannot leave half a cache to be read next launch.
            val temp = File(file.parentFile, file.name + ".new")
            temp.writeText(json.encodeToString(Stored.serializer(), stored))
            if (!temp.renameTo(file)) {
                file.writeText(temp.readText())
                temp.delete()
            }
        }
    }
}
