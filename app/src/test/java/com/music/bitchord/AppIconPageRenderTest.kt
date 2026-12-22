package com.music.bitchord

import com.music.bitchord.ui.screens.AppIconPage
import com.music.bitchord.ui.theme.BitChordTheme
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers.Pixel7
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * The App icon page, rendered, and the mapping it depends on.
 *
 * The pictures are the page with the real drawables, so the grid is judged on
 * the icons rather than on placeholders. The mapping test is the load-bearing
 * half: switching an icon means enabling an `activity-alias` by name, and a name
 * that does not exist in the manifest fails silently — the page would say the
 * icon changed and the home screen would not.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = Pixel7)
class AppIconPageRenderTest {

    @get:Rule val compose = createComposeRule()

    @Test
    fun light() = shot("app_icon_page_light", dark = false)

    @Test
    fun dark() = shot("app_icon_page_dark", dark = true)

    private fun shot(name: String, dark: Boolean) {
        captureRoboImage("build/outputs/roborazzi/$name.png") {
            BitChordTheme(darkTheme = dark) {
                AppIconPage(contentPadding = PaddingValues(0.dp))
            }
        }
    }

    // ── the mapping ─────────────────────────────────────────────────────────

    @Test
    fun everyChoiceNamesItsOwnLauncherEntry() {
        val aliases = AppIconChoice.entries.map { it.alias }
        assertEquals("two choices share a launcher entry", aliases.size, aliases.toSet().size)
        val previews = AppIconChoice.entries.map { it.preview }
        assertEquals("two choices share a picture", previews.size, previews.toSet().size)
        assertEquals("LauncherSpool", AppIconChoice.DEFAULT.alias)
        AppIconChoice.entries.filter { it != AppIconChoice.DEFAULT }.forEach {
            assertTrue("${it.name} must point at its own alias", it.alias.startsWith("LauncherIcon"))
        }
    }

    @Test
    fun everyAliasExistsInTheManifestWithItsOwnIcon() {
        val aliases = manifestAliases()
        AppIconChoice.entries.forEach { choice ->
            val icon = aliases[choice.alias]
            assertNotNull("the manifest has no alias ${choice.alias} for ${choice.name}", icon)
            if (choice != AppIconChoice.DEFAULT) {
                assertEquals(
                    "${choice.alias} must carry its own icon",
                    "@mipmap/ic_spool_" + choice.alias.removePrefix("LauncherIcon"),
                    icon,
                )
            }
        }
    }

    @Test
    fun aStoredNameThatIsGoneFallsBackToTheDefault() {
        assertEquals(AppIconChoice.DEFAULT, AppIconChoice.of(null))
        assertEquals(AppIconChoice.DEFAULT, AppIconChoice.of("A_ICON_WE_REMOVED"))
        assertEquals(AppIconChoice.SYNTHWAVE, AppIconChoice.of("SYNTHWAVE"))
    }

    private fun manifestAliases(): Map<String, String?> {
        val root = File(".").canonicalFile
        val manifest = listOf(
            File(root, "app/src/main/AndroidManifest.xml"),
            File(root, "src/main/AndroidManifest.xml"),
        ).firstOrNull { it.exists() } ?: error("no manifest from $root")
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(manifest)
        val nodes = doc.getElementsByTagName("activity-alias")
        val map = mutableMapOf<String, String?>()
        for (i in 0 until nodes.length) {
            val element = nodes.item(i) as Element
            val name = element.getAttribute("android:name").removePrefix(".")
            map[name] = element.getAttribute("android:icon")
        }
        return map
    }
}
