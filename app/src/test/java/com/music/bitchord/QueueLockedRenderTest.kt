@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")
package com.music.bitchord

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.LastPlayerScreen
import com.music.bitchord.data.settings.PlayerTheme
import com.music.bitchord.ui.player.PartyUi
import com.music.bitchord.ui.player.PlayerHost
import com.music.bitchord.ui.player.PlayerPlatform
import com.music.bitchord.ui.theme.BitChordTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The locked queue as a listener sees it, rendered from the real player.
 *
 * B3 replaced the dimmed cross with a padlock and added "Locked by the host"
 * above the list. A test can say the content descriptions changed; only a
 * picture says whether the row now reads as a reason instead of a control that
 * is merely unavailable, which is the whole point of the change.
 *
 * Not a hand-built box. The queue bleeds past the player's gutter on the
 * understanding that the player page gave it that inset, so anything short of
 * the real page lays it out wrong - the first two attempts at this render came
 * out clipped for exactly that reason. This mounts the real NowPlayingScreen on
 * the queue page with the same stub host the other player screenshots use, and
 * the only difference between the two images is whether that host holds the
 * queue.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = RobolectricDeviceQualifiers.Pixel7)
class QueueLockedRenderTest {
    @get:Rule val compose = createComposeRule()

    private fun shot(locked: Boolean, name: String) {
        val fixture = V6ScreenshotTest().also { it.installUiHost() }
        val restore = fixture.installVideoStubHost()
        val installed: PlayerHost = PlayerPlatform.host
        PlayerPlatform.install(object : PlayerHost by installed {
            override val party: StateFlow<PartyUi> =
                MutableStateFlow(PartyUi(inParty = locked, controlsLocked = locked))
        })
        val oldTheme = AppSettings.playerTheme.value
        val oldPane = AppSettings.lastPlayerScreen.value
        AppSettings.playerTheme.value = PlayerTheme.FLAT
        AppSettings.lastPlayerScreen.value = LastPlayerScreen.QUEUE
        try {
            compose.setContent {
                BitChordTheme(darkTheme = true) {
                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                        fixture.PlayerShot()
                    }
                }
            }
            compose.waitForIdle()
            if (compose.onAllNodesWithText("Queue").fetchSemanticsNodes().isNotEmpty()) {
                compose.onNodeWithText("Queue").performClick()
                compose.mainClock.advanceTimeBy(800L)
                compose.waitForIdle()
            }
            compose.onRoot().captureRoboImage(
                "build/outputs/roborazzi/$name.png",
                RoborazziOptions(taskType = RoborazziTaskType.Record),
            )
        } finally {
            AppSettings.playerTheme.value = oldTheme
            AppSettings.lastPlayerScreen.value = oldPane
            PlayerPlatform.install(restore)
        }
    }

    @Test
    fun rendersTheLockedQueue() = shot(locked = true, name = "queue_locked")

    @Test
    fun rendersTheUnlockedQueue() = shot(locked = false, name = "queue_unlocked")
}
