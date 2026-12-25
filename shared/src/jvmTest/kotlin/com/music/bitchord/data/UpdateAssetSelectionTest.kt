package com.music.bitchord.data

import com.music.bitchord.data.UpdateAssetSelection.Asset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Which release asset a device is offered.
 *
 * The cases are the names this repository has actually published, not invented
 * ones: the failure this guards against is a release whose files none of these
 * shapes match, which leaves every phone unable to update and nothing red.
 */
class UpdateAssetSelectionTest {

    private fun select(vararg names: String, abis: List<String> = listOf("arm64-v8a", "armeabi-v7a")) =
        UpdateAssetSelection.select(
            names.map { Asset(it, "https://github.com/JoyalGeorge2006/spool/releases/download/v99/$it", "uploaded") },
            "spool.apk",
            "spool-",
            abis,
        )

    @Test fun theDecemberNamesAreReadable() {
        val chosen = select("Spool-2.1.17-beta7.16-arm64-v8a.apk", "Spool-2.1.17-beta7.16-universal.apk")
        assertTrue(chosen!!.endsWith("/Spool-2.1.17-beta7.16-arm64-v8a.apk"), chosen)
    }

    @Test fun aUniversalOnlyReleaseIsStillOffered() {
        assertTrue(select("Spool-2.1.17-beta7.16-universal.apk")!!.endsWith("-universal.apk"))
        assertTrue(select("spool-v99.0.0.apk")!!.endsWith("spool-v99.0.0.apk"))
    }

    @Test fun theDeviceArchitectureComesBeforeThePlainName() {
        val names = arrayOf("spool.apk", "spool-v99.0.0_arm64-v8a.apk", "spool-v99.0.0_armeabi-v7a.apk")
        assertTrue(select(*names, abis = listOf("arm64-v8a", "armeabi-v7a"))!!.endsWith("_arm64-v8a.apk"))
        assertTrue(select(*names, abis = listOf("armeabi-v7a"))!!.endsWith("_armeabi-v7a.apk"))
    }

    @Test fun aThirtyTwoBitPhoneIsNeverHandedTheArm64Build() {
        val chosen = select("spool.apk", "spool-v99.0.0_armeabi-v7a.apk", abis = listOf("armeabi-v7a"))
        assertTrue(chosen!!.endsWith("_armeabi-v7a.apk"), chosen)
    }

    @Test fun thePlainNameIsUsedWhenItIsAllThereIs() {
        assertTrue(select("spool.apk")!!.endsWith("/spool.apk"))
    }

    @Test fun theOtherAppsFilesAreNeverSelected() {
        assertNull(select("spool-tv.apk", "spool-wear.apk", "spool-tv-v99.0.0.apk"))
    }

    @Test fun anAmbiguousNameFailsClosed() {
        assertNull(select("spool.apk", "spool.apk"))
        assertNull(select("spool-v99.0.0_arm64-v8a.apk", "Spool-99.0.0-arm64-v8a.apk"))
    }

    @Test fun anUnuploadedAssetIsIgnored() {
        val assets = listOf(Asset("spool.apk", "https://github.com/x/y", "new"))
        assertNull(UpdateAssetSelection.select(assets, "spool.apk", "spool-", listOf("arm64-v8a")))
    }

    @Test fun aUrlThatIsNotThereIsNotASelection() {
        val assets = listOf(Asset("spool.apk", "", "uploaded"))
        assertNull(UpdateAssetSelection.select(assets, "spool.apk", "spool-", listOf("arm64-v8a")))
    }

    @Test fun theTvAppReadsItsOwnPrefixOnly() {
        val assets = listOf(
            Asset("spool.apk", "https://github.com/a/b", "uploaded"),
            Asset("spool-tv.apk", "https://github.com/c/d", "uploaded"),
        )
        assertEquals("https://github.com/c/d",
            UpdateAssetSelection.select(assets, "spool-tv.apk", "BitChordTV-", listOf("arm64-v8a")))
    }
}
