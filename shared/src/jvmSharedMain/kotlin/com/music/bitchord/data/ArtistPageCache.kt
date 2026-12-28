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

    /** Outcome of the last look-up, per artist, and the totals since start-up. */
    private val outcomes = HashMap<String, String>()
    private var hits = 0
    private var misses = 0

    /** A page served from disk. */
    const val HIT = "hit"

    /** No file at all: nothing has been kept yet. */
    const val MISS_NONE = "miss:none"

    /** Kept for another account, so not ours to show. */
    const val MISS_ACCOUNT = "miss:account"

    /** The file is there but this artist was never kept. */
    const val MISS_ABSENT = "miss:absent"

    /** Kept, but older than [TTL_MS]. */
    const val MISS_EXPIRED = "miss:expired"

    /** Not read at all: this launch is switched to cold, see [bypassReads]. */
    const val MISS_BYPASSED = "miss:bypassed"

    /**
     * True when this launch reads no page from disk, whatever is kept.
     *
     * The one-launch switch sets it so a switched launch is a true first build
     * - no saved row, no Apple photo snapshot, no artist pages - and every
     * artist stage in the timing log says `miss:bypassed` rather than showing
     * a cost that a cache paid for. Writes still happen: the next normal
     * launch reads what a switched one wrote.
     */
    @Volatile
    private var bypass = false

    /** Skips (or stops skipping) cache reads for the rest of the process. */
    fun bypassReads(on: Boolean = true) {
        bypass = on
    }

    /** Whether this launch is reading nothing from disk. */
    fun isBypassing(): Boolean = bypass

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

    /**
     * The raw browse answer for [browseId], or null when it is not there or is
     * too old.
     *
     * Every call records what it found, per artist and in totals, so a timing
     * log can say which artist stages were served from disk and which paid for
     * a request. Without that a cached run looks like a faster network. See
     * [outcomeFor] and [counts].
     */
    fun raw(browseId: String, now: Long = System.currentTimeMillis()): String? {
        if (bypass) {
            note(browseId, MISS_BYPASSED)
            return null
        }
        val stored = read()
        val entry = stored
            ?.takeIf { it.listener == listener }
            ?.entries
            ?.lastOrNull { it.browseId == browseId }
        val outcome = when {
            stored == null -> MISS_NONE
            stored.listener != listener -> MISS_ACCOUNT
            entry == null -> MISS_ABSENT
            !isFresh(entry.at, now) -> MISS_EXPIRED
            else -> HIT
        }
        note(browseId, outcome)
        return if (outcome == HIT) entry?.json else null
    }

    /** What the last [raw] for [browseId] found: [HIT] or one of the misses. */
    fun outcomeFor(browseId: String): String = synchronized(lock) { outcomes[browseId] ?: "not-asked" }

    /** Hits and misses since the process started, for the timing log's summary line. */
    fun counts(): Counts = synchronized(lock) { Counts(hits, misses) }

    /** A snapshot of the counters, so a build can report what it alone did. */
    data class Counts(val hits: Int = 0, val misses: Int = 0)

    private fun note(browseId: String, outcome: String) {
        synchronized(lock) {
            outcomes[browseId] = outcome
            if (outcome == HIT) hits++ else misses++
        }
    }

    /** Remembers [payload] as the answer for [browseId]. Never throws. */
    fun store(browseId: String, payload: String, now: Long = System.currentTimeMillis()) {
        if (browseId.isBlank() || payload.isBlank()) return
        synchronized(lock) {
            val target = file ?: return
            val existing = read()?.takeIf { it.listener == listener }?.entries.orEmpty()
            val kept = (existing.filter { it.browseId != browseId && isFresh(it.at, now) } + Entry(browseId, now, payload))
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
