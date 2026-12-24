@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")
package com.music.bitchord

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import com.music.bitchord.ui.components.FrostedTopBar
import com.music.bitchord.ui.theme.BitChordTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.roundToInt

/**
 * The root header's wash (approved as A3).
 *
 * What it is for: a title, a search field or a chip scrolling up behind the row
 * used to run straight through the back circle and the capsule. The row now
 * paints the page's own colour behind itself, strongest at the top and gone by
 * its bottom edge, so whatever passes behind fades out instead of colliding.
 *
 * The content under the row is painted a magenta nothing else in the theme uses,
 * so "the wash is there" and "the wash has ended" are both readable as pixels
 * rather than as an opinion about the screenshot.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = RobolectricDeviceQualifiers.Pixel7)
class RootHeaderScrimTest {
    @get:Rule val compose = createComposeRule()

    private val magenta = Color.rgb(255, 0, 255)

    private fun capture(name: String): Bitmap {
        val out = File("build/outputs/roborazzi/$name.png")
        out.parentFile?.mkdirs()
        compose.onRoot().captureRoboImage(out.absolutePath, RoborazziOptions(taskType = RoborazziTaskType.Record))
        return BitmapFactory.decodeFile(out.absolutePath) ?: error("$name capture must decode")
    }

    private fun near(a: Int, b: Int, tolerance: Int = 6): Boolean =
        kotlin.math.abs(Color.red(a) - Color.red(b)) <= tolerance &&
            kotlin.math.abs(Color.green(a) - Color.green(b)) <= tolerance &&
            kotlin.math.abs(Color.blue(a) - Color.blue(b)) <= tolerance

    @Test
    fun theRowWashesOutWhatScrollsUnderIt() {
        var headerPx = 0
        var pageColor = 0
        compose.setContent {
            BitChordTheme(darkTheme = false) {
                pageColor = MaterialTheme.colorScheme.background.toArgb()
                Box(Modifier.width(360.dp).height(320.dp).background(ComposeColor(magenta))) {
                    FrostedTopBar(
                        title = "Listen",
                        rootTitle = "Listen",
                        onRootHeaderMeasured = { headerPx = it },
                        statusBarInsets = WindowInsets(top = 32.dp),
                        scrolled = { true },
                    )
                }
            }
        }
        compose.waitForIdle()
        assertTrue("the root header must report its height", headerPx > 0)

        val bmp = capture("root_header_scrim")
        val x = 4
        val top = bmp.getPixel(x, 4)
        val middle = bmp.getPixel(x, headerPx / 2)
        val below = bmp.getPixel(x, headerPx + 6)

        assertTrue(
            "the top of the row must be the page's own colour, was ${hex(top)} against page ${hex(pageColor)}",
            near(top, pageColor, tolerance = 10),
        )
        assertTrue(
            "what scrolls under the row must show below it, was ${hex(below)} against content ${hex(magenta)}",
            near(below, magenta, tolerance = 10),
        )
        assertTrue(
            "halfway down the row must be neither the page nor the content, was ${hex(middle)}",
            !near(middle, pageColor, tolerance = 10) && !near(middle, magenta, tolerance = 10),
        )
    }

    /** The wash is gone by the row's bottom edge, not merely thinner there. */
    @Test
    fun theWashEndsAtTheRowsBottomEdge() {
        var headerPx = 0
        var pageColor = 0
        compose.setContent {
            BitChordTheme(darkTheme = false) {
                pageColor = MaterialTheme.colorScheme.background.toArgb()
                Box(Modifier.width(360.dp).height(320.dp).background(ComposeColor(magenta))) {
                    FrostedTopBar(
                        title = "Listen",
                        rootTitle = "Listen",
                        onRootHeaderMeasured = { headerPx = it },
                        statusBarInsets = WindowInsets(top = 32.dp),
                        scrolled = { true },
                    )
                }
            }
        }
        compose.waitForIdle()
        val bmp = capture("root_header_scrim_edge")
        val atEdge = bmp.getPixel(4, headerPx - 1)
        assertTrue(
            "the row's last pixel must already be content, was ${hex(atEdge)} against ${hex(magenta)}",
            near(atEdge, magenta, tolerance = 12),
        )
    }

    private fun hex(c: Int) = "#%08X".format(c)

    private fun androidx.compose.ui.graphics.Color.toArgb(): Int =
        android.graphics.Color.argb(
            (alpha * 255).roundToInt(),
            (red * 255).roundToInt(),
            (green * 255).roundToInt(),
            (blue * 255).roundToInt(),
        )
}
