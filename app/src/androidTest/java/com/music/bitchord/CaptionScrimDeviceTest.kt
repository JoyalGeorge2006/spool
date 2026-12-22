@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")
package com.music.bitchord

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.net.Uri
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.TopPick
import com.music.bitchord.data.model.TopPickKind
import com.music.bitchord.data.model.WatchTarget
import com.music.bitchord.ui.components.LocalCaptionScrimBlur
import com.music.bitchord.ui.components.LocalCaptionScrimEnabled
import com.music.bitchord.ui.screens.TopPicksShelf
import com.music.bitchord.ui.theme.BitChordTheme
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4

/**
 * The caption scrim's blur half, on a real Android frame.
 *
 * Robolectric cannot draw a blur, so the unit-test render proves the gradient
 * and this proves the rest: the same collage card is captured twice, once with
 * [LocalCaptionScrimBlur] off and once on, on the same device at the same size,
 * and the two frames are measured. The blurred one has to carry measurably less
 * detail in the caption's band — that is what a blur is — while the text still
 * sits on the same gradient.
 *
 * What it does not prove: anything about a particular phone's speed, or that
 * Blur effects is on in the app's own settings. The switch is the app's; here
 * the flag is set directly so the material can be looked at.
 */
@RunWith(JUnit4::class)
class CaptionScrimDeviceTest {

    @get:Rule val compose = createAndroidComposeRule<MainActivity>(
        // Same reason as the other emulator tests: the activity's own scopes
        // resume on real transports, so effects are queued through Compose's
        // UI-thread test clock rather than left to an unconfined dispatcher.
        effectContext = kotlinx.coroutines.test.StandardTestDispatcher(),
    )

    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()

    private fun save(name: String, bitmap: Bitmap) {
        val dir = instrumentation.targetContext.getExternalFilesDir(null)
        val out = File(dir, "$name.png")
        FileOutputStream(out).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        check(out.exists() && out.length() > 0) { "pixel capture failed for $name" }
        println("SHOT-SAVED ${out.absolutePath} bytes=${out.length()}")
    }

    private fun shot(name: String): Bitmap {
        compose.mainClock.advanceTimeBy(1200)
        compose.waitForIdle()
        val committed = CountDownLatch(1)
        compose.runOnUiThread {
            val view = compose.activity.window.decorView
            view.viewTreeObserver.registerFrameCommitCallback(Runnable { committed.countDown() })
            view.postInvalidateOnAnimation()
        }
        check(committed.await(10, TimeUnit.SECONDS)) { "no committed frame before capture $name" }
        val captured = instrumentation.uiAutomation.takeScreenshot()
        checkNotNull(captured) { "OS framebuffer capture returned nothing for $name" }
        save(name, captured)
        return captured
    }

    /** Four covers that fight white type: bright, busy, and carrying their own text. */
    private fun busyCovers(): List<String> {
        val context = instrumentation.targetContext
        return (0 until 4).map { index ->
            val file = File(context.cacheDir, "device-scrim-cover-$index.png")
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
            Uri.fromFile(file).toString()
        }
    }

    private fun picks(covers: List<String>) = listOf(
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
    )

    /** Horizontal detail in a band: the sum of neighbouring-pixel differences. */
    private fun edgeEnergy(frame: Bitmap, from: Float, to: Float, top: Int, height: Int): Double {
        var sum = 0.0
        var count = 0
        for (y in (top + height * from).toInt() until (top + height * to).toInt() step 2) {
            if (y !in 0 until frame.height) continue
            var previous = luminance(frame.getPixel(frame.width / 8, y))
            for (x in (frame.width / 8 + 2) until (frame.width / 2) step 2) {
                val current = luminance(frame.getPixel(x, y))
                sum += kotlin.math.abs(current - previous)
                count++
                previous = current
            }
        }
        return if (count == 0) 0.0 else sum / count
    }

    private fun luminance(color: Int): Double =
        (0.2126 * android.graphics.Color.red(color) +
            0.7152 * android.graphics.Color.green(color) +
            0.0722 * android.graphics.Color.blue(color)) / 255.0

    /**
     * The card as it was before the scrim existed: same card, same cover, same
     * caption, with the material switched off. The "before" frame of the
     * comparison the owner asked for.
     */
    @Test fun captionScrimBefore() {
        instrumentation.uiAutomation.executeShellCommand("cmd uimode night no").close()
        val covers = busyCovers()
        val picks = picks(covers)
        compose.activity.runOnUiThread {
            compose.activity.setContent {
                CompositionLocalProvider(
                    LocalCaptionScrimBlur provides false,
                    LocalCaptionScrimEnabled provides false,
                ) {
                    BitChordTheme(darkTheme = false) {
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
        }
        compose.waitUntil(20_000) {
            compose.onAllNodesWithText("Daily").fetchSemanticsNodes().isNotEmpty() &&
                compose.onAllNodesWithTag("top-pick-card", useUnmergedTree = true)
                    .fetchSemanticsNodes().size >= 2
        }
        Thread.sleep(1500)
        compose.waitForIdle()
        shot("caption_scrim_device_before")
    }

    @Test fun captionScrimBlurOnDevice() {
        instrumentation.uiAutomation.executeShellCommand("cmd uimode night no").close()
        val covers = busyCovers()
        val picks = picks(covers)
        val frames = mutableMapOf<Boolean, Bitmap>()
        for (blur in listOf(false, true)) {
            compose.activity.runOnUiThread {
                compose.activity.setContent {
                    CompositionLocalProvider(LocalCaptionScrimBlur provides blur) {
                        BitChordTheme(darkTheme = false) {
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
            }
            compose.waitUntil(20_000) {
                compose.onAllNodesWithText("Daily").fetchSemanticsNodes().isNotEmpty() &&
                    compose.onAllNodesWithTag("top-pick-card", useUnmergedTree = true)
                        .fetchSemanticsNodes().size >= 2
            }
            // Covers load from disk, but the card's own fade and the scrim's
            // layer both need a few real frames before they settle.
            Thread.sleep(1500)
            compose.waitForIdle()
            frames[blur] = shot("caption_scrim_device_${if (blur) "blur" else "sharp"}")
        }
        val sharp = checkNotNull(frames[false])
        val blurred = checkNotNull(frames[true])
        val card = compose.onAllNodesWithTag("top-pick-card", useUnmergedTree = true)[0]
            .fetchSemanticsNode().boundsInRoot
        val density = instrumentation.targetContext.resources.displayMetrics.density
        val top = (card.top * density).toInt()
        val height = (card.height * density).toInt()
        val sharpDetail = edgeEnergy(sharp, 0.74f, 0.97f, top, height)
        val blurredDetail = edgeEnergy(blurred, 0.74f, 0.97f, top, height)
        println("CAPTION-SCRIM-DEVICE card=${(card.width * density).toInt()}x$height sharp=$sharpDetail blurred=$blurredDetail")
        assertTrue(
            "the caption's band must carry less detail with the blur on: sharp=$sharpDetail blurred=$blurredDetail",
            blurredDetail < sharpDetail * 0.75,
        )
        sharp.recycle()
        blurred.recycle()
    }
}
