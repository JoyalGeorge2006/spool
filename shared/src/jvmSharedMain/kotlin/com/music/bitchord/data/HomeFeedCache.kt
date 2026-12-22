package com.music.bitchord.data

import com.music.bitchord.data.model.HomeShelf
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/**
 * The last Home feed this listener was shown, kept on disk.
 *
 * Opening the app used to mean an empty page until one 415 KB browse came back
 * and parsed, on every cold start. The feed behind it changes slowly — the
 * same shelves, refreshed — so the last one is worth painting immediately and
 * replacing when the network answers.
 *
 * Keyed by listener: a feed fetched for one account (or for nobody) must never
 * be painted for another, so a stored feed whose listener no longer matches is
 * discarded rather than shown.
 */
object HomeFeedCache {

    private val json = Json { ignoreUnknownKeys = true }

    /** What is on disk: whose feed it was, when it was fetched, and the shelves. */
    @Serializable
    data class Stored(
        val listener: String?,
        val at: Long,
        val shelves: List<HomeShelf>,
    )

    /**
     * The stored feed for [listener], or null when there is none, it is not
     * theirs, or it is older than [maxAgeMs].
     *
     * Never throws: a cache that cannot be read is a cache that is not there.
     */
    fun read(file: File, listener: String?, maxAgeMs: Long = MAX_AGE_MS): List<HomeShelf>? {
        if (!file.isFile) return null
        val stored = runCatching { json.decodeFromString<Stored>(file.readText()) }.getOrNull() ?: return null
        if (stored.listener != listener) return null
        if (System.currentTimeMillis() - stored.at > maxAgeMs) return null
        return stored.shelves.takeIf { it.isNotEmpty() }
    }

    /** Writes [shelves] for [listener]. Never throws. */
    fun write(file: File, listener: String?, shelves: List<HomeShelf>) {
        if (shelves.isEmpty()) return
        runCatching {
            val stored = Stored(listener, System.currentTimeMillis(), shelves)
            file.parentFile?.mkdirs()
            // Written beside the real file and moved over it, so a process that
            // dies mid-write cannot leave half a feed to be painted next launch.
            val temp = File(file.parentFile, file.name + ".new")
            temp.writeText(json.encodeToString(Stored.serializer(), stored))
            if (!temp.renameTo(file)) {
                file.writeText(temp.readText())
                temp.delete()
            }
        }
    }

    /** How old a stored feed may be and still be worth painting. */
    const val MAX_AGE_MS = 12 * 60 * 60 * 1000L
}
