@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")
package com.music.bitchord

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.music.bitchord.data.TopPicks
import com.music.bitchord.data.model.TopPick
import com.music.bitchord.data.model.TopPickKind
import com.music.bitchord.data.model.WatchTarget
import com.music.bitchord.ui.screens.TopPicksShelf
import com.music.bitchord.ui.theme.BitChordTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDateTime

/**
 * The row does not move while its cards land.
 *
 * This is the one outcome the listener ruled out: a row that shifts under his
 * eye while it fills. The first paint is the nine places with the moods drawn
 * and the rest reserved; every later pass fills a place and changes nothing
 * else. So the same row is rendered twice - as the first paint, and then with
 * the reserved places filled the way a landing card fills them - and every
 * card's bounds must be identical, in the same order.
 *
 * What it does not prove: that the covers decode, or that a face arrives. Those
 * are draws inside a card that already has its size.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = RobolectricDeviceQualifiers.Pixel7)
class TopPicksFillStabilityTest {

    @get:Rule
    val compose = createComposeRule()

    private val now = LocalDateTime.of(2026, 12, 28, 9, 0)

    /** What a landing card puts in a reserved place: its own contents, same place. */
    private fun landed(pick: TopPick): TopPick = when (pick.kind) {
        TopPickKind.ARTIST_AND_SIMILAR -> pick.copy(
            pending = false,
            title = "An Artist",
            artistName = "An Artist",
            artistBrowseId = "UCartist",
            watch = WatchTarget(playlistId = "RDATartist"),
        )
        TopPickKind.FEATURED_ARTIST -> pick.copy(
            pending = false,
            title = "Another Artist",
            subtitle = "1.2M monthly listeners",
            artistName = "Another Artist",
            artistBrowseId = "UCanother",
            watch = WatchTarget(playlistId = "RDATanother"),
        )
        TopPickKind.LATEST_RELEASE -> pick.copy(
            pending = false,
            title = "An Album",
            subtitle = "An Artist • 2026",
            artistName = "An Artist",
        )
        TopPickKind.NEW_RELEASE_MIX -> pick.copy(
            pending = false,
            title = "New Release Mix",
            subtitle = "An Artist",
            watch = WatchTarget(playlistId = "RDTMAKnew"),
        )
        TopPickKind.PERSONAL_STATION, TopPickKind.DISCOVERY_STATION -> pick.copy(
            pending = false,
            watch = pick.watch ?: WatchTarget(playlistId = "RDTMAKstation"),
        )
        else -> pick
    }

    private fun cardBounds(): List<String> =
        compose.onAllNodesWithTag("top-pick-card", useUnmergedTree = true)
            .fetchSemanticsNodes()
            .map { it.boundsInRoot.toString() }

    @Test
    fun aCardLandingInAReservedPlaceDoesNotMoveTheRow() {
        V6ScreenshotTest().installUiHost()
        val firstPaint = TopPicks.reservedRow(now)
        val filled = firstPaint.map(::landed)
        // Same places, in the same order: what a pass may change is a place's
        // contents and nothing else.
        assertEquals(firstPaint.map { it.kind }, filled.map { it.kind })
        assertTrue("the first paint should reserve places", firstPaint.any { it.pending })
        assertTrue("the fill should fill them", filled.none { it.pending })

        var row by mutableStateOf(firstPaint)
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f)) {
                BitChordTheme(darkTheme = false) {
                    Box(
                        Modifier
                            .width(411.dp)
                            .height(420.dp)
                            .background(MaterialTheme.colorScheme.background),
                    ) {
                        TopPicksShelf(row, null, { _, _ -> }, null)
                    }
                }
            }
        }
        compose.waitForIdle()
        val before = cardBounds()
        assertTrue("no cards were on screen", before.isNotEmpty())

        compose.runOnIdle { row = filled }
        compose.waitForIdle()
        val after = cardBounds()

        assertEquals("a card landing changed how many cards are on screen", before.size, after.size)
        assertEquals("a card landing moved the row", before, after)
    }
}
