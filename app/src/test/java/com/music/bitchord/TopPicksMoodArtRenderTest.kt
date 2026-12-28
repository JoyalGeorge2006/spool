@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")
package com.music.bitchord

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import coil3.SingletonImageLoader
import coil3.request.crossfade
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import com.music.bitchord.data.TopPicks
import com.music.bitchord.data.model.TopPick
import com.music.bitchord.data.model.TopPickKind
import com.music.bitchord.data.model.WatchTarget
import com.music.bitchord.ui.screens.TopPicksShelf
import com.music.bitchord.ui.theme.BitChordTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDateTime

/**
 * Two pictures of the same row: the mood tiles waiting on their covers, and the
 * same tiles with the covers over them.
 *
 * This exists because the loading state is the thing that was wrong: a mood
 * card used to draw its title's first letter on a flat colour while its cover
 * was in flight. What it must draw is its own gradient, and then the cover on
 * top of that gradient. The row is rendered with every other place already
 * filled, so the only thing in a loading state in the first picture is the two
 * mood tiles.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = RobolectricDeviceQualifiers.Pixel7)
class TopPicksMoodArtRenderTest {

    @get:Rule
    val compose = createComposeRule()

    private val now = LocalDateTime.of(2026, 12, 28, 9, 0)

    /** A cover that actually decodes, so the second picture is a real cover. */
    private fun coverFixture(): String {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val file = File(context.cacheDir, "mood-cover.png")
        val bitmap = Bitmap.createBitmap(600, 600, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint().apply { isAntiAlias = true }
        canvas.drawColor(android.graphics.Color.rgb(178, 132, 64))
        paint.color = android.graphics.Color.rgb(32, 96, 132)
        canvas.drawCircle(300f, 250f, 150f, paint)
        paint.color = android.graphics.Color.WHITE
        paint.textSize = 64f
        canvas.drawText("COVER", 200f, 480f, paint)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        return file.toURI().toString()
    }

    /** Everything that is not a mood place, filled the way a landing card fills it. */
    private fun landed(pick: TopPick): TopPick = when (pick.kind) {
        TopPickKind.ARTIST_AND_SIMILAR -> pick.copy(
            pending = false,
            title = "An Artist",
            artistName = "An Artist",
            artistBrowseId = "UCartist",
            watch = WatchTarget(playlistId = "RDATartist"),
        )
        TopPickKind.FEATURED_ARTIST -> pick.copy(
            pending = false,
            title = "Another Artist",
            subtitle = "1.2M monthly listeners",
            artistName = "Another Artist",
            artistBrowseId = "UCanother",
            watch = WatchTarget(playlistId = "RDATanother"),
        )
        TopPickKind.LATEST_RELEASE -> pick.copy(
            pending = false,
            title = "An Album",
            subtitle = "An Artist • 2026",
            artistName = "An Artist",
        )
        TopPickKind.NEW_RELEASE_MIX -> pick.copy(
            pending = false,
            title = "New Release Mix",
            subtitle = "An Artist",
            watch = WatchTarget(playlistId = "RDTMAKnew"),
        )
        TopPickKind.PERSONAL_STATION, TopPickKind.DISCOVERY_STATION -> pick.copy(
            pending = false,
            watch = pick.watch ?: WatchTarget(playlistId = "RDTMAKstation"),
        )
        else -> pick
    }

    private fun render(row: List<TopPick>, name: String) {
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f)) {
                BitChordTheme(darkTheme = true) {
                    Box(
                        Modifier
                            .width(411.dp)
                            .height(420.dp)
                            .background(MaterialTheme.colorScheme.background)
                            .testTag("mood-frame"),
                    ) {
                        TopPicksShelf(row, null, { _, _ -> }, null)
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("mood-frame").captureRoboImage(
            "build/outputs/roborazzi/$name.png",
            com.github.takahirom.roborazzi.RoborazziOptions(
                taskType = com.github.takahirom.roborazzi.RoborazziTaskType.Record,
            ),
        )
    }

    @Test
    fun theRowWithItsMoodCoversStillLoading() {
        V6ScreenshotTest().installUiHost()
        val row = TopPicks.reservedRow(now).map(::landed)
        // The two mood places are the only ones still waiting on anything: they
        // must draw their own gradient, with no letter on it.
        render(row, "top_picks_mood_loading")
    }

    @Test
    fun theSameRowWithTheMoodCoversLanded() {
        V6ScreenshotTest().installUiHost()
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val original = SingletonImageLoader.get(context)
        val still = original.newBuilder().crossfade(false).build()
        SingletonImageLoader.setUnsafe(still)
        try {
            val cover = coverFixture()
            val row = TopPicks.reservedRow(now).map(::landed).map { pick ->
                if (pick.kind == TopPickKind.MOOD) pick.copy(images = listOf(cover)) else pick
            }
            render(row, "top_picks_mood_loaded")
        } finally {
            SingletonImageLoader.setUnsafe(original)
        }
    }
}
