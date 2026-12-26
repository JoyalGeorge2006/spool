package com.music.bitchord.ui.player

import android.content.Context
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import com.music.bitchord.data.model.PLAYER_ART_PX
import com.music.bitchord.data.model.artworkAt
import com.music.bitchord.perf.PerfTrace

/**
 * The player's cover, fetched before the player is opened.
 *
 * The sleeve asks for a different copy of the cover than every list does: the
 * size is part of the URL (see [artworkAt]), so the player wants `w1200-h1200`
 * where the mini bar and the rows want `w160` or `w480`. That is not a larger
 * decode of something already on disk — it is a URL nothing has ever fetched,
 * which made the full-screen cover a cold network request every time the
 * player opened, however long the song had been playing in the mini player.
 *
 * So the current track's player-sized cover is fetched as soon as the track
 * becomes current, while the user is still on a page and the request can take
 * as long as it likes. Coil keeps the decoded bitmap in its memory cache under
 * exactly the key the player's own request uses, so the sleeve draws on its
 * first frame instead of fading in behind a blank card.
 *
 * One copy is held: a bitmap at [PLAYER_ART_PX] is about 5.7 MB, and only the
 * playing track can be opened from the mini player without a track change in
 * between.
 */
object PlayerArtWarmup {
    private const val CACHE_ENTRIES = 3

    private val warmed = object : LinkedHashMap<String, Boolean>(0, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<String, Boolean>) =
            size > CACHE_ENTRIES
    }

    /** Fetches [thumbnailUrl] at the player's size, once per cover. */
    suspend fun warm(context: Context, thumbnailUrl: String?) {
        val url = thumbnailUrl?.artworkAt(PLAYER_ART_PX) ?: return
        val first = synchronized(warmed) {
            if (warmed.containsKey(url)) false else { warmed[url] = true; true }
        }
        if (!first) return
        PerfTrace.mark("art-warm")
        val request = ImageRequest.Builder(context)
            .data(url)
            .size(PLAYER_ART_PX)
            .build()
        // A warm-up that fails is not an error: the player's own request, and
        // its own bounded retries, still run when it opens.
        runCatching { SingletonImageLoader.get(context).execute(request) }
        PerfTrace.span("art-warm", "player cover ready")
    }
}
