package com.music.bitchord.dj

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.LocationManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Build
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.stats.ListeningStats
import java.time.Instant
import java.time.ZoneId

/**
 * Reads the moment off the phone for the planner, and writes down what it learns.
 *
 * Nothing here needs a key, and nothing needs a permission except the place, which is read only when
 * the listener has turned that switch on and the permission is granted. Every reading is best-effort:
 * anything that fails, is missing or is denied comes back as null, which the planner treats as unknown
 * and answers with exactly the behaviour it had before any of this existed.
 */
object DjContextReader {

    /** Coarse only: a place is a few hundred metres, not an address. */
    const val PERMISSION = Manifest.permission.ACCESS_COARSE_LOCATION

    private const val PREFS = "dj_moment"
    private const val KEY_MOMENTS = "moments"
    private const val KEY_PLACES = "places"

    fun hasPermission(context: Context): Boolean =
        context.checkSelfPermission(PERMISSION) == PackageManager.PERMISSION_GRANTED

    /** The switch is off by default, and the place is read only when it is on and allowed. */
    fun placeEnabled(context: Context): Boolean = AppSettings.djUsePlace.value && hasPermission(context)

    /**
     * The moment, as the planner wants it. [elapsed], [skips] and [earlySkips] are read live, because a
     * set's age and its skips change while the set plays.
     */
    suspend fun read(
        context: Context,
        elapsed: () -> Long?,
        skips: () -> Int,
        earlySkips: () -> Int,
    ): DjContext {
        val app = context.applicationContext
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val book = DjMomentBook.decode(prefs.getString(KEY_MOMENTS, null))
        // The phone already remembers the last time it played each track: a real (weekday, hour) sample
        // of what he listens to, and it costs no permission.
        runCatching {
            book.merge(DjMomentBook.fromLastPlays(ListeningStats.heardTracks().map { it.artist to it.last }))
        }
        val at = Instant.ofEpochMilli(System.currentTimeMillis()).atZone(ZoneId.systemDefault())
        val (language, region) = locale(app)
        var placeTheme: String? = null
        var placeFamiliar: Double? = null
        if (placeEnabled(app)) {
            fix(app)?.let { (lat, lon) ->
                val places = DjPlaceBook.decode(prefs.getString(KEY_PLACES, null))
                placeTheme = places.themeAt(lat, lon)
                placeFamiliar = places.familiarAt(lat, lon)
            }
        }
        return DjContext(
            route = route(app),
            charging = charging(app),
            language = language,
            region = region,
            playedHere = book.artists(at.dayOfWeek.value, at.hour),
            themesHere = book.themes(at.dayOfWeek.value, at.hour),
            elapsedMs = elapsed,
            skips = skips,
            earlySkips = earlySkips,
            placeTheme = placeTheme,
            placeFamiliar = placeFamiliar,
        )
    }

    /**
     * Writes down what was played and where: the moment the DJ's history is built from, and the place's
     * theme and how familiar it is. The place is only written when the switch is on and a fix is there.
     */
    fun note(context: Context, artist: String?, themeKey: String?, familiarShare: Double?) {
        val app = context.applicationContext
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val at = Instant.ofEpochMilli(System.currentTimeMillis()).atZone(ZoneId.systemDefault())
        val book = DjMomentBook.decode(prefs.getString(KEY_MOMENTS, null))
        book.record(at.dayOfWeek.value, at.hour, artist, themeKey)
        prefs.edit().putString(KEY_MOMENTS, book.encode()).apply()
        if (!placeEnabled(app)) return
        val (lat, lon) = fix(app) ?: return
        val places = DjPlaceBook.decode(prefs.getString(KEY_PLACES, null))
        places.learn(lat, lon, themeKey, familiarShare)
        prefs.edit().putString(KEY_PLACES, places.encode()).apply()
    }

    /** Where the sound is going, or null when the phone will not say. */
    private fun route(context: Context): DjContext.Route? {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return null
        val types = runCatching { audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).map { it.type }.toSet() }
            .getOrNull() ?: return null
        return when {
            // A car's own bus, on the versions that have one; a car over Bluetooth reads as Bluetooth,
            // which the rules treat the same way.
            Build.VERSION.SDK_INT >= 33 && AudioDeviceInfo.TYPE_BUS in types -> DjContext.Route.CAR
            types.any {
                it == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || it == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                    it == AudioDeviceInfo.TYPE_BLE_HEADSET || it == AudioDeviceInfo.TYPE_BLE_SPEAKER
            } -> DjContext.Route.BLUETOOTH
            types.any {
                it == AudioDeviceInfo.TYPE_WIRED_HEADPHONES || it == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                    it == AudioDeviceInfo.TYPE_USB_HEADSET
            } -> DjContext.Route.HEADPHONES
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER in types -> DjContext.Route.SPEAKER
            else -> null
        }
    }

    /** On the charger or not, from the sticky battery broadcast, which needs no permission. */
    private fun charging(context: Context): Boolean? = runCatching {
        val intent: Intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return null
        when (intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)) {
            BatteryManager.BATTERY_STATUS_CHARGING, BatteryManager.BATTERY_STATUS_FULL -> true
            BatteryManager.BATTERY_STATUS_DISCHARGING, BatteryManager.BATTERY_STATUS_NOT_CHARGING -> false
            else -> null
        }
    }.getOrNull()

    /** The language and region already in settings, which is the app's own, not a new setting. */
    private fun locale(context: Context): Pair<String?, String?> = runCatching {
        val configuration = context.resources.configuration
        val locale = if (Build.VERSION.SDK_INT >= 24) configuration.locales[0] else configuration.locale
        locale?.language?.takeIf { it.isNotBlank() } to locale?.country?.takeIf { it.isNotBlank() }
    }.getOrDefault(null to null)

    /** The newest coarse fix the phone already has, or null. Never asks for an update. */
    private fun fix(context: Context): Pair<Double, Double>? {
        if (!hasPermission(context)) return null
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        val best = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER, LocationManager.PASSIVE_PROVIDER)
            .mapNotNull { provider -> runCatching { manager.getLastKnownLocation(provider) }.getOrNull() }
            .maxByOrNull { it.time } ?: return null
        return best.latitude to best.longitude
    }
}
