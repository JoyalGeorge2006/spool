package com.music.bitchord.dj

import java.util.Locale
import kotlin.math.abs

/**
 * The places the phone has been in, worked out and kept on the phone.
 *
 * A place is a cluster of coarse fixes, and nothing more: no name from any service, no coordinates sent
 * anywhere, no maps call, no key. It learns one thing, which theme he plays when he is there, and how
 * much of what he plays there is familiar. Until a place has been seen a few times it says nothing, and
 * a phone with the switch off, no permission or no fix never gets this far.
 */
class DjPlaceBook {

    private val places = ArrayList<Place>()

    /** A cluster of fixes: where, what he plays there, and how familiar it is. */
    class Place(val lat: Double, val lon: Double) {
        val themes = HashMap<String, Int>()
        var familiarSamples = 0
        var familiarTotal = 0.0
    }

    fun isEmpty(): Boolean = places.isEmpty()

    fun size(): Int = places.size

    /** Notes that [themeKey] was played here, and how familiar that set was. */
    fun learn(lat: Double, lon: Double, themeKey: String?, familiarShare: Double?) {
        if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return
        val place = places.firstOrNull { distanceMeters(it.lat, it.lon, lat, lon) <= RADIUS_M } ?: Place(lat, lon).also { places += it }
        themeKey?.trim()?.takeIf { it.isNotEmpty() }?.let { place.themes[it] = minOf((place.themes[it] ?: 0) + 1, CAP) }
        if (familiarShare != null) {
            place.familiarSamples++
            place.familiarTotal += familiarShare.coerceIn(0.0, 1.0)
        }
        while (places.size > MAX_PLACES) places.removeAt(0)
    }

    /**
     * The theme he only ever plays here, or null when this place has not said so yet: it needs three
     * plays and six in ten of them on one theme before it counts as what the place is for.
     */
    fun themeAt(lat: Double, lon: Double): String? {
        val place = places.firstOrNull { distanceMeters(it.lat, it.lon, lat, lon) <= RADIUS_M } ?: return null
        val total = place.themes.values.sum()
        if (total < MIN_SAMPLES) return null
        val (theme, n) = place.themes.maxByOrNull { it.value } ?: return null
        return theme.takeIf { n.toDouble() / total >= THEME_SHARE }
    }

    /** How much of what he plays here is familiar, 0..1, or null until the place has been seen enough. */
    fun familiarAt(lat: Double, lon: Double): Double? {
        val place = places.firstOrNull { distanceMeters(it.lat, it.lon, lat, lon) <= RADIUS_M } ?: return null
        if (place.familiarSamples < MIN_SAMPLES) return null
        return place.familiarTotal / place.familiarSamples
    }

    fun encode(): String = places.joinToString("\n") { p ->
        val themes = p.themes.entries.joinToString(",") { "${it.key}:${it.value}" }
        "${p.lat},${p.lon},${p.familiarSamples},${p.familiarTotal},$themes"
    }

    companion object {
        /** Coarse fixes are good to a few hundred metres; two fixes inside this are the same place. */
        const val RADIUS_M = 300.0
        private const val MIN_SAMPLES = 3
        private const val THEME_SHARE = 0.6
        private const val MAX_PLACES = 24
        private const val CAP = 999

        fun decode(text: String?): DjPlaceBook {
            val book = DjPlaceBook()
            text?.lineSequence()?.forEach { line ->
                val parts = line.split(',')
                if (parts.size < 4) return@forEach
                val lat = parts[0].toDoubleOrNull() ?: return@forEach
                val lon = parts[1].toDoubleOrNull() ?: return@forEach
                val place = Place(lat, lon)
                place.familiarSamples = parts[2].toIntOrNull() ?: 0
                place.familiarTotal = parts[3].toDoubleOrNull() ?: 0.0
                parts.getOrNull(4)?.takeIf { it.isNotBlank() }?.split(',')?.forEach { entry ->
                    val key = entry.substringBeforeLast(':')
                    val n = entry.substringAfterLast(':').toIntOrNull() ?: 0
                    if (key.isNotBlank() && n > 0) place.themes[key] = n
                }
                book.places += place
            }
            return book
        }

        /** Metres between two fixes, flat enough over the few hundred metres a place covers. */
        fun distanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
            val dLat = (lat2 - lat1) * 111_320.0
            val dLon = (lon2 - lon1) * 111_320.0 * kotlin.math.cos(Math.toRadians((lat1 + lat2) / 2))
            return kotlin.math.sqrt(dLat * dLat + dLon * dLon)
        }
    }
}
