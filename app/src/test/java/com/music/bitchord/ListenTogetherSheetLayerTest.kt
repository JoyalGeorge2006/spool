package com.music.bitchord

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.ui.components.LocalRootSheetHost
import com.music.bitchord.ui.screens.ListenTogetherScreen
import com.music.bitchord.ui.theme.BitChordTheme
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The party buttons have to change the screen, and the sheet they open has to
 * be over the app's chrome.
 *
 * Two things this reads that the semantics tree cannot:
 *  - the touch is a real one at the button's own bounds, so a surface drawn over
 *    it swallows the tap where a semantics click would not;
 *  - the frame is compared with the one before the touch, and the mini player
 *    and bottom bar below are painted in a colour of their own, so their pixels
 *    say whether the sheet drew over them or under them.
 *
 * The screen is mounted the way the app mounts it: a page, the chrome after it,
 * and the root sheet host last - see [LocalRootSheetHost].
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = RobolectricDeviceQualifiers.Pixel7)
class ListenTogetherSheetLayerTest {

    @get:Rule val compose = createComposeRule()

    private fun str(id: Int): String =
        ApplicationProvider.getApplicationContext<Context>().getString(id)

    private fun frame(name: String): ByteArray {
        val path = "build/outputs/roborazzi/$name.png"
        compose.onRoot().captureRoboImage(
            path,
            roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record),
        )
        return File(path).readBytes()
    }

    private fun pixels(name: String): Bitmap {
        val path = "build/outputs/roborazzi/$name.png"
        return BitmapFactory.decodeFile(path)
    }

    private fun mount(blur: Boolean) {
        AppSettings.setBlurEffects(blur)
        compose.setContent {
            BitChordTheme(darkTheme = true) {
                val rootSheetHost = remember { mutableStateOf<(@Composable () -> Unit)?>(null) }
                CompositionLocalProvider(LocalRootSheetHost provides rootSheetHost) {
                    Box(Modifier.fillMaxSize()) {
                        ListenTogetherScreen(
                            signedIn = true,
                            onSignIn = {},
                            contentPadding = PaddingValues(0.dp),
                            onEditServer = {},
                        )
                        // The app's chrome, drawn after the page as the root
                        // draws it, in a colour nothing else here uses.
                        Box(
                            Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .height(CHROME_HEIGHT)
                                .background(CHROME_COLOR),
                        )
                        rootSheetHost.value?.invoke()
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun tapAndCompare(
        buttonLabel: String,
        sheetButtonLabel: String,
        sheetMarker: String,
        shot: String,
        blur: Boolean,
    ) {
        val originalBlur = AppSettings.blurEffects.value
        try {
            mount(blur)
            val button = compose.onNodeWithText(buttonLabel)
            button.performScrollTo()
            compose.waitForIdle()
            val before = frame("${shot}_before")
            val chromeBefore = countChrome(pixels("${shot}_before"))
            assertTrue("the chrome has to be on screen before the tap", chromeBefore > 0)

            button.performTouchInput { click(center) }
            compose.waitForIdle()
            compose.mainClock.advanceTimeBy(600L)
            compose.waitForIdle()

            // The sheet is in the tree either way - that is the point.
            compose.onNodeWithText(sheetMarker).assertExists()
            val after = frame("${shot}_after")
            assertTrue(
                "$buttonLabel tapped at its real bounds and the frame did not change",
                !before.contentEquals(after),
            )

            // The chrome is behind the sheet and its scrim now, so none of its
            // own colour is left at full strength: the sheet drew over it.
            val chromeAfter = countChrome(pixels("${shot}_after"))
            assertEquals(
                "the mini player and the bottom bar are still drawn over the sheet " +
                    "($chromeAfter chrome pixels left at full strength)",
                0,
                chromeAfter,
            )

            // And the sheet's own last control is inside the window, clear of
            // the bottom edge rather than behind it.
            // The label appears three times once the sheet is up - the page's
            // own button, the sheet's merged container, and the sheet's button -
            // so the check is on the lowest of them: nothing carrying that
            // label may end below the window's own bottom edge.
            val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
            val lowest = compose.onAllNodesWithText(sheetButtonLabel)
                .fetchSemanticsNodes()
                .maxOf { it.boundsInRoot.bottom }
            assertTrue(
                "the sheet's $sheetButtonLabel runs past the window: $lowest of ${root.bottom}",
                lowest <= root.bottom,
            )
        } finally {
            AppSettings.setBlurEffects(originalBlur)
        }
    }

    /** Pixels of the chrome's own colour at full strength, give or take a colour space. */
    private fun countChrome(bitmap: Bitmap): Int {
        val red = CHROME_ARGB shr 16 and 0xFF
        val green = CHROME_ARGB shr 8 and 0xFF
        val blue = CHROME_ARGB and 0xFF
        fun near(pixel: Int): Boolean =
            kotlin.math.abs((pixel shr 16 and 0xFF) - red) <= 6 &&
                kotlin.math.abs((pixel shr 8 and 0xFF) - green) <= 6 &&
                kotlin.math.abs((pixel and 0xFF) - blue) <= 6
        var count = 0
        var y = 0
        while (y < bitmap.height) {
            var x = 0
            while (x < bitmap.width) {
                if (near(bitmap.getPixel(x, y))) count++
                x += 2
            }
            y += 2
        }
        return count
    }

    @Test
    fun createParty_tapChangesTheScreen_blurOff() = tapAndCompare(
        buttonLabel = str(R.string.listen_together_create_action),
        sheetButtonLabel = str(R.string.listen_together_create_action),
        sheetMarker = str(R.string.listen_together_create_sheet_subtitle),
        shot = "lt_create_sheet_blur_off",
        blur = false,
    )

    @Test
    fun createParty_tapChangesTheScreen_blurOn() = tapAndCompare(
        buttonLabel = str(R.string.listen_together_create_action),
        sheetButtonLabel = str(R.string.listen_together_create_action),
        sheetMarker = str(R.string.listen_together_create_sheet_subtitle),
        shot = "lt_create_sheet_blur_on",
        blur = true,
    )

    @Test
    fun joinParty_tapChangesTheScreen_blurOff() = tapAndCompare(
        buttonLabel = str(R.string.listen_together_join_existing),
        sheetButtonLabel = str(R.string.listen_together_join_action),
        sheetMarker = str(R.string.listen_together_code_hint),
        shot = "lt_join_sheet_blur_off",
        blur = false,
    )

    @Test
    fun joinParty_tapChangesTheScreen_blurOn() = tapAndCompare(
        buttonLabel = str(R.string.listen_together_join_existing),
        sheetButtonLabel = str(R.string.listen_together_join_action),
        sheetMarker = str(R.string.listen_together_code_hint),
        shot = "lt_join_sheet_blur_on",
        blur = true,
    )

    private companion object {
        val CHROME_HEIGHT = 148.dp
        val CHROME_COLOR = Color(0xFFFF00FF)
        val CHROME_ARGB = 0xFFFF00FF.toInt()
    }
}
