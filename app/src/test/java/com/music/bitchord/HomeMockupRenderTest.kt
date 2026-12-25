@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")
package com.music.bitchord

import coil3.request.crossfade
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.ShelfLayout
import com.music.bitchord.data.model.TopPick
import com.music.bitchord.data.model.TopPickKind
import com.music.bitchord.data.model.TopPickMood
import com.music.bitchord.data.model.UiState
import com.music.bitchord.ui.screens.HomeScreen
import com.music.bitchord.ui.theme.BitChordTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * The four frames of opening Home, at a phone's real size, for a mockup rather
 * than a test: the target, the first thing he sees, the middle, and the end.
 *
 * These are renders of the running screen, not drawings: the same composables
 * the app runs, at Pixel 7 proportions, with the real card text. The covers are
 * a generated fixture because a test has no network; everything else is the app.
 *
 * Order of the row here is the order the app now computes: the newest release,
 * then joyal's Station, then the hour's mood, then the rest rotating.
 */
@OptIn(ExperimentalMaterial3Api::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = RobolectricDeviceQualifiers.Pixel7)
class HomeMockupRenderTest {
    @get:Rule val compose = createComposeRule()

    /** A cover that looks like one: a colour field with a lighter disc on it. */
    private fun cover(index: Int): String {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val file = File(context.cacheDir, "mockup-cover-$index.png")
        if (file.exists()) return file.toURI().toString()
        val bitmap = Bitmap.createBitmap(600, 600, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint().apply { isAntiAlias = true }
        val hues = intArrayOf(
            0xFF2B3A67.toInt(), 0xFF7A3B52.toInt(), 0xFF2E5B4A.toInt(), 0xFF5A3B7A.toInt(),
            0xFF7A5A2B.toInt(), 0xFF2B5A6B.toInt(), 0xFF6B2B3A.toInt(), 0xFF3A5A2B.toInt(),
        )
        canvas.drawColor(hues[index % hues.size])
        paint.color = 0x33FFFFFF
        canvas.drawCircle(300f, 260f, 190f, paint)
        paint.color = 0x22FFFFFF
        canvas.drawCircle(430f, 400f, 120f, paint)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        return file.toURI().toString()
    }

    /** The row as the app orders it: release, station, hour's mood, then the rest. */
    private fun row(withCovers: Boolean): List<TopPick> {
        val picks = mutableListOf(
            TopPick(
                kind = TopPickKind.LATEST_RELEASE,
                title = "Midnight Rain",
                subtitle = "Nova Rae · Single",
                artistName = "Nova Rae",
                images = if (withCovers) listOf(cover(0)) else emptyList(),
            ),
            TopPick(TopPickKind.PERSONAL_STATION),
            TopPick(TopPickKind.MOOD, mood = TopPickMood.FOCUS),
            TopPick(TopPickKind.DISCOVERY_STATION),
            TopPick(TopPickKind.DAILY),
            TopPick(TopPickKind.FRESH),
            TopPick(TopPickKind.REPLAY_DAILY),
            TopPick(TopPickKind.MOOD, mood = TopPickMood.CHILL),
            TopPick(TopPickKind.MOOD, mood = TopPickMood.PARTY),
            TopPick(TopPickKind.RANDOM_DAILY),
        )
        return picks
    }

    private fun shelves(withCovers: Boolean): List<HomeShelf> {
        val tracks = (1..5).map { i ->
            ShelfItem(
                title = listOf("Midnight Rain", "Paper Skies", "Slow Motion", "Neon Hours", "Low Tide")[i - 1],
                subtitle = listOf("Nova Rae", "Vega Noir", "The Lantern Club", "Mira Sol", "Harbour Lights")[i - 1] + " · Song",
                thumbnailUrl = if (withCovers) cover(i) else null,
                videoId = "t$i",
                browseId = null,
            )
        }
        val albums = (1..5).map { i ->
            ShelfItem(
                title = listOf("Crimson Sky", "Afterglow", "Static Bloom", "Golden Hour", "Night Drive")[i - 1],
                subtitle = listOf("Vega Noir", "Mira Sol", "Harbour Lights", "Nova Rae", "The Lantern Club")[i - 1] + " · Album",
                thumbnailUrl = if (withCovers) cover(i + 3) else null,
                videoId = null,
                browseId = "b$i",
            )
        }
        return listOf(
            HomeShelf(title = "New releases", items = albums, layout = ShelfLayout.CARDS),
            HomeShelf(title = "Jump back in", items = tracks, layout = ShelfLayout.LIST),
            HomeShelf(title = "Made for you", items = albums.reversed(), layout = ShelfLayout.CARDS),
        )
    }

    private fun frame(
        name: String,
        state: UiState<List<HomeShelf>>,
        topPicks: List<TopPick>?,
        topPicksLoading: Boolean,
        fontScale: Float = 1f,
    ) {
        V6ScreenshotTest().installUiHost()
        // A still loader: the production components, with the crossfade off, so a
        // cover is drawn in the frame that asks for it rather than a fade later.
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val original = coil3.SingletonImageLoader.get(context)
        coil3.SingletonImageLoader.setUnsafe(original.newBuilder().crossfade(false).build())
        compose.setContent {
            // The device's own density, so the frame is the width a phone really
                // has: forcing 1f made a 718-pixel screen 718dp wide and put four
                // cards where a phone shows one and a half.
                val device = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(device.density, fontScale)) {
                BitChordTheme(darkTheme = true) {
                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                        HomeScreen(
                            state = state,
                            listState = rememberLazyListState(),
                            onItemClick = { _, _ -> },
                            onRetry = {},
                            refreshing = false,
                            onRefresh = {},
                            pullState = rememberPullToRefreshState(),
                            contentPadding = PaddingValues(0.dp),
                            title = "Listen",
                            listenerName = "Joyal",
                            // Without this the screen skips the row entirely: the
                            // shelf is only composed when something can be tapped.
                            onTopPickClick = { _, _ -> },
                            topPicks = topPicks,
                            topPicksLoading = topPicksLoading,
                        )
                    }
                }
            }
        }
        repeat(10) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper(64L, java.util.concurrent.TimeUnit.MILLISECONDS)
            compose.mainClock.advanceTimeBy(64L)
            compose.waitForIdle()
        }
        val out = File("build/outputs/roborazzi/$name.png")
        out.parentFile?.mkdirs()
        compose.onRoot().captureRoboImage(out.absolutePath, RoborazziOptions(taskType = RoborazziTaskType.Record))
    }

    /** 1. The target: everything in place, the row at rest. */
    @Test
    fun frame1_resting() = frame("home_01_resting", UiState.Success(shelves(true)), row(true), false)

    /** 2. The instant of opening, before any data at all. */
    @Test
    fun frame2_firstFrame() = frame("home_02_first_frame", UiState.Loading, null, true)

    /** 3. The cards are there, the covers are not. */
    @Test
    fun frame3_noCovers() = frame("home_03_no_covers", UiState.Success(shelves(false)), row(false), false)

    /** 4. Finished, for comparison with the target. */
    @Test
    fun frame4_finished() = frame("home_04_finished", UiState.Success(shelves(true)), row(true), false)

    /** 5. The same finished screen at twice the text size, where the row has to survive it. */
    @Test
    fun frame5_largeText() =
        frame("home_05_large_text", UiState.Success(shelves(true)), row(true), false, fontScale = 2f)
}
