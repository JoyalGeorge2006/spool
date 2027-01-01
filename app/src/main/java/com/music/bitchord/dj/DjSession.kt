package com.music.bitchord.dj

import android.content.Context
import android.util.Log
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.stats.ArtistFacts
import com.music.bitchord.playback.playSongs
import com.music.bitchord.playback.toMediaItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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
    /** A set is playing. */
    val running: Boolean = false,
    /** A set is being chosen: the card shows "Choosing from N songs". */
    val choosing: Boolean = false,
    /** What the current set is about, as words: "Malayalam party", "Radiohead", "the 90s". */
    val theme: String? = null,
    /** The ask this session was started with; blank for a surprise. */
    val request: String = "",
    /** The song playing now, for the running card and The Set. */
    val songTitle: String? = null,
    val songArtist: String? = null,
    /** Where in the set the listener is. */
    val positionInSet: Int = 0,
    val songsInSet: Int = 0,
    /** The announcement, always text, whether or not it is spoken. */
    val line: String? = null,
    /** The line can be replayed: there was one, and the voice is on. */
    val canReplay: Boolean = false,
    /** The phone can speak the DJ's language right now. */
    val voiceReady: Boolean = false,
    /** Why the DJ cannot play, if it cannot. */
    val problem: Problem? = null,
    /** How many songs the DJ can draw on, for the empty and small-library cards. */
    val sourceCount: Int = 0,
    /** What the DJ page offers: the shelves, built from the same pool the sets are cut from. */
    val cards: List<DjSetCard> = emptyList(),
    /** The rest of the set playing, for The Set's Up next. */
    val upNext: List<DjTrack> = emptyList(),
    /** The set's covers, the ones the listener is likeliest to recognise first: up to four. */
    val covers: List<String> = emptyList(),
    /**
     * What the Listen hero shows: the set's covers while one runs, and until then the art of what
     * this listener actually plays, so the card is never an empty black rectangle.
     */
    val heroCovers: List<String> = emptyList(),
    /** While choosing: how many songs it is choosing from, for "Choosing from N songs". */
    val choosingFrom: Int = 0,
) {
    /**
     * What the mini player's subtitle reads while a set runs: "The DJ: <theme>". The line itself
     * never goes in the mini player, only the set's name.
     */
    val miniSubtitle: String? get() = if (running) "The DJ: ${theme ?: "set"}" else null

    enum class Problem { NO_LIBRARY, TOO_FEW_SONGS, NO_PLAYER }
}

/**
 * One DJ session, on Spool's own player.
 *
 * This is Auden's DJ with its spine kept and its plumbing replaced. Kept: the request reader, the
 * planner, the line writer, taste, history and the pool. Replaced: Auden queues a rendered voice
 * clip as a song, which Spool's queue cannot carry, so the line is spoken by [DjVoice] with the
 * music paused under it; and Auden drives a controller it opens itself, where here the screen hands
 * over the one Spool already has.
 *
 * Sets are planned one ahead, exactly as in Auden: when the last song of the set playing is
 * reached, the next set is chosen and its songs are appended, so the queue never runs dry.
 */
object DjSession {
    private const val TAG = "SpoolDj"

    /** How many songs at least make a set worth starting. */
    private const val MIN_SONGS = 4

    /** Skips in a row that mean the set is wrong rather than the songs. */
    private const val BROKEN_SET_SKIPS = 3

    /** A choosing state shorter than this is never shown: it reads as a flash, not as work. */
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

    /** The ids of the songs this session queued, in order, and where each sits in its set. */
    private val queued = ArrayList<String>()
    private val place = HashMap<String, Pair<Int, Int>>()
    /** The words for each set queued, by its index: what the running card and The Set name it. */
    private val setThemes = ArrayList<String>()
    /** The sets themselves, by index, so Up next can be cut from the one playing. */
    private val setBlocks = ArrayList<DjBlock>()
    private var setIndex = 0
    private var plannedAhead = false
    private var skipsInARow = 0
    private var setsSpoken = 0
    private var lastLine: String? = null
    private var startedAt = 0L

    val on: Boolean get() = _state.value.running || _state.value.choosing

    /** The DJ's own marks for the queue it built, so the page can tell its songs from the listener's. */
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

    /** The controller Spool's player screen already holds. The session does not open its own. */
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

    /**
     * Starts a set from a card the DJ itself offered: the request is already understood, so its
     * mood, decade or artist is not lost to a second reading of the words.
     */
    fun startCard(context: Context, request: DjRequest?) {
        start(context, request?.text.orEmpty(), request)
    }

