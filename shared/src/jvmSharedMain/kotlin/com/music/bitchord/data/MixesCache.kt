package com.music.bitchord.data

import com.music.bitchord.data.model.KeyedMix
import com.music.bitchord.data.model.ShelfItem
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/**
 * The last "Mixed for you" page this listener was shown, kept on disk.
 *
 * The Radio tab was the only feed with no stored copy of its own: every cold
 * visit drew a skeleton and waited for one YouTube Music browse (two when the
 * app's own language is not English) before a single station tile existed. The
 * page behind it changes slowly — the same handful of named stations, the same
 * moods, refreshed — so last session's is a better first frame than an empty
 * grid, and the live one replaces it when it answers.
 *
 * Keyed by listener: a page fetched for one account (or for nobody) must never
 * be painted for another, so a stored page whose listener no longer matches is
 * discarded rather than shown.
 */
object MixesCache {

    private val json = Json { ignoreUnknownKeys = true }

    /** One mix as it is stored: the card, and the English title it sorts by. */
    @Serializable
    data class Entry(val item: ShelfItem, val englishTitle: String)

    /** What is on disk: whose page it was, when it was fetched, and the mixes. */
    @Serializable
    data class Stored(val listener: String?, val at: Long, val mixes: List<Entry>)

    /**
     * The stored page for [listener], or null when there is none, it is not
     * theirs, or it is older than [maxAgeMs].
     *
     * Never throws: a cache that cannot be read is a cache that is not there.
     */
    fun read(file: File, listener: String?, maxAgeMs: Long = MAX_AGE_MS): List<KeyedMix>? {
        if (!file.isFile) return null
        val stored = runCatching { json.decodeFromString<Stored>(file.readText()) }.getOrNull() ?: return null
        if (stored.listener != listener) return null
        if (System.currentTimeMillis() - stored.at > maxAgeMs) return null
        return stored.mixes.takeIf { it.isNotEmpty() }
            ?.map { KeyedMix(item = it.item, englishTitle = it.englishTitle) }
    }

    /** Writes [mixes] for [listener]. Never throws. */
    fun write(file: File, listener: String?, mixes: List<KeyedMix>) {
        if (mixes.isEmpty()) return
        runCatching {
            val stored = Stored(
                listener = listener,
                at = System.currentTimeMillis(),
                mixes = mixes.map { Entry(item = it.item, englishTitle = it.englishTitle) },
            )
            file.parentFile?.mkdirs()
            // Written beside the real file and moved over it, so a process that
            // dies mid-write cannot leave half a page to be painted next launch.
            val temp = File(file.parentFile, file.name + ".new")
            temp.writeText(json.encodeToString(Stored.serializer(), stored))
            if (!temp.renameTo(file)) {
                file.writeText(temp.readText())
                temp.delete()
            }
        }
    }

    /** How old a stored page may be and still be worth painting. */
    const val MAX_AGE_MS = 12 * 60 * 60 * 1000L
}
