package com.music.bitchord.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * The selector, run over the release this repository has actually published.
 *
 * The release workflow passes the published release in with
 * `-Pspool.releaseJson=...`; without that property this does nothing, so an
 * ordinary test run never depends on the network. It exists because the failure
 * that shipped twice was a release whose file names none of the selector's
 * shapes matched: every phone was offered nothing and nothing went red. A
 * fixture cannot catch that, only the real asset list can.
 */
class PublishedReleaseAssetTest {

    @Test fun thePublishedReleaseOffersPhonesAnApk() {
        val path = System.getProperty("spool.releaseJson").orEmpty()
        if (path.isBlank()) return
        val release = Json.parseToJsonElement(File(path).readText()).jsonObject
        val tag = release["tag_name"]?.jsonPrimitive?.contentOrNull ?: "the release"
        val assets = release["assets"]?.jsonArray?.mapNotNull { it as? JsonObject }?.map {
            UpdateAssetSelection.Asset(
                name = it["name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                url = it["browser_download_url"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                state = it["state"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            )
        }.orEmpty()
        val names = assets.map { it.name }
        assertTrue(assets.isNotEmpty(), "$tag has no assets at all")

        val arm64 = UpdateAssetSelection.select(assets, "spool.apk", "spool-", listOf("arm64-v8a", "armeabi-v7a"))
        assertNotNull(arm64, "$tag offers an arm64 phone no APK: $names")

        val arm32 = UpdateAssetSelection.select(assets, "spool.apk", "spool-", listOf("armeabi-v7a"))
        assertNotNull(arm32, "$tag offers a 32-bit phone no APK: $names")
        assertFalse(arm32.endsWith("arm64-v8a.apk"), "$tag hands a 32-bit phone the arm64 build: $names")
    }
}
