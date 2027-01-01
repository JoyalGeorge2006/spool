package com.music.bitchord.data.stats

import android.content.Context
import android.util.Log
import com.music.bitchord.data.TrackLog
import com.music.bitchord.data.model.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.Locale

/**
 * What this device has listened to, kept on this device.
 *
 * ## Aggregates, not an event log
 *
 * The obvious shape for listening history is a row per play, summed up when
 * something asks. It is also the shape that grows without bound on a phone
 * nobody is going to garbage-collect: a year of ordinary listening is tens of
 * thousands of rows, and every one of them is carried around so that a page
 * almost nobody opens can add them up once.
 *
 * So the addition happens on the way in. A track's total is a counter that goes
 * up while it plays, and reading the Replay is a merge of a handful of already
 * finished sums rather than a pass over history. The cost of that is what any
 * aggregate costs: the raw plays are gone, so a question nobody thought of in
 * advance cannot be answered later. Every question Replay asks is here.
 *
 * ## One file per month
 *
 * Buckets are calendar months in the device's own time zone, one JSON file
 * each. That is what makes "this year" and "all time" the same operation on
 * different numbers of files, and it means the only bucket held in memory is
 * the one being written to — the rest are read, merged and released.
 *
 * A month is also the granularity below which nothing on the Replay page asks a
 * question. Days are still counted, as a total per day inside the bucket, which
 * is enough for "your biggest day" without a file per day to get there.
 *
 * ## Nothing leaves the device
 *
 * There is no upload, no account and no id. [Backup] can write the whole thing
 * out as JSON because the user asked it to, and that is the only way any of this
 * goes anywhere.
 */
object ListeningStats {

    private lateinit var directory: File

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    /**
     * The month being written to, held open between samples.
     *
     * Guarded by its own lock rather than made thread-safe piecewise: a sample
     * touches four maps and two arrays and has to leave them agreeing with each
     * other, and the writer is one coroutine ticking every few seconds, so
     * there is nothing here for finer locking to win.
     */
    private var open: OpenBucket? = null

    private val lock = Any()

    /** Set when [open] has changes not yet on disk. */
    private var dirty = false

    /**
     * Where every write to this folder happens.
     *
     * Its own scope rather than the caller's, because the caller is the
     * playback service and its scope is the main thread. [writeLock] serialises
     * them so a flush and a month rollover cannot be halfway into the same file
     * at once.
     */
    private val writer = CoroutineScope(SupervisorJob() + Dispatchers.IO + com.music.bitchord.data.LoggedCoroutineFailures)
    private val writeLock = Mutex()
    @Volatile private var storageGeneration = 0L
    // Snapshots are registered before a coroutine is scheduled, so a restore
    // can preserve writes that have not acquired writeLock yet.
    private val scheduledSnapshots = LinkedHashMap<String, StoredBucket>()

    /**
     * Bumped by every completed write and every import, so [summary] can tell
     * whether the answer it already has is still the answer.
     */
    @Volatile
    private var version = 0L

    /** The last summary handed out, and what it was computed from. */
    private var cached: Cached? = null

    private class Cached(
        val period: ReplayPeriod,
        val version: Long,
        val facts: Int,
        val day: LocalDate,
        val summary: ReplaySummary,
    )

    /** The last Stats summary handed out, and what it was computed from. */
    private var statsCached: StatsCached? = null

    private class StatsCached(
        val range: StatsRange,
        val version: Long,
        val facts: Int,
        val day: LocalDate,
        val summary: ReplaySummary,
    )

    /**
     * Opens the store, once, whichever thread gets here first.
     *
     * The startup thread opens it as the seventh of ten stores on one lane, and
     * Home's "Jump back in" is built from this record: until that lane reached
     * it, [recent] answered nothing at all, so the one shelf on Home that needs
     * no request had to wait for the history request instead. Home now opens it
     * on its own lane, and this stays cheap for the call that comes second.
     */
    @Synchronized
    fun init(context: Context) {
        if (this::directory.isInitialized) return
        // Written under the lock [recent] answers readiness under, so a reader
        // on another thread cannot see the folder as missing after it was set.
        synchronized(lock) { directory = File(context.filesDir, DIRECTORY) }
        // Opening a month means reading and parsing it, and the first thing to
        // ask for one is the playback sampler — on the main thread, a few
        // seconds into the first track. Done here instead, it has happened long
        // before anything is playing.
        writer.launch { synchronized(lock) { bucketFor(YearMonth.now()) } }
    }

    private val ready: Boolean get() = this::directory.isInitialized

    // ── Writing ─────────────────────────────────────────────────────────────

