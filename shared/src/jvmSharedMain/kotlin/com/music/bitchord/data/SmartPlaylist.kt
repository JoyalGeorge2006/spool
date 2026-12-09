package com.music.bitchord.data

/**
 * What a smart playlist knows about one song when its rules are checked.
 * The caller fills it from listening history, likes and downloads; nothing
 * here reads storage, so the rules can be tested on their own.
 */
data class SongFacts(
    val videoId: String,
    val title: String,
    val artist: String,
    /** Times played, 0 when never. */
    val plays: Int = 0,
    /** Epoch millis of the last play, or null when never played. */
    val lastPlayedMs: Long? = null,
    val liked: Boolean = false,
    val downloaded: Boolean = false,
    /** Epoch millis the song first showed up in the library or history, if known. */
    val addedMs: Long? = null,
)

/** One condition of a smart playlist. A song has to meet every rule on the list. */
sealed class SmartRule {
    abstract fun matches(song: SongFacts, nowMs: Long): Boolean

    /** Encoded as `kind` or `kind:argument`, see [SmartPlaylists.encode]. */
    abstract fun encoded(): String

    data object NeverPlayed : SmartRule() {
        override fun matches(song: SongFacts, nowMs: Long) = song.plays == 0 && song.lastPlayedMs == null
        override fun encoded() = "never"
    }

    data object Liked : SmartRule() {
        override fun matches(song: SongFacts, nowMs: Long) = song.liked
        override fun encoded() = "liked"
    }

    data object Downloaded : SmartRule() {
        override fun matches(song: SongFacts, nowMs: Long) = song.downloaded
        override fun encoded() = "downloaded"
    }

    /** Played at least once in the last [days] days. */
    data class PlayedWithin(val days: Int) : SmartRule() {
        override fun matches(song: SongFacts, nowMs: Long) =
            song.lastPlayedMs?.let { it >= nowMs - days * DAY_MS } == true
        override fun encoded() = "within:$days"
    }

    /** Played before, but not in the last [days] days. */
    data class NotPlayedFor(val days: Int) : SmartRule() {
        override fun matches(song: SongFacts, nowMs: Long) =
            song.lastPlayedMs?.let { it < nowMs - days * DAY_MS } == true
        override fun encoded() = "notfor:$days"
    }

    /** Played at least [count] times. */
    data class MinPlays(val count: Int) : SmartRule() {
        override fun matches(song: SongFacts, nowMs: Long) = song.plays >= count
        override fun encoded() = "plays:$count"
    }

    /** The artist name contains [text], ignoring case. */
    data class ArtistContains(val text: String) : SmartRule() {
        override fun matches(song: SongFacts, nowMs: Long) =
            text.isNotBlank() && song.artist.contains(text.trim(), ignoreCase = true)
        override fun encoded() = "artist:" + text.trim().replace("|", " ").replace("\n", " ")
    }

    companion object {
        const val DAY_MS = 24L * 60 * 60 * 1000
    }
}

enum class SmartOrder { MOST_PLAYED, LEAST_RECENT, MOST_RECENT, TITLE }

/** A named set of rules, how to order what matches, and how many songs to keep. */
data class SmartPlaylist(
    val name: String,
    val rules: List<SmartRule>,
    val order: SmartOrder = SmartOrder.MOST_PLAYED,
    val limit: Int = 100,
)

object SmartPlaylists {
    const val MAX_LIMIT = 500

    /**
     * The songs of [playlist] out of [library], in its order and cut to its limit.
     * A playlist with no rules matches nothing, not everything, so an unfinished
     * one never turns into the whole library. [dislikedIds] never appear.
     */
    fun evaluate(
        playlist: SmartPlaylist,
        library: List<SongFacts>,
        nowMs: Long,
        dislikedIds: Set<String> = emptySet(),
    ): List<SongFacts> {
        if (playlist.rules.isEmpty()) return emptyList()
        val matched = library.asSequence()
            .distinctBy { it.videoId }
            .filter { it.videoId !in dislikedIds }
            .filter { song -> playlist.rules.all { it.matches(song, nowMs) } }
            .toList()
        val ordered = when (playlist.order) {
            SmartOrder.MOST_PLAYED -> matched.sortedByDescending { it.plays }
            SmartOrder.LEAST_RECENT -> matched.sortedBy { it.lastPlayedMs ?: Long.MIN_VALUE }
            SmartOrder.MOST_RECENT -> matched.sortedByDescending { it.lastPlayedMs ?: Long.MIN_VALUE }
            SmartOrder.TITLE -> matched.sortedBy { it.title.lowercase() }
        }
        return ordered.take(playlist.limit.coerceIn(1, MAX_LIMIT))
    }

    /** Rules as one line of text for saving: `liked|within:30|artist:rahman`. */
    fun encode(rules: List<SmartRule>): String = rules.joinToString("|") { it.encoded() }

    /** The inverse of [encode]. A part it cannot read is skipped, never guessed at. */
    fun decode(text: String?): List<SmartRule> = text.orEmpty().split('|').mapNotNull { part ->
        val kind = part.substringBefore(':').trim()
        val arg = part.substringAfter(':', "").trim()
        val n = arg.toIntOrNull()?.takeIf { it in 1..36_500 }
        when (kind) {
            "never" -> SmartRule.NeverPlayed
            "liked" -> SmartRule.Liked
            "downloaded" -> SmartRule.Downloaded
            "within" -> n?.let { SmartRule.PlayedWithin(it) }
            "notfor" -> n?.let { SmartRule.NotPlayedFor(it) }
            "plays" -> n?.let { SmartRule.MinPlays(it) }
            "artist" -> arg.takeIf { it.isNotEmpty() }?.let { SmartRule.ArtistContains(it) }
            else -> null
        }
    }
}
