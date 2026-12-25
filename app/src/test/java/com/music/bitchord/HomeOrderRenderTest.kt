@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")
package com.music.bitchord

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.ShelfLayout
import com.music.bitchord.data.model.UiState
import com.music.bitchord.ui.screens.HomeScreen
import com.music.bitchord.ui.theme.BitChordTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Home's row order after the 2026-12-25 change: Jump back in below the row that
 * leads the feed.
 *
 * The feed here is the same two shelves the app's other Home shots use, Recents
 * and New releases, so the picture shows the change as an order rather than
 * describing it: the row that used to lead is now second.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = RobolectricDeviceQualifiers.Pixel7)
class HomeOrderRenderTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun rendersHomeWithJumpBackInBelowTheLead() {
        V6ScreenshotTest().installUiHost()
        val tracks = (1..4).map { i ->
            ShelfItem(title = "Midnight Rain $i", subtitle = "Nova Rae · Neon Skyline", thumbnailUrl = null, videoId = "t$i", browseId = null)
        }
        val albums = (1..4).map { i ->
            ShelfItem(title = "Crimson Sky $i", subtitle = "Vega Noir · Single", thumbnailUrl = null, videoId = null, browseId = "b$i")
        }
        val shelves = listOf(
            HomeShelf(title = "Recents", items = tracks, layout = ShelfLayout.LIST),
            HomeShelf(title = "New releases", items = albums, layout = ShelfLayout.CARDS),
        )
        compose.setContent {
            BitChordTheme(darkTheme = true) {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    HomeScreen(
                        state = UiState.Success(shelves),
                        listState = rememberLazyListState(),
                        onItemClick = { _, _ -> },
                        onRetry = {},
                        refreshing = false,
                        onRefresh = {},
                        pullState = rememberPullToRefreshState(),
                        contentPadding = PaddingValues(0.dp),
                        title = "Listen",
                    )
                }
            }
        }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage(
            "build/outputs/roborazzi/home_order.png",
            RoborazziOptions(taskType = RoborazziTaskType.Record),
        )
    }
}