    /**
     * Adds [playedMs] of [song] to the current month.
     *
     * [countsAsPlay] separates the two things a listener means by "played". The
     * minutes are what actually came out of the speaker and are added on every
     * sample; a *play* is a whole listen and is counted once, by whoever is
     * watching the track rather than here — see [ListeningRecorder], which holds
     * the same threshold the scrobbler uses.
     */
    fun record(song: Song, playedMs: Long, countsAsPlay: Boolean) {
        if (!ready) return
        if (playedMs <= 0 && !countsAsPlay) return
        if (song.videoId.isBlank()) return
        val now = System.currentTimeMillis()
        val at = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault())
        val dayKey = "${at.year}-${"%02d".format(at.monthValue)}-${"%02d".format(at.dayOfMonth)}"
        synchronized(lock) {
            val bucket = bucketFor(YearMonth.from(at))
            val track = bucket.tracks.getOrPut(song.videoId) {
                TrackEntry(
                    id = song.videoId,
                    title = song.title,
                    artist = song.artist,
                    album = song.albumName,
                    albumId = song.albumId,
                    artistId = song.artistId,
                    art = song.thumbnailUrl,
                )
            }
            track.ms += playedMs
            track.last = now
            // Filled in as it becomes known: a track queued from search reaches
            // the player with no album, and the lookup that finds one lands
            // while it is already playing. The entry was created without it.
            if (track.album == null) track.album = song.albumName
            if (track.albumId == null) track.albumId = song.albumId
            if (track.artistId == null) track.artistId = song.artistId
            if (track.art == null) track.art = song.thumbnailUrl
            if (countsAsPlay) track.plays++

            // Day-level sub-bucket for the track.
            val trackDay = bucket.trackDays.computeIfAbsent(dayKey) { DayStats() }
            trackDay.ms += playedMs
            if (countsAsPlay) trackDay.plays++

            // Also populate per-entity days map so weekRange() can read it.
            track.days.computeIfAbsent(dayKey) { DayStats() }.also { d ->
                d.ms += playedMs
                if (countsAsPlay) d.plays++
            }

            // The lead artist, not the credit as a string. A track billed
            // "Cheema Y & Gur Sidhu" is not a third artist who happens to share
            // both their names, and filing it as one is how a chart lists the
            // same person twice — once solo and again in each collaboration —
            // with their listening split between the rows.
            //
            // The *lead* rather than everyone named, which is the reading the
            // rest of the app already makes: a row's artist id points at
            // whoever its page opens, and crediting a feature the same as a
            // headline act puts a guest verse on a chart of what someone
            // listens to.
            primaryArtist(song.artist)?.let { name ->
                // Asked here rather than in the recorder, because here is where
                // the credit has already been reduced to a person: asking about
                // "Cheema Y & Gur Sidhu" gets a picture of nobody and a genre of
                // nothing.
                ArtistFacts.noticed(name)
                val artist = bucket.artists.getOrPut(name.lowercase(Locale.ROOT)) {
                    NameEntry(name = name, art = song.thumbnailUrl)
                }
                artist.ms += playedMs
                if (countsAsPlay) artist.plays++
                if (artist.id == null) artist.id = song.artistId

                // Day-level sub-bucket for the artist.
                val artistDay = bucket.artistDays.computeIfAbsent(dayKey) { DayStats() }
                artistDay.ms += playedMs
                if (countsAsPlay) artistDay.plays++

                // Also populate per-entity days map so weekRange() can read it.
                artist.days.computeIfAbsent(dayKey) { DayStats() }.also { d ->
                    d.ms += playedMs
                    if (countsAsPlay) d.plays++
                }
            }

            song.albumName?.trim()?.takeIf { it.isNotEmpty() }?.let { name ->
                // Keyed on albumId when available (stable across artist-credit
                // variations), falling back to name+artist for local files.
                val key = albumKey(song.albumId, name, song.artist)
                val album = bucket.albums.getOrPut(key) {
                    NameEntry(name = name, sub = song.artist, art = song.thumbnailUrl)
                }
                album.ms += playedMs
                if (countsAsPlay) album.plays++
                if (album.id == null) album.id = song.albumId

                // Day-level sub-bucket for the album.
                val albumDay = bucket.albumDays.computeIfAbsent(dayKey) { DayStats() }
                albumDay.ms += playedMs
                if (countsAsPlay) albumDay.plays++

                // Also populate per-entity days map so weekRange() can read it.
                album.days.computeIfAbsent(dayKey) { DayStats() }.also { d ->
                    d.ms += playedMs
                    if (countsAsPlay) d.plays++
                }
            }

            bucket.hours[at.hour] += playedMs
            // The same sample filed under the day as well as the month, so a
            // seven-day window can draw an hour chart of its own — see
            // [StoredBucket.hourDays].
            bucket.hourDays.computeIfAbsent(dayKey) { MutableList(24) { 0L } }[at.hour] += playedMs
            val day = at.dayOfMonth
            bucket.days[day] = (bucket.days[day] ?: 0L) + playedMs
            dirty = true
        }
    }

    /**
     * Counts a deliberate skip: [song] was heard for a moment and the
     * listener chose to move on before it added up to a play. Minutes and
     * plays are untouched — a skip is not listening, it is the answer to a
     * different question, asked by the taste profile when it shapes a queue.
     */
    fun recordSkip(song: Song) {
        if (!ready) return
        if (song.videoId.isBlank()) return
        synchronized(lock) {
            val bucket = bucketFor(YearMonth.now())
            val track = bucket.tracks.getOrPut(song.videoId) {
                TrackEntry(
                    id = song.videoId,
                    title = song.title,
                    artist = song.artist,
                    album = song.albumName,
                    albumId = song.albumId,
                    artistId = song.artistId,
                    art = song.thumbnailUrl,
                )
            }
            track.skips++
            if (track.album == null) track.album = song.albumName
            if (track.albumId == null) track.albumId = song.albumId
            if (track.artistId == null) track.artistId = song.artistId
            if (track.art == null) track.art = song.thumbnailUrl
            dirty = true
        }
    }

    /**
     * Track id to times skipped, over [period]. Read back the way [summary]
     * reads, so a skip recorded a second ago is already in the answer.
     */
    suspend fun skips(period: ReplayPeriod): Map<String, Int> = withContext(Dispatchers.IO) {
        flushAndAwait()
        val today = LocalDate.now()
        val byId = HashMap<String, Int>()
        months().filter { period.covers(it, today) }.forEach { month ->
            read(month.toString())?.tracks?.forEach { entry ->
                if (entry.skips > 0) byId.merge(entry.id, entry.skips, Int::plus)
            }
        }
        byId
    }

    /**
     * Writes the open month out, if anything has changed.
     *
     * Called on a cadence rather than on every sample: the numbers are worth
     * losing a few seconds of, and a music player has better uses for its disk
     * than re-serialising a month every time a track ticks over.
     */
    fun flush() {
        pending()?.let { (key, snapshot, generation) -> writer.launch { write(key, snapshot, generation) } }
    }

    /** As [flush], for a caller that is about to read back what it wrote. */
    private suspend fun flushAndAwait() {
        pending()?.let { (key, snapshot, generation) -> writer.launch { write(key, snapshot, generation) }.join() }
    }

    /** The open month as bytes-to-be, or null when nothing has changed. */
    private fun pending(): Triple<String, StoredBucket, Long>? {
        if (!ready) return null
        return synchronized(lock) {
            if (!dirty) return null
            val bucket = open ?: return null
            dirty = false
            val snapshot = bucket.snapshot()
            scheduledSnapshots[bucket.key] = snapshot
            Triple(bucket.key, snapshot, storageGeneration)
        }
    }

    /**
     * Serialises a month and swaps it into place.
     *
     * Never on the caller's thread. The caller is the playback service's
     * sampler, which runs on the main thread — see its `reportProgress` — so
     * encoding a month of listening and writing it there was a JSON pass and a
     * file write on the UI thread every thirty seconds of playback, growing
     * with the size of the month.
     *
     * Written aside and renamed, so a kill mid-write leaves the previous
     * month rather than a truncated one.
     */
    private suspend fun write(key: String, snapshot: StoredBucket, generation: Long) = writeLock.withLock {
        if (generation != storageGeneration) {
            // Dropped on purpose, but never silently: a month that stops being
            // written looks exactly like a month nobody listened to, and this
            // is the one place a write can vanish without a trace.
            TrackLog.w(
                TAG,
                "dropped the listening bucket write for $key: generation $generation is no longer $storageGeneration",
            )
            return@withLock
        }
        // An older scheduled flush must not overwrite a newer completed one.
        if (synchronized(lock) { scheduledSnapshots[key] !== snapshot }) return@withLock
        runCatching {
            directory.mkdirs()
            val file = File(directory, "$key.json")
            val temporary = File(directory, "$key.json.tmp")
            temporary.writeText(json.encodeToString(StoredBucket.serializer(), snapshot))
            check(temporary.renameTo(file)) { "Could not replace listening bucket" }
            version++
            synchronized(lock) {
                if (scheduledSnapshots[key] === snapshot) scheduledSnapshots.remove(key)
            }
        }.onFailure { failure ->
            // In Copy log, not only in logcat: a month that cannot be written
            // reads as a month with nothing in it, and he is the only one who
            // can send the line.
            TrackLog.w(TAG, "could not write the listening bucket $key: ${failure.message}", failure)
            Log.w(TAG, "Could not write listening bucket $key", failure)
        }
    }

    /** The bucket for [month], loading or creating it and retiring the last one. */
    private fun bucketFor(month: YearMonth): OpenBucket {
        val key = month.toString()
        open?.takeIf { it.key == key }?.let { return it }
        // The month rolled over mid-session. Whatever the last one still held
        // has to reach disk before it is dropped on the floor.
        open?.let { previous ->
            val stale = previous.snapshot()
            scheduledSnapshots[previous.key] = stale
            val generation = storageGeneration
            writer.launch { write(previous.key, stale, generation) }
        }
        val loaded = read(key) ?: StoredBucket(month = key)
        return OpenBucket.of(key, loaded).also {
            open = it
            prune()
        }
    }

    // ── Reading ─────────────────────────────────────────────────────────────

    /**
     * The newest [limit] tracks this device has played, newest first.
     *
     * Built from this phone's own listening record — the month being written to,
     * and the two before it only when it cannot fill the shelf — so it answers
     * without a request and without waiting on anything. That is what lets
     * Home's "Jump back in" shelf be on screen with the rest of the page instead
     * of arriving after a history fetch and a parse of the history page.
     *
     * What it is not: the account's YouTube Music history. A track played in
     * another client is not in it until the background top-up reads the
     * account's history and the shelf is replaced with that answer.
     */
    suspend fun recent(limit: Int): List<Song> = withContext(Dispatchers.IO) {
        if (limit <= 0) return@withContext emptyList()
        val thisMonth = YearMonth.now()
        fun drawable(entry: TrackEntry) =
            entry.last > 0L && entry.id.isNotBlank() && entry.title.isNotBlank()
        val current = synchronized(lock) {
            // Readiness is answered under the lock [init] writes the folder
            // under: Home opens the store on its own lane now, so this field is
            // written by a thread that is not this one, and reading it as
            // missing would send the shelf back to waiting for the network.
            if (!ready) return@withContext emptyList()
            // The month being written to is opened here if it is not already.
            bucketFor(thisMonth).tracks.values.filter { drawable(it) }
        }
        // Only a month that cannot fill the shelf is worth reading the months
        // before it. A listener with twenty plays this month has all twenty
        // rows in one file, and Home asks for this on every cold start: two
        // files parsed for rows nobody is going to see is the whole cost of
        // asking.
        val entries = if (current.size >= limit) current else {
            current + (1L..2L).flatMap { back ->
                val month = thisMonth.minusMonths(back).toString()
                synchronized(lock) { read(month) }?.tracks.orEmpty()
            }.filter { drawable(it) }
        }
        entries.asSequence()
            .sortedByDescending { it.last }
            .take(limit)
            .map { entry ->
                Song(
                    videoId = entry.id,
                    title = entry.title,
                    artist = entry.artist,
                    thumbnailUrl = entry.art,
                    albumId = entry.albumId,
                    albumName = entry.album,
                )
            }
            .toList()
    }

    /**
     * Every track this device has played, with its counts and its last play: the DJ's pool.
     *
     * Built from the month being written to and the eleven before it, which is as far back as a
     * taste needs to look, and off the main thread like every other read here. The open month's
     * bucket is a map and a stored month's is a list, so both are walked by their entries rather
     * than by a shared field.
     */
    suspend fun heardTracks(): List<TrackEntry> = withContext(Dispatchers.IO) {
        if (!ready) return@withContext emptyList()
        val thisMonth = YearMonth.now()
        val out = LinkedHashMap<String, TrackEntry>()
        fun keep(entry: TrackEntry) {
            if (entry.id.isBlank() || entry.title.isBlank()) return
            out.putIfAbsent(entry.id, entry)
        }
        synchronized(lock) { bucketFor(thisMonth) }.tracks.values.forEach(::keep)
        for (back in 1L..11L) {
            val month = thisMonth.minusMonths(back).toString()
            synchronized(lock) { read(month) }?.tracks?.forEach(::keep)
        }
        out.values.toList()
    }

    /**
     * The Replay for [period], merged off disk.
     *
     * Off the main thread and off the open bucket both: the months it needs are
     * files, and the one being written to is flushed first so that the page
     * agrees with what has just been playing.
     */
    suspend fun summary(period: ReplayPeriod): ReplaySummary = withContext(Dispatchers.IO) {
        flushAndAwait()
        val today = LocalDate.now()
        val facts = ArtistFacts.revision.value
        // Every input to the merge, so the cache cannot be stale: which months
        // are on disk and what is in them ([version]), what is known about the
        // artists in them, which period was asked for, and — because "this
        // month" and "this year" are relative — what day it is. Opening the
        // Library tab asks for this, so it is asked often and usually for an
        // answer that has not changed.
        cached?.takeIf {
            it.period == period && it.version == version && it.facts == facts && it.day == today
        }?.let { return@withContext it.summary }

        val merged = MergedBucket()
        when {
            period.needsDayFilter() -> {
                // Week may span two months: read both, filter by day.
                val range = period.range(today)!!
                months().filter { month ->
                    val start = month.atDay(1)
                    val end = month.atEndOfMonth()
                    !(end < range.first || start > range.second)
                }.forEach { month -> read(month.toString())?.let { bucket -> merged.add(bucket, range) } }
            }
            else -> {
                months().filter { period.covers(it, today) }
                    .forEach { month -> read(month.toString())?.let(merged::add) }
            }
        }
        merged.toSummary(period, today, period.label(today)).also {
            cached = Cached(period, version, facts, today, it)
        }
    }

    /**
     * The Stats page for [range], merged off disk.
     *
     * The same shape as [summary] because it is the same numbers: the page draws
     * the same charts and cards over windows Replay does not offer. Cached apart
     * from it, since the two pages are open at different times and asking one
     * must not throw away the other's answer.
     */
    suspend fun stats(range: StatsRange): ReplaySummary = withContext(Dispatchers.IO) {
        flushAndAwait()
        val today = LocalDate.now()
        val facts = ArtistFacts.revision.value
        statsCached?.takeIf {
            it.range == range && it.version == version && it.facts == facts && it.day == today
        }?.let { return@withContext it.summary }

        val merged = MergedBucket()
        val window = range.dayRange(today)
        if (window != null) {
            // A window shorter than a month may still span two of them.
            months().filter { month ->
                val start = month.atDay(1)
                val end = month.atEndOfMonth()
                !(end < window.first || start > window.second)
            }.forEach { month -> read(month.toString())?.let { merged.add(it, window) } }
        } else {
            months().filter { range.covers(it, today) }
                .forEach { month -> read(month.toString())?.let(merged::add) }
        }
        merged.toSummary(null, today, range.chip).also {
            statsCached = StatsCached(range, version, facts, today, it)
        }
    }

    /** Every month with a file, oldest first. */
    fun months(): List<YearMonth> {
        if (!ready) return emptyList()
        val files = directory.listFiles() ?: return emptyList()
        return files.mapNotNull { file ->
            file.name.removeSuffix(".json").takeIf { it != file.name }
                ?.let { runCatching { YearMonth.parse(it) }.getOrNull() }
        }.sorted()
    }

    /**
     * Milliseconds played on each day of [month], keyed by day of month.
     *
     * Each month file already carries this per-day total (see [StoredBucket.days]),
     * so the heat map reads one small file instead of folding every track's own
     * daily breakdown. Months written before that field existed come back empty,
     * which is the honest answer: day-level history was not kept then.
     */
    suspend fun days(month: YearMonth): Map<Int, Long> = withContext(Dispatchers.IO) {
        if (!ready) return@withContext emptyMap()
        // Flush first, the way [summary] does. The month being listened to
        // lives in memory until a write lands, so reading the file first is how
        // this page showed an empty month for listening that was happening at
        // the time: Replay asks for a summary, which flushes, and the map asked
        // for a file that had not been written yet.
        flushAndAwait()
        read(month.toString())?.days ?: emptyMap()
    }

    /**
     * The busiest single day of the last [weeks] weeks, in minutes.
     *
     * The top of the month map's shade scale. Ranking against the month on
     * screen made every month's best day equally bright, so a quiet month and a
     * heavy one looked the same; a rolling window is what makes the shade mean
     * something across months. Reads at most four month files.
     */
    suspend fun busiestDayMinutes(weeks: Int = 12): Long = withContext(Dispatchers.IO) {
        if (!ready) return@withContext 0L
        val today = LocalDate.now()
        val from = today.minusWeeks(weeks.toLong())
        var best = 0L
        var month = YearMonth.from(from)
        val last = YearMonth.from(today)
        while (!month.isAfter(last)) {
            read(month.toString())?.days?.forEach { (day, ms) ->
                val date = month.atDay(day)
                if (!date.isBefore(from) && !date.isAfter(today)) best = maxOf(best, ms)
            }
            month = month.plusMonths(1)
        }
        best / 60_000L
    }

    private fun read(key: String): StoredBucket? {
        val file = File(directory, "$key.json")
        if (!file.exists()) return null
        return runCatching { json.decodeFromString(StoredBucket.serializer(), file.readText()) }
            .onFailure { Log.w(TAG, "Discarding unreadable listening bucket $key", it) }
            .getOrNull()
    }

    // ── Housekeeping ────────────────────────────────────────────────────────

    /**
     * Keeps the folder to [KEEP_MONTHS] and each bucket to its entry caps.
     *
     * Both are the same bet: what survives is what was actually listened to, so
     * eviction is by time played rather than by recency. A track heard once in
     * passing is the first thing out of a full bucket, and it was never going to
     * appear on any page this data exists to draw.
     */
    private fun prune() {
        val existing = months()
        if (existing.size > KEEP_MONTHS) {
            existing.take(existing.size - KEEP_MONTHS).forEach {
                File(directory, "$it.json").delete()
            }
        }
        val bucket = open ?: return
        bucket.tracks.trimTo(MAX_TRACKS) { it.ms }
        bucket.artists.trimTo(MAX_NAMES) { it.ms }
        bucket.albums.trimTo(MAX_NAMES) { it.ms }
    }

    /**
     * [this] keyed by [key], with anything that lands on the same key added
     * together rather than overwriting.
     *
     * Needed because a key is *recomputed* on load rather than read back from
     * the file — see [NameEntry.key]. Two entries written under different keys
     * by an older build can therefore arrive at the same key now, and the
     * obvious `associateByTo` would silently drop one of their totals.
     */
    private inline fun <T : Any> List<T>.mergedBy(
        into: LinkedHashMap<String, T>,
        key: (T) -> String,
    ): LinkedHashMap<String, T> {
        forEach { entry ->
            val k = key(entry)
            val existing = into[k]
            if (existing == null) {
                into[k] = entry
            } else {
                @Suppress("UNCHECKED_CAST")
                (existing as NameEntry).absorb(entry as NameEntry)
            }
        }
        return into
    }

    private inline fun <K, V> MutableMap<K, V>.trimTo(limit: Int, crossinline weight: (V) -> Long) {
        if (size <= limit) return
        entries.sortedBy { weight(it.value) }
            .take(size - limit)
            .forEach { remove(it.key) }
    }

    // ── Backup ──────────────────────────────────────────────────────────────

    /** Every bucket, for [Backup]. */
    suspend fun exportAll(): List<StoredBucket> {
        if (!ready) return emptyList()
        flushAndAwait()
        return months().mapNotNull { read(it.toString()) }
    }

    /**
     * Replaces everything held with [buckets].
     *
     * A replace rather than a merge, and deliberately so: an import is a restore
     * onto a new device, and two copies of the same month added together would
     * silently double every number on the page with no way to tell afterwards.
     */
    suspend fun importAll(buckets: List<StoredBucket>) = restoreAll(
        buckets,
        Backup.encodeSettings(com.music.bitchord.data.settings.AppSettings.exportPrefs()),
        applySettings = {},
        restoreSettings = { /* This history-only operation never changed settings. */ },
    )

    internal suspend fun restoreAll(
        buckets: List<StoredBucket>,
        settingsBefore: String,
        applySettings: () -> Unit,
        restoreSettings: (String) -> Unit,
    ) = withContext(Dispatchers.IO) {
        check(ready) { "Listening storage is not ready" }
        Backup.validateListening(buckets)
        // Encode before touching live data. Hold the writer lock for the whole
        // swap, and the sample lock while resetting the open month. Queued old
        // flushes carry an epoch and cannot resurrect pre-restore data later.
        val files = buckets.associate { it.month + ".json" to json.encodeToString(StoredBucket.serializer(), it) }
        writeLock.withLock {
            synchronized(lock) {
                val toPreserve = LinkedHashMap(scheduledSnapshots)
                open?.let { toPreserve[it.key] = it.snapshot() }
                toPreserve.forEach { (key, snapshot) ->
                    check(directory.isDirectory || directory.mkdirs()) { "Could not open listening storage" }
                    val target = File(directory, "$key.json")
                    val temp = File(directory, "$key.json.restore-tmp")
                    java.io.FileOutputStream(temp).use { stream ->
                        stream.write(json.encodeToString(StoredBucket.serializer(), snapshot).toByteArray())
                        stream.fd.sync()
                    }
                    check(temp.renameTo(target)) { "Could not preserve unsaved listening" }
                }
                storageGeneration++
                scheduledSnapshots.clear()
                try {
                    RestoreJournal(directory).replace(files, settingsBefore, applySettings, restoreSettings)
                    open = null
                    dirty = false
                } finally {
                    // Failed imports roll back files but must also make readers
                    // recalculate rather than retaining a staged summary.
                    version++
                    cached = null
                }
            }
        }
    }

    // ── Shapes ──────────────────────────────────────────────────────────────

    /**
     * The open month, in mutable form.
     *
     * Apart from [StoredBucket] because the stored shape is a schema and this
     * one is a working set: a counter that goes up thousands of times a session
     * wants to be a `var` in a map, and a file format wants to be immutable and
     * boring.
     */
    private class OpenBucket(
        val key: String,
        val tracks: MutableMap<String, TrackEntry>,
        val artists: MutableMap<String, NameEntry>,
        val albums: MutableMap<String, NameEntry>,
        val hours: LongArray,
        val days: MutableMap<Int, Long>,
        /** Per-day sub-buckets for track/artist/album. Key: "YYYY-MM-DD". */
        val trackDays: MutableMap<String, DayStats> = mutableMapOf(),
        val artistDays: MutableMap<String, DayStats> = mutableMapOf(),
        val albumDays: MutableMap<String, DayStats> = mutableMapOf(),
        /** Per-day hours, 24 entries each. Key: "YYYY-MM-DD". */
        val hourDays: MutableMap<String, MutableList<Long>> = mutableMapOf(),
    ) {
        fun snapshot() = StoredBucket(
            month = key,
            tracks = tracks.values.toList(),
            artists = artists.map { (key, entry) -> entry.copy(key = key) },
            albums = albums.map { (key, entry) -> entry.copy(key = key) },
            hours = hours.toList(),
            days = days.toMap(),
            trackDays = trackDays.mapValues { it.value },
            artistDays = artistDays.mapValues { it.value },
            albumDays = albumDays.mapValues { it.value },
            hourDays = hourDays.mapValues { it.value.toList() },
        )

        companion object {
            fun of(key: String, stored: StoredBucket) = OpenBucket(
                key = key,
                tracks = stored.tracks.associateByTo(LinkedHashMap()) { it.id },
                // Re-keyed on the lead artist, so entries a previous build
                // filed under a whole credit fold into the person on read
                // instead of sitting beside them forever.
                artists = stored.artists
                    .map { it.copy(name = primaryArtist(it.name) ?: it.name) }
                    .mergedBy(LinkedHashMap()) { it.name.lowercase(Locale.ROOT) },
                albums = stored.albums.mergedBy(LinkedHashMap()) { albumKey(it.id, it.name, it.sub.orEmpty()) },
                hours = LongArray(24) { stored.hours.getOrElse(it) { 0L } },
                days = stored.days.toMutableMap(),
                trackDays = stored.trackDays?.toMutableMap() ?: mutableMapOf(),
                artistDays = stored.artistDays?.toMutableMap() ?: mutableMapOf(),
                albumDays = stored.albumDays?.toMutableMap() ?: mutableMapOf(),
                hourDays = stored.hourDays?.mapValuesTo(LinkedHashMap()) { it.value.toMutableList() }
                    ?: mutableMapOf(),
            )
        }
    }

    /** Several months added together, on the way to a [ReplaySummary]. */
    private class MergedBucket {
        val tracks = HashMap<String, TrackEntry>()
        val artists = HashMap<String, NameEntry>()
        val albums = HashMap<String, NameEntry>()
        val hours = LongArray(24)
        val days = HashMap<String, Long>()
        /** Per-day sub-buckets for tracks. Key: "YYYY-MM-DD". */
        val trackDays = HashMap<String, DayStats>()
        /** Per-day sub-buckets for artists. Key: "YYYY-MM-DD". */
        val artistDays = HashMap<String, DayStats>()
        /** Per-day sub-buckets for albums. Key: "YYYY-MM-DD". */
        val albumDays = HashMap<String, DayStats>()
        /** Per-day hours, 24 entries each. Key: "YYYY-MM-DD". */
        val hourDays = HashMap<String, MutableList<Long>>()
        var earliest: String? = null

        fun add(bucket: StoredBucket) {
            bucket.tracks.forEach { entry ->
                tracks.merge(entry.id, entry.copy()) { a, b -> a.also { it.absorb(b) } }
            }
            bucket.artists.forEach { entry ->
                val lead = entry.copy(name = primaryArtist(entry.name) ?: entry.name)
                artists.merge(lead.name.lowercase(Locale.ROOT), lead) { a, b -> a.also { it.absorb(b) } }
            }
            bucket.albums.forEach { entry ->
                val key = albumKey(entry.id, entry.name, entry.sub.orEmpty())
                albums.merge(key, entry.copy()) { a, b -> a.also { it.absorb(b) } }
            }
            repeat(24) { hours[it] += bucket.hours.getOrElse(it) { 0L } }
            bucket.days.forEach { (day, ms) ->
                val date = "${bucket.month}-%02d".format(day)
                days[date] = (days[date] ?: 0L) + ms
            }
            if (earliest == null || bucket.month < earliest!!) earliest = bucket.month
        }

        /** Add all day-level sub-buckets for weekly queries. */
        fun addDaySubs(bucket: StoredBucket) {
            bucket.hourDays?.forEach { (dateStr, hourMs) ->
                val into = hourDays.getOrPut(dateStr) { MutableList(24) { 0L } }
                hourMs.forEachIndexed { hour, ms -> if (hour in 0..23) into[hour] += ms }
            }
            bucket.trackDays?.forEach { (dateStr, stats) ->
                trackDays.merge(dateStr, stats) { a, b -> DayStats(a.ms + b.ms, a.plays + b.plays) }
            }
            bucket.artistDays?.forEach { (dateStr, stats) ->
                artistDays.merge(dateStr, stats) { a, b -> DayStats(a.ms + b.ms, a.plays + b.plays) }
            }
            bucket.albumDays?.forEach { (dateStr, stats) ->
                albumDays.merge(dateStr, stats) { a, b -> DayStats(a.ms + b.ms, a.plays + b.plays) }
            }
        }

        /** Add only the days that fall within [range], keyed as "YYYY-MM-DD". */
        fun add(bucket: StoredBucket, range: Pair<LocalDate, LocalDate>) {
            // Merge entity-level data (tracks/artists/albums) so weekRange() can read them.
            bucket.tracks.forEach { entry ->
                tracks.merge(entry.id, entry.copy()) { a, b -> a.also { it.absorb(b) } }
            }
            bucket.artists.forEach { entry ->
                val lead = entry.copy(name = primaryArtist(entry.name) ?: entry.name)
                artists.merge(lead.name.lowercase(Locale.ROOT), lead) { a, b -> a.also { it.absorb(b) } }
            }
            bucket.albums.forEach { entry ->
                val key = albumKey(entry.id, entry.name, entry.sub.orEmpty())
                albums.merge(key, entry.copy()) { a, b -> a.also { it.absorb(b) } }
            }
            // Merge day-level sub-buckets for the flat days map and cross-month totals.
            addDaySubs(bucket)
            bucket.days.forEach { (day, ms) ->
                val candidate = "${bucket.month}-%02d".format(day)
                val date = runCatching { LocalDate.parse(candidate) }.getOrNull()
                    ?: return@forEach
                if (date >= range.first && date <= range.second) {
                    days[candidate] = (days[candidate] ?: 0L) + ms
                }
            }
            // Hours of the days inside the window, from the per-day copy: the
            // month's own [hours] total cannot be cut down to a week.
            bucket.hourDays?.forEach { (dateStr, hourMs) ->
                val date = runCatching { LocalDate.parse(dateStr) }.getOrNull()
                    ?: return@forEach
                if (date >= range.first && date <= range.second) {
                    hourMs.forEachIndexed { hour, ms -> if (hour in 0..23) hours[hour] += ms }
                }
            }
        }

        /**
         * @param period the Replay period this is for, or null when it was asked
         *   for as a [StatsRange] — the Stats page reads [label] and the numbers,
         *   never the period, and naming one it did not ask for would be a lie
         *   waiting to be read.
         */
        fun toSummary(period: ReplayPeriod?, today: LocalDate, label: String): ReplaySummary {
            // For weekly mode, compute per-entity totals from day-level sub-buckets.
            val weekRange = period?.takeIf { it.needsDayFilter() }?.range(today)

            val rankedSongs = if (weekRange != null) {
                tracks.values
                    .mapNotNull { entry ->
                        val (ms, plays) = entry.weekRange(weekRange)
                        if (ms > 0) entry to (ms to plays) else null
                    }
                    // Songs rank by plays, with minutes as the tie-break: a
                    // track someone put on repeat twenty times is the song of
                    // the year even if one long mix ran longer. Approved with
                    // the Replay soundtrack, and it is what the SONGS card
                    // shows as well as what the clips are chosen from.
                    .sortedWith(compareByDescending<Pair<TrackEntry, Pair<Long, Int>>> { it.second.second }
                        .thenByDescending { it.second.first })
                    .map { (entry, msPlays) ->
                        val (ms, plays) = msPlays
                        RankedSong(
                            song = Song(
                                videoId = entry.id,
                                title = entry.title,
                                artist = entry.artist,
                                thumbnailUrl = entry.art,
                                artistId = entry.artistId,
                                albumId = entry.albumId,
                                albumName = entry.album,
                            ),
                            ms = ms,
                            plays = plays,
                        )
                    }
            } else {
                tracks.values
                    // Plays first, minutes as the tie-break; see the note on
                    // the week-range sort above.
                    .sortedWith(compareByDescending<TrackEntry> { it.plays }.thenByDescending { it.ms })
                    .map {
                        RankedSong(
                            song = Song(
                                videoId = it.id,
                                title = it.title,
                                artist = it.artist,
                                thumbnailUrl = it.art,
                                artistId = it.artistId,
                                albumId = it.albumId,
                                albumName = it.album,
                            ),
                            ms = it.ms,
                            plays = it.plays,
                        )
                    }
            }

            // The artist's own picture and page where one has been found, and
            // the track's sleeve where one hasn't -- see [ArtistFacts]. Resolved
            // here rather than stored in the bucket because it is a fact about
            // the artist, not about the evening they were played on: written
            // into every month it would freeze at whatever was known the first
            // time they came up, and be missing from every month before that.
            val rankedArtists = if (weekRange != null) {
                artists.values
                    .mapNotNull { entry ->
                        val (ms, plays) = entry.weekRange(weekRange)
                        if (ms > 0) entry to (ms to plays) else null
                    }
                    .sortedWith(compareByDescending<Pair<NameEntry, Pair<Long, Int>>> { it.second.first }
                        .thenByDescending { it.second.second })
                    .map { (entry, msPlays) ->
                        val (ms, plays) = msPlays
                        RankedEntry(
                            title = entry.name,
                            subtitle = entry.sub,
                            artworkUrl = ArtistFacts.imageFor(entry.name) ?: entry.art,
                            browseId = entry.id ?: ArtistFacts.browseIdFor(entry.name),
                            ms = ms,
                            plays = plays,
                        )
                    }
            } else {
                artists.values
                    .sortedWith(compareByDescending<NameEntry> { it.ms }.thenByDescending { it.plays })
                    .map {
                        RankedEntry(
                            title = it.name,
                            subtitle = it.sub,
                            artworkUrl = ArtistFacts.imageFor(it.name) ?: it.art,
                            browseId = it.id ?: ArtistFacts.browseIdFor(it.name),
                            ms = it.ms,
                            plays = it.plays,
                        )
                    }
            }

            val rankedAlbums = if (weekRange != null) {
                albums.values
                    .mapNotNull { entry ->
                        val (ms, plays) = entry.weekRange(weekRange)
                        if (ms > 0) entry to (ms to plays) else null
                    }
                    .sortedWith(compareByDescending<Pair<NameEntry, Pair<Long, Int>>> { it.second.first }
                        .thenByDescending { it.second.second })
                    .map { (entry, msPlays) ->
                        val (ms, plays) = msPlays
                        RankedEntry(entry.name, entry.sub, entry.art, entry.id, ms, plays)
                    }
            } else {
                albums.values
                    .sortedWith(compareByDescending<NameEntry> { it.ms }.thenByDescending { it.plays })
                    .map { RankedEntry(it.name, it.sub, it.art, it.id, it.ms, it.plays) }
            }

            // Genres are derived rather than stored — see [ArtistFacts]. An
            // artist with no tag yet simply doesn't vote, which is why this can
            // be an empty list on a page whose other charts are full.
            val genreMs = LinkedHashMap<String, Long>()
            val genrePlays = LinkedHashMap<String, Int>()
            val genreArt = LinkedHashMap<String, String?>()
            rankedArtists.forEach { artist ->
                ArtistFacts.genresFor(artist.title).forEach { genre ->
                    genreMs[genre] = (genreMs[genre] ?: 0L) + artist.ms
                    genrePlays[genre] = (genrePlays[genre] ?: 0) + artist.plays
                    if (genreArt[genre] == null) genreArt[genre] = artist.artworkUrl
                }
            }
            // Anything still missing a picture is asked about now, so opening
            // the page is a second way for these to fill in — the first being
            // playing the music, which is no help to someone who has just
            // installed a build that started collecting them.
            rankedArtists.take(ARTISTS_TO_RESOLVE)
                .filter { it.artworkUrl == null || it.browseId == null }
                .forEach { ArtistFacts.noticed(it.title) }

            val rankedGenres = genreMs.entries
                .sortedByDescending { it.value }
                .map {
                    RankedEntry(
                        title = it.key,
                        subtitle = null,
                        artworkUrl = genreArt[it.key],
                        browseId = null,
                        ms = it.value,
                        plays = genrePlays[it.key] ?: 0,
                    )
                }

            val busiest = days.entries.maxByOrNull { it.value }
            // Listening per weekday, Sunday first: the order the chart draws its
            // letters in (S M T W T F S), and the order a week is read in.
            val weekdayMs = LongArray(7)
            days.forEach { (iso, ms) ->
                val date = runCatching { LocalDate.parse(iso) }.getOrNull() ?: return@forEach
                weekdayMs[date.dayOfWeek.value % 7] += ms
            }
            return ReplaySummary(
                period = period,
                label = label,
                totalMs = rankedSongs.sumOf { it.ms },
                totalPlays = rankedSongs.sumOf { it.plays },
                songs = rankedSongs,
                artists = rankedArtists,
                albums = rankedAlbums,
                genres = rankedGenres,
                hourOfDay = hours.toList(),
                busiestDay = busiest?.key,
                busiestDayMs = busiest?.value ?: 0L,
                distinctSongs = rankedSongs.size,
                distinctArtists = rankedArtists.size,
                distinctAlbums = rankedAlbums.size,
                since = earliest,
                weekdayMs = weekdayMs.toList(),
            )
        }
    }

    /**
     * How an album is filed: uses [albumId] as the primary key when available
     * (stable across different artist-credit strings), falling back to name+artist
     * for local files that have no ID.
     *
     * Joined on a NUL rather than a space, because that is the one character
     * neither half can contain: with a space, "Greatest Hits" by "Vol 2" and
     * "Greatest Hits Vol" by "2" are the same key. Contrived, but the class of
     * bug is not, and a separator that cannot collide costs nothing.
     *
     * Concatenated rather than interpolated so the separator is visible in the
     * source — a NUL inside a template string is an invisible character in the
     * middle of a line, which is exactly how this file spent a while being
     * treated as a binary by every tool that looked at it.
     */
    private fun albumKey(name: String, artist: String): String =
        name.lowercase(Locale.ROOT) + ALBUM_KEY_SEPARATOR + artist.lowercase(Locale.ROOT)

    /** @see albumKey(albumId, name, artist) — overload for keyed lookups. */
    private fun albumKey(albumId: String?, name: String, artist: String): String =
        albumId?.let { it } ?: albumKey(name, artist)

    /** @see albumKey */
    private val ALBUM_KEY_SEPARATOR = Char(UNIT_SEPARATOR).toString()

    /**
     * ASCII 0x1F, which exists for exactly this and cannot occur in a title.
     *
     * Built from its code point rather than written as an escape: a control
     * character spelt out in a string literal is an invisible byte in the
     * middle of a line, and this file spent a while being treated as a binary
     * by every tool that looked at it because of one.
     */
    private const val UNIT_SEPARATOR = 31

    /**
     * The people named on a track's credit.
     *
     * Split conservatively, and on punctuation rather than on words: `,`, `&`,
     * `x` and the feature markers are how every catalogue this app reads joins
     * two artists, while " and " and " with " are as often part of a band's
     * actual name — "Florence and the Machine", "Nick Cave and the Bad Seeds" —
     * so they are left alone. A name is still split wrongly now and then
     * ("Simon & Garfunkel"), which costs one duplicated chart row; not splitting
     * at all costs a row for every collaboration anyone has ever recorded.
     */
    fun primaryArtist(credit: String): String? {
        lastCredit?.let { (raw, name) -> if (raw == credit) return name }
        val name = credit.split(CREDIT_SEPARATORS)
            .firstOrNull { it.isNotBlank() }
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        // Memoised on the last credit seen, because the caller is the playback
        // sampler: it asks about the same string a dozen times a minute for as
        // long as a track is playing, and a regex split per tick is work with a
        // known answer.
        lastCredit = credit to name
        return name
    }

    @Volatile
    private var lastCredit: Pair<String, String?>? = null

    private val CREDIT_SEPARATORS = Regex(
        """\s*,\s*|\s+&\s+|\s+x\s+|\s+feat\.?\s+|\s+ft\.?\s+|\s+featuring\s+""",
        RegexOption.IGNORE_CASE,
    )

    private const val TAG = "BitChordListening"
    private const val DIRECTORY = "listening"

    /** How far down the artist chart a page opening will send lookups for. */
    private const val ARTISTS_TO_RESOLVE = 15

    /** Three years, which is longer than "all time" means to most people. */
    private const val KEEP_MONTHS = 36

    /**
     * Per-month caps. Generous enough that nobody reaches them by listening,
     * tight enough that a bucket stays well under a hundred kilobytes.
     */
    private const val MAX_TRACKS = 600
    private const val MAX_NAMES = 400
}

