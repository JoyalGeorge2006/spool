package com.music.bitchord.data.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/** One Explore tile's cover, and when it was looked up. */
@Serializable
data class MoodArtworkEntry(val url: String, val at: Long)

/**
 * The Explore covers kept between launches.
 *
 * A tile's cover costs a browse of the category behind it — the grid renderer
 * itself is buttons and colours, with no thumbnail anywhere in it — and the
 * answer is the same tomorrow as it is today. Keeping it on disk is what makes
 * the second visit free; the timestamp in each entry is what stops it being
 * kept forever.
 */
object MoodArtworkStore {

    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = MapSerializer(String.serializer(), MoodArtworkEntry.serializer())

    fun encode(entries: Map<String, MoodArtworkEntry>): String = json.encodeToString(serializer, entries)

    /** Whatever could be read back; an unreadable file is an empty cache, never a crash. */
    fun decode(text: String): Map<String, MoodArtworkEntry> =
        runCatching { json.decodeFromString(serializer, text) }.getOrDefault(emptyMap())
}
