@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")
package com.music.bitchord

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import com.github.takahirom.roborazzi.captureRoboImage
import com.music.bitchord.data.model.KeyedMix
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.UiState
import com.music.bitchord.ui.screens.MixesScreen
import com.music.bitchord.ui.theme.BitChordTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The Radio page's mix grid, drawn twice: as it paints before any cover has
 * answered, and with the covers the queue behind it brings.
 *
 * The covers are the fake loader's flat colour, so the second render proves the
 * tile draws the cover it was given rather than its own wash.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-mdpi")
class RadioMixesScreenshotTest {

    @get:Rule
    val compose = createComposeRule()

    private fun mix(id: String, title: String) = KeyedMix(
        item = ShelfItem(
            title = title,
            subtitle = "Made for you",
            thumbnailUrl = "https://example.com/thumb/$id.jpg",
            videoId = null,
            browseId = "VLRDTMAK$id",
        ),
        englishTitle = title,
    )

    // Four named mixes, as his account returns them, the Replay Mix Spool adds
    // itself when the page brings none, and Deep Cuts drawn last by the page:
    // six tiles, two full rows of three.
    private val mixes = listOf(
        mix("super", "My Supermix"),
        mix("discover", "Discover Mix"),
        mix("newrelease", "New Release Mix"),
        mix("replay", "Replay Mix"),
        mix("liked", "Liked Music"),
    )

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun Page(covers: Map<String, List<String>>) {
        CompositionLocalProvider(LocalDensity provides Density(1f, 1f)) {
            BitChordTheme {
                androidx.compose.foundation.layout.Box(
                    Modifier.width(390.dp).height(760.dp).testTag("radio-grid-root"),
                ) {
                    MixesScreen(
                        title = "Radio",
                        state = UiState.Success(mixes),
                        signedIn = true,
                        listState = rememberLazyListState(),
                        onItemClick = {},
                        onRetry = {},
                        onSignIn = {},
                        refreshing = false,
                        onRefresh = {},
                        pullState = rememberPullToRefreshState(),
                        contentPadding = PaddingValues(0.dp),
                        onDeepCuts = {},
                        covers = covers,
                    )
                }
            }
        }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Test
    fun theGridBeforeItsCovers() {
        FakeArtwork.install()
        compose.setContent { Page(emptyMap()) }
        compose.waitForIdle()
        compose.onNodeWithTag("radio-grid-root")
            .captureRoboImage("build/outputs/roborazzi/radio_mixes_before_covers.png")
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Test
    fun theGridWithItsCovers() {
        FakeArtwork.install()
        val covers = mixes.associate { it.item.browseId!! to listOf("https://example.com/cover/${it.englishTitle}.jpg") }
        compose.setContent { Page(covers) }
        compose.waitForIdle()
        compose.onNodeWithTag("radio-grid-root")
            .captureRoboImage("build/outputs/roborazzi/radio_mixes_with_covers.png")
    }
}
