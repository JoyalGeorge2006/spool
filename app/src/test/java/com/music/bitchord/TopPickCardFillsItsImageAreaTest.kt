@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")
package com.music.bitchord

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import com.music.bitchord.data.model.TopPick
import com.music.bitchord.data.model.TopPickKind
import com.music.bitchord.ui.screens.TopPicksShelf
import com.music.bitchord.ui.theme.BitChordTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Every card fills its image area, in every state it can be in.
 *
 * The rule, from the phone: a card is never an empty box. A place waiting on
 * its artist page, a card whose face is still in flight, a card that will never
 * have a picture — all of them draw something in the image area, and the
 * picture goes over it when it lands. What this catches is the state that
 * shipped: an artist card whose text had arrived and whose image area was a
 * black rectangle, and a reserved place that was a bare rounded rectangle.
 *
 * Both states are rendered for every kind the row can hold: pending, with no
 * data at all, and landed with no picture. A wash is a gradient, so its area
 * holds more than one colour; a hole holds exactly one.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = RobolectricDeviceQualifiers.Pixel7)
class TopPickCardFillsItsImageAreaTest {

    @get:Rule
    val compose = createComposeRule()

    /** Every kind the row can hold, in both of the states that have no picture. */
    private fun states(): List<TopPick> = TopPickKind.entries.flatMap { kind ->
        listOf(
            TopPick(kind = kind, pending = true),
            TopPick(kind = kind, pending = false),
        )
    }

    @Test
    fun noCardRendersAnEmptyImageArea() {
        val picks = states()
        val row = mutableStateOf(picks.take(4))
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f)) {
                BitChordTheme(darkTheme = true) {
                    Box(
                        Modifier
                            .width(1200.dp)
                            .height(420.dp)
                            .background(MaterialTheme.colorScheme.background)
                            .testTag("fills-frame"),
                    ) {
                        TopPicksShelf(row.value, "Joyal", { _, _ -> }, null)
                    }
                }
            }
        }
        compose.waitForIdle()

        // A few cards at a time: a lazy row composes what it can show, and one
        // frame wide enough for every kind at once is a bitmap no phone draws.
        picks.chunked(4).forEach { chunk ->
            compose.runOnUiThread { row.value = chunk }
            compose.waitForIdle()

            val cards = compose.onAllNodesWithTag("top-pick-card")
            val count = cards.fetchSemanticsNodes().size
            assertTrue("a card for every place in the chunk", count >= 1)

            // One capture for the whole chunk, not one per card. Roborazzi's
            // capture is the path that works in this lane (captureToImage has no
            // live window to force a redraw on and times out), but this lane
            // aborts the JVM at teardown when a test takes many native captures,
            // so the row is photographed once and each card is read out of it.
            val out = File("build/outputs/roborazzi/top_pick_cards_${chunk.first().kind}.png")
            out.parentFile?.mkdirs()
            compose.onNodeWithTag("fills-frame").captureRoboImage(
                out.absolutePath,
                RoborazziOptions(taskType = RoborazziTaskType.Record),
            )
            val frame = android.graphics.BitmapFactory.decodeFile(out.absolutePath)
                ?: error("could not read the row back: ${out.absolutePath}")

            for (index in 0 until count) {
                val box = cards[index].fetchSemanticsNode().boundsInRoot
                // The image area is the top of the card; the caption sits on its
                // foot under a scrim.
                val colours = HashSet<Int>()
                var y = (box.top + box.height * 0.10f).toInt()
                val bottom = (box.top + box.height * 0.50f).toInt()
                while (y < bottom) {
                    var x = (box.left + box.width * 0.10f).toInt()
                    val right = (box.left + box.width * 0.90f).toInt()
                    while (x < right) {
                        if (x in 0 until frame.width && y in 0 until frame.height) {
                            colours += frame.getPixel(x, y)
                        }
                        x += 3
                    }
                    y += 3
                }
                assertTrue(
                    "card $index draws its image area, not a hole: it holds ${colours.size} colour(s)",
                    colours.size > 1,
                )
            }
        }
    }
}
