package com.music.bitchord

import android.graphics.Bitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.io.FileOutputStream
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4

/**
 * Real app on a real emulator: the onboarding "What do you listen to?" page.
 * Proves the language chips scroll and that Next and Skip keep full height on
 * a small and a tall screen. Screenshots plus a bounds log are the proof.
 */
@RunWith(JUnit4::class)
class OnboardingLanguageEmulatorTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>(
        effectContext = kotlinx.coroutines.test.StandardTestDispatcher(),
    )

    private val prefix = InstrumentationRegistry.getArguments().getString("prefix") ?: "run"

    private fun shellOut(cmd: String) {
        val pfd = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(cmd)
        android.os.ParcelFileDescriptor.AutoCloseInputStream(pfd).use { it.readBytes() }
    }

    private fun keep() {
        runCatching {
            val dir = InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null)
            shellOut("sh -c 'mkdir -p /data/local/tmp/onb && cp -f ${dir}/* /data/local/tmp/onb/ && chmod -R a+rw /data/local/tmp/onb'")
        }
    }

    private fun say(s: String) {
        println("ONB-PROOF $prefix $s")
        runCatching {
            val dir = InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null)
            File(dir, "$prefix-bounds.txt").appendText(s + "\n")
        }
        keep()
    }

    private fun settle(ms: Long = 1000) { compose.waitForIdle(); Thread.sleep(ms); compose.waitForIdle() }

    private fun shot(name: String) {
        settle(900)
        val bmp: Bitmap? = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        check(bmp != null) { "no OS screenshot for $name" }
        val dir = InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null)
        FileOutputStream(File(dir, "$prefix-$name.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        keep()
    }

    private fun shown(t: String) = compose.onAllNodesWithText(t, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun waitFor(t: String, tries: Int = 20): Boolean {
        for (i in 1..tries) { compose.waitForIdle(); if (shown(t)) return true; Thread.sleep(700) }
        return false
    }

    private fun tap(x: Int, y: Int) { shellOut("input tap $x $y"); settle(1200) }

    private fun bounds(label: String): androidx.compose.ui.geometry.Rect? =
        compose.onAllNodes(hasText(label) and hasClickAction())
            .fetchSemanticsNodes().firstOrNull()?.boundsInWindow

    private fun report(label: String, screenH: Int) {
        val b = bounds(label)
        if (b == null) say("$label: NOT FOUND") else say("$label: top=${b.top.toInt()} bottom=${b.bottom.toInt()} height=${b.height.toInt()} screenH=$screenH")
    }

    @Test
    fun languagePage() {
        try { run() } catch (e: Throwable) {
            say("TEST-FAILURE ${e::class.java.name}: ${e.message}")
            runCatching { shot("failure") }
            throw e
        }
    }

    private fun run() {
        settle(2500)
        val metrics = compose.activity.resources.displayMetrics
        say("screen ${metrics.widthPixels}x${metrics.heightPixels} density=${metrics.densityDpi} fontScale=${compose.activity.resources.configuration.fontScale}")
        assertTrue("name page shown", waitFor("What should we call you?"))
        shot("01-name-page")
        compose.onNode(hasSetTextAction(), useUnmergedTree = true).performTextInput("Joyal")
        settle(800)
        compose.onAllNodes(hasText("Next") and hasClickAction())[0].performClick()
        assertTrue("language page shown", waitFor("What do you listen to?"))
        settle(1200)
        shot("02-language-top")
        report("Next", metrics.heightPixels)
        report("Skip", metrics.heightPixels)
        // Scroll the chips: swipe up inside the chip area, then once more to hit the end.
        val h = metrics.heightPixels; val w = metrics.widthPixels
        shellOut("input swipe ${w / 2} ${(h * 0.55).toInt()} ${w / 2} ${(h * 0.30).toInt()} 350"); settle(1000)
        shot("03-language-scrolled")
        shellOut("input swipe ${w / 2} ${(h * 0.55).toInt()} ${w / 2} ${(h * 0.20).toInt()} 350"); settle(1000)
        shot("04-language-scrolled-end")
        report("Next", h)
        report("Skip", h)
        val skip = bounds("Skip")
        val rootH = compose.onRoot().fetchSemanticsNode().boundsInWindow.bottom
        say("rootBottom=${rootH.toInt()}")
        assertTrue("Skip visible and not cut off", skip != null && skip.bottom <= rootH && skip.height >= 40f)
        // Skip works: tap it and land on the artist page.
        tap(((skip!!.left + skip.right) / 2f).toInt(), ((skip.top + skip.bottom) / 2f).toInt())
        val moved = waitFor("Pick artists you like")
        say("skip-moves-to-artists=$moved")
        shot("05-after-skip")
        assertTrue("Skip moved to the artists page", moved)
    }
}
