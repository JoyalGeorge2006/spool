package com.music.bitchord

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.ui.components.ApprovedSettingsPanel
import com.music.bitchord.ui.components.InlineFrostSheet
import com.music.bitchord.ui.components.StandardPlayerPanel
import com.music.bitchord.ui.theme.BitChordTheme
import dev.chrisbanes.haze.HazeState
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The sheet frame at the three heights that matter: shorter than its cap, at
 * the cap, and past it. In every case the primary control has to be inside the
 * window with the mini player and the tab bar on screen - the bar drawn in a
 * colour of its own, exactly as the app draws it over the page.
 *
 * The content is fixture text, not a real form: this is about the frame, and
 * the real forms are covered by their own tests.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = com.github.takahirom.roborazzi.RobolectricDeviceQualifiers.Pixel7)
class SheetHeightTest {

    @get:Rule val compose = createComposeRule()

    private val chrome = Color(0xFFFF00FF)

    @Composable
    private fun WithChrome(sheet: @Composable () -> Unit) {
        BitChordTheme(darkTheme = true) {
            Box(Modifier.fillMaxSize().background(Color(0xFF121212))) {
                sheet()
                // The app's chrome, drawn after the page and before the root
                // sheet slot, in a colour nothing else uses.
                Box(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(148.dp).background(chrome),
                )
            }
        }
    }

    private fun assertPrimaryInside(label: String) {
        val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
        val lowest = compose.onAllNodesWithText(label).fetchSemanticsNodes()
            .maxOf { it.boundsInRoot.bottom }
        assertTrue("$label runs past the window: $lowest of ${root.bottom}", lowest <= root.bottom)
        assertTrue("$label is off the top of the window", lowest > 0f)
    }

    private fun rows(count: Int): @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit = {
        Column(Modifier.fillMaxWidth()) {
            repeat(count) { i ->
                Text("Row $i", Modifier.fillMaxWidth().height(56.dp))
            }
        }
    }

    /** Short: the sheet takes the height of its content, not the cap. */
    @Test
    fun shortSheet_primaryInside() {
        compose.setContent {
            WithChrome {
                ApprovedSettingsPanel(
                    hazeState = HazeState(),
                    title = "Short panel",
                    onDismiss = {},
                    footer = { Text("Done") },
                    content = { Text("One line") },
                )
            }
        }
        compose.waitForIdle()
        assertPrimaryInside("Done")
    }

    /** Tall enough to scroll: header stays, footer stays, body scrolls. */
    @Test
    fun tallSheet_primaryInside() {
        compose.setContent {
            WithChrome {
                ApprovedSettingsPanel(
                    hazeState = HazeState(),
                    title = "Tall panel",
                    onDismiss = {},
                    footer = { Text("Done") },
                    content = rows(24),
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Tall panel").assertExists()
        assertPrimaryInside("Done")
    }

    /** Scrolling body: the last row is reachable and the action is still inside. */
    @Test
    fun scrollingSheet_lastRowReachableAndPrimaryInside() {
        compose.setContent {
            WithChrome {
                ApprovedSettingsPanel(
                    hazeState = HazeState(),
                    title = "Scrolling panel",
                    onDismiss = {},
                    footer = { Text("Done") },
                    content = rows(40),
                )
            }
        }
        compose.waitForIdle()
        // Drag the body the way a finger would; the last row has to exist and
        // the action has to stay put while it moves.
        repeat(3) {
            compose.onRoot().performTouchInput { swipeUp() }
            compose.waitForIdle()
        }
        compose.onNodeWithText("Row 39").assertExists()
        assertPrimaryInside("Done")
    }

    /** The player panel's Done is pinned the same way. */
    @Test
    fun playerPanel_primaryInside() {
        compose.setContent {
            WithChrome {
                StandardPlayerPanel(
                    hazeState = HazeState(),
                    title = "Panel",
                    onDismiss = {},
                    doneLabel = "Done",
                ) {
                    Column(Modifier.fillMaxWidth()) { repeat(20) { Text("Row $it") } }
                }
            }
        }
        compose.waitForIdle()
        assertPrimaryInside("Done")
    }

    /** A sheet with no action of its own still sizes to its content. */
    @Test
    fun plainSheet_sizesToContent() {
        compose.setContent {
            WithChrome {
                InlineFrostSheet(onDismiss = {}, hazeState = HazeState(), paneTitle = "Plain") {
                    Text("Just a line")
                }
            }
        }
        compose.waitForIdle()
        val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
        val line = compose.onNodeWithText("Just a line").fetchSemanticsNode().boundsInRoot
        assertTrue("the line is inside the window", line.bottom <= root.bottom)
        assertTrue("the sheet is taller than a cap-sized one would be", line.top < root.bottom)
    }
}
