package com.music.bitchord

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.music.bitchord.data.settings.AppSettings
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4

/**
 * Memory witness for the Batch A pixel run: launches the app, then idles 35s
 * writing the heap every 5s. No screenshots, no navigation. If the app OOMs
 * here, the boot itself blows the emulator's 192MB heap; if it survives, the
 * pixel test's own bitmaps are the straw and stay recycled.
 */
@RunWith(JUnit4::class)
class BootIdleEmulatorTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun bootAndIdle() {
        val dir = InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null)
        val out = File(dir, "boot-memory.txt")
        fun line(s: String) {
            runCatching { out.appendText(s + "\n") }
            println("BOOTMEM $s")
        }
        AppSettings.setOnboardingComplete()
        AppSettings.setDiwaliGreetingShown()
        val rt = Runtime.getRuntime()
        for (i in 1..7) {
            Thread.sleep(5000)
            line("t=${i * 5}s heapUsedMB=${(rt.totalMemory() - rt.freeMemory()) / 1048576} heapMaxMB=${rt.maxMemory() / 1048576}")
        }
    }
}
