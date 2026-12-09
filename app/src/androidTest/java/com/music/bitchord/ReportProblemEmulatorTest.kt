package com.music.bitchord

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import com.music.bitchord.data.CrashPolicy
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.diagnostics.CrashLog
import java.io.File
import java.io.FileOutputStream
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4

/**
 * Real app on a real emulator, for the Batch A UI review:
 *  1. Settings > Miscellaneous > Report a problem, normal state
 *  2. The same page with safe mode forced on (three crash times in the window)
 *  3. The Downloads page showing the Repair downloads row
 *  4. The result line after tapping Repair downloads
 * Screenshots land in the app's external files dir and the workflow pulls them.
 */
@RunWith(JUnit4::class)
class ReportProblemEmulatorTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun shot(name: String) {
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
        settle(2500)
        shot("batchA-0-boot")

        // Force the Home tab through its Listen label, then open Settings
        // through the Home title row's account button, like a person.
        clickButtonWithDescription("Listen")
        settle(1000)
        clickButtonWithDescription("Settings")
        assertTrue("Settings page must be showing", textShown("Miscellaneous"))

        // Settings landing -> Miscellaneous section -> Report a problem.
        clickRowWithText("Miscellaneous")
        clickRowWithText("Report a problem")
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
        clickRowWithText("Report a problem")
        compose.waitUntil(10_000) { textShown("Leave safe mode") }
        assertTrue("safe mode must read On", textShown("On"))
        shot("batchA-2-report-problem-safe-mode")

        // Leave safe mode again so nothing downstream inherits it.
        CrashLog.leaveSafeMode()
        prefs.edit().remove("crash_times").commit()

        // Downloads page through the top-bar download button.
        clickButtonWithDescription("Downloads · finished")
        compose.waitUntil(10_000) { textShown("Repair downloads") }
        shot("batchA-3-downloads-repair-row")

        // Tap Repair downloads and capture the line it reports.
        clickRowWithText("Repair downloads")
        compose.waitUntil(30_000) { textShown("Re-linked") || textShown("Could not check") }
        settle(1000)
        shot("batchA-4-repair-result")

        assertTrue("the repair result line must be showing", textShown("Re-linked") || textShown("Could not check"))
    }
}
