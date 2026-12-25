@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")
package com.music.bitchord

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import com.music.bitchord.ui.screens.MoodRegionCard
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
 * The country and languages card on Explore, on both pages.
 *
 * It was drawn as a dark card with white type and stayed that way on a light
 * page: the one surface on the page that ignored the page it sat on. This draws
 * it on a light page and on a dark one, keeps both frames, and reads the card's
 * own fill out of each so the check fails if anyone hardcodes a colour here
 * again. It is a real render, not a reading of the code: the pixel it samples is
 * the card's background as the phone draws it.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = RobolectricDeviceQualifiers.Pixel7)
class MoodRegionThemeRenderTest {
    @get:Rule val compose = createComposeRule()

    private var density = 1f

    private fun render(dark: Boolean): File {
        V6ScreenshotTest().installUiHost()
        compose.setContent {
            val device = LocalDensity.current
            density = device.density
            CompositionLocalProvider(LocalDensity provides device) {
                BitChordTheme(darkTheme = dark) {
                    Box(
                        Modifier.fillMaxSize()
                            .background(MaterialTheme.colorScheme.background)
                            .testTag("region-frame"),
                    ) {
                        Column(Modifier.padding(16.dp)) {
                            MoodRegionCard("India · Malayalam, Tamil") {}
                        }
                    }
                }
            }
        }
        repeat(6) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper(64L, java.util.concurrent.TimeUnit.MILLISECONDS)
            compose.waitForIdle()
        }
        val out = File("build/outputs/roborazzi/mood_region_${if (dark) "dark" else "light"}.png")
        out.parentFile?.mkdirs()
        compose.onNodeWithTag("region-frame").captureRoboImage(
            out.absolutePath,
            RoborazziOptions(taskType = RoborazziTaskType.Record),
        )
        return out
    }

    /** Mean luminance of the card's own fill, three dp below its top edge. */
    private fun cardFill(file: File): Double {
        val img = android.graphics.BitmapFactory.decodeFile(file.absolutePath)
            ?: error("could not read the frame back: ${file.absolutePath}")
        val y = ((16 + 3) * density).toInt()
        var sum = 0.0
        var n = 0
        for (x in (img.width / 4) until (img.width * 3 / 4)) {
            val rgb = img.getPixel(x, y)
            val r = (rgb shr 16) and 0xFF
            val g = (rgb shr 8) and 0xFF
            val b = rgb and 0xFF
            sum += (0.2126 * r + 0.7152 * g + 0.0722 * b) / 255.0
            n++
        }
        return sum / n
    }

    // One theme per test: a Compose test rule takes a single setContent, so
    // drawing both pages in one test fails before either frame exists.

    @Test
    fun onALightPageTheCardIsALightSurface() {
        val fill = cardFill(render(dark = false))
        println("region card fill, light page: $fill")
        assertTrue("on a light page the card must be a light surface, was $fill", fill > 0.85)
    }

    @Test
    fun onADarkPageTheCardIsADarkSurface() {
        val fill = cardFill(render(dark = true))
        println("region card fill, dark page: $fill")
        assertTrue("on a dark page the card must be a dark surface, was $fill", fill < 0.25)
    }
}
