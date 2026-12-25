package com.music.bitchord

import com.music.bitchord.data.AppUpdateChecker
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * The live channel, not a fixture: what the published `/releases/latest` actually
 * offers a phone that is running the build before it.
 *
 * The unit tests above prove the comparison. This proves the thing they cannot:
 * that the release GitHub resolves to today is one the client accepts, carries an
 * APK with a real digest, and is newer than the build already installed. The bug
 * that prompted it was invisible to every fixture, because every fixture agreed
 * with the code.
 *
 * Off by default, because a suite that reaches the network fails when the network
 * is down and that is not a fact about this app. Enabled with
 * -Dspool.liveUpdateCheck=true, which CI passes when asked to prove the channel.
 */
class AppUpdateLiveChannelTest {
    private val latestUrl = "https://api.github.com/repos/JoyalGeorge2006/spool/releases/latest"

    private fun fetch(): JsonObject {
        val connection = URL(latestUrl).openConnection() as HttpURLConnection
        connection.setRequestProperty("Accept", "application/vnd.github+json")
        connection.setRequestProperty("User-Agent", "spool-update-channel-test")
        connection.connectTimeout = 15_000
        connection.readTimeout = 15_000
        return Json.parseToJsonElement(connection.inputStream.bufferedReader().readText()) as JsonObject
    }

    @Test
    fun thePublishedReleaseIsOfferedToAPhoneOnTheBuildBeforeIt() {
        assumeTrue(
            "live update check is off; pass -Dspool.liveUpdateCheck=true to run it",
            System.getProperty("spool.liveUpdateCheck") == "true",
        )
        val release = fetch()
        assertTrue(
            "the client refuses a draft before it looks at anything else",
            release["draft"]?.jsonPrimitive?.contentOrNull != "true",
        )
        assertTrue(
            "the client refuses a prerelease before it looks at anything else",
            release["prerelease"]?.jsonPrimitive?.contentOrNull != "true",
        )
        val tag = release["tag_name"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val latest = tag.removePrefix("v")
        val installed = "2.1.17-beta7.15"
        assertTrue(
            "the published release ($tag) must be offered to a phone on $installed",
            AppUpdateChecker.isNewer(latest, installed),
        )
        val assets = release["assets"]!!.jsonArray.map { it as JsonObject }
        val apk = assets.firstOrNull {
            it["name"]?.jsonPrimitive?.contentOrNull?.endsWith(".apk") == true
        }
        assertTrue("the published release carries an APK", apk != null)
        val digest = apk!!["digest"]?.jsonPrimitive?.contentOrNull?.removePrefix("sha256:")
        assertTrue(
            "the APK asset carries a sha256 the client can check",
            digest != null && Regex("[a-fA-F0-9]{64}").matches(digest),
        )
    }
}
