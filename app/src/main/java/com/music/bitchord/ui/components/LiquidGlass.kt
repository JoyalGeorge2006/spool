/*
 * What is left of the glass: the capability check, the hairline, the indicator
 * colour and the two backdrop locals.
 *
 * BitChord's liquid glass - the sampled backdrop with its lens refraction, its
 * rim and its shadow - has been removed from the app. Spool draws its blurred
 * surfaces with its own frost (see SpoolFrost and FrostMaterial), which is the
 * only material there is now: the Surface material choice, the liquid glass
 * toggle and the glass performance switch all went with the drawing.
 */
package com.music.bitchord.ui.components

import android.os.Build
import androidx.annotation.ChecksSdkIntAtLeast
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import com.music.bitchord.ui.components.backdrop.Backdrop
import com.music.bitchord.ui.components.backdrop.backdrops.LayerBackdrop

/**
 * Whether this phone can run a real backdrop blur at all.
 *
 * Not a glass check, whatever the name still says: the frost needs it too, and
 * the app's blurred surfaces are all frost now. Below Android 12 they draw
 * flat.
 */
@ChecksSdkIntAtLeast(Build.VERSION_CODES.S)
fun isGlassSupported(sdkInt: Int = Build.VERSION.SDK_INT): Boolean = sdkInt >= Build.VERSION_CODES.S

/**
 * The hairline along a bar's edge.
 *
 * A surface filled with the theme's own `surface` colour has no edge of its own
 * against a dark page - it is the same near-black the page is - so every bar
 * and every floating control draws this line to have one.
 */
internal val GLASS_EDGE_WIDTH = 0.5.dp
internal val GLASS_EDGE_COLOR = Color.White.copy(alpha = 0.10f)

/**
 * Selected-tab indicator colour: white in both themes.
 *
 * In light theme that is the inverse of the glyph colour, a bright lift behind
 * a dark glyph. In dark theme it is a faint white lift over the bar rather than
 * a black scrim pressed into it - the selected tab is raised out of the bar, as
 * on iOS, not sunk.
 */
@Composable
fun glassIndicatorColor(): Color =
    if (MaterialTheme.colorScheme.surface.luminance() > 0.5f) {
        Color.White.copy(alpha = 0.5f)
    } else {
        Color.White.copy(alpha = DARK_INDICATOR_OPACITY)
    }

/** The selected tab's pill in dark theme, a step whiter than the bar. */
private const val DARK_INDICATOR_OPACITY = 0.14f

/** The page, recorded once at the root, for surfaces that sample what is behind them. */
val LocalAppBackdrop = staticCompositionLocalOf<Backdrop> { error("No AppBackdrop provided") }

/** A bar's own recording, exported for the tab bar's selection pill to read. */
internal val LocalGlassExport = compositionLocalOf<LayerBackdrop?> { null }
