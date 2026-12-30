package com.music.bitchord

import android.os.ParcelFileDescriptor
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodes
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.printToString
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Walks the app on the build he installs, and writes down what it saw.
 *
 * Every tab, and inside each one every control the page offers that can be
 * reached without an account: each tap is recorded as PASS or FAILED, with the
 * labels that were on screen, so the report says what was exercised instead of
 * implying everything was. A control that takes the process down is a failure;
 * a control that opens a page is a pass for that tap.
 *
 * What it cannot do is anything needing a session: the emulator has no
 * account, so Top Picks does not appear, a mix's queue cannot be built, and
 * nothing plays. Those are recorded as not exercised, never as passed.
 */
@RunWith(AndroidJUnit4::class)
class AppWalkthroughTest {

    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val report = StringBuilder()
    private var passed = 0
    private var failed = 0
    private var notFound = 0
    private var notExercised = 0

    private fun line(kind: String, step: String, detail: String = "") {
        when (kind) {
            "PASS" -> passed++
            "FAILED" -> failed++
            "NOT FOUND" -> notFound++
            "NOT EXERCISED" -> notExercised++
        }
        report.append(kind).append('\t').append(step)
        if (detail.isNotEmpty()) report.append('\t').append(detail.replace('\n', ' ').take(400))
        report.append('\n')
        runCatching {
            File(context.getExternalFilesDir("diag"), "walk-report.txt").apply { parentFile?.mkdirs() }
                .writeText(report.toString())
        }
    }

    /** Every label on screen, read from the app's own semantics tree. */
    private fun screen(): List<String> {
        val tree = runCatching { compose.onRoot(useUnmergedTree = true).printToString(maxDepth = 60) }
            .getOrNull().orEmpty()
        return tree.lines()
            .mapNotNull { row -> Regex("Text = '([^']+)'").find(row)?.groupValues?.get(1) }
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
    }

    /** The controls on screen that can be tapped, by their label. */
    private fun clickable(): List<String> {
        val tree = runCatching { compose.onRoot(useUnmergedTree = true).printToString(maxDepth = 60) }
            .getOrNull().orEmpty()
        val out = LinkedHashSet<String>()
        var current: String? = null
        for (row in tree.lines()) {
            val text = Regex("Text = '([^']+)'").find(row)?.groupValues?.get(1)
            if (text != null) current = text.trim()
            if (row.contains("OnClick") && !current.isNullOrEmpty()) {
                out += current
                current = null
            }
        }
        return out.toList()
    }

    /** The page's own heading: the first label, which is the title bar's. */
    private fun heading(): String = screen().firstOrNull().orEmpty()

    /**
     * Taps a tab by the bar's own node: the lowest match on screen, since the
     * bar sits at the foot and a page can use the same word higher up.
     */
    private fun tapTab(name: String): Boolean {
        val nodes = compose.onAllNodesWithText(name)
        val count = runCatching { nodes.fetchSemanticsNodes().size }.getOrDefault(0)
        for (index in (count - 1) downTo 0) {
            val ok = runCatching {
                nodes[index].performClick()
                compose.waitForIdle()
                Thread.sleep(2_000)
            }.isSuccess
            if (ok && heading().contains(name, ignoreCase = true)) return true
        }
        // The bar's own node can be out of reach of a label match; its position
        // does not move, so the tap is repeated down the foot of the window.
        val metrics = InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics
        val x = when (name) {
            "Listen" -> 0.1f
            "Explore" -> 0.3f
            "Radio" -> 0.5f
            "Library" -> 0.7f
            else -> 0.9f
        }
        for (fraction in listOf(0.92f, 0.90f, 0.94f)) {
            InstrumentationRegistry.getInstrumentation().uiAutomation
                .executeShellCommand("input tap ${(metrics.widthPixels * x).toInt()} ${(metrics.heightPixels * fraction).toInt()}")
                .close()
            compose.waitForIdle()
            Thread.sleep(2_000)
            if (heading().contains(name, ignoreCase = true)) return true
        }
        return false
    }

    private fun tapLabel(label: String): Boolean = runCatching {
        compose.onAllNodesWithText(label)[0].performClick()
        compose.waitForIdle()
        Thread.sleep(1_500)
    }.isSuccess

