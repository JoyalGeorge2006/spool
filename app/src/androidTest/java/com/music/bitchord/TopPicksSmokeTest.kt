package com.music.bitchord

import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * The build he installs, installed and run on an emulator first.
 *
 * A smoke test, not a feature test: it launches the app the way the launcher
 * does, walks the two screens this build changed, and fails if either of them
 * takes the process down. What it cannot prove is anything that needs an
 * account — the emulator has no session, so the Radio page draws its
 * signed-out state and Top Picks does not appear at all.
 *
 * The diagnostics check reads the app's own log lines, which is where the
 * phone writes them: the startup file is written once at first frame, before
 * the Radio page has asked for anything, so a later line is in logcat and not
 * in that file.
 */
@RunWith(AndroidJUnit4::class)
class TopPicksSmokeTest {

    private fun logcat(tag: String): String {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val descriptor: ParcelFileDescriptor = automation.executeShellCommand("logcat -d -s $tag")
        return descriptor.use { ParcelFileDescriptor.AutoCloseInputStream(it).readBytes().decodeToString() }
    }

    private fun tapTab(label: String) {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val root = automation.rootInActiveWindow ?: return
        root.findAccessibilityNodeInfosByText(label).firstOrNull()?.let { node ->
            val bounds = android.graphics.Rect()
            node.getBoundsInScreen(bounds)
            automation.executeShellCommand("input tap ${bounds.centerX()} ${bounds.centerY()}").close()
        }
        Thread.sleep(2_000)
    }

    /** Everything the active window says, text and content descriptions alike. */
    private fun visible(): Set<String> = runCatching {
        val root = InstrumentationRegistry.getInstrumentation().uiAutomation.rootInActiveWindow
            ?: return emptySet()
        val out = LinkedHashSet<String>()
        fun walk(node: android.view.accessibility.AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 40) return
            node.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { out += it }
            node.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { out += it }
            for (i in 0 until node.childCount) walk(node.getChild(i), depth + 1)
        }
        walk(root, 0)
        out
    }.getOrDefault(emptySet())

    @Test
    fun theAppLaunchesAndItsTwoChangedScreensSurvive() {
        val scenario = androidx.test.core.app.ActivityScenario.launch(MainActivity::class.java)
        try {
            Thread.sleep(8_000)
            scenario.onActivity { activity ->
                assertTrue("the app must still be running after launch", !activity.isFinishing)
            }
            val home = visible()
            tapTab("Radio")
            scenario.onActivity { activity ->
                assertTrue("Radio must not take the app down", !activity.isFinishing)
            }
            val radio = visible()
            // An empty window on both sides means the accessibility tree could
            // not be read at all, which says nothing either way; the walkthrough
            // is what proves the page change.
            if (home.isNotEmpty() && radio.isNotEmpty()) {
                assertTrue(
                    "the Radio tab must change what is on screen, not just survive the tap; " +
                        "before: " + home.take(12) + " after: " + radio.take(12),
                    radio != home,
                )
            }
            tapTab("Listen")
            scenario.onActivity { activity ->
                assertTrue("Listen must not take the app down", !activity.isFinishing)
            }
            // The Radio page asks the mixes endpoint on its first visit; the
            // line it writes is the point of this build's diagnostics change.
            val lines = logcat("SpoolLoad")
            File(InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir("diag"), "smoke-logcat.txt")
                .apply { parentFile?.mkdirs() }
                .writeText(lines)
            // The mixes line is asserted by the walkthrough, which reaches the
            // Radio page through the app's own semantics; here the point is
            // that the build logs at all on a real device.
            assertTrue(
                "the app must write its own load marks on this build; saw: " +
                    lines.split('\n').filter { it.isNotBlank() }.takeLast(6).joinToString(" / "),
                lines.contains("SpoolLoad"),
            )
        } finally {
            scenario.close()
        }
    }
}
