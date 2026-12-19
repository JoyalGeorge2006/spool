package com.music.bitchord.data

/**
 * The average colour of the covers this device has drawn, kept where the row
 * builder can read it.
 *
 * A tile's cover is chosen from URLs before anything is decoded, so "this one
 * is a flat near-white square" cannot be answered from the catalogue. It can be
 * answered for a cover that has drawn before: CoverColors already computes one
 * scaled pixel of every cover that lands, and this keeps that number. A cover
 * that has never drawn is unknown, not bad, so it is never penalised for being
 * new.
 */
object CoverPalette {
    /** Enough for a few dials' worth of covers; a few kB of ints. */
    private const val MAX = 512

    private val argb = LinkedHashMap<String, Int>()

    /** Restores what was saved, newest first. */
    fun attachStorage(saved: Map<String, Int>) {
        synchronized(argb) {
            argb.clear()
            saved.entries.take(MAX).forEach { (url, colour) -> argb[url] = colour }
        }
    }

    fun snapshot(): Map<String, Int> = synchronized(argb) { argb.toMap() }

    /** Records the average colour of a cover the first time it draws. */
    fun learn(url: String?, colour: Int) {
        if (url.isNullOrBlank()) return
        synchronized(argb) {
            if (argb.containsKey(url)) return
            argb[url] = colour
            while (argb.size > MAX) argb.remove(argb.keys.first())
        }
    }

    /**
     * True when this cover is known and reads as a flat block: near white or
     * near black, or so desaturated that a tile of it looks like a grey hole.
     * Unknown covers are not flat, because nothing has been seen of them.
     */
    fun isFlat(url: String?): Boolean {
        val colour = url?.let { synchronized(argb) { argb[it] } } ?: return false
        val r = (colour shr 16) and 0xFF
        val g = (colour shr 8) and 0xFF
        val b = colour and 0xFF
        val luma = (0.2126 * r + 0.7152 * g + 0.0722 * b) / 255.0
        val max = maxOf(r, g, b)
        val min = minOf(r, g, b)
        val chroma = (max - min).toDouble() / 255.0
        return luma < 0.12 || luma > 0.92 || chroma < 0.045
    }

    /** True when this cover has drawn and is not flat: colour worth putting on a tile. */
    fun hasColour(url: String?): Boolean {
        val known = url != null && synchronized(argb) { argb.containsKey(url) }
        return known && !isFlat(url)
    }

    /** For tests and a signed-out reset. */
    fun clear() = synchronized(argb) { argb.clear() }
}
