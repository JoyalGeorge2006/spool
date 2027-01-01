package com.music.bitchord

import java.io.File
import android.app.Application
import androidx.annotation.OptIn
import androidx.compose.ui.ComposeUiFlags
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.media3.common.util.UnstableApi
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.memory.MemoryCache
import coil3.request.allowHardware
import coil3.request.crossfade
import coil3.svg.SvgDecoder
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import okhttp3.OkHttpClient
import com.music.bitchord.auth.AuthStore
import com.music.bitchord.data.DebugLog
import com.music.bitchord.data.lyrics.LyricsTranslation
import androidx.appcompat.app.AppCompatDelegate
import com.music.bitchord.ui.player.AndroidPlayerHost
import com.music.bitchord.ui.player.PlayerPlatform
import com.music.bitchord.data.smb.SmbCoverFetcher
import com.music.bitchord.data.webdav.WebDavCoilAuth
import com.music.bitchord.data.canvas.SpotifyToken
import com.music.bitchord.data.spotify.SpotifyLibrary
import com.music.bitchord.playback.AudioCache
import com.music.bitchord.playback.LastPlayed
import com.music.bitchord.playback.BoundedContextPersistence
import com.music.bitchord.playback.OriginalVersion
import com.music.bitchord.data.innertube.Innertube
import com.music.bitchord.data.innertube.AndroidStreamHooks
import com.music.bitchord.data.listentogether.ListenTogether
import com.music.bitchord.data.scrobbling.LastFM
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.SearchHistory
import com.music.bitchord.data.sources.SourceRegistry
import com.music.bitchord.data.stats.ArtistFacts
import com.music.bitchord.data.stats.ListeningStats
import com.music.bitchord.download.Downloads
import com.music.bitchord.download.PlaylistSync
import androidx.work.Configuration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlin.concurrent.thread

class BitChordApplication : Application(), SingletonImageLoader.Factory, Configuration.Provider {

    /** Asked for on first use rather than at launch; see [PlaylistSync.init]. */
    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().build()

