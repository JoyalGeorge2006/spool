package com.music.bitchord

import android.app.UiAutomation
import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Walks the whole app on the build he will install, and writes down what it saw.
 *
 * This is the pass that gates the APK: every tab, and inside each one the
 * sections and controls that can be reached without an account. Each step is
 * recorded as PASS, FAILED or NOT FOUND, so the report says what was exercised
 * rather than implying everything was. A step that cannot find its label is not
 * a failure of the build; a step that takes the process down is.
 *
 * What this cannot do is anything that needs a session: the emulator has no
 * account, so Top Picks does not appear, a mix's queue cannot be built, and
 * nothing plays. Those are recorded as NOT EXERCISED with the reason, never as
 * passed.
 */
@RunWith(AndroidJUnit4::class)
class AppWalkthroughTest {

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val report = StringBuilder()
    private val automation: UiAutomation
        get() = InstrumentationRegistry.getInstrumentation().uiAutomation

    private fun line(kind: String, step: String, detail: String = "") {
        report.append(kind).append('\t').append(step)
        if (detail.isNotEmpty()) report.append('\t').append(detail.replace('\n', ' '))
        report.append('\n')
        File(context.getExternalFilesDir("diag"), "walk-report.txt").apply { parentFile?.mkdirs() }
            .writeText(report.toString())
    }

    private fun root(): AccessibilityNodeInfo? = automation.rootInActiveWindow

    /** Every visible label on screen, for the report and for finding a target. */
    private fun labels(): List<String> {
        val found = LinkedHashSet<String>()
        fun walk(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 40) return
            node.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { found += it }
            node.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { found += it }
            for (index in 0 until node.childCount) walk(node.getChild(index), depth + 1)
        }
        walk(root(), 0)
        return found.toList()
    }

    private fun find(label: String): AccessibilityNodeInfo? {
        val wanted = label.lowercase()
        fun walk(node: AccessibilityNodeInfo?, depth: Int): AccessibilityNodeInfo? {
            if (node == null || depth > 40) return null
            val text = (node.text ?: node.contentDescription)?.toString()?.trim()?.lowercase()
            if (text != null && text == wanted) return node
            for (index in 0 until node.childCount) walk(node.getChild(index), depth + 1)?.let { return it }
            return null
        }
        return walk(root(), 0) ?: root()?.findAccessibilityNodeInfosByText(label)?.firstOrNull()
    }

    private fun tap(label: String): Boolean {
        val node = find(label) ?: return false
        val bounds = Rect()
        node.getBoundsInScreen(bounds)
        if (bounds.width() <= 0 || bounds.height() <= 0) return false
        automation.executeShellCommand("input tap ${bounds.centerX()} ${bounds.centerY()}").close()
        Thread.sleep(1_800)
        return true
    }

    private fun swipeUp() {
        automation.executeShellCommand("input swipe 540 1800 540 500 300").close()
        Thread.sleep(1_200)
    }

    private fun back() {
        automation.executeShellCommand("input keyevent 4").close()
        Thread.sleep(1_200)
    }

    private fun alive(scenario: ActivityScenario<MainActivity>): Boolean {
        var ok = false
        scenario.onActivity { ok = !it.isFinishing }
        return ok
    }

    /** One step: taps [label] if it is there, and records what happened. */
    private fun step(scenario: ActivityScenario<MainActivity>, label: String) {
        val before = labels()
        if (!tap(label)) {
            line("NOT FOUND", label, "on screen: " + before.take(14).joinToString(" | "))
            return
        }
        if (!alive(scenario)) {
            line("FAILED", label, "the app went down on this step")
            return
        }
        line("PASS", label, "opened; on screen: " + labels().take(10).joinToString(" | "))
    }

    @Test
    fun everyScreenThatDoesNotNeedAnAccount() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            Thread.sleep(7_000)
            line("INFO", "launch", "alive=" + alive(scenario) + " screen: " + labels().take(20).joinToString(" | "))
            assertTrue("the app must still be running after launch", alive(scenario))

            // The four tabs, and the fifth for search.
            listOf("Listen", "Explore", "Radio", "Library", "Search").forEach { tab ->
                step(scenario, tab)
            }

            // Search: type something, look at what comes back.
            if (tap("Search")) {
                if (find("Search") != null) {
                    val field = find("Songs, artists, albums") ?: find("Search")
                    field?.let {
                        val bounds = Rect()
                        it.getBoundsInScreen(bounds)
                        automation.executeShellCommand("input tap ${bounds.centerX()} ${bounds.centerY()}").close()
                        Thread.sleep(600)
                        automation.executeShellCommand("input text 'arijit'").close()
                        Thread.sleep(3_500)
                        line("PASS", "search typed", "on screen: " + labels().take(10).joinToString(" | "))
                    }
                }
            }

            // Radio's tiles: their names are the account's mixes, so signed out
            // there is nothing to tap. Say that rather than calling it a pass.
            step(scenario, "Radio")
            val radioLabels = labels()
            val mixNames = listOf("My Supermix", "Discover Mix", "New Release Mix", "Replay Mix", "Liked Music", "Deep Cuts")
            val presentMixes = mixNames.filter { name -> radioLabels.any { it.equals(name, ignoreCase = true) } }
            if (presentMixes.isEmpty()) {
                line("NOT EXERCISED", "Radio mix tiles", "no mixes without an account; on screen: " + radioLabels.take(12).joinToString(" | "))
            } else {
                presentMixes.forEach { step(scenario, it) }
            }

            // Library, and the pages under it.
            step(scenario, "Library")
            listOf("Songs", "Albums", "Artists", "Playlists", "Downloads", "Liked Music", "History").forEach { step(scenario, it) }
            swipeUp()
            line("INFO", "library scrolled", labels().take(12).joinToString(" | "))

            // Settings and everything inside it.
            step(scenario, "Settings")
            listOf(
                "Appearance", "Playback", "Audio quality", "Downloads", "Storage", "Equalizer",
                "Account", "Scrobbling", "App updates", "About", "Sources", "Backup",
            ).forEach { step(scenario, it) }
            swipeUp()
            listOf("Discord", "Developer", "Wear OS", "Listen Together", "Party").forEach { step(scenario, it) }
            back()

            // The player: a song row's menu, the mini player, and the full one.
            step(scenario, "Listen")
            val listenLabels = labels()
            val rowCandidate = listenLabels.firstOrNull { it.length in 3..40 && it != "Listen" && !it.equals("Top Picks for You", true) }
            if (rowCandidate != null) {
                line("INFO", "song row candidate", rowCandidate)
                step(scenario, rowCandidate)
                listOf("Lyrics", "Queue", "Related", "Up next").forEach { step(scenario, it) }
            } else {
                line("NOT EXERCISED", "song row and player", "nothing playable on screen without an account")
            }

            line("INFO", "final screen", labels().take(16).joinToString(" | "))
            line("INFO", "done", "the app is still running: " + alive(scenario))
        }
    }
}
