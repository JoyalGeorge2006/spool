package com.music.bitchord.diagnostics

import android.content.Context
import com.music.bitchord.auth.BrowserSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

/**
 * The one part of the app's storage nobody could reach from inside it.
 *
 * The in-app browser's Chromium profile sits at `dataDir/app_webview`: the
 * cookie jar the YouTube sign-in lives in, each site's local storage, and the
 * HTTP cache. Nothing in Settings could see it, let alone clear it, and unlike
 * every other folder it has no ceiling of its own, so it grows for as long as
 * the app is used and only the system's "clear storage" would take it back.
 *
 * Two rules decide what this is allowed to touch.
 *
 * The jar is shared: Discord and Last.fm sign in through the same in-app
 * browser, so a blanket `removeAllCookies` would sign the listener out of three
 * things to free a cache. Clearing therefore goes through
 * [BrowserSession.clearGoogleCookies], which expires Google's cookies by name
 * and drops Google's origins from WebStorage, and leaves the others alone.
 *
 * And nothing here runs on its own. There is no timer, no launch path and no
 * threshold: the only caller is the row that asks first.
 */
object WebViewData {

    /** Bytes the browser profile holds, as a person would add them up. */
    fun sizeBytes(context: Context): Long {
        val app = context.applicationContext
        val dataDir = runCatching { File(app.applicationInfo.dataDir) }.getOrNull() ?: return 0L
        val profile = File(dataDir, "app_webview")
        // The whole browser profile: cookies, local storage, caches.
        val profileBytes = if (profile.isDirectory) {
            runCatching { profile.walkTopDown().filter { it.isFile }.sumOf { it.length() } }
                .getOrDefault(0L)
        } else 0L
        // Older providers kept the cookie store beside the app's own databases.
        val legacy = File(dataDir, "databases")
        val legacyBytes = if (legacy.isDirectory) {
            runCatching {
                legacy.walkTopDown()
                    .filter { it.isFile && it.name.startsWith("webview") }
                    .sumOf { it.length() }
            }.getOrDefault(0L)
        } else 0L
        return profileBytes + legacyBytes
    }

    /**
     * Clears the YouTube sign-in's browser data and answers what that freed.
     *
     * The cookies and Google's local storage go through the browser's own APIs,
     * on the main thread, because that is the only thread they answer on. The
     * HTTP cache is deleted as files: it is a cache, every site shares it, and
     * losing it costs a re-download and nothing else. The cookie store writes
     * its deletion out on its own thread, hence the pause before the second
     * measurement, so the number reported is the space actually back.
     */
    suspend fun clear(context: Context): Long {
        val app = context.applicationContext
        val before = sizeBytes(app)
        withContext(Dispatchers.Main) {
            runCatching { BrowserSession.clearGoogleCookies() }
        }
        withContext(Dispatchers.IO) {
            cacheDirectories(app).forEach { dir -> runCatching { dir.deleteRecursively() } }
        }
        delay(400)
        val after = sizeBytes(app)
        return (before - after).coerceAtLeast(0L)
    }

    /** The browser profile's cache folders, and nothing that holds a login. */
    private fun cacheDirectories(context: Context): List<File> {
        val dataDir = runCatching { File(context.applicationInfo.dataDir) }.getOrNull() ?: return emptyList()
        val profile = File(dataDir, "app_webview")
        return listOf(
            File(profile, "Default/HTTP Cache"),
            File(profile, "Default/Code Cache"),
            File(profile, "Default/GPUCache"),
            File(profile, "Default/Service Worker/CacheStorage"),
        )
    }
}
