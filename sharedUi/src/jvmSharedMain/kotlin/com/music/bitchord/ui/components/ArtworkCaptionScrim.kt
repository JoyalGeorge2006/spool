package com.music.bitchord.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import dev.chrisbanes.haze.HazeState

/**
 * Whether a caption drawn on artwork may blur the artwork behind it.
 *
 * The phone supplies this from the same switch and the same Android version
 * check as every other frosted surface ([com.music.bitchord.ui.components
 * .rememberFrostEnabled] in the app module), so a caption's blur and the
 * bars' frost never disagree. False is the safe default: the gradient alone
 * is what carries the text, and it is drawn either way.
 */
val LocalCaptionScrimBlur = staticCompositionLocalOf { false }

/** Which edge of the card the caption sits on, and so which edge the scrim darkens. */
enum class CaptionEdge { Top, Bottom }

/**
 * How much of the card the gradient runs over: the foot half, from nothing at
 * the card's middle to solid black at the caption's edge.
 *
 * This is the treatment the owner picked after seeing it beside the alternatives
 * on his own cover. It measures darker in the caption band than the eased ramp
 * it replaced (7.3:1 against 4.2:1 at the median, white type on the same
 * artwork), and darker is the whole point: the caption has to read on a pale,
 * busy cover.
 */
private const val SCRIM_EXTENT = 0.5f

/**
 * The scrim a caption is drawn on, for any card whose caption sits on its
 * artwork.
 *
 * One layer: a black gradient that runs from nothing at the card's middle to
 * solid at the caption's edge, over the foot half of the card. That is the
 * treatment the owner chose on his own cover, and it is what carries white type
 * on a pale, busy cover. There is no blur in it.
 *
 * The caller puts `Modifier.hazeSource(hazeState)` on the artwork and passes
 * the same state here; nothing reads it today. It stays in the signature
 * because every card already passes it and the frosted half may come back.
 */
@Composable
fun ArtworkCaptionScrim(
    modifier: Modifier = Modifier,
    hazeState: HazeState? = null,
    edge: CaptionEdge = CaptionEdge.Bottom,
    extent: Float = SCRIM_EXTENT,
) {
    // hazeState is accepted and unused on purpose: every caller still passes
    // the state its artwork is a source of, and the frosted half of this
    // material is not in the build. Dropping the parameter would have meant
    // touching every card for a look change that may come back.
    Box(modifier.fillMaxSize().background(gradient(edge, extent)))
}

/** The gradient: nothing at the card's middle, solid black at the caption's edge. */
private fun gradient(edge: CaptionEdge, extent: Float): Brush {
    val stops = if (edge == CaptionEdge.Bottom) {
        arrayOf((1f - extent) to Color.Transparent, 1f to Color.Black)
    } else {
        arrayOf(0f to Color.Black, extent to Color.Transparent)
    }
    return Brush.verticalGradient(*stops)
}