/** Daily-level listening for a single track or artist. */
@Serializable
public data class DayStats(
    var ms: Long = 0L,
    var plays: Int = 0,
)

/** One track's totals inside a bucket. */
@Serializable
data class TrackEntry(
    val id: String,
    val title: String = "",
    val artist: String = "",
    var album: String? = null,
    var albumId: String? = null,
    var artistId: String? = null,
    var art: String? = null,
    var ms: Long = 0L,
    var plays: Int = 0,
    /**
     * Times the track was deliberately skipped before it counted as a play.
     * The negative signal the taste profile reads; never on the Replay page.
     */
    var skips: Int = 0,
    var last: Long = 0L,
    /** Per-day breakdown for weekly queries. Key: "YYYY-MM-DD". */
    var days: MutableMap<String, DayStats> = mutableMapOf(),
) {
    fun absorb(other: TrackEntry) {
        ms += other.ms
        plays += other.plays
        skips += other.skips
        last = maxOf(last, other.last)
        if (album == null) album = other.album
        if (albumId == null) albumId = other.albumId
        if (artistId == null) artistId = other.artistId
        if (art == null) art = other.art
        // Merge per-day sub-buckets.
        if (other.days.isNotEmpty()) {
            other.days.forEach { (dateKey, stats) ->
                days.computeIfAbsent(dateKey) { DayStats() }.also { existing ->
                    existing.ms += stats.ms
                    existing.plays += stats.plays
                }
            }
        }
    }

    /** Sum ms/plays for days that fall within [range]. Falls back to full totals if .days is empty. */
    fun weekRange(range: Pair<LocalDate, LocalDate>): Pair<Long, Int> {
        var totalMs = 0L
        var totalPlays = 0
        if (days.isNotEmpty()) {
            for ((dateStr, stats) in days) {
                val date = runCatching { LocalDate.parse(dateStr) }.getOrNull() ?: continue
                if (date >= range.first && date <= range.second) {
                    totalMs += stats.ms
                    totalPlays += stats.plays
                }
            }
        } else {
            // Legacy data: .days was never populated — use overall totals.
            return ms to plays
        }
        return totalMs to totalPlays
    }
}