    /**
     * Starts a set. [ask] is what the listener typed or said; blank means the DJ's own choice.
     * A session already playing is steered rather than restarted.
     */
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
            planner = DjPlanner(
                loaded.tracks,
                now,
                seed = now,
                blockSize = AppSettings.djSetSize.value,
                request = request,
                genresOf = ArtistFacts::genresForDj,
                recently = DjHistory.recent(app),
                recentOrder = DjHistory.recentOrdered(app),
                pastThemes = DjHistory.themes(app),
                pastOpeners = DjHistory.openers(app),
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
            queued.clear()
            place.clear()
            setThemes.clear()
            setIndex = 0
            skipsInARow = 0
            setsSpoken = 0
            val hour = LocalTime.now().hour
            val weekend = java.time.LocalDate.now().dayOfWeek.value >= 6
            val shelves = runCatching {
                DjShelves.build(
                    tracks = loaded.tracks,
                    now = now,
                    hour = hour,
                    weekend = weekend,
                    genresOf = ArtistFacts::genresForDj,
                ).all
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
            // A wait the listener can see is worse than one they cannot: under 400ms the card never
            // shows a choosing state at all, so the floor keeps the flash out of the fast case.
            val elapsed = System.currentTimeMillis() - chooseStartedAt
            if (elapsed < CHOOSING_FLOOR_MS) delay(CHOOSING_FLOOR_MS - elapsed)
            if (block == null) {
                fail(DjUiState.Problem.TOO_FEW_SONGS)
                return@launch
            }
            openSet(block)
        }
    }

    /** The listener changed what they want mid-set: cut to a set that follows it. */
    fun steer(text: String) {
        val app = appContext ?: return
        val loaded = pool ?: return
        _state.value = _state.value.copy(choosing = true, request = text, line = null)
        scope.launch {
            val now = System.currentTimeMillis()
            val request = text.takeIf { it.isNotBlank() }?.let { runCatching { DjRequestParser.parse(it, loaded.tracks) }.getOrNull() }
            planner?.setRequest(request)
            writer?.request = request
            // Everything of the DJ's after the song playing goes, and the new set is cut to.
            val c = controller ?: return@launch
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
            appendSet(block, pieces, line, cutTo = true)
            _state.value = _state.value.copy(choosing = false)
        }
    }

    fun stop() {
        voice?.stop()
        val c = controller
        val l = listener
        if (c != null && l != null) c.removeListener(l)
        listener = null
        queued.clear()
        place.clear()
        setThemes.clear()
        setBlocks.clear()
        plannedAhead = false
        _state.value = DjUiState(
            voiceReady = voice?.ready == true,
            sourceCount = pool?.tracks?.size ?: _state.value.sourceCount,
        )
    }

    /** More like the song playing: its artist, genre and decade weigh more for the rest of the session. */
    fun more() {
        val track = currentTrack() ?: return
        planner?.more(track)
    }

    /** Less like it: the artist leaves the session and the set moves on. */
    fun less() {
        val track = currentTrack() ?: return
        planner?.less(track)
        controller?.let { c -> if (c.hasNextMediaItem()) c.seekToNextMediaItem() }
    }

    /** The listener tapped the announcement: say it again. */
    fun replayLine() {
        val line = lastLine ?: return
        if (voice?.ready != true) return
        voice?.say(line, controller)
    }

    /**
     * Spool's own skip calls this, so a run of skips can be read as a broken set rather than as
     * three bad songs. Returns true when the set was re-picked, which the caller does not need to
     * act on: the queue is already the new one.
     */
    fun onSkip() {
        skipsInARow++
        if (skipsInARow < BROKEN_SET_SKIPS) return
        skipsInARow = 0
        val loaded = pool ?: return
        val p = planner ?: return
        val c = controller ?: return
        // Quietly, in the same theme: the songs still queued go back to the planner and the set is
        // cut again from the same request. Nothing is shown for it.
        val remaining = queued.drop(placeOfCurrent(c) + 1)
        if (remaining.isNotEmpty()) {
            p.release(remaining)
            cutAfterCurrent(c)
        }
        val block = p.next() ?: return
        val pieces = block.tracks.mapNotNull { t -> loaded.songs[t.id] }
        if (pieces.isEmpty()) return
        appendSet(block, pieces, line = null, cutTo = true)
    }

