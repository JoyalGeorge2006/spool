package com.music.bitchord.dj

import android.content.Context
import android.util.Log
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import com.music.bitchord.data.LikeState
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.dj.voice.OfflineVoice
import com.music.bitchord.data.stats.ArtistFacts
import com.music.bitchord.playback.QueueShuffle
import com.music.bitchord.playback.playSongs
import com.music.bitchord.playback.toMediaItem
import com.music.bitchord.playback.toSong
import com.music.bitchord.playback.toggleShuffle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalTime

/** What the DJ page and The Set show. One object, so every screen reads the same truth. */
data class DjUiState(
    val running: Boolean = false,
    val choosing: Boolean = false,
    val theme: String? = null,
    val request: String = "",
    val songTitle: String? = null,
    val songArtist: String? = null,
    val positionInSet: Int = 0,
    val songsInSet: Int = 0,
    val line: String? = null,
    val canReplay: Boolean = false,
    val voiceReady: Boolean = false,
    val problem: Problem? = null,
    val sourceCount: Int = 0,
    val cards: List<DjSetCard> = emptyList(),
    val upNext: List<DjTrack> = emptyList(),
    val covers: List<String> = emptyList(),
    val heroCovers: List<String> = emptyList(),
    val choosingFrom: Int = 0,
    /** One line for the debug row in settings: pool, theme, and how the set was chosen. */
    val debugLine: String = "",
    /** Why each song of the current set is in it, in order: the debug line's detail. */
    val why: List<String> = emptyList(),
    /** The theme the ask was widened to, when the library could not answer it as asked. Null when nothing was widened. */
    val widenedTo: String? = null,
    /** True once the library has nothing left to make another set from. The set already playing finishes. */
    val endOfFits: Boolean = false,
    /** The last ask named something the library could not answer, and the set that followed is the closest one. */
    val askMissed: Boolean = false,
) {
    /** A set is running or being chosen: what the entry circle and the page both read. */
    val active: Boolean get() = running || choosing

    /** What the mini player's subtitle reads while a set runs. The line itself never goes there. */
    val miniSubtitle: String? get() = if (running) "The DJ: ${theme ?: "set"}" else null

    enum class Problem { NO_LIBRARY, TOO_FEW_SONGS, NO_PLAYER }
}

/**
 * One DJ session, on Spool's own player.
 *
 * Sets are planned one ahead. A set's line is spoken on the transition into its first song, not
 * when the previous set's last song starts, so it falls between songs rather than over one. The
 * listener's queue is snapshotted when a set starts and put back when the DJ stops, because
 * starting a set replaces it. Shuffle is turned off for the session and restored on stop, because
 * a shuffled queue would play the set in the wrong order.
 */
object DjSession {
    private const val TAG = "SpoolDj"

    private const val MIN_SONGS = 4
    private const val BROKEN_SET_SKIPS = 3
    /** A skip this early in a set says the theme was wrong, not the song. */
    private const val EARLY_SKIP_WINDOW_MS = 60_000L
    private const val CHOOSING_FLOOR_MS = 400L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(DjUiState())
    val state: StateFlow<DjUiState> = _state.asStateFlow()

    private var appContext: Context? = null
    private var voice: DjVoice? = null

    private var pool: DjPool.Loaded? = null
    private var planner: DjPlanner? = null
    private var writer: DjWriter? = null

    private var controller: MediaController? = null
    private var listener: Player.Listener? = null

    private val queued = ArrayList<String>()
    private val place = HashMap<String, Pair<Int, Int>>()
    private val setThemes = ArrayList<String>()
    private val setBlocks = ArrayList<DjBlock>()
    /** The line each queued set will speak, by set index; null for a set that says nothing. */
    private val setLines = HashMap<Int, String>()
    /** Sets whose line has already been spoken, so a re-entry never says it twice. */
    private val spokenSets = HashSet<Int>()
    private var setIndex = 0
    private var plannedAhead = false
    private var skipsInARow = 0
    /** When the set now playing began, and what it has cost him: the moment's two live readings. */
    private var setStartedAt = 0L
    private var setSkips = 0
    private var setEarlySkips = 0
    private var setsSinceSpeech = 0
    private var lastLine: String? = null

    /** The listener's queue as it was when the DJ started, and where they were in it. */
    private var snapshot: List<Song>? = null
    private var snapshotIndex = 0
    /** Shuffle was on and the DJ turned it off: it goes back on when the DJ stops. */
    private var shuffleTurnedOff = false