/**
 * One artist's or album's totals.
 *
 * [key] is the map key it was stored under. Written for a reader's benefit and
 * for anything downstream of an export; it is deliberately *not* read back.
 *
 * Reading it was the original design, on the reasoning that a stored key cannot
 * be spelt differently by a later build. What that actually buys is the
 * opposite: an entry keyed by an older build keeps its old key forever, so the
 * same artist ends up in two rows the moment the spelling changes and there is
 * no way back. Recomputing on load means a change heals itself — see
 * [OpenBucket.of] and the merge it does on the way in.
 */
@Serializable
data class NameEntry(
    val name: String = "",
    val sub: String? = null,
    var art: String? = null,
    var id: String? = null,
    var ms: Long = 0L,
    var plays: Int = 0,
    val key: String? = null,
    /** Per-day breakdown for weekly queries. Key: "YYYY-MM-DD". */
    var days: MutableMap<String, DayStats> = mutableMapOf(),
) {
    fun absorb(other: NameEntry) {
        ms += other.ms
        plays += other.plays
        if (art == null) art = other.art
        if (id == null) id = other.id
        // Merge per-day sub-buckets.
        if (other.days.isNotEmpty()) {
            other.days.forEach { (dateKey, stats) ->
                days.computeIfAbsent(dateKey) { DayStats() }.also { existing ->
                    existing.ms += stats.ms
                    existing.plays += stats.plays
                }
            }
        }
    }

    /** Sum ms/plays for days that fall within [range]. Falls back to full totals if .days is empty. */
    fun weekRange(range: Pair<LocalDate, LocalDate>): Pair<Long, Int> {
        var totalMs = 0L
        var totalPlays = 0
        if (days.isNotEmpty()) {
            for ((dateStr, stats) in days) {
                val date = runCatching { LocalDate.parse(dateStr) }.getOrNull() ?: continue
                if (date >= range.first && date <= range.second) {
                    totalMs += stats.ms
                    totalPlays += stats.plays
                }
            }
        } else {
            // Legacy data: .days was never populated — use overall totals.
            return ms to plays
        }
        return totalMs to totalPlays
    }
}