    /** A song started: keep the page's state true, and plan the next set before the queue runs out. */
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
            songTitle = track?.title ?: item.mediaMetadata.title?.toString(),
            songArtist = track?.artist ?: item.mediaMetadata.artist?.toString(),
            theme = themeLabel(set),
        )
        appContext?.let { app ->
            // Every song the DJ plays goes into the memory that keeps the next session fresh, not
            // only the one a set opens on.
            runCatching { DjHistory.record(app, id) }
        }
        if (pos == 0) {
            DjHistory.recordOpener(appContext ?: return, id)
            skipsInARow = 0
        }
        // The set's last song has started: the next set is chosen now, so the queue is never empty.
        if (set == setIndex && !plannedAhead && pos == lastPositionOf(set)) planNext()
    }

    /** Plans and appends the set after the one playing. */
    private fun planNext() {
        val loaded = pool ?: return
        val p = planner ?: return
        if (plannedAhead) return
        plannedAhead = true
        scope.launch {
            val block = p.next()
            if (block == null) {
                // The pool is spent. The set playing finishes and the DJ stops cleanly rather than
                // looping songs it has already used tonight.
                _state.value = _state.value.copy(running = _state.value.running)
                return@launch
            }
            val pieces = block.tracks.mapNotNull { t -> loaded.songs[t.id] }
            if (pieces.isEmpty()) return@launch
            val line = nextLine(block)
            appendSet(block, pieces, line, cutTo = false)
        }
    }

    /** The first set of a session: spoken if there is a voice, then played. */
    private suspend fun openSet(block: DjBlock) {
        val loaded = pool ?: return
        val pieces = block.tracks.mapNotNull { t -> loaded.songs[t.id] }
        if (pieces.isEmpty()) {
            fail(DjUiState.Problem.TOO_FEW_SONGS)
            return
        }
        val c = controller
        if (c == null) {
            fail(DjUiState.Problem.NO_PLAYER)
            return
        }
        val line = writer?.opening(LocalTime.now().hour, block, writer?.request, planner?.relaxed == true).orEmpty()
        setIndex = 0
        queued.clear()
        place.clear()
        setThemes.clear()
        setBlocks.clear()
        setThemes += label(block.theme)
        setBlocks += block
        pieces.forEachIndexed { i, song -> queued += song.videoId; place[song.videoId] = 0 to i }
        plannedAhead = false
        lastLine = line.takeIf { it.isNotBlank() }
        startedAt = System.currentTimeMillis()
        _state.value = _state.value.copy(
            running = true,
            choosing = false,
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
            problem = null,
        )
        speakThenPlay(line, pieces)
    }

    /**
     * The announcement, then the music. A set's line is said before its first song rather than over
     * it: there is no ducking in Spool, and pausing a song one second in sounds like a fault.
     */
    private fun speakThenPlay(line: String, pieces: List<Song>) {
        val c = controller ?: return
        val go = {
            scope.launch {
                withContext(Dispatchers.Main) { c.playSongs(pieces, 0) }
            }
        }
        if (line.isBlank() || !shouldSpeak()) {
            go()
            return
        }
        voice?.say(line, c) { go() } ?: go()
    }

    /** Appends a set to the queue, cutting to it when the listener asked for the change. */
    private fun appendSet(block: DjBlock, pieces: List<Song>, line: String?, cutTo: Boolean) {
        val c = controller ?: return
        // A change the listener asked for does not wait for the song playing: everything of the
        // DJ's after it goes first, then the new set is appended and cut to.
        if (cutTo) cutAfterCurrent(c)
        setIndex++
        val set = setIndex
        pieces.forEachIndexed { i, song ->
            queued += song.videoId
            place[song.videoId] = set to i
        }
        setThemes += label(block.theme)
        setBlocks += block
        plannedAhead = false
        if (cutTo) {
            _state.value = _state.value.copy(
                theme = label(block.theme),
                songsInSet = pieces.size,
                positionInSet = 0,
                upNext = block.tracks.drop(1),
                covers = block.tracks.mapNotNull { it.art?.takeIf(String::isNotBlank) }.distinct().take(4),
            )
        }
        val items = pieces.map { it.toMediaItem() }
        c.addMediaItems(items)
        if (cutTo && c.hasNextMediaItem()) c.seekToNextMediaItem()
        if (line.isNullOrBlank()) return
        lastLine = line
        _state.value = _state.value.copy(line = line, canReplay = voice?.ready == true)
        // A line between sets is spoken over the join: the last song of the previous set has
        // finished, so the music is between tracks and pausing it costs nothing.
        if (shouldSpeak()) voice?.say(line, c)
    }

    /** Two sets speak, the third stays quiet, unless the listener chose every set or silent. */
    private fun shouldSpeak(): Boolean = when (AppSettings.djSpeaks.value) {
        SPEAK_SILENT -> false
        SPEAK_EVERY -> voice?.ready == true
        else -> voice?.ready == true && setsSpoken < 2
    }.also { speak -> if (speak) setsSpoken++ else setsSpoken = 0 }

    private fun nextLine(block: DjBlock): String? {
        val w = writer ?: return null
        val previous = null
        val intro = w.blockIntro(block, previous)
        val note = block.tracks.getOrNull(1)?.let { w.trackNote(it) }
        return listOfNotNull(intro.takeIf { it.isNotBlank() }, note).joinToString(" ").takeIf { it.isNotBlank() }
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
        val at = place[id] ?: return -1
        return at.second
    }

    private fun lastPositionOf(set: Int): Int = place.values.filter { it.first == set }.maxOfOrNull { it.second } ?: 0

    private fun currentTrack(): DjTrack? {
        val id = controller?.currentMediaItem?.mediaId ?: return null
        return pool?.tracks?.firstOrNull { it.id == id }
    }

    private fun themeLabel(set: Int): String? = setThemes.getOrNull(set)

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

    /** How often it speaks: every set, every other set, or never. */
    const val SPEAK_EVERY = 0
    const val SPEAK_ALTERNATE = 1
    const val SPEAK_SILENT = 2
}
