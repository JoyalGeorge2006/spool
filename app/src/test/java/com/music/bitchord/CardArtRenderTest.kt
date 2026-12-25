@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")
package com.music.bitchord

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
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import com.music.bitchord.data.model.TopPick
import com.music.bitchord.data.model.TopPickKind
import com.music.bitchord.data.model.TopPickMood
import com.music.bitchord.ui.screens.TopPicksShelf
import com.music.bitchord.ui.theme.BitChordTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * The Home row with its generated art: ten palettes, one per card.
 *
 * Three frames, because the three things that can go wrong are different: the
 * row as a phone actually shows it, the whole row wide enough to see the
 * palettes side by side and judge whether they read as one family, and the row
 * at twice the text size, where the caption has to stay on the card and the art
 * behind it has to keep the type readable.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = RobolectricDeviceQualifiers.Pixel7)
class CardArtRenderTest {
    @get:Rule val compose = createComposeRule()

    /** The row in the order it leads with, one card per palette. */
    private fun picks() = listOf(
        TopPick(TopPickKind.DISCOVERY_STATION),
        TopPick(TopPickKind.PERSONAL_STATION),
        TopPick(TopPickKind.DAILY),
        TopPick(TopPickKind.RANDOM_DAILY),
        TopPick(TopPickKind.FRESH),
        TopPick(TopPickKind.REPLAY_DAILY),
        TopPick(TopPickKind.MOOD, mood = TopPickMood.FOCUS),
        TopPick(TopPickKind.MOOD, mood = TopPickMood.CHILL),
        TopPick(TopPickKind.MOOD, mood = TopPickMood.PARTY),
        TopPick(TopPickKind.MOOD, mood = null),
    )

    private fun render(name: String, widthDp: Int, heightDp: Int, fontScale: Float) {
        V6ScreenshotTest().installUiHost()
        compose.setContent {
            // The device's own density, so the frame is the width a phone really
                // has: forcing 1f made a 718-pixel screen 718dp wide and put four
                // cards where a phone shows one and a half.
                val device = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(device.density, fontScale)) {
                BitChordTheme(darkTheme = true) {
                    Box(
                        Modifier.width(widthDp.dp).height(heightDp.dp)
                            .background(MaterialTheme.colorScheme.background)
                            .testTag("art-frame"),
                    ) {
                        TopPicksShelf(picks(), "Joyal", { _, _ -> }, null)
                    }
                }
            }
        }
        repeat(12) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper(64L, java.util.concurrent.TimeUnit.MILLISECONDS)
            compose.mainClock.advanceTimeBy(64L)
            compose.waitForIdle()
        }
        val out = File("build/outputs/roborazzi/$name.png")
        out.parentFile?.mkdirs()
        compose.onNodeWithTag("art-frame").captureRoboImage(
            out.absolutePath,
            RoborazziOptions(taskType = RoborazziTaskType.Record),
        )
    }

    @Test
    fun theRowOnAPhone() = render("card_art_phone", widthDp = 412, heightDp = 470, fontScale = 1f)

    @Test
    fun theWholeRowSideBySide() = render("card_art_wide", widthDp = 1240, heightDp = 470, fontScale = 1f)

    @Test
    fun theRowAtTwiceTheTextSize() = render("card_art_phone_2x", widthDp = 412, heightDp = 700, fontScale = 2f)
}