/** One calendar month on disk. */
@Serializable
data class StoredBucket(
    val version: Int = 1,
    val month: String,
    val tracks: List<TrackEntry> = emptyList(),
    val artists: List<NameEntry> = emptyList(),
    val albums: List<NameEntry> = emptyList(),
    /** Milliseconds played per hour of the day, 0..23. */
    val hours: List<Long> = List(24) { 0L },
    /** Milliseconds played per day of the month. */
    val days: Map<Int, Long> = emptyMap(),
    /** Per-day sub-buckets for tracks. Key: "YYYY-MM-DD". */
    val trackDays: Map<String, DayStats>? = null,
    /** Per-day sub-buckets for artists. Key: "YYYY-MM-DD". */
    val artistDays: Map<String, DayStats>? = null,
    /** Per-day sub-buckets for albums. Key: "YYYY-MM-DD". */
    val albumDays: Map<String, DayStats>? = null,
    /**
     * Milliseconds played per hour of the day, per day. Key: "YYYY-MM-DD".
     *
     * [hours] answers "what hours do I listen at" for a whole month and for
     * nothing narrower, and a seven-day window needs the hours of those seven
     * days. Null in months written before this existed, which is why a week's
     * hour chart can be shorter than its month's rather than wrong.
     */
    val hourDays: Map<String, List<Long>>? = null,
)

