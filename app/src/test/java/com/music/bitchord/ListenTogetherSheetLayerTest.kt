package com.music.bitchord

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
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
import com.music.bitchord.ui.screens.ListenTogetherScreen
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
 * The party buttons have to change the screen, not only the semantics tree.
 *
 * The page and its sheets are siblings, and the page is a fillMaxSize Column
 * with an opaque background. A sheet composed before the page is painted under
 * it: the touch lands, the state flips, the a11y tree swaps, and the screen
 * does not move. The semantics assertions in PartySheetsRuntimeTest cannot see
 * that, because the sheet really is in the tree. These tests read pixels
 * instead: a real touch at the button's own bounds (a covering surface would
 * swallow a touch, where performClick's semantics action would not), then the
 * frame before the touch against the frame after it.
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
            val before = frame("${shot}_before")

            button.performTouchInput { click(center) }
            compose.waitForIdle()
            compose.mainClock.advanceTimeBy(600L)
            compose.waitForIdle()

            // The sheet is in the tree either way - that is the point.
            compose.onNodeWithText(sheetMarker).assertExists()
            val after = frame("${shot}_after")
            assertTrue(
                "$buttonLabel tapped at its real bounds and the frame did not change: " +
                    "the sheet is composed under the page",
                !before.contentEquals(after),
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
        buttonLabel = str(R.string.listen_together_join_existing),
        sheetMarker = str(R.string.listen_together_code_hint),
        shot = "lt_join_sheet_blur_off",
        blur = false,
    )

    @Test
    fun joinParty_tapChangesTheScreen_blurOn() = tapAndCompare(
        buttonLabel = str(R.string.listen_together_join_existing),
        sheetMarker = str(R.string.listen_together_code_hint),
        shot = "lt_join_sheet_blur_on",
        blur = true,
    )
}
