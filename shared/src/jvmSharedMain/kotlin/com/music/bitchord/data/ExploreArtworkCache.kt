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
 * Two limits keep it honest. [MAX_ENTRIES] bounds how much is kept, so a
 * listener who moves between regions cannot grow the file forever; [MAX_AGE_MS]
 * bounds how long one answer stands, so a cover YouTube has since changed is
 * re-asked rather than served for the life of the install. A category with no
 * cover behind it is remembered as a miss (an empty url), which is what stops
 * it being asked about on every visit.
 *
 * Never throws: a cache that cannot be read is a cache that is not there.
 */
object ExploreArtworkCache {

    private val json = Json { ignoreUnknownKeys = true }

    @Serializable
    data class Stored(val entries: List<Entry>, val at: Long)

    /**
     * [at] is when this answer was looked up. Files written before it existed
     * decode as 0, which [read] replaces with the file's own timestamp: the
     * best evidence there is for how old they are.
     */
    @Serializable
    data class Entry(val key: String, val url: String, val at: Long = 0L)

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

    /**
     * How long one cover stands before it is asked for again.
     *
     * Covers are effectively static, but they are not promises: a category whose
     * first playlist is replaced gets a new cover, and an install that never
     * re-asks would show the old one forever. Thirty days is long enough that
     * the cost is one card every few weeks and short enough that a stale cover
     * cannot outlive a release cycle.
     */
    const val MAX_AGE_MS = 30L * 24 * 60 * 60 * 1000

    /** The cache key for one category: the same category in another country is another answer. */
    fun key(region: String, browseId: String, params: String?): String =
        "$region:$browseId:${params.orEmpty()}"

    /**
     * Every cover remembered for [file] that is still inside [MAX_AGE_MS], or
     * nothing when there is no usable file. An empty url is a remembered miss
     * and is kept: it is an answer, just not a picture.
     */
    fun read(file: File, now: Long = System.currentTimeMillis()): Map<String, String> {
        if (!file.isFile) return emptyMap()
        val stored = runCatching { json.decodeFromString<Stored>(file.readText()) }.getOrNull() ?: return emptyMap()
        return stored.entries
            .filter { it.key.isNotBlank() }
            .filter { entry ->
                val at = if (entry.at > 0L) entry.at else stored.at
                at > 0L && now - at <= MAX_AGE_MS
            }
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
     * to what is there or correct a key it already had. An empty url is a
     * remembered miss and merges like any other answer.
     *
     * Writers are serialised, and each one writes through a temp file of its
     * own: two writers sharing one temp name can rename each other's
     * half-written bytes into place, and the loser can put an older snapshot
     * back over a newer one.
     *
     * A file that cannot be read is treated as a file that is not there, and
     * what this session knows is written over it. Never throws.
     */
    fun write(file: File, entries: Map<String, String>, now: Long = System.currentTimeMillis()) {
        if (entries.isEmpty()) return
        synchronized(writeLock) {
            val usable = entries.filter { it.key.isNotBlank() }
            if (usable.isEmpty()) return
            val existing = read(file, now)
            if (file.isFile && existing.isEmpty()) {
                DebugLog.w(TAG, "explore artwork cache unreadable or expired; writing what this session knows (${file.length()} bytes)")
            }
            val merged = LinkedHashMap<String, String>(existing)
            merged.putAll(usable)
            val kept = merged.entries.toList().takeLast(MAX_ENTRIES)
            runCatching {
                val stored = Stored(kept.map { Entry(it.key, it.value, now) }, now)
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