    @OptIn(UnstableApi::class)
    @kotlin.OptIn(ExperimentalComposeUiApi::class)
    override fun onCreate() {
        super.onCreate()
        // The clock every load measurement is reported against: when this
        // process started, so "first cover at 2.4s" means from the app opening
        // rather than from whenever the page happened to compose.
        com.music.bitchord.data.LoadMarks.begin("app.start")
        // What the app's own data is made of: one file walk on a background
        // thread a moment after the app is up, so "81 MB of user data" has an
        // answer taken from the phone instead of a guess about the code.
        Thread { com.music.bitchord.data.StorageReport.report(this) }.start()
        // First, so a crash anywhere below is written down and counted.
        com.music.bitchord.diagnostics.CrashLog.init(this)
        com.music.bitchord.data.StartupTrace.mark("crashlog")
        com.music.bitchord.data.UpdateDownloads.initialize(this)
        // The DJ: its history and the pool it reads, started once with the rest.
        com.music.bitchord.dj.DjSession.init(this)
        // The player is drawn by the shared UI module; this is what it reads
        // underneath — settings, the Canvas decoder, outputs, the party.
        AndroidStreamHooks.installEarly()
        PlayerPlatform.install(AndroidPlayerHost(this))
        com.music.bitchord.ui.AppUi.install(com.music.bitchord.ui.AndroidAppUiHost)
        com.music.bitchord.data.StartupTrace.mark("ui.host")
        // The shared data layer (lyrics, the YouTube Music client) logs to
        // logcat on debug builds only, as the app's own DebugLog always has.
        if (BuildConfig.DEBUG) {
            DebugLog.sink = DebugLog.Sink { level, tag, message, error ->
                when (level) {
                    'D' -> android.util.Log.d(tag, message, error)
                    'I' -> android.util.Log.i(tag, message, error)
                    'W' -> android.util.Log.w(tag, message, error)
                    else -> android.util.Log.e(tag, message, error)
                }
            }
        } else {
            // R8 strips android.util.Log from a release build (proguard-rules.pro);
            // this stops Media3 composing the lines it would have handed it.
            androidx.media3.common.util.Log.setLogLevel(androidx.media3.common.util.Log.LOG_LEVEL_OFF)
            // java.util.logging reaches logcat without android.util.Log, through
            // the handler Android installs on its root logger — the Discord
            // gateway's connection chatter went out that way.
            java.util.logging.LogManager.getLogManager().reset()
            java.util.logging.Logger.getLogger("").level = java.util.logging.Level.OFF
        }
        // Compose re-votes the window's frame rate from dispatchDraw on every
        // frame (API 35+), and Samsung's View logs each vote together with a
        // stack walk of its caller: measured on an S22, 8,000 lines in two
        // minutes, two stack traces built on the main thread per frame. The app
        // asks for its refresh rate itself (MainActivity.applyPerformanceMode),
        // so those votes buy nothing — and they kept resetting that request.
        ComposeUiFlags.isAdaptiveRefreshRateEnabled = false
        // The Spotify library and import live in the shared module; the tokens are the WebView's.
        SpotifyLibrary.auth = SpotifyLibrary.Auth {
            SpotifyToken.accessToken()?.let { SpotifyLibrary.Tokens(it, SpotifyToken.clientToken()) }
        }
        // The per-app language picker, which YouTube Music's `hl` follows.
        // Full tag (zh-Hant / zh-Hans preserved); Innertube maps to hl/gl.
        Innertube.appLanguage = { AppCompatDelegate.getApplicationLocales().get(0)?.toLanguageTag() }
        migrateScriptOnlyAppLocale()
        LyricsTranslation.cacheDir = cacheDir
        // Where the signed-in request scope is kept between launches, so the
        // first Home page does not wait for the music.youtube.com shell to be
        // fetched again — see Innertube.scopeStoreDir.
        // filesDir, not cacheDir: the scope names the account the session
        // belongs to, and the system may clear cacheDir at any moment without
        // the app knowing. Losing it costs a full HTML shell fetch; keeping it
        // somewhere the app controls is the point of storing it at all.
        Innertube.scopeStoreDir = File(filesDir, "session-scope").apply { mkdirs() }
        // Artist pages kept between builds; see ArtistPageCache.
        com.music.bitchord.data.ArtistPageCache.attach(File(filesDir, "artist_pages_v1.json"))
        // PlaybackService shares this process, so seeding the cookie here means
        // stream resolution is authenticated from the first play onwards.
        authStore = AuthStore(this)
        com.music.bitchord.data.StartupTrace.mark("authstore")
        // Opened off the main thread, alongside everything below: none of these
        // reads a setting or the session, and between them they are the slowest
        // opens at startup — SourceRegistry's encrypted store most of all.
        // Started only once [AuthStore] exists, because both encrypted stores
        // share one keystore master key and a first launch must not have two
        // threads racing to create it. Joined before onCreate returns, so
        // nothing that runs after startup can see any of them half open.
        com.music.bitchord.data.StartupTrace.mark("background.start")
        // Not joined. On a clean install this open creates the keystore's master
        // key for the first time, and joining made the first frame wait for it:
        // twelve seconds and an ANR dialog on a new phone. Whatever writes to
        // these stores waits for them instead, in SourceRegistry.awaitReady();
        // readers see an empty state that fills, which is what a redraw wants.
        thread(name = "startup-init") {
            try {
                SourceRegistry.init(this)
                AndroidStreamHooks.initInnerTubeX(this)
            } catch (t: Throwable) {
                // One failure here must not take the process down: an uncaught
                // exception on any thread ends the app. The store stays shut
                // until the screen that needs it asks again.
                android.util.Log.w("BitChord", "startup-init failed: " + t.message)
            }
        }
        // Migration-safe: an old single cookie becomes the first encrypted
        // session, while newer installs restore the profile the listener chose.
        val restoredSession = authStore.activeSession
        if (restoredSession != null && authStore.activeAccountId == null) {
            authStore.select(restoredSession.accountId, restoredSession.activeProfileId)
        }
        authStore.cookie = restoredSession?.cookie
        Innertube.cookie = restoredSession?.cookie
        // Which account that cookie actually acts as. Read here rather than on
        // demand so the answer is usually in hand before the first request needs
        // it: a play registered under the wrong account is indistinguishable, to
        // the listener, from one that was never registered at all. Fire and
        // forget — every caller works without it, just less precisely.
        if (restoredSession != null) {
            // After the cookie, never before: setting the cookie clears any
            // channel the last session was acting as, so restoring the choice
            // first would restore it into the value about to be wiped.
            restoredSession.profiles.firstOrNull { it.profileId == restoredSession.activeProfileId }
                ?.let { Innertube.selectChannel(it.pageId, it.dataSyncId, it.authUser) }
            CoroutineScope(Dispatchers.IO + com.music.bitchord.data.LoggedCoroutineFailures).launch { Innertube.ensureSessionScope() }
        }
        AppSettings.init(this, authStore)
        com.music.bitchord.data.StartupTrace.mark("settings")
        // The launcher entry the user picked, made the only one. After
        // [AppSettings.init] rather than before it: read earlier, every launch
        // would put the default icon back and switch the chosen one off. Old
        // icon aliases still launch after upgrade and already carry spool's
        // single logo, so they are normalized here too.
        runCatching { AppIcon.apply(this, AppSettings.appIcon.value) }
            .onFailure { android.util.Log.w("spool", "Launcher migration will retry on next start", it) }
        com.music.bitchord.ui.SpoolMotionPolicy.install(this)
        // Restores a party this device is still a member of, so a process death
        // mid-session is something the rest of the party never sees. The socket
        // and the clock offset are not restored — both are re-established on
        // the next connect, which is the only way to be sure they are current.
        ListenTogether.init(this)
        LastPlayed.init(this)
        // Which tracks the listener has reverted to YouTube's own upload. Read
        // by [Song.toMediaItem], so it has to be open before the restart
        // snapshot below is turned back into queue items.
        OriginalVersion.init(this)
        // What's already saved to Downloads, so the song menu can say so
        // without a media-store query per row.
        Downloads.init(this)
        // One cache directory can only be opened once per process, and
        // PlaybackService shares this one — so it's opened here, not there.
        AudioCache.init(this)
        com.music.bitchord.data.StartupTrace.mark("audiocache")
        // A sideloaded update is just a new APK over the old one, so app data —
        // including whatever the old build left in the image cache — survives
        // it untouched. Wipe that on the first launch of a higher versionCode so
        // a format change between builds can't serve stale bytes.
        //
        // The song cache is deliberately *not* wiped here any more. It is the
        // Cached songs folder and what plays offline, and clearing it on every
        // update is what made the whole folder disappear overnight whenever a
        // new build was installed. A build that really does change its keys or
        // its bytes says so through AudioCache's own cache format instead.
        // The memory cache only. The disk cache is deliberately kept across an
        // update: a cover is keyed by its own URL and the size it is drawn at,
        // so an older build's bytes cannot be served for a newer request, and
        // the first cold open after an update is exactly when those bytes are
        // worth most. Nothing else depends on the version bump.
        if (AppSettings.consumeVersionUpdate(BuildConfig.VERSION_CODE)) {
            SingletonImageLoader.get(this).memoryCache?.clear()
        }
        // Everything below that the first frame does not read is opened on a
        // lane nobody waits for. These were all on the main thread, and the
        // join at the end of onCreate made the first frame pay for them
        // whether or not the listener ever opened the screen that needed them.
        // Each one is opened by a later action: a search (the addon token), a
        // play (the lossless gate), the Replay page (listening stats), the
        // artist row (facts), the sync job (playlists), a canvas lookup
        // (Spotify). Started after AppSettings and Downloads, which two of
        // them read.
        // One failure in here must not take the process down: an uncaught
        // exception on any thread ends the app, and none of these is worth
        // that. It is logged instead, and the store simply stays shut until
        // the screen that needs it asks again.
        com.music.bitchord.data.StartupTrace.mark("background.not-joined")
        thread(name = "startup-later") {
            // One failure in here must not take the process down, and must not
            // skip the rest either: an uncaught exception on any thread ends the
            // app, and each of these is opened separately so a broken one leaves
            // the other nine working.
            fun lane(what: String, block: () -> Unit) {
                runCatching(block).onFailure {
                    com.music.bitchord.data.TrackLog.w("BitChord", "startup: $what did not open", it)
                }
            }
            lane("the addon session") { com.music.bitchord.data.sources.addon.AddonAuth.init(this) }
            lane("the lossless output gate") { com.music.bitchord.playback.audio.LosslessOutput.init(this) }
            lane("search history") { SearchHistory.init(this) }
            lane("the bounded context store") { BoundedContextPersistence.init(this) }
            lane("the party queue stash") { com.music.bitchord.playback.PartyPersonalQueueStash.init(this) }
            lane("playlist sync") { PlaylistSync.init(this) }
            // Marked before it opens: Home's "Jump back in" used to be built
            // from this record, so this moment is when the shelf could first be
            // drawn. Beside the shelf's own mark in the same file, it says how
            // much of the shelf's wait was this queue and nothing else.
            lane("listening stats") {
                com.music.bitchord.data.StartupTrace.mark("later.listening-stats")
                ListeningStats.init(this)
            }
            lane("artist facts") { ArtistFacts.init(this) }
            lane("the Spotify token") { SpotifyToken.init(this) }
            lane("Last.fm") { initLastfm() }
        }
        // Joined first, then the later lane: SourceRegistry and the InnerTubeX
        // hooks create the keystore master key, and a second thread opening an
        // encrypted store while that is being created is the race the comment
        // above warns about. Starting after the join costs nothing the first
        // frame can feel, because the main thread was waiting for these two
        // either way.
        //
        // What the whole of onCreate cost, written where a probe can read it
        // without root: R8 strips android.util.Log from a release build, so a
        // mark that only went to logcat would be invisible in the build people
        // install.
        com.music.bitchord.data.StartupTrace.mark("oncreate.end")
        com.music.bitchord.data.StartupTrace.dump(this)
        // Once more after the first frame, so the feed, the row and the covers
        // land in the same file as the startup sections.
        Thread {
            runCatching { Thread.sleep(12_000) }
            com.music.bitchord.data.StartupTrace.dump(this)
        }.start()
    }

