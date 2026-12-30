package com.music.bitchord

import android.graphics.Rect
import android.os.ParcelFileDescriptor
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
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
 * A tap here goes through the app's own accessibility click action first, the
 * way a screen reader's double-tap does, and only falls back to a Compose
 * click and then a real touch at the node's screen bounds. Every step says
 * which of the three moved the page, so the report distinguishes "the app does
 * not respond" from "this harness could not reach it".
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

    private val barLabels = listOf("Listen", "Explore", "Radio", "Library", "Search")

    private fun automation() = InstrumentationRegistry.getInstrumentation().uiAutomation

    private fun diag(name: String) = File(context.getExternalFilesDir("diag"), name)

    private fun line(kind: String, step: String, detail: String = "") {
        when (kind) {
            "PASS" -> passed++
            "FAILED" -> failed++
            "NOT FOUND" -> notFound++
            "NOT EXERCISED" -> notExercised++
        }
        report.append(kind).append('\t').append(step)
        if (detail.isNotEmpty()) report.append('\t').append(detail.replace('\n', ' ').take(600))
        report.append('\n')
        runCatching { diag("walk-report.txt").writeText(report.toString()) }
    }

    /** The whole semantics tree, as the app itself describes it. */
    private fun tree(): String = runCatching {
        compose.onRoot(useUnmergedTree = true).printToString(maxDepth = 80)
    }.getOrNull().orEmpty()

    private fun dump(name: String) {
        runCatching { diag("tree-$name.txt").writeText(tree()) }
    }

    /**
     * Every label on screen, read from the app's own semantics tree.
     *
     * A node that carries several texts is printed as a bracketed list, so the
     * brackets come off here: without that, a label read back as "[Next]" does
     * not match the app's "Next" and every control looks dead.
     */
    private fun screen(): List<String> = tree().lines()
        .mapNotNull { row -> Regex("Text = '([^']*)'").find(row)?.groupValues?.get(1) }
        .map { it.trim().removeSurrounding("[", "]").trim() }
        .filter { it.isNotEmpty() }
        .distinct()

    /** The page's own heading: the first label, which is the title bar's. */
    private fun heading(): String = screen().firstOrNull().orEmpty()

    /** The page's labels with the tab bar's own removed: what the page shows. */
    private fun pageKey(): String = screen().filter { it !in barLabels }.take(8).joinToString("|")

    /** The controls on screen that can be tapped, by their label. */
    private fun clickable(): List<String> {
        val out = LinkedHashSet<String>()
        var current: String? = null
        for (row in tree().lines()) {
            val text = Regex("Text = '([^']*)'").find(row)?.groupValues?.get(1)
            if (text != null) current = text.trim().removeSurrounding("[", "]").trim()
            if (row.contains("OnClick") && !current.isNullOrEmpty()) {
                out += current
                current = null
            }
        }
        return out.toList()
    }

    /** Which window has the touches: the app, the launcher, or a system dialog. */
    private fun focusLine(): String = runCatching {
        val descriptor = automation().executeShellCommand("dumpsys window displays")
        descriptor.use { ParcelFileDescriptor.AutoCloseInputStream(it).readBytes().decodeToString() }
            .lines()
            .filter { it.contains("mCurrentFocus") || it.contains("mFocusedApp") }
            .joinToString(" / ").trim()
    }.getOrDefault("")

    private fun shot(name: String) {
        runCatching { automation().executeShellCommand("screencap -p /sdcard/tab-$name.png").close() }
    }

    /** The app's own click action, the one a screen reader's double-tap uses. */
    private fun a11yClick(label: String): Boolean = runCatching {
        val root = automation().rootInActiveWindow ?: return false
        val found = root.findAccessibilityNodeInfosByText(label) ?: return false
        for (node in found) {
            var cursor: AccessibilityNodeInfo? = node
            var hops = 0
            while (cursor != null && hops < 4) {
                if (cursor.isClickable && cursor.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
                cursor = cursor.parent
                hops++
            }
        }
        false
    }.getOrDefault(false)

    /** A real touch, at the centre of the node the accessibility tree reports. */
    private fun touchTap(label: String): Boolean = runCatching {
        val root = automation().rootInActiveWindow ?: return false
        val node = root.findAccessibilityNodeInfosByText(label)?.firstOrNull() ?: return false
        val bounds = Rect()
        node.getBoundsInScreen(bounds)
        if (bounds.width() <= 0 || bounds.height() <= 0) return false
        automation().executeShellCommand("input tap ${bounds.centerX()} ${bounds.centerY()}").close()
        true
    }.getOrDefault(false)

    /** Compose's own click, which dispatches straight into the composition. */
    private fun composeClick(label: String): Boolean = runCatching {
        compose.onAllNodesWithText(label)[0].performClick()
        compose.waitForIdle()
        true
    }.getOrDefault(false)

    private fun settle(ms: Long = 2_500) {
        runCatching { compose.waitForIdle() }
        Thread.sleep(ms)
        // A screen mid-transition can read back with no labels at all; give it
        // a moment rather than treating that as "the tap did nothing".
        var waited = 0L
        while (tree().isBlank() && waited < 6_000) {
            Thread.sleep(700)
            waited += 700
        }
    }

    /**
     * Opens a tab and proves it opened: the page's heading names it, or the
     * page's own labels changed. Returns the mechanism that worked, or null.
     */
    private fun tapTab(name: String): String? {
        val beforeKey = pageKey()
        val beforeHeading = heading()
        for ((mechanism, tap) in listOf<Pair<String, (String) -> Boolean>>(
            "accessibility click" to ::a11yClick,
            "compose click" to ::composeClick,
            "touch at the node" to ::touchTap,
        )) {
            if (!tap(name)) continue
            settle(3_000)
            val after = heading()
            val changed = after.contains(name, ignoreCase = true) ||
                (after != beforeHeading && pageKey() != beforeKey)
            if (changed) return mechanism
        }
        return null
    }

    /**
     * Taps one control. The answer names the mechanism, and says whether a
     * page opened or only the control's own state changed, so a switch that
     * flips is not counted as a page and a dead control is not counted at all.
     */
    private fun tapLabel(label: String): String? {
        val beforeKey = pageKey()
        val beforeTree = tree()
        for ((mechanism, tap) in listOf<Pair<String, (String) -> Boolean>>(
            "accessibility click" to ::a11yClick,
            "compose click" to ::composeClick,
            "touch at the node" to ::touchTap,
        )) {
            if (!tap(label)) continue
            settle(1_800)
            if (pageKey() != beforeKey || heading().contains(label, ignoreCase = true)) return mechanism
            if (tree() != beforeTree) return "$mechanism, state changed"
        }
        return null
    }

    /** Back to the page the sweep is on, without leaving the app if it can be helped. */
    private fun back(page: String) {
        automation().executeShellCommand("input keyevent 4").close()
        settle(1_500)
        if (!focusLine().contains(context.packageName)) {
            line("FAILED", "$page: back", "the app left the foreground; focus now: " + focusLine())
            automation().executeShellCommand(
                "am start -n ${context.packageName}/com.music.bitchord.MainActivity",
            ).close()
            settle(6_000)
        }
    }

    /**
     * Every control on the page that has not been tried yet, one at a time,
     * coming back to the page after each so the next one is on screen.
     */
    private fun sweep(page: String, limit: Int = 20) {
        val tried = LinkedHashSet<String>()
        repeat(limit) {
            val next = clickable().firstOrNull { it !in tried && it !in barLabels } ?: return@repeat
            tried += next
            val mechanism = tapLabel(next)
            if (mechanism == null) {
                line("FAILED", "$page: $next", "no tap moved anything; heading: " + heading())
                return@repeat
            }
            val after = heading()
            val opened = !mechanism.endsWith("state changed")
            line(
                "PASS", "$page: $next",
                (if (opened) "opened by " else "responded, no page opened, by ") + mechanism + "; heading now: $after",
            )
            if (opened && after.isNotEmpty() && !after.equals(page, ignoreCase = true)) {
                line("INFO", "$page: $next content", screen().take(14).joinToString(" | "))
                back(page)
            }
        }
    }

    /**
     * A fresh install opens on the welcome page, which is drawn over Home and
     * takes every touch: until it is answered, nothing behind it can be
     * reached and every tap here would land on the welcome instead. Its one
     * field is a local display name for this device, not an account.
     */
    private fun finishOnboarding() {
        val markers = listOf(
            "What should we call you?",
            "Millions of songs",
            "stream on spool",
            "Friends see this when you Listen Together",
        )
        val buttons = listOf(
            "Next", "Continue", "Get started", "Start listening", "Done", "Skip", "Not now", "Maybe later",
        )
        repeat(8) {
            val labels = screen()
            val up = labels.any { label -> markers.any { label.contains(it, ignoreCase = true) } }
            if (!up) return
            if (labels.any { it.contains("What should we call you?", ignoreCase = true) }) {
                val typed = runCatching {
                    compose.onAllNodesWithText("Your name")[0].performTextInput("Joy")
                }.isSuccess || runCatching {
                    compose.onAllNodesWithText("Your name")[0].performClick()
                    settle(800)
                    InstrumentationRegistry.getInstrumentation().sendStringSync("Joy")
                    true
                }.getOrDefault(false)
                settle(1_500)
                line("INFO", "onboarding name", "typed=$typed; on screen: " + screen().take(6).joinToString(" | "))
            }
            val button = buttons.firstOrNull { name -> labels.any { it.equals(name, ignoreCase = true) } }
            if (button == null) {
                line("INFO", "onboarding", "no button to answer; on screen: " + labels.take(12).joinToString(" | "))
                return
            }
            val how = tapLabel(button)
            line("INFO", "onboarding", "$button -> $how; on screen: " + screen().take(10).joinToString(" | "))
            if (how == null) return
            settle(2_500)
        }
    }

    private fun logcat(tag: String): String {
        val descriptor: ParcelFileDescriptor = automation().executeShellCommand("logcat -d -s $tag")
        return descriptor.use { ParcelFileDescriptor.AutoCloseInputStream(it).readBytes().decodeToString() }
    }

    @Test
    fun everyScreenThatDoesNotNeedAnAccount() {
        compose.waitForIdle()
        Thread.sleep(8_000)
        shot("launch")
        dump("launch")
        line("INFO", "launch", "heading=" + heading() +
            " | on screen: " + screen().take(18).joinToString(" | ") + " | focus: " + focusLine())
        finishOnboarding()
        shot("after-onboarding")
        dump("after-onboarding")
        line("INFO", "after onboarding", "heading=" + heading() +
            " | on screen: " + screen().take(14).joinToString(" | ") + " | focus: " + focusLine())

        // Listen: the page the app opens on.
        line("INFO", "Listen tab", "already open; heading=" + heading())
        sweep("Listen")

        // Explore: the mood room.
        val explore = tapTab("Explore")
        if (explore != null) {
            line("PASS", "Explore tab", "opened by $explore; heading=" + heading())
            dump("explore")
            sweep("Explore")
        } else {
            line("FAILED", "Explore tab", "no tap moved the page; heading=" + heading() + " | focus: " + focusLine())
            shot("explore-failed")
        }

        // Radio: the grid this build changed.
        val radio = tapTab("Radio")
        if (radio != null) {
            line("PASS", "Radio tab", "opened by $radio; heading=" + heading())
            dump("radio")
            val labels = screen()
            val mixes = listOf("My Supermix", "Discover Mix", "New Release Mix", "Replay Mix", "Liked Music", "Deep Cuts")
                .filter { name -> labels.any { it.contains(name, ignoreCase = true) } }
            if (mixes.isEmpty()) {
                line(
                    "NOT EXERCISED", "Radio mix tiles",
                    "no mixes without an account; on screen: " + labels.take(12).joinToString(" | "),
                )
            } else {
                mixes.forEach { tile ->
                    val how = tapLabel(tile)
                    if (how != null) line("PASS", "Radio tile: $tile", "opened by $how") else line("FAILED", "Radio tile: $tile", "no tap moved the page")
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
            line("FAILED", "Radio tab", "no tap moved the page; heading=" + heading() + " | focus: " + focusLine())
            shot("radio-failed")
        }

        // Library, then every row inside it.
        val library = tapTab("Library")
        if (library != null) {
            line("PASS", "Library tab", "opened by $library; heading=" + heading())
            dump("library")
            sweep("Library")
            val settings = tapLabel("Settings")
            if (settings != null) {
                line("PASS", "Settings", "opened by $settings; heading=" + heading())
                dump("settings")
                sweep("Settings", limit = 26)
            } else {
                line("NOT FOUND", "Settings", "on screen: " + screen().take(14).joinToString(" | "))
            }
        } else {
            line("FAILED", "Library tab", "no tap moved the page; heading=" + heading() + " | focus: " + focusLine())
            shot("library-failed")
        }

        // Search: type a query and look at the page it produces.
        val search = tapTab("Search")
        if (search != null) {
            line("PASS", "Search tab", "opened by $search; heading=" + heading())
            dump("search")
            runCatching {
                val field = runCatching { compose.onAllNodesWithText("Songs, artists, albums")[0].performClick() }.isSuccess
                settle(1_200)
                line(if (field) "PASS" else "FAILED", "Search field", "tapped; heading=" + heading())
                InstrumentationRegistry.getInstrumentation().sendStringSync("arijit")
                settle(4_000)
                line("PASS", "Search typed", "on screen: " + screen().take(12).joinToString(" | "))
                dump("search-results")
                sweep("Search", limit = 5)
            }.onFailure { line("FAILED", "Search typed", it.toString()) }
        } else {
            line("FAILED", "Search tab", "no tap moved the page; heading=" + heading() + " | focus: " + focusLine())
            shot("search-failed")
        }

        line("INFO", "done", "passed=$passed failed=$failed notFound=$notFound notExercised=$notExercised")
        dump("final")
    }
}
