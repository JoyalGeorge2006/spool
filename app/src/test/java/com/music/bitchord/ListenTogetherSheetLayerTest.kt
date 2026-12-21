package com.music.bitchord

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.ui.screens.ListenTogetherScreen
import com.music.bitchord.ui.theme.BitChordTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The party buttons have to change the screen, not only the semantics tree.
 *
 * The page and its sheets are siblings. A sheet composed before the page is
 * drawn under it, and the page's own background is opaque, so the tap lands,
 * the state flips, the a11y tree swaps - and the screen does not move. The
 * semantics assertions in PartySheetsRuntimeTest cannot see that, because the
 * sheet really is in the tree. These two tests read pixels instead: a real
 * touch at the button's own bounds (a covering surface would swallow a touch,
 * where performClick's semantics action would not), then the frame before
 * against the frame after.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = RobolectricDeviceQualifiers.Pixel7)
class ListenTogetherSheetLayerTest {

    @get:Rule val compose = createComposeRule()

    private fun str(id: Int): String =
        ApplicationProvider.getApplicationContext<Context>().getString(id)

    private fun frame(): Bitmap = compose.onRoot().captureToImage().asAndroidBitmap()

    /** Pixels that differ between two frames of the same screen size. */
    private fun changedPixels(before: Bitmap, after: Bitmap): Int {
        if (before.width != after.width || before.height != after.height) return Int.MAX_VALUE
        var changed = 0
        var y = 0
        while (y < before.height) {
            var x = 0
            while (x < before.width) {
                if (before.getPixel(x, y) != after.getPixel(x, y)) changed++
                x += 2
            }
            y += 2
        }
        return changed
    }

    private fun mount(blur: Boolean) {
        // Blur on and off are both here: the page's hazeSource zIndex only
        // orders Haze's own sampling, never Compose's drawing, so the sheet is
        // under the page in either state.
        AppSettings.setBlurEffects(blur)
        compose.setContent {
            BitChordTheme(darkTheme = true) {
                Box(Modifier.fillMaxSize()) {
                    ListenTogetherScreen(
                        signedIn = true,
                        onSignIn = {},
                        contentPadding = PaddingValues(0.dp),
                        onEditServer = {},
                    )
                }
            }
        }
        compose.waitForIdle()
    }

    private fun tapAndCompare(buttonLabel: String, sheetMarker: String, shot: String, blur: Boolean) {
        val originalBlur = AppSettings.blurEffects.value
        try {
            mount(blur)
            val button = compose.onNodeWithText(buttonLabel)
            button.performScrollTo()
            compose.waitForIdle()
            val before = frame()

            button.performTouchInput { click(center) }
            compose.waitForIdle()
            compose.mainClock.advanceTimeBy(600L)
            compose.waitForIdle()

            // The sheet is in the tree either way - that is the point.
            compose.onNodeWithText(sheetMarker).assertExists()
            val after = frame()
            compose.onRoot().captureRoboImage(
                "build/outputs/roborazzi/$shot.png",
                roborazziOptions = com.github.takahirom.roborazzi.RoborazziOptions(
                    taskType = com.github.takahirom.roborazzi.RoborazziTaskType.Record,
                ),
            )
            val changed = changedPixels(before, after)
            assertTrue(
                "$buttonLabel tapped at its real bounds and the frame did not change " +
                    "($changed px): the sheet is composed under the page",
                changed > 1000,
            )
        } finally {
            AppSettings.setBlurEffects(originalBlur)
        }
    }

    @Test
    fun createParty_tapChangesTheScreen_blurOff() = tapAndCompare(
        buttonLabel = str(R.string.listen_together_create_action),
        sheetMarker = str(R.string.listen_together_create_sheet_subtitle),
        shot = "lt_create_sheet_blur_off",
        blur = false,
    )

    @Test
    fun createParty_tapChangesTheScreen_blurOn() = tapAndCompare(
        buttonLabel = str(R.string.listen_together_create_action),
        sheetMarker = str(R.string.listen_together_create_sheet_subtitle),
        shot = "lt_create_sheet_blur_on",
        blur = true,
    )

    @Test
    fun joinParty_tapChangesTheScreen_blurOff() = tapAndCompare(
        buttonLabel = str(R.string.listen_together_join_action),
        sheetMarker = str(R.string.listen_together_code_hint),
        shot = "lt_join_sheet_blur_off",
        blur = false,
    )

    @Test
    fun joinParty_tapChangesTheScreen_blurOn() = tapAndCompare(
        buttonLabel = str(R.string.listen_together_join_action),
        sheetMarker = str(R.string.listen_together_code_hint),
        shot = "lt_join_sheet_blur_on",
        blur = true,
    )
}