/** A row on one of the four charts. */
data class RankedEntry(
    val title: String,
    val subtitle: String?,
    val artworkUrl: String?,
    val browseId: String?,
    val ms: Long,
    val plays: Int,
)

/** A song row, which keeps the whole [Song] so tapping it can play it. */
data class RankedSong(val song: Song, val ms: Long, val plays: Int)

/** How far back a Replay reaches. */
enum class ReplayPeriod(val chip: String) {
    THIS_WEEK("This week"),
    THIS_MONTH("This month"),
    THIS_YEAR("This year"),
    ALL_TIME("All time"),
    ;

    /** The inclusive date range this period covers. Null for ALL_TIME. */
    fun range(today: LocalDate): Pair<LocalDate, LocalDate>? = when (this) {
        THIS_WEEK -> {
            val start = today.with(java.time.DayOfWeek.MONDAY)
            start to today
        }
        THIS_MONTH -> {
            val ym = YearMonth.from(today)
            ym.atDay(1) to ym.atEndOfMonth()
        }
        THIS_YEAR -> LocalDate.of(today.year, 1, 1) to LocalDate.of(today.year, 12, 31)
        ALL_TIME -> null
    }

    fun covers(month: YearMonth, today: LocalDate): Boolean = when (this) {
        THIS_WEEK -> {
            val range = month.atDay(1)..month.atEndOfMonth()
            val weekStart = today.with(java.time.DayOfWeek.MONDAY)
            val weekEnd = today
            !(weekEnd < range.start || weekStart > range.endInclusive)
        }
        THIS_MONTH -> month == YearMonth.from(today)
        THIS_YEAR -> month.year == today.year
        ALL_TIME -> true
    }

