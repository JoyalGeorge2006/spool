package com.music.bitchord.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.IntSize
import kotlin.math.hypot
import kotlin.random.Random

/**
 * The art on a Home card, generated rather than shipped.
 *
 * Three soft colour fields over a near-black base, fine grain over them, and a
 * vignette that sinks the corners. Ten palettes, one per card, chosen by the
 * owner after seeing them beside the wallpaper-derived version: these are
 * artwork, not chrome, so they deliberately do not follow Material You, the same
 * way an album cover is never recoloured. Material You still governs the rest of
 * the interface.
 *
 * Drawing it costs a few gradients and one small bitmap of noise that every card
 * of a size shares, so ten cards add nothing to the APK, and the same code draws
 * the same card on any screen size instead of scaling ten PNGs.
 */
internal val CardArtBase = Color(0xFF0A0A0C)

/**
 * One card's colours.
 *
 * [fieldA] and [fieldB] are the two colours the owner named for the card; the
 * light comes from A in the upper left and B in the lower right. [fieldC] is the
 * deep tone between them, which is what keeps the middle of the card from going
 * muddy where two soft fields meet.
 */
internal enum class CardPalette(
    val fieldA: Color,
    val fieldB: Color,
    val fieldC: Color,
) {
    /** Discovery Station: blue and cyan. */
    DiscoveryStation(Color(0xFF2F6BFF), Color(0xFF35D7E8), Color(0xFF12307A)),

    /** Joyal's Station: red and amber. */
    Station(Color(0xFFE23B3B), Color(0xFFF2A03D), Color(0xFF5E1410)),

    /** Daily: amber into rose. */
    Daily(Color(0xFFF0A93B), Color(0xFFE8607E), Color(0xFF6E2E14)),

    /** Random Daily: magenta and violet. */
    RandomDaily(Color(0xFFD93BC8), Color(0xFF7A46E8), Color(0xFF33104F)),

    /** Fresh: green and teal. */
    Fresh(Color(0xFF39C46A), Color(0xFF25C2B0), Color(0xFF0C3F2C)),

    /** Replay Daily: crimson into violet. */
    ReplayDaily(Color(0xFFD32F4B), Color(0xFF7B3BD9), Color(0xFF330A22)),

    /** Focus: deep blue. */
    Focus(Color(0xFF2B4BD8), Color(0xFF17307A), Color(0xFF080E28)),

    /** Chill: cyan into soft blue. */
    Chill(Color(0xFF38CFE0), Color(0xFF5A8CF0), Color(0xFF0E2A46)),

    /** Party: magenta into orange. */
    Party(Color(0xFFE23BB0), Color(0xFFF2803B), Color(0xFF4A0E33)),

    /** Music videos: silver. */
    MusicVideos(Color(0xFFD3D8E0), Color(0xFF8A94A6), Color(0xFF2E333B)),
}

/** The card's art, edge to edge, behind its caption. */
@Composable
internal fun CardArt(palette: CardPalette, modifier: Modifier = Modifier) {
    Canvas(modifier) { drawCardArt(palette, size) }
}

/**
 * The grain on its own, for a card whose fill is a photograph.
 *
 * The same texture the generated art carries, so a photo card and a colour card
 * are printed on the same stock rather than one looking digital and the other
 * drawn.
 */
@Composable
internal fun CardGrain(modifier: Modifier = Modifier) {
    Canvas(modifier) { drawGrain(size) }
}

private fun DrawScope.drawCardArt(palette: CardPalette, size: androidx.compose.ui.geometry.Size) {
    val w = size.width
    val h = size.height
    drawRect(CardArtBase)
    // Three fields, each a wide radial falloff. The falloff is what blurs them
    // into each other: a gradient that reaches zero only at its own edge, drawn
    // under the next one, reads as one wash of colour rather than three discs.
    field(palette.fieldA, Offset(w * 0.20f, h * 0.16f), w * 1.05f, 0.62f)
    field(palette.fieldB, Offset(w * 0.88f, h * 0.74f), w * 0.95f, 0.58f)
    field(palette.fieldC, Offset(w * 0.52f, h * 0.48f), w * 0.80f, 0.50f)
    drawGrain(size)
    // The corners sink: nothing in the middle, black at the edge.
    drawRect(
        Brush.radialGradient(
            0f to Color.Transparent,
            0.55f to Color.Transparent,
            1f to Color.Black.copy(alpha = 0.62f),
            center = Offset(w * 0.5f, h * 0.48f),
            radius = hypot(w, h) * 0.60f,
        ),
    )
}

private fun DrawScope.field(color: Color, centre: Offset, radius: Float, strength: Float) {
    drawRect(
        Brush.radialGradient(
            0f to color.copy(alpha = strength),
            0.35f to color.copy(alpha = strength * 0.72f),
            0.70f to color.copy(alpha = strength * 0.28f),
            1f to color.copy(alpha = 0f),
            center = centre,
            radius = radius,
        ),
    )
}

private fun DrawScope.drawGrain(size: androidx.compose.ui.geometry.Size) {
    if (size.width < 1f || size.height < 1f) return
    val image = CardGrainTexture.of(size.width.toInt(), size.height.toInt())
    drawImage(
        image = image,
        dstOffset = IntOffsetZero,
        dstSize = IntSize(size.width.toInt(), size.height.toInt()),
        alpha = 0.07f,
        filterQuality = FilterQuality.Low,
    )
}

private val IntOffsetZero = androidx.compose.ui.unit.IntOffset.Zero

/**
 * The grain itself, built once and shared by every card of a size.
 *
 * A low-resolution field scaled up is what reads as grain on artwork; per-pixel
 * noise reads as television static and would be a texture allocation on every
 * frame of every card. 54 by 71 texels is about 15 kB, whatever the card size.
 */
private object CardGrainTexture {
    private var key = 0
    private var cached: ImageBitmap? = null

    fun of(widthPx: Int, heightPx: Int): ImageBitmap {
        val wanted = widthPx * 100_000 + heightPx
        cached?.let { if (key == wanted) return it }
        val texelsW = (widthPx / 6).coerceIn(8, 96)
        val texelsH = (heightPx / 6).coerceIn(8, 128)
        val image = ImageBitmap(texelsW, texelsH)
        val canvas = androidx.compose.ui.graphics.Canvas(image)
        val paint = androidx.compose.ui.graphics.Paint()
        val random = Random(41)
        for (y in 0 until texelsH) {
            for (x in 0 until texelsW) {
                paint.color = Color.White.copy(alpha = 0.03f + random.nextFloat() * 0.13f)
                canvas.drawRect(
                    androidx.compose.ui.geometry.Rect(x.toFloat(), y.toFloat(), x + 1f, y + 1f),
                    paint,
                )
            }
        }
        key = wanted
        cached = image
        return image
    }
}
