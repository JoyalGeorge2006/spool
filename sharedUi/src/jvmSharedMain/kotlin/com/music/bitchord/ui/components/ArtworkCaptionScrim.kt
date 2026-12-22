package com.music.bitchord.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeEffect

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

/**
 * Whether a caption draws the scrim at all.
 *
 * True everywhere in the app: the scrim is the material, not an option. It
 * exists so the card can also be drawn as it was before the scrim — which is
 * what the "before" frame of a comparison has to be, rather than a second card
 * drawn to look like one.
 */
val LocalCaptionScrimEnabled = staticCompositionLocalOf { true }

/** Which edge of the card the caption sits on, and so which edge the scrim darkens. */
enum class CaptionEdge { Top, Bottom }

/**
 * How much of the card the ramp runs over. A caption is at most three lines
 * plus its padding, so this is generous on purpose: the ramp's top half is
 * nearly invisible, and that long lead-in is what keeps the scrim from
 * reading as a band laid across the artwork.
 */
private const val SCRIM_EXTENT = 0.62f

/**
 * The gradient's strength at the caption's own edge.
 *
 * With the blur under it, the artwork is already smeared and tinted, so the
 * gradient can stay light enough that the cover still shows through — the
 * frost look rather than a black foot. Without it, the gradient is the only
 * thing standing between white type and a busy cover, so it goes nearly
 * solid. That pair is the whole reason this is a parameter of the material
 * and not a constant: the same card has to read on a phone with Blur effects
 * off, on Android 11, and on one with it on.
 */
private const val FLOOR_BLURRED = 0.58f
private const val FLOOR_FLAT = 0.90f

/**
 * How many stops the ramp is cut into. A two-stop gradient is interpolated
 * linearly in the shader, which is the wrong curve for this and, across a
 * near-flat black at the low alphas, enough of a straight line to band on an
 * 8-bit display. Sampling the curve hands the shader short spans instead.
 */
private const val RAMP_STOPS = 12

/**
 * The scrim a caption is drawn on, for any card whose caption sits on its
 * artwork.
 *
 * Two layers, because legibility and the look are two jobs. The gradient is
 * always there and is what actually carries white type on a busy cover: it
 * runs from nothing at the card's middle to near-solid at the caption's edge,
 * easing in so the artwork darkens rather than acquiring a band. The blur is
 * the frosted part, drawn only when [LocalCaptionScrimBlur] allows it and the
 * caller supplied the [hazeState] its artwork is a source of; it is feathered
 * by the same ramp so its edge never shows.
 *
 * The caller puts `Modifier.hazeSource(hazeState)` on the artwork and passes
 * the same state here. Passing null is the honest way to say "gradient only"
 * — a card whose artwork does not fill the card, where a blur would have
 * nothing to sample behind the caption.
 */
@Composable
fun ArtworkCaptionScrim(
    modifier: Modifier = Modifier,
    hazeState: HazeState? = null,
    edge: CaptionEdge = CaptionEdge.Bottom,
    extent: Float = SCRIM_EXTENT,
) {
    if (!LocalCaptionScrimEnabled.current) return
    val blurred = LocalCaptionScrimBlur.current && hazeState != null
    Box(modifier.fillMaxSize()) {
        if (blurred) {
            Box(
                Modifier
                    .align(if (edge == CaptionEdge.Bottom) Alignment.BottomCenter else Alignment.TopCenter)
                    .fillMaxWidth()
                    .fillMaxHeight(extent)
                    // Offscreen so the mask below can cut the blurred band's own
                    // alpha: without the layer, DstIn would reach the artwork
                    // underneath it too.
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        // Spread, because the two candidates take a list or a
                        // vararg of stops and an array is neither on its own.
                        drawRect(
                            Brush.verticalGradient(
                                *if (edge == CaptionEdge.Bottom) {
                                    arrayOf(0f to Color.Transparent, 1f to Color.Black)
                                } else {
                                    arrayOf(0f to Color.Black, 1f to Color.Transparent)
                                },
                            ),
                            blendMode = BlendMode.DstIn,
                        )
                    }
                    .hazeEffect(state = hazeState!!, style = FrostMaterial.style(Color.Black)),
            )
        }
        Box(Modifier.fillMaxSize().background(ramp(edge, if (blurred) FLOOR_BLURRED else FLOOR_FLAT, extent)))
    }
}

/** The gradient: transparent at the card's middle, [floor] at the caption's edge. */
private fun ramp(edge: CaptionEdge, floor: Float, extent: Float): Brush {
    val stops = ArrayList<Pair<Float, Color>>(RAMP_STOPS + 1)
    for (i in 0..RAMP_STOPS) {
        val x = i / RAMP_STOPS.toFloat()
        // Ease-in: barely anything for most of the run, then the last third
        // does the work. Squaring is enough curve for a black ramp and keeps
        // the stops cheap.
        val alpha = floor * x * x
        val fromMiddle = (1f - extent) + extent * x
        val at = if (edge == CaptionEdge.Bottom) fromMiddle else 1f - fromMiddle
        stops += at to Color.Black.copy(alpha = alpha)
    }
    stops.sortBy { it.first }
    return Brush.verticalGradient(*stops.toTypedArray())
}
