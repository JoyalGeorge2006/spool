package com.music.bitchord

import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * The build he installs, installed and run on an emulator first.
 *
 * This is a smoke test, not a feature test: it launches the app the way the
 * launcher does, walks the two screens this build changed, and fails if either
 * of them takes the process down. What it cannot prove is anything that needs
 * an account — the emulator has no session, so the Radio page draws its
 * signed-out state and Top Picks does not appear at all. The row's own drawing
 * is proved by the render and pixel tests in the unit suite; this proves the
 * APK installs, starts and survives the screens.
 */
@RunWith(AndroidJUnit4::class)
class TopPicksSmokeTest {

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

    /** Taps a bottom-bar tab by its label, the way a person would. */
    private fun tapTab(label: String) {
        val device = InstrumentationRegistry.getInstrumentation().uiAutomation
        val root = device.rootInActiveWindow ?: return
        val nodes = root.findAccessibilityNodeInfosByText(label)
        nodes.firstOrNull()?.let { node ->
            val bounds = android.graphics.Rect()
            node.getBoundsInScreen(bounds)
            val x = bounds.centerX()
            val y = bounds.centerY()
            device.executeShellCommand("input tap $x $y").close()
        }
        Thread.sleep(2_000)
    }

    @Test
    fun theAppLaunchesAndItsTwoChangedScreensSurvive() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            Thread.sleep(6_000)
            scenario.onActivity { activity ->
                assertTrue("the app must still be running after launch", !activity.isFinishing)
            }

            // The Radio page: the grid this build changed.
            tapTab("Radio")
            scenario.onActivity { activity ->
                assertTrue("Radio must not take the app down", !activity.isFinishing)
            }

            // Home, where the Top Picks row lives when there is an account.
            tapTab("Listen")
            scenario.onActivity { activity ->
                assertTrue("Listen must not take the app down", !activity.isFinishing)
            }

            // The diagnostics line this build added, as the phone writes it: the
            // mixes endpoint's own answer, title by title. Signed out it still
            // has to be there, saying zero.
            val diag = File(context.getExternalFilesDir("diag"), "startup.txt")
            val text = if (diag.exists()) diag.readText() else ""
            assertTrue(
                "the radio.mixes line must be in the diagnostics file (found: ${diag.absolutePath}, exists=${diag.exists()})",
                text.contains("radio.mixes"),
            )
        }
    }
}
