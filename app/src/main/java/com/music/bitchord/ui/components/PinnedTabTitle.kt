package com.music.bitchord.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The height of the top bar's own row, and so of a tab's title row. Titles of the main tabs are the first
 * row of the scrolling list, as tall as that bar row and centred in it, so that at rest they line up with
 * the pill as if they were part of the bar.
 */
val TAB_TITLE_ROW_HEIGHT = 52.dp

/** Room kept clear at the end of a title row for the account pill. */
val TAB_TITLE_END_RESERVE = 150.dp

/** Space between a tab's title row and what follows it. */
val TAB_TITLE_GAP = 14.dp

/**
 * Where a tab's pinned title is drawn, when the app has a place for it above its scroll-edge blur: the
 * screen hands its title here instead of drawing it in its own list, so the blur does not fall on it.
 */
class PinnedTitleHost {
    var content by mutableStateOf<(@Composable () -> Unit)?>(null)

    /** Whoever set [content] last: a page going away only takes its own title with it, not the one that replaced it. */
    var owner: Any? = null
}

/** The phone app's one host, read where the titles are drawn and provided to the pages that hand theirs over. */
val AppPinnedTitleHost = PinnedTitleHost()

val LocalPinnedTitleHost = staticCompositionLocalOf<PinnedTitleHost?> { null }

/**
 * A tab's title, held at the top of the page while its list scrolls. Drawn by the host above everything the
 * page scrolls under when there is one, and where it is called otherwise.
 *
 * Spool's FrostedTopBar does not provide a host yet, so today this draws the title where it is called and it
 * scrolls with the list. Once the bar provides [LocalPinnedTitleHost], the same call pins it with no change
 * at the page.
 */
@Composable
fun PinnedTabTitle(top: Dp, content: @Composable () -> Unit) {
    val host = LocalPinnedTitleHost.current
    val body: @Composable () -> Unit = { Box(Modifier.padding(top = top)) { content() } }
    if (host == null) {
        body()
        return
    }
    val token = remember { Any() }
    SideEffect {
        host.owner = token
        host.content = body
    }
    DisposableEffect(host) {
        onDispose {
            if (host.owner === token) {
                host.owner = null
                host.content = null
            }
        }
    }
}
