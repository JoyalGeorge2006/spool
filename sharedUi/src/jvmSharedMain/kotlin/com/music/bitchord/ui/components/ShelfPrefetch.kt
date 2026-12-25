package com.music.bitchord.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import coil3.SingletonImageLoader
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.artworkAt

/**
 * A head start for one shelf's covers, for a row that now sits below the fold.
 *
 * A shelf's covers are requested by the cards that draw them, and a card only
 * exists once its row is composed, which on Home means once it is near the
 * viewport. That is the right default — nothing downloads for a row nobody
 * scrolls to — but it is wrong for the row that leads the page: the listener is
 * looking at it the moment it composes, so they watch it fill in.
 *
 * So exactly one shelf is asked for early: the one that leads the feed, when
 * Home opens. Bounded three ways, because a prefetch that gets greedy is slower
 * than no prefetch at all:
 *
 *  - one shelf, never every row on the page;
 *  - [limit] covers, the ones a phone actually shows before a swipe;
 *  - one at a time, awaited in turn, rather than eight launched at once. Coil
 *    3.0.4 has no per-request priority to give these, so the way to keep what is
 *    on screen first is to hold one slot of the loader's queue rather than all
 *    of them. A card that is looked at still has the rest.
 *
 * The size is the same rung the card itself asks for, so the card that composes
 * later is served from the memory cache instead of the wire.
 */
@Composable
fun PrefetchShelfCovers(shelf: HomeShelf?, px: Int, limit: Int = 8) {
    val context = LocalPlatformContext.current
    val urls = remember(shelf?.title, shelf?.items) {
        shelf?.items.orEmpty()
            .asSequence()
            .mapNotNull { it.thumbnailUrl?.artworkAt(px) }
            .distinct()
            .take(limit)
            .toList()
    }
    LaunchedEffect(urls) {
        if (urls.isEmpty()) return@LaunchedEffect
        val loader = SingletonImageLoader.get(context)
        for (url in urls) {
            runCatching {
                loader.execute(
                    ImageRequest.Builder(context)
                        .data(url)
                        .size(px)
                        .build(),
                )
            }
        }
    }
}
