package com.music.bitchord.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The three journeys the release is compiled for.
 *
 * Cold start, the Home scroll, and opening a detail page: the three things a
 * listener does before anything else, and the three the old hand-written profile
 * could not describe. Everything the recorder sees between [BaselineProfileRule.collect]'s
 * start and end is what the release gets ahead of time, so each journey does the
 * real thing rather than calling into a library directly.
 *
 * Deliberately no assertions about speed. This run exists to record, and a
 * benchmark that also asserts would fail the profile on a loaded CI machine for
 * a reason that has nothing to do with the profile.
 */
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {

    @get:Rule
    val rule = BaselineProfileRule()

    private val packageName = "app.spool.music"

    @Test
    fun homeColdStartScrollAndDetail() = rule.collect(
        packageName = packageName,
        includeInStartupProfile = true,
    ) {
        // 1. Cold start to a drawn Home.
        pressHome()
        startActivityAndWait()

        val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())

        // 2. The Home scroll: the feed's own list, swiped the way a thumb does,
        //    far enough to pass the speed dial, the shelves and their covers.
        device.wait(Until.hasObject(By.scrollable(true)), 5_000)
        val size = device.displayWidth to device.displayHeight
        repeat(4) {
            device.swipe(
                size.first / 2,
                (size.second * 0.75f).toInt(),
                size.first / 2,
                (size.second * 0.25f).toInt(),
                24,
            )
            device.waitForIdle()
        }

        // 3. Open the first thing on the page, which is a detail page from
        //    whichever card is under the thumb after those swipes.
        device.findObject(By.scrollable(true))?.let { list ->
            val bounds = list.visibleBounds
            device.click(bounds.centerX(), bounds.centerY())
            device.waitForIdle()
            device.pressBack()
            device.waitForIdle()
        }
    }
}
