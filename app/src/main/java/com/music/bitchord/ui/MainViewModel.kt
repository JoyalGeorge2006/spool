package com.music.bitchord.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.music.bitchord.R
import com.music.bitchord.auth.AuthStore
import com.music.bitchord.auth.SignedIn
import com.music.bitchord.auth.GoogleAccountSession
import com.music.bitchord.auth.YouTubeProfile
import com.music.bitchord.auth.profileId
import com.music.bitchord.auth.sessionId
import com.music.bitchord.auth.adjacentProfile
import com.music.bitchord.data.AppUpdateChecker
import com.music.bitchord.data.LocalMediaRepository
import com.music.bitchord.data.HomeFeedCache
import com.music.bitchord.data.LoadMarks
import com.music.bitchord.data.ExploreArtworkCache
import com.music.bitchord.data.MusicRegion
import com.music.bitchord.data.LikeState
import com.music.bitchord.data.NetworkStatus
import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.ReplayMix
import com.music.bitchord.data.TopPicks
import com.music.bitchord.data.TopPicksFreshness
import com.music.bitchord.data.MoodGenresStore
import com.music.bitchord.data.DebugLog
import com.music.bitchord.data.TrackLog
import com.music.bitchord.data.Taste
import com.music.bitchord.data.AppleArtistPhotos
import com.music.bitchord.data.model.KeyedMix
import com.music.bitchord.data.model.ArtistRef
import com.music.bitchord.data.model.TopPick
import com.music.bitchord.data.model.TopPickKind
import com.music.bitchord.data.stats.ListeningStats
import com.music.bitchord.data.stats.ReplayPeriod
import com.music.bitchord.data.stats.TasteProfile
import android.util.Log
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.first
import kotlin.coroutines.cancellation.CancellationException
import com.music.bitchord.data.model.SPOTIFY_MISSING_PREFIX
import com.music.bitchord.data.model.SPOTIFY_PENDING_PREFIX
import com.music.bitchord.data.spotify.SPOTIFY_PAGE_PREFIX
import com.music.bitchord.data.spotify.SpotifyImporter
import com.music.bitchord.data.spotify.SpotifyLibrary
import com.music.bitchord.data.spotify.SpotifyTrack
import com.music.bitchord.data.lyrics.EmbeddedLyrics
import com.music.bitchord.data.lyrics.LyricLine
import com.music.bitchord.data.lyrics.LyricsRepository
import com.music.bitchord.data.lyrics.LyricsSource
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.ui.navigation.AppNavigator
import com.music.bitchord.data.innertube.Innertube
import com.music.bitchord.data.innertube.InnertubeParser
import com.music.bitchord.data.innertube.PlaybackTracker
import com.music.bitchord.data.innertube.StreamResolver
import com.music.bitchord.auth.CapturedSession
import com.music.bitchord.auth.WebSessionMode
import com.music.bitchord.data.model.Account
import com.music.bitchord.data.model.AccountChannel
import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.DetailPage
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.withRecentsKeptFrom
import com.music.bitchord.data.model.withoutRepeatsOf
import com.music.bitchord.data.model.LibraryPage
import com.music.bitchord.data.model.LibraryState
import com.music.bitchord.data.model.LikeStatus
import com.music.bitchord.data.model.LikedIdSync
import com.music.bitchord.data.model.ListRowEdit
import com.music.bitchord.data.model.PlaylistRowEdit
import com.music.bitchord.data.model.MoodGenre
import com.music.bitchord.data.model.MoodGenreSection
import com.music.bitchord.data.model.PlaylistPrivacy
import com.music.bitchord.data.model.SearchFilter
import com.music.bitchord.data.model.SearchResult
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.SongMenu
import com.music.bitchord.data.model.SubscriptionState
import com.music.bitchord.data.model.UiState
import com.music.bitchord.data.model.UserPlaylist
import com.music.bitchord.data.model.SearchHistoryEntity
import com.music.bitchord.data.model.EntityType
import com.music.bitchord.data.settings.SearchHistory
import com.music.bitchord.diagnostics.OfflineMarks
import com.music.bitchord.download.Downloads
import android.util.LruCache
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import com.music.bitchord.data.sources.AddonSource
import com.music.bitchord.data.sources.SourceKind
import com.music.bitchord.data.sources.SourceRegistry
import com.music.bitchord.data.sources.SourceResolver
import com.music.bitchord.data.sources.TrackMatcher
import com.music.bitchord.playback.AudioCache
import com.music.bitchord.playback.BoundedContextRequests
import com.music.bitchord.playback.DirectSourceGate
import com.music.bitchord.playback.contextEntryKey
import com.music.bitchord.playback.StreamChoice
import com.music.bitchord.ui.screens.CACHE_FOLDER_BROWSE_ID
import com.music.bitchord.data.LocalGroup
import com.music.bitchord.data.LocalGroups
import com.music.bitchord.data.OfflinePlaylists
import com.music.bitchord.data.matchesSearch
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/** What the Search tab searches: YouTube Music, or the Local Music folder on this device. */
enum class SearchSource { YOUTUBE, LIBRARY, ADDONS }

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val authStore = AuthStore(app)

    // Process-wide, so the playback service offers Like on the same tracks.
    private val _signedIn = SignedIn.state(app)
    val signedIn: StateFlow<Boolean> = _signedIn.asStateFlow()

    private val _home = MutableStateFlow<UiState<List<HomeShelf>>>(UiState.Loading)
    /**
     * What Home draws: the feed with every disliked track taken out, live. A
     * thumbed-down song leaves the page the moment it is rated and never comes
     * back with a refresh or a restart. Shelves left empty go too.
     */
    val home: StateFlow<UiState<List<HomeShelf>>> =
        combine(_home, LikeState.disliked) { state, disliked ->
            if (state !is UiState.Success || disliked.isEmpty()) state
            else UiState.Success(state.data.mapNotNull { shelf ->
                val kept = shelf.items.filterNot { it.videoId != null && it.videoId in disliked }
                if (kept.size == shelf.items.size) shelf else if (kept.isEmpty()) null else shelf.copy(items = kept)
            })
        }.stateIn(viewModelScope, SharingStarted.Eagerly, _home.value)

    /**
     * Token for the next page of Home shelves; null once there's nothing
     * more. Declared here rather than by [loadMoreHome] because [init] calls
     * [loadHome] synchronously up to its first suspension point — a property
     * declared after [init] would still be null when that runs.
     */
    private var homeContinuation: String? = null

    /** Titles already on screen, so a later page can't repeat a shelf. */
    private val homeSeenTitles = mutableSetOf<String>()

    private val _homeLoadingMore = MutableStateFlow(false)

    /**
     * Requests still filling out the first Play page. The core feed and each
     * supplement browse run in parallel and publish as they land, so the list
     * goes Success while several shelves are still on the wire — counted here
     * so the feed can say more is coming instead of just ending mid-load.
     */
    private val _homePendingShelves = MutableStateFlow(0)

    /** True whenever shelves are still due at the end of the feed, from either source. */
    val homeLoadingMore: StateFlow<Boolean> =
        combine(_homeLoadingMore, _homePendingShelves) { paging, pending -> paging || pending > 0 }
            .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val _homeRecentlyPlayedLoading = MutableStateFlow(false)
    val homeRecentlyPlayedLoading: StateFlow<Boolean> = _homeRecentlyPlayedLoading.asStateFlow()
    private val homeLoadGeneration = AtomicLong(0L)
    private var homeLoadListenerGeneration = 0L

    /**
     * Home's "Top Picks for You" row: null until built, empty if there was
     * nothing to build it from. Declared ahead of [init] for the same reason
     * as [homeContinuation] — [loadHome] reaches it synchronously.
     */
    private val _topPicks = MutableStateFlow<List<TopPick>?>(null)
    val topPicks: StateFlow<List<TopPick>?> = _topPicks.asStateFlow()
    private val _topPicksLoading = MutableStateFlow(false)
    val topPicksLoading: StateFlow<Boolean> = _topPicksLoading.asStateFlow()
    private var topPicksJob: Job? = null

    private val _explore = MutableStateFlow<UiState<List<MoodGenreSection>>>(UiState.Loading)
    val explore: StateFlow<UiState<List<MoodGenreSection>>> = _explore.asStateFlow()

    private val _selectedMoodGenre = MutableStateFlow<MoodGenre?>(null)
    val selectedMoodGenre: StateFlow<MoodGenre?> = _selectedMoodGenre.asStateFlow()

    private val _moodGenreShelves = MutableStateFlow<UiState<List<HomeShelf>>>(UiState.Loading)
    val moodGenreShelves: StateFlow<UiState<List<HomeShelf>>> = _moodGenreShelves.asStateFlow()

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _results = MutableStateFlow<UiState<List<SearchResult>>?>(null)
    val results: StateFlow<UiState<List<SearchResult>>?> = _results.asStateFlow()

    /** The mixed YouTube Music result page is the fast, useful default. */
    private val _filter = MutableStateFlow(SearchFilter.ALL)
    val filter: StateFlow<SearchFilter> = _filter.asStateFlow()

    private val _searchLoadingMore = MutableStateFlow(false)
    val searchLoadingMore: StateFlow<Boolean> = _searchLoadingMore.asStateFlow()

    /** Increments once per first-page request so the UI can reset its list. */
    private val _searchScrollReset = MutableStateFlow(0)
    val searchScrollReset: StateFlow<Int> = _searchScrollReset.asStateFlow()

    /** True while a committed search is in flight — gates suggestion/media callbacks. */
    private var searchSubmitted = false

    /**
     * The text [_typeaheadResults] belongs to.
     *
     * Two answers publish there: the suggestion response's own few entity rows,
     * and the typeahead search's longer list. This is what keeps the longer one
     * from being overwritten by the shorter one arriving after it.
     */
    private var typeaheadFor: String? = null

    /**
     * What the search page offers while a query is being typed, led by the
     * query itself.
     *
     * Non-empty *is* the signal that the field is mid-edit, so the screen
     * needs no second flag: these rows are shown in place of the results
     * whenever there are any, and cleared the moment a search is actually run
     * — see [submitSearch], [searchFor].
     *
     * Element 0 is always the raw text as typed. It's put there by the
     * keystroke itself rather than taken from the response, so the row the
     * thumb is already heading for is correct before the network answers, and
     * stays correct if it never does — YouTube's list never contains the
     * half-typed text, only completions of it.
     */
    private val _suggestions = MutableStateFlow<List<String>>(emptyList())
    val suggestions: StateFlow<List<String>> = _suggestions.asStateFlow()

    /**
     * Live media results shown alongside typeahead suggestions. Populated by a
     * lightweight search that runs in parallel with text completions; the UI
     * renders these as playable track cards and browse items below the text
     * suggestion rows. Cleared when the user commits to a search or empties
     * the field.
     */
    private val _typeaheadResults = MutableStateFlow<List<SearchResult>>(emptyList())
    val typeaheadResults: StateFlow<List<SearchResult>> = _typeaheadResults.asStateFlow()

    /** Where the Search tab looks — see [setSearchSource]. */
    private val _searchSource = MutableStateFlow(SearchSource.YOUTUBE)
    val searchSource: StateFlow<SearchSource> = _searchSource.asStateFlow()

    /**
     * The Addons source's answer for the submitted query: every enabled addon
     * searched at once and their rows interleaved. Null until something has
     * been submitted. These songs carry source track keys, so a tap plays the
     * addon's own stream with no YouTube lookup in between.
     */
    private val _addonResults = MutableStateFlow<UiState<List<Song>>?>(null)
    val addonResults: StateFlow<UiState<List<Song>>?> = _addonResults.asStateFlow()
    private var addonSearchJob: Job? = null

    /** The words typed into the Addons search before, newest first. */
    val addonSearchHistory: StateFlow<List<String>> = SearchHistory.addonRecent

    fun removeAddonSearch(query: String) = SearchHistory.removeAddonQuery(query)

    fun clearAddonSearchHistory() = SearchHistory.clearAddonQueries()

    /** Every track in the Local Music folder, read when the Library source is picked. */
    private val _librarySongs = MutableStateFlow<UiState<List<Song>>>(UiState.Loading)

    /**
     * The Library source's answer for the current query: the Local Music
     * folder narrowed by the same match its own filter box uses, so the two
     * places never disagree about what is on the device. Null while the field
     * is empty — there is nothing asked yet.
     */
    val libraryResults: StateFlow<UiState<List<Song>>?> = combine(_librarySongs, _query) { state, query ->
        val term = query.trim()
        when {
            term.isEmpty() -> null
            state is UiState.Success -> UiState.Success(state.data.filter { it.matchesSearch(term) })
            else -> state
        }
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    // The search pipeline's own state. Declared here, above [init], because
    // that is where the collector is started from and a property declared
    // below it would still be null when it runs. See [startSearchPipeline].

    /**
     * Buffered so an emission is never lost to a collector that happens to be
     * mid-search, and [BufferOverflow.DROP_OLDEST] because when two arrive
     * together the later one is the one meant.
     */
    private val searchRequests = MutableSharedFlow<SearchRequest>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    /**
     * The same arrangement as [searchRequests], for the typeahead — where the
     * drop policy earns its keep rather than just being safe: this one really
     * does take a keystroke each, and a fast typist's backlog should collapse
     * to the prefix they ended on instead of being worked through a letter at
     * a time.
     */
    private val suggestRequests = MutableSharedFlow<String>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    /**
     * Completions asked for at once, with no debounce behind them.
     *
     * The timer on [suggestRequests] is there to collapse a burst of
     * keystrokes into one request. The first character typed into an empty
     * field has no burst behind it to collapse — nothing was typed before it —
     * so making it wait [SUGGEST_DEBOUNCE_MS] only delays the list that opening
     * the field was for. Later characters in the same word still go through
     * [suggestRequests] and its timer.
     */
    private val instantSuggestRequests = MutableSharedFlow<String>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    private val newestRequestId = AtomicLong(0L)

    /**
     * Results of recent searches, so a query searched before is answered
     * without asking again. That covers the two ways a query is repeated most:
     * a filter tab, which re-runs the same text against a different tab and
     * then usually goes back, and a term tapped out of the recent searches.
     *
     * Its other half is [prefixMatch], which is what the typeahead makes worth
     * keeping: picking "coldplay yellow" off a list is normally preceded by
     * having searched "coldplay", and those results are close enough to leave
     * up for the moment the narrower one takes rather than blanking the page
     * to a spinner.
     */
    private data class SearchCacheEntry(
        val rows: List<SearchResult>,
        val continuation: String?,
    )

    private data class SearchSession(
        val key: String,
        val requestId: Long,
        val filter: SearchFilter,
        val continuation: String?,
        val listenerGeneration: Long = Innertube.listenerGeneration,
    )

    private val searchCache = LruCache<String, SearchCacheEntry>(SEARCH_CACHE_ENTRIES)
    private var searchSession: SearchSession? = null

    /** Synced lyrics for whatever is playing; null while unknown or absent. */
    private val _lyrics = MutableStateFlow<List<LyricLine>?>(null)
    val lyrics: StateFlow<List<LyricLine>?> = _lyrics.asStateFlow()

    /** Which of the four databases [lyrics] came from, for the panel's credit. */
    private val _lyricsSource = MutableStateFlow<LyricsSource?>(null)
    val lyricsSource: StateFlow<LyricsSource?> = _lyricsSource.asStateFlow()

    /**
     * Whether the lookup for the current track has finished. [lyrics] alone
     * can't tell "still looking" apart from "looked, found nothing" — both
     * are null — and the player needs that distinction to show "Lyrics not
     * available" only once it actually means that.
     */
    private val _lyricsChecked = MutableStateFlow(false)
    val lyricsChecked: StateFlow<Boolean> = _lyricsChecked.asStateFlow()

    private var lyricsJob: Job? = null
    private val manualLyricsJobs = mutableMapOf<LyricsSource, Job>()

    private val _lyricsProviderStates = MutableStateFlow(
        LyricsSource.entries.associateWith { LyricsProviderState.NOT_FETCHED },
    )
    val lyricsProviderStates: StateFlow<Map<LyricsSource, LyricsProviderState>> =
        _lyricsProviderStates.asStateFlow()

    /** Completed hits are retained for the playing track so choosing one is instant. */
    private val lyricsProviderResults = ConcurrentHashMap<LyricsSource, LyricsRepository.Result>()

    private data class LyricsRequest(
        val videoId: String,
        val title: String,
        val artist: String,
        val durationMs: Long,
        val album: String?,
    )

    private var currentLyricsRequest: LyricsRequest? = null
    private var lyricsGeneration = 0L
    private var selectedLyricsSource: LyricsSource? = null

    /**
     * What the loaded lyrics are for. Both the track *and* the settings that
     * chose them, so switching a source on or off re-runs the lookup rather
     * than leaving the last answer sitting on a player that would now find a
     * different one.
     */
    private var lyricsFor: List<Any>? = null

    /**
     * Called as the playing track changes; cheap no-op when already loaded.
     *
     * [localUri] is the file this track plays from when it is on the device,
     * and it is tried before the network: a downloaded track had its lyrics
     * fetched once already and written into its own file (see `LyricsTag`), so
     * asking the same servers again is a round trip to arrive at a string that
     * is on disk — and one that fails outright with the connection off, which
     * is what made a downloaded song show nothing offline.
     */
    fun loadLyrics(
        videoId: String,
        title: String,
        artist: String,
        durationMs: Long,
        album: String? = null,
        localUri: String? = null,
    ) {
        val sources = if (AppSettings.syncedLyrics.value) {
            AppSettings.lyricsSources.value
        } else {
            emptySet()
        }
        val key = lyricsLookupKey(
            videoId, sources, AppSettings.lyricsSourceOrder.value, AppSettings.prioritizeSyllableSync.value,
        )
        if (lyricsFor == key) return
        // The duration lands a beat after the track, and a database match needs
        // it. Turned away here rather than inside the job below: claiming the
        // lookup first and giving it up asynchronously means the very re-trigger
        // that carries the duration can arrive while the claim still stands, be
        // dropped as a duplicate, and leave the track marked as being looked up
        // by nobody — which is what left a paused track loading for ever, since
        // pausing is when the duration is most likely to arrive a frame late.
        if (localUri == null && durationMs <= 0L) return
        lyricsFor = key
        lyricsGeneration += 1
        val generation = lyricsGeneration
        currentLyricsRequest = LyricsRequest(videoId, title, artist, durationMs, album)
        selectedLyricsSource = null
        manualLyricsJobs.values.forEach(Job::cancel)
        manualLyricsJobs.clear()
        lyricsProviderResults.clear()
        _lyricsProviderStates.value =
            LyricsSource.entries.associateWith { LyricsProviderState.NOT_FETCHED }
        _lyrics.value = null
        _lyricsSource.value = null
        lyricsJob?.cancel()
        if (sources.isEmpty()) {
            // Switched off, or every source unticked. Nothing to look up, and
            // nothing to say about it — the player drops the lyric strip
            // rather than reporting a track with no lyrics.
            _lyricsChecked.value = true
            return
        }
        _lyricsChecked.value = false
        lyricsJob = viewModelScope.launch {
            // The file first, and without the duration gate below: a length is
            // only needed to *match* a track against a stranger's database, and
            // nothing is being matched here — these lyrics were written into
            // this exact file, for this exact recording.
            if (localUri != null) {
                EmbeddedLyrics.forUri(getApplication(), localUri)?.let { embedded ->
                    _lyrics.value = embedded
                    // No source to name: what the file records is the lyrics,
                    // not which of the eight services they came from months ago.
                    _lyricsSource.value = null
                    _lyricsChecked.value = true
                    return@launch
                }
            }
            if (durationMs <= 0L) {
                // A broken local file may never acquire a duration. Embedded
                // lyrics were already checked, and a database cannot match it.
                // Finish this attempt as unavailable instead of loading forever.
                // Clear the key so a later readable duration can start a new try.
                _lyricsChecked.value = true
                lyricsFor = null
                return@launch
            }
            val found = LyricsRepository.lyrics(
                videoId, title, artist, durationMs, album, sources,
                AppSettings.lyricsSourceOrder.value, AppSettings.prioritizeSyllableSync.value,
                onSourceStarted = { source -> providerStarted(generation, source) },
                onSourceResult = { source, result ->
                    providerFinished(generation, source, result)
                },
                onSourceCancelled = { source -> providerCancelled(generation, source) },
            )
            val selected = selectedLyricsSource?.let(lyricsProviderResults::get) ?: found
            _lyrics.value = selected?.lines
            _lyricsSource.value = selected?.source
            _lyricsChecked.value = true
        }
    }

    /**
     * Selects a provider from the player drawer. Completed hits are applied
     * from memory; misses are inert; only an untouched provider goes online.
     */
    fun selectLyricsProvider(source: LyricsSource) {
        val request = currentLyricsRequest ?: return
        when (_lyricsProviderStates.value[source]) {
            LyricsProviderState.FOUND -> {
                selectedLyricsSource = source
                lyricsProviderResults[source]?.let(::showLyricsResult)
            }
            LyricsProviderState.FETCHING -> {
                // Apply it as soon as the already-running automatic attempt completes.
                selectedLyricsSource = source
            }
            LyricsProviderState.NOT_FETCHED, null -> {
                selectedLyricsSource = source
                fetchLyricsProvider(request, lyricsGeneration, source)
            }
            LyricsProviderState.NOT_FOUND -> Unit
        }
    }

    private fun fetchLyricsProvider(
        request: LyricsRequest,
        generation: Long,
        source: LyricsSource,
    ) {
        if (manualLyricsJobs[source]?.isActive == true) return
        manualLyricsJobs[source] = viewModelScope.launch {
            LyricsRepository.lyrics(
                videoId = request.videoId,
                title = request.title,
                artist = request.artist,
                durationMs = request.durationMs,
                album = request.album,
                sources = setOf(source),
                order = listOf(source),
                prioritizeSyllableSync = false,
                onSourceStarted = { provider -> providerStarted(generation, provider) },
                onSourceResult = { provider, result ->
                    providerFinished(generation, provider, result)
                },
                onSourceCancelled = { provider -> providerCancelled(generation, provider) },
            )
        }
    }

    private fun providerStarted(generation: Long, source: LyricsSource) {
        if (generation != lyricsGeneration) return
        _lyricsProviderStates.update { it + (source to LyricsProviderState.FETCHING) }
    }

    private fun providerFinished(
        generation: Long,
        source: LyricsSource,
        result: LyricsRepository.Result?,
    ) {
        if (generation != lyricsGeneration) return
        if (result == null) {
            _lyricsProviderStates.update { it + (source to LyricsProviderState.NOT_FOUND) }
            return
        }
        lyricsProviderResults[source] = result
        _lyricsProviderStates.update { it + (source to LyricsProviderState.FOUND) }
        if (selectedLyricsSource == source) showLyricsResult(result)
    }

    private fun providerCancelled(generation: Long, source: LyricsSource) {
        if (generation != lyricsGeneration) return
        _lyricsProviderStates.update { states ->
            if (states[source] == LyricsProviderState.FETCHING) {
                states + (source to LyricsProviderState.NOT_FETCHED)
            } else {
                states
            }
        }
        // A tap may have selected a provider while the priority race was still
        // using it. If that race then cancels the loser, honour the tap with a
        // dedicated request instead of leaving the row stuck at "Fetching".
        if (selectedLyricsSource == source) {
            currentLyricsRequest?.let { fetchLyricsProvider(it, generation, source) }
        }
    }

    private fun showLyricsResult(result: LyricsRepository.Result) {
        _lyrics.value = result.lines
        _lyricsSource.value = result.source
        _lyricsChecked.value = true
    }

    private val _account = MutableStateFlow<Account?>(null)
    val account: StateFlow<Account?> = _account.asStateFlow()

    /**
     * The channels this login can act as. Empty until the picker asks for
     * them — it is one more request per sign-in and nothing else on the
     * settings page needs the answer.
     */
    private val _channels = MutableStateFlow<List<AccountChannel>>(emptyList())
    val channels: StateFlow<List<AccountChannel>> = _channels.asStateFlow()

    private val _channelsLoading = MutableStateFlow(false)
    private var channelsLoadingGeneration: Long? = null
    private var channelsRequestId = 0L
    val channelsLoading: StateFlow<Boolean> = _channelsLoading.asStateFlow()

    /**
     * The chosen channel's [AccountChannel.key], or null while the app is
     * acting as whichever channel YouTube Music serves by default.
     */
    private val _selectedChannelKey = MutableStateFlow(
        authStore.activeSession?.activeProfileId ?: authStore.channelPageId ?: authStore.channelDataSyncId,
    )
    val selectedChannelKey: StateFlow<String?> = _selectedChannelKey.asStateFlow()

    private val _selectedChannelName = MutableStateFlow(
        authStore.activeSession?.profiles?.firstOrNull { it.profileId == authStore.activeProfileId }?.name
            ?: authStore.channelName,
    )
    val selectedChannelName: StateFlow<String?> = _selectedChannelName.asStateFlow()

    /** Source of truth for Google sessions and their YouTube identities. */
    private val _googleAccounts = MutableStateFlow(authStore.sessions)
    val googleAccounts: StateFlow<List<GoogleAccountSession>> = _googleAccounts.asStateFlow()
    private val _activeAccountId = MutableStateFlow(authStore.activeSession?.accountId)
    val activeAccountId: StateFlow<String?> = _activeAccountId.asStateFlow()
    private val _activeProfileId = MutableStateFlow(authStore.activeProfileId)
    val activeProfileId: StateFlow<String?> = _activeProfileId.asStateFlow()

    private val _history = MutableStateFlow<UiState<List<Song>>>(UiState.Loading)
    val history: StateFlow<UiState<List<Song>>> = _history.asStateFlow()

    private val _library = MutableStateFlow<UiState<LibraryPage>>(UiState.Loading)
    val library: StateFlow<UiState<LibraryPage>> = _library.asStateFlow()

    /** In-memory cache is partitioned by account and profile; it is never shared. */
    private data class ListenerSnapshot(
        val account: Account?, val library: UiState<LibraryPage>,
        val history: UiState<List<Song>>, val playlists: List<UserPlaylist>,
        val owned: Map<String, Boolean>,
    )
    private val listenerCache = mutableMapOf<String, ListenerSnapshot>()

    /**
     * Album / artist / playlist pages, as a stack — opening an artist from an
     * album page and pressing back returns to the album, not to search.
     */
    private val _detailStack = MutableStateFlow<List<DetailPage>>(emptyList())
    val detailStack: StateFlow<List<DetailPage>> = _detailStack.asStateFlow()

    /**
     * The app's back stack: the routes pushed over the tabs, interleaved with
     * [detailStack]. Held here so it survives a configuration change along
     * with the release pages it is ordered against.
     */
    val navigator = AppNavigator(
        detailDepth = { _detailStack.value.size },
        popDetail = ::closeDetail,
        clearDetails = ::clearDetail,
    )

    /** UI-side continuation fetches that can be handed to the playback service. */
    private val fillInJobs = mutableMapOf<String, Job>()

    private val _releaseLibrary = MutableStateFlow<Map<String, LibraryState>>(emptyMap())

    /**
     * Library state of releases that are only a card on some page — the artist
     * page's top release — keyed by browse id. They have no page of their own on
     * the stack to carry it, so it is read off the release and kept here.
     */
    val releaseLibrary: StateFlow<Map<String, LibraryState>> = _releaseLibrary.asStateFlow()

    /** Reads whether the release [browseId] is saved, once; a no-op if already known. */
    fun loadReleaseLibrary(browseId: String) {
        if (browseId in _releaseLibrary.value) return
        val identity = Innertube.listenerGeneration
        viewModelScope.launch(Innertube.listenerContext(identity)) {
            if (identity != Innertube.listenerGeneration) return@launch
            YtMusicRepository.releaseLibraryState(browseId).getOrNull()?.let { state ->
                if (identity != Innertube.listenerGeneration) return@let
                _releaseLibrary.value += (browseId to state)
            }
        }
    }

    /** Saves the release [browseId] to the library or takes it out, as [toggleLibrary] does for a page. */
    fun toggleReleaseLibrary(browseId: String) {
        if (!requireSignIn()) return
        val identity = Innertube.listenerGeneration
        viewModelScope.launch(Innertube.listenerContext(identity)) {
            if (identity != Innertube.listenerGeneration) return@launch
            val current = _releaseLibrary.value[browseId]
                ?: YtMusicRepository.releaseLibraryState(browseId).getOrNull()
                ?: return@launch
            if (identity != Innertube.listenerGeneration) return@launch
            val target = !current.saved
            _releaseLibrary.value += (browseId to current.copy(saved = target))
            val result = YtMusicRepository.setSaved(current.playlistId, target)
            if (identity != Innertube.listenerGeneration) return@launch
            if (result.isSuccess) {
                libraryStale = true
            } else {
                _releaseLibrary.value += (browseId to current)
            }
        }
    }


    /** Set once per launch if GitHub has a release newer than this build. */
    val updateAvailable: StateFlow<AppUpdateChecker.UpdateInfo?> = AppUpdateChecker.available

    // ---- Ratings, library and playlists -------------------------------------

    /**
     * Ratings this session has set, which win over whatever the library feed
     * last said.
     *
     * Kept apart from the library rather than folded into it because the two
     * answer different questions: Liked Music is what YouTube knew when the
     * page was fetched, and this is what the user has done since. Layering
     * them ([likeStatuses]) means a tap shows immediately without the library
     * having to be re-fetched, and a later refresh can't undo it.
     */
    /** Every rating known for this account: the library's, then this session's. */
    val likeStatuses: StateFlow<Map<String, LikeStatus>> =
        combine(_library, LikeState.overrides) { library, overrides ->
            val liked = (library as? UiState.Success)?.data?.likedSongs
                ?.associate { it.videoId to LikeStatus.LIKE }
                .orEmpty()
            liked + overrides
        }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    fun likeStatusOf(videoId: String): LikeStatus =
        likeStatuses.value[videoId] ?: LikeStatus.INDIFFERENT

    /**
     * Sets (or clears) the thumbs rating on [videoId].
     *
     * Written to the screen first and rolled back if YouTube refuses. A rating
     * is a one-tap, low-stakes action taken while a song is playing; waiting
     * on a round trip before the heart fills reads as the tap not having
     * registered, and people tap again.
     */
    fun setLike(videoId: String, status: LikeStatus) {
        if (!requireSignIn()) return
        val generation = Innertube.listenerGeneration
        val previous = likeStatusOf(videoId)
        if (previous == status) return
        LikeState.set(videoId, status)
        viewModelScope.launch(Innertube.listenerContext(generation)) {
            if (generation != Innertube.listenerGeneration) return@launch
            YtMusicRepository.rate(videoId, status).fold(
                onSuccess = {
                    if (generation != Innertube.listenerGeneration) return@fold
                    // Liked Music is now out of date either way.
                    libraryStale = true
                    if (status != LikeStatus.LIKE) dropFromLikedLists(videoId)
                    // Clearing the heart means forgetting the song, not
                    // demoting it — see [forgetFromLibrary].
                    val unliked = previous == LikeStatus.LIKE &&
                        status == LikeStatus.INDIFFERENT
                    if (unliked) forgetFromLibrary(videoId)
                },
                onFailure = {
                    if (generation != Innertube.listenerGeneration) return@fold
                    LikeState.set(videoId, previous)
                },
            )
        }
    }

    /**
     * Takes an un-liked track out of the library as well, and reports whether
     * it did.
     *
     * Liking and saving are two independent flags on YouTube's side, and
     * clearing only the first leaves the song saved — still feeding the
     * Library tab's Artists shelf, still in the library feeds, with nowhere
     * left in this app to reach it and finish the job. Clearing the heart
     * reads as "forget this song", so it clears both.
     *
     * The token is fetched here rather than taken from [songMenu] because the
     * heart in the player never opens a menu, so there is often nothing
     * cached to take. One extra request, on an action nobody performs in bulk.
     * A song that was never saved has no removal token and this is a no-op.
     */
    private suspend fun forgetFromLibrary(videoId: String): Boolean {
        val identity = Innertube.listenerGeneration
        val menu = YtMusicRepository.songMenu(videoId).getOrNull() ?: return false
        if (identity != Innertube.listenerGeneration) return false
        val token = menu.removeFromLibraryToken?.takeIf { menu.inLibrary } ?: return false
        if (YtMusicRepository.setLibraryStatus(token).isFailure) return false
        if (identity != Innertube.listenerGeneration) return false
        // The menu may be the one on screen; don't leave it offering a
        // removal that has already happened.
        if (songMenuVideoId == videoId) _songMenu.value = _songMenu.value?.copy(inLibrary = false)
        return true
    }

    /**
     * Takes an un-liked track out of the lists that exist *because* it was
     * liked — the Library tab's Liked Music section, and the Liked Music page
     * itself if it happens to be open.
     *
     * Marking the library stale isn't enough on its own: that only acts when
     * the tab is next opened, and un-liking is nearly always done from inside
     * one of these two lists, looking straight at the row. Leaving it there
     * reads as the tap not having worked — the menu says "Like" again while
     * the song sits in Liked Music.
     *
     * Only ever removes. A track liked from somewhere else doesn't get spliced
     * into a list that YouTube orders for itself; the next fetch places it.
     */
    private fun dropFromLikedLists(videoId: String) {
        val library = (_library.value as? UiState.Success)?.data
        if (library != null && library.likedSongs.any { it.videoId == videoId }) {
            _library.value = UiState.Success(
                library.copy(likedSongs = library.likedSongs.filterNot { it.videoId == videoId }),
            )
        }
        _detailStack.value = _detailStack.value.map { page ->
            val songs = (page.songs as? UiState.Success)?.data
            if (page.browseId != YtMusicRepository.LIKED_MUSIC || songs == null) {
                page
            } else {
                page.copy(songs = UiState.Success(songs.filterNot { it.videoId == videoId }))
            }
        }
    }

    /** The heart: liked becomes neutral, anything else becomes liked. */
    fun toggleLike(videoId: String) = setLike(
        videoId,
        if (likeStatusOf(videoId) == LikeStatus.LIKE) LikeStatus.INDIFFERENT else LikeStatus.LIKE,
    )

    /** As [toggleLike], for the thumb-down. */
    fun toggleDislike(videoId: String): LikeStatus? {
        if (!requireSignIn()) return null
        val previous = likeStatusOf(videoId)
        setLike(
            videoId,
            if (previous == LikeStatus.DISLIKE) {
                LikeStatus.INDIFFERENT
            } else {
                LikeStatus.DISLIKE
            },
        )
        return previous
    }

    /**
     * Saves the album or playlist [browseId] to the library, or takes it out.
     *
     * Written to the screen first and rolled back if YouTube refuses, for the
     * same reason [setLike] is: it is one tap on a page the user is looking at,
     * and a control that waits on a round trip before it changes reads as a tap
     * that missed.
     *
     * A page with no [DetailPage.library] is one YouTube never offered to save
     * — a local page, an auto-playlist, a generated mix — and the UI has no
     * control on it to have been tapped, so this is a no-op rather than a guess.
     */
    fun toggleLibrary(browseId: String) {
        if (!requireSignIn()) return
        val current = _detailStack.value.firstOrNull { it.browseId == browseId }?.library ?: return
        val target = !current.saved
        setSavedOnPage(browseId, target)
        val identity = Innertube.listenerGeneration
        viewModelScope.launch(Innertube.listenerContext(identity)) {
            if (identity != Innertube.listenerGeneration) return@launch
            val result = YtMusicRepository.setSaved(current.playlistId, target)
            if (identity != Innertube.listenerGeneration) return@launch
            if (result.isSuccess) {
                // The Library tab's Albums/Playlists shelf is now out of date.
                libraryStale = true
            } else {
                setSavedOnPage(browseId, current.saved)
            }
        }
    }

    /**
     * Subscribes to the artist page [browseId]'s channel, or unsubscribes.
     *
     * The release equivalent is [toggleLibrary], and this behaves the same way:
     * optimistic, rolled back on refusal, and a no-op on a page whose header
     * never offered a subscribe button — a signed-out response among them.
     */
    fun toggleSubscription(browseId: String) {
        if (!requireSignIn()) return
        val current = _detailStack.value
            .firstOrNull { it.browseId == browseId }?.subscription ?: return
        val target = !current.subscribed
        setSubscribedOnPage(browseId, target)
        val identity = Innertube.listenerGeneration
        viewModelScope.launch(Innertube.listenerContext(identity)) {
            if (identity != Innertube.listenerGeneration) return@launch
            val result = YtMusicRepository.setSubscribed(current.channelId, target)
            if (identity != Innertube.listenerGeneration) return@launch
            if (result.isSuccess) {
                // The Library tab's Subscriptions shelf is now out of date.
                libraryStale = true
            } else {
                setSubscribedOnPage(browseId, current.subscribed)
            }
        }
    }

    /** As [setSavedOnPage], for the artist header's subscribe button. */
    private fun setSubscribedOnPage(browseId: String, subscribed: Boolean) {
        _detailStack.value = _detailStack.value.map { page ->
            val subscription = page.subscription
            if (page.browseId != browseId || subscription == null) {
                page
            } else {
                page.copy(subscription = subscription.copy(subscribed = subscribed))
            }
        }
    }

    /**
     * Restates whether a page is saved. By id rather than by index: the user may
     * have pushed or popped pages while the write was in flight.
     */
    private fun setSavedOnPage(browseId: String, saved: Boolean) {
        _detailStack.value = _detailStack.value.map { page ->
            val library = page.library
            if (page.browseId != browseId || library == null) {
                page
            } else {
                page.copy(library = library.copy(saved = saved))
            }
        }
    }

    /**
     * The open track menu's account state, or null while it is still being
     * fetched. Only one menu can be open at a time, so one slot is enough.
     */
    private val _songMenu = MutableStateFlow<SongMenu?>(null)
    val songMenu: StateFlow<SongMenu?> = _songMenu.asStateFlow()

    private var songMenuJob: Job? = null
    private var songMenuVideoId: String? = null

    /** In-flight liked-library continuation sync — see [syncLikedMusic]. */
    private var likedSyncJob: Job? = null

    /**
     * Loads the account state behind an opening track menu — the library
     * tokens, and any rating the response happens to state.
     *
     * The rating is only ever taken when it *adds* something: a LIKE or a
     * DISLIKE the library couldn't have told us, such as a disliked track or
     * one liked past the tenth page of Liked Music. An INDIFFERENT is
     * discarded.
     *
     * That asymmetry is not fussiness. This lookup reads a watch queue, and a
     * watch queue routinely renders a liked track with no rating on it at all;
     * believing that silence downgraded songs sitting in Liked Music to
     * "not liked" a beat after their menu opened — the label changing under
     * the user, with no request sent and nothing removed.
     */
    fun loadSongMenu(videoId: String?) {
        songMenuJob?.cancel()
        songMenuVideoId = videoId
        _songMenu.value = null
        if (videoId == null || !_signedIn.value) return
        val identity = Innertube.listenerGeneration
        songMenuJob = viewModelScope.launch(Innertube.listenerContext(identity)) {
            val menu = YtMusicRepository.songMenu(videoId).getOrNull() ?: return@launch
            currentCoroutineContext().ensureActive()
            if (identity != Innertube.listenerGeneration || songMenuVideoId != videoId) return@launch
            _songMenu.value = menu
            LikeState.rememberStated(videoId, menu.likeStatus)
        }
    }

    /** The account's own playlists, for the picker and the library tab. */
    private val _playlists = MutableStateFlow<List<UserPlaylist>>(emptyList())
    val playlists: StateFlow<List<UserPlaylist>> = _playlists.asStateFlow()

    private val _playlistsLoading = MutableStateFlow(false)
    val playlistsLoading: StateFlow<Boolean> = _playlistsLoading.asStateFlow()

    /** Re-fetched rather than cached for the session: playlists are edited here. */
    fun loadPlaylists() {
        if (!_signedIn.value || _playlistsLoading.value) return
        // The library page carries this same feed and publishes it (see
        // [fetchLibrary]), so asking for it again while that load is in flight
        // would page the same list twice at the same moment.
        if (libraryFetching) return
        val identity = listenerKey()
        _playlistsLoading.value = true
        val generation = Innertube.listenerGeneration
        // Signed-in only, and the picker's list is paged to MAX_PAGES, so this
        // is the second half of what a signed-in Library tab costs: a mark here
        // and in the library's own load says whether the same feed is still
        // being read twice at launch, which is a question about the timeline
        // that reading the code cannot settle.
        com.music.bitchord.data.LoadMarks.begin("playlists.load")
        viewModelScope.launch(Innertube.listenerContext(generation)) {
            if (generation != Innertube.listenerGeneration) return@launch
            YtMusicRepository.userPlaylists().onSuccess {
                if (identity == listenerKey() && generation == Innertube.listenerGeneration) {
                    _playlists.value = it
                    com.music.bitchord.data.LoadMarks.emit(
                        "playlists.content",
                        com.music.bitchord.data.LoadMarks.since("playlists.load") ?: 0L,
                    )
                    com.music.bitchord.data.LoadMarks.count("playlists.count", it.size)
                }
            }
            if (identity == listenerKey() && generation == Innertube.listenerGeneration) _playlistsLoading.value = false
        }
    }

    /**
     * The library feed's Playlists shelf, rewritten by [edit].
     *
     * Every playlist edit has to do this by hand, because the library tab reads
     * `_library` and nothing else — [playlists] is the picker's list, not the
     * tab's — so a rename that only updated that list left the card on screen
     * still bearing the old name.
     *
     * Re-fetching instead is what this replaces, and it did not work: YouTube's
     * `FEmusic_liked_playlists` is eventually consistent, and a fetch fired the
     * moment an edit returns reliably answers with the state from *before* it.
     * So the edit was applied, the feed denied it, and the denial is what
     * reached the screen — the bug this exists to fix. The re-fetch still
     * happens, via [libraryStale], once the tab is next opened and the feed has
     * caught up.
     *
     * A shelf that isn't there yet is created by [edit] returning rows for it
     * (a first playlist has no shelf to add to), and one left empty is dropped —
     * see [LibraryScreen], which draws the create tile with or without a shelf.
     */
    private fun editPlaylistShelf(edit: (List<ShelfItem>) -> List<ShelfItem>) {
        val page = (_library.value as? UiState.Success)?.data ?: return
        val existing = page.shelves.firstOrNull { it.title == YtMusicRepository.PLAYLISTS_SHELF }
        val items = edit(existing?.items.orEmpty())
        if (items == existing?.items) return
        val shelves = when {
            existing == null && items.isEmpty() -> return
            // No shelf yet: this is the account's first playlist, so the feed
            // has never had one to send. Leads the page, as the feed orders it.
            existing == null ->
                listOf(HomeShelf(YtMusicRepository.PLAYLISTS_SHELF, items)) + page.shelves
            // Emptied by deleting the last playlist. Dropped rather than left as
            // a heading over nothing; the create tile is drawn either way.
            items.isEmpty() -> page.shelves.filterNot { it === existing }
            else -> page.shelves.map { if (it === existing) existing.copy(items = items) else it }
        }
        _library.value = UiState.Success(page.copy(shelves = shelves))
    }

    /**
     * Restates a playlist's name everywhere it is currently drawn: its card in
     * the library, the picker's list, and its own open page — header and top
     * bar both, which read [DetailPage.title].
     */
    private fun setPlaylistTitle(playlist: UserPlaylist, title: String) {
        _playlists.value = _playlists.value.map {
            if (it.playlistId == playlist.playlistId) it.copy(title = title) else it
        }
        editPlaylistShelf { items ->
            items.map { if (it.browseId == playlist.browseId) it.copy(title = title) else it }
        }
        _detailStack.value = _detailStack.value.map {
            if (it.browseId == playlist.browseId) it.copy(title = title) else it
        }
    }

    /**
     * Adds [song] to every playlist in [playlists] — the picker's ticked rows —
     * and reports how each went, once, when they all have.
     *
     * Not optimistic, unlike a rating: the picker closes on the tap and there is
     * nothing left of it to update, and a playlist that shows a track it turned
     * out not to have taken is worse than one that shows it a moment late. The
     * playlist's own page is the exception — see [addOne].
     *
     * YouTube itself has no objection to a duplicate row, so whether the track
     * is already there is checked here, against the playlist's open page or a
     * fresh fetch of it, and a real duplicate is never sent.
     *
     * One at a time rather than all at once: each check reads the playlist it
     * is about, and a burst of parallel edits is exactly what YouTube answers
     * with a rate limit. The duplicate check is per playlist, so a track
     * already in one of them is skipped there and still added to the rest.
     */
    fun addToPlaylists(
        playlists: List<UserPlaylist>,
        song: Song,
        onResult: (added: Int, alreadyThere: Int, failed: Int) -> Unit = { _, _, _ -> },
    ) {
        if (!requireSignIn() || playlists.isEmpty()) return
        val identity = com.music.bitchord.data.innertube.Innertube.listenerGeneration
        viewModelScope.launch(Innertube.listenerContext(identity)) {
            if (identity != com.music.bitchord.data.innertube.Innertube.listenerGeneration) return@launch
            val outcomes = mutableListOf<AddOutcome>()
            for (playlist in playlists) {
                if (identity != com.music.bitchord.data.innertube.Innertube.listenerGeneration) return@launch
                outcomes += addOne(playlist, song, identity)
            }
            if (identity != com.music.bitchord.data.innertube.Innertube.listenerGeneration) return@launch
            onResult(
                outcomes.count { it == AddOutcome.ADDED },
                outcomes.count { it == AddOutcome.ALREADY_THERE },
                outcomes.count { it == AddOutcome.FAILED },
            )
        }
    }

    private enum class AddOutcome { ADDED, ALREADY_THERE, FAILED }

    private suspend fun addOne(playlist: UserPlaylist, song: Song, identity: Long): AddOutcome {
        val openSongs = (_detailStack.value.firstOrNull { it.browseId == playlist.browseId }
            ?.songs as? UiState.Success)?.data
        val known = openSongs
            ?: YtMusicRepository.allSongs(playlist.browseId).getOrNull()
        if (identity != com.music.bitchord.data.innertube.Innertube.listenerGeneration) return AddOutcome.FAILED
        if (known?.any { it.videoId == song.videoId } == true) return AddOutcome.ALREADY_THERE
        return YtMusicRepository.addToPlaylist(playlist.playlistId, listOf(song.videoId)).fold(
            onSuccess = { added ->
                if (identity != com.music.bitchord.data.innertube.Innertube.listenerGeneration) return@fold AddOutcome.FAILED
                libraryStale = true
                // The playlist's page may be open behind the picker — it is
                // reachable from a row's own menu on it — so the track goes
                // into it for the same reason [addSuggestedSong] does.
                appendToOpenPlaylist(playlist.browseId, song, added[song.videoId])
                AddOutcome.ADDED
            },
            onFailure = { AddOutcome.FAILED },
        )
    }

    /**
     * Creates a playlist, seeded with [song] when the flow started from a
     * track's menu — one request, so it can't half-succeed into an empty
     * playlist the user has to add to again.
     */
    fun createPlaylist(title: String, privacy: PlaylistPrivacy, song: Song? = null) {
        if (!requireSignIn()) return
        val name = title.trim().ifBlank { text(R.string.new_playlist) }
        val identity = com.music.bitchord.data.innertube.Innertube.listenerGeneration
        viewModelScope.launch(Innertube.listenerContext(identity)) {
            if (identity != com.music.bitchord.data.innertube.Innertube.listenerGeneration) return@launch
            YtMusicRepository.createPlaylist(
                title = name,
                privacy = privacy,
                videoIds = listOfNotNull(song?.videoId),
            ).fold(
                onSuccess = { playlistId ->
                    if (identity != com.music.bitchord.data.innertube.Innertube.listenerGeneration) return@fold
                    // Nothing to look up for a playlist this account has just
                    // made: it is the owner by construction, so its card is
                    // editable the moment it appears rather than one request
                    // after someone holds it.
                    setPlaylistOwned("VL$playlistId", true)
                    libraryStale = true
                    val created = UserPlaylist(
                        playlistId = playlistId,
                        title = name,
                        // Only what this request itself establishes. Both
                        // surfaces that draw it leave a blank one out, so an
                        // unseeded playlist gets a card of just its name rather
                        // than a guess at what the feed will call it.
                        subtitle = if (song != null) "1 song" else "",
                        thumbnailUrl = song?.thumbnailUrl,
                    )
                    // Drawn from what was just sent rather than waited for: the
                    // library feed does not have this playlist yet, and the
                    // fetch that used to run here answered without it — see
                    // [editPlaylistShelf]. Leads the shelf because it is the
                    // newest, which is the order the feed itself comes in.
                    _playlists.value = listOf(created) +
                        _playlists.value.filterNot { it.playlistId == created.playlistId }
                    editPlaylistShelf { items ->
                        listOf(
                            ShelfItem(
                                title = created.title,
                                subtitle = created.subtitle,
                                thumbnailUrl = created.thumbnailUrl,
                                videoId = null,
                                browseId = created.browseId,
                            ),
                        ) + items.filterNot { it.browseId == created.browseId }
                    }
                },
                onFailure = {},
            )
        }
    }

    private val _playlistImportResult = MutableStateFlow<PlaylistImportResult?>(null)
    val playlistImportResult: StateFlow<PlaylistImportResult?> = _playlistImportResult.asStateFlow()

    fun consumePlaylistImportResult(result: PlaylistImportResult) {
        // Do not let an older collector clear a newer operation's outcome.
        if (_playlistImportResult.value === result) _playlistImportResult.value = null
    }

    fun createPlaylistWithVideoIds(
        title: String,
        privacy: PlaylistPrivacy,
        videoIds: List<String>,
        songs: List<Song> = emptyList(),
        /** Called for complete remote imports or the existing local fallback only. */
        onResult: ((browseId: String?, title: String, savedLocally: Boolean) -> Unit)? = null,
    ) {
        val name = title.trim().ifBlank { text(R.string.new_playlist) }
        val identity = com.music.bitchord.data.innertube.Innertube.listenerGeneration
        val signedIn = authStore.isSignedIn
        _playlistImportResult.value = null
        viewModelScope.launch(Innertube.listenerContext(identity)) {
            var browseId: String? = null
            var confirmed = 0
            var creationAttempted = false
            fun current() = identity == com.music.bitchord.data.innertube.Innertube.listenerGeneration
            fun recordResult(complete: Boolean, local: Boolean = false) {
                _playlistImportResult.value = PlaylistImportResult(
                    name, browseId, videoIds.size, confirmed, complete, local, identity, !current(),
                    creationAttempted = creationAttempted,
                )
            }
            if (!current()) { recordResult(false); return@launch }
            if (signedIn) {
                val initialBatch = videoIds.take(50)
                creationAttempted = true
                val createdId = YtMusicRepository.createPlaylist(name, privacy, initialBatch)
                if (!current()) { recordResult(false); return@launch }
                val playlistId = createdId.getOrNull()
                if (playlistId != null) {
                    browseId = "VL$playlistId"
                    confirmed = initialBatch.size
                    var complete = true
                    for (chunk in videoIds.drop(50).chunked(50)) {
                        if (!current()) { recordResult(false); return@launch }
                        val added = YtMusicRepository.addToPlaylist(playlistId, chunk)
                        if (!current()) { recordResult(false); return@launch }
                        if (added.isFailure) { complete = false; break }
                        confirmed += chunk.size
                    }
                    setPlaylistOwned(browseId, true)
                    libraryStale = true
                    val created = UserPlaylist(
                        playlistId = playlistId, title = name,
                        // Failed writes may have reached the server. Omit an
                        // unproven total; the result carries confirmed progress.
                        subtitle = if (complete) "${confirmed} songs" else "",
                        thumbnailUrl = null,
                    )
                    _playlists.value = listOf(created) +
                        _playlists.value.filterNot { it.playlistId == created.playlistId }
                    editPlaylistShelf { items ->
                        listOf(ShelfItem(
                            title = created.title, subtitle = created.subtitle,
                            thumbnailUrl = created.thumbnailUrl, videoId = null,
                            browseId = created.browseId,
                        )) + items.filterNot { it.browseId == created.browseId }
                    }
                    recordResult(complete)
                    // Do not emit the old full-success callback for a partial
                    // import. Explicit partial feedback is a separate UI change.
                    if (complete) onResult?.invoke(created.browseId, created.title, false)
                    return@launch
                }
            }
            if (!current()) { recordResult(false); return@launch }
            // Preserve the existing local fallback only when creation failed
            // before a remote playlist id was confirmed. Never add a second
            // local copy after a partially completed remote import.
            val local = com.music.bitchord.data.spotify.LocalPlaylistStore.savePlaylist(name, songs)
            browseId = local.browseId
            confirmed = songs.size
            recordResult(complete = true, local = true)
            onResult?.invoke(local.browseId, local.title, true)
        }
    }

    /**
     * Drops [song] from the playlist page it is being read on, and takes the
     * row out from under the reader rather than waiting for a re-fetch.
     */
    fun removeFromPlaylist(browseId: String, song: Song) {
        val setVideoId = song.setVideoId ?: return
        if (!requireSignIn()) return
        val playlistId = browseId.removePrefix("VL")
        val identity = com.music.bitchord.data.innertube.Innertube.listenerGeneration
        val shown = (_detailStack.value.firstOrNull { it.browseId == browseId }?.songs
            as? UiState.Success)?.data
        val removed = shown?.let { PlaylistRowEdit.remove(it, setVideoId) }
        // Written to the screen first, like a rating or a save: the row goes out
        // from under the reader rather than after a round trip.
        removed?.let { setPlaylistSongs(browseId, it.songs) }
        viewModelScope.launch(Innertube.listenerContext(identity)) {
            if (identity != com.music.bitchord.data.innertube.Innertube.listenerGeneration) return@launch
            YtMusicRepository.removeFromPlaylist(
                playlistId,
                listOf(setVideoId to song.videoId),
            ).fold(
                onSuccess = {
                    if (identity != com.music.bitchord.data.innertube.Innertube.listenerGeneration) return@fold
                    libraryStale = true
                },
                onFailure = {
                    if (identity != com.music.bitchord.data.innertube.Innertube.listenerGeneration) return@fold
                    // Refused: the row goes back exactly where it was, and the
                    // screen says why rather than leaving the reader to guess.
                    removed?.let { putBack ->
                        val now = (_detailStack.value.firstOrNull { it.browseId == browseId }?.songs
                            as? UiState.Success)?.data
                        if (now != null) setPlaylistSongs(browseId, PlaylistRowEdit.restore(now, putBack))
                    }
                    reportActionFailure(R.string.something_went_wrong)
                },
            )
        }
    }

    /** Replaces one open playlist page's rows, leaving every other page alone. */
    private fun setPlaylistSongs(browseId: String, songs: List<Song>) {
        _detailStack.value = _detailStack.value.map { page ->
            if (page.browseId == browseId && page.songs is UiState.Success) {
                page.copy(songs = UiState.Success(songs))
            } else {
                page
            }
        }
    }

    /**
     * Adds one of [DetailPage.suggestedSongs] to the playlist it was suggested
     * for: out of that section, and into the track list above it.
     *
     * Both halves, because either alone is a worse answer than doing nothing.
     * Only removing it — which is what this used to do — reads as the track
     * having been discarded rather than added: it leaves the Suggested list and
     * turns up nowhere, and the playlist it was added to looks unchanged until
     * the page is closed and reopened. Only adding it would leave YouTube still
     * suggesting a track that is now in the playlist.
     *
     * The row goes in complete, per-entry id included, because
     * [YtMusicRepository.addToPlaylist] reports the one it was just filed
     * under — so "Remove from this playlist" works on it immediately rather
     * than after a re-fetch. A response that named no id still adds the row;
     * it just can't offer to take it back out yet.
     */
    fun addSuggestedSong(browseId: String, song: Song) {
        if (!requireSignIn()) return
        val playlistId = browseId.removePrefix("VL")
        val identity = com.music.bitchord.data.innertube.Innertube.listenerGeneration
        // Both halves go up straight away — out of Suggested, into the list
        // above it — and both are undone if YouTube refuses. The entry id is
        // filled in when the answer names it, so "Remove from this playlist"
        // works on the row the moment it appears.
        takeSuggestedSong(browseId, song)
        viewModelScope.launch(Innertube.listenerContext(identity)) {
            if (identity != com.music.bitchord.data.innertube.Innertube.listenerGeneration) return@launch
            YtMusicRepository.addToPlaylist(playlistId, listOf(song.videoId)).fold(
                onSuccess = { added ->
                    if (identity != com.music.bitchord.data.innertube.Innertube.listenerGeneration) return@fold
                    libraryStale = true
                    adoptSuggestedSong(browseId, song.videoId, added[song.videoId])
                },
                onFailure = {
                    if (identity != com.music.bitchord.data.innertube.Innertube.listenerGeneration) return@fold
                    undoSuggestedSong(browseId, song)
                    reportActionFailure(R.string.something_went_wrong)
                },
            )
        }
    }

    /** The optimistic half of [addSuggestedSong]: out of Suggested, into the playlist above. */
    private fun takeSuggestedSong(browseId: String, song: Song) {
        _detailStack.value = _detailStack.value.map { page ->
            if (page.browseId != browseId) {
                page
            } else {
                page.copy(suggestedSongs = page.suggestedSongs.filterNot { it.videoId == song.videoId })
            }
        }
        appendToOpenPlaylist(browseId, song, setVideoId = null)
    }

    /** The row that went in optimistically takes the entry id YouTube just named. */
    private fun adoptSuggestedSong(browseId: String, videoId: String, setVideoId: String?) {
        if (setVideoId == null) return
        _detailStack.value = _detailStack.value.map { page ->
            val songs = (page.songs as? UiState.Success)?.data ?: return@map page
            if (page.browseId != browseId) return@map page
            page.copy(
                songs = UiState.Success(
                    songs.map { row ->
                        if (row.videoId == videoId && row.setVideoId == null) row.copy(setVideoId = setVideoId) else row
                    },
                ),
            )
        }
    }

    /** A refused [addSuggestedSong]: the row leaves the playlist again and returns to Suggested. */
    private fun undoSuggestedSong(browseId: String, song: Song) {
        _detailStack.value = _detailStack.value.map { page ->
            if (page.browseId != browseId) return@map page
            val songs = (page.songs as? UiState.Success)?.data
            page.copy(
                songs = songs?.let { rows ->
                    UiState.Success(rows.filterNot { it.videoId == song.videoId && it.setVideoId == null })
                } ?: page.songs,
                suggestedSongs = page.suggestedSongs + song,
            )
        }
    }

    /**
     * Puts [song] at the end of the playlist page at [browseId], if that page
     * is open — where YouTube itself puts it, so the order survives the next
     * fetch.
     *
     * An empty playlist counts as open: it renders as an empty-state message, and the
     * first track added to one has to replace that message rather than be
     * dropped for want of a list to join. Only that message, though — any other
     * error is a page that failed to load, whose real contents are unknown, and
     * answering it with a one-track listing would be a playlist invented out of
     * a network failure. A page still loading is left alone too: the fetch in
     * flight is newer than this and will land with the addition already in it.
     */
    private fun appendToOpenPlaylist(browseId: String, song: Song, setVideoId: String?) {
        val added = song.copy(setVideoId = setVideoId)
        _detailStack.value = _detailStack.value.map { page ->
            if (page.browseId != browseId) return@map page
            val songs = when (val state = page.songs) {
                is UiState.Success -> state.data
                is UiState.Error -> if (state.message == text(R.string.no_tracks_here)) emptyList() else return@map page
                UiState.Loading -> return@map page
            }
            // Already there — a track added twice is two real entries on
            // YouTube's side, but a duplicate row from a double tap is not
            // something the user asked for.
            if (songs.any { it.videoId == song.videoId }) return@map page
            page.copy(
                songs = UiState.Success(
                    songs + added.copy(
                        thumbnailUrl = added.thumbnailUrl ?: page.thumbnailUrl,
                    ),
                ),
            )
        }
    }

    /**
     * Renames a playlist, and says so everywhere it is named — see
     * [setPlaylistTitle]. Renaming is nearly always done from the playlist's
     * own page or its card, so there is always something on screen still
     * showing the old name.
     */
    fun renamePlaylist(playlist: UserPlaylist, title: String) {
        if (!requireSignIn()) return
        val name = title.trim()
        if (name.isBlank() || name == playlist.title) return
        val identity = com.music.bitchord.data.innertube.Innertube.listenerGeneration
        // The name goes up everywhere it is shown straight away — the card, the
        // page, the picker — and comes back if YouTube refuses.
        setPlaylistTitle(playlist, name)
        viewModelScope.launch(Innertube.listenerContext(identity)) {
            if (identity != com.music.bitchord.data.innertube.Innertube.listenerGeneration) return@launch
            YtMusicRepository.renamePlaylist(playlist.playlistId, name).fold(
                onSuccess = {
                    if (identity != com.music.bitchord.data.innertube.Innertube.listenerGeneration) return@fold
                    libraryStale = true
                },
                onFailure = {
                    if (identity != com.music.bitchord.data.innertube.Innertube.listenerGeneration) return@fold
                    // The new name was on screen the moment it was typed; a
                    // refusal puts the old one back and says so.
                    setPlaylistTitle(playlist.copy(title = name), playlist.title)
                    reportActionFailure(R.string.something_went_wrong)
                },
            )
        }
    }

    /**
     * The playlist's entries as they stand on YouTube, for the reorder page —
     * see [YtMusicRepository.playlistEntries] for why not the open page's list.
     */
    fun loadPlaylistEntries(playlist: UserPlaylist, onResult: (Result<List<Song>>) -> Unit) {
        if (!requireSignIn()) return onResult(Result.failure(IllegalStateException("signed out")))
        val identity = com.music.bitchord.data.innertube.Innertube.listenerGeneration
        viewModelScope.launch(Innertube.listenerContext(identity)) {
            if (identity != com.music.bitchord.data.innertube.Innertube.listenerGeneration) return@launch
            val result = YtMusicRepository.playlistEntries(playlist.browseId)
            if (identity == com.music.bitchord.data.innertube.Innertube.listenerGeneration) onResult(result)
        }
    }

    /**
     * Saves a new running order for [playlist], sent as the fewest moves that
     * get from [original] to [reordered], and puts the open page — if this
     * playlist's is — into that order straight away rather than after a
     * re-fetch the feed may answer with the old order.
     */
    fun reorderPlaylist(
        playlist: UserPlaylist,
        original: List<Song>,
        reordered: List<Song>,
        onResult: (Boolean) -> Unit = {},
    ) {
        if (!requireSignIn()) return onResult(false)
        val identity = com.music.bitchord.data.innertube.Innertube.listenerGeneration
        viewModelScope.launch(Innertube.listenerContext(identity)) {
            if (identity != com.music.bitchord.data.innertube.Innertube.listenerGeneration) return@launch
            YtMusicRepository.reorderPlaylist(
                playlist.playlistId,
                current = original.mapNotNull { it.setVideoId },
                target = reordered.mapNotNull { it.setVideoId },
            ).fold(
                onSuccess = {
                    if (identity != com.music.bitchord.data.innertube.Innertube.listenerGeneration) return@fold
                    libraryStale = true
                    _detailStack.value = _detailStack.value.map { page ->
                        if (page.browseId != playlist.browseId || page.songs !is UiState.Success) {
                            page
                        } else {
                            page.copy(songs = UiState.Success(reordered.withArtwork(page.thumbnailUrl)))
                        }
                    }
                    onResult(true)
                },
                onFailure = {
                    if (identity == com.music.bitchord.data.innertube.Innertube.listenerGeneration) onResult(false)
                },
            )
        }
    }

    fun deletePlaylist(playlist: UserPlaylist) {
        if (!requireSignIn()) return
        val identity = com.music.bitchord.data.innertube.Innertube.listenerGeneration
        viewModelScope.launch(Innertube.listenerContext(identity)) {
            if (identity != com.music.bitchord.data.innertube.Innertube.listenerGeneration) return@launch
            YtMusicRepository.deletePlaylist(playlist.playlistId).fold(
                onSuccess = {
                    if (identity != com.music.bitchord.data.innertube.Innertube.listenerGeneration) return@fold
                    _playlists.value = _playlists.value
                        .filterNot { it.playlistId == playlist.playlistId }
                    // The card in the library tab, which is the surface the
                    // deletion was almost certainly ordered from — and which the
                    // re-fetch that used to stand in for this left in place; see
                    // [editPlaylistShelf].
                    editPlaylistShelf { items ->
                        items.filterNot { it.browseId == playlist.browseId }
                    }
                    // Its page may be the one open; a deleted playlist has
                    // nothing left to show.
                    _detailStack.value = _detailStack.value
                        .filterNot { it.browseId == playlist.browseId }
                    navigator.onDetailStackShrunk(_detailStack.value.size)
                    libraryStale = true
                },
                onFailure = {
                    // Not optimistic, unlike the others: a delete also pops the
                    // page it was ordered from, and putting a popped page back
                    // leaves the navigator disagreeing with the stack. The
                    // request goes first — and a refusal is said out loud
                    // instead of the dialog closing on nothing.
                    if (identity != com.music.bitchord.data.innertube.Innertube.listenerGeneration) return@fold
                    reportActionFailure(R.string.something_went_wrong)
                },
            )
        }
    }

    /**
     * Whether [browseId] is a playlist this account can be asked to edit.
     *
     * Only ever yes for a playlist [playlistOwned] has confirmed the account
     * made. "In this account's library" is not the same thing and cannot stand
     * in for it: `FEmusic_liked_playlists` lists a playlist saved from someone
     * else in exactly the shape it lists one this account created, so a lookup
     * in [playlists] alone called a stranger's playlist editable and the menus
     * offered Rename and Delete on it — neither of which YouTube would have
     * honoured.
     *
     * Strict rather than permissive-until-proven, so that every surface gives
     * the same answer for the same playlist. The permissive version was right on
     * a playlist's own page — where the page load supplies the answer — and
     * wrong on a card until that page had been opened once, which is a menu that
     * changes its mind about what a playlist is depending on where it is held.
     */
    fun editablePlaylist(browseId: String?): UserPlaylist? {
        if (browseId == null || _playlistOwned.value[browseId] != true) return null
        return _playlists.value.firstOrNull { it.browseId == browseId }
    }

    /**
     * Which playlists in this account's library the account actually made, by
     * browse id — see
     * [com.music.bitchord.data.innertube.InnertubeParser.parsePlaylistOwned].
     * An id absent from the map is one nothing has asked about yet, which is not
     * the same as a no.
     *
     * Observable, because the answer routinely arrives after whatever wanted it
     * is already on screen: a card's menu opens with nothing fetched, and the
     * rows that depend on this appear as [resolvePlaylistOwnership] answers.
     */
    private val _playlistOwned = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    val playlistOwned: StateFlow<Map<String, Boolean>> = _playlistOwned.asStateFlow()

    /**
     * Finds out who made the playlist at [browseId], if it isn't already known.
     *
     * Only the playlist's own page states this, so a surface that has no page —
     * a card in the library, a search result — has to ask for one. Which is why
     * this is on demand rather than swept up front: the alternative is a request
     * per playlist every time the library loads, for a question most of them
     * will never be asked.
     *
     * Silent about anything that isn't a playlist in this account's library.
     * Nothing else can be renamed or deleted whatever the answer, so asking
     * would be a request spent to rule out what was never on offer.
     */
    fun resolvePlaylistOwnership(browseId: String?) {
        if (!_signedIn.value || browseId == null) return
        if (browseId in _playlistOwned.value || browseId in ownershipInFlight) return
        if (_playlists.value.none { it.browseId == browseId }) return
        ownershipInFlight += browseId
        val identity = Innertube.listenerGeneration
        viewModelScope.launch(Innertube.listenerContext(identity)) {
            if (identity != Innertube.listenerGeneration) return@launch
            YtMusicRepository.playlistOwned(browseId).onSuccess { owned ->
                if (identity != Innertube.listenerGeneration) return@onSuccess
                if (owned != null) setPlaylistOwned(browseId, owned)
            }
            // Release only this listener's marker. Account clearing removes
            // old markers; a late completion must not clear a newer lookup.
            // A current-listener failure remains retryable.
            if (identity == Innertube.listenerGeneration) ownershipInFlight -= browseId
        }
    }

    /** Guards against a second lookup while the first is still out. */
    private val ownershipInFlight = mutableSetOf<String>()

    private fun setPlaylistOwned(browseId: String, owned: Boolean) {
        _playlistOwned.value = _playlistOwned.value + (browseId to owned)
    }


    /**
     * Guards every account write. All of them are signed-in-only, and the UI
     * hides them for guests — this is the backstop for a session that expired
     * between the menu opening and the tap.
     */
    private fun requireSignIn(): Boolean = _signedIn.value

    /**
     * Whether the library needs re-fetching. Set by every write above and
     * acted on when the tab is next opened, for the same reason [homeStale]
     * exists: rearranging a page under whoever is reading it is worse than
     * showing it a moment out of date.
     */
    /**
     * A one-line message for the screen, as a string resource, when an edit was
     * refused.
     *
     * The edits below are written to the screen first and rolled back when
     * YouTube says no. A rollback on its own is not feedback: the row coming
     * back reads as nothing having happened, so each refusal says so too.
     */
    private val _actionFailures = MutableSharedFlow<Int>(
        extraBufferCapacity = 4,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val actionFailures: SharedFlow<Int> = _actionFailures.asSharedFlow()

    private fun reportActionFailure(stringRes: Int) {
        _actionFailures.tryEmit(stringRes)
    }

    private var libraryStale = false
        set(value) {
            field = value
            // Everything that makes the tab stale makes the ids it seeded stale
            // too: a like, an unlike, a save and a playlist edit all land here.
            if (value) likedIdSync.libraryChanged()
        }

    /**
     * When this process last paged the whole Liked Music collection into
     * [LikeState].
     *
     * Opening the Library tab follows that collection's continuation chain to
     * the end: one request per hundred liked tracks, for ids this process is
     * already holding, every time the tab is opened. Fifteen minutes, or until
     * something changes the library — see the [libraryStale] setter above and
     * [refresh], which invalidates it for a manual pull-to-refresh.
     *
     * Fifteen rather than longer because the one thing this cannot see is a
     * like made on another device, and rather than shorter because that is the
     * only thing it costs: a like made here is reflected immediately by
     * [setLike] itself, not by this sync.
     */
    private val likedIdSync = LikedIdSync(LIKED_SYNC_TTL_MS)

    /** Call when the library tab becomes visible. */
    fun onLibraryShown() {
        loadPlaylists()
        // A launch that deferred the library to Home's first page (see the
        // constructor) is still behind it when the tab is opened first; this
        // makes the tab's own visit the thing that loads it rather than the
        // wait.
        if (_library.value is UiState.Loading) loadLibrary()
        if (!libraryStale) return
        libraryStale = false
        if (_library.value is UiState.Success) refresh(Feed.LIBRARY)
    }

    init {
        startSearchPipeline()
        startSuggestPipeline()
        startTypeaheadMediaPipeline()
        loadHome()
        // Explore waits for its tab (see [onExploreShown]): its category list
        // and the dozen-odd artwork browses after it went out at launch with
        // Home's own requests, to the same host, for a page not yet opened.
        //
        // The signed-in listener's Library waits for Home's first page for the
        // same reason, and a heavier one: that feed is five browsed shelves
        // plus the liked collection, each up to [YtMusicRepository.MAX_PAGES]
        // pages, and the liked-music chain that follows it to exhaustion — all
        // of it beside Home's three requests on one connection. Signed out,
        // launch is those three and nothing else; this is what the account
        // added to it. Every one of them fills a tab nobody has opened yet.
        if (_signedIn.value) {
            viewModelScope.launch {
                _home.first { it !is UiState.Loading }
                if (!_signedIn.value) return@launch
                loadLibrary()
                loadAccount()
                loadPlaylists()
            }
        }
        viewModelScope.launch {
            // drop(1): the current value is just the count so far, not a play.
            PlaybackTracker.registeredPlays.drop(1).collect { homeStale = true }
        }
        viewModelScope.launch {
            BoundedContextRequests.snapshot.collect { snapshot ->
                snapshot?.let(::applyBoundedContextSnapshot)
            }
        }
        viewModelScope.launch {
            AppSettings.filterNonMusicAudio.drop(1).collect {
                if (_detailStack.value.any { page -> page.browseId == "local:all" }) {
                    reloadLocalDetail("local:all")
                }
            }
        }
        viewModelScope.launch {
            // Emptied from Settings while the folder sits open underneath.
            AudioCache.contentsChanged.drop(1).collect {
                if (_detailStack.value.any { page -> page.browseId == CACHE_FOLDER_BROWSE_ID }) {
                    reloadLocalDetail(CACHE_FOLDER_BROWSE_ID)
                }
            }
        }
        viewModelScope.launch {
            AppSettings.webdavUrl.drop(1).collect {
                reloadRemoteDetail(com.music.bitchord.data.webdav.WebDavConfig.BROWSE_ID)
            }
        }
        viewModelScope.launch {
            combine(
                AppSettings.smbHost,
                AppSettings.smbShare,
                AppSettings.smbBasePath,
                AppSettings.smbUsername,
                AppSettings.smbPassword,
            ) { fields -> fields.toList() }
                .drop(1)
                .debounce(300)
                .collect { reloadRemoteDetail(com.music.bitchord.data.smb.SmbConfig.BROWSE_ID) }
        }
        viewModelScope.launch {
            // Restore any system-owned update transfer or verified APK.
            AppUpdateChecker.clearCache(getApplication())
            // Automatic checks are independent of an explicit background download.
            if (AppSettings.checkUpdatesAutomatically.value && !AppUpdateChecker.externallyProvided) {
                AppUpdateChecker.check()
            }
        }
    }

    /**
     * Whether a play has been registered since the home feed was last fetched.
     *
     * The feed leads with listening history, so it's out of date the moment a
     * track starts — but re-fetching there would rearrange the page under
     * whoever is reading it, and the tab is usually in the background anyway.
     * It's re-fetched when the tab is next opened instead.
     */
    private var homeStale = false

    /**
     * The load whose account Recents answer is on screen, or -1 when none is.
     * The local paint stands down for that load — see [publishLocalRecents].
     */
    private var accountRecentsGeneration: Long = -1

    /** Call when the home tab becomes visible. */
    fun onHomeShown() {
        if (!homeStale) return
        homeStale = false
        // A first load already in flight will pick the new play up by itself.
        if (_home.value is UiState.Success) refreshHomeRecents()
    }

    /**
     * Re-fetches only the Recents shelf, swapping it in place. The rest of
     * Home stays exactly as it was, so a shelf someone was eyeing doesn't
     * vanish because a track started playing.
     */
    /**
     * Whether the feed on screen already carries a Recents shelf.
     *
     * "Jump back in" is the one section on Home that does not arrive with the
     * feed: it is a second request (FEmusic_history) behind a full parse of
     * that page. The placeholder exists to hold its place while that request
     * is out, and it should only be drawn when there is no shelf there yet.
     */
    private fun homeHasRecents(): Boolean =
        (_home.value as? UiState.Success)?.data?.any {
            it.title.equals(YtMusicRepository.RECENT_TITLE, ignoreCase = true)
        } == true

    /**
     * "Jump back in" as this phone alone can draw it: its newest plays, mapped
     * to rows, read off the record it keeps for itself.
     *
     * No request and no feed is involved, so nothing here may wait on either.
     * The store is opened here rather than waited for: its lane on the startup
     * thread runs behind six other stores opening, and until it ran [recent]
     * answered nothing — which sent the one shelf that needs no network back to
     * waiting for the history request.
     */
    private suspend fun readLocalRecents(): List<ShelfItem> = withContext(Dispatchers.IO) {
        runCatching { ListeningStats.init(getApplication<Application>()) }
        LoadMarks.begin("home.recents.read")
        val songs = runCatching { ListeningStats.recent(RECENTS_LIMIT) }.getOrDefault(emptyList())
        LoadMarks.end("home.recents.read")
        songs.map { song ->
            ShelfItem(
                title = song.title,
                subtitle = song.artist,
                thumbnailUrl = song.thumbnailUrl,
                videoId = song.videoId,
                browseId = null,
            )
        }
    }

    /**
     * Puts the rows [readLocalRecents] returned on screen, and says whether a
     * shelf is there now.
     *
     * Every other shelf on Home arrives inside the feed. This one is a second
     * request to the history page behind a parse of that page, so it is always
     * the last thing to arrive; the plays this phone has recorded are enough to
     * draw it while that request is out.
     */
    private fun publishLocalRecents(items: List<ShelfItem>): Boolean {
        if (!_signedIn.value) return false
        if (homeHasRecents()) return true
        // The account answered for this load already: its history is newer than
        // anything this device recorded, so the local rows must not replace it.
        if (accountRecentsGeneration == homeLoadGeneration.get()) return true
        if (items.isEmpty()) return false
        publishHomeShelves(
            listOf(HomeShelf(title = YtMusicRepository.RECENT_TITLE, items = items)),
            prepend = true,
        )
        // Read from the build's own diagnostics file: this is the shelf's paint
        // time, and beside ["later.listening-stats"] it says whether the shelf
        // still waited for the startup thread's queue.
        LoadMarks.emit("home.recents.local", LoadMarks.since("app.start") ?: 0L)
        return true
    }

    /**
     * The account's Recents shelf, asked twice before it is given up on.
     *
     * One failed request used to end the account path for the session: the
     * shelf on screen — last session's, or the device's own rows — stayed, with
     * nothing to say it was not the account's answer, and nothing asked again
     * until the app was reopened. A second ask covers the timeout that is
     * usually one bad moment on the radio; a failure after that marks the page
     * stale, so the next visit to Home asks again instead of the wrong answer
     * standing until the process dies.
     *
     * A null shelf is an answer, not a failure: an account with nothing in its
     * history is asked once and left alone.
     */
    private suspend fun accountRecents(): HomeShelf? {
        val first = YtMusicRepository.homeRecentlyPlayed()
        first.onSuccess { return it }
        delay(ACCOUNT_RECENTS_RETRY_MS)
        val second = YtMusicRepository.homeRecentlyPlayed()
        second.onSuccess { return it }
        homeStale = true
        return null
    }

    /**
     * Publishes the account's Recents shelf and records that the account
     * answered for the load now on screen, so the local paint stands down.
     */
    private fun publishAccountRecents(shelf: HomeShelf) {
        accountRecentsGeneration = homeLoadGeneration.get()
        publishHomeShelves(listOf(shelf), prepend = true)
        // The network's answer, on the same clock as the local paint beside it:
        // the gap between the two is what the shelf no longer waits for.
        LoadMarks.emit("home.recents.account", LoadMarks.since("app.start") ?: 0L)
    }

    private fun refreshHomeRecents() {
        if (!_signedIn.value) return
        val identity = listenerKey()
        val generation = homeLoadGeneration.get()
        // The slot is reserved only while the shelf has nothing in it. The
        // shelf is prepended above everything already on screen, and a prepend
        // with nothing holding its place is what pushed the whole page down —
        // but with a Recents shelf already there, reserving it again inserts a
        // skeleton above the shelf it is about to replace, which is what made
        // this section look like it reloaded every time the tab came back.
        _homeRecentlyPlayedLoading.value = !homeHasRecents()
        viewModelScope.launch {
            try {
                // A return to Home with no shelf on screen (a fresh install, or
                // a feed that arrived without one) builds it from the local
                // record first, then the account's history replaces it.
                if (publishLocalRecents(readLocalRecents())) _homeRecentlyPlayedLoading.value = false
                // A full load that started meanwhile fetches Recents itself.
                val shelf = accountRecents()
                if (!isCurrentHomeLoad(identity, generation)) return@launch
                shelf?.let { publishAccountRecents(it) }
            } finally {
                if (isCurrentHomeLoad(identity, generation)) _homeRecentlyPlayedLoading.value = false
            }
        }
    }

    /**
     * The account as the last successful fetch left it, read from the saved
     * session.
     *
     * The account menu is the only thing that can say what the photo is, and it
     * is one request made at launch: when it is slow, refused or dropped, every
     * surface that draws the listener fell back to a glyph for the rest of the
     * session. The saved session already holds the same three fields, written by
     * the sign-in that worked, so they stand in until a live answer arrives.
     */
    private fun savedAccount(): Account? {
        val session = authStore.activeSession ?: return null
        val profile = session.profiles.firstOrNull { it.profileId == _activeProfileId.value }
            ?: session.profiles.firstOrNull()
        val name = profile?.name?.takeIf { it.isNotBlank() }
            ?: session.name.takeIf { it.isNotBlank() }
            ?: return null
        val email = profile?.handle?.takeIf { it.isNotBlank() } ?: session.email
        return Account(
            name = name,
            email = email,
            thumbnailUrl = profile?.avatar?.takeIf { it.startsWith("http") },
        )
    }

    private fun loadAccount() {
        val identity = listenerKey()
        val generation = Innertube.listenerGeneration
        // Something to draw before the menu answers, and after it fails.
        if (_account.value == null) _account.value = savedAccount()
        viewModelScope.launch(Innertube.listenerContext(generation)) {
            if (generation != Innertube.listenerGeneration) return@launch
            var result = YtMusicRepository.account()
            // One retry: a launch is a bad moment for a single request to decide
            // the listener has no face for the session. A rejection (401/403) is
            // already retried inside the repository against a refreshed scope;
            // this covers the transient failure beside it.
            if (result.isFailure) {
                delay(600)
                result = YtMusicRepository.account()
            }
            if (identity != listenerKey() || generation != Innertube.listenerGeneration) return@launch
            val account = result.getOrNull()
        // What the signed-in comparison is measured from: this line's "home feed
        // in Nms" against the same line signed out.
        val began = System.currentTimeMillis()
            // A failed fetch keeps the saved one rather than blanking the face.
            if (account != null) _account.value = account
            TrackLog.d(
                "Account",
                when {
                    account == null ->
                        "no account header (${result.exceptionOrNull()?.message ?: "none"})"
                    account.thumbnailUrl == null -> "header found, no photo"
                    else -> "header found, photo found"
                },
            )
            if (account != null) {
                // A channel picked in the in-app browser arrives as ids and
                // nothing else — the page's `ytcfg` never says what the channel
                // is called. The account menu, asked *as* that channel, answers
                // with its name, which is what the settings row needs to show.
                if (_selectedChannelKey.value != null) _selectedChannelName.value = account.name
                // Everything the account menu just answered is written back to
                // the saved session, so the next launch has a face to draw
                // before the network says anything. Fields the answer left out
                // keep what they had rather than being cleared.
                val profileId = _activeProfileId.value
                val session = _activeAccountId.value?.let { id ->
                    authStore.sessions.firstOrNull { it.accountId == id }
                }
                if (session != null) {
                    val updated = session.copy(
                        name = account.name.ifBlank { session.name },
                        email = account.email.ifBlank { session.email },
                        profiles = session.profiles.map { profile ->
                            if (profile.profileId != profileId) profile else profile.copy(
                                name = account.name.ifBlank { profile.name },
                                handle = account.email.ifBlank { profile.handle },
                                avatar = account.thumbnailUrl ?: profile.avatar,
                            )
                        },
                    )
                    if (updated != session) {
                        authStore.upsertSession(updated, activate = false)
                        _googleAccounts.value = authStore.sessions
                    }
                }
            }
        }
    }

    /**
     * A feed that can be pulled down to refresh. Tracked per feed rather than
     * as one flag: a pull on Library while Home is still refreshing in the
     * background shouldn't leave the wrong tab showing a loader.
     */
    enum class Feed { HOME, EXPLORE, MIXES, LIBRARY }

    private val refreshRequests = mutableMapOf<Feed, Long>()
    private var nextRefreshRequestId = 0L
    private val _refreshing = MutableStateFlow(emptySet<Feed>())
    val refreshing: StateFlow<Set<Feed>> = _refreshing.asStateFlow()

    /**
     * Re-fetches [feed] in place. Unlike the `load*` entry points this leaves
     * the current content on screen rather than dropping back to the loading
     * state — a refresh that swapped the page for a spinner would be a worse
     * experience than the stale content it replaces.
     */
    fun refresh(feed: Feed) {
        if (feed in _refreshing.value) return
        if (feed == Feed.LIBRARY && !_signedIn.value) return
        // A pull-to-refresh is the listener saying the page is wrong: page the
        // liked collection again rather than trusting the window.
        if (feed == Feed.LIBRARY) likedIdSync.libraryChanged()
        val identity = listenerKey()
        val generation = Innertube.listenerGeneration
        val homeVersion = if (feed == Feed.HOME) {
            // Replace the feed lineage before any queued old result can return.
            homeContinuation = null
            homeLoadListenerGeneration = generation
            _homeLoadingMore.value = false
            _homeRecentlyPlayedLoading.value = false
            _homePendingShelves.value = 0
            homeLoadGeneration.incrementAndGet()
        } else null
        val requestId = ++nextRefreshRequestId
        refreshRequests[feed] = requestId
        _refreshing.value = _refreshing.value + feed
        viewModelScope.launch(Innertube.listenerContext(generation)) {
            try {
                if (generation != Innertube.listenerGeneration) return@launch
                when (feed) {
                    Feed.HOME -> refreshHome(identity, generation, homeVersion!!)
                    Feed.EXPLORE -> fetchExplore(generation)
                    Feed.MIXES -> fetchMixes(generation)
                    Feed.LIBRARY -> fetchLibrary(identity, generation)
                }
            } finally {
                // An old refresh must not finish a newer listener's spinner.
                if (refreshRequests[feed] == requestId) {
                    refreshRequests.remove(feed)
                    _refreshing.value = _refreshing.value - feed
                }
            }
        }
    }

    /**
     * The Radio tab: the "Mixed for you" page, sorted into its kinds.
     *
     * Its own state, not Explore's: the two pages read different endpoints and
     * a failure on one must not blank the other.
     */
    private val _mixes = MutableStateFlow<UiState<List<KeyedMix>>>(UiState.Loading)
    val mixes: StateFlow<UiState<List<KeyedMix>>> = _mixes.asStateFlow()

    private var mixesRequested = false
    private var mixesRequestId = 0L
    private var mixesRequestedFor: String? = null
    private var mixesPrefetchedFor: String? = null

    /**
     * The first cover of each mix, once its own queue has answered.
     *
     * The Radio page draws the mixes it has before any of this arrives: a mix
     * tile has always shown a blurred wash of its own thumbnail, so the covers
     * are decoration behind the paint, never a gate on it. Keyed by the mix's
     * browseId, one to four covers each, the way the Home dials draw theirs.
     */
    private val _mixCovers = MutableStateFlow<Map<String, List<String>>>(emptyMap())
    val mixCovers: StateFlow<Map<String, List<String>>> = _mixCovers.asStateFlow()
    private var mixCoversJob: Job? = null

    fun loadMixes() {
        mixesRequested = true
        mixesRequestedFor = listenerKey()
        // A page already on screen keeps it. Blanking to Loading is what turned
        // a failed refresh into an empty Radio tab, and it is also what made
        // every cold visit start at a skeleton when a stored page existed.
        if (_mixes.value !is UiState.Success) _mixes.value = UiState.Loading
        val identity = listenerKey()
        val generation = Innertube.listenerGeneration
        viewModelScope.launch(Innertube.listenerContext(generation)) {
            if (generation != Innertube.listenerGeneration) return@launch
            // The stored page first, then the live one. The Radio tab was the
            // only feed with no stored copy, so a cold visit drew a skeleton and
            // waited for one browse (two when the app's language is not
            // English) before a single station tile existed.
            val cacheFile = File(getApplication<Application>().filesDir, MIXES_FILE)
            val cached = withContext(Dispatchers.IO) {
                com.music.bitchord.data.MixesCache.read(cacheFile, identity)
            }
            if (cached != null &&
                generation == Innertube.listenerGeneration &&
                identity == listenerKey() &&
                _mixes.value !is UiState.Success
            ) {
                _mixes.value = UiState.Success(cached)
                com.music.bitchord.data.LoadMarks.emit(
                    "radio.cache-painted",
                    com.music.bitchord.data.LoadMarks.since("radio.tap") ?: 0L,
                )
            }
            fetchMixes(generation)
        }
    }

    /**
     * Fetches the Radio page's mixes once, in the background, so the first tap
     * on the tab finds the page already there.
     *
     * Called after Home's own feed has landed: it must not compete with the
     * first screen for the connection, and the tap path is unchanged if it
     * never runs. A listener whose page has already been asked for is left
     * alone, and a different listener asks again.
     */
    fun prefetchMixes() {
        if (!_signedIn.value) return
        val identity = listenerKey()
        if (mixesRequested && mixesRequestedFor == identity) return
        if (mixesPrefetchedFor == identity) return
        mixesPrefetchedFor = identity
        mixesRequested = true
        mixesRequestedFor = identity
        val generation = Innertube.listenerGeneration
        viewModelScope.launch(Innertube.listenerContext(generation)) {
            if (generation != Innertube.listenerGeneration) return@launch
            fetchMixes(generation)
        }
    }

    /**
     * Call when the Radio tab becomes visible, and again whenever the account
     * may have changed; loads only the first time, or for a different listener.
     * A visit whose earlier load failed asks again, as Explore does.
     */
    fun onMixesShown() {
        if (!_signedIn.value) {
            // Said out loud, because "the Radio page has no mixes" and "the
            // Radio page never asked" look the same from the outside, and the
            // diagnostics are the only place that difference is visible.
            com.music.bitchord.data.LoadMarks.note("radio.mixes", "skipped: signed out")
            return
        }
        if (!mixesRequested || mixesRequestedFor != listenerKey() || _mixes.value is UiState.Error) {
            loadMixes()
        }
    }

    private suspend fun fetchMixes(generation: Long) {
        val requestId = ++mixesRequestId
        val identity = listenerKey()
        com.music.bitchord.data.LoadMarks.begin("radio.feed")
        val state = YtMusicRepository.mixedForYouKeyed().fold(
            onSuccess = { fetched ->
                // The Replay Mix is Spool's own: his account's page does not
                // return one, so the sixth dial is built here from this phone's
                // most played rather than waited for. Added only when the page
                // brought none, so an account that has one never sees two.
                val replaySongs = replayMixSongs()
                val mixes = ReplayMix.withReplayMix(fetched, replaySongs)
                if (mixes.any { ReplayMix.isReplayMix(it.item.browseId) }) {
                    val covers = replaySongs
                        .mapNotNull { it.thumbnailUrl?.takeIf { url -> url.startsWith("http") } }
                        .distinct()
                        .take(4)
                    if (covers.isNotEmpty()) {
                        _mixCovers.value = _mixCovers.value + (ReplayMix.ID to covers)
                    }
                }
                com.music.bitchord.data.LoadMarks.end("radio.feed", "radio.feed")
                // What the page actually returned, name by name, on the phone
                // that asked: the only way to answer "does the account get a
                // Replay Mix" without his session on this side.
                com.music.bitchord.data.LoadMarks.note(
                    "radio.mixes",
                    "count=${fetched.size} " + fetched.joinToString(" | ") { it.englishTitle },
                )
                // Stored for the next cold visit, keyed by the listener it was
                // fetched for.
                withContext(Dispatchers.IO) {
                    com.music.bitchord.data.MixesCache.write(
                        File(getApplication<Application>().filesDir, MIXES_FILE),
                        identity,
                        mixes,
                    )
                }
                UiState.Success(mixes)
            },
            onFailure = { failure ->
                com.music.bitchord.data.LoadMarks.note("radio.mixes", "failed: ${failure.message}")
                com.music.bitchord.data.LoadMarks.emit(
                    "radio.feed-failed",
                    com.music.bitchord.data.LoadMarks.since("radio.feed") ?: 0L,
                )
                UiState.Error(failure.friendly())
            },
        )
        if (generation != Innertube.listenerGeneration || requestId != mixesRequestId) return
        // A failure with a page already on screen is a refresh that did not
        // land, not a page that cannot load.
        if (state is UiState.Error && _mixes.value is UiState.Success) return
        _mixes.value = state
        if (state is UiState.Success) prepareMixCovers(state.data)
    }

    /**
     * Fetch each mix's first covers behind the page, one mix at a time.
     *
     * A mix's queue is the only place its real art is, and the Radio page never
     * asked for one: the tiles drew a blurred wash of the mix thumbnail
     * instead. This runs after the page is on screen, never before it, and
     * publishes each mix as it answers so tiles fill one by one.
     */
    private fun prepareMixCovers(mixes: List<KeyedMix>) {
        val wanted = mixes.mapNotNull { it.item }.filter { it.browseId?.startsWith("VL") == true }
        if (wanted.isEmpty() || mixCoversJob?.isActive == true) return
        val generation = Innertube.listenerGeneration
        mixCoversJob = viewModelScope.launch(Dispatchers.Default + Innertube.listenerContext(generation)) {
            wanted.forEach { item ->
                val browseId = item.browseId ?: return@forEach
                val id = browseId.removePrefix("VL")
                val songs = YtMusicRepository.playlistAsAudio(id).getOrNull().orEmpty()
                    .ifEmpty { YtMusicRepository.browseSongs(browseId).getOrNull()?.songs.orEmpty() }
                val covers = songs
                    .mapNotNull { it.thumbnailUrl?.takeIf { url -> url.startsWith("http") } }
                    .distinct()
                    .take(4)
                if (covers.isNotEmpty() && generation == Innertube.listenerGeneration) {
                    _mixCovers.value = _mixCovers.value + (browseId to covers)
                }
            }
        }
    }

    fun loadExplore() {
        exploreRequested = true
        val generation = Innertube.listenerGeneration
        viewModelScope.launch(Innertube.listenerContext(generation)) {
            // The category list is one small browse that changes every few
            // weeks. Painting the last one first is the difference between a
            // grid and a skeleton for the length of a round trip, and the
            // request that refreshes it runs behind the paint.
            val stored = withContext(Dispatchers.IO) {
                runCatching { exploreCacheFile().takeIf { it.isFile }?.readText() }.getOrNull()
            }?.let { MoodGenresStore.decode(it, Innertube.currentLocaleTag) }
            if (generation != Innertube.listenerGeneration) return@launch
            if (stored != null && _explore.value !is UiState.Success) {
                _explore.value = UiState.Success(stored)
            } else if (stored == null && _explore.value !is UiState.Success) {
                _explore.value = UiState.Loading
            }
            fetchExplore(generation)
        }
    }

    private var exploreRequested = false
    private var exploreRequestId = 0L
    private var moodGenreRequestId = 0L

    /**
     * Set when a fetch failed while a grid was already on screen. The grid
     * stays up, so it cannot be the reason the next visit asks again.
     */
    private var exploreStale = false

    /** Where the list Explore paints before its request lives. */
    private fun exploreCacheFile(): File = File(getApplication<Application>().filesDir, EXPLORE_FILE)

    /** Call when the Explore tab becomes visible; loads it the first time, and
     * retries a visit whose earlier load failed (e.g. a prefetch while offline). */
    fun onExploreShown() {
        if (!exploreRequested || _explore.value is UiState.Error || exploreStale) loadExplore()
    }

    private suspend fun fetchExplore(generation: Long) {
        val requestId = ++exploreRequestId
        val startedAt = android.os.SystemClock.elapsedRealtime()
        // Read what the disk remembers beside the request, not after the grid
        // is on screen: the rows ask for covers as they appear, and a read that
        // came second would arrive after this session had already written.
        startMoodArtworkCacheRead()
        val state = YtMusicRepository.moodAndGenres().fold(
            onSuccess = { sections ->
                if (sections.isEmpty()) {
                    UiState.Error(text(R.string.nothing_to_explore))
                } else {
                    UiState.Success(sections)
                }
            },
            onFailure = { UiState.Error(it.friendly()) },
        )
        if (generation != Innertube.listenerGeneration || requestId != exploreRequestId) return
        // A refresh that fails must not take away a grid that is already on
        // screen - the stored list it was painted from is still the best answer
        // the app has, and an error page in its place is a worse one.
        if (state is UiState.Error && _explore.value is UiState.Success) {
            exploreStale = true
            return
        }
        exploreStale = false
        // The first frame draws every cover the disk already knows. A read that
        // has not finished yet does not hold the grid back: the grid publishes
        // without those covers and [paintKnownMoodArtwork] fills them in.
        _explore.value = withKnownCovers(state)
        (state as? UiState.Success)?.data?.let { sections ->
            DebugLog.i(
                "BitChord",
                "explore.list=${android.os.SystemClock.elapsedRealtime() - startedAt}ms " +
                    "sections=${sections.size} buttons=${sections.sumOf { it.items.size }}",
            )
            withContext(Dispatchers.IO) {
                runCatching {
                    exploreCacheFile().writeText(MoodGenresStore.encode(sections, Innertube.currentLocaleTag))
                }
            }
            paintKnownMoodArtwork(generation)
            // The cards the first screen shows, and no more. The rest are asked
            // for as their rows scroll in - see [ensureMoodArtwork].
            ensureMoodArtwork(
                sections.flatMap(MoodGenreSection::items).take(EXPLORE_ARTWORK_FIRST_SCREEN),
                generation,
            )
        }
    }

    /** Covers already resolved, by [ExploreArtworkCache] key. */
    private val moodArtwork = mutableMapOf<String, String>()

    /** Covers asked for and not yet answered, so a row that scrolls back does not ask twice. */
    private val moodArtworkInFlight = mutableSetOf<String>()

    private var moodArtworkCacheRead = false

    /** Completes once the disk read has been merged into [moodArtwork]. */
    private val moodArtworkCacheLoaded = CompletableDeferred<Unit>()

    private fun moodArtworkKey(item: MoodGenre): String =
        ExploreArtworkCache.key(MusicRegion.country, item.browseId, item.params)

    private fun moodArtworkFile(): File = File(getApplication<Application>().filesDir, EXPLORE_ARTWORK_FILE)

    /** Paints every cover the disk already knows, before any request is made. */
    private suspend fun paintKnownMoodArtwork(generation: Long) {
        startMoodArtworkCacheRead()
        moodArtworkCacheLoaded.await()
        if (moodArtwork.isNotEmpty()) applyMoodArtwork(generation)
    }

    /**
     * Reads the covers the disk remembers, once, and merges them into
     * [moodArtwork].
     *
     * This runs on the main dispatcher apart from the read itself, because
     * [moodArtwork] is touched from here and from [ensureMoodArtwork] and is not
     * a concurrent map. Anything waiting for the answers waits on
     * [moodArtworkCacheLoaded], which completes whether or not the read found
     * anything, so a missing or unreadable file can never wedge a caller.
     */
    private fun startMoodArtworkCacheRead() {
        if (moodArtworkCacheRead) return
        moodArtworkCacheRead = true
        viewModelScope.launch {
            val stored = runCatching {
                withContext(Dispatchers.IO) { ExploreArtworkCache.read(moodArtworkFile()) }
            }.getOrDefault(emptyMap())
            stored.forEach { (key, url) -> moodArtwork.putIfAbsent(key, url) }
            moodArtworkCacheLoaded.complete(Unit)
            // The grid may have been published while this was reading; paint it
            // now so the covers arrive on the screen that is up.
            applyMoodArtwork(Innertube.listenerGeneration)
        }
    }

    /** [state] with every cover the disk has already given us filled in. */
    private fun withKnownCovers(
        state: UiState<List<MoodGenreSection>>,
    ): UiState<List<MoodGenreSection>> {
        if (moodArtwork.isEmpty()) return state
        val sections = (state as? UiState.Success)?.data ?: return state
        return UiState.Success(
            sections.map { section ->
                section.copy(
                    items = section.items.map { item ->
                        item.thumbnailUrl?.let { item }
                            ?: moodArtwork[moodArtworkKey(item)]?.takeIf { it.isNotEmpty() }
                                ?.let { item.copy(thumbnailUrl = it) }
                            ?: item
                    },
                )
            },
        )
    }

    /**
     * Resolves covers for the categories the grid is showing, and only those.
     *
     * A category's cover is borrowed from the first playlist behind it, which
     * costs a full browse page - measured at 1.0 to 3.0 MB for one category,
     * about 2.4 MB typical. Asking for every category on the page was
     * thirty-nine of those, roughly 90 MB, on a phone that draws six cards, and
     * again after every restart because the shelf cache is in memory only. The
     * grid now asks as rows scroll in, remembers each answer on disk, and never
     * asks for the same category twice.
     */
    fun ensureMoodArtwork(items: List<MoodGenre>, generation: Long = Innertube.listenerGeneration) {
        if (items.isEmpty()) return
        val wanted = buildList {
            items.forEach { item ->
                val key = moodArtworkKey(item)
                if (moodArtwork[key] == null && moodArtworkInFlight.add(key)) add(item)
            }
        }
        if (wanted.isEmpty()) return
        viewModelScope.launch(Innertube.listenerContext(generation)) {
            // Two at a time rather than four: these are the largest responses
            // the app asks for, and the connection pool is the same one Home
            // and Search are using.
            val limiter = Semaphore(EXPLORE_ARTWORK_PARALLELISM)
            coroutineScope {
                wanted.forEach { item ->
                    launch {
                        val key = moodArtworkKey(item)
                        val result = runCatching {
                            limiter.withPermit {
                                YtMusicRepository.moodGenreArtwork(item.browseId, item.params)
                            }
                        }.getOrNull()
                        moodArtworkInFlight.remove(key)
                        if (generation != Innertube.listenerGeneration) return@launch
                        // A failed request is not an answer: it is left out so
                        // the card asks again next visit. A successful one with
                        // no cover is an answer — the category has nothing
                        // behind it — and remembering it as a miss is what stops
                        // it being asked about every time.
                        if (result == null || result.isFailure) return@launch
                        moodArtwork[key] = result.getOrNull().orEmpty()
                        applyMoodArtwork(generation)
                        withContext(Dispatchers.IO) { ExploreArtworkCache.write(moodArtworkFile(), moodArtwork) }
                    }
                }
            }
        }
    }

    /** Fills in every card whose cover is now known, leaving the rest as they are. */
    private fun applyMoodArtwork(generation: Long) {
        if (generation != Innertube.listenerGeneration) return
        val current = (_explore.value as? UiState.Success)?.data ?: return
        val hasNew = current.any { section ->
            section.items.any {
                it.thumbnailUrl == null && !moodArtwork[moodArtworkKey(it)].isNullOrEmpty()
            }
        }
        if (!hasNew) return
        _explore.value = UiState.Success(
            current.map { section ->
                section.copy(
                    items = section.items.map { item ->
                        item.thumbnailUrl?.let { item }
                            ?: moodArtwork[moodArtworkKey(item)]?.takeIf { it.isNotEmpty() }
                                ?.let { item.copy(thumbnailUrl = it) }
                            ?: item
                    },
                )
            },
        )
    }

    fun openMoodGenre(item: MoodGenre) {
        val requestId = ++moodGenreRequestId
        val generation = Innertube.listenerGeneration
        _selectedMoodGenre.value = item
        _moodGenreShelves.value = UiState.Loading
        viewModelScope.launch(Innertube.listenerContext(generation)) {
            if (generation != Innertube.listenerGeneration || requestId != moodGenreRequestId) return@launch
            val state = YtMusicRepository.moodGenreShelves(item.browseId, item.params).fold(
                onSuccess = { shelves ->
                    if (shelves.isEmpty()) UiState.Error(text(R.string.nothing_to_explore))
                    else UiState.Success(shelves)
                },
                onFailure = { UiState.Error(it.friendly()) },
            )
            if (generation == Innertube.listenerGeneration && requestId == moodGenreRequestId &&
                _selectedMoodGenre.value == item) _moodGenreShelves.value = state
        }
    }

    fun closeMoodGenre(): Boolean {
        if (_selectedMoodGenre.value == null) return false
        ++moodGenreRequestId
        _selectedMoodGenre.value = null
        return true
    }

    /** Tapping a tab should leave any pushed page behind. */
    fun clearDetail() {
        if (_detailStack.value.isNotEmpty()) _detailStack.value = emptyList()
        navigator.onDetailStackShrunk(0)
    }

    fun loadHome() {
        com.music.bitchord.data.LoadMarks.begin("home.load")
        val identity = listenerKey()
        val generation = homeLoadGeneration.incrementAndGet()
        val listenerGeneration = Innertube.listenerGeneration
        homeLoadListenerGeneration = listenerGeneration
        // A reload with a feed already on screen keeps it there. Blanking to
        // Loading is what turned a failed refresh into an error page with the
        // shelves gone: he had a page, the refresh did not land, and he lost
        // the page as well as the refresh. Account switches clear it before
        // they get here, so nothing stale survives that.
        if (_home.value !is UiState.Success) _home.value = UiState.Loading
        homeContinuation = null
        homeSeenTitles.clear()
        _homeLoadingMore.value = false
        _homeRecentlyPlayedLoading.value = _signedIn.value
        // The core feed plus one browse per supplement. Recently played is left
        // out: it has its own skeleton at the head of the page rather than the
        // one at the tail.
        _homePendingShelves.value = 1 + YtMusicRepository.HOME_SUPPLEMENT_BROWSE_IDS.size
        loadTopPicks(identity, rebuild = false)
        viewModelScope.launch(Innertube.listenerContext(listenerGeneration)) {
            if (!isCurrentHomeLoad(identity, generation)) return@launch
            // Paint the feed this listener was last shown, then replace it with
            // the live one. A cold start used to be an empty page until one
            // 415 KB browse came back and parsed; the shelves behind it change
            // slowly enough that last session's are a better first frame than
            // no frame at all.
            val cacheFile = File(getApplication<Application>().filesDir, HOME_FEED_FILE)
            // This phone's own listening is read beside the cache, not after it.
            // It needs neither the feed nor the network, and the two are two
            // different files: one behind the other was the shelf waiting for a
            // decode it has no use for. A guest has no shelf to draw, so the
            // record is not read at all.
            val localRecents = if (_signedIn.value) async(Dispatchers.IO) { readLocalRecents() } else null
            val cached = withContext(Dispatchers.IO) { HomeFeedCache.read(cacheFile, identity) }
            val paintedFromCache = cached != null && isCurrentHomeLoad(identity, generation)
            com.music.bitchord.data.LoadMarks.emit(
                if (paintedFromCache) "home.cache-painted" else "home.cache-miss",
                com.music.bitchord.data.LoadMarks.since("app.start") ?: 0L,
            )
            if (paintedFromCache) {
                _home.value = UiState.Success(cached!!)
                // The stored feed carries its own Recents shelf, so the slot is
                // already filled: no skeleton above it while the live history
                // is on its way.
                if (homeHasRecents()) _homeRecentlyPlayedLoading.value = false
            }
            // Jump back in is this phone's own listening, so it does not wait
            // for a request. It used to be painted only once the feed came
            // back, which made a local shelf arrive last, behind the network.
            val localItems = localRecents?.await().orEmpty()
            if (publishLocalRecents(localItems)) _homeRecentlyPlayedLoading.value = false
            launch {
                try {
                    val began = System.currentTimeMillis()
                    com.music.bitchord.data.LoadMarks.begin("home.feed")
                    YtMusicRepository.home()
                        .onSuccess { feed ->
                            com.music.bitchord.data.LoadMarks.end("home.feed", "home.feed")
                            if (!isCurrentHomeLoad(identity, generation)) return@onSuccess
                            Log.d(
                                "BitChord",
                                "home feed in ${System.currentTimeMillis() - began}ms, " +
                                    "${feed.shelves.size} shelves, signedIn=${_signedIn.value}",
                            )
                            homeContinuation = feed.continuation
                            if (paintedFromCache) {
                                // Replace, never append: the shelves on screen are
                                // last session's, and appending would keep both. The
                                // Recents shelf is the exception — it is not in the
                                // feed, and it may already be this load's account
                                // answer rather than last session's.
                                replaceHomeShelves(feed.shelves)
                            } else {
                                publishHomeShelves(feed.shelves)
                            }
                            // "Jump back in" is the one section that is not in
                            // the feed, so it would otherwise arrive last. The
                            // plays this phone has recorded are enough to draw
                            // it here, with no request behind it; the account's
                            // history replaces it when it answers.
                            if (publishLocalRecents(localItems)) _homeRecentlyPlayedLoading.value = false
                            withContext(Dispatchers.IO) { HomeFeedCache.write(cacheFile, identity, feed.shelves) }
                        }
                        .onFailure { failure ->
                            // A failure with a feed already on screen is a refresh
                            // that did not land, not a page that cannot load.
                            if (isCurrentHomeLoad(identity, generation) && _home.value !is UiState.Success) {
                                _home.value = UiState.Error(failure.friendly())
                            }
                        }
                } finally {
                    homeShelfRequestSettled(identity, generation)
                }
            }
            if (_signedIn.value) {
                launch {
                    val shelf = accountRecents()
                    if (isCurrentHomeLoad(identity, generation)) {
                        _homeRecentlyPlayedLoading.value = false
                        shelf?.let { publishAccountRecents(it) }
                    }
                }
            }
            YtMusicRepository.HOME_SUPPLEMENT_BROWSE_IDS.forEach { browseId ->
                launch {
                    try {
                        YtMusicRepository.homeSupplement(browseId).onSuccess { shelves ->
                            if (isCurrentHomeLoad(identity, generation)) publishHomeShelves(shelves)
                        }
                    } finally {
                        homeShelfRequestSettled(identity, generation)
                    }
                }
            }
            // Explore is not warmed here. Its category list plus one browse per
            // category for thumbnails is ~40 requests and tens of megabytes of
            // JSON, and fired at launch it competed with Home's own shelves on
            // the same host and the same radio. It loads when the tab opens.
        }
    }

    /**
     * Puts the Top Picks row on screen. A row lasts one hour of the clock —
     * 3:00 to 4:00, not sixty minutes from whenever it was first built — and
     * the first open in a new hour builds the next one. Until that's ready the
     * last row stays up, so Home never waits on it; within the hour an open
     * makes no requests for it at all. [rebuild] builds one regardless.
     */
    /**
     * The row this account saved.
     *
     * One file per listener: two accounts on one phone must never see each
     * other's row, and the second one should not pay a cold build with nine
     * empty frames because the file belongs to the first. The listener key is
     * hashed because it is not a file name.
     */
    private fun topPicksFile(identity: String?): File =
        File(getApplication<Application>().filesDir, topPicksRowFileName(identity))

    /**
     * The row from before there was one file per account, when it is this
     * account's.
     *
     * Adopted on the first read so the update does not cost the listener a
     * cold build on the open that installs it. Another account's row is left
     * where it is and not read.
     */
    private fun adoptLegacyRow(identity: String?): String? {
        val legacy = File(getApplication<Application>().filesDir, TOP_PICKS_FILE)
        if (!legacy.exists()) return null
        val text = runCatching { legacy.readText() }.getOrNull() ?: return null
        if (TopPicks.decode(text)?.listener != identity) return null
        runCatching { topPicksFile(identity).writeText(text) }
        return text
    }

    private fun loadTopPicks(identity: String?, rebuild: Boolean) {
        val generation = Innertube.listenerGeneration
        // The artist pages belong to the account in front of us; another
        // account reads nothing until it stores its own.
        com.music.bitchord.data.ArtistPageCache.setListener(identity)
        topPicksJob?.cancel()
        val file = topPicksFile(identity)
        val slot = topPicksSlot()
        val rowStartedAt = System.currentTimeMillis()
        topPicksJob = viewModelScope.launch(Innertube.listenerContext(generation)) {
            fun current() = identity == listenerKey() && generation == Innertube.listenerGeneration
            if (!current()) return@launch
            // The one-launch switch: read and cleared here, before anything
            // else, so a crash cannot leave it on and the first line of the log
            // says which case this run is.
            val skipSavedRow = com.music.bitchord.data.TopPicksDiag
                .consumeSkipSavedRowOnce(getApplication<Application>().filesDir)
            com.music.bitchord.data.TopPicksDiag.mark(
                "switch",
                if (skipSavedRow) "skip-saved-row=on" else "skip-saved-row=off",
            )
            // The header, before anything else and on both paths: the saved-row
            // path returns before the build runs, and a log that does not say
            // which case it is cannot be read.
            val taste = runCatching { localTaste() }.getOrNull() ?: TopPicks.LocalTaste()
            com.music.bitchord.data.TopPicksDiag.mark(
                "header",
                "signed-in=${!Innertube.cookie.isNullOrBlank()} " +
                    "local-artists=${taste.artists.size} local-songs=${taste.songs.size}",
            )
            // The switch skips three reads, and this is the third: the artist
            // page cache. Writes still land, so the next normal launch reads
            // what this one wrote, and this launch measures a true first build.
            com.music.bitchord.data.ArtistPageCache.bypassReads(skipSavedRow)
            val savedText = withContext(Dispatchers.IO) {
                runCatching {
                    file.takeIf { it.exists() }?.readText() ?: adoptLegacyRow(identity)
                }.getOrNull()
            }
            // Why there is or is not a row to paint, before anything else runs.
            val decoded = savedText?.let(TopPicks::decode)
            val reason = when {
                skipSavedRow -> "skipped-by-switch"
                savedText == null -> "absent"
                else -> when (TopPicks.diagnose(savedText, identity)) {
                    "usable" -> when {
                        decoded == null -> "failed-decode"
                        !TopPicksFreshness.isFresh(decoded.at, System.currentTimeMillis(), partial = decoded.partial) -> "expired"
                        else -> "used"
                    }
                    "unreadable" -> "failed-decode"
                    else -> TopPicks.diagnose(savedText, identity)
                }
            }
            com.music.bitchord.data.TopPicksDiag.reason("$reason rebuild=$rebuild bytes=${savedText?.length ?: 0}")
            DebugLog.d("TopPicksTime", "saved-row=$reason rebuild=$rebuild bytes=${savedText?.length ?: 0}")
            // Skipping the row skips the Apple photo snapshot that lives in it,
            // or the photo stage would measure a warm cache and look faster
            // than a true first build.
            val stored = if (skipSavedRow) null else decoded?.takeIf { it.listener == identity && it.picks.isNotEmpty() }
                // The row is nine places. Anything else is another shape, and
                // the rules that chose it are already checked by ROW_VERSION in
                // decode(), so a row that is nine places is this build's row.
                ?.takeIf { row -> row.picks.size == 9 }
            if (!current()) return@launch
            // The taste profile off disk, so a mood tapped before this hour's
            // rebuild still steers by the listener rather than the region.
            val restoredTaste = withContext(Dispatchers.IO) {
                runCatching {
                    File(getApplication<Application>().filesDir, TASTE_FILE)
                        .takeIf { it.exists() }?.readText()
                }.getOrNull()?.let { TopPicks.decodeTaste(it, identity) }
            }
            if (!current()) return@launch
            TopPicks.updateTaste(restoredTaste, generation)
            stored?.let { AppleArtistPhotos.seed(it.photos) }
            if (stored != null) {
                _topPicks.value = stored.picks
                com.music.bitchord.data.TopPicksDiag.span("paint-saved-row", rowStartedAt)
                topPicksSlotShown = stored.day
            } else if (!rebuild) {
                _topPicks.value = null
            }
            // The saved row is on screen with its covers. Nothing is prepared
            // or published from it: the row is rebuilt below and published once
            // when it is whole, so a tile paints the saved cover and then its
            // own, and never a third version in between. It used to stay for
            // the whole hour, which is why a cold start showed last hour's art.
            val rowOnScreen = !_topPicks.value.isNullOrEmpty()
            // A row saved in this hour, with art on every tile, is the row this
            // build would produce. Rebuilding it behind the paint put a whole
            // catalogue fetch on the frames he was scrolling through, on every
            // launch. The row is refreshed when the hour turns, when a tile has
            // no art, and when it was saved by other rules, which decode()
            // already threw away.
            // A row saved inside its lifetime is close enough to the row this
            // build would produce, so it is painted and the build is skipped:
            // that is what makes a second open cost nothing. It used to have to
            // be from the same hour and to have art on every tile, so one
            // coverless tile or one hour's passing paid for the whole fan-out
            // again on every launch.
            val savedAt = stored?.at ?: 0L
            val now = System.currentTimeMillis()
            // A row inside its life is painted and the build skipped. An
            // incomplete row is painted too, but rebuilt once the retry backoff
            // has passed: a card lost to a timeout costs one open, not a day. Its
            // places are fixed for the day, so the rebuild fills them rather than
            // moving anything.
            val retryPartial = stored?.partial == true && !rebuild &&
                now - savedAt >= TopPicksFreshness.RETRY_BACKOFF_MS
            if (!rebuild && stored != null && !retryPartial &&
                TopPicksFreshness.isFresh(savedAt, now, partial = stored.partial)
            ) {
                _topPicksLoading.value = false
                topPicksSlotShown = stored.day
                topPicksSavedAt = savedAt
                topPicksPartial = stored.partial
                // A tile the saved row has no art for is filled in behind the
                // paint, without rebuilding the row it belongs to.
                fun saveRow(row: List<TopPick>) {
                    // Saved with the timestamp it already had, so filling a
                    // missing tile does not push the rebuild a day out.
                    runCatching {
                        file.writeText(
                            TopPicks.encode(
                                TopPicks.Stored(
                                    identity, stored.day, row,
                                    AppleArtistPhotos.snapshot(), TopPicks.ROW_VERSION, savedAt, stored.partial,
                                ),
                            ),
                        )
                    }
                }
                if (stored.picks.any { it.images.isEmpty() }) {
                    val filled = fillLateStations(stored.picks, keys = null) { current() }
                    if (filled !== stored.picks && current()) {
                        withContext(Dispatchers.IO) { saveRow(filled) }
                    }
                    // The mood tiles are the one thing this path used to leave
                    // empty: stations are prepared here, but a mood's art was
                    // only ever fetched during a build, so a saved row kept a
                    // bare gradient until it was rebuilt, up to a day later.
                    if (TopPicks.moodTilesMissingArt(filled)) {
                        val withMoodArt = withContext(Dispatchers.Default) {
                            runCatching { TopPicks.fillMoodArt(filled) }.getOrDefault(filled)
                        }
                        if (withMoodArt !== filled && current()) {
                            _topPicks.value = withMoodArt
                            com.music.bitchord.data.TopPicksDiag.span("paint-mood-art-saved", rowStartedAt)
                            withContext(Dispatchers.IO) { saveRow(withMoodArt) }
                        }
                    }
                }
                return@launch
            }
            // The first paint: the row's nine places and the moods it will
            // show, before a single request returns. Every other place is
            // reserved and filled in its own time.
            if (!rowOnScreen) {
                _topPicks.value = TopPicks.reservedRow()
                com.music.bitchord.data.TopPicksDiag.span("paint-slots", rowStartedAt)
            }
            _topPicksLoading.value = _topPicks.value == null
            // The build is parsing, ranking and decoding: work, not drawing. It
            // runs off the main thread, and only the publish comes back to it,
            // so a build landing mid-scroll cannot hold a frame.
            val built = withContext(Dispatchers.Default) {
                buildTopPicks(identity, generation, taste, publishPasses = !rowOnScreen)
            }
            val picks = built?.picks?.takeIf { it.isNotEmpty() }
            if (!current()) return@launch
            _topPicksLoading.value = false
            if (picks == null) {
                if (_topPicks.value == null) _topPicks.value = emptyList()
                return@launch
            }
            // Apple's faces start here, the moment the built row exists, and
            // run beside the stations and the mood art instead of after them.
            // They were the last thing in a chain that nobody was waiting on
            // and that could be a thirty-second station pass and an eight-second
            // mood pass long, which is how a face arrived a minute after the row
            // it belongs to. A face is merged into whatever the row is by then,
            // so a pass that lands later is never undone by one that started
            // earlier.
            built?.faces?.let { faces ->
                viewModelScope.launch(Dispatchers.Default) {
                    val faceRow = try {
                        faces(picks) { row ->
                            withContext(Dispatchers.Main.immediate) {
                                if (current()) _topPicks.value = mergeFaces(_topPicks.value.orEmpty(), row)
                            }
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        null
                    }
                    if (faceRow == null || !current()) return@launch
                    withContext(Dispatchers.Main.immediate) {
                        _topPicks.value = mergeFaces(_topPicks.value.orEmpty(), faceRow)
                        com.music.bitchord.ui.screens.PerfCounters.rowPublishes++
                        com.music.bitchord.data.TopPicksDiag.span("paint-faces", rowStartedAt)
                    }
                    withContext(Dispatchers.IO) {
                        runCatching {
                            if (!current()) return@runCatching
                            val row = _topPicks.value.orEmpty()
                            file.writeText(TopPicks.encode(TopPicks.Stored(identity, slot, row, AppleArtistPhotos.snapshot(), TopPicks.ROW_VERSION, System.currentTimeMillis(), TopPicks.lastBuildPartial)))
                        }
                    }
                }
            }
            // With a row already on screen, the built row is not published
            // until it is whole: publishing it here would swap every tile to a
            // borrowed cover and then swap it back, which is the flicker.
            if (!rowOnScreen) {
                _topPicks.value = picks
                com.music.bitchord.data.TopPicksDiag.span("paint-built-row", rowStartedAt)
                // Saved here only when it is what was shown: with a row already
                // on screen this one is a draft, and the prepared row below is
                // what gets written.
                withContext(Dispatchers.IO) {
                    runCatching {
                        if (!current()) return@runCatching
                        file.writeText(TopPicks.encode(TopPicks.Stored(identity, slot, picks, AppleArtistPhotos.snapshot(), TopPicks.ROW_VERSION, System.currentTimeMillis(), TopPicks.lastBuildPartial)))
                    }
                }
            }
            topPicksSlotShown = slot
            topPicksSavedAt = System.currentTimeMillis()
            topPicksPartial = TopPicks.lastBuildPartial
            // The row is on screen with the covers it could build without
            // waiting. The stations it did not wait for are prepared now, and
            // the same emit the stored path uses fills them in — then the row
            // is saved again, so the next cold start opens with their covers
            // already in hand rather than re-resolving them.
            // Only the places the row can actually show are prepared with it:
            // the cards at rest and the one behind them. Everything further
            // along is asked for as it is approached, by the row itself.
            val atRest = TopPicks.prepareKeysFor(picks, 0 until TOP_PICKS_AT_REST)
            topPicksPreparedKeys = atRest.toMutableSet()
            val prepared = withContext(Dispatchers.Default) {
                TopPicks.prepareStations(
                    picks,
                    onProgress = if (rowOnScreen) null else { snapshot ->
                        withContext(Dispatchers.Main.immediate) { if (current()) _topPicks.value = snapshot }
                    },
                    keys = atRest,
                )
            }
            if (!current()) return@launch
            if (prepared != picks || rowOnScreen) {
                com.music.bitchord.ui.screens.PerfCounters.rowPublishes++
                _topPicks.value = prepared
                withContext(Dispatchers.IO) {
                    runCatching {
                        if (!current()) return@runCatching
                        file.writeText(TopPicks.encode(TopPicks.Stored(identity, slot, prepared, AppleArtistPhotos.snapshot(), TopPicks.ROW_VERSION, System.currentTimeMillis(), TopPicks.lastBuildPartial)))
                    }
                }
            }
            // A station that missed the ceiling above keeps going here, with no
            // ceiling, and its tile fills the moment its own art lands instead
            // of staying grey until the next hour's build.
            val late = fillLateStations(prepared, atRest) { current() }
            if (late != prepared && current()) {
                withContext(Dispatchers.IO) {
                    runCatching {
                        if (!current()) return@runCatching
                        file.writeText(TopPicks.encode(TopPicks.Stored(identity, slot, late, AppleArtistPhotos.snapshot(), TopPicks.ROW_VERSION, System.currentTimeMillis(), TopPicks.lastBuildPartial)))
                    }
                }
                topPicksSavedAt = System.currentTimeMillis()
            }
            // The mood tiles' own art, fetched behind the row: the tile draws
            // its gradient from the first frame and its song's cover when the
            // queue lands, in the same slot. After the last pass, never inside
            // the build, so no request behind a mood sits in front of a paint.
            val withMoodArt = withContext(Dispatchers.Default) {
                runCatching { TopPicks.fillMoodArt(late) }.getOrDefault(late)
            }
            if (withMoodArt != late && current()) {
                com.music.bitchord.ui.screens.PerfCounters.rowPublishes++
                _topPicks.value = withMoodArt
                com.music.bitchord.data.TopPicksDiag.span("paint-mood-art", rowStartedAt)
                withContext(Dispatchers.IO) {
                    runCatching {
                        if (!current()) return@runCatching
                        file.writeText(TopPicks.encode(TopPicks.Stored(identity, slot, withMoodArt, AppleArtistPhotos.snapshot(), TopPicks.ROW_VERSION, System.currentTimeMillis(), TopPicks.lastBuildPartial)))
                    }
                }
                topPicksSavedAt = System.currentTimeMillis()
            }
        }
    }

    /**
     * A face that lands goes into the cards that draw faces, and nothing else
     * is touched.
     *
     * The face pass is built from the row as it was when it started, so it
     * cannot be published over a row that has since had its stations prepared:
     * only the two kinds whose picture is a face are taken from it.
     */
    private fun mergeFaces(row: List<TopPick>, faceRow: List<TopPick>): List<TopPick> {
        if (row.isEmpty()) return faceRow
        return row.mapIndexed { index, pick ->
            val face = faceRow.getOrNull(index) ?: return@mapIndexed pick
            when (pick.kind) {
                TopPickKind.ARTIST_AND_SIMILAR, TopPickKind.FEATURED_ARTIST -> face
                else -> pick
            }
        }
    }

    /**
     * The second pass over a row the ceiling left partly covered.
     *
     * Runs the same preparation with a long ceiling, and publishes the row each
     * time a station settles, so a tile fills in place. A row that is already
     * covered costs one pass with no requests.
     */
    private suspend fun fillLateStations(
        row: List<TopPick>,
        keys: Set<String>?,
        current: () -> Boolean,
    ): List<TopPick> {
        val late = withContext(Dispatchers.Default) {
            TopPicks.prepareStations(
                row,
                ceilingMillis = 30_000L,
                onProgress = { snapshot ->
                    withContext(Dispatchers.Main.immediate) { if (current()) _topPicks.value = snapshot }
                },
                onlyFillEmpty = true,
                keys = keys,
            )
        }
        if (!current()) return row
        if (late != row) _topPicks.value = late
        return late
    }

    /** The hour the row on screen was built in, e.g. `2026-10-21T15`. */
    private var topPicksSlotShown: String? = null

    /**
     * How many places are prepared with the row, before it is on screen: the
     * cards at rest on a phone, and the one behind them.
     */
    private val TOP_PICKS_AT_REST = 3

    /** How many songs the Replay Mix carries. A station's worth, not the whole chart. */
    private val REPLAY_MIX_SONGS = 50

    /**
     * How much history a Replay Mix needs before it is a mix at all. Below
     * this the dial is hidden rather than shown with three songs behind it.
     */
    private val REPLAY_MIX_MINIMUM_SONGS = 10

    /** The places this row has already asked for a queue, so none is asked twice. */
    private var topPicksPreparedKeys: MutableSet<String> = mutableSetOf()

    /**
     * Prepare the stations for the places the row is showing or about to show.
     *
     * The row calls this as it scrolls. A place is asked for on approach, not on
     * arrival, so a card that comes into view already has its queue in flight
     * instead of sitting blank until a request that only started when it
     * appeared comes back. A place is asked for once.
     */
    fun prepareTopPickPlaces(indexes: List<Int>) {
        val row = _topPicks.value ?: return
        if (indexes.isEmpty()) return
        val missing = TopPicks.prepareKeysFor(row, indexes) - topPicksPreparedKeys
        if (missing.isEmpty()) return
        topPicksPreparedKeys += missing
        viewModelScope.launch(Dispatchers.Default) {
            val prepared = runCatching {
                TopPicks.prepareStations(
                    row,
                    ceilingMillis = 30_000L,
                    onlyFillEmpty = true,
                    keys = missing,
                )
            }.getOrNull() ?: return@launch
            withContext(Dispatchers.Main.immediate) {
                // Merge into the row as it is now, by place: a pass that landed
                // while this one was in flight is not overwritten by it.
                val now = _topPicks.value ?: return@withContext
                if (now.size != row.size) return@withContext
                var changed = false
                val merged = now.mapIndexed { index, pick ->
                    val next = prepared.getOrNull(index)
                    if (next != null && next !== pick && next.images.isNotEmpty()) {
                        changed = true
                        next
                    } else {
                        pick
                    }
                }
                if (changed) {
                    _topPicks.value = merged
                    com.music.bitchord.ui.screens.PerfCounters.rowPublishes++
                }
            }
        }
    }

    /** When the row on screen was saved, in epoch milliseconds; 0 when none is. */
    private var topPicksSavedAt: Long = 0L

    /** Whether the row on screen was built with a card missing. */
    private var topPicksPartial: Boolean = false

    /**
     * Called when the app comes back to the foreground: if the clock has
     * crossed into a new hour since the row on screen was built, build the
     * next one. A no-op otherwise, and while one is building.
     */
    fun refreshTopPicksIfStale() {
        if (topPicksJob?.isActive == true) return
        if (topPicksSlotShown == null) return
        // A complete row waits out its day. An incomplete one is retried here,
        // on the listener coming back to the app, once the backoff has passed:
        // a build that lost a card to a timeout gets another try on the next
        // open instead of standing for a day.
        if (!TopPicksFreshness.shouldRebuild(topPicksSavedAt, System.currentTimeMillis(), topPicksPartial)) return
        loadTopPicks(listenerKey(), rebuild = false)
    }

    /** Which hour of the clock [now] falls in: the date and the hour, 00 to 23. */
    private fun topPicksSlot(now: LocalDateTime = LocalDateTime.now()): String =
        "${now.toLocalDate()}T%02d".format(now.hour)

    private suspend fun buildTopPicks(
        identity: String?,
        generation: Long,
        local: TopPicks.LocalTaste,
        /**
         * Publish each pass as it lands. Only while the row being built is the
         * row on screen: a saved row already up keeps its covers until the new
         * one is whole, or every tile would swap to a borrowed cover and back.
         */
        publishPasses: Boolean = false,
    ): TopPicks.Built? {
        // Home's first page may already hold the account's mixes; give it a
        // moment to land so the builder reads them off it instead of asking.
        // A feed that has not landed in this long is not worth gating the row
        // on: the builder asks the mixes page directly instead, which costs one
        // request but gets the row on screen seconds earlier on a cold start.
        val feedWaitStart = System.currentTimeMillis()
        val shelves = withTimeoutOrNull(1_500L) { _home.first { it !is UiState.Loading } }
            .let { (it as? UiState.Success)?.data.orEmpty() }
        com.music.bitchord.data.TopPicksDiag.span("home-feed-wait", feedWaitStart, detail = "shelves=${shelves.size}")
        DebugLog.d(
            "TopPicksTime",
            "home-feed-wait=${System.currentTimeMillis() - feedWaitStart}ms shelves=${shelves.size}",
        )
        // The taste profile the mood stations steer by, rebuilt from this
        // device's own record and kept on it — a failed build leaves
        // whatever snapshot was already in force.
        val rebuiltTaste = try { TasteProfile.current() }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { null }
        rebuiltTaste?.let { snapshot ->
            kotlin.coroutines.coroutineContext.ensureActive()
            if (identity != listenerKey() || generation != Innertube.listenerGeneration) return null
            val publishable = TopPicks.publishTaste(snapshot, generation) ?: return null
            try {
                TopPicks.persistTaste(
                    File(getApplication<Application>().filesDir, TASTE_FILE),
                    identity, publishable, generation,
                )
            } catch (cancelled: CancellationException) { throw cancelled }
              catch (_: Exception) { /* Keep the last complete cache on a write failure. */ }
            kotlin.coroutines.coroutineContext.ensureActive()
            if (identity != listenerKey() || generation != Innertube.listenerGeneration) return null
        }
        return try {
            TopPicks.build(shelves, local) { pass ->
                // Each pass is published as it arrives, so a card lands in its
                // own place instead of the row waiting for the last one. The
                // build is off the main thread; the publish is not.
                if (publishPasses && identity == listenerKey() && generation == Innertube.listenerGeneration) {
                    withContext(Dispatchers.Main.immediate) { _topPicks.value = pass }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("BitChord", "topPicks failed: ${e.message}")
            null
        }
    }

    /**
     * The songs the Replay Mix plays: this phone's most played, all time.
     *
     * All time, not this month: Home's Replay Daily is today's rotation, and a
     * mix that only ever held the last thirty days would be that dial with a
     * longer name. Read from the same record the Library's Replay page reads,
     * so the mix is what he actually plays and not what an account says he
     * plays. Empty when the record is too thin to be a mix, which is what keeps
     * the tile off a fresh install rather than showing an empty dial.
     */
    suspend fun replayMixSongs(): List<Song> = try {
        withContext(Dispatchers.IO) {
            ListeningStats.summary(ReplayPeriod.ALL_TIME).songs
                .take(REPLAY_MIX_SONGS)
                .map { it.song }
                .takeIf { it.size >= REPLAY_MIX_MINIMUM_SONGS }
                .orEmpty()
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (e: Exception) {
        Log.w("BitChord", "replayMixSongs failed: " + e.message)
        emptyList()
    }

    /** This app's own Replay chart for the month — Top Picks' second opinion, and all it has signed out. */
    /**
     * Deep Cuts, for its tile on the Radio page: a station on the artist he
     * plays most, with everything this phone has a record of playing kept out.
     */
    suspend fun deepCutsPick(): TopPick? = try {
        TopPicks.deepCuts(localTaste())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w("BitChord", "deepCuts failed: " + e.message)
        null
    }

    private suspend fun localTaste(): TopPicks.LocalTaste {
        // Artists picked in onboarding come after this device's own Replay chart,
        // so real listening takes over as it builds up.
        val seeds = AppSettings.onboardingArtists.value
        val month = runCatching { ListeningStats.summary(ReplayPeriod.THIS_MONTH) }.getOrNull()
            ?: return TopPicks.LocalTaste(artists = seeds)
        return TopPicks.LocalTaste(
            artists = (month.artists.take(10).map { ArtistRef(name = it.title, browseId = it.browseId) } + seeds)
                .distinctBy { it.browseId ?: it.name },
            songs = month.songs.take(5).map { it.song },
            genres = month.genres.take(3).map { it.title },
        )
    }

    /**
     * One of the parallel first-page requests has finished. Ignored once a newer
     * load has taken over, which has already reset the count for its own fan-out.
     */
    private fun homeShelfRequestSettled(identity: String?, generation: Long) {
        if (!isCurrentHomeLoad(identity, generation)) return
        _homePendingShelves.value = (_homePendingShelves.value - 1).coerceAtLeast(0)
    }

    private fun isCurrentHomeLoad(identity: String?, generation: Long) =
        identity == listenerKey() && generation == homeLoadGeneration.get() &&
            homeLoadListenerGeneration == Innertube.listenerGeneration

    private fun publishHomeShelves(shelves: List<HomeShelf>, prepend: Boolean = false) {
        val existing = (_home.value as? UiState.Success)?.data.orEmpty()
        if (prepend) {
            // YouTube's core home can also contain a stale "Recently played"
            // shelf. The dedicated history endpoint wins and replaces it.
            val replacing = shelves.map { it.title.lowercase(Locale.ROOT) }.toSet()
            homeSeenTitles.addAll(replacing)
            _home.value = UiState.Success(shelves + existing.filterNot {
                it.title.lowercase(Locale.ROOT) in replacing
            })
            return
        }
        val added = shelves.withoutRepeatsOf(existing)
            .filter { homeSeenTitles.add(it.title.lowercase(Locale.ROOT)) }
        if (added.isNotEmpty()) _home.value = UiState.Success(existing + added)
    }

    /**
     * Replaces the whole feed while keeping the Recents shelf already on
     * screen, when the arriving feed does not carry one of its own.
     *
     * "Recents" is not in the feed — it is a separate request — so a feed that
     * landed after the shelf did used to wipe it: the page sat without it until
     * the next fetch answered, and for the rest of the session when that fetch
     * failed. The shelf kept is the one already published, which is either this
     * load's account answer or the local paint standing in for it.
     */
    private fun replaceHomeShelves(shelves: List<HomeShelf>) {
        val existing = (_home.value as? UiState.Success)?.data.orEmpty()
        val merged = shelves.withRecentsKeptFrom(existing, YtMusicRepository.RECENT_TITLE)
        homeSeenTitles.clear()
        merged.forEach { homeSeenTitles.add(it.title.lowercase(Locale.ROOT)) }
        _home.value = UiState.Success(merged)
    }

    /** Refreshes the core feed without blanking the current Play page first. */
    private suspend fun refreshHome(identity: String?, generation: Long, homeVersion: Long) = coroutineScope {
        val recent = if (_signedIn.value) async { accountRecents() } else null
        // Top Picks keeps to its hour; a pull refreshes the feed, not the
        // picks, unless the hour has already turned over.
        if (topPicksJob?.isActive != true) loadTopPicks(identity, rebuild = false)
        YtMusicRepository.home().onSuccess { feed ->
            if (!isCurrentHomeLoad(identity, homeVersion) || generation != Innertube.listenerGeneration) return@onSuccess
            homeContinuation = feed.continuation
            val shelves = feed.shelves.withoutRepeatsOf(emptyList())
            if (shelves.isNotEmpty()) replaceHomeShelves(shelves)
        }
        recent?.await()?.let { shelf ->
            if (isCurrentHomeLoad(identity, homeVersion) && generation == Innertube.listenerGeneration) publishAccountRecents(shelf)
        }
    }

    /**
     * Called as the Home list nears its end. A no-op while a page is already
     * in flight, once the feed is exhausted, or before the first page has
     * loaded — [homeContinuation] covers all three by construction.
     */
    fun loadMoreHome() {
        val token = homeContinuation ?: return
        if (_homeLoadingMore.value) return
        val identity = listenerKey()
        val generation = Innertube.listenerGeneration
        val homeVersion = homeLoadGeneration.get()
        _homeLoadingMore.value = true
        viewModelScope.launch(Innertube.listenerContext(generation)) {
            try {
                if (!isCurrentHomeLoad(identity, homeVersion) || generation != Innertube.listenerGeneration) return@launch
                YtMusicRepository.moreHome(token).onSuccess { feed ->
                    if (isCurrentHomeLoad(identity, homeVersion) && generation == Innertube.listenerGeneration) {
                        val existing = (_home.value as? UiState.Success)?.data ?: emptyList()
                        val added = feed.shelves.withoutRepeatsOf(existing)
                            .filter { homeSeenTitles.add(it.title.lowercase(Locale.ROOT)) }
                        // A page with nothing new signals the feed has looped back on
                        // itself rather than run dry with a token still attached —
                        // treat it the same as exhausted so scrolling can't spin here.
                        homeContinuation = feed.continuation.takeIf { added.isNotEmpty() }
                        if (added.isNotEmpty()) _home.value = UiState.Success(existing + added)
                    }
                }
            } finally {
                if (isCurrentHomeLoad(identity, homeVersion) && generation == Innertube.listenerGeneration) _homeLoadingMore.value = false
            }
        }
    }

    fun loadLibrary() {
        if (!_signedIn.value) return
        // One fetch at a time: a tab opened while the deferred launch fetch is
        // still in flight joins it instead of sending the same ten browses
        // again.
        if (libraryFetching) return
        libraryFetching = true
        val identity = listenerKey()
        val generation = Innertube.listenerGeneration
        _library.value = UiState.Loading
        viewModelScope.launch(Innertube.listenerContext(generation)) {
            try {
                if (generation == Innertube.listenerGeneration) fetchLibrary(identity, generation)
            } finally {
                libraryFetching = false
            }
        }
    }

    private var libraryFetching = false

    private suspend fun fetchLibrary(identity: String?, generation: Long) {
        val result = YtMusicRepository.library()
        // A stale response must not cancel the new listener's liked-music sync.
        if (identity != listenerKey() || generation != Innertube.listenerGeneration) return
        val next = result.fold(
            onSuccess = { page ->
                // Liked Music is published with just its first page on the tab;
                // the rest of the collection is synced into LikeState here, in
                // this ViewModel's scope, so it is cancelled with the screen and
                // a liked track past the first page still reads as liked.
                page.likedContinuation?.let { token ->
                    // Once per window, not once per open: see [likedIdSync].
                    val key = identity.orEmpty()
                    if (likedIdSync.shouldSync(key)) {
                        likedIdSync.record(key)
                        syncLikedMusic(identity, token)
                    }
                }
                // The picker's list is this same feed, paged. Publishing it
                // from here is what keeps the Library tab's open from paging
                // it a second time; see [loadPlaylists], which stands down
                // while this load is in flight.
                page.shelves.firstOrNull { it.title == YtMusicRepository.PLAYLISTS_SHELF }
                    ?.let { shelf ->
                        _playlists.value = InnertubeParser.parseUserPlaylists(shelf.items)
                    }
                // An empty page is an answer, not a failure. Reporting it as an
                // error is what put a Retry button under "Nothing in your
                // library yet"; the page itself now draws the empty state.
                UiState.Success(page.copy(likedContinuation = null))
            },
            onFailure = { UiState.Error(it.friendly()) },
        )
        if (identity == listenerKey() && generation == Innertube.listenerGeneration) _library.value = next
    }

    /**
     * Follows Liked Music's continuation chain to exhaustion, seeding each
     * page's ids into [LikeState] so every liked track reads as liked.
     *
     * Scoped to [viewModelScope] — a re-fetch of the library cancels and
     * replaces it, and it dies with the screen. It only ever seeds ids, never
     * retaining the full songs for pages already behind the tab.
     *
     * [identity] is the listener this token belongs to, checked before every
     * page: [LikeState] is a single shared map, not scoped per account, so a
     * sync still in flight when the listener switches must stop rather than
     * go on seeding the old account's likes into the new one's session.
     */
    private fun syncLikedMusic(identity: String?, token: String) {
        if (identity != listenerKey()) return
        val generation = Innertube.listenerGeneration
        likedSyncJob?.cancel()
        likedSyncJob = viewModelScope.launch(Innertube.listenerContext(generation)) {
            YtMusicRepository.syncLikedMusic(token) { next ->
                if (identity != listenerKey() || generation != Innertube.listenerGeneration) null
                else YtMusicRepository.moreSongs(next).getOrNull()
            }
        }
    }

    /**
     * The account's listening history.
     *
     * Loaded on each visit rather than cached: it is a page whose whole subject
     * is what happened most recently, and one that opened showing the state it
     * was in last time would be answering a different question. Guests get the
     * signed-out message straight away, since there is no account to have a
     * history on.
     */
    fun loadHistory() {
        if (!_signedIn.value) {
            _history.value = UiState.Error(text(R.string.history_sign_in_required))
            return
        }
        val identity = listenerKey()
        _history.value = UiState.Loading
        val generation = Innertube.listenerGeneration
        // The history is one request and is refetched on every visit, so its
        // number is the round trip itself: on a phone that separates "this page
        // is slow because of the feed" from "this page is slow because of the
        // connection", which the two look identical from the outside.
        com.music.bitchord.data.LoadMarks.begin("history.load")
        viewModelScope.launch(Innertube.listenerContext(generation)) {
            if (generation != Innertube.listenerGeneration) return@launch
            val next = YtMusicRepository.history().fold(
                onSuccess = { songs ->
                    if (songs.isEmpty()) UiState.Error(text(R.string.history_empty))
                    else UiState.Success(songs)
                },
                onFailure = { UiState.Error(it.friendly()) },
            )
            if (identity == listenerKey() && generation == Innertube.listenerGeneration) {
                _history.value = next
                com.music.bitchord.data.LoadMarks.emit(
                    "history.content",
                    com.music.bitchord.data.LoadMarks.since("history.load") ?: 0L,
                )
                if (next is UiState.Success) {
                    com.music.bitchord.data.LoadMarks.count("history.rows", next.data.size)
                }
            }
        }
    }

    /**
     * Removes a track from the account's listening history via its feedback token.
     *
     * The row goes out of the list on the tap and comes back in the same place
     * if YouTube refuses, which is the same shape as a rating or a save. The
     * caller's [onFailure] is what tells the reader — the history menu already
     * passes one that shows a message.
     */
    fun removeFromHistory(token: String, onSuccess: () -> Unit = {}, onFailure: (Throwable) -> Unit = {}) {
        val generation = Innertube.listenerGeneration
        val before = (_history.value as? UiState.Success)?.data
        val removed = before?.let { rows ->
            ListRowEdit.removeFirst(rows) { it.feedbackToken == token }
        }
        removed?.let { _history.value = UiState.Success(it.items) }
        viewModelScope.launch(Innertube.listenerContext(generation)) {
            if (generation != Innertube.listenerGeneration) return@launch
            YtMusicRepository.removeFromHistory(token).onSuccess {
                if (generation != Innertube.listenerGeneration) return@onSuccess
                // Invalidate the in-memory history cache so the next load fetches fresh data from YouTube
                YtMusicRepository.invalidateHistoryCache()
                onSuccess()
            }.onFailure {
                if (generation != Innertube.listenerGeneration) return@onFailure
                // Put the row back where it was rather than leaving a list that
                // disagrees with the account.
                val current = (_history.value as? UiState.Success)?.data
                if (current != null && removed != null) {
                    _history.value = UiState.Success(ListRowEdit.restore(current, removed))
                }
                Log.w("BitChord", "removeFromHistory failed: ${it.message}")
                onFailure(it)
            }
        }
    }

    /** Recent searches, kept on device as rich entity records. */
    val searchHistory: StateFlow<List<SearchHistoryEntity>> = SearchHistory.recent

    /**
     * Records a full entity payload in the history — used when the user taps
     * a suggestion, result row, or typeahead card so the recents list shows
     * real artwork and metadata instead of raw text.
     */
    fun recordEntity(entity: SearchHistoryEntity) = SearchHistory.record(entity)

    /**
     * Records a track entity from a search hit.
     * Checks _typeaheadResults first (live media while typing), then _results
     * (committed search). Falls back to recording the raw query if no song data
     * is available.
     */
    fun recordSearch() {
        val q = _query.value.trim()
        if (q.isEmpty()) return
        // Prefer typeahead results — they are live and always available while typing.
        val fromTypeahead = _typeaheadResults.value.firstOrNull {
            it is SearchResult.TopTrack || it is SearchResult.Track
        }
        if (fromTypeahead is SearchResult.Track) {
            recordEntity(SearchHistoryEntity(
                id = fromTypeahead.song.videoId,
                title = fromTypeahead.song.title,
                subtitle = listOfNotNull(fromTypeahead.song.artist).joinToString(" · "),
                artworkUrl = fromTypeahead.song.thumbnailUrl,
                entityType = EntityType.TRACK,
            ))
            return
        }
        if (fromTypeahead is SearchResult.TopTrack) {
            recordEntity(SearchHistoryEntity(
                id = fromTypeahead.song.videoId,
                title = fromTypeahead.song.title,
                subtitle = listOfNotNull(fromTypeahead.song.artist).joinToString(" · "),
                artworkUrl = fromTypeahead.song.thumbnailUrl,
                entityType = EntityType.TRACK,
            ))
            return
        }
        // Fall back to committed search results.
        val topResult = (_results.value as? UiState.Success)?.data?.firstOrNull {
            it is SearchResult.TopTrack || it is SearchResult.Track
        }
        if (topResult is SearchResult.Track) {
            recordEntity(SearchHistoryEntity(
                id = topResult.song.videoId,
                title = topResult.song.title,
                subtitle = listOfNotNull(topResult.song.artist).joinToString(" · "),
                artworkUrl = topResult.song.thumbnailUrl,
                entityType = EntityType.TRACK,
            ))
        } else if (topResult is SearchResult.TopTrack) {
            recordEntity(SearchHistoryEntity(
                id = topResult.song.videoId,
                title = topResult.song.title,
                subtitle = listOfNotNull(topResult.song.artist).joinToString(" · "),
                artworkUrl = topResult.song.thumbnailUrl,
                entityType = EntityType.TRACK,
            ))
        } else {
            // Fallback: record as a raw-text entity for backwards compatibility
            recordEntity(SearchHistoryEntity(
                id = "q:$q",
                title = q,
                subtitle = "",
                artworkUrl = null,
                entityType = EntityType.TRACK,
            ))
        }
    }

    /**
     * Runs a term the user picked out of a list rather than typed — a recent
     * search, or one of [suggestions] — and floats it to the top of the
     * history. Picking is as deliberate as submitting, so it searches on the
     * spot.
     *
     * Recording happens downstream via [recordSearch] when the user actually
     * interacts with a result (taps a song, album, or artist card), which
     * ensures the saved entity carries real artwork and metadata instead of
     * a blank placeholder.
     */
    fun searchFor(term: String) {
        _query.value = term
        searchSubmitted = true
        _suggestions.value = emptyList()
        _typeaheadResults.value = emptyList()
        typeaheadFor = null
        // Picking a suggestion or history item is deliberate, but it must NOT
        // pollute the user's YTMusic server-side search history — only an
        // explicit keyboard submission should do that.  Use the anonymous
        // endpoint so YouTube does not log this query against the account.
        runSearch(anonymous = true)
    }

    fun removeSearch(id: String) = SearchHistory.remove(id)

    fun clearSearchHistory() = SearchHistory.clear()

    fun onQueryChange(newValue: String) {
        val previous = _query.value
        _query.value = newValue
        if (newValue.isBlank()) {
            searchSubmitted = false
            _suggestions.value = emptyList()
            _typeaheadResults.value = emptyList()
            typeaheadFor = null
            _results.value = null
            addonSearchJob?.cancel()
            _addonResults.value = null
            // The list is about to switch from search results to recent
            // searches (or the empty state) — without this it can keep
            // whatever scroll offset the results list was left at, landing
            // the new, much shorter list somewhere other than the top.
            _searchScrollReset.value += 1
            return
        }
        // Reset the submission gate so typeahead pipelines fire again.
        searchSubmitted = false
        // The Library source answers from the device on every keystroke (see
        // [libraryResults]); YouTube's completions have nothing to add to it.
        if (_searchSource.value != SearchSource.YOUTUBE) return
        // While typing, surface text completions — the pipeline already feeds
        // them through [suggestRequests] and publishes results via typeahead.
        // The first character of a fresh field skips the debounce: see
        // [instantSuggestRequests].
        if (previous.isBlank()) instantSuggestRequests.tryEmit(newValue)
        else suggestRequests.tryEmit(newValue)
    }

    /**
     * Commits the current query text: clears suggestions/typeahead, runs the
     * full search, and records the term in history for future recall.
     */
    fun submitSearch() {
        val q = _query.value.trim()
        if (q.isEmpty() || _searchSource.value == SearchSource.LIBRARY) return
        searchSubmitted = true
        _suggestions.value = emptyList()
        _typeaheadResults.value = emptyList()
        typeaheadFor = null
        if (_searchSource.value == SearchSource.ADDONS) {
            runAddonSearch(q)
            return
        }
        runSearch(anonymous = false)
    }

    /**
     * Asks every enabled addon for [q] in parallel. A slow or failing addon
     * only costs its own rows; the list is the rest of them, round-robin so
     * no single catalogue buries the others.
     */
    private fun runAddonSearch(q: String) {
        SearchHistory.recordAddonQuery(q)
        addonSearchJob?.cancel()
        _searchScrollReset.value += 1
        // Every enabled addon, including ones the connection's quality setting
        // skips for playback: their rows are still worth seeing, and the
        // search page dims them and says why on a tap — see `isBlocked` there.
        val addons = SourceRegistry.active().filterIsInstance<AddonSource>()
        if (addons.isEmpty()) {
            _addonResults.value = UiState.Error(text(R.string.search_addons_none))
            return
        }
        _addonResults.value = UiState.Loading
        addonSearchJob = viewModelScope.launch {
            val perAddon = coroutineScope {
                addons.map { addon ->
                    async {
                        withTimeoutOrNull(ADDON_SEARCH_TIMEOUT_MS) {
                            runCatching { addon.search(q, limit = ADDON_SEARCH_LIMIT) }.getOrDefault(emptyList())
                        } ?: emptyList()
                    }
                }.map { it.await() }
            }
            val merged = buildList {
                val longest = perAddon.maxOfOrNull { it.size } ?: 0
                for (i in 0 until longest) perAddon.forEach { rows -> rows.getOrNull(i)?.let(::add) }
            }
            _addonResults.value = UiState.Success(merged)
        }
    }

    /**
     * Points the Search tab at YouTube Music or at the Local Music folder.
     *
     * The query carries over: whatever is in the field is answered again by
     * the source just picked, so flipping is a way to compare the two rather
     * than a reset.
     */
    fun setSearchSource(source: SearchSource) {
        if (_searchSource.value == source) return
        _searchSource.value = source
        _suggestions.value = emptyList()
        _typeaheadResults.value = emptyList()
        typeaheadFor = null
        _searchScrollReset.value += 1
        when (source) {
            SearchSource.LIBRARY -> loadLibrarySongs()
            SearchSource.YOUTUBE -> submitSearch()
            SearchSource.ADDONS -> if (_query.value.isNotBlank()) submitSearch()
        }
    }

    /**
     * Reads the Local Music folder for the Library source. Re-read on every
     * switch to it, so files added since — or a permission granted since —
     * are in the next answer; the last list stays up meanwhile.
     */
    fun loadLibrarySongs() {
        viewModelScope.launch {
            val context = getApplication<Application>()
            _librarySongs.value = if (!LocalMediaRepository.hasStoragePermission(context)) {
                UiState.Error(text(R.string.storage_required_read))
            } else {
                runCatching { LocalMediaRepository.getLocalMusic(context) }.fold(
                    onSuccess = { songs ->
                        if (songs.isEmpty()) UiState.Error(text(R.string.no_local_audio_found))
                        else UiState.Success(songs)
                    },
                    onFailure = { UiState.Error(text(R.string.no_local_audio_found)) },
                )
            }
        }
    }

    fun onFilterChange(value: SearchFilter) {
        if (_filter.value == value) return
        _filter.value = value
        searchSubmitted = true
        runSearch()
    }

    /**
     * A search asked for, as a request the pipeline below decides what to do
     * with.
     *
     * [requestId] is what makes a late answer harmless: a response is only
     * written to the screen if its id is still the newest one asked for.
     */
    private data class SearchRequest(
        val query: String,
        val filter: SearchFilter,
        val requestId: Long,
        val anonymous: Boolean = true,
        val listenerGeneration: Long = Innertube.listenerGeneration,
    )

    private fun cacheKey(query: String, filter: SearchFilter) = "${filter.name}:$query"

    /**
     * The results of the longest earlier query this one starts with — near
     * enough to leave up while the narrower search runs.
     */
    private fun prefixMatch(query: String, filter: SearchFilter): List<SearchResult>? {
        val prefix = "${filter.name}:"
        return searchCache.snapshot()
            .filterKeys { it.startsWith(prefix) && query.startsWith(it.removePrefix(prefix), true) }
            .maxByOrNull { it.key.length }
            ?.value
            ?.rows
    }

    private fun runSearch(anonymous: Boolean = true) {
        val query = _query.value
        if (query.isBlank()) {
            // Nothing in flight can still be waiting to overwrite this: the
            // id it would be checked against has already moved past it.
            newestRequestId.incrementAndGet()
            searchSession = null
            _searchLoadingMore.value = false
            _results.value = null
            return
        }
        val id = newestRequestId.incrementAndGet()
        _searchScrollReset.value += 1
        searchSession = null
        _searchLoadingMore.value = false
        searchRequests.tryEmit(SearchRequest(query, _filter.value, id, anonymous))
    }

    /**
     * The search pipeline, started once and left running for the lifetime of
     * the view model.
     *
     * The point of it being one long-lived collector is that a new search no
     * longer cancels the request before it out of a fresh coroutine.
     * Cancelling a call mid-flight tears down its socket, and on a pooled HTTP
     * client that is felt by whatever picks that connection up next — which is
     * how one search could end in "Software caused connection abort" for a
     * request that was never itself in any trouble.
     *
     * There is no debounce here any more, and nothing to absorb: a search is
     * only ever asked for by a deliberate act — the search button, a
     * suggestion or history row, a filter tab — so the request that arrives is
     * already the one the user meant, and making them wait out a timer for it
     * would be a delay with nothing behind it. Typing asks
     * [startSuggestPipeline] for completions instead and leaves the results
     * alone.
     */
    private fun startSearchPipeline() = viewModelScope.launch {
        searchRequests
            .collectLatest { request ->
                if (request.listenerGeneration != Innertube.listenerGeneration) return@collectLatest
                val key = cacheKey(request.query, request.filter)
                // Something to look at immediately: the exact answer if this
                // query has been run before, otherwise the closest earlier
                // one. Only fall back to a spinner with neither.
                val exact = searchCache.get(key)
                val cached = exact?.rows ?: prefixMatch(request.query, request.filter)
                _results.value = cached?.let { UiState.Success(it) } ?: UiState.Loading
                // An explicit submit still has to reach the server even when
                // an anonymous lookup cached the same query: that call is what
                // records it in the account's history.
                if (exact != null && request.anonymous) {
                    searchSession = SearchSession(key, request.requestId, request.filter, exact.continuation)
                    return@collectLatest
                }

                // Search is YouTube's alone. A module is a *substitution*
                // layer, not a catalogue to browse: it never has cover art,
                // radio, related tracks or an album page, so its rows arrived
                // in the results list looking like YouTube's and then behaved
                // nothing like them. Every track found here takes the ordinary
                // YouTube path and is handed to the module at playback time —
                // see [SourceResolver.substituteForYouTube] — which upgrades
                // the ones it holds without any of them having to be a
                // separate row to pick between.
                val result = withContext(Innertube.listenerContext(request.listenerGeneration)) {
                    YtMusicRepository.searchPage(request.query, request.filter, request.anonymous)
                }
                // A search that has been superseded shouldn't land on screen,
                // whether it succeeded or failed.
                if (request.requestId != newestRequestId.get() || request.listenerGeneration != Innertube.listenerGeneration) return@collectLatest
                _results.value = result.fold(
                    onSuccess = { page -> published(page, key, request.requestId) },
                    onFailure = { failure -> UiState.Error(failure.friendly()) },
                )
            }
    }

    /**
     * Continues the visible search only when the list reaches its end. This is
     * deliberately separate from the first-page request: waiting for every
     * continuation was the reason a search sat on a spinner for seconds.
     */
    fun loadMoreSearchResults() {
        val session = searchSession ?: return
        if (session.listenerGeneration != Innertube.listenerGeneration) return
        val token = session.continuation ?: return
        if (_searchLoadingMore.value) return
        _searchLoadingMore.value = true
        viewModelScope.launch(Innertube.listenerContext(session.listenerGeneration)) {
            if (session.listenerGeneration != Innertube.listenerGeneration) return@launch
            val next = YtMusicRepository.searchContinuation(token, session.filter)
            val stillCurrent = searchSession == session && session.requestId == newestRequestId.get() &&
                session.listenerGeneration == Innertube.listenerGeneration
            if (stillCurrent) {
                next.onSuccess { page ->
                    val current = (_results.value as? UiState.Success)?.data.orEmpty()
                    val merged = (current + page.rows).distinctBy(::searchResultKey)
                    searchCache.put(session.key, SearchCacheEntry(merged, page.continuation))
                    searchSession = session.copy(continuation = page.continuation)
                    _results.value = UiState.Success(merged)
                }
                _searchLoadingMore.value = false
            }
        }
    }

    /**
     * The typeahead pipeline, alongside [startSearchPipeline] and for the same
     * structural reason — one long-lived collector rather than a coroutine per
     * keystroke, so a lookup the user has typed past doesn't take a pooled
     * socket down with it.
     *
     * This one *does* debounce, and that isn't the timer that was taken off the
     * search. It's two orders of magnitude shorter, and it's paid for by the
     * request behind it being a few hundred bytes rather than a full page of
     * results — a burst of keystrokes shouldn't each cost a round trip, but the
     * gap has to be short enough that the list is up before the next letter is
     * typed. Nothing is waiting on it either way: the row the user typed is
     * already on screen from the keystroke itself.
     *
     * A failure is left on the floor. There is no worthwhile way to report
     * "couldn't suggest anything" in a list of suggestions, and the typed text
     * is standing there as a working first row regardless.
     */
    @OptIn(FlowPreview::class)
    private fun startSuggestPipeline() = viewModelScope.launch {
        // Whether a list for [input] is still wanted. False once the field has
        // moved on: typed further, or searched — which empties [_suggestions],
        // and a late answer writing to it would reopen the suggestions over
        // the results the user is by then reading.
        fun stillWanted(input: String) = _query.value == input && !searchSubmitted

        // Two doors into one collector: the timed one for a burst of
        // keystrokes, and the immediate one for the first character of a fresh
        // field. [collectLatest] makes the newest request the only one that
        // can land, whichever door it came through.
        merge(
            suggestRequests.debounce(SUGGEST_DEBOUNCE_MS),
            instantSuggestRequests,
        )
            .collectLatest { input ->
                if (!stillWanted(input)) return@collectLatest
                val generation = Innertube.listenerGeneration
                val page = YtMusicRepository.searchSuggestionPage(input).getOrNull()
                    ?: return@collectLatest
                // Asked again on the way back; the field is live throughout.
                if (!stillWanted(input) || generation != Innertube.listenerGeneration) return@collectLatest
                _suggestions.value = listOf(input) +
                    page.queries.filterNot { it.equals(input, ignoreCase = true) }
                // The same answer carries a few entity rows. They are in hand
                // now, while the typeahead search the other pipeline started
                // is still a round trip away, so the dropdown gets something
                // playable immediately and the longer list replaces it later.
                if (typeaheadFor != input && page.rows.isNotEmpty()) {
                    _typeaheadResults.value = page.rows.take(TYPEAHEAD_MAX_RESULTS)
                }
            }
    }

    /**
     * Parallel pipeline that fetches live media results (tracks, artists,
     * albums) for the current query text. Runs alongside [startSuggestPipeline]
     * with its own debounce so a fast typist doesn't saturate the network.
     */
    @OptIn(FlowPreview::class)
    private fun startTypeaheadMediaPipeline() = viewModelScope.launch {
        // Both doors again, for the same reason as [startSuggestPipeline]: the
        // first character of a fresh field goes through the immediate one, and
        // a one-character query still deserves its media rows. The debounce is
        // unchanged, so this pipeline fires exactly when it did before.
        merge(suggestRequests, instantSuggestRequests)
            .debounce(TYPEAHEAD_MEDIA_DEBOUNCE_MS)
            .collectLatest { input ->
                if (input.isBlank()) {
                    _typeaheadResults.value = emptyList()
                    typeaheadFor = null
                    return@collectLatest
                }
                // Only show media results while the user is still typing — not
                // reading committed search results. The query-text check on its
                // own isn't enough: a late suggestion callback can repopulate
                // _suggestions after submission, and we must not re-open the
                // typeahead dropdown under an already-committed search.
                if (searchSubmitted) {
                    _typeaheadResults.value = emptyList()
                    typeaheadFor = null
                    return@collectLatest
                }
                val generation = Innertube.listenerGeneration
                val result = withContext(Innertube.listenerContext(generation)) {
                    YtMusicRepository.searchTypeahead(input).getOrNull()
                }
                // Submission may keep the same query text. Check it after IO too.
                if (searchSubmitted || generation != Innertube.listenerGeneration) return@collectLatest
                // If the field moved on, drop the result silently.
                if (_query.value != input) {
                    _typeaheadResults.value = emptyList()
                    typeaheadFor = null
                    return@collectLatest
                }
                // This answer is a full search page for the exact text in the
                // field, on the All tab — the same request a commit of that
                // text would make. Hand it to the cache so pressing Enter (or
                // picking the text off the list) paints these rows in the same
                // frame instead of holding a spinner through another round
                // trip. The rows kept are all of them, not the [TYPEAHEAD_MAX_RESULTS]
                // the dropdown shows: the committed page is the full first page.
                result?.takeIf { it.rows.isNotEmpty() }?.let { page ->
                    searchCache.put(
                        cacheKey(input, SearchFilter.ALL),
                        SearchCacheEntry(page.rows, page.continuation),
                    )
                }
                // Cap results so the dropdown doesn't grow unbounded.
                typeaheadFor = input
                _typeaheadResults.value = result?.rows.orEmpty().take(TYPEAHEAD_MAX_RESULTS)
            }
    }

    /** Caches and publishes the initial result page without waiting for later pages. */
    private fun published(
        page: YtMusicRepository.SearchPage,
        key: String,
        requestId: Long,
    ): UiState<List<SearchResult>> {
        val rows = page.rows
        if (rows.isEmpty()) return UiState.Error(text(R.string.no_results))
        searchCache.put(key, SearchCacheEntry(rows, page.continuation))
        searchSession = SearchSession(key, requestId, _filter.value, page.continuation)
        prefetchTopResult(rows)
        return UiState.Success(rows)
    }

    private fun searchResultKey(row: SearchResult): String = when (row) {
        is SearchResult.TopTrack -> "v:${row.song.videoId}"
        is SearchResult.Track -> "v:${row.song.videoId}"
        is SearchResult.Browse -> "b:${row.item.browseId}"
    }

    /**
     * The enabled non-YouTube sources, asked at the same time and returned
     * split at YouTube's own place in the order.
     *
     * The split is what makes the Sources screen's ordering visible where it
     * matters most. A library server ranked above YouTube puts its own copies
     * at the top of the results — which is the whole point of ranking it there —
     * and one ranked below appears under them instead.
     *
     * Only the Songs filter fans out: albums, artists and playlists are
     * browse-shaped, and [MusicSource] deliberately answers for tracks only.
     *
     * Asked of the playback list rather than every enabled source, so a result
     * offered here is one this connection's ceiling would actually let play —
     * a row that can only be tapped into a YouTube stream is a lie about where
     * the track is coming from.
     */
    private suspend fun sourceResults(
        query: String,
        filter: SearchFilter,
    ): Pair<List<SearchResult>, List<SearchResult>> = coroutineScope {
        if (filter != SearchFilter.SONGS) return@coroutineScope emptyList<SearchResult>() to emptyList()
        val active = SourceRegistry.activeForPlayback()
        val youtubeRank = active.indexOfFirst { it.kind == SourceKind.YOUTUBE }
            .let { if (it < 0) active.size else it }

        val answers = active
            .filter { it.kind != SourceKind.YOUTUBE }
            .map { source ->
                source to async {
                    // Per-source, so one slow or unreachable server delays the
                    // results by at most this much rather than for as long as
                    // its socket takes to give up.
                    runCatching {
                        withTimeout(SOURCE_SEARCH_TIMEOUT_MS) { source.search(query, SOURCE_SEARCH_LIMIT) }
                    }.getOrDefault(emptyList())
                }
            }

        val above = mutableListOf<SearchResult>()
        val below = mutableListOf<SearchResult>()
        answers.forEach { (source, job) ->
            val rows = job.await().map { SearchResult.Track(it) }
            val rank = active.indexOfFirst { it.configId == source.configId }
            if (rank in 0 until youtubeRank) above += rows else below += rows
        }
        above to below
    }

    /**
     * Warms the stream URL for the top song result the instant results land,
     * not when it's tapped. [AudioCache] gives a head start to whatever's
     * already queued; a fresh search has nothing queued yet, and the top
     * result is overwhelmingly what gets tapped — see [play][MainActivity.play].
     * The exact search result is warmed because video tracks now play their
     * own audio by default; catalogue matching is only requested manually.
     */
    private fun prefetchTopResult(rows: List<SearchResult>) {
        val song = rows.firstNotNullOfOrNull {
            when (it) {
                is SearchResult.TopTrack -> it.song
                is SearchResult.Track -> it.song
                is SearchResult.Browse -> null
            }
        } ?: return
        // Direct Source Stream fetches nothing before it is played. Warming
        // here would also pin JioSaavn's quick answer ahead of the addon.
        if (DirectSourceGate.isActive()) return
        viewModelScope.launch {
            runCatching {
                val audio = song
                // A source-backed row resolves through its own source already
                // and never takes the YouTube path — warming either half of
                // this for one would be work nothing asks for.
                if (SourceRegistry.parseTrackKey(audio.videoId) != null) return@runCatching
                // JioSaavn first, on the same reasoning as the queue's
                // read-ahead: it is the copy that will actually be played if it
                // has the track, so warming YouTube's URL instead warms the one
                // that loses. Pinned through [StreamChoice] so playback opens
                // this very stream rather than racing for it again — see
                // [SourceResolver.prefetchSubstitute], which requires it.
                val warmed = SourceResolver.prefetchSubstitute(
                    TrackMatcher.Target(
                        title = audio.title,
                        artist = audio.artist,
                        durationSec = TrackMatcher.secondsOf(audio.durationText),
                        album = audio.albumName,
                        isExplicit = audio.isExplicit,
                        isVideo = audio.isVideo,
                    ),
                )
                if (warmed != null) {
                    StreamChoice.remember(audio.videoId, warmed, substituted = true)
                    return@runCatching
                }
                // Disabled, or hasn't got it: the tap path falls back to
                // YouTube, so that is what is worth having ready.
                StreamResolver.resolve(audio.videoId)
            }
        }
    }

    companion object {
        /** Today's Top Picks row, kept so the next launch paints it before any request. */
        private const val TOP_PICKS_FILE = "top_picks_v5.json"

        /** The last feed this listener was shown — see [HomeFeedCache]. */
        private const val HOME_FEED_FILE = "home_feed_v1.json"

        /** The last Radio page this listener was shown — see [MixesCache]. */
        private const val MIXES_FILE = "mixes_v1.json"

        /** Explore's category list, kept so the tab paints its grid before any request. */
        private const val EXPLORE_FILE = "explore_moods.json"

        /** The covers Explore's category cards resolved to — see [ExploreArtworkCache]. */
        private const val EXPLORE_ARTWORK_FILE = "explore_artwork_v1.json"

        /**
         * How many category covers the first screen asks for. A phone shows six
         * cards; the rest are asked for as their rows scroll in.
         */
        private const val EXPLORE_ARTWORK_FIRST_SCREEN = 8

        /** How many category pages are read at once for their covers. */
        private const val EXPLORE_ARTWORK_PARALLELISM = 2

        /** How many plays "Jump back in" shows, the same count the history shelf uses. */
        private const val RECENTS_LIMIT = 20

        /** One bad moment on the radio is not an answer: the shelf is asked again after this. */
        private const val ACCOUNT_RECENTS_RETRY_MS = 1_500L
        private const val TASTE_FILE = "taste_profile_v1.json"

        /** How long the liked-id sync stands before the next Library open repeats it. */
        private const val LIKED_SYNC_TTL_MS = 15L * 60 * 1000

        /** Per-addon budget for the Addons search tab; a slow addon is left out, not waited on. */
        private const val ADDON_SEARCH_TIMEOUT_MS = 12_000L
        private const val ADDON_SEARCH_LIMIT = 20

        /** How many Spotify tracks are looked up on YouTube Music at once. */
        private const val SPOTIFY_MATCH_PARALLELISM = 6

        /**
         * How long a keystroke waits before the typeahead is asked about it.
         *
         * Not the search's timer — searches aren't on a timer any more. This
         * one only stops a fast typist spending a round trip per letter, so it
         * wants to be as short as it can be while still collapsing a burst:
         * long enough that "cold" isn't four lookups, short enough that the
         * list is up by the time the thumb has left the key.
         *
         * 120 ms: still longer than the gap between two keys of someone typing
         * at 90 ms a key, so a burst still collapses to one request (measured
         * on the flow arrangement itself), and 60 ms less waiting on every
         * query than the 180 ms it was.
         */
        const val SUGGEST_DEBOUNCE_MS = 120L

        /**
         * Debounce for the parallel media-search pipeline. Slightly longer than
         * text suggestions so it doesn't fire on every single keystroke — a
         * full search is heavier than a suggestion request, and the UI only
         * needs a few results to fill the dropdown.
         */
        const val TYPEAHEAD_MEDIA_DEBOUNCE_MS = 350L

        /**
         * Maximum number of live media results shown in the typeahead dropdown.
         * Enough to give variety without making the list unscrollable.
         */
        const val TYPEAHEAD_MAX_RESULTS = 15

        const val SEARCH_CACHE_ENTRIES = 100

        /**
         * How long any one source gets to answer a search.
         *
         * Short on purpose: these run alongside the YouTube search, and their
         * only job is to be *there* when it lands. A home server reached over
         * a VPN that takes eight seconds has effectively not answered, and
         * holding the whole result list for it would make search feel worse
         * for the sake of results the user can still get by searching again.
         */
        const val SOURCE_SEARCH_TIMEOUT_MS = 4000L

        /** Enough to be worth scrolling, short enough not to bury YouTube's own rows. */
        const val SOURCE_SEARCH_LIMIT = 12

        /**
         * What a page with an empty listing says.
         *
         * Named because it is a state one can be got *out* of, not just a
         * message: an own playlist with nothing in it lands here, and adding the
         * first track to it has to be able to tell "this page is empty" apart
         * from "this page failed to load" — see [appendToOpenPlaylist].
         */

        /**
         * What a downloaded playlist's page says once the files under it are
         * gone.
         *
         * A record here outlives the folder it names — the user is expected to
         * manage Downloads with a file manager — so this is a state its page has
         * to be able to reach, not an error. Named because three places say it:
         * the page, its refresh, and the long-press menu that queues it without
         * opening it.
         */

        fun browseTypeOf(browseId: String, fallback: BrowseType = BrowseType.OTHER): BrowseType = when {
            // Built for playlists, but an album downloaded whole opens through
            // the same prefix, and its page should read as the album it is.
            browseId.startsWith(Downloads.PLAYLIST_PREFIX) ->
                Downloads.recordIdOf(browseId)
                    ?.let { Downloads.collections.value[it] }
                    ?.takeIf { !it.playlist }
                    ?.let { BrowseType.ALBUM }
                    ?: BrowseType.PLAYLIST
            browseId.startsWith(LocalGroups.PREFIX) -> LocalGroups.typeOf(browseId) ?: fallback
            browseId.startsWith(OfflinePlaylists.PREFIX) -> BrowseType.PLAYLIST
            browseId.startsWith("UC") -> BrowseType.ARTIST
            browseId.startsWith("MPREb") || browseId.startsWith("VLOLAK") || browseId.startsWith("OLAK") -> BrowseType.ALBUM
            browseId.startsWith("VL") || browseId.startsWith("PL") -> BrowseType.PLAYLIST
            else -> fallback
        }
    }

    /**
     * A remote file library behind a `local:` page: how to list it and what
     * an empty listing says. One entry per library keeps the detail loader,
     * the refresher and the queue collector from each repeating the switch —
     * a third library adds one line here and nothing anywhere else.
     */
    private data class RemoteLibrary(
        val emptyRes: Int,
        val songs: suspend () -> List<Song>,
    )

    private fun remoteLibrary(browseId: String): RemoteLibrary? = when (browseId) {
        com.music.bitchord.data.webdav.WebDavConfig.BROWSE_ID ->
            RemoteLibrary(
                R.string.webdav_empty,
                com.music.bitchord.data.webdav.WebDavRepository::getSongs,
            )
        com.music.bitchord.data.smb.SmbConfig.BROWSE_ID ->
            RemoteLibrary(
                R.string.smb_empty,
                com.music.bitchord.data.smb.SmbRepository::getSongs,
            )
        else -> null
    }

    private suspend fun remoteSongsState(remote: RemoteLibrary): UiState<List<Song>> =
        com.music.bitchord.data.remote.RemoteListing.state(runCatching { remote.songs() }, text(remote.emptyRes))

    /**
     * Re-reads an open remote-library page after its server settings change.
     * A no-op when the page isn't open — the next visit lists fresh anyway.
     */
    private fun reloadRemoteDetail(browseId: String) {
        if (_detailStack.value.any { page -> page.browseId == browseId }) {
            reloadLocalDetail(browseId)
        }
    }

    fun openDetail(
        browseId: String,
        title: String,
        subtitle: String = "",
        thumbnailUrl: String? = null,
        type: BrowseType = BrowseType.OTHER,
    ) {
        // A fast double tap used to push two identical loading pages and launch
        // two identical browse requests. Besides wasting the connection, both
        // completions then raced to update every matching browse id in the
        // stack. The page is pushed synchronously, so this closes that window
        // without suppressing a deliberate revisit after the first page loads.
        if (_detailStack.value.lastOrNull()?.let {
                it.browseId == browseId && it.songs is UiState.Loading
            } == true
        ) return
        if (browseId.startsWith(SPOTIFY_PAGE_PREFIX)) {
            openSpotifyPage(browseId, title, subtitle, thumbnailUrl)
            return
        }
        val identity = if (browseId.startsWith("local:") ||
            OfflinePlaylists.isOfflinePlaylist(browseId) ||
            Downloads.recordIdOf(browseId) != null || LocalGroups.folderOf(browseId) != null ||
            browseId == CACHE_FOLDER_BROWSE_ID || remoteLibrary(browseId) != null
        ) null else Innertube.listenerGeneration
        // The clock for "the Downloads page is slow" starts at the tap, in the
        // same call the page is pushed from.
        if (browseId == "local:downloads") OfflineMarks.begin("downloads.open")
        val resolved = browseTypeOf(browseId, type)
        _detailStack.value += DetailPage(
            browseId = browseId,
            title = title,
            subtitle = subtitle,
            thumbnailUrl = thumbnailUrl,
            songs = UiState.Loading,
            type = resolved,
            listenerGeneration = identity,
        )
        viewModelScope.launch(identity?.let(Innertube::listenerContext) ?: kotlin.coroutines.EmptyCoroutineContext) {
            fun current() = identity == null || identity == Innertube.listenerGeneration
            if (!current()) return@launch
            // From the tap to the listing: this page's own request, and nothing
            // of the library behind it. Emitted as detail.content below.
            com.music.bitchord.data.LoadMarks.begin("detail.open")
            var sections = emptyList<HomeShelf>()
            // Callers that open an artist from a track — the player, the
            // long-press menu — only have that track's cover art and its full
            // credit ("A, B & C") to hand, so the page swaps in the artist's
            // own picture and name once they arrive.
            var artwork: String? = null
            var name: String? = null
            /**
             * The credit line, when the page had to supply its own.
             *
             * Only a link tapped outside the app arrives with neither — see
             * [com.music.bitchord.playback.MusicLink]. Every other caller was
             * looking at a card that already said this.
             */
            var credit: String? = null
            /** Set when the track list carries on past its first response. */
            var more: String? = null
            /** Tracks YouTube offers to round the playlist out — see [DetailPage.suggestedSongs]. */
            var suggested: List<Song> = emptyList()
            /** Whether this release is already saved — see [DetailPage.library]. */
            var library: LibraryState? = null
            /** YouTube's own "About" blurb — see [DetailPage.description]. */
            var description: String? = null
            /** Artist header stats — see [DetailPage.subscriberCountText]. */
            var subscriberCountText: String? = null
            var monthlyListenerCount: String? = null
            /** Whether this artist is subscribed to — see [DetailPage.subscription]. */
            var subscription: SubscriptionState? = null
            val localPlaylist = com.music.bitchord.data.spotify.LocalPlaylistStore.getPlaylist(browseId)
            val remote = remoteLibrary(browseId)
            // A release downloaded whole and opened by its YouTube id — the
            // Playlists shelf, a search hit — used to wait on the network for
            // tracks already on the device, and showed an error with no
            // connection at all. Its downloaded copy goes up first; the
            // online listing replaces it if and when that arrives.
            val onDevice = if (localPlaylist == null && remote == null && !browseId.startsWith("local:")) {
                downloadedCopyOf(browseId)
            } else {
                emptyList()
            }
            if (!current()) return@launch
            if (onDevice.isNotEmpty()) {
                _detailStack.value = _detailStack.value.map {
                    if (it.browseId == browseId && canApplyListenerDetail(identity, it.listenerGeneration, Innertube.listenerGeneration) && it.songs is UiState.Loading) it.copy(songs = UiState.Success(onDevice)) else it
                }
            }
            if (localPlaylist != null) {
                name = localPlaylist.title
                credit = localizedString(getApplication(), R.string.local_playlist_subtitle, localPlaylist.songs.size)
                artwork = localPlaylist.songs.firstOrNull { !it.thumbnailUrl.isNullOrBlank() }?.thumbnailUrl
            }
            // Named by the store rather than by whatever opened it, which
            // may be a "Playing from" label from before a rename.
            OfflinePlaylists.get(browseId)?.let { name = it.title }
            val local = localPageState(browseId)
            // Reopened by id alone — the player's "Playing from" — a page off
            // the device arrives with only its title, and offline nothing from
            // YouTube or Apple ever lends it a cover. It takes the cover and
            // credit its own card had instead.
            if (local is UiState.Success) {
                val record = Downloads.recordIdOf(browseId)?.let { Downloads.collections.value[it] }
                val group = LocalGroups.groupOf(browseId, local.data)
                if (thumbnailUrl == null) artwork = record?.thumbnailUrl ?: group?.thumbnailUrl
                if (subtitle.isBlank()) credit = (record?.subtitle ?: group?.subtitle)?.ifBlank { null }
            }
            val state = when {
                local != null -> local
                resolved == BrowseType.ARTIST -> {
                    YtMusicRepository.artistPage(browseId).fold(
                        onSuccess = { page ->
                            sections = page.sections
                            artwork = page.thumbnailUrl
                            name = page.name
                            description = page.description
                            subscriberCountText = page.subscriberCountText
                            monthlyListenerCount = page.monthlyListenerCount
                            subscription = page.subscription
                            if (page.songs.isEmpty()) {
                                UiState.Error(text(R.string.no_tracks_here))
                            } else {
                                UiState.Success(page.songs.withArtwork(thumbnailUrl ?: artwork))
                            }
                        },
                        onFailure = { UiState.Error(it.friendly()) },
                    )
                }
                else -> {
                    YtMusicRepository.browseSongs(browseId).fold(
                        onSuccess = { page ->
                            // Free here — the page that returned these rows is
                            // the one thing that states who made the playlist,
                            // so its own menu never has to go and ask. Recorded
                            // even when the listing came back empty.
                            page.owned?.let { setPlaylistOwned(browseId, it) }
                            // Only for the caller that had nothing: a card's own
                            // title is what the user just tapped, and must not
                            // be swapped for the header's wording underneath them.
                            page.header?.let { header ->
                                if (title.isBlank()) name = header.title
                                // Album cards often only carry the artist, while
                                // the page header also carries the release year.
                                // Prefer that richer line so the year appears
                                // directly below the artist on the album page.
                                if (resolved == BrowseType.ALBUM && header.subtitle.isNotBlank()) {
                                    credit = header.subtitle
                                } else if (subtitle.isBlank()) {
                                    credit = header.subtitle
                                }
                                if (thumbnailUrl == null) artwork = header.thumbnailUrl
                            }
                            description = page.description
                            if (page.songs.isEmpty()) {
                                UiState.Error(text(R.string.no_tracks_here))
                            } else {
                                more = page.continuation
                                suggested = page.suggested.withArtwork(thumbnailUrl ?: artwork)
                                library = page.library
                                UiState.Success(page.songs.withArtwork(thumbnailUrl ?: artwork))
                            }
                        },
                        onFailure = { UiState.Error(it.friendly()) },
                    )
                }
            }
            if (!current()) return@launch
            // What a playlist, album or artist page costs before it can draw:
            // one browse, plus whatever the caller already had on the device.
            // The split that matters is this number against the whole tap, so
            // it says whether the page's time is the request or the work after
            // it.
            com.music.bitchord.data.LoadMarks.emit(
                "detail.content",
                com.music.bitchord.data.LoadMarks.since("detail.open") ?: 0L,
            )
            if (state is UiState.Success) {
                com.music.bitchord.data.LoadMarks.count("detail.rows", state.data.size)
            }
            // Update by id — the user may have pushed another page meanwhile.
            // A page showing its downloaded copy takes only a real listing: a
            // failed or empty fetch leaves the downloaded tracks up.
            _detailStack.value = _detailStack.value.map {
                if (it.browseId == browseId &&
                    canApplyListenerDetail(identity, it.listenerGeneration, Innertube.listenerGeneration) &&
                    (it.songs is UiState.Loading || (onDevice.isNotEmpty() && state is UiState.Success))
                ) {
                    it.copy(
                        songs = state,
                        sections = sections,
                        thumbnailUrl = artwork ?: it.thumbnailUrl,
                        title = name ?: it.title,
                        subtitle = credit ?: it.subtitle,
                        suggestedSongs = suggested,
                        continuation = more,
                        library = library,
                        description = description,
                        subscriberCountText = subscriberCountText,
                        monthlyListenerCount = monthlyListenerCount,
                        subscription = subscription,
                    )
                } else {
                    it
                }
            }
            // The rows are up. What is left is drawing them, which the page's
            // own first frame covers; this is the part the folder read is in.
            OfflineMarks.end("downloads.open", "downloads.firstdraw")
            // Only once the first page is on screen: [fillIn] appends to it,
            // and has nothing to append to before this.
            more?.let { fillIn(browseId, it, thumbnailUrl ?: artwork) }
        }
    }

    /**
     * A Spotify playlist opened as an ordinary playlist page.
     *
     * Spotify's rows go up as soon as they are read, each marked as still
     * waiting on its YouTube Music version (see [isMatchPending]); the matches
     * then arrive in order and swap the rows in place, so the page is usable
     * before the last song has been found.
     */
    private fun openSpotifyPage(browseId: String, title: String, subtitle: String, thumbnailUrl: String?) {
        _detailStack.value += DetailPage(
            browseId = browseId,
            title = title,
            subtitle = subtitle,
            thumbnailUrl = thumbnailUrl,
            songs = UiState.Loading,
            type = BrowseType.PLAYLIST,
        )
        viewModelScope.launch {
            val playlistId = browseId.removePrefix(SPOTIFY_PAGE_PREFIX)
            fun open() = _detailStack.value.any { it.browseId == browseId }
            fun setSongs(songs: UiState<List<Song>>) {
                _detailStack.value = _detailStack.value.map {
                    if (it.browseId == browseId) it.copy(songs = songs) else it
                }
            }
            // The list only had a thumbnail; the full-size cover replaces it
            // once this page has asked for it.
            launch {
                val cover = runCatching { SpotifyLibrary.cover(playlistId) }.getOrNull() ?: return@launch
                _detailStack.value = _detailStack.value.map {
                    if (it.browseId == browseId) it.copy(thumbnailUrl = cover) else it
                }
            }
            val tracks = runCatching {
                SpotifyLibrary.tracks(playlistId) { soFar ->
                    setSongs(UiState.Success(soFar.map { it.asPendingSong() }))
                }
            }.getOrElse {
                setSongs(UiState.Error(it.message ?: text(R.string.failed)))
                return@launch
            }
            if (tracks.isEmpty()) {
                setSongs(UiState.Error(text(R.string.spotify_empty_tracks)))
                return@launch
            }
            val gate = Semaphore(SPOTIFY_MATCH_PARALLELISM)
            coroutineScope {
                tracks.forEachIndexed { index, track ->
                    launch {
                        gate.withPermit {
                            if (!open()) return@withPermit
                            val match = runCatching { SpotifyImporter.matchTrack(track) }.getOrNull()
                            val found = match?.copy(thumbnailUrl = match.thumbnailUrl ?: track.imageUrl)
                                ?: track.asPendingSong().let {
                                    it.copy(videoId = SPOTIFY_MISSING_PREFIX + track.id)
                                }
                            _detailStack.value = _detailStack.value.map { page ->
                                val list = (page.songs as? UiState.Success<List<Song>>)?.data
                                if (page.browseId == browseId && list != null && index < list.size) {
                                    page.copy(songs = UiState.Success(list.toMutableList().also { it[index] = found }))
                                } else page
                            }
                        }
                    }
                }
            }
        }
    }

    private fun SpotifyTrack.asPendingSong() = Song(
        videoId = SPOTIFY_PENDING_PREFIX + id,
        title = title,
        artist = artist,
        thumbnailUrl = imageUrl,
        durationText = durationMs.takeIf { it > 0 }?.let { ms ->
            "%d:%02d".format(ms / 60000, ms / 1000 % 60)
        },
        albumName = album,
    )

    /**
     * Pushes one album, playlist or artist out of a device folder as a page of
     * its own, with the rows the folder already had in hand — so it opens on
     * its tracks rather than on a skeleton while the folder is read again.
     * [reloadLocalDetail] keeps it current from there, like any `local:` page.
     */
    fun openLocalGroup(group: LocalGroup) {
        if (_detailStack.value.lastOrNull()?.browseId == group.browseId) return
        _detailStack.value += DetailPage(
            browseId = group.browseId,
            title = group.title,
            subtitle = group.subtitle,
            thumbnailUrl = group.thumbnailUrl,
            songs = if (group.songs.isEmpty()) UiState.Error(text(R.string.no_tracks_here)) else UiState.Success(group.songs),
            type = group.type,
        )
    }

    /** Renames an open page in place — a device playlist, whose title is the store's. */
    fun retitleDetail(browseId: String, title: String) {
        if (title.isBlank()) return
        _detailStack.value = _detailStack.value.map { if (it.browseId == browseId) it.copy(title = title) else it }
    }

    fun reloadLocalDetail(browseId: String) {
        viewModelScope.launch {
            // Re-listing a folder is the other half of the Downloads page's
            // cost: the page is re-read whenever the record changes, which a
            // batch download does once per finished track.
            val timed = browseId == "local:downloads"
            if (timed) OfflineMarks.begin("downloads.reload")
            val state = localPageState(browseId) ?: return@launch
            _detailStack.value = _detailStack.value.map {
                if (it.browseId == browseId) {
                    it.copy(songs = state)
                } else it
            }
            if (timed) OfflineMarks.end("downloads.reload", "downloads.reload")
        }
    }

    /**
     * The listing behind a page whose tracks come from this device or a file
     * server rather than YouTube — a device folder, a release downloaded whole,
     * a playlist in the app's own store, a remote library, or one album or
     * artist grouped out of a folder — or null for every other page.
     *
     * The one place each of those is read, so opening a page, refreshing it
     * and queueing it from a menu can't disagree about what is on it.
     */
    private suspend fun localPageState(browseId: String): UiState<List<Song>>? {
        val context = getApplication<Application>()
        fun nonEmpty(songs: List<Song>, empty: () -> String): UiState<List<Song>> =
            if (songs.isEmpty()) UiState.Error(empty()) else UiState.Success(songs)

        if (OfflinePlaylists.isOfflinePlaylist(browseId)) {
            // A playlist deleted while its page was still reachable — from
            // "Playing from", say — is an empty page, not a YouTube lookup.
            val playlist = OfflinePlaylists.get(browseId) ?: return UiState.Error(text(R.string.no_tracks_here))
            return nonEmpty(LocalMediaRepository.present(context, playlist.songs)) {
                text(if (playlist.isLiked) R.string.offline_liked_empty else R.string.offline_playlist_empty)
            }
        }
        com.music.bitchord.data.spotify.LocalPlaylistStore.getPlaylist(browseId)?.let { playlist ->
            return nonEmpty(playlist.songs) { text(R.string.spotify_import_empty_playlist) }
        }
        remoteLibrary(browseId)?.let { return remoteSongsState(it) }
        LocalGroups.folderOf(browseId)?.let { folderId ->
            // Read off a fresh listing of the folder it came from: a grouping
            // has nothing of its own to read, and whatever the folder says
            // when it can't be listed is what this page says too.
            return when (val folder = localPageState(folderId)) {
                is UiState.Success -> nonEmpty(LocalGroups.songsOf(browseId, folder.data)) { text(R.string.no_tracks_here) }
                null -> UiState.Error(text(R.string.no_tracks_here))
                else -> folder
            }
        }
        return when {
            Downloads.recordIdOf(browseId) != null ->
                nonEmpty(downloadedPlaylist(browseId)) { text(R.string.downloaded_playlist_empty) }
            browseId == "local:downloads" ->
                nonEmpty(Downloads.getDownloadedSongs(context)) { "No downloaded tracks" }
            browseId == CACHE_FOLDER_BROWSE_ID -> cachedSongsState()
            browseId == "local:all" -> if (!LocalMediaRepository.hasStoragePermission(context)) {
                UiState.Error(text(R.string.storage_required_read))
            } else {
                nonEmpty(LocalMediaRepository.getLocalMusic(context)) { text(R.string.no_local_audio_found) }
            }
            else -> null
        }
    }

    /**
     * The tracks of the downloaded playlist [browseId] names that are still on
     * disk, in the order the playlist had.
     *
     * The download record already names those files, so opening this page must
     * not scan every unrelated download first. [Downloads.getCollectionSongs]
     * verifies only this collection and still collapses aliases that point to
     * the same saved file.
     *
     * Empty is the honest answer for a record whose files have all been deleted
     * from under it, and callers turn that into an empty-state message rather than
     * into a blank page.
     */
    private suspend fun downloadedPlaylist(browseId: String): List<Song> {
        val id = Downloads.recordIdOf(browseId) ?: return emptyList()
        return Downloads.getCollectionSongs(getApplication(), id)
    }

    /**
     * The downloaded copy of the release YouTube calls [browseId], if there
     * is one. A playlist is filed under whichever id it was downloaded from,
     * which may or may not carry the `VL` its page id does.
     */
    private suspend fun downloadedCopyOf(browseId: String): List<Song> {
        val bare = browseId.removePrefix("VL")
        val id = Downloads.collections.value.keys.firstOrNull { it.removePrefix("VL") == bare } ?: return emptyList()
        return Downloads.getCollectionSongs(getApplication(), id)
    }

    /**
     * The Cached songs folder: the YouTube and JioSaavn tracks the song cache
     * is holding, most recently played first. See [AudioCache.cachedSongs].
     */
    private suspend fun cachedSongsState(): UiState<List<Song>> {
        val songs = AudioCache.cachedSongs().map { it.song }
        return if (songs.isEmpty()) UiState.Error(text(R.string.cached_songs_empty)) else UiState.Success(songs)
    }

    /**
     * Follows a detail page's continuations in the background, appending each
     * page to what is already being read.
     *
     * A playlist of a few hundred tracks is several round trips, and taking
     * them before showing anything meant a spinner for all of them. Growing
     * the list underneath the reader is also what makes it safe to keep
     * following continuations however deep the playlist runs — nobody is
     * waiting on the last one — so a playlist past YouTube's ~1000-track,
     * ten-page shelf still loads to the end instead of stopping there.
     *
     * Stops the moment the page leaves the stack: there is no one to append
     * for. A page that adds nothing new (below) is the other exit, for a feed
     * that loops back on itself instead of running dry.
     */
    private fun fillIn(browseId: String, token: String, artworkFallback: String?) {
        val identity = _detailStack.value.lastOrNull { it.browseId == browseId }?.listenerGeneration
        if (identity != null && identity != Innertube.listenerGeneration) return
        fillInJobs[browseId]?.cancel()
        fillInJobs[browseId] = viewModelScope.launch(identity?.let(Innertube::listenerContext) ?: kotlin.coroutines.EmptyCoroutineContext) {
            // Publish and draw the first response before spending the shared
            // connection on page two. On a long playlist the continuation can
            // otherwise start in the same main-loop turn as the state update,
            // making a ready first screen feel as if it were still loading.
            delay(150)
            var next: String? = token
            while (next != null) {
                if (identity != null && identity != Innertube.listenerGeneration) return@launch
                val fetched = YtMusicRepository.moreSongs(next).getOrNull() ?: return@launch
                // Repository calls may finish after cancellation. Do not let
                // an in-flight UI page append after the playback service has
                // taken the continuation over.
                currentCoroutineContext().ensureActive()
                if (identity != null && identity != Innertube.listenerGeneration) return@launch
                // The same page can be on the stack twice (opened again from
                // inside itself). One walk per browseId grows every copy; a
                // second walk replaces the first, so each copy merges by key
                // and only takes a token from a page that taught it something.
                val stack = _detailStack.value
                if (stack.none { it.browseId == browseId }) return@launch
                var progressed = false
                val updated = stack.map { current ->
                    if (current.browseId != browseId || !canApplyListenerDetail(identity, current.listenerGeneration, Innertube.listenerGeneration)) return@map current
                    val existing = (current.songs as? UiState.Success)?.data ?: return@map current
                    val known = existing.mapTo(HashSet()) { it.contextEntryKey() }
                    val added = fetched.songs
                        .filter { known.add(it.contextEntryKey()) }
                        .withArtwork(artworkFallback)
                    val knownVideoIds = (existing + added).mapTo(HashSet()) { it.videoId }
                    // Suggestions can arrive on a later page than the real
                    // tracks, once the playlist's own continuation runs dry —
                    // see parsePlaylistShelf — so they're tracked separately
                    // rather than folded into [known].
                    val knownSuggested = current.suggestedSongs.mapTo(HashSet()) { it.videoId }
                    val addedSuggested = fetched.suggested
                        .filter { it.videoId !in knownVideoIds && knownSuggested.add(it.videoId) }
                        .withArtwork(artworkFallback)
                    if (added.isEmpty() && addedSuggested.isEmpty()) return@map current
                    progressed = true
                    current.copy(
                        songs = UiState.Success(existing + added),
                        suggestedSongs = current.suggestedSongs + addedSuggested,
                        continuation = fetched.continuation,
                    )
                }
                // A page with nothing new for any copy means the feed has looped
                // back rather than run dry with a token still attached.
                if (!progressed) return@launch
                _detailStack.value = updated
                next = fetched.continuation
            }
        }.also { job ->
            job.invokeOnCompletion {
                if (fillInJobs[browseId] === job) fillInJobs.remove(browseId)
            }
        }
    }

    /**
     * Applies the service-owned canonical context to its matching open page.
     *
     * The service only materialises a small queue window, while its registry
     * keeps the complete canonical list. Mirroring that registry here avoids a
     * page that appears to stop growing as soon as playback starts.
     */
    private fun applyBoundedContextSnapshot(snapshot: BoundedContextRequests.Snapshot) {
        val browseId = snapshot.request.source.id ?: return
        val stack = _detailStack.value
        val index = stack.indexOfLast { it.browseId == browseId }
        if (index < 0) return
        val page = stack[index]
        if (!canApplyBoundedListenerDetail(
                page.listenerGeneration, snapshot.request.listenerGeneration, Innertube.listenerGeneration,
            )) return
        if (page.type != BrowseType.ALBUM && page.type != BrowseType.PLAYLIST) return
        // Exactly one loader walks the continuation. While the service owns
        // it the page's own fill-in stops; when the service gives up (or never
        // took it — a party, a Cast race) the page resumes from the newest token.
        if (snapshot.serviceOwned) {
            if (snapshot.continuationToken != null) fillInJobs.remove(browseId)?.cancel()
        } else if (snapshot.released && snapshot.continuationToken != null &&
            fillInJobs[browseId]?.isActive != true
        ) {
            fillIn(browseId, snapshot.continuationToken, page.thumbnailUrl)
        }
        val existing = (page.songs as? UiState.Success)?.data ?: return
        val known = existing.mapTo(HashSet()) { it.contextEntryKey() }
        val added = snapshot.songs
            .filter { known.add(it.contextEntryKey()) }
            .withArtwork(page.thumbnailUrl)
        // Never move the page's token backwards: a page whose own fill-in is
        // ahead of the service would otherwise hand a later tap a token for
        // songs it already has, which the registry rejects as a duplicate page.
        val continuation = if (snapshot.songs.size >= existing.size) snapshot.continuationToken else page.continuation
        if (added.isEmpty() && page.continuation == continuation) return
        _detailStack.value = stack.toMutableList().also {
            it[index] = page.copy(
                songs = UiState.Success(existing + added),
                continuation = continuation,
            )
        }
    }

    /**
     * Returns the newest page snapshot for a bounded playback handoff. The
     * page's own fill-in keeps running until the service reports that it has
     * taken the continuation over (see [applyBoundedContextSnapshot]); the
     * tap may yet go down another path, and cancelling here left the page
     * permanently cut short whenever it did.
     */
    fun takePlaybackContext(browseId: String): DetailPage? {
        val stack = _detailStack.value
        val index = stack.indexOfLast { it.browseId == browseId }
        if (index < 0) return null
        val mirrored = BoundedContextRequests.snapshot.value
            ?.takeIf { it.request.source.id == browseId }
        if (mirrored != null) {
            applyBoundedContextSnapshot(mirrored)
            return _detailStack.value.getOrNull(index)
        }
        return stack[index]
    }

    /**
     * An album's track listing doesn't repeat the cover on every row — the
     * page carries it once — so rows arrive with no artwork and stay blank
     * through to the queue and the notification. Fall back to the page's.
     */
    private fun List<Song>.withArtwork(fallback: String?): List<Song> {
        if (fallback == null) return this
        return map { if (it.thumbnailUrl == null) it.copy(thumbnailUrl = fallback) else it }
    }

    /**
     * Home and Explore cards don't say what they point at, and an artist
     * fetched as an album only yields the five songs on its landing page.
     * YouTube's browse ids are prefixed by kind, so use that.
     *
     * Public because the long-press menus ask the same question of a card
     * before offering to queue what is behind it — an artist is not a running
     * order, so it gets no queue actions.
     */
    fun browseTypeOf(browseId: String, fallback: BrowseType = BrowseType.OTHER): BrowseType =
        Companion.browseTypeOf(browseId, fallback)

    /**
     * Every track behind an album or playlist, handed to [onResult] once it is
     * all in.
     *
     * What a long-press on a card is acting on. A card has nothing but a browse
     * id — its page was never opened, so there is no track list anywhere to
     * read — and "add this album to the queue" means the whole album, so this
     * follows continuations to the end rather than taking the first page.
     *
     * Runs in [viewModelScope], not the caller's: the sheet the tap came from
     * closes immediately, and a three-hundred-track playlist must not be
     * abandoned halfway because of it.
     */
    fun collectSongs(
        browseId: String,
        artworkFallback: String? = null,
        onResult: (Result<List<Song>>) -> Unit,
    ) {
        val identity = if (browseId.startsWith("local:") ||
            OfflinePlaylists.isOfflinePlaylist(browseId) ||
            Downloads.recordIdOf(browseId) != null || LocalGroups.folderOf(browseId) != null ||
            browseId == CACHE_FOLDER_BROWSE_ID || remoteLibrary(browseId) != null
        ) null else Innertube.listenerGeneration
        viewModelScope.launch(identity?.let(Innertube::listenerContext) ?: kotlin.coroutines.EmptyCoroutineContext) {
            if (identity != null && identity != Innertube.listenerGeneration) return@launch
            val result = when (val local = localPageState(browseId)) {
                is UiState.Success -> Result.success(local.data)
                is UiState.Error -> Result.failure(IllegalStateException(local.message))
                UiState.Loading -> Result.failure(IllegalStateException(text(R.string.no_tracks_here)))
                null -> YtMusicRepository.allSongs(browseId)
            }
            if (identity != null && identity != Innertube.listenerGeneration) return@launch
            onResult(result.map { it.withArtwork(artworkFallback) })
        }
    }

    /** Pops one page; returns false when there was nothing to pop. */
    fun closeDetail(): Boolean {
        val stack = _detailStack.value
        if (stack.isEmpty()) return false
        _detailStack.value = stack.dropLast(1)
        navigator.onDetailStackShrunk(_detailStack.value.size)
        return true
    }

    /**
     * Loads the channel list, unless it is already in hand.
     *
     * @param force refetch even if it is — after a switch, since the list
     *   itself reports which channel is active.
     */
    fun loadChannels(force: Boolean = false) {
        if (!_signedIn.value) return
        val generation = Innertube.listenerGeneration
        val accountId = _activeAccountId.value
        if (_channelsLoading.value && channelsLoadingGeneration == generation) return
        if (!force && _channels.value.isNotEmpty()) return
        val requestId = ++channelsRequestId
        channelsLoadingGeneration = generation
        _channelsLoading.value = true
        viewModelScope.launch(Innertube.listenerContext(generation)) {
            try {
                val result = YtMusicRepository.accountChannels()
                currentCoroutineContext().ensureActive()
                if (requestId != channelsRequestId || generation != Innertube.listenerGeneration ||
                    accountId != _activeAccountId.value || !_signedIn.value) return@launch
                result.onSuccess {
                    _channels.value = it
                    persistDetectedProfiles(it)
                }
            } finally {
                // A late request cannot clear the new listener's loading state.
                if (requestId == channelsRequestId) _channelsLoading.value = false
            }
        }
    }

    /**
     * Acts as [channel] from here on.
     *
     * Everything already on screen belongs to the channel being left — its
     * library, its hearts, its playlists — so the switch clears them and
     * refetches rather than letting the new identity's pages arrive one at a
     * time on top of the old one's.
     */
    fun selectChannel(channel: AccountChannel) {
        val accountId = _activeAccountId.value ?: return
        val profile = YouTubeProfile(
            profileId = profileId(channel.pageId, channel.dataSyncId, channel.name),
            name = channel.name, handle = channel.subtitle, avatar = channel.thumbnailUrl,
            pageId = channel.pageId, dataSyncId = channel.dataSyncId,
            isBrandAccount = channel.pageId != null,
        )
        selectProfile(accountId, profile.profileId, profile)
    }

    /**
     * A session lifted out of the in-app browser — a fresh sign-in, or the same
     * login now pointed at a different channel.
     *
     * One path for both because they differ in exactly one thing: whether the
     * cookie is new. What follows — adopt the identity the captured page
     * reported, remember it, and refetch everything that belongs to a listener
     * — is the same work either way.
     */
    fun onWebSession(
        session: CapturedSession,
        mode: WebSessionMode,
        onComplete: (Boolean) -> Unit = {},
    ): Job? {
        if (!session.loggedIn) {
            onComplete(false)
            return null
        }
        val oldAccountId = _activeAccountId.value
        val oldProfileId = _activeProfileId.value
        val oldCookie = authStore.cookie
        return viewModelScope.launch {
            // Validate with request-scoped credentials. A failed/cancelled login
            // must not lend its cookie to playback or overwrite a newer account.
            val credentials = Innertube.StagedCredentials(
                session.cookie, session.pageId, session.dataSyncId,
                session.authUser ?: "0", session.visitorData, session.clientVersion,
            )
            val account = withTimeoutOrNull(20_000L) {
                var result = YtMusicRepository.stagedAccount(credentials)
                if (result.isFailure) {
                    delay(750L)
                    result = YtMusicRepository.stagedAccount(credentials)
                }
                result.getOrNull()
            }
            currentCoroutineContext().ensureActive()
            if (account == null || _activeAccountId.value != oldAccountId ||
                _activeProfileId.value != oldProfileId || authStore.cookie != oldCookie) {
                onComplete(false)
                return@launch
            }

            // A channel switch is another identity under the same Google
            // login, never a new Google account. For a fresh sign-in, matching
            // a non-empty email upgrades the existing entry instead of adding
            // a duplicate after cookies rotate.
            val accountId = when (mode) {
                WebSessionMode.SWITCH_CHANNEL -> oldAccountId
                WebSessionMode.SIGN_IN -> authStore.sessions.firstOrNull {
                    account.email.isNotBlank() && it.email.equals(account.email, ignoreCase = true)
                }?.accountId ?: sessionId(session.cookie, null)
            }
            if (accountId == null) {
                onComplete(false)
                return@launch
            }
            val previous = authStore.sessions.firstOrNull { it.accountId == accountId }
            val selectedProfileId = profileId(session.pageId, session.dataSyncId, account.name)
            val profile = YouTubeProfile(
                profileId = selectedProfileId,
                name = account.name,
                handle = account.email,
                avatar = account.thumbnailUrl,
                pageId = session.pageId,
                dataSyncId = session.dataSyncId,
                authUser = session.authUser,
                isBrandAccount = session.pageId != null,
            )
            val hasRealIdentity = profile.pageId != null || profile.dataSyncId != null
            val profiles = previous?.profiles.orEmpty().filterNot { known ->
                known.profileId == profile.profileId ||
                    (hasRealIdentity && known.profileId.startsWith("profile:"))
            } + profile
            val stored = GoogleAccountSession(
                accountId = accountId,
                cookie = session.cookie,
                name = account.name,
                email = account.email,
                profiles = profiles,
                activeProfileId = profile.profileId,
            )

            val wasSignedIn = _signedIn.value
            if (wasSignedIn) cacheCurrentListener()
            // No suspension between the final freshness check and commit.
            currentCoroutineContext().ensureActive()
            Innertube.cookie = session.cookie
            Innertube.adoptSessionScope(
                session.pageId, session.dataSyncId, session.authUser,
                session.visitorData, session.clientVersion, loggedIn = true,
            )
            Innertube.selectChannel(session.pageId, session.dataSyncId, session.authUser)
            authStore.upsertSession(stored)
            authStore.cookie = session.cookie // legacy compatibility only
            _googleAccounts.value = authStore.sessions
            _activeAccountId.value = accountId
            _activeProfileId.value = profile.profileId
            _selectedChannelKey.value = profile.profileId
            _selectedChannelName.value = account.name
            _account.value = account
            _channels.value = emptyList()
            _signedIn.value = true

            // Every resolver verdict and personalised page belongs to the
            // identity that was active before validation succeeded.
            StreamResolver.onSessionChanged()
            if (wasSignedIn) clearListenerState()
            reloadForAccount(accountInHand = true)
            loadChannels(force = true)
            onComplete(true)
        }
    }

    /**
     * What a sign-in found out about a login that has not been saved.
     * Nothing here is persisted; [commitStaged] is what saves it.
     */
    data class StagedSignIn(
        val session: CapturedSession,
        val name: String,
        val email: String,
        val channels: List<AccountChannel>,
    )

    /**
     * Checks a captured login and lists the channels it can act as, without
     * saving anything or changing which account is active.
     *
     * The candidate cookie is passed only to these two request-scoped reads. A
     * login that cannot be verified, or whose channel list cannot be read, is
     * reported as null: no channel is ever picked for the listener.
     * [commitStaged] then saves exactly what they confirmed or chose.
     */
    fun stageWebSession(session: CapturedSession, onResult: (StagedSignIn?) -> Unit): Job? {
        if (!session.loggedIn) {
            onResult(null)
            return null
        }
        // Isolated: the candidate's credentials ride on these requests only.
        // The active account, its channel and playback are never touched, so
        // there is nothing to restore and nothing to overwrite.
        val credentials = Innertube.StagedCredentials(
            cookie = session.cookie,
            pageId = session.pageId,
            dataSyncId = session.dataSyncId,
            authUser = session.authUser ?: "0",
            visitorData = session.visitorData,
            clientVersion = session.clientVersion,
        )
        return viewModelScope.launch {
            val staged = withTimeoutOrNull(20_000L) {
                var account = YtMusicRepository.stagedAccount(credentials)
                if (account.isFailure) {
                    delay(750L)
                    account = YtMusicRepository.stagedAccount(credentials)
                }
                val who = account.getOrNull() ?: return@withTimeoutOrNull null
                val channels = YtMusicRepository.stagedChannels(credentials).getOrNull().orEmpty()
                if (channels.isEmpty()) null
                else StagedSignIn(session, who.name, who.email, channels)
            }
            currentCoroutineContext().ensureActive()
            onResult(staged)
        }
    }

    /**
     * Saves a staged sign-in through the one validated path, acting as
     * [chosen] when the listener picked a channel (null keeps the channel the
     * page was on, which is only right when there was nothing to choose).
     */
    fun commitStaged(
        staged: StagedSignIn,
        chosen: AccountChannel?,
        onComplete: (Boolean) -> Unit,
    ): Job? {
        val channel = if (staged.channels.size == 1) staged.channels.single()
            else staged.channels.firstOrNull { it.key == chosen?.key }
        if (channel == null) { onComplete(false); return null }
        val session = staged.session.copy(pageId = channel.pageId, dataSyncId = channel.dataSyncId)
        return onWebSession(session, WebSessionMode.SIGN_IN, onComplete)
    }

    /** Put request signing back exactly as it was after a rejected candidate. */
    private fun restoreActiveSession(accountId: String?, selectedProfileId: String?) {
        val account = authStore.sessions.firstOrNull { it.accountId == accountId }
        val profile = account?.profiles?.firstOrNull { it.profileId == selectedProfileId }
        Innertube.cookie = account?.cookie
        Innertube.selectChannel(profile?.pageId, profile?.dataSyncId, profile?.authUser)
    }

    /** Selects an identity without ever allowing a response to replace it. */
    fun selectProfile(accountId: String, selectedProfileId: String, supplied: YouTubeProfile? = null) {
        val source = _googleAccounts.value.firstOrNull { it.accountId == accountId } ?: return
        val profile = supplied ?: source.profiles.firstOrNull { it.profileId == selectedProfileId } ?: return
        if (accountId == _activeAccountId.value && profile.profileId == _activeProfileId.value) return
        cacheCurrentListener()
        val index = source.profiles.indexOfFirst { it.profileId == profile.profileId }
        val updatedProfiles = if (index >= 0) {
            source.profiles.toMutableList().apply { set(index, profile) }
        } else {
            source.profiles + profile
        }
        val updated = source.copy(
            profiles = updatedProfiles,
            activeProfileId = profile.profileId,
        )
        authStore.upsertSession(updated)
        authStore.select(accountId, profile.profileId)
        _googleAccounts.value = authStore.sessions
        _activeAccountId.value = accountId
        _activeProfileId.value = profile.profileId
        authStore.cookie = updated.cookie
        Innertube.cookie = updated.cookie
        Innertube.selectChannel(profile.pageId, profile.dataSyncId, profile.authUser)
        _selectedChannelKey.value = profile.profileId
        _selectedChannelName.value = profile.name
        StreamResolver.onSessionChanged()
        clearListenerState(restoreCached = true)
        reloadForAccount()
    }

    /** Returns false at an edge, allowing the avatar to play its elastic cue. */
    fun stepProfile(forward: Boolean): Boolean {
        val target = adjacentProfile(_googleAccounts.value, _activeAccountId.value, _activeProfileId.value, forward)
            ?: return false
        selectProfile(target.first, target.second)
        return true
    }

    fun removeAccount(accountId: String) {
        val wasActive = _activeAccountId.value == accountId
        val fallback = authStore.removeAccount(accountId)
        _googleAccounts.value = authStore.sessions
        if (!wasActive) return
        if (fallback == null) { signOut(); return }
        selectProfile(fallback.accountId, fallback.activeProfileId ?: fallback.profiles.firstOrNull()?.profileId ?: return)
    }

    private fun persistDetectedProfiles(channels: List<AccountChannel>) {
        val accountId = _activeAccountId.value ?: return
        val current = authStore.sessions.firstOrNull { it.accountId == accountId } ?: return
        val detected = channels.map { channel -> YouTubeProfile(
            profileId(channel.pageId, channel.dataSyncId, channel.name), channel.name, channel.subtitle,
            channel.thumbnailUrl, channel.pageId, channel.dataSyncId,
            isBrandAccount = channel.pageId != null,
        ) }
        // A profile captured before its channel existed carries a provisional,
        // name-hash id (see profileId()) rather than the pageId/dataSyncId Google
        // reports here once the channel is live. Once Google actually reports a
        // channel, that placeholder is stale — it would have been listed here
        // too if it still lacked real ids — and it's dropped rather than kept
        // alongside the identity it was standing in for. An empty response
        // (channel not created yet, or a transient miss) must never drop it.
        val stalePlaceholder = if (detected.isEmpty()) emptySet() else current.profiles
            .filter { it.profileId.startsWith("profile:") }
            .map { it.profileId }
            .toSet()
        // Keep the captured active identity if Google's endpoint temporarily
        // omits it; an empty/partial response must never erase a selection.
        val profiles = (current.profiles.filter { known ->
            known.profileId !in stalePlaceholder && detected.none { it.profileId == known.profileId }
        } + detected)
        val selected = when {
            current.activeProfileId != null && current.activeProfileId !in stalePlaceholder -> current.activeProfileId
            current.activeProfileId in stalePlaceholder -> detected.singleOrNull()?.profileId
            else -> null
        } ?: profiles.firstOrNull()?.profileId
        authStore.upsertSession(current.copy(profiles = profiles, activeProfileId = selected), activate = false)
        _googleAccounts.value = authStore.sessions
    }

    /**
     * Drops everything on screen that belongs to the identity being left.
     *
     * The hearts, the playlists and the library are all answers to "who is
     * asking", so keeping them across a switch shows the new channel the old
     * one's music until each page happens to be refetched.
     */
    private fun cacheCurrentListener() {
        val key = listenerKey() ?: return
        listenerCache[key] = ListenerSnapshot(
            _account.value, _library.value, _history.value, _playlists.value, _playlistOwned.value,
        )
    }

    private fun listenerKey(): String? = _activeAccountId.value?.let { accountId ->
        _activeProfileId.value?.let { profileId -> "$accountId:$profileId" }
    }

    /** Remove only the old YouTube listener's pages, never local files/player state. */
    private fun clearListenerSearch() {
        newestRequestId.incrementAndGet()
        searchCache.evictAll()
        searchSession = null
        _results.value = null
        _searchLoadingMore.value = false
        _suggestions.value = emptyList()
        _typeaheadResults.value = emptyList()
    }

    private fun clearListenerDetails() {
        val generation = Innertube.listenerGeneration
        val previous = _detailStack.value
        val retained = previous.map { it.belongsToListener(generation) }
        val kept = previous.filterIndexed { index, _ -> retained[index] }
        val keptIds = kept.mapTo(HashSet()) { it.browseId }
        previous.filterIndexed { index, _ -> !retained[index] }.forEach { page ->
            if (page.browseId !in keptIds) fillInJobs.remove(page.browseId)?.cancel()
        }
        _detailStack.value = kept
        navigator.onDetailStackFiltered(retained)
        navigator.onListenerChanged(generation)
    }

    private fun clearListenerState(restoreCached: Boolean = false) {
        ++channelsRequestId
        _channels.value = emptyList()
        _channelsLoading.value = false
        channelsLoadingGeneration = null
        _account.value = null
        likedSyncJob?.cancel()
        LikeState.clear()
        TopPicks.updateTaste(null)
        _playlistsLoading.value = false
        _playlists.value = emptyList()
        _playlistOwned.value = emptyMap()
        ownershipInFlight.clear()
        _releaseLibrary.value = emptyMap()
        ++exploreRequestId
        exploreRequested = false
        _explore.value = UiState.Loading
        ++moodGenreRequestId
        _selectedMoodGenre.value = null
        _moodGenreShelves.value = UiState.Loading
        homeLoadGeneration.incrementAndGet()
        _home.value = UiState.Loading
        homeContinuation = null
        homeSeenTitles.clear()
        _homeLoadingMore.value = false
        _homeRecentlyPlayedLoading.value = false
        _homePendingShelves.value = 0
        topPicksJob?.cancel()
        _topPicks.value = null
        _topPicksLoading.value = false
        topPicksSlotShown = null
        refreshRequests.clear()
        _refreshing.value = emptySet()
        clearListenerDetails()
        clearListenerSearch()
        songMenuJob?.cancel()
        songMenuVideoId = null
        _songMenu.value = null
        _library.value = UiState.Loading
        _history.value = UiState.Loading
        if (restoreCached) listenerCache[listenerKey()]?.let { cached ->
            _account.value = cached.account
            _library.value = cached.library
            _history.value = cached.history
            _playlists.value = cached.playlists
            _playlistOwned.value = cached.owned
        }
    }

    /**
     * Everything that is "the signed-in listener's", refetched.
     *
     * The scope comes first, and inside one coroutine rather than beside them:
     * which channel the session acts as decides what "the library" and "the
     * history" even refer to, so loading them first and scoping second shows
     * the listener the wrong account's music and then silently disagrees with
     * itself.
     */
    private fun reloadForAccount(accountInHand: Boolean = false) {
        viewModelScope.launch {
            Innertube.ensureSessionScope()
            loadHome()
            loadLibrary()
            // A sign-in has just been handed the account menu by its own
            // validation fetch; asking again here is one round trip spent
            // inside the wait before the first screen appears. Every other
            // caller still needs it, and every caller still needs the write-back
            // it does — see [loadAccount].
            if (!accountInHand) loadAccount()
            loadPlaylists()
        }
    }

    fun signOut() {
        // In a multi-account install, sign out removes only the current Google
        // session and restores another one. A legacy single-account install
        // retains the familiar full sign-out behaviour.
        val current = _activeAccountId.value
        if (current != null && authStore.sessions.size > 1) {
            removeAccount(current)
            return
        }
        authStore.signOut()
        Innertube.cookie = null
        // The mirror image: verdicts reached with a session in hand say nothing
        // about what an anonymous walk will be told, and the clients stood down
        // for refusing the session deserve a fresh hearing without it.
        StreamResolver.onSessionChanged()
        _signedIn.value = false
        _account.value = null
        Innertube.selectChannel(null, null)
        ++channelsRequestId
        _channels.value = emptyList()
        _channelsLoading.value = false
        channelsLoadingGeneration = null
        _selectedChannelKey.value = null
        _selectedChannelName.value = null
        _googleAccounts.value = emptyList()
        _activeAccountId.value = null
        _activeProfileId.value = null
        _library.value = UiState.Loading
        // Ratings and playlists belong to the account that just left; keeping
        // them would show the next signed-in user someone else's hearts.
        likedSyncJob?.cancel()
        LikeState.clear()
        TopPicks.updateTaste(null)
        _playlists.value = emptyList()
        _playlistOwned.value = emptyMap()
        ownershipInFlight.clear()
        _releaseLibrary.value = emptyMap()
        ++exploreRequestId
        exploreRequested = false
        _explore.value = UiState.Loading
        ++moodGenreRequestId
        _selectedMoodGenre.value = null
        _moodGenreShelves.value = UiState.Loading
        homeLoadGeneration.incrementAndGet()
        _home.value = UiState.Loading
        homeContinuation = null
        homeSeenTitles.clear()
        _homeLoadingMore.value = false
        _homeRecentlyPlayedLoading.value = false
        _homePendingShelves.value = 0
        topPicksJob?.cancel()
        _topPicks.value = null
        _topPicksLoading.value = false
        topPicksSlotShown = null
        refreshRequests.clear()
        _refreshing.value = emptySet()
        clearListenerDetails()
        clearListenerSearch()
        songMenuJob?.cancel()
        songMenuVideoId = null
        _songMenu.value = null
        loadHome()
    }

    /**
     * The app language can change while this ViewModel survives the recreated
     * activity; a retained error message keeps the language it was resolved
     * under. The tag records that language so [onAppLocalesChanged] can tell a
     * stale message apart from a current one.
     */
    private var errorLocaleTag: String? = null

    private fun Throwable.friendly(): String {
        errorLocaleTag = currentAppLocaleTag()
        // The detail belongs in the log, never on the screen. This used to end
        // with `message ?: ...`, so any exception the cases above did not name
        // was printed verbatim - which is how "Socket timeout has expired
        // [url=https://music.youtube.com/youtubei/v1/browse?prettyPrint=false&
        // hl=en, socket_timeout=20000] ms" ended up in front of the listener.
        TrackLog.w(
            "BitChord",
            "request failed: ${this::class.java.simpleName}: $message",
        )
        return text(failureTextRes(message, NetworkStatus.isOnline(getApplication())))
    }

    private fun text(id: Int): String = localizedString(getApplication(), id)

    /**
     * Called from the composition with the per-app locales it just read. When
     * they no longer match the tag the retained error was resolved under,
     * Home's error is regenerated in the new language by reloading it; with no
     * retained error there is nothing to regenerate and only the tag advances.
     */
    fun onAppLocalesChanged() {
        val tag = currentAppLocaleTag()
        if (tag == errorLocaleTag) return
        if (_home.value is UiState.Error) loadHome() else errorLocaleTag = tag
    }
}

/**
 * What one lyrics lookup for the playing track was made under. The order and
 * the syllable preference pick a different answer from the same providers, so
 * a change in either is a new lookup, as switching a source on or off is.
 */
/**
 * Which sentence a failed request gets.
 *
 * A resource id, not a string, and that is the point: there is no path from an
 * exception's own text to the screen. Every failure lands on one of these four
 * sentences and the detail goes to the log.
 */
internal fun failureTextRes(message: String?, online: Boolean): Int {
    // A name that would not resolve is the shape both failures arrive in: the
    // phone being offline, and YouTube Music being unreachable from a phone
    // that is online (a DNS server that was not answering yet after a network
    // change, a captive portal, a VPN coming up). Calling both "No internet
    // connection" is what told him he was offline while he was not — and the
    // retry then worked, because the network had only been unreachable for
    // that first request.
    val unresolvedName = message?.contains("resolve host", true) == true ||
        message?.contains("Unable to resolve", true) == true
    // A socket that timed out is the network being slow, not the app failing,
    // and it is the one failure a listener sees most often.
    val timedOut = message?.contains("timeout", true) == true ||
        message?.contains("timed out", true) == true
    return when {
        unresolvedName && !online -> R.string.no_internet_connection
        unresolvedName || timedOut -> R.string.something_went_wrong
        message?.contains("401") == true || message?.contains("403") == true ->
            R.string.youtube_request_rejected
        else -> R.string.something_went_wrong
    }
}

internal fun lyricsLookupKey(
    videoId: String,
    sources: Set<LyricsSource>,
    order: List<LyricsSource>,
    prioritizeSyllableSync: Boolean,
): List<Any> = listOf(videoId, sources, order, prioritizeSyllableSync)

/**
 * The file name of one account's saved row.
 *
 * One per listener, so two accounts on a phone never share a row and neither
 * pays a cold build because the other signed in last. Hashed, because a
 * listener key is not a file name.
 */
internal fun topPicksRowFileName(identity: String?): String =
    "top_picks_" + (identity?.takeIf { it.isNotBlank() } ?: "signed-out").hashCode().toUInt().toString(16) + ".json"
