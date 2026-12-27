package com.music.bitchord.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import com.music.bitchord.data.DebugLog
import kotlinx.coroutines.delay

/**
 * A cover that can put something on screen while its full-size copy is still
 * on the way, out of a copy the app already has.
 *
 * Every surface asks Google for the size it draws: a row asks for 160px, a
 * shelf card 480, the player 1200. Those are three different URLs, so the
 * bytes of one never satisfy another — right for quality, wrong for the first
 * second, because a card has nothing to draw until its own copy lands, even
 * when the same cover is already sitting decoded in the image cache from a row
 * or from the last time Home was open. Coil's own `placeholderMemoryCacheKey`
 * cannot bridge the two: a memory-cache key carries the request's size with it
 * (MemoryCacheService.newCacheKey adds `coil#size`), so a key built for one
 * size never matches an entry stored at another.
 *
 * So: the full-size request goes out exactly as before, and only if it is
 * still loading after [SMALL_COPY_AFTER_MS] does [small] join it underneath.
 * That request is **cache-only** — network disabled — so it either paints a
 * copy that is already on the phone or costs nothing at all: no request, no
 * bytes, no failure the listener can see. When the full copy arrives it
 * crossfades over the top and the small one is never asked for again.
 *
 * Nothing changes on a fast connection: the full copy is in long before the
 * timer, so the second request is never made.
 *
 * @param full the cover at the size this surface draws, already sized.
 * @param small the same cover at row size ([com.music.bitchord.data.model.ROW_ART_PX]),
 *   or null where the full copy is already that small or the URL cannot be resized.
 * @param onFullLoaded called when the full-size copy lands, for a surface that
 *   marks the moment (Top Picks' own `LoadMarks.emit`).
 */
@Composable
fun CoverImage(
    full: String?,
    small: String?,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    contentScale: ContentScale = ContentScale.Crop,
    onFullLoaded: (() -> Unit)? = null,
) {
    val context = LocalPlatformContext.current
    // Keyed on the URL, not on the composable's position: a card whose cover
    // changes (a station reshuffled, a shelf reloaded) starts over.
    var loaded by remember(full) { mutableStateOf(false) }
    var standIn by remember(full) { mutableStateOf(false) }
    val smallOnly = remember(small, context) {
        small?.let {
            ImageRequest.Builder(context)
                .data(it)
                // A cache read or nothing: this never fetches. The full-size
                // copy is the request that is allowed to spend bytes.
                .networkCachePolicy(CachePolicy.DISABLED)
                .build()
        }
    }
    // Cover diagnostics: one line per card, from the moment it composes to the
    // moment its bytes land (or fail). See docs/perf/cover-diagnostics.md.
    val diagAt = remember(full) {
        DebugLog.d("CoverDiag", "begin url=${full ?: "none"} small=${small != null}")
        System.nanoTime()
    }
    LaunchedEffect(full) {
        loaded = false
        standIn = false
        if (full == null || smallOnly == null || small == full) return@LaunchedEffect
        delay(SMALL_COPY_AFTER_MS)
        if (!loaded) {
            standIn = true
            DebugLog.d("CoverDiag", "standin ms=${(System.nanoTime() - diagAt) / 1_000_000}")
        }
    }
    Box(modifier) {
        if (standIn && smallOnly != null) {
            AsyncImage(
                model = smallOnly,
                contentDescription = null,
                contentScale = contentScale,
                modifier = Modifier.fillMaxSize(),
            )
        }
        AsyncImage(
            model = full,
            contentDescription = contentDescription,
            contentScale = contentScale,
            onSuccess = {
                loaded = true
                DebugLog.d("CoverDiag", "ok ms=${(System.nanoTime() - diagAt) / 1_000_000}")
                onFullLoaded?.invoke()
            },
            onError = {
                DebugLog.d("CoverDiag", "err ms=${(System.nanoTime() - diagAt) / 1_000_000}")
            },
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/**
 * How long the full-size cover is given before the stored small copy stands
 * in for it.
 *
 * Past the whole 200 ms crossfade, so a cover that is coming anyway (a warm
 * cache, a good connection) never draws twice — a low-res copy flashing up for
 * a frame would read as a glitch — and short enough that a listener on a slow
 * connection is not left looking at a grey box for a second.
 */
private const val SMALL_COPY_AFTER_MS = 250L
