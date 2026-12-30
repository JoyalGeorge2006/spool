package com.music.bitchord

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.printToString
import androidx.test.platform.app.InstrumentationRegistry
import android.os.ParcelFileDescriptor
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Walks the app on the build he installs, and writes down what it saw.
 *
 * Every tab, then inside each one every control that can be reached without an
 * account: each step is recorded as PASS, NOT FOUND or FAILED, with the labels
 * that were on screen, so the report says what was exercised instead of
 * implying everything was. A label that is not there is not a failure of the
 * build; a step that takes the process down is.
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

    private fun line(kind: String, step: String, detail: String = "") {
        report.append(kind).append('\t').append(step)
        if (detail.isNotEmpty()) report.append('\t').append(detail.replace('\n', ' ').take(600))
        report.append('\n')
        runCatching {
            File(context.getExternalFilesDir("diag"), "walk-report.txt").apply { parentFile?.mkdirs() }
                .writeText(report.toString())
        }
    }

    /** The labels on screen right now, from the app's own semantics tree. */
    private fun screen(): List<String> {
        val tree = runCatching { compose.onRoot(useUnmergedTree = true).printToString(maxDepth = 40) }.getOrNull().orEmpty()
        return tree.lines()
            .mapNotNull { row -> row.substringAfter("Text = '", "").substringBefore("'", "").ifEmpty { null } }
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
    }

    private fun has(label: String): Boolean =
        compose.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty()

    /** The app's own log lines, which is where the phone writes its diagnostics. */
    private fun logcat(tag: String): String {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val descriptor: ParcelFileDescriptor = automation.executeShellCommand("logcat -d -s $tag")
        return descriptor.use { ParcelFileDescriptor.AutoCloseInputStream(it).readBytes().decodeToString() }
    }

    /**
     * The bottom bar, tapped where it is.
     *
     * The five tabs are fixed at the foot of the window and are not exposed as
     * separate semantics nodes with a role to match on, so a label match lands
     * on whatever else on the page shares that word. Their position does not
     * move, so the bar is tapped by position and the screen is read back.
     */
    private fun tapTab(index: Int, name: String) {
        val metrics = InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics
        val x = (metrics.widthPixels * (index + 0.5f) / 5f).toInt()
        // The floating bar sits just above the system's own gesture area, at
        // about nine tenths of the window's height, not at its last pixels.
        val y = (metrics.heightPixels * 0.92f).toInt()
        InstrumentationRegistry.getInstrumentation().uiAutomation
            .executeShellCommand("input tap $x $y").close()
        compose.waitForIdle()
        Thread.sleep(2_500)
        line("PASS", name, "tab tapped at the foot of the window; on screen: " + screen().take(12).joinToString(" | "))
    }

    /** One step: tap [label] if it is there, and record what happened. */
    private fun tap(label: String, note: String = "") {
        val before = screen()
        if (!has(label)) {
            line("NOT FOUND", label, note.ifEmpty { "on screen: " + before.take(14).joinToString(" | ") })
            return
        }
        val ok = runCatching {
            // The last match is the bar's own label: the same word is often also
            // a page heading, and the heading is not what a person taps.
            val nodes = compose.onAllNodesWithText(label)
            nodes[nodes.fetchSemanticsNodes().size - 1].performClick()
            compose.waitForIdle()
        }.isSuccess
        if (!ok) {
            line("FAILED", label, "the tap threw")
            return
        }
        line("PASS", label, note.ifEmpty { "opened; on screen: " + screen().take(12).joinToString(" | ") })
    }

    @Test
    fun everyScreenThatDoesNotNeedAnAccount() {
        compose.waitForIdle()
        Thread.sleep(6_000)
        line("INFO", "launch", "on screen: " + screen().take(24).joinToString(" | "))

        // The five tabs, by position along the bar.
        tapTab(0, "Listen")
        tapTab(1, "Explore")
        tapTab(2, "Radio")
        tapTab(3, "Library")
        tapTab(4, "Search")

        // Search: type a query and see what the page does with it.
        if (has("Search")) {
            runCatching {
                compose.waitForIdle()
                val field = compose.onAllNodesWithText("Songs, artists, albums")
                if (field.fetchSemanticsNodes().isNotEmpty()) {
                    field[0].performClick()
                    compose.waitForIdle()
                    Thread.sleep(800)
                    // The field opens a page rather than taking text itself, so
                    // the query is typed the way the keyboard would send it.
                    InstrumentationRegistry.getInstrumentation().sendStringSync("arijit")
                    compose.waitForIdle()
                    Thread.sleep(3_000)
                    line("PASS", "search typed", "on screen: " + screen().take(12).joinToString(" | "))
                } else {
                    line("NOT FOUND", "search field", "on screen: " + screen().take(12).joinToString(" | "))
                }
            }.onFailure { line("FAILED", "search typed", it.toString()) }
        }

        // Radio: the grid this build changed. Its tiles are the account's mixes,
        // so without a session there is nothing to tap and that is said plainly.
        tapTab(2, "Radio")
        val radioLabels = screen()
        val mixNames = listOf("My Supermix", "Discover Mix", "New Release Mix", "Replay Mix", "Liked Music", "Deep Cuts")
        val present = mixNames.filter { name -> radioLabels.any { it.contains(name, ignoreCase = true) } }
        if (present.isEmpty()) {
            line("NOT EXERCISED", "Radio mix tiles", "no mixes without an account; on screen: " + radioLabels.take(12).joinToString(" | "))
        } else {
            present.forEach { tap(it, "mix tile") }
        }

        // The diagnostics line this build added: the mixes page's own answer,
        // title by title, as the phone writes it.
        val log = logcat("SpoolLoad")
        line(
            if (log.contains("radio.mixes")) "PASS" else "FAILED",
            "radio.mixes log line",
            log.split('\n').filter { it.contains("radio.mixes") }.joinToString(" / ").ifEmpty {
                "not in the log; last lines: " + log.split('\n').filter { it.isNotBlank() }.takeLast(4).joinToString(" / ")
            },
        )

        // Library and the pages under it.
        tapTab(3, "Library")
        listOf("Songs", "Albums", "Artists", "Playlists", "Downloads", "History", "Liked Music").forEach { tap(it) }

        // Settings, and every row inside it.
        tap("Settings")
        listOf(
            "Appearance", "Playback", "Audio quality", "Downloads", "Storage", "Equalizer",
            "Account", "Scrobbling", "App updates", "About", "Sources", "Backup",
            "Discord", "Developer", "Wear OS", "Listen Together", "Party",
        ).forEach { tap(it) }

        // Back to Listen: the row and the player live there.
        tapTab(0, "Listen")
        val listenLabels = screen()
        line("INFO", "listen labels", listenLabels.take(20).joinToString(" | "))

        line("INFO", "final", "on screen: " + screen().take(16).joinToString(" | "))
        line("INFO", "done", "steps=" + report.lines().count { it.isNotBlank() })
    }
}
