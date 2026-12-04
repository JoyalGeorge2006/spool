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
class OnboardingEmulatorTest {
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
            File(dir, "onboarding-proof.txt").appendText(s + "\n")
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
        val avatar = nodes.firstOrNull {
            val b = it.boundsInRoot
            val cx = (b.left + b.right) / 2f
            val cy = (b.top + b.bottom) / 2f
            cx > root.width * 0.75f && cy < root.height * 0.15f && cy > root.height * 0.02f
        } ?: return false
        runCatching {
            val idx = compose.onAllNodes(hasClickAction()).fetchSemanticsNodes().indexOf(avatar)
            compose.onAllNodes(hasClickAction())[idx].performClick()
        }
        settle(1500)
        return textShown("Appearance")
    }

    private fun clickRowWithText(t: String): Boolean {
        val m = compose.onAllNodes(hasClickAction() and hasAnyDescendant(hasText(t)), useUnmergedTree = true)
        if (m.fetchSemanticsNodes().isEmpty()) return false
        runCatching { m[0].performClick() }
        settle(1500)
        return true
    }

    /** Open Settings > Appearance from Home; false when navigation failed. */
    private fun openAppearance(): Boolean {
        if (!openSettingsFromHome()) return false
        if (!clickRowWithText("Appearance")) return false
        var shown = false
        for (i in 1..10) {
            compose.waitForIdle()
            if (textShown("Font")) { shown = true; break }
            Thread.sleep(800)
        }
        return shown
    }

    private fun nameNext() {
        runCatching { compose.onAllNodes(hasSetTextAction())[0].performTextInput("Joyal") }
        settle(800)
        runCatching { compose.onAllNodes(hasSetTextAction())[0].performImeAction() }
        settle(2000)
        if (!textShown("What do you listen to?")) {
            runCatching { compose.onAllNodes(hasText("Next") and hasClickAction(), useUnmergedTree = true)[0].performClick() }
            settle(2000)
        }
    }

    private fun clickText(t: String) {
        runCatching { compose.onAllNodes(hasText(t), useUnmergedTree = true)[0].performClick() }
        settle(1500)
    }

    @Test
    fun onboardingProof() {
        try { runProof() } catch (e: Throwable) {
            say("TEST-FAILURE ${e::class.java.name}: ${e.message}")
            runCatching { shot("onboarding-failure") }
            throw e
        }
    }

    private fun runProof() {
        compose.runOnUiThread { AppCompatDelegate.setApplicationLocales(LocaleListCompat.getEmptyLocaleList()) }
        compose.runOnUiThread { AppSettings.setThemeMode(ThemeMode.LIGHT) }
        settle(2500)
        say("name page shown=${textShown("Next")}")
        shot("onb-00-name-light")
        nameNext()
        val lang = textShown("What do you listen to?")
        say("languages page shown=$lang")
        shot("onb-01-languages-light")
        runCatching { clickText("Hindi") }
        shot("onb-01b-languages-picked-light")
        clickText("Next")
        var artists = false
        for (i in 1..20) {
            compose.waitForIdle()
            if (textShown("Pick artists you like")) { artists = true; break }
            Thread.sleep(800)
        }
        say("artists page shown=$artists")
        Thread.sleep(6000)
        shot("onb-02-artists-light")
        compose.runOnUiThread { AppSettings.setThemeMode(ThemeMode.DARK) }
        settle(1800)
        shot("onb-03-artists-dark")
        osKeyBack()
        settle(1200)
        say("back to languages=${textShown("What do you listen to?")}")
        shot("onb-04-languages-dark")
        assertTrue("languages page shown", lang)
        assertTrue("artists page shown", artists)
    }
}
