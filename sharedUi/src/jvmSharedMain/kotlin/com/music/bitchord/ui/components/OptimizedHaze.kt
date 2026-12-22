package com.music.bitchord.ui.components

import androidx.compose.ui.Modifier
import dev.chrisbanes.haze.ExperimentalHazeApi
import dev.chrisbanes.haze.HazeEffectScope
import dev.chrisbanes.haze.HazeInputScale
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint

/** The menu panel's charcoal, and the player's — which is dark whatever the theme. */
val MenuFrostDark = Color(0xFF1C1C1E)

/**
 * Spool's frost material, defined once in sharedUi so the app module's
 * SpoolFrost and the player world's drawers and popups all draw the same
 * glass: 24dp blur, the container colour carried in the material, tinted 60%
 * on dark containers and 55% on light — the pair the blur study's contrast
 * measurements cleared, chosen by container luminance rather than by theme,
 * because the player's fills are dark whatever the theme. The opaque fallback
 * tint is the container itself, so a window the haze cannot reach still draws
 * the solid fill.
 */
object FrostMaterial {
    const val DarkTintAlpha = 0.60f
    const val LightTintAlpha = 0.55f
    val BlurRadius = 24.dp

    /** How much of the container colour sits over the frost, by its luminance. */
    fun frostTintAlpha(containerColor: Color): Float =
        if (containerColor.luminance() >= 0.5f) LightTintAlpha else DarkTintAlpha

    fun style(containerColor: Color): HazeStyle = HazeStyle(
        blurRadius = BlurRadius,
        backgroundColor = containerColor,
        tint = HazeTint(
            containerColor.copy(
                alpha = if (containerColor.luminance() >= 0.5f) LightTintAlpha else DarkTintAlpha,
            ),
        ),
        fallbackTint = HazeTint(containerColor),
    )
}

/**
 * BitChord's own haze effect, ported as it stands: Haze's visual style, sampled
 * at a third of the resolution. Haze 1.x otherwise processes every effect at
 * full resolution, even when a blur this wide makes those extra pixels
 * invisible - which is what the mini player was paying for on every frame of
 * every scroll. A third is what the glass surfaces already sample at, so the
 * frosted bar and the glass bar cost the same per frame.
 */
@OptIn(ExperimentalHazeApi::class)
fun Modifier.optimizedHazeEffect(
    state: HazeState,
    style: HazeStyle = HazeStyle.Unspecified,
    block: (HazeEffectScope.() -> Unit)? = null,
): Modifier = hazeEffect(state, style) {
    inputScale = HazeInputScale.Fixed(0.33f)
    block?.invoke(this)
}
