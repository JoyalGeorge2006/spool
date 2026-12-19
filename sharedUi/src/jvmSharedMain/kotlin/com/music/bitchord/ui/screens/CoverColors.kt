package com.music.bitchord.ui.screens

import androidx.compose.ui.graphics.Color
import coil3.compose.AsyncImagePainter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The average colour of every cover this device has drawn, so a tile has the
 * cover's own colour under it before any of its pixels arrive.
 *
 * A grey box is what a missing cover looks like; a flat block of the cover's
 * own colour reads as the cover arriving rather than as a broken tile. The
 * colour is one scaled pixel of the decoded cover - the cheapest honest answer
 * to "what colour is this picture".
 *
 * Two rules keep it off the frame path, and both were learned the hard way:
 *
 * 1. The map is a plain map, not a snapshot state map. It used to be
 *    `mutableStateMapOf`, which every tile read during composition, so learning
 *    one cover's colour invalidated every tile on the page: twenty-five covers
 *    arriving meant twenty-five whole-grid recompositions on the first scroll.
 *    A tile does not need to be told the colour arrived - it recomposes anyway
 *    when the image lands, and reads the colour then.
 * 2. The scaled bitmap is made on a background dispatcher. It is small work,
 *    but it is main-thread work per cover, and the frames it lands on are the
 *    ones the listener is scrolling through.
 */
object CoverColors {
    /** How many covers' colours are kept. A few screens' worth, a few kB. */
    private const val MAX = 96

    private val colors = LinkedHashMap<String, Int>()
    private var save: ((Map<String, Int>) -> Unit)? = null
    private val work = CoroutineScope(Dispatchers.Default + SupervisorJob())

    /** Loads what was saved and hands over where to write new ones. */
    fun attachStorage(saved: Map<String, Int>, save: (Map<String, Int>) -> Unit) {
        this.save = save
        synchronized(colors) {
            colors.clear()
            saved.entries.take(MAX).forEach { (url, argb) -> colors[url] = argb }
        }
        // The row builder needs the same answers before a cover is chosen, not
        // only when it draws, so the palette keeps a copy where the data layer
        // can read it.
        com.music.bitchord.data.CoverPalette.attachStorage(saved)
    }

    /** The colour under [url]'s cover, or null when this cover has not drawn yet. */
    fun of(url: String?): Color? {
        val argb = url?.let { synchronized(colors) { colors[it] } } ?: return null
        return Color(argb)
    }

    /**
     * Records [url]'s colour the first time it draws. Returns immediately: the
     * scaled bitmap and the write both happen off the main thread.
     */
    fun learn(
        url: String?,
        state: AsyncImagePainter.State.Success,
        onColour: ((androidx.compose.ui.graphics.Color) -> Unit)? = null,
    ) {
        if (url == null) return
        if (synchronized(colors) { colors.containsKey(url) }) return
        // One scaled pixel of the decoded cover is its average colour. Coil 3
        // hands back an Image, and a bitmap-backed one is what a cover decodes
        // to; anything else has no pixels to read here.
        val bitmap = (state.result.image as? coil3.BitmapImage)?.bitmap ?: return
        PerfCounters.coversLearned++
        work.launch {
            val argb = runCatching {
                withContext(Dispatchers.Default) {
                    android.graphics.Bitmap.createScaledBitmap(bitmap, 1, 1, true).getPixel(0, 0)
                }
            }.getOrNull() ?: return@launch
            // Fully transparent would draw as the tile's own background;
            // nothing to learn from it.
            if (argb ushr 24 == 0) return@launch
            val snapshot = synchronized(colors) {
                if (colors.size >= MAX) colors.keys.firstOrNull()?.let(colors::remove)
                colors[url] = argb
                colors.toMap()
            }
            com.music.bitchord.data.CoverPalette.learn(url, argb)
            save?.invoke(snapshot)
            // Back to the one tile that asked, so it redraws itself when its own
            // colour lands. Nothing else observes the map.
            onColour?.invoke(androidx.compose.ui.graphics.Color(argb))
        }
    }

    /** For tests. */
    fun clear() {
        synchronized(colors) { colors.clear() }
        save?.invoke(emptyMap())
    }
}

/**
 * The covers this process has already put on screen.
 *
 * A cover that has drawn once is in the loader's memory cache, so the next time
 * a tile asks for it the picture is there before the frame is drawn. Animating
 * that arrival makes a scroll through cached art look like it is loading again,
 * which is exactly what it looked like. Coil's own data-source enum would say
 * the same thing, but this needs no API beyond a set.
 */
object LoadedCovers {
    private val seen = HashSet<String>()

    /** True the first time this cover draws in this process. */
    fun firstTime(url: String?): Boolean {
        if (url == null) return true
        return synchronized(seen) { seen.add(url) }
    }

    fun clear() = synchronized(seen) { seen.clear() }
}

/**
 * Counters the scroll report reads. Plain ints written from the main thread and
 * read once at the end of a scroll; nothing here is state a screen observes.
 */
object PerfCounters {
    @Volatile var coversLearned: Int = 0
    @Volatile var imageRequests: Int = 0
    @Volatile var rowPublishes: Int = 0

    fun reset() {
        coversLearned = 0
        imageRequests = 0
        rowPublishes = 0
    }
}
