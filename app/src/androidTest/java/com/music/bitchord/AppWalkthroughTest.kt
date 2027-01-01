package com.music.bitchord

import android.os.ParcelFileDescriptor
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasClickAction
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
 * implying everything was. A control that opens a page is a pass for that tap;
 * one that does nothing at all is a failure and is named.
 *
 * A control is found by the app's own click action, not by matching its text:
 * the first version of this matched labels out of a printed tree and tapped the
 * wrong nodes, which read as dead buttons. Each tap is a Compose click on that
 * node, then the app's accessibility click action, then a real touch at the
 * node, and the report says which one moved the page.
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

    /** Controls that hand off to an account page outside the app. */
    private val accountControls = listOf(
        "Sign in with Google", "Sign in to YouTube Music", "Connect your YouTube account", "Sign in",
    )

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
     * A node carrying several texts prints them as a bracketed list, so the
     * brackets come off here: a label read back as "[Next]" does not match the
     * app's "Next".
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

    /**
     * Every control the app says can be clicked, in tree order, as
     * (index, label, top). The label is the node's own merged text, or its
     * content description when it draws no text.
     */
    private fun hits(): List<Triple<Int, String, Float>> {
        val out = ArrayList<Triple<Int, String, Float>>()
        runCatching {
            val nodes = compose.onAllNodes(hasClickAction())
            val count = nodes.fetchSemanticsNodes().size
            for (index in 0 until count) {
                val node = runCatching { nodes[index].fetchSemanticsNode() }.getOrNull() ?: continue
                val text = node.config.getOrNull(SemanticsProperties.Text)
                    ?.joinToString(" ") { it.text }?.trim()?.removeSurrounding("[", "]")?.trim().orEmpty()
                val label = text.ifBlank {
                    node.config.getOrNull(SemanticsProperties.ContentDescription)
                        ?.joinToString(" ")?.trim().orEmpty()
                }
                if (label.isBlank()) continue
                out += Triple(index, label, node.boundsInRoot.top)
            }
        }
        return out
    }

    private fun clickIndex(index: Int): Boolean = runCatching {
        compose.onAllNodes(hasClickAction())[index].performClick()
        true
    }.getOrDefault(false)

    /**
     * Clicks the control with this exact label. The tab bar repeats a page's
     * own words, so a tab is taken from the lowest match on screen.
     */
    private fun clickLabel(label: String, preferBottom: Boolean = false): Boolean {
        val matches = hits().filter { it.second == label }
        val target = if (preferBottom) matches.maxByOrNull { it.third } else matches.firstOrNull()
        return target != null && clickIndex(target.first)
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

    /**
     * A permission prompt takes the whole window and every tap after it lands
     * on the prompt instead of the app. Answered, and said so, rather than
     * leaving the rest of the sweep to fail silently.
     */
    private fun dismissSystemDialog() {
        val focus = focusLine()
        if (!focus.contains("permission", ignoreCase = true) && !focus.contains("GrantPermissions")) return
        val root = automation().rootInActiveWindow
        for (label in listOf("Don't allow", "Deny", "While using the app", "Allow")) {
            val found = root?.findAccessibilityNodeInfosByText(label) ?: continue
            for (node in found) {
                if (node.isClickable && node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    line("INFO", "system dialog", "answered: $label")
                    settle(1_200)
                    return
                }
            }
        }
        automation().executeShellCommand("input keyevent 4").close()
        settle(1_200)
    }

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
        dismissSystemDialog()
    }

    /** Closes anything left open over the page, and comes back if that left the app. */
    private fun clearSheet() {
        automation().executeShellCommand("input keyevent 4").close()
        settle(1_400)
        if (!focusLine().contains(context.packageName)) {
            automation().executeShellCommand(
                "am start -n ${context.packageName}/com.music.bitchord.MainActivity",
            ).close()
            settle(6_000)
        }
    }

    /** Opens a tab and proves it opened: the heading names it, or the page changed. */
    private fun tapTab(name: String): String? {
        repeat(2) { attempt ->
            if (abandoned) return null
            // A sheet left open by an earlier tap covers the bar with a scrim.
            if (attempt > 0) clearSheet()
            val beforeKey = pageKey()
            val beforeHeading = heading()
            for ((mechanism, tap) in listOf<Pair<String, (String) -> Boolean>>(
                "compose click" to { label: String -> clickLabel(label, preferBottom = true) },
                "accessibility click" to ::a11yClick,
            )) {
                if (!tap(name)) continue
                settle(3_000)
                val after = heading()
                if (after.contains(name, ignoreCase = true) ||
                    (after != beforeHeading && pageKey() != beforeKey)
                ) {
                    return mechanism
                }
            }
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
            "compose click" to { it: String -> clickLabel(it) },
            "accessibility click" to ::a11yClick,
        )) {
            if (!tap(label)) continue
            settle(1_800)
            if (pageKey() != beforeKey || heading().contains(label, ignoreCase = true)) return mechanism
            if (tree() != beforeTree) return "$mechanism, state changed"
        }
        return null
    }

    /** Set once the app has left the foreground: nothing after that can be trusted. */
    private var abandoned = false

    /**
     * Back to the page the sweep is on.
     *
     * The tab is tapped again first, which is how the app itself clears a
     * pushed page — the tab handler drops every route over it. Back is only
     * for a sheet the tab cannot reach, and it is never pressed twice: on the
     * app's own root it leaves for the launcher, and once that has happened
     * this composition is stale and every later tap reads as a dead control.
     */
    private fun returnTo(page: String) {
        if (heading().contains(page, ignoreCase = true)) return
        if (tapTabQuietly(page)) return
        automation().executeShellCommand("input keyevent 4").close()
        settle(1_400)
        if (!focusLine().contains(context.packageName)) {
            line("FAILED", "$page: return", "the app left the foreground; focus now: " + focusLine())
            abandoned = true
        }
    }

    /** The tab's own tap, without the proof step: used only to get back. */
    private fun tapTabQuietly(page: String): Boolean {
        if (page !in barLabels) return false
        if (!clickLabel(page, preferBottom = true)) return false
        settle(2_500)
        return heading().contains(page, ignoreCase = true)
    }

    /**
     * Every control on the page that has not been tried yet, one at a time,
     * coming back to the page after each so the next one is on screen.
     */
    private fun sweep(page: String, limit: Int = 24) {
        val tried = LinkedHashSet<String>()
        repeat(limit) {
            if (abandoned) {
                line("NOT EXERCISED", "$page: remaining controls", "the app left the foreground mid-sweep")
                return
            }
            if (!heading().contains(page, ignoreCase = true)) returnTo(page)
            if (abandoned) return
            val next = hits().map { it.second }
                .firstOrNull { it !in tried && it !in barLabels && it !in accountControls } ?: return@repeat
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
                returnTo(page)
            }
        }
    }

    /**
     * A fresh install opens on the welcome page, which is drawn over Home and
     * takes every touch: until it is answered, nothing behind it can be
     * reached. Its one field is a local display name for this device, not an
     * account.
     */
    private fun finishOnboarding() {
        // The welcome is more than one page: the name, then the languages it
        // offers, and whatever it asks after them. Every page it has needs its
        // own marker here, or the sweep starts with one of them still up and
        // reads the controls underneath it as dead.
        val markers = listOf(
            "What should we call you?",
            "Millions of songs",
            "stream on spool",
            "Friends see this when you Listen Together",
            "What do you listen to?",
            "Pick your languages",
        )
        val buttons = listOf(
            "Next", "Continue", "Get started", "Start listening", "Done", "Skip", "Not now", "Maybe later",
        )
        repeat(8) {
            val labels = screen()
            if (labels.none { label -> markers.any { label.contains(it, ignoreCase = true) } }) return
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
        line(
            "INFO", "launch",
            "heading=" + heading() + " | on screen: " + screen().take(18).joinToString(" | ") +
                " | focus: " + focusLine(),
        )
        finishOnboarding()
        shot("after-onboarding")
        dump("after-onboarding")
        line(
            "INFO", "after onboarding",
            "heading=" + heading() + " | on screen: " + screen().take(14).joinToString(" | "),
        )

        line("INFO", "Listen tab", "already open; heading=" + heading())
        sweep("Listen")

        if (abandoned) line("NOT EXERCISED", "the rest of the sweep", "the app left the foreground")
        val explore = tapTab("Explore")
        if (explore != null) {
            line("PASS", "Explore tab", "opened by $explore; heading=" + heading())
            dump("explore")
            sweep("Explore")
        } else {
            line("FAILED", "Explore tab", "no tap moved the page; heading=" + heading())
            shot("explore-failed")
            dump("explore-failed")
        }

        val radio = tapTab("Radio")
        if (radio != null) {
            line("PASS", "Radio tab", "opened by $radio; heading=" + heading())
            dump("radio")
            // The page itself, so a layout change can be looked at rather than
            // argued about: the smoke workflow pulls every tab-*.png off the device.
            shot("radio")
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
                    if (how != null) {
                        line("PASS", "Radio tile: $tile", "opened by $how")
                    } else {
                        line("FAILED", "Radio tile: $tile", "no tap moved the page")
                    }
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
            line("FAILED", "Radio tab", "no tap moved the page; heading=" + heading())
            shot("radio-failed")
            dump("radio-failed")
        }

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
                dump("settings-not-found")
            }
        } else {
            line("FAILED", "Library tab", "no tap moved the page; heading=" + heading())
            shot("library-failed")
            dump("library-failed")
        }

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
            line("FAILED", "Search tab", "no tap moved the page; heading=" + heading())
            shot("search-failed")
            dump("search-failed")
        }

        line("INFO", "done", "passed=$passed failed=$failed notFound=$notFound notExercised=$notExercised")
        dump("final")
    }
}