    /**
     * Every control on the page that has not been tried yet, one at a time,
     * coming back to the page after each so the next one is on screen.
     */
    private fun sweep(page: String, home: String, limit: Int = 24) {
        val tried = LinkedHashSet<String>()
        repeat(limit) {
            val next = clickable().firstOrNull { it !in tried && it != home } ?: return@repeat
            tried += next
            if (!tapLabel(next)) {
                line("FAILED", "$page: $next", "the tap threw")
                return@repeat
            }
            val after = heading()
            line("PASS", "$page: $next", "opened; heading now: $after")
            if (after.isNotEmpty() && !after.equals(page, ignoreCase = true) && !after.equals(home, ignoreCase = true)) {
                // A page opened: read what it offers, then come back.
                line("INFO", "$page: $next content", screen().take(14).joinToString(" | "))
                InstrumentationRegistry.getInstrumentation().uiAutomation
                    .executeShellCommand("input keyevent 4").close()
                compose.waitForIdle()
                Thread.sleep(1_200)
            }
        }
    }

    private fun logcat(tag: String): String {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val descriptor: ParcelFileDescriptor = automation.executeShellCommand("logcat -d -s $tag")
        return descriptor.use { ParcelFileDescriptor.AutoCloseInputStream(it).readBytes().decodeToString() }
    }

    @Test
    fun everyScreenThatDoesNotNeedAnAccount() {
        compose.waitForIdle()
        Thread.sleep(6_000)
        line("INFO", "launch", "heading=" + heading() + " on screen: " + screen().take(18).joinToString(" | "))

        // Listen: the row and the page's own sections.
        if (tapTab("Listen")) {
            line("PASS", "Listen tab", "heading=" + heading())
            sweep("Listen", "Listen")
        } else {
            line("FAILED", "Listen tab", "the tab did not open")
        }

        // Explore: the mood room.
        if (tapTab("Explore")) {
            line("PASS", "Explore tab", "heading=" + heading())
            sweep("Explore", "Explore")
        } else {
            line("FAILED", "Explore tab", "the tab did not open")
        }

        // Radio: the grid this build changed.
        if (tapTab("Radio")) {
            line("PASS", "Radio tab", "heading=" + heading())
            val labels = screen()
            val mixes = listOf("My Supermix", "Discover Mix", "New Release Mix", "Replay Mix", "Liked Music", "Deep Cuts")
                .filter { name -> labels.any { it.contains(name, ignoreCase = true) } }
            if (mixes.isEmpty()) {
                line("NOT EXERCISED", "Radio mix tiles", "no mixes without an account; on screen: " + labels.take(12).joinToString(" | "))
            } else {
                mixes.forEach { tile ->
                    if (tapLabel(tile)) line("PASS", "Radio tile: $tile", "opened") else line("FAILED", "Radio tile: $tile", "the tap threw")
                }
            }
            val log = logcat("SpoolLoad")
            line(
                if (log.contains("radio.mixes")) "PASS" else "FAILED",
                "radio.mixes log line",
                log.split('\n').filter { it.contains("radio.mixes") }.joinToString(" / ").ifEmpty {
                    "not in the log; last: " + log.split('\n').filter { it.isNotBlank() }.takeLast(3).joinToString(" / ")
                },
            )
        } else {
            line("FAILED", "Radio tab", "the tab did not open")
        }

        // Library, then every row inside it.
        if (tapTab("Library")) {
            line("PASS", "Library tab", "heading=" + heading())
            sweep("Library", "Library")
            // Settings lives under Library on this build.
            if (tapLabel("Settings")) {
                line("PASS", "Settings", "opened; heading=" + heading())
                sweep("Settings", "Settings", limit = 30)
            } else {
                line("NOT FOUND", "Settings", "on screen: " + screen().take(14).joinToString(" | "))
            }
        } else {
            line("FAILED", "Library tab", "the tab did not open")
        }

        // Search: type a query and look at the page it produces.
        if (tapTab("Search")) {
            line("PASS", "Search tab", "heading=" + heading())
            runCatching {
                compose.onAllNodesWithText("Songs, artists, albums")[0].performClick()
                compose.waitForIdle()
                Thread.sleep(800)
                InstrumentationRegistry.getInstrumentation().sendStringSync("arijit")
                compose.waitForIdle()
                Thread.sleep(3_000)
                line("PASS", "Search typed", "on screen: " + screen().take(12).joinToString(" | "))
                sweep("Search", "Search", limit = 6)
            }.onFailure { line("FAILED", "Search typed", it.toString()) }
        } else {
            line("FAILED", "Search tab", "the tab did not open")
        }

        line("INFO", "done", "passed=$passed failed=$failed notFound=$notFound notExercised=$notExercised")
    }
}