    /** Whether this period needs day-level filtering (week spans potentially multiple months). */
    fun needsDayFilter(): Boolean = this == THIS_WEEK

    fun label(today: LocalDate): String = when (this) {
        THIS_WEEK -> "This week"
        THIS_MONTH -> YearMonth.from(today).month.name.lowercase(Locale.ROOT)
            .replaceFirstChar { it.uppercase(Locale.ROOT) } + " ${today.year}"
        THIS_YEAR -> today.year.toString()
        ALL_TIME -> "All time"
    }
}

/**
 * Everything the Replay page and the stories draw, worked out once.
 *
 * Deliberately a plain value with the charts already sorted: the stories flip
 * between eight views of the same numbers, and recomputing a ranking per page
 * would put a sort on the swipe.
 */
data class ReplaySummary(
    /** Null when the summary was asked for as a [StatsRange] rather than a period. */
    val period: ReplayPeriod?,
    val label: String,
    val totalMs: Long,
    val totalPlays: Int,
    val songs: List<RankedSong>,
    val artists: List<RankedEntry>,
    val albums: List<RankedEntry>,
    val genres: List<RankedEntry>,
    val hourOfDay: List<Long>,
    /** `YYYY-MM-DD` of the day with the most listening, or null. */
    val busiestDay: String?,
    val busiestDayMs: Long,
    val distinctSongs: Int,
    val distinctArtists: Int,
    val distinctAlbums: Int,
    /** The earliest month with anything in it, `YYYY-MM`. */
    val since: String?,
    /**
     * Milliseconds listened on each weekday, Sunday first, for the last window
     * asked for. Empty on summaries built before this was carried.
     */
    val weekdayMs: List<Long> = emptyList(),
) {
    val minutes: Long get() = totalMs / 60_000
    val hours: Long get() = totalMs / 3_600_000

    /**
     * Whether there is anything at all to draw.
     *
     * One track is enough. There was a minimum here — five minutes, on the
     * reasoning that a chart of two songs is not a chart — and it was wrong in
     * the only way that matters: someone who has just played a couple of songs
     * and gone looking for the page they heard about is told they have not
     * listened to anything, which is both untrue and indistinguishable from the
     * feature being broken. A small Replay is a small Replay, and it grows.
     */
    val isEmpty: Boolean get() = songs.isEmpty()

    /** The hour of the day with the most listening, or null if nothing was. */
    val peakHour: Int? get() = hourOfDay.withIndex()
        .filter { it.value > 0 }
        .maxByOrNull { it.value }
        ?.index
}
