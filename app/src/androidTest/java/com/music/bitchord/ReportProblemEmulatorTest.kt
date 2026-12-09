package com.music.bitchord

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.platform.app.InstrumentationRegistry
import com.music.bitchord.data.CrashPolicy
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.diagnostics.CrashLog
import com.music.bitchord.download.DownloadSession
import java.io.File
import java.io.FileOutputStream
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4

/**
 * Real app on a real emulator, for the Batch A UI review:
 *  1. Settings > search "Report a problem" > the page, normal state
 *  2. The same page with safe mode forced on (three crash times in the window)
 *  3. The Downloads page showing the Repair downloads row
 *  4. The result line after tapping Repair downloads
 * Screenshots land in the app's external files dir and the workflow pulls them.
 */
@RunWith(JUnit4::class)
class ReportProblemEmulatorTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun shot(name: String) {
        runCatching {
            compose.waitForIdle()
            Thread.sleep(800)
            // The instrumentation runs in the app's process, so this bitmap counts
            // against the app's own 192MB heap: gc first, recycle immediately.
            System.gc()
            Thread.sleep(200)
            val bmp: Bitmap? = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
            if (bmp == null) { println("SHOT-SKIP $name (no screenshot)"); return }
            val dir = InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null)
            val out = File(dir, "$name.png")
            FileOutputStream(out).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bmp.recycle()
            System.gc()
            println("SHOT-SAVED ${out.absolutePath} bytes=${out.length()}")
        }.onFailure { println("SHOT-SKIP $name (${it.javaClass.simpleName}: ${it.message})") }
    }

    private fun settle(ms: Long = 1200) { compose.waitForIdle(); Thread.sleep(ms); compose.waitForIdle() }

    private fun textShown(t: String) =
        compose.onAllNodesWithText(t, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun clickRowWithText(t: String) {
        val matcher: SemanticsMatcher = hasClickAction() and hasAnyDescendant(hasText(t, substring = true))
        compose.waitUntil(30_000) {
            compose.onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onAllNodes(matcher, useUnmergedTree = true)[0].performClick()
        settle(1500)
    }

    private fun clickButtonWithDescription(cd: String) {
        val matcher: SemanticsMatcher = hasClickAction() and
            (hasContentDescription(cd) or hasAnyDescendant(hasContentDescription(cd)))
        compose.waitUntil(30_000) {
            compose.onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onAllNodes(matcher, useUnmergedTree = true)[0].performClick()
        settle(1500)
    }

    /**
     * The Settings landing shows only its featured groups until the search
     * field has a query (shows() = section == category || searching), so the
     * Miscellaneous group and its Report a problem row exist only while
     * searching. Open the row the way a person would: type its name.
     */
    private fun openReportProblem() {
        // The query survives leaving the page, so on re-entry the row is
        // already rendered and the placeholder ("Search settings") is gone.
        val row: SemanticsMatcher = hasClickAction() and
            hasAnyDescendant(hasText("Report a problem", substring = true))
        if (compose.onAllNodes(row, useUnmergedTree = true).fetchSemanticsNodes().isEmpty()) {
            compose.waitUntil(10_000) {
                compose.onAllNodes(hasSetTextAction(), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onAllNodes(hasSetTextAction(), useUnmergedTree = true)[0]
                .performTextReplacement("Report a problem")
            settle(1500)
        }
        clickRowWithText("Report a problem")
    }

    @Test
    fun reportProblemAndRepairDownloadsScreens() {
        try {
            runScreens()
        } catch (e: Throwable) {
            runCatching { shot("batchA-failure") }
            throw e
        }
    }

    private fun runScreens() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = ctx.getSharedPreferences("crash_log", Context.MODE_PRIVATE)

        // Clean slate: no crash history, safe mode off, onboarding done.
        prefs.edit().remove("crash_times").commit()
        CrashLog.leaveSafeMode()
        AppSettings.setOnboardingComplete()
        AppSettings.setDiwaliGreetingShown()
        // Cold boot spikes the heap to ~190/192MB at t=5s and settles to ~37MB
        // by t=20s (BootIdle witness, run 48241172880). Screenshots allocate
        // ~10MB in-process, so no shot before the spike passes.
        settle(22000)
        println("STEP boot-settled")
        shot("batchA-0-boot")

        // Force the Home tab through its Listen label, then open Settings
        // through the Home title row's account button, like a person.
        clickButtonWithDescription("Listen")
        settle(1000)
        clickButtonWithDescription("Settings")
        println("STEP settings-open")
        assertTrue("Settings page must be showing", textShown("Search settings"))

        openReportProblem()
        println("STEP report-problem-open")
        compose.waitUntil(10_000) { textShown("Safe mode") && textShown("Copy report") }
        assertTrue("safe mode must read Off in the normal state", textShown("Off"))
        shot("batchA-1-report-problem-normal")

        // Force safe mode: three crash times inside the 15-minute window,
        // then re-init so the safeMode flow re-reads the preferences.
        val now = System.currentTimeMillis()
        prefs.edit().putString("crash_times", CrashPolicy.encode(listOf(now - 2000, now - 1000, now))).commit()
        CrashLog.init(ctx)
        assertTrue("CrashLog must report safe mode after 3 recent crashes", CrashLog.isSafeMode)

        // Leave and re-enter so the page rebuilds its report text too.
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        settle(1500)
        openReportProblem()
        println("STEP report-problem-safe")
        compose.waitUntil(10_000) { textShown("Leave safe mode") }
        assertTrue("safe mode must read On", textShown("On"))
        shot("batchA-2-report-problem-safe-mode")

        // Leave safe mode again so nothing downstream inherits it.
        CrashLog.leaveSafeMode()
        prefs.edit().remove("crash_times").commit()

        // Back to the Settings landing (the bottom bar is visible there).
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        settle(1500)

        // The top-bar download button only exists while there is a download
        // batch to report on, so seed one finished track first (public session
        // API, no network), then go Home and open the page like a person.
        compose.runOnUiThread {
            DownloadSession.queued(Song("batchaseed0", "Afterglow", "Fading Lights", null))
            DownloadSession.done("batchaseed0")
        }
        clickButtonWithDescription("Listen")
        settle(1000)
        clickButtonWithDescription("Downloads · finished")
        println("STEP downloads-open")
        compose.waitUntil(10_000) { textShown("Repair downloads") }
        shot("batchA-3-downloads-repair-row")

        // Tap Repair downloads and capture the line it reports.
        clickRowWithText("Repair downloads")
        compose.waitUntil(30_000) { textShown("Re-linked") || textShown("Could not check") }
        settle(1000)
        shot("batchA-4-repair-result")

        assertTrue("the repair result line must be showing", textShown("Re-linked") || textShown("Could not check"))
        DownloadSession.clear()
    }
}
