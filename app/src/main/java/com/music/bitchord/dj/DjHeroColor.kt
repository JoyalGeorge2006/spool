package com.music.bitchord.dj

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.palette.graphics.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.util.Collections

/**
 * The colour of the Listen hero, taken from the set's own four covers.
 *
 * The approved look is a two-stop wash over the lower band of the card, both stops drawn from the
 * dominant colour of the art behind it, so the card belongs to the set rather than to the app. That
 * means the colour has to be computed from whatever the set actually contains, at runtime, and it
 * has to be computed once per set: sampling four covers on every recomposition would be work on the
 * frame that draws the page.
 *
 * How: each cover is fetched and decoded at 48x48, which is all a dominant colour needs, and the
 * four small bitmaps are read with androidx.palette (already in the graph, palette-ktx 1.0.0). The
 * dominant swatch's colour is the hue. From it come two stops: a mid tone lifted a little so the
 * wash has body, and a deep tone that is the very bottom of the gradient.
 *
 * The deep stop is not trusted. Whatever the art gives, white 30sp has to hold on it at 4.5:1, so
 * its relative luminance is clamped below [MAX_BOTTOM_LUMINANCE]. A bright cover therefore darkens
 * the bottom of its own gradient instead of washing the headline out, and a dark cover keeps the
 * colour it gave.
 */
object DjHeroColor {
    /** White at 30sp needs its ground at or under this relative luminance to hold 4.5:1. */
    private const val MAX_BOTTOM_LUMINANCE = 0.085

    /** The wash's two stops, as ARGB ints. */
    data class Tint(val mid: Int, val bottom: Int)

    /** Eight sets is more than a listener scrolls past, and each entry is two ints. */
    private val cache: MutableMap<String, Tint> = Collections.synchronizedMap(
        object : LinkedHashMap<String, Tint>(8, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Tint>?) = size > 8
        },
    )

    /** The tint for these covers, if it has been computed before. Never blocks. */
    fun cached(covers: List<String>): Tint? = cache[keyOf(covers)]

    /** A stable key for a set: its covers, in order. */
    fun keyOf(covers: List<String>): String = covers.joinToString("|")

    /**
     * Samples [covers] and returns the wash, or null when nothing could be read: the caller then
     * keeps its neutral tint rather than flashing a colour that is not the set's.
     */
    suspend fun compute(context: Context, covers: List<String>): Tint? {
        val key = keyOf(covers)
        cache[key]?.let { return it }
        val urls = covers.filter { it.isNotBlank() }.distinct().take(4)
        if (urls.isEmpty()) return null
        val bitmap = withContext(Dispatchers.IO) { mosaic(context, urls) } ?: return null
        val tint = withContext(Dispatchers.Default) { fromBitmap(bitmap) }
        bitmap.recycle()
        tint?.let { cache[key] = it }
        return tint
    }

    /**
     * The four covers as one small bitmap: each decoded at 48x48 and drawn into a quarter, so the
     * palette sees the set the way the card shows it rather than one cover in isolation.
     */
    private fun mosaic(context: Context, urls: List<String>): Bitmap? {
        val cell = 48
        val out = Bitmap.createBitmap(cell * 2, cell * 2, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(out)
        var drew = false
        urls.forEachIndexed { index, url ->
            val small = fetch(context, url, cell) ?: return@forEachIndexed
            val left = (index % 2) * cell
            val top = (index / 2) * cell
            canvas.drawBitmap(small, left.toFloat(), top.toFloat(), null)
            small.recycle()
            drew = true
        }
        if (!drew) {
            out.recycle()
            return null
        }
        return out
    }

    private fun fetch(context: Context, url: String, size: Int): Bitmap? = runCatching {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 2_500
            readTimeout = 2_500
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Spool")
        }
        try {
            connection.inputStream.use { stream ->
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeStream(stream, null, bounds)
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
                val options = BitmapFactory.Options().apply {
                    inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, size)
                }
                connection.inputStream.use { second ->
                    val decoded = BitmapFactory.decodeStream(second, null, options) ?: return null
                    Bitmap.createScaledBitmap(decoded, size, size, true).also {
                        if (it !== decoded) decoded.recycle()
                    }
                }
            }
        } finally {
            connection.disconnect()
        }
    }.getOrNull()

    private fun sampleSize(width: Int, height: Int, target: Int): Int {
        var sample = 1
        var w = width
        var h = height
        while (w / 2 >= target && h / 2 >= target) {
            w /= 2
            h /= 2
            sample *= 2
        }
        return sample
    }

    private fun fromBitmap(bitmap: Bitmap): Tint? {
        val palette = runCatching {
            Palette.from(bitmap).clearFilters().maximumColorCount(16).generate()
        }.getOrNull() ?: return null
        val swatch = palette.dominantSwatch ?: palette.vibrantSwatch ?: palette.mutedSwatch ?: return null
        val rgb = swatch.rgb
        // Mid: the colour with a little body left, for the middle of the wash.
        val mid = blend(rgb, Color.BLACK, 0.30f)
        // Bottom: deeper still, then clamped so white holds on it whatever the art gave.
        val bottom = clampForWhiteText(blend(rgb, Color.BLACK, 0.62f))
        return Tint(mid = mid, bottom = bottom)
    }

    private fun blend(from: Int, to: Int, amount: Float): Int {
        val a = amount.coerceIn(0f, 1f)
        return Color.argb(
            Color.alpha(from),
            (Color.red(from) * (1 - a) + Color.red(to) * a).toInt(),
            (Color.green(from) * (1 - a) + Color.green(to) * a).toInt(),
            (Color.blue(from) * (1 - a) + Color.blue(to) * a).toInt(),
        )
    }

    /** Darkens [color] until white text on it holds 4.5:1. */
    private fun clampForWhiteText(color: Int): Int {
        var current = color
        var guard = 0
        while (luminance(current) > MAX_BOTTOM_LUMINANCE && guard < 24) {
            current = blend(current, Color.BLACK, 0.12f)
            guard++
        }
        return current
    }

    /** WCAG relative luminance. */
    private fun luminance(color: Int): Double {
        fun channel(value: Int): Double {
            val v = value / 255.0
            return if (v <= 0.03928) v / 12.92 else Math.pow((v + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * channel(Color.red(color)) + 0.7152 * channel(Color.green(color)) + 0.0722 * channel(Color.blue(color))
    }
}
