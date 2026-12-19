package com.music.bitchord.ui.screens

import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.graphics.Color
import coil3.compose.AsyncImagePainter

/**
 * The average colour of every cover this device has drawn, so a tile has the
 * cover's own colour under it before any of its pixels arrive.
 *
 * A grey box is what a missing cover looks like; a flat block of the cover's
 * own colour reads as the cover arriving rather than as a broken tile. The
 * colour is one scaled pixel of the decoded cover - the cheapest honest answer
 * to "what colour is this picture" - taken when the cover draws, so it costs
 * nothing on the load path.
 *
 * Bounded and persisted, because the whole point is that the next cold start
 * already knows it.
 */
object CoverColors {
    /** How many covers' colours are kept. A few screens' worth, a few kB. */
    private const val MAX = 96

    private val colors = mutableStateMapOf<String, Int>()
    private var save: ((Map<String, Int>) -> Unit)? = null

    /** Loads what was saved and hands over where to write new ones. */
    fun attachStorage(saved: Map<String, Int>, save: (Map<String, Int>) -> Unit) {
        this.save = save
        colors.clear()
        saved.entries.take(MAX).forEach { (url, argb) -> colors[url] = argb }
        // The row builder needs the same answers before a cover is chosen, not
        // only when it draws, so the palette keeps a copy where the data layer
        // can read it.
        com.music.bitchord.data.CoverPalette.attachStorage(saved)
    }

    /** The colour under [url]'s cover, or null when this cover has not drawn yet. */
    fun of(url: String?): Color? = url?.let { colors[it] }?.let { Color(it) }

    /** Records [url]'s colour the first time it draws. */
    fun learn(url: String?, state: AsyncImagePainter.State.Success) {
        if (url == null || colors.containsKey(url)) return
        // One scaled pixel of the decoded cover is its average colour. Coil 3
        // hands back an Image, and a bitmap-backed one is what a cover decodes
        // to; anything else has no pixels to read here.
        val bitmap = (state.result.image as? coil3.BitmapImage)?.bitmap ?: return
        val argb = runCatching {
            android.graphics.Bitmap.createScaledBitmap(bitmap, 1, 1, true).getPixel(0, 0)
        }.getOrNull() ?: return
        // Fully transparent would draw as the tile's own background; nothing to
        // learn from it.
        if (argb ushr 24 == 0) return
        if (colors.size >= MAX) colors.keys.firstOrNull()?.let(colors::remove)
        colors[url] = argb
        com.music.bitchord.data.CoverPalette.learn(url, argb)
        save?.invoke(colors.toMap())
    }

    /** For tests. */
    fun clear() {
        colors.clear()
        save?.invoke(emptyMap())
    }
}
