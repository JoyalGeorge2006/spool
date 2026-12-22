package com.music.bitchord

import com.music.bitchord.data.model.Song
import com.music.bitchord.data.stats.RankedEntry
import com.music.bitchord.data.stats.RankedSong
import com.music.bitchord.data.stats.ReplaySummary
import com.music.bitchord.data.stats.StatsRange
import com.music.bitchord.ui.stats.StatsScreen
import com.music.bitchord.ui.stats.StatsState
import com.music.bitchord.ui.theme.BitChordTheme
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers.Pixel7
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The stats page, rendered.
 *
 * These are the page as it ships — the real composable, the real theme, the
 * real formatters — with a summary handed to it instead of a store behind it,
 * so a frame can be looked at in CI without playing an hour of music first. The
 * numbers are the same plausible week the approved mockups used, which is what
 * makes a render comparable with them.
 *
 * Captured, not compared: there is no golden image, so these record the page and
 * the run passes; the point is the picture, not a pixel diff.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = Pixel7)
class StatsPageRenderTest {

    @get:Rule val compose = createComposeRule()

    @Test
    fun lightTop() = shot("stats_page_light", dark = false, state = populated(), row = 0)

    @Test
    fun lightCharts() = shot("stats_page_light_charts", dark = false, state = populated(), row = 4)

    @Test
    fun darkTop() = shot("stats_page_dark", dark = true, state = populated(), row = 0)

    @Test
    fun empty() = shot("stats_page_empty", dark = false, state = emptyState(), row = 0)

    @Test
    fun oneSong() = shot("stats_page_one_song", dark = false, state = oneSongState(), row = 0)

    private fun shot(name: String, dark: Boolean, state: StatsState, row: Int) {
        captureRoboImage("build/outputs/roborazzi/$name.png") {
            BitChordTheme(darkTheme = dark) {
                StatsScreen(
                    state = state,
                    onRangeChange = {},
                    onPlaySong = {},
                    onShuffleTopSongs = {},
                    onOpenArtist = { _, _ -> },
                    onOpenHome = {},
                    contentPadding = PaddingValues(0.dp),
                    listState = LazyListState(firstVisibleItemIndex = row),
                )
            }
        }
    }

    // ── the week the mockups drew ───────────────────────────────────────────

    private fun song(title: String, artist: String, plays: Int, ms: Long) = RankedSong(
        song = Song(videoId = title, title = title, artist = artist, thumbnailUrl = null),
        ms = ms,
        plays = plays,
    )

    private fun artist(name: String, plays: Int, ms: Long) = RankedEntry(
        title = name,
        subtitle = null,
        artworkUrl = null,
        browseId = null,
        ms = ms,
        plays = plays,
    )

    private fun populated(): StatsState {
        val songs = listOf(
            song("Akhiyon Se Goli Maare", "Jaspinder Narula, Sonu Nigam", 6, 6 * 252_000L),
            song("Kesariya", "Arijit Singh", 4, 4 * 268_000L),
            song("Tum Hi Ho", "Arijit Singh", 4, 4 * 262_000L),
            song("Kal Ho Naa Ho", "Sonu Nigam", 3, 3 * 302_000L),
            song("Channa Mereya", "Arijit Singh", 3, 3 * 289_000L),
        )
        val artists = listOf(
            artist("Sonu Nigam", 12, 42 * 60_000L),
            artist("Arijit Singh", 9, 24 * 60_000L),
            artist("Jaspinder Narula", 6, 15 * 60_000L),
            artist("Shreya Ghoshal", 3, 10 * 60_000L),
            artist("Pritam", 2, 7 * 60_000L),
        )
        val hours = listOf(
            0.05f, 0.03f, 0.02f, 0.02f, 0.03f, 0.12f, 0.22f, 0.34f,
            0.28f, 0.2f, 0.18f, 0.26f, 0.4f, 1f, 0.72f, 0.5f,
            0.42f, 0.38f, 0.44f, 0.52f, 0.66f, 0.58f, 0.3f, 0.12f,
        ).map { (it * 1_200_000L).toLong() }
        val weekdays = listOf(0.35f, 0.62f, 1f, 0.48f, 0.7f, 0.26f, 0.44f)
            .map { (it * 2_400_000L).toLong() }
        val total = songs.sumOf { it.ms }
        return StatsState(
            range = StatsRange.WEEK,
            summary = ReplaySummary(
                period = null,
                label = "1 week",
                totalMs = total,
                totalPlays = 41,
                songs = songs,
                artists = artists,
                albums = emptyList(),
                genres = emptyList(),
                hourOfDay = hours,
                busiestDay = "2026-12-16",
                busiestDayMs = 2_400_000L,
                distinctSongs = 28,
                distinctArtists = 19,
                distinctAlbums = 12,
                since = "2026-06",
                weekdayMs = weekdays,
            ),
            loading = false,
        )
    }

    private fun oneSongState(): StatsState {
        val songs = listOf(song("Akhiyon Se Goli Maare", "Jaspinder Narula, Sonu Nigam", 1, 252_000L))
        val artists = listOf(artist("Sonu Nigam", 1, 3 * 60_000L))
        val hours = List(24) { if (it == 21) 252_000L else 0L }
        val weekdays = List(7) { if (it == 1) 252_000L else 0L }
        return StatsState(
            range = StatsRange.WEEK,
            summary = ReplaySummary(
                period = null,
                label = "1 week",
                totalMs = 252_000L,
                totalPlays = 1,
                songs = songs,
                artists = artists,
                albums = emptyList(),
                genres = emptyList(),
                hourOfDay = hours,
                busiestDay = "2026-12-21",
                busiestDayMs = 252_000L,
                distinctSongs = 1,
                distinctArtists = 1,
                distinctAlbums = 0,
                since = "2026-12",
                weekdayMs = weekdays,
            ),
            loading = false,
        )
    }

    private fun emptyState() = StatsState(range = StatsRange.WEEK, summary = null, loading = false)
}
