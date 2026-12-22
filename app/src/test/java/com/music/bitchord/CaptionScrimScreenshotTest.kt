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
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import coil3.SingletonImageLoader
import coil3.request.crossfade
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.TopPick
import com.music.bitchord.data.model.TopPickKind
import com.music.bitchord.data.model.WatchTarget
import com.music.bitchord.ui.screens.TopPicksShelf
import com.music.bitchord.ui.theme.BitChordTheme
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The caption scrim, measured on the card that needed it.
 *
 * A Top Picks card can be a grid of four covers, and white type straight on
 * four busy covers is unreadable — the case that came back from the phone.
 * This renders that card, beside a station and a release, and then reads the
 * frame: the card's foot has to be measurably darker than the same card's
 * middle, because that difference is the whole scrim. It is a number rather
 * than a look, so a later change that thins the ramp out fails here instead
 * of on someone's home screen.
 *
 * The blur half of the material cannot be drawn here: Robolectric has no
 * RenderEffect, so [com.music.bitchord.ui.components.LocalCaptionScrimBlur]
 * stays false in this frame. The gradient is what these frames prove; the
 * blur is proven on a real emulator.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = RobolectricDeviceQualifiers.Pixel7)
abstract class CaptionScrimScreenshotTestBase {
    @get:Rule val compose = createComposeRule()

    /** A cover that fights white type: bright, busy, and with its own text on it. */
    private fun busyCovers(count: Int): List<String> {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        return (0 until count).map { index ->
            val file = File(context.cacheDir, "scrim-cover-$index.png")
            val size = 800
            val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val paint = Paint().apply { isAntiAlias = true }
            canvas.drawColor(android.graphics.Color.rgb(245, 240, 230))
            paint.color = android.graphics.Color.rgb(20 + index * 40, 90, 200 - index * 30)
            canvas.drawRect(0f, 0f, size * 0.55f, size * 0.45f, paint)
            paint.color = android.graphics.Color.rgb(255, 120, 30)
            canvas.drawCircle(size * 0.72f, size * 0.62f, size * 0.3f, paint)
            paint.color = android.graphics.Color.rgb(30, 160, 90)
            canvas.drawRect(0f, size * 0.78f, size.toFloat(), size.toFloat(), paint)
            paint.color = android.graphics.Color.BLACK
            paint.textSize = 96f
            canvas.drawText("COVER $index", 40f, size * 0.3f, paint)
            paint.color = android.graphics.Color.WHITE
            canvas.drawText("TEXT", 40f, size * 0.92f, paint)
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
            file.toURI().toString()
        }
    }

    private fun picks(covers: List<String>): List<TopPick> = listOf(
        // The card that came back from the phone: four covers behind the caption.
        TopPick(
            TopPickKind.DAILY,
            images = covers,
            watch = WatchTarget("queue:daily"),
            preparedSongs = listOf(Song("daily:0", "Fixture song", "Fixture artist", covers.first())),
            subtitle = "Picked for you",
        ),
        TopPick(
            TopPickKind.PERSONAL_STATION,
            images = covers.take(2),
            watch = WatchTarget("queue:station"),
            preparedSongs = listOf(Song("station:0", "Fixture song", "Fixture artist", covers.first())),
        ),
        TopPick(
            TopPickKind.LATEST_RELEASE,
            images = listOf(covers[1]),
            watch = WatchTarget("queue:release"),
            preparedSongs = listOf(Song("release:0", "Fixture song", "Fixture artist", covers[1])),
            subtitle = "New single",
        ),
    )

    protected fun shot(dark: Boolean) {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val original = SingletonImageLoader.get(context)
        val stillLoader = original.newBuilder().crossfade(false).build()
        SingletonImageLoader.setUnsafe(stillLoader)
        try {
            V6ScreenshotTest().installUiHost()
            val covers = busyCovers(4)
            val picks = picks(covers)
            compose.setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f, 1f)) {
                    BitChordTheme(darkTheme = dark) {
                        Box(
                            Modifier.width(390.dp).height(420.dp)
                                .background(MaterialTheme.colorScheme.background)
                                .testTag("scrim-frame"),
                        ) {
                            TopPicksShelf(picks, null, { _, _ -> }, null)
                        }
                    }
                }
            }
            // Only the collage card carries this tag: a station and a release
            // are their own composables, not cards. This fixture has one
            // collage, and the measurement below reads card[0], so one is what
            // the wait needs. Earlier versions waited for three, and before
            // that for a card reading "Daily" that this fixture never had, and
            // both sat here for twenty seconds and failed on a timeout.
            compose.waitUntil(20_000) {
                compose.onAllNodesWithTag("top-pick-card", useUnmergedTree = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }
            repeat(16) {
                org.robolectric.shadows.ShadowLooper.idleMainLooper(64L, java.util.concurrent.TimeUnit.MILLISECONDS)
                compose.mainClock.advanceTimeBy(64L)
                compose.waitForIdle()
            }
            val out = File("build/outputs/roborazzi/caption_scrim_${if (dark) "dark" else "light"}.png")
            out.parentFile?.mkdirs()
            compose.onNodeWithTag("scrim-frame").captureRoboImage(
                out.absolutePath,
                RoborazziOptions(taskType = RoborazziTaskType.Record),
            )
            val frame = android.graphics.BitmapFactory.decodeFile(out.absolutePath)
            checkNotNull(frame) { "no frame written" }

            // The first card is the collage one. Its own bounds decide what is
            // measured, so a change of card size cannot make this pass by luck.
            val card = compose.onAllNodesWithTag("top-pick-card", useUnmergedTree = true)[0]
                .fetchSemanticsNode().boundsInRoot
            val left = (card.left + card.width * 0.12f).toInt().coerceIn(0, frame.width - 1)
            val right = (card.left + card.width * 0.88f).toInt().coerceIn(left + 1, frame.width)
            val top = card.top.toInt().coerceIn(0, frame.height - 1)
            val height = card.height.toInt()
            fun meanLuminance(from: Float, to: Float): Double {
                var sum = 0.0
                var count = 0
                for (y in (top + height * from).toInt() until (top + height * to).toInt() step 2) {
                    if (y !in 0 until frame.height) continue
                    for (x in left until right step 2) {
                        val c = frame.getPixel(x, y)
                        sum += (0.2126 * android.graphics.Color.red(c) +
                            0.7152 * android.graphics.Color.green(c) +
                            0.0722 * android.graphics.Color.blue(c)) / 255.0
                        count++
                    }
                }
                return if (count == 0) 0.0 else sum / count
            }
            val middle = meanLuminance(0.20f, 0.50f)
            val foot = meanLuminance(0.74f, 0.97f)
            println("CAPTION-SCRIM ${if (dark) "dark" else "light"} card=${card.width.toInt()}x$height middle=$middle foot=$foot")
            assertTrue(
                "the caption's foot must be darker than the card's middle: middle=$middle foot=$foot",
                foot < middle - 0.15,
            )
            frame.recycle()
        } finally {
            SingletonImageLoader.setUnsafe(original)
        }
    }
}

class CaptionScrimScreenshotTest_light : CaptionScrimScreenshotTestBase() {
    @Test fun verify() = shot(dark = false)
}

class CaptionScrimScreenshotTest_dark : CaptionScrimScreenshotTestBase() {
    @Test fun verify() = shot(dark = true)
}
