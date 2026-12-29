package com.music.bitchord.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The corner every cover tile in the app shares: Home's cards and Radio's mixes. */
internal val CoverTileCorner = 12.dp

/**
 * The app's one cover tile: a rounded, hairline-bordered square or portrait
 * whose own wash shows while its cover is in flight, the cover over that wash
 * once it lands, and a caption on its foot on the scrim that makes white type
 * read on a pale, busy picture.
 *
 * Home's Top Picks cards and Radio's mix grid were the same object written
 * twice, and they drifted: the cards learned the cover-over-its-own-gradient
 * treatment and the grid did not. They are one composable now, so a change to
 * the treatment reaches both. What is still each screen's own is what it draws
 * behind the cover, what its caption says, and whether it wants the veil a
 * centred mark needs.
 *
 * Nothing provisional is drawn here: a tile with no cover shows its wash, which
 * is both its loading state and what stays if no cover ever comes.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun CoverTile(
    modifier: Modifier = Modifier,
    /** Width over height. Radio's mixes are square, Home's cards are 3:4. */
    ratio: Float = 1f,
    corner: Dp = CoverTileCorner,
    onClick: () -> Unit = {},
    onLongClick: (() -> Unit)? = null,
    /** What the tile draws with no cover: its own gradient, or a blurred stand-in. */
    wash: @Composable BoxScope.() -> Unit,
    /** The cover over the wash, or nothing at all. */
    cover: @Composable BoxScope.() -> Unit = {},
    /** A veil over the cover, for a mark or caption that needs more than the scrim. */
    veil: @Composable BoxScope.() -> Unit = {},
    /**
     * Whether the caption is drawn on the foot scrim. Off for a tile whose own
     * veil already carries its type — Radio's mixes, where the mark sits in the
     * middle of the tile and not on the foot.
     */
    scrim: Boolean = true,
    /** The caption, on the tile's foot unless the screen places it itself. */
    caption: @Composable BoxScope.() -> Unit,
) {
    val shape = RoundedCornerShape(corner)
    Box(
        modifier = modifier
            .aspectRatio(ratio)
            .clip(shape)
            .thumbnailBorder(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .longPressMenuClickable(onClick = onClick, onLongClick = onLongClick)
            .contextClick(onLongClick),
    ) {
        Box(Modifier.fillMaxSize()) { wash() }
        Box(Modifier.fillMaxSize()) { cover() }
        Box(Modifier.fillMaxSize()) { veil() }
        if (scrim) ArtworkCaptionScrim(Modifier.matchParentSize())
        Box(Modifier.matchParentSize()) { caption() }
    }
}
