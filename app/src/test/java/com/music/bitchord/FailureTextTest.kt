package com.music.bitchord

import com.music.bitchord.ui.failureTextRes
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * What a failed request says on screen.
 *
 * The defect these cover: a socket timeout printed its own message, URL and
 * all, in place of the shelves. The mapping returns a resource id, so the
 * exception's text has nowhere to go - these assert which sentence each
 * failure earns, and the first one is the exact message from his screenshot.
 */
class FailureTextTest {

    @Test
    fun theMessageFromHisScreenshotGetsPlainWords() {
        val message = "Socket timeout has expired " +
            "[url=https://music.youtube.com/youtubei/v1/browse?prettyPrint=false&hl=en, " +
            "socket_timeout=20000] ms"

        assertEquals(R.string.something_went_wrong, failureTextRes(message, online = true))
    }

    @Test
    fun aTimeoutWhileOfflineIsTheConnection() {
        assertEquals(
            R.string.no_internet_connection,
            failureTextRes("Unable to resolve host \"music.youtube.com\"", online = false),
        )
    }

    @Test
    fun aRejectedRequestSaysSo() {
        assertEquals(
            R.string.youtube_request_rejected,
            failureTextRes("HTTP 401 Unauthorized", online = true),
        )
    }

    @Test
    fun anythingElseIsStillPlainWords() {
        assertEquals(
            R.string.something_went_wrong,
            failureTextRes("java.lang.IllegalStateException: boom", online = true),
        )
        assertEquals(R.string.something_went_wrong, failureTextRes(null, online = true))
    }
}
