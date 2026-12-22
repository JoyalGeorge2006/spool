@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")
package com.music.bitchord

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.net.Uri
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.TopPick
import com.music.bitchord.data.model.TopPickKind
import com.music.bitchord.data.model.TopPickMood
import com.music.bitchord.data.model.WatchTarget
import com.music.bitchord.ui.components.BottomTab
import com.music.bitchord.ui.components.FloatingBottomBar
import com.music.bitchord.ui.components.LocalCaptionScrimBlur
import com.music.bitchord.ui.icons.BitChordIcons
import com.music.bitchord.ui.screens.TopPicksShelf
import com.music.bitchord.ui.theme.BitChordTheme
import dev.chrisbanes.haze.HazeState
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4

/**
 * The caption scrim as a picture, on a real frame, for someone to choose from.
 *
 * Same cards, same size, same device: the only things that change between the
 * four captures are the theme and whether the artwork is blurred behind the
 * caption. That pair is the material's two real states, not two invented
 * settings — with Blur effects on the artwork is blurred and the gradient can
 * stay light; with it off, or on Android 11, the gradient is the whole scrim
 * and goes heavier. Showing them side by side is the point: the heavier one is
 * what a phone without blur gets.
 *
 * The frame is a mock: the real Top Picks row and the real navigation bar, on
 * the page colour, with the row's own heading. It is not the whole Home page —
 * an emulator has no signed-in account, so the feed behind it would be empty.
 */
@RunWith(JUnit4::class)
class CaptionScrimMockDeviceTest {

    @get:Rule val compose = createAndroidComposeRule<MainActivity>(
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

    private fun shot(name: String) {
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
        captured.recycle()
    }

    /** Covers that fight white type: bright, busy, and carrying their own text. */
    private fun busyCovers(count: Int): List<String> {
        val context = instrumentation.targetContext
        return (0 until count).map { index ->
            val file = File(context.cacheDir, "mock-scrim-cover-$index.png")
            val size = 800
            val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val paint = Paint().apply { isAntiAlias = true }
            canvas.drawColor(android.graphics.Color.rgb(245, 240, 230))
            paint.color = android.graphics.Color.rgb(20 + index * 35, 90, 200 - index * 25)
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

    private fun picks(covers: List<String>): List<TopPick> {
        val songs = listOf(Song("mock:0", "Fixture song", "Fixture artist", covers.first()))
        return listOf(
            // The card he circled: four covers behind the caption.
            TopPick(
                TopPickKind.DAILY,
                images = covers.take(4),
                watch = WatchTarget("queue:daily"),
                preparedSongs = songs,
                subtitle = "Picked for you",
            ),
            TopPick(
                TopPickKind.PERSONAL_STATION,
                images = covers.take(2),
                watch = WatchTarget("queue:station"),
                preparedSongs = songs,
            ),
            TopPick(
                TopPickKind.LATEST_RELEASE,
                images = listOf(covers[4]),
                watch = WatchTarget("queue:release"),
                preparedSongs = songs,
                subtitle = "New single",
            ),
            TopPick(
                TopPickKind.MOOD,
                mood = TopPickMood.FEEL_GOOD,
                watch = WatchTarget("queue:mood"),
                preparedSongs = songs,
            ),
            TopPick(
                TopPickKind.ARTIST_AND_SIMILAR,
                images = covers.takeLast(3),
                watch = WatchTarget("queue:artist"),
                preparedSongs = songs,
                artistName = "Fixture artist",
            ),
        )
    }

    @Test fun captionScrimMockups() {
        instrumentation.uiAutomation.executeShellCommand("cmd uimode night no").close()
        val covers = busyCovers(6)
        val picks = picks(covers)
        for (dark in listOf(false, true)) {
            for (blur in listOf(true, false)) {
                compose.activity.runOnUiThread {
                    compose.activity.setContent {
                        CompositionLocalProvider(LocalCaptionScrimBlur provides blur) {
                            BitChordTheme(darkTheme = dark) {
                                Box(
                                    Modifier.fillMaxSize()
                                        .background(MaterialTheme.colorScheme.background),
                                ) {
                                    Column(Modifier.fillMaxSize()) {
                                        Text(
                                            text = "Top Picks for You",
                                            style = MaterialTheme.typography.headlineSmall.copy(
                                                fontWeight = FontWeight.Bold,
                                            ),
                                            color = MaterialTheme.colorScheme.onBackground,
                                            modifier = Modifier.padding(start = 16.dp, top = 28.dp, bottom = 12.dp),
                                        )
                                        TopPicksShelf(picks, null, { _, _ -> }, null)
                                    }
                                    val barHaze = remember { HazeState() }
                                    FloatingBottomBar(
                                        tabs = listOf(
                                            BottomTab("Listen", BitChordIcons.HomeOutline),
                                            BottomTab("Explore", BitChordIcons.Explore),
                                            BottomTab("Radio", BitChordIcons.TabRadio),
                                            BottomTab("Library", BitChordIcons.Library),
                                            BottomTab("Search", BitChordIcons.Search),
                                        ),
                                        selectedIndex = 0,
                                        onTabSelected = {},
                                        hazeState = barHaze,
                                        modifier = Modifier.align(Alignment.BottomCenter),
                                    )
                                }
                            }
                        }
                    }
                }
                compose.waitUntil(20_000) {
                    compose.onAllNodesWithText("Daily").fetchSemanticsNodes().isNotEmpty() &&
                        compose.onAllNodesWithTag("top-pick-card", useUnmergedTree = true)
                            .fetchSemanticsNodes().size >= 5
                }
                // Covers come off disk, and the scrim's own layer needs a few
                // real frames before it settles.
                Thread.sleep(1800)
                compose.waitForIdle()
                shot("caption_scrim_mock_${if (dark) "dark" else "light"}_${if (blur) "blur" else "gradient"}")
            }
        }
    }
}