    val on: Boolean get() = _state.value.running || _state.value.choosing

    fun isDjSong(mediaId: String?): Boolean = mediaId != null && mediaId in place

    fun init(context: Context) {
        val app = context.applicationContext
        appContext = app
        val v = voice ?: DjVoice(app).also { voice = it }
        v.setLanguage(AppSettings.djLanguage.value)
        v.setSpeed(AppSettings.djSpeed.value)
        v.init { ready -> _state.value = _state.value.copy(voiceReady = ready) }
        scope.launch {
            AppSettings.djLanguage.collect { tag ->
                v.setLanguage(tag)
                _state.value = _state.value.copy(voiceReady = v.ready)
            }
        }
        scope.launch { AppSettings.djSpeed.collect { v.setSpeed(it) } }
    }

    fun attach(controller: MediaController?) {
        if (this.controller === controller) return
        detach()
        this.controller = controller
        if (controller == null) return
        val l = object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = entered(mediaItem)
        }
        listener = l
        controller.addListener(l)
    }

    fun detach() {
        listener?.let { controller?.removeListener(it) }
        listener = null
        controller = null
    }

    /** Starts a set from a card the DJ offered: its request is already understood. */
    fun startCard(context: Context, request: DjRequest?) {
        start(context, request?.text.orEmpty(), request)
    }

    fun start(context: Context, ask: String?, structured: DjRequest? = null) {
        val app = context.applicationContext
        if (appContext == null) init(app)
        val text = ask?.trim().orEmpty()
        if (_state.value.running) {
            steer(text)
            return
        }
        _state.value = _state.value.copy(choosing = true, problem = null, request = text, theme = null, line = null, choosingFrom = 0)
        val chooseStartedAt = System.currentTimeMillis()
        scope.launch {
            val loaded = withContext(Dispatchers.IO) { runCatching { DjPool.load(app) }.getOrNull() }
            if (loaded == null) {
                fail(DjUiState.Problem.NO_LIBRARY)
                return@launch
            }
            pool = loaded
            if (loaded.tracks.size < MIN_SONGS) {
                _state.value = _state.value.copy(sourceCount = loaded.tracks.size)
                fail(DjUiState.Problem.TOO_FEW_SONGS)
                return@launch
            }
            val now = System.currentTimeMillis()
            val request = structured
                ?: text.takeIf { it.isNotBlank() }?.let { runCatching { DjRequestParser.parse(it, loaded.tracks) }.getOrNull() }
            // An ask the parser could not make anything of used to pass silently and produce an ordinary
            // set, which reads as the DJ ignoring what was typed. Say so instead.
            val askMissed = text.isNotBlank() && request?.understood != true
            planner = DjPlanner(
                loaded.tracks,
                now,
                seed = now,
                blockSize = AppSettings.djSetSize.value,
                request = request,
                genresOf = ArtistFacts::genresFor,
                recently = DjHistory.recent(app),
                recentOrder = DjHistory.recentOrdered(app),
                pastThemes = DjHistory.themes(app),
                pastOpeners = DjHistory.openers(app),
                // What the phone can say about this moment. Anything it cannot say comes back unknown,
                // and the planner then behaves exactly as it did without any of it.
                context = DjContextReader.read(
                    app,
                    elapsed = { setElapsed() },
                    skips = { setSkips },
                    earlySkips = { setEarlySkips },
                ),
            )
            writer = DjWriter(
                AndroidPhrases(app, AppSettings.djLanguage.value),
                AppSettings.djLanguage.value,
                seed = now,
                hour = LocalTime.now().hour,
                nowMs = now,
                artistPlays = { artist ->
                    loaded.tracks.filter { it.leadArtist.equals(artist, true) }
                        .let { ts -> ts.sumOf { it.plays30 } to ts.sumOf { it.plays } }
                        .takeIf { it.second > 0 }
                },
            ).also { it.request = request }

            val hour = LocalTime.now().hour
            val weekend = java.time.LocalDate.now().dayOfWeek.value >= 6
            val shelves = runCatching {
                DjShelves.build(tracks = loaded.tracks, now = now, hour = hour, weekend = weekend, genresOf = ArtistFacts::genresFor).all
            }.getOrDefault(emptyList())
            val heroCovers = loaded.tracks
                .sortedByDescending { it.plays * 2 + it.plays30 * 3 }
                .mapNotNull { it.art?.takeIf(String::isNotBlank) }
                .distinct()
                .take(4)
            _state.value = _state.value.copy(
                sourceCount = loaded.tracks.size,
                cards = shelves,
                choosingFrom = loaded.tracks.size,
                heroCovers = heroCovers,
            )
            val block = planner?.next()
            val elapsed = System.currentTimeMillis() - chooseStartedAt
            if (elapsed < CHOOSING_FLOOR_MS) delay(CHOOSING_FLOOR_MS - elapsed)
            if (block == null) {
                // An artist the library holds nothing of is a miss, not a thin library: the words go up
                // instead of "not enough music", and no set is started at all.
                if (planner?.missedArtist == true) {
                    _state.value = _state.value.copy(
                        choosing = false,
                        running = false,
                        askMissed = true,
                        request = text,
                    )
                } else {
                    fail(DjUiState.Problem.TOO_FEW_SONGS)
                }
                return@launch
            }
            openSet(block)
            // Set after the set opens, so a new set clears the last ask's note instead of inheriting it.
            _state.value = _state.value.copy(askMissed = askMissed)
        }
    }

    /**
     * A new ask mid-set. Only the songs after the one playing are replaced: the song the listener
     * is hearing finishes, and the set they asked for follows it. Nothing is cut off.
     */
    fun steer(text: String) {
        val loaded = pool ?: return
        _state.value = _state.value.copy(choosing = true, request = text, line = null)
        scope.launch {
            val request = text.takeIf { it.isNotBlank() }?.let { runCatching { DjRequestParser.parse(it, loaded.tracks) }.getOrNull() }
            val askMissed = text.isNotBlank() && request?.understood != true
            planner?.setRequest(request)
            writer?.request = request
            // No controller means there is nothing to put the new songs into. Before, this returned with
            // choosing still true, so the page sat in a choosing state for ever and nothing else happened.
            val c = controller
            if (c == null) {
                _state.value = _state.value.copy(choosing = false, askMissed = askMissed)
                return@launch
            }
            cutAfterCurrent(c)
            val block = planner?.next()
            if (block == null) {
                _state.value = _state.value.copy(choosing = false)
                return@launch
            }
            val pieces = block.tracks.mapNotNull { t -> loaded.songs[t.id] }
            if (pieces.isEmpty()) {
                _state.value = _state.value.copy(choosing = false)
                return@launch
            }
            val line = writer?.opening(LocalTime.now().hour, block, request, planner?.relaxed == true).orEmpty()
            appendSet(block, pieces, line, cutTo = true, seek = false)
            _state.value = _state.value.copy(
                choosing = false,
                theme = label(block.theme),
                // A steered set can be widened too; the bar should say so here as well as at the start.
                widenedTo = if (planner?.relaxed == true) label(block.theme) else null,
                askMissed = askMissed,
            )
        }
    }

    /** Ends the DJ: the voice stops, and the listener's own queue and shuffle come back. */
    fun stop() {
        voice?.stop()
        val c = controller
        listener?.let { c?.removeListener(it) }
        listener = null
        val restore = snapshot
        val at = snapshotIndex
        snapshot = null
        queued.clear()
        place.clear()
        setThemes.clear()
        setBlocks.clear()
        setLines.clear()
        spokenSets.clear()
        plannedAhead = false
        _state.value = DjUiState(
            voiceReady = voice?.ready == true,
            sourceCount = pool?.tracks?.size ?: _state.value.sourceCount,
            heroCovers = _state.value.heroCovers,
        )
        if (c != null) {
            scope.launch {
                if (shuffleTurnedOff && !QueueShuffle.enabled.value) runCatching { c.toggleShuffle() }
                shuffleTurnedOff = false
                // The queue the listener had before the DJ took it.
                if (restore != null && restore.isNotEmpty()) {
                    runCatching { c.playSongs(restore, at.coerceIn(0, restore.lastIndex)) }
                }
            }
        } else {
            shuffleTurnedOff = false
        }
    }

    /** How long the set now playing has run, or null before one has started. */
    private fun setElapsed(): Long? =
        if (setStartedAt <= 0L) null else (System.currentTimeMillis() - setStartedAt).coerceAtLeast(0L)

    fun more() {
        val track = currentTrack() ?: return
        planner?.more(track)
    }

    fun less() {
        val track = currentTrack() ?: return
        planner?.less(track)
        controller?.let { c -> if (c.hasNextMediaItem()) c.seekToNextMediaItem() }
    }

    fun replayLine() {
        val line = lastLine ?: return
        if (voice?.ready != true) return
        voice?.say(line, controller)
    }

    /**
     * Spool's own skip calls this. Three in a row means the set is wrong rather than the songs: the
     * rest of the set is replaced by a new one from the same request, and the caller's skip then
     * lands on the first song of it. Nothing is sought here, or the skip would count twice.
     */
    fun onSkip() {
        skipsInARow++
        // Every skip in this set counts here, early or not: two in the first minute are what tell the
        // planner the theme was wrong, and the three-in-a-row rule below is left to itself.
        setSkips++
        if (setStartedAt > 0L && System.currentTimeMillis() - setStartedAt <= EARLY_SKIP_WINDOW_MS) setEarlySkips++
        if (skipsInARow < BROKEN_SET_SKIPS) return
        skipsInARow = 0
        val loaded = pool ?: return
        val p = planner ?: return
        val c = controller ?: return
        val remaining = queued.drop(placeOfCurrent(c) + 1)
        if (remaining.isNotEmpty()) {
            p.release(remaining)
            cutAfterCurrent(c)
        }
        val block = p.next() ?: return
        val pieces = block.tracks.mapNotNull { t -> loaded.songs[t.id] }
        if (pieces.isEmpty()) return
        appendSet(block, pieces, line = null, cutTo = true, seek = false)
    }

    private fun entered(item: MediaItem?) {
        val c = controller ?: return
        val id = item?.mediaId ?: return
        val at = place[id] ?: return
        val (set, pos) = at
        val track = pool?.tracks?.firstOrNull { it.id == id }
        val block = setBlocks.getOrNull(set)
        _state.value = _state.value.copy(
            running = true,
            choosing = false,
            positionInSet = pos + 1,
            upNext = block?.tracks?.drop(pos + 1).orEmpty(),
            covers = block?.tracks?.mapNotNull { it.art?.takeIf(String::isNotBlank) }?.distinct()?.take(4).orEmpty(),
            theme = setThemes.getOrNull(set) ?: _state.value.theme,
            songTitle = track?.title ?: item.mediaMetadata.title?.toString(),
            songArtist = track?.artist ?: item.mediaMetadata.artist?.toString(),
            why = block?.tracks?.map(::whyOf).orEmpty(),
            debugLine = debugOf(set, block),
        )
        appContext?.let { app -> runCatching { DjHistory.record(app, id) } }
        if (pos == 0) {
            appContext?.let { app -> runCatching { DjHistory.recordOpener(app, id) } }
            skipsInARow = 0
            // The set starts now: its age and its skips are read from here by the next block's planning.
            setStartedAt = System.currentTimeMillis()
            setSkips = 0
            setEarlySkips = 0
            // What was played, and where, for the DJ's own history of the moment.
            appContext?.let { app ->
                runCatching {
                    val share = block?.tracks?.takeIf { it.isNotEmpty() }?.let { ts ->
                        ts.count { it.plays > 0 || it.liked || it.playlists.isNotEmpty() }.toDouble() / ts.size
                    }
                    DjContextReader.note(app, track?.artist, setThemes.getOrNull(set), share)
                }
            }
            // The set's line, spoken on the transition into it rather than over the last song of
            // the one before. The song is held while it speaks and resumed after.
            speakSetLine(set)
        }
        if (set == setIndex && !plannedAhead && pos == lastPositionOf(set)) planNext()
    }

    private fun speakSetLine(set: Int) {
        if (set in spokenSets) return
        val line = setLines[set]?.takeIf { it.isNotBlank() } ?: return
        spokenSets += set
        lastLine = line
        _state.value = _state.value.copy(line = line, canReplay = voice?.ready == true)
        if (!shouldSpeakNow()) return
        val c = controller ?: return
        // Paused for the length of the line and resumed by DjVoice's callback.
        voice?.say(line, c)
    }

    /** Every other set by default: two sets that spoke, then one that does not. */
    private fun shouldSpeakNow(): Boolean = when (AppSettings.djSpeaks.value) {
        SPEAK_SILENT -> false
        SPEAK_EVERY -> {
            setsSinceSpeech = 0
            voice?.ready == true
        }
        else -> {
            val speak = setsSinceSpeech < 2
            setsSinceSpeech = if (speak) setsSinceSpeech + 1 else 0
            voice?.ready == true && speak
        }
    }

    private fun planNext() {
        val loaded = pool ?: return
        val p = planner ?: return
        if (plannedAhead) return
        plannedAhead = true
        scope.launch {
            val block = p.next()
            if (block == null) {
                // The library has nothing left that makes a set. Say so; the set playing finishes.
                _state.value = _state.value.copy(endOfFits = true)
                return@launch
            }
            // A disliked song is never played, even if it was in the pool when the session began.
            val pieces = block.tracks
                .filterNot { LikeState.isDisliked(it.id) }
                .mapNotNull { t -> loaded.songs[t.id] }
            if (pieces.isEmpty()) return@launch
            val line = nextLine(block)
            appendSet(block, pieces, line, cutTo = false, seek = false)
        }
    }

    private suspend fun openSet(block: DjBlock) {
        val loaded = pool ?: return
        val pieces = block.tracks.filterNot { LikeState.isDisliked(it.id) }.mapNotNull { t -> loaded.songs[t.id] }
        if (pieces.isEmpty()) {
            fail(DjUiState.Problem.TOO_FEW_SONGS)
            return
        }
        val c = controller
        if (c == null) {
            fail(DjUiState.Problem.NO_PLAYER)
            return
        }
        // The listener's queue, before the DJ replaces it.
        if (snapshot == null) {
            snapshot = (0 until c.mediaItemCount).mapNotNull { i -> runCatching { c.getMediaItemAt(i).toSong() }.getOrNull() }
            snapshotIndex = c.currentMediaItemIndex.coerceAtLeast(0)
        }
        // Shuffle would reorder the set behind the Up next list.
        if (QueueShuffle.enabled.value) {
            runCatching { c.toggleShuffle() }
            shuffleTurnedOff = true
        }

        // The downloaded voice, when one is installed for this language. It renders the line from the
        // same theme the writer would, and hands back both the audio and the words, so what is spoken
        // and what is shown are the same sentence by construction rather than two that happen to match.
        val language = AppSettings.djLanguage.value
        val offline = appContext?.takeIf { OfflineVoice.ready(it, language) }?.let { app ->
            runCatching {
                OfflineVoice.opening(
                    context = app,
                    language = language,
                    theme = block.theme,
                    match = planner?.relaxed == true,
                    hour = LocalTime.now().hour,
                    outDir = OfflineVoice.dirFor(app, language),
                    seed = System.currentTimeMillis(),
                )
            }.getOrNull()
        }
        val line = offline?.text ?: writer?.opening(LocalTime.now().hour, block, writer?.request, planner?.relaxed == true).orEmpty()
        setIndex = 0
        queued.clear()
        place.clear()
        setThemes.clear()
        setBlocks.clear()
        setLines.clear()
        spokenSets.clear()
        setThemes += label(block.theme)
        setBlocks += block
        setLines[0] = line
        pieces.forEachIndexed { i, song -> queued += song.videoId; place[song.videoId] = 0 to i }
        plannedAhead = false
        lastLine = line.takeIf { it.isNotBlank() }
        _state.value = _state.value.copy(
            running = true,
            choosing = false,
            // The planner knows whether it had to loosen a rule to make this set. Surface it instead of
            // letting the opening line mention it and nothing else.
            widenedTo = if (planner?.relaxed == true) label(block.theme) else null,
            endOfFits = false,
            askMissed = false,
            theme = label(block.theme),
            request = writer?.request?.text.orEmpty(),
            line = lastLine,
            canReplay = lastLine != null && voice?.ready == true,
            songsInSet = pieces.size,
            positionInSet = 0,
            songTitle = pieces.first().title,
            songArtist = pieces.first().artist,
            upNext = block.tracks.drop(1),
            covers = block.tracks.mapNotNull { it.art?.takeIf(String::isNotBlank) }.distinct().take(4),
            heroCovers = block.tracks.mapNotNull { it.art?.takeIf(String::isNotBlank) }.distinct().take(4),
            why = block.tracks.map(::whyOf),
            debugLine = debugOf(0, block),
            problem = null,
        )
        // The opening line comes before the first song: there is nothing to pause, and speaking it
        // once is the whole of what fix 2 asked for.
        // Discoveries are fetched after the set is under way, never before it: a set must not wait on a
        // network call, and a failure here costs nothing - Discover simply stays out of the themes until
        // a later set. The songs are filtered against the pool so a discovery is never something the
        // listener already has.
        scope.launch {
            runCatching {
                val seed = loaded.tracks.maxByOrNull { it.plays * 2 + it.plays30 * 3 } ?: return@launch
                val found = DjDiscover.fromSeed(seed)
                    .filterNot { it.id in loaded.songs }
                if (found.isNotEmpty()) planner?.addDiscoveries(found)
            }
        }

        val start = { scope.launch { c.playSongs(pieces, 0) } }
        // A downloaded clip is preferred; the phone's own voice speaks the same words when there is
        // none, or when the clip will not play, so a set is never left silent.
        val spoken = if (offline != null && voice?.sayClip(offline.file, c) { start() } == true) {
            spokenSets += 0
            true
        } else {
            false
        }
        if (!spoken && line.isNotBlank() && shouldSpeakNow() && voice?.ready == true) {
            spokenSets += 0
            voice?.say(line, c) { start() } ?: start()
        } else if (!spoken) {
            start()
        }
    }

    private fun appendSet(block: DjBlock, pieces: List<Song>, line: String?, cutTo: Boolean, seek: Boolean) {
        val c = controller ?: return
        if (cutTo) cutAfterCurrent(c)
        setIndex++
        val set = setIndex
        pieces.forEachIndexed { i, song ->
            queued += song.videoId
            place[song.videoId] = set to i
        }
        setThemes += label(block.theme)
        setBlocks += block
        if (!line.isNullOrBlank()) setLines[set] = line
        plannedAhead = false
        c.addMediaItems(pieces.map { it.toMediaItem() })
        if (seek && c.hasNextMediaItem()) c.seekToNextMediaItem()
    }

    private fun cutAfterCurrent(c: MediaController) {
        val current = c.currentMediaItemIndex
        for (i in c.mediaItemCount - 1 downTo current + 1) {
            val id = c.getMediaItemAt(i).mediaId
            if (id in place) {
                c.removeMediaItem(i)
                place.remove(id)
                queued.remove(id)
            }
        }
    }

    private fun placeOfCurrent(c: MediaController): Int {
        val id = c.currentMediaItem?.mediaId ?: return -1
        return place[id]?.second ?: -1
    }

    private fun lastPositionOf(set: Int): Int = place.values.filter { it.first == set }.maxOfOrNull { it.second } ?: 0

    private fun currentTrack(): DjTrack? {
        val id = controller?.currentMediaItem?.mediaId ?: return null
        return pool?.tracks?.firstOrNull { it.id == id }
    }

    private fun nextLine(block: DjBlock): String? {
        val w = writer ?: return null
        val intro = w.blockIntro(block, null)
        val note = block.tracks.getOrNull(1)?.let { w.trackNote(it) }
        return listOfNotNull(intro.takeIf { it.isNotBlank() }, note).joinToString(" ").takeIf { it.isNotBlank() }
    }

    /** Why one song is in the set, in the words the debug row uses. */
    private fun whyOf(track: DjTrack): String = when {
        track.discovery -> "${track.title}: new to you"
        track.plays30 >= 3 -> "${track.title}: ${track.plays30} plays this month"
        track.plays > 0 -> "${track.title}: played ${track.plays} times"
        else -> "${track.title}: in your library, not played yet"
    }

    private fun debugOf(set: Int, block: DjBlock?): String {
        val total = pool?.tracks?.size ?: 0
        val theme = block?.let { label(it.theme) } ?: "—"
        val n = block?.tracks?.size ?: 0
        return "pool $total · theme $theme · set ${set + 1}, $n songs"
    }

    private fun label(theme: DjTheme): String = when (theme) {
        is DjTheme.ByArtist -> theme.artist
        is DjTheme.ByDecade -> "${theme.decade}s"
        is DjTheme.ByGenre -> theme.genre.replaceFirstChar { it.uppercase() }
        is DjTheme.ByAlbum -> theme.album
        is DjTheme.ByMood -> theme.mood.name.lowercase().replaceFirstChar { it.uppercase() }
        DjTheme.Favorites -> "Your favourites"
        DjTheme.Rediscover -> "Rediscover"
        DjTheme.Fresh -> "Recently added"
        DjTheme.Discover -> "Discoveries"
        DjTheme.Mix -> "Mix"
        is DjTheme.ByPlaylist -> theme.name
        is DjTheme.ByRequest -> theme.label.replaceFirstChar { it.uppercase() }
    }

    private fun fail(problem: DjUiState.Problem) {
        _state.value = _state.value.copy(
            choosing = false,
            running = false,
            problem = problem,
            voiceReady = voice?.ready == true,
        )
    }

    const val SPEAK_EVERY = 0
    const val SPEAK_ALTERNATE = 1
    const val SPEAK_SILENT = 2
}
