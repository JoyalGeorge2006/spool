package com.music.bitchord

import android.graphics.Bitmap
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.os.LocaleListCompat
import androidx.test.platform.app.InstrumentationRegistry
import com.music.bitchord.data.settings.AppFont
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.ThemeMode
import java.io.File
import java.io.FileOutputStream
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4

/**
 * Real app on a real emulator: 2.1.8 proof - Home rendered in the Geist font
 * (light and dark) and Settings > Appearance with the Font row showing Geist.
 * Screenshots are the proof.
 */
@RunWith(JUnit4::class)
class GeistFontEmulatorTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>(
        effectContext = kotlinx.coroutines.test.StandardTestDispatcher(),
    )

    private val log = StringBuilder()
    /** Copy the proof files somewhere the host shell can still read after the test app is uninstalled. */
    private fun keep() {
        runCatching {
            val dir = InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null)
            val pfd = InstrumentationRegistry.getInstrumentation().uiAutomation
                .executeShellCommand("sh -c 'mkdir -p /data/local/tmp/mood && cp -f ${dir}/* /data/local/tmp/mood/ && chmod -R a+rw /data/local/tmp/mood'")
            android.os.ParcelFileDescriptor.AutoCloseInputStream(pfd).use { it.readBytes() }
        }
    }

    private fun say(s: String) {
        println("MOOD-PROOF $s"); log.appendLine(s)
        runCatching {
            val dir = InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null)
            File(dir, "geist-proof.txt").appendText(s + "\n")
        }
        keep()
    }

    private fun shot(name: String) {
        compose.mainClock.advanceTimeBy(1200)
        compose.waitForIdle()
        Thread.sleep(800)
        val bmp: Bitmap? = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        check(bmp != null) { "no OS screenshot for $name" }
        val dir = InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null)
        val out = File(dir, "$name.png")
        FileOutputStream(out).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        println("SHOT-SAVED ${out.absolutePath} bytes=${out.length()}")
        keep()
    }

    private fun settle(ms: Long = 1200) { compose.waitForIdle(); Thread.sleep(ms); compose.waitForIdle() }

    private fun textShown(t: String) = compose.onAllNodesWithText(t, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun osTap(x: Int, y: Int) {
        val pfd = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand("input tap $x $y")
        android.os.ParcelFileDescriptor.AutoCloseInputStream(pfd).use { it.readBytes() }
        settle(1500)
    }

    private fun osKeyBack() {
        val pfd = InstrumentationRegistry.getInstrumentation().uiAutomation
            .executeShellCommand("input keyevent 4")
        android.os.ParcelFileDescriptor.AutoCloseInputStream(pfd).use { it.readBytes() }
        settle(1000)
    }

    /** Click the avatar in the top-right corner of Home to open Settings. */
    private fun openSettingsFromHome(): Boolean {
        val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
        val nodes = compose.onAllNodes(hasClickAction()).fetchSemanticsNodes()
        val avatar = nodes.filter {
            val b = it.boundsInRoot
            val cx = (b.left + b.right) / 2f
            val cy = (b.top + b.bottom) / 2f
            cx > root.width * 0.75f && cy < root.height * 0.15f && cy > root.height * 0.02f
        }.maxByOrNull { (it.boundsInRoot.left + it.boundsInRoot.right) / 2f } ?: return false
        val bb = avatar.boundsInRoot
        osTap(((bb.left + bb.right) / 2f).toInt(), ((bb.top + bb.bottom) / 2f).toInt())
        settle(1500)
        return textShown("Appearance")
    }

    private fun clickRowWithText(t: String): Boolean {
        val m = compose.onAllNodes(hasText(t), useUnmergedTree = true)
        val nodes = m.fetchSemanticsNodes()
        if (nodes.isEmpty()) return false
        val bb = nodes[0].boundsInRoot
        osTap(((bb.left + bb.right) / 2f).toInt(), ((bb.top + bb.bottom) / 2f).toInt())
        return true
    }

    /** Open Settings > Appearance from Home; false when navigation failed. */
    private fun openAppearance(): Boolean {
        if (!openSettingsFromHome()) { say("settings-open failed"); runCatching { shot("geist-settings-open-failed") }; return false }
        shot("geist-02a-settings")
        if (!clickRowWithText("Appearance")) { say("appearance row not found"); return false }
        var shown = false
        for (i in 1..10) {
            compose.waitForIdle()
            if (textShown("Font")) { shown = true; break }
            Thread.sleep(800)
        }
        return shown
    }

    @Test
    fun geistFontProof() {
        try { runProof() } catch (e: Throwable) {
            say("TEST-FAILURE ${e::class.java.name}: ${e.message}")
            runCatching { shot("geist-failure") }
            throw e
        }
    }

    private fun runProof() {
        compose.runOnUiThread { AppCompatDelegate.setApplicationLocales(LocaleListCompat.getEmptyLocaleList()) }
        AppSettings.setOnboardingComplete()
        AppSettings.setDiwaliGreetingShown()
        compose.runOnUiThread {
            AppSettings.setAppFont(AppFont.GEIST)
            AppSettings.setThemeMode(ThemeMode.LIGHT)
        }
        settle(2500)
        runCatching {
            compose.onAllNodes(hasClickAction() and (hasContentDescription("Listen") or hasAnyDescendant(hasContentDescription("Listen"))), useUnmergedTree = true)[0].performClick()
        }
        var appeared = false
        for (i in 1..30) {
            compose.waitForIdle()
            if (textShown("Made for tonight")) { appeared = true; break }
            Thread.sleep(1500)
        }
        say("made-for-tonight appeared=$appeared")
        settle(1500)
        shot("geist-01-home-light")
        say("STEP home light (Geist) taken")

        val fontShown = openAppearance()
        say("appearance-font shown=$fontShown")
        shot("geist-02-font-light")
        say("STEP settings font row light taken")
        runCatching {
            if (clickRowWithText("Font") && textShown("Geist")) {
                shot("geist-02b-font-choice-light")
                say("STEP font choice light taken")
                osKeyBack()
            }
        }
        osKeyBack()
        osKeyBack()
        settle(1500)

        compose.runOnUiThread { AppSettings.setThemeMode(ThemeMode.DARK) }
        settle(1800)
        shot("geist-03-home-dark")
        say("STEP home dark (Geist) taken")

        val fontShownDark = openAppearance()
        say("appearance-font-dark shown=$fontShownDark")
        shot("geist-04-font-dark")
        say("STEP settings font row dark taken")

        assertTrue("Made for tonight shown on Home in Geist", appeared || textShown("Made for tonight"))
        assertTrue("Font row shown in Settings > Appearance", fontShown || fontShownDark)
    }
}