    /**
     * Coil's own transport, separate from [Http][com.music.bitchord.data.Http]'s
     * playback-tuned client.
     *
     * Wikimedia (which serves signature art) answers generic clients with
     * HTTP 403 under its User-Agent policy, so every image request carries an
     * identifying agent. Anything else falls through to Coil's own fetchers.
     */
    private val coilHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            // OkHttp allows five requests per host by default, and every cover
            // on a screen comes from the same one (lh3.googleusercontent.com
            // or ytimg). A nine-tile grid therefore loaded in two serialised
            // rounds of five, which on slow Wi-Fi is the whole of its first
            // paint. Ten lets one screen's covers go out together without
            // looking like a burst to the CDN.
            .dispatcher(
                okhttp3.Dispatcher().apply {
                    maxRequestsPerHost = 10
                },
            )
            .addInterceptor { chain ->
                chain.proceed(
                    chain.request().newBuilder()
                        .header(
                            "User-Agent",
                            "BitChord/${BuildConfig.VERSION_NAME} (Android; +https://github.com/kushagrasinghx/BitChord)",
                        )
                        .build(),
                )
            }
            .build()
    }

    /**
     * Artwork loading, which was previously left entirely on Coil's defaults.
     *
     * The defaults aren't unreasonable, but the disk cache is sized at 2% of
     * free space — which on a full phone is the 10MB floor, a few screens of
     * covers, and covers are exactly the thing worth still having tomorrow.
     * Naming a directory alongside it keeps that cache somewhere identifiable
     * rather than in the process's temp dir.
     */
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            // Covers on the WebDAV server need the credential or every one
            // of them 401s — which reads as "this track has no artwork".
            // Coil's own transport never sees Http.client's interceptor, so
            // the header is attached per request instead. See WebDavCoilAuth.
            .components {
                add(WebDavCoilAuth())
                // Covers filed on the SMB share; anything else falls
                // through to Coil's own fetchers. See SmbCoverFetcher.
                add(SmbCoverFetcher.Factory())
                // Artist signatures are usually SVG, which Coil can't
                // decode without this. See ArtistSignatureRepository.
                add(SvgDecoder.Factory())
                // Wikimedia 403s Coil's default client; see [coilHttpClient].
                add(OkHttpNetworkFetcherFactory(callFactory = { coilHttpClient }))
            }
            .memoryCache {
                // An explicit ceiling, not a share of the heap. Coil's 20%
                // default is about 100MB on a 512MB device, and a cache that
                // large is a GC pause rather than a saving: the bitmap that
                // pushes it over gets freed while it is still being drawn.
                // Covers are now fetched at the size they draw (see
                // artworkPxFor), so 48MB holds a full Listen screen at 3x with
                // room to spare, and the 100MB disk cache below covers the rest.
                MemoryCache.Builder()
                    .maxSizeBytes(48L * 1024 * 1024)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    // In filesDir, not cacheDir: Android is free to empty the
                    // cache folder under a full phone, and the covers are
                    // exactly what the next cold start has nothing else to
                    // show. Still capped at 100MB.
                    .directory(filesDir.resolve("image_cache"))
                    .maxSizeBytes(100L * 1024 * 1024)
                    .build()
            }
            // Covers arriving with a hard cut read as the list flickering as
            // it scrolls; a short fade reads as them developing.
            .crossfade(200)
            // Debug builds only: one log line per image request — URL, size,
            // bytes, how long it took, and whether it came from the cache —
            // which is how the number of cover requests is counted on a device.
            // Release builds keep the silent loader (the logger's own note: it
            // costs time and prints URLs). See docs/perf/home-covers-audit.md.
            .apply { if (BuildConfig.DEBUG) logger(coil3.util.DebugLogger()) }
            .allowHardware(!emulatedGpu)
            .build()

    /**
     * Whether graphics here go through an emulator's GL translator rather than
     * a real GPU driver — see [newImageLoader].
     *
     * On BlueStacks (Android 9) uploading a hardware bitmap aborts the whole
     * process: the renderer turns a cover into a texture, the translator
     * answers GL_INVALID_ENUM, and hwui's own error check kills the app —
     * `glGenTextures error! GL_INVALID_ENUM`, from RenderThread, each time the
     * app came back to the foreground with a 640px cover to decode. Covers in
     * ordinary bitmaps never take that path.
     *
     * Asked of the driver on disk rather than of build properties, because
     * emulators spoof those — BlueStacks reports itself as a Qualcomm Galaxy
     * S22. `libEGL_emulation` is the AOSP emulator's translator, which no
     * phone ships.
     */
    private val emulatedGpu: Boolean by lazy {
        listOf("/vendor/lib64", "/vendor/lib", "/system/lib64", "/system/lib")
            .any { java.io.File("$it/egl/libEGL_emulation.so").exists() }
    }

    private fun initLastfm() {
        val sessionKey = AppSettings.lastfmSessionKey.value
        if (sessionKey.isBlank()) return
        val endpoint = AppSettings.lastfmEndpoint.value.ifBlank { LastFM.DEFAULT_API_ENDPOINT }
        val apiKey = AppSettings.lastfmApiKey.value.trim()
        val secret = AppSettings.lastfmSecret.value.trim()
        if (apiKey.isBlank() || secret.isBlank()) return
        LastFM.configure(
            endpoint = endpoint,
            apiKey = apiKey,
            secret = secret,
            sessionKey = sessionKey,
        )
    }

    companion object {
        lateinit var authStore: AuthStore
            private set

        /**
         * One-time move from region-less script tags to regional ones.
         *
         * Early builds of the Simplified/Traditional picker stored `zh-Hant` /
         * `zh-Hans`. Android Views resolve those (script qualifiers), but the
         * shared Compose resources only match language + region — so Settings
         * read Traditional while the player read Simplified. Regional tags
         * match on both systems. Bare `zh` is left alone: it historically
         * meant Simplified.
         */
        private fun migrateScriptOnlyAppLocale() {
            val current = AppCompatDelegate.getApplicationLocales().get(0)?.toLanguageTag()
            val replacement = when (current) {
                "zh-Hant" -> "zh-TW"
                "zh-Hans" -> "zh-CN"
                else -> return
            }
            AppCompatDelegate.setApplicationLocales(
                androidx.core.os.LocaleListCompat.forLanguageTags(replacement),
            )
        }
    }
}
