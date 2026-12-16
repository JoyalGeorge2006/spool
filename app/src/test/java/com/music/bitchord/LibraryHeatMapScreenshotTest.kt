package com.music.bitchord

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.LibraryPage
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.UiState
import com.music.bitchord.ui.AppUi
import com.music.bitchord.ui.AppUiHost
import com.music.bitchord.ui.components.BottomTab
import com.music.bitchord.ui.components.FloatingBottomBar
import com.music.bitchord.ui.components.ListeningMonthMap
import com.music.bitchord.ui.components.MiniPlayer
import com.music.bitchord.ui.icons.BitChordIcons
import com.music.bitchord.ui.replay.ReplayHeroCard
import com.music.bitchord.ui.replay.ReplayStoryPage
import com.music.bitchord.ui.screens.LibraryLink
import com.music.bitchord.ui.screens.LibraryReplayEntry
import com.music.bitchord.ui.screens.LibraryScreen
import com.music.bitchord.ui.theme.BitChordTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.YearMonth

/**
 * Proof of the Library's month map and of the empty/error split, rendered from
 * the real composables rather than drawn.
 *
 * The day data is a fixture; everything a reader sees is the shipped screen:
 * the real LibraryScreen, the real ListeningMonthMap, the real mini player and
 * bottom bar. Recorded with :app:recordRoborazziDevDebug, one PNG per case under
 * app/build/outputs/roborazzi.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = RobolectricDeviceQualifiers.Pixel7)
class LibraryHeatMapScreenshotTest {

    @Before
    fun installUiHost() {
        runCatching { AppUi.host }.onFailure {
            AppUi.install(object : AppUiHost {
                override val swipeToPlayNext = MutableStateFlow(false)
                override val pinnedPlaylists = MutableStateFlow(emptyList<String>())
                override val librarySort = MutableStateFlow(com.music.bitchord.data.settings.LibrarySort.DEFAULT)
                @Composable
                override fun downloadedIds(): Set<String> = emptySet()
            })
        }
    }

    private fun shot(
        name: String,
        dark: Boolean,
        palette: com.music.bitchord.data.settings.PaletteMode,
        content: @Composable () -> Unit,
    ) {
        val stored = com.music.bitchord.data.settings.AppSettings.themeMode.value
        com.music.bitchord.data.settings.AppSettings.setThemeMode(
            if (dark) com.music.bitchord.data.settings.ThemeMode.DARK
            else com.music.bitchord.data.settings.ThemeMode.LIGHT,
        )
        try {
            captureRoboImage("build/outputs/roborazzi/$name.png") {
                BitChordTheme(darkTheme = dark, palette = palette) {
                    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                        content()
                    }
                }
            }
        } finally {
            com.music.bitchord.data.settings.AppSettings.setThemeMode(stored)
        }
    }

    /** Level 0..4 → minutes, the same ladder the map shades with. */
    private val minutesByLevel = mapOf(0 to 0L, 1 to 6L, 2 to 19L, 3 to 41L, 4 to 72L)

    /** His December as it actually stands: 169 minutes across ten days. */
    private val decemberPlan = mapOf(
        1 to 3, 2 to 2, 4 to 3, 6 to 1, 7 to 1, 8 to 2,
        11 to 2, 12 to 1, 15 to 1, 16 to 1,
    )

    private fun ms(plan: Map<Int, Int>): Map<Int, Long> =
        plan.mapValues { (_, level) -> (minutesByLevel[level] ?: 0L) * 60_000L }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun Library(
        state: UiState<LibraryPage>,
        month: YearMonth,
        days: Map<Int, Long>,
        cards: List<ReplayHeroCard>,
        scrolledToEnd: Boolean = false,
    ) {
        val haze = remember { dev.chrisbanes.haze.HazeState() }
        val listState = rememberLazyListState()
        if (scrolledToEnd) {
            LaunchedEffect(Unit) { listState.scrollToItem(Int.MAX_VALUE) }
        }
        val song = remember { Song(videoId = "t1", title = "Parayuvaan", artist = "Jakes Bejoy, Sid Sriram, Neha S. Nair", thumbnailUrl = null) }
        Box(Modifier.fillMaxSize()) {
            LibraryScreen(
                signedIn = true,
                state = state,
                listState = listState,
                onShelfItemClick = {},
                onShelfItemLongPress = {},
                onNewPlaylist = {},
                onImportSpotifyPlaylist = {},
                onShowAll = {},
                replay = {
                    LibraryReplayEntry(
                        cards = cards,
                        loading = false,
                        holder = "JOYAL",
                        memberSince = "12/26",
                        onOpenReplay = {},
                    )
                },
                onSignIn = {},
                onRetry = {},
                refreshing = false,
                onRefresh = {},
                pullState = rememberPullToRefreshState(),
                // The bars float over the page. The app pads this list by
                // maxOf(210.dp while a song is playing, the measured bar
                // height); the fixture plays a song, so it uses the same 210.
                contentPadding = PaddingValues(bottom = 210.dp),
                floatingTitle = true,
                links = listOf(
                    LibraryLink(ShelfItem("Downloads", "Downloaded songs", null, null, "local:downloads"), Icons.Rounded.Download),
                    LibraryLink(ShelfItem("Local Music", "Audio files on device", null, null, "local:all"), Icons.Rounded.Folder),
                ),
                deviceItems = emptyList(),
                listening = { ListeningMonthMap(month = month, days = days, onMonthChange = {}) },
                onFindMusic = {},
            )
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                MiniPlayer(
                    song = song,
                    isPlaying = true,
                    isLoading = false,
                    position = remember { com.music.bitchord.playback.PlaybackPosition().apply { report(45_000L) } },
                    durationMs = 208_000L,
                    hazeState = haze,
                    onPlayPause = {},
                    onNext = {},
                    onPrevious = {},
                    onExpand = {},
                    modifier = Modifier.fillMaxWidth(),
                )
                androidx.compose.foundation.layout.Spacer(Modifier.height(8.dp))
                FloatingBottomBar(
                    tabs = listOf(
                        BottomTab("Listen", BitChordIcons.HomeOutline),
                        BottomTab("Explore", BitChordIcons.Explore),
                        BottomTab("Library", BitChordIcons.Library),
                        BottomTab("Search", BitChordIcons.Search),
                    ),
                    selectedIndex = 2,
                    onTabSelected = {},
                    hazeState = haze,
                )
            }
        }
    }

    private fun shelves(): List<HomeShelf> = listOf(
        HomeShelf(
            title = com.music.bitchord.data.YtMusicRepository.PLAYLISTS_SHELF,
            items = listOf(
                ShelfItem("Rainy days", "Playlist", null, null, "pl1"),
                ShelfItem("Morning mix", "Playlist", null, null, "pl2"),
            ),
        ),
    )

    private fun page(withShelves: Boolean) = LibraryPage(
        likedSongs = emptyList(),
        librarySongs = emptyList(),
        shelves = if (withShelves) shelves() else emptyList(),
        likedContinuation = null,
    )

    /**
     * Both palettes, because the four shading steps have to survive the neutral
     * one as well as the coloured one: Astryx is the app's default and Material
     * You is what his phone runs.
     */
    private fun case(
        base: String,
        state: UiState<LibraryPage>,
        quiet: Boolean,
        empty: Boolean = false,
        scrolledToEnd: Boolean = false,
        todayOnly: Boolean = false,
    ) {
        val month = YearMonth.now().let { if (quiet) it.minusMonths(3) else it }
        val days = when {
            empty -> emptyMap()
            quiet -> ms(mapOf(4 to 1, 21 to 1))
            // Only today, at 41 minutes: the top step below a heavy day, so the
            // cell the live redraw fills is the one thing on the month.
            todayOnly -> mapOf(java.time.LocalDate.now().dayOfMonth to 41L * 60_000L)
            else -> ms(decemberPlan)
        }
        // A fresh account has nothing to headline; his does.
        val cards = if (empty) emptyList() else listOf(
            ReplayHeroCard("MINUTES LISTENED", "169", "40 plays", null, ReplayStoryPage.MINUTES),
        )
        for (palette in listOf(
            com.music.bitchord.data.settings.PaletteMode.ASTRYX,
            com.music.bitchord.data.settings.PaletteMode.MATERIAL_YOU,
        )) {
            val paletteName = if (palette == com.music.bitchord.data.settings.PaletteMode.MATERIAL_YOU) "_materialyou" else ""
            for (dark in listOf(false, true)) {
                shot("${base}${paletteName}_${if (dark) "dark" else "light"}", dark, palette) {
                    Library(
                        state = state,
                        month = month,
                        days = days,
                        cards = cards,
                        scrolledToEnd = scrolledToEnd,
                    )
                }
            }
        }
    }

    @Test fun month_current() = case("library_month_current", UiState.Success(page(true)), false)
    @Test fun month_quiet() = case("library_month_quiet", UiState.Success(page(true)), true)
    @Test fun library_empty() = case("library_empty", UiState.Success(page(false)), false, empty = true)
    @Test fun library_error() = case("library_error", UiState.Error("HTTP 500"), false)

    /** Today alone, so the cell the live redraw fills can be read on its own. */
    @Test fun month_today() =
        case("library_month_today", UiState.Success(page(true)), false, todayOnly = true)

    /** The same page scrolled to its end: the last row clears the player. */
    @Test fun month_current_bottom() =
        case("library_month_current_bottom", UiState.Success(page(true)), false, scrolledToEnd = true)
}
