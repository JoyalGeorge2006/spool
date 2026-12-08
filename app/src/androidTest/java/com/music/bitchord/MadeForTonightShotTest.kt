package com.music.bitchord

import android.graphics.Bitmap
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.os.LocaleListCompat
import androidx.test.platform.app.InstrumentationRegistry
import com.music.bitchord.data.settings.AppSettings
import java.io.File
import java.io.FileOutputStream
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4

/**
 * Real app on a real emulator: opens the Home screen and writes full-screen
 * screenshots of it, top of the page and the "Made for tonight" shelf.
 */
@RunWith(JUnit4::class)
class MadeForTonightShotTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>(
        effectContext = kotlinx.coroutines.test.StandardTestDispatcher(),
    )

    private fun shot(name: String) {
        compose.mainClock.advanceTimeBy(1200)
        compose.waitForIdle()
        Thread.sleep(1500)
        val bmp: Bitmap? = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        check(bmp != null) { "no OS screenshot for $name" }
        val dir = InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null)
        val out = File(dir, "$name.png")
        FileOutputStream(out).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        println("SHOT-SAVED ${out.absolutePath} bytes=${out.length()}")
    }

    private fun settle(ms: Long = 1200) { compose.waitForIdle(); Thread.sleep(ms); compose.waitForIdle() }

    private fun shown(t: String) =
        compose.onAllNodesWithText(t, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun homeMadeForTonight() {
        try { run() } catch (e: Throwable) { println("MFT-FAILURE ${e::class.java.name}: ${e.message}"); runCatching { shot("home-failure") }; throw e }
    }

    private fun run() {
        compose.runOnUiThread { AppCompatDelegate.setApplicationLocales(LocaleListCompat.getEmptyLocaleList()) }
        AppSettings.setOnboardingComplete()
        AppSettings.setDiwaliGreetingShown()
        settle(2500)
        compose.onAllNodes(hasClickAction() and (hasContentDescription("Listen") or hasAnyDescendant(hasContentDescription("Listen"))), useUnmergedTree = true)[0].performClick()
        settle(2000)
        shot("mft-01-home-top")
        // The shelf loads from the live service; give it time, then bring it into view.
        var found = false
        try { compose.waitUntil(90_000) { shown("Made for tonight") }; found = true } catch (e: Throwable) { println("MFT-NOTE shelf header never appeared in 90s") }
        if (found) {
            runCatching {
                compose.onAllNodes(hasScrollToNodeAction(), useUnmergedTree = true)
                    .fetchSemanticsNodes().maxByOrNull { it.size.height }?.let { n ->
                        compose.onNode(SemanticsMatcher("largest scrollable") { it.id == n.id }, useUnmergedTree = true)
                            .performScrollToNode(hasText("Made for tonight"))
                    }
            }.onFailure { println("MFT-NOTE scroll failed: ${it.message}") }
            settle(6000)
            shot("mft-02-made-for-tonight")
            runCatching {
                val id = compose.onAllNodes(hasScrollToNodeAction(), useUnmergedTree = true).fetchSemanticsNodes().maxByOrNull { it.size.height }!!.id
                compose.onNode(SemanticsMatcher("largest scrollable") { it.id == id }, useUnmergedTree = true)
                    .performTouchInput { swipe(androidx.compose.ui.geometry.Offset(centerX, height * 0.7f), androidx.compose.ui.geometry.Offset(centerX, height * 0.4f), 300) }
            }
            settle(3000)
            shot("mft-03-below-shelf")
        }
        check(found) { "Made for tonight shelf did not appear" }
    }
}
