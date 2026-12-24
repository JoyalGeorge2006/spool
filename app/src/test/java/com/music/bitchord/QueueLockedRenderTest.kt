@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")
package com.music.bitchord

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import com.music.bitchord.data.model.QueueTier
import com.music.bitchord.data.model.Song
import com.music.bitchord.ui.player.InlineQueue
import com.music.bitchord.ui.player.LocalPlayerFlat
import com.music.bitchord.ui.player.LocalPlayerPageGestures
import com.music.bitchord.ui.theme.BitChordTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The real queue, rendered, for the eye rather than for an assertion.
 *
 * B3 replaced the dimmed cross with a padlock and added "Locked by the host"
 * above the list. A test can say the content descriptions changed; only a
 * picture says whether the row now reads as a reason instead of a control that
 * is merely unavailable, which is the whole point of the change.
 *
 * Both states are captured side by side so the comparison is the two rows and
 * nothing else: same queue, same sizes, locked and unlocked.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = RobolectricDeviceQualifiers.Pixel7)
class QueueLockedRenderTest {
    @get:Rule val compose = createComposeRule()

    private fun queue() = List(6) { i ->
        Song(
            videoId = "id$i",
            title = if (i == 0) "Paniyon Sa" else "Queue song $i",
            artist = "Atif Aslam",
            thumbnailUrl = null,
            queueEntryId = "entry$i",
            queueTier = QueueTier.CONTEXT,
        )
    }

    private fun render(locked: Boolean, name: String) {
        val fixture = V6ScreenshotTest()
        fixture.installUiHost()
        fixture.installVideoStubHost()
        compose.setContent {
            BitChordTheme(darkTheme = true) {
                CompositionLocalProvider(LocalPlayerFlat provides true, LocalPlayerPageGestures provides true) {
                    // The player page's own gutter. InlineQueue bleeds 30dp
                    // outward on each side on the understanding that its parent
                    // already gave it that inset; without the inset the bleed
                    // pushes the heading and the covers off the left edge, which
                    // is exactly how the first two attempts came out.
                    Box(
                        Modifier.fillMaxSize()
                            .padding(horizontal = 30.dp)
                            .background(MaterialTheme.colorScheme.background)
                            .testTag("queue-render"),
                    ) {
                        InlineQueue(
                            queue = queue(),
                            currentIndex = 0,
                            autoplayEnabled = false,
                            controlsLocked = locked,
                            onJumpTo = {},
                            onRemove = {},
                            onMove = { _, _ -> },
                            onClear = {},
                            tabbed = true,
                            sideGutter = 16.dp,
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
        // The whole device, not a box: a 390dp box inside a 411dp screen laid
        // the queue out wider than the picture and clipped its left edge, which
        // made the first render unreadable for exactly the person it was for.
        compose.onRoot().captureRoboImage(
            "build/outputs/roborazzi/$name.png",
            RoborazziOptions(taskType = RoborazziTaskType.Record),
        )
    }

    @Test
    fun rendersTheLockedQueue() = render(locked = true, name = "queue_locked")

    @Test
    fun rendersTheUnlockedQueue() = render(locked = false, name = "queue_unlocked")
}
