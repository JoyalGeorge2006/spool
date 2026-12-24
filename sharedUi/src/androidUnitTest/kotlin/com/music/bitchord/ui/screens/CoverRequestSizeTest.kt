package com.music.bitchord.ui.screens

import com.music.bitchord.data.model.COVER_PX_STEPS
import kotlin.test.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * What a surface asks the catalogue for.
 *
 * Every distinct pixel count is a distinct URL and a distinct download, so a
 * surface asks at a step: a cover fetched for one surface is then the cover the
 * next one draws. A collage cell used to ask at its own width, which made a
 * 101px cell and a 108px cell two downloads of the same picture.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CoverRequestSizeTest {
    @Test fun aSurfaceAsksAtAStepThatCoversWhatItDraws() {
        for (drawn in listOf(64, 100, 101, 108, 180, 240, 241, 360, 361, 480, 481, 720, 900)) {
            val asked = requestPxFor(drawn)
            assertTrue(asked >= drawn, "asked for $asked for a surface that draws $drawn")
            assertTrue(asked in COVER_PX_STEPS.toList(), "asked for $asked, which is not a step")
        }
    }

    @Test fun twoNearbySurfacesAskForTheSamePicture() {
        assertEquals(requestPxFor(101), requestPxFor(108))
        assertEquals(requestPxFor(240), requestPxFor(200))
    }

    @Test fun theStepIsNeverSmallerThanWhatIsDrawn() {
        for (drawn in 64..1200 step 37) {
            assertTrue(requestPxFor(drawn) >= drawn, "step undersized at $drawn")
        }
    }
}
