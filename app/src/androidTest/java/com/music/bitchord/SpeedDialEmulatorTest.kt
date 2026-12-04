package com.music.bitchord

import android.graphics.Bitmap
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.os.LocaleListCompat
import androidx.test.platform.app.InstrumentationRegistry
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
 * Real app on a real emulator: Home with the new 3x3 Speed dial grid
 * ("Made for tonight") in light and dark mode. Screenshots are the proof.
 */
@RunWith(JUnit4::class)
class SpeedDialEmulatorTest {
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
            File(dir, "speeddial-proof.txt").appendText(s + "\n")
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

    /** Swipe the tallest scrollable up until [t] is on screen (the section is near the top). */
    private fun scrollUntilShown(t: String, maxSwipes: Int = 6): Boolean {
        repeat(maxSwipes) {
            if (textShown(t)) return true
            runCatching {
                val nodes = compose.onAllNodes(hasScrollAction()).fetchSemanticsNodes()
                nodes.maxByOrNull { it.boundsInRoot.height }?.let {
                    compose.onAllNodes(hasScrollAction()).filter(hasAnyAncestor(hasScrollAction())).fetchSemanticsNodes()
                    compose.onAllNodes(hasScrollAction())[nodes.indexOf(it)].performTouchInput { swipeUp() }
                }
            }
            settle(900)
        }
        return textShown(t)
    }


    /** OS-level drag: always scrolls whatever is under the finger, no compose clock involved. */
    private fun osSwipe(y1: Int, y2: Int) {
        val pfd = InstrumentationRegistry.getInstrumentation().uiAutomation
            .executeShellCommand("input swipe 540 $y1 540 $y2 350")
        android.os.ParcelFileDescriptor.AutoCloseInputStream(pfd).use { it.readBytes() }
        settle(1200)
    }
    private fun swipeMainListUp() = osSwipe(1500, 950)
    private fun scrollBackToTop() { repeat(4) { osSwipe(500, 1750) } }

    @Test
    fun homeSpeedDialLightAndDark() {
        try { runProof() } catch (e: Throwable) {
            say("TEST-FAILURE ${e::class.java.name}: ${e.message}")
            runCatching { shot("speeddial-failure") }
            throw e
        }
    }

    private fun runProof() {
        compose.runOnUiThread { AppCompatDelegate.setApplicationLocales(LocaleListCompat.getEmptyLocaleList()) }
        AppSettings.setOnboardingComplete()
        AppSettings.setDiwaliGreetingShown()
        compose.runOnUiThread { AppSettings.setThemeMode(ThemeMode.LIGHT) }
        settle(2500)
        // Home is the Listen tab; get there the same way the mood test does.
        runCatching {
            compose.onAllNodes(hasClickAction() and (hasContentDescription("Listen") or hasAnyDescendant(hasContentDescription("Listen"))), useUnmergedTree = true)[0].performClick()
        }
        // The feed and its top picks load from the live service; give them time.
        var appeared = false
        for (i in 1..30) {
            compose.waitForIdle()
            if (textShown("Made for tonight")) { appeared = true; break }
            Thread.sleep(1500)
        }
        say("made-for-tonight appeared=$appeared")
        scrollUntilShown("Made for tonight")
        settle(1500)
        shot("speeddial-01-home-light")
        say("STEP light screenshot taken")
        swipeMainListUp()
        shot("speeddial-01b-home-light-scrolled")
        say("STEP light scrolled screenshot taken")

        scrollBackToTop()
        compose.runOnUiThread { AppSettings.setThemeMode(ThemeMode.DARK) }
        settle(1800)
        scrollUntilShown("Made for tonight")
        settle(1200)
        shot("speeddial-02-home-dark")
        say("STEP dark screenshot taken")
        swipeMainListUp()
        shot("speeddial-02b-home-dark-scrolled")
        say("STEP dark scrolled screenshot taken")

        assertTrue("Made for tonight (speed dial) shown on Home", appeared || textShown("Made for tonight"))
    }
}
