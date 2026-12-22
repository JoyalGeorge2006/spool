package com.music.bitchord

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes

/**
 * The launcher icons the App icon page offers, in the order it draws them.
 *
 * Android has no API to set an app's icon. The only honest way to change it is
 * to ship one launcher entry per icon — an `activity-alias` with its own icon —
 * and switch which of them is enabled; the launcher then redraws whichever it
 * finds enabled. So each choice here names the alias it turns on.
 *
 * [DEFAULT] is the alias the app has always shipped, so the default choice
 * costs no manifest change at all and an existing home-screen shortcut keeps
 * working until the user picks something else.
 */
enum class AppIconChoice(
    /** The activity-alias the launcher sees when this icon is chosen. */
    val alias: String,
    /** The picture the picker draws. */
    @param:DrawableRes val preview: Int,
    @param:StringRes val label: Int,
    /** One line on what it is, under the name on the page. */
    @param:StringRes val style: Int,
) {
    DEFAULT("LauncherSpool", R.drawable.spool_icon_01, R.string.app_icon_default, R.string.app_icon_style_default),
    PIXEL("LauncherIcon02", R.drawable.spool_icon_02, R.string.app_icon_pixel, R.string.app_icon_style_pixel),
    NEON("LauncherIcon03", R.drawable.spool_icon_03, R.string.app_icon_neon, R.string.app_icon_style_neon),
    RETRO("LauncherIcon04", R.drawable.spool_icon_04, R.string.app_icon_retro, R.string.app_icon_style_retro),
    HAND_DRAWN("LauncherIcon05", R.drawable.spool_icon_05, R.string.app_icon_hand_drawn, R.string.app_icon_style_hand_drawn),
    PHOTOGRAPHIC("LauncherIcon06", R.drawable.spool_icon_06, R.string.app_icon_photographic, R.string.app_icon_style_photographic),
    CUTE_PINK("LauncherIcon07", R.drawable.spool_icon_07, R.string.app_icon_cute_pink, R.string.app_icon_style_cute_pink),
    CUTE_MINT("LauncherIcon08", R.drawable.spool_icon_08, R.string.app_icon_cute_mint, R.string.app_icon_style_cute_mint),
    DARK("LauncherIcon09", R.drawable.spool_icon_09, R.string.app_icon_dark, R.string.app_icon_style_dark),
    LIGHT("LauncherIcon10", R.drawable.spool_icon_10, R.string.app_icon_light, R.string.app_icon_style_light),
    MESH("LauncherIcon11", R.drawable.spool_icon_11, R.string.app_icon_mesh, R.string.app_icon_style_mesh),
    FROST("LauncherIcon12", R.drawable.spool_icon_12, R.string.app_icon_frost, R.string.app_icon_style_frost),
    SYNTHWAVE("LauncherIcon13", R.drawable.spool_icon_13, R.string.app_icon_synthwave, R.string.app_icon_style_synthwave),
    PIXEL_ART("LauncherIcon14", R.drawable.spool_icon_14, R.string.app_icon_pixel_art, R.string.app_icon_style_pixel_art),
    ;

    companion object {
        fun of(name: String?): AppIconChoice =
            entries.firstOrNull { it.name == name } ?: DEFAULT
    }
}

/**
 * Which launcher entry is enabled.
 *
 * Every choice but one is switched off, because an enabled alias with a
 * LAUNCHER filter is another icon on the home screen: turning one on without
 * turning the last one off leaves the user with two Spools and no way to tell
 * which is which.
 */
object AppIcon {

    /**
     * Compatibility aliases from the icon pickers this app used to have.
     *
     * They carry no LAUNCHER filter any more, so enabling them adds no icon;
     * they stay enabled because a shortcut an older build put on a home screen
     * still names one of them, and a disabled component is a shortcut that does
     * nothing when tapped.
     */
    private val legacyAliases = listOf(
        "LauncherDefault",
        "LauncherMonochrome",
        "LauncherGlassLight",
        "LauncherGlassDark",
        "LauncherGlassClear",
        "LauncherGlassClearDark",
        "LauncherSamsungGlass",
        "LauncherSamsungGlassDark",
        "LauncherSamsungGlassClear",
        "LauncherSamsungGlassClearDark",
        "LauncherPixelGlass",
        "LauncherPixelGlassDark",
        "LauncherPixelGlassClear",
        "LauncherPixelGlassClearDark",
        "LauncherNeonSilver",
        "LauncherNeonCyan",
        "LauncherNeonViolet",
        "LauncherSamsungNeonSilver",
        "LauncherSamsungNeonCyan",
        "LauncherSamsungNeonViolet",
        "LauncherPixelNeonSilver",
        "LauncherPixelNeonCyan",
        "LauncherPixelNeonViolet",
    )

    private fun component(context: Context, alias: String) =
        ComponentName(context.packageName, "com.music.bitchord.$alias")

    /**
     * Makes [choice] the only launcher entry, without killing playback.
     *
     * The chosen alias is enabled first and the rest switched off afterwards, so
     * there is no moment in which the app has no launcher icon at all.
     */
    fun apply(context: Context, choice: AppIconChoice) {
        val pm = context.packageManager
        setEnabled(pm, component(context, choice.alias), true)
        AppIconChoice.entries.forEach { option ->
            if (option != choice) setEnabled(pm, component(context, option.alias), false)
        }
        legacyAliases.forEach { alias -> setEnabled(pm, component(context, alias), true) }
    }

    private fun setEnabled(pm: PackageManager, component: ComponentName, enabled: Boolean) {
        val want = if (enabled) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        } else {
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        }
        if (pm.getComponentEnabledSetting(component) != want) {
            runCatching {
                pm.setComponentEnabledSetting(component, want, PackageManager.DONT_KILL_APP)
            }
        }
    }
}
