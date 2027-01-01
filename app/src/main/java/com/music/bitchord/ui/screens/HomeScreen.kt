package com.music.bitchord.ui.screens

import com.music.bitchord.ui.components.CoverImage
import com.music.bitchord.ui.components.RowArtwork
import com.music.bitchord.ui.components.contextClick
import com.music.bitchord.ui.AppUi
import com.music.bitchord.sharedui.resources.*
import org.jetbrains.compose.resources.painterResource
import com.music.bitchord.ui.festive.GoldenLogo
import org.jetbrains.compose.resources.DrawableResource
import androidx.compose.foundation.Image
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import com.music.bitchord.ui.components.longPressMenuClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import com.music.bitchord.ui.components.ShelfRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import com.music.bitchord.data.LoadMarks
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Cached
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.Brush
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Storage
import com.music.bitchord.ui.icons.BitChordIcons
import coil3.compose.AsyncImage
import com.music.bitchord.data.model.CARD_ART_PX
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.ROW_ART_PX
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.ShelfLayout
import com.music.bitchord.data.model.jumpBackInBelowTheLead
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.TopPick
import com.music.bitchord.data.model.TopPickKind
import com.music.bitchord.data.model.TopPickMood
import com.music.bitchord.data.model.UiState
import java.util.Locale
import com.music.bitchord.data.model.artworkAt
import com.music.bitchord.ui.components.MessageState
import com.music.bitchord.ui.components.PAGE_GUTTER
import com.music.bitchord.ui.components.RowMoreButton
import com.music.bitchord.ui.components.PullToRefresh
import com.music.bitchord.ui.components.SHELF_CARD_WIDTH
import com.music.bitchord.ui.components.VideoThumbnails
import com.music.bitchord.ui.components.SearchPlayingBars
import com.music.bitchord.ui.components.V6Badge
import com.music.bitchord.ui.components.V6Chip
import com.music.bitchord.ui.components.V6SectionHeader
import com.music.bitchord.ui.components.SignInBanner
import com.music.bitchord.ui.components.feedMoreSkeleton
import com.music.bitchord.ui.components.feedSkeleton
import com.music.bitchord.ui.components.thumbnailBorder
import com.music.bitchord.ui.components.trackColumnWidth

/** How far the Listen now heading and feed sit above the shared top inset. */
private val HOME_TITLE_LIFT = 28.dp

private const val RECENTS_TITLE = "Recents"
private const val RECENT_TRACKS_PER_COLUMN = 4

private fun List<ShelfItem>.playingItemMatcher(song: Song?): (ShelfItem) -> Boolean {
    song ?: return { false }
    // The card that was played, when the shelf holds it, and only that one —
    // see [com.music.bitchord.data.model.playingRowMatcher], which rows use.
    if (any { it.videoId == song.videoId }) return { it.videoId == song.videoId }
    val byName = firstOrNull { it.videoId != null && it.title == song.title && it.subtitle == song.artist }
        ?: return { false }
    return { it == byName }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    state: UiState<List<HomeShelf>>,
    listState: LazyListState,
    /** The tapped item and the recommendation shelf it came from. */
    onItemClick: (ShelfItem, String) -> Unit,
    onRetry: () -> Unit,
    refreshing: Boolean,
    onRefresh: () -> Unit,
    pullState: PullToRefreshState,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues,
    /** The page's heading, or null for none — the desktop's pages carry no heading. */
    title: String?,
    /**
     * A block the page draws directly under its heading, inside the list: the DJ hero.
     *
     * It is an item of the list, not something above the page, so it scrolls with the feed, it
     * takes the list's own top and bottom insets, and it can never draw under the status bar or
     * over the bottom bar. Nothing else about the page changes when it is null.
     */
    header: (@Composable () -> Unit)? = null,
    showTitle: Boolean = true,
    /**
     * Whether the window has drawn its first frame yet.
     *
     * Home's plain first screen is the whole point of the first draw, and a
     * signed-in launch is the case that used to lose it: `loadHome()` starts in
     * the view model's constructor, the stored feed is decoded on the IO
     * dispatcher, and it lands hundreds of milliseconds in — long before the
     * first frame on any phone. So by the time this page drew, the state was
     * already Success and the first frame built the LazyColumn and its cards
     * anyway, which is the cost the plain stack exists to keep off that frame.
     *
     * Holding the list back until the window has drawn once makes the first
     * frame the plain stack for a signed-in launch too. The list replaces it on
     * the next frame, so nothing is hidden for longer than that one frame.
     */
    firstFrameDrawn: Boolean = true,
    /** Phone floating controls own the trailing edge; desktop keeps its existing title actions. */
    floatingTitle: Boolean = false,
    /** Casts the wordmark above the heading in glowing gold, for a festival. */
    festiveLogo: Boolean = false,
    /** Tapping the festive wordmark, e.g. to bring its greeting back. */
    onFestiveLogoClick: (() -> Unit)? = null,
    signedIn: Boolean = true,
    onSignIn: (() -> Unit)? = null,
    signInBannerDismissed: Boolean = false,
    onDismissSignInBanner: (() -> Unit)? = null,
    /** Opens the search tab from the field under the title. */
    onSearchClick: (() -> Unit)? = null,
    /** Opens the listening-history page from the button beside the title. */
    onHistoryClick: (() -> Unit)? = null,
    /** Extra action on the title row, right of the history button - the account avatar. */
    titleTrailing: (@Composable () -> Unit)? = null,
    /** Tracks with a genuine .mp3 copy exported, by videoId: they carry the row's MP3 badge. */
    exportedMp3Ids: Set<String> = emptySet(),
    /**
     * Holding a card rather than tapping it. Every card on the feed answers,
     * whichever kind it is: the caller reads the item the same way it does for
     * a tap, so a track card opens the track menu and a card that points at a
     * collection opens the album / playlist one.
     */
    onItemLongPress: ((ShelfItem) -> Unit)? = null,
    // Explore doesn't page — only Home has a continuation worth following.
    onLoadMore: (() -> Unit)? = null,
    loadingMore: Boolean = false,
    recentlyPlayedLoading: Boolean = false,
    currentSong: Song? = null,
    isPlaying: Boolean = false,
    /**
     * The "Top Picks for You" row above Recents. Null while it has not been
     * built yet, empty when there is nothing to pick from. The row is only
     * drawn by a caller that can act on it, i.e. passes [onTopPickClick].
     */
    topPicks: List<TopPick>? = null,
    topPicksLoading: Boolean = false,
    /** The signed-in account's name, for the personal station's "Name's Station". */
    listenerName: String? = null,
    onTopPickClick: ((TopPick, String) -> Unit)? = null,
    onTopPickLongPress: ((TopPick) -> Unit)? = null,
    /** The places the Top Picks row can see, so their stations are prepared on approach. */
    onTopPickApproach: ((List<Int>) -> Unit)? = null,
    /** A Find Your Mood tile, and its name. The shelf is only drawn when this is set. */
    onMoodClick: ((TopPickMood, String) -> Unit)? = null,
    /** The For you chip: plays the listener's own station, with the chip's label. */
    onForYouClick: ((String) -> Unit)? = null,
    /** Find Your Mood's Show all: every mood and activity. */
    onMoodsShowAll: () -> Unit = {},
    /** Whether the Top Picks and mood artwork may animate — see [LocalArtworkMotion]. */
    artworkMotion: Boolean = true,
    /** Whether the drawn dial covers take their hues from the Material You palette. */
    materialYouCovers: Boolean = false,
) {
    // Home before the feed lands draws as a plain stack of the page's own
    // furniture and empty cards, not as a lazy list. Standing the LazyColumn up
    // and composing its shimmer skeletons is what the first screen was spending
    // its ten seconds on - measured, not guessed: four to six seconds to build
    // the list's machinery and another four to seven for the skeletons - and
    // none of it is needed to put something on screen. The real feed replaces
    // this the moment there is one.
    // Plain until there is a feed *and* the window has drawn once — see
    // [firstFrameDrawn] for why the second half is needed on a signed-in start.
    if (state is UiState.Loading || !firstFrameDrawn) {
        LoadMarks.emit("home.firstdraw", LoadMarks.since("app.start") ?: 0L)
        HomeFirstDraw(
            title = title,
            showTitle = showTitle,
            contentPadding = contentPadding,
            modifier = modifier,
        )
        return
    }
    // Top Picks' motion waits for the feed; its pictures do not. Holding the
    // pictures back until the feed landed told every tile it had no image for
    // as long as the page took, when the covers they wanted were already on
    // disk - which is nine grey squares for the whole first load.
    val feedReady = state !is UiState.Loading
    CompositionLocalProvider(
        LocalArtworkMotion provides (artworkMotion && feedReady),
        LocalArtworkImages provides true,
        LocalMaterialYouCovers provides materialYouCovers,
    ) {
    // HomeScreen's own body, entered: the providers above are cheap, so this
    // and the list's first measure bracket the page's first composition.
    LoadMarks.emit("home.body", LoadMarks.since("app.start") ?: 0L)
    // The loops also hold still while the feed is being scrolled — see
    // LocalArtworkScrolling for why that is asked rather than provided.
    // The scroll the listener is doing, reported to whatever is measuring
    // frames. Nothing here collects anything itself.
    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress) ScrollWatch.start("Listen") else ScrollWatch.stop("Listen")
    }
    PausedWhileScrolling(listState) {

    // Recents sits below the row that leads the feed, so that row gets the time
    // the listener spends on Jump back in to finish its covers. Leading, it had
    // none: it composes, it is looked at, and it is still filling in.
    val feed = (state as? UiState.Success)?.data?.jumpBackInBelowTheLead(RECENTS_TITLE)
    // And because that row is below the fold, it is composed late — so its
    // covers are asked for now rather than when it scrolls into view. One shelf,
    // at low priority, at the size its cards draw.
    com.music.bitchord.ui.components.PrefetchShelfCovers(
        shelf = feed?.firstOrNull(),
        px = CARD_ART_PX,
    )
    LoadMarks.emit("home.pull", LoadMarks.since("app.start") ?: 0L)
    PullToRefresh(
        refreshing = refreshing,
        onRefresh = onRefresh,
        state = pullState,
        modifier = modifier,
    ) {
        LoadMarks.emit("home.lazy", LoadMarks.since("app.start") ?: 0L)
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                // The feed's first measure: the end of "composition to something
                // on screen", and the number that says whether those seconds are
                // spent building the list or drawing it.
                .onGloballyPositioned {
                    LoadMarks.emit("home.measured", LoadMarks.since("app.start") ?: 0L)
                },
            // The heading sits higher than the other tabs' first row: pull the
            // whole feed up by [HOME_TITLE_LIFT] with it.
            contentPadding = if (title != null && showTitle) {
                PaddingValues(
                    top = if (floatingTitle) contentPadding.calculateTopPadding() else
                        (contentPadding.calculateTopPadding() - HOME_TITLE_LIFT).coerceAtLeast(0.dp),
                    bottom = contentPadding.calculateBottomPadding(),
                )
            } else {
                contentPadding
            },
        ) {
            // The list is declaring its items. Nothing below this line has run
            // yet, so the gap to home.measured is the list's own first pass.
            LoadMarks.emit("home.listcontent", LoadMarks.since("app.start") ?: 0L)
            if (title != null && (showTitle || festiveLogo)) {
                item {
                    HomeTitle(
                        title,
                        festiveLogo = festiveLogo,
                        showTitle = showTitle,
                        onFestiveLogoClick = onFestiveLogoClick,
                        onHistoryClick = onHistoryClick.takeUnless { floatingTitle },
                        trailing = if (floatingTitle) ({ Spacer(Modifier.width(112.dp)) }) else titleTrailing,
                    )
                    // Keep the next full-width row clear of the 48dp floating controls.
                    if (floatingTitle) Spacer(Modifier.height(20.dp))
                }
            }
            if (header != null) {
                item(key = "page-header", contentType = "page-header") {
                    header()
                    // The page's normal 24 above the next section, measured from the hero's bottom.
                    Spacer(Modifier.height(24.dp))
                }
            }
            if (onSearchClick != null) {
                item(key = "search-entry", contentType = "search-entry") {
                    com.music.bitchord.ui.components.V6SearchEntry(
                        hint = stringResource(Res.string.search_hint),
                        onClick = onSearchClick,
                        modifier = Modifier.padding(bottom = 14.dp),
                    )
                }
            }
            if (onMoodClick != null) {
                item(key = "mood-chips", contentType = "mood-chips") { MoodChipRow(onMoodClick, onMoodsShowAll, onForYouClick) }
            }
            if (onTopPickClick != null) {
                when {
                    !topPicks.isNullOrEmpty() -> item(key = "top-picks", contentType = "top-picks") {
                        TopPicksShelf(
                            picks = topPicks,
                            listenerName = listenerName,
                            onClick = onTopPickClick,
                            onLongPress = onTopPickLongPress,
                            onApproach = onTopPickApproach ?: {},
                        )
                    }
                    topPicks == null && topPicksLoading -> topPicksSkeleton()
                }
            }
            if (!signedIn && !signInBannerDismissed && onSignIn != null) {
                item {
                    // Read in this item, so a scroll starting or ending
                    // recomposes the banner alone.
                    SignInBanner(
                        onSignIn = onSignIn,
                        onDismiss = onDismissSignInBanner,
                        modifier = Modifier.padding(bottom = 8.dp),
                        motion = LocalArtworkMotion.current && !listState.isScrollInProgress,
                    )
                }
            }
            when (state) {
                is UiState.Loading -> {
                    if (recentlyPlayedLoading) recentsPlaceholder(onHistoryClick)
                    LoadMarks.emit("home.skeleton", LoadMarks.since("app.start") ?: 0L)
                    feedSkeleton()
                }
                is UiState.Error -> item {
                    MessageState(state.message, actionLabel = stringResource(Res.string.retry), onAction = onRetry)
                }
                is UiState.Success -> {
                    val shelves = feed ?: state.data
                    // The placeholder is drawn where the shelf will land - below
                    // the lead - so the page does not jump when Recents arrives.
                    val lead = if (recentlyPlayedLoading) shelves.take(1) else shelves
                    val tail = if (recentlyPlayedLoading) shelves.drop(1) else emptyList()
                    itemsIndexedShelves(
                        shelves = lead,
                        onItemClick = onItemClick,
                        onItemLongPress = onItemLongPress,
                        currentSong = currentSong,
                        isPlaying = isPlaying,
                        onHistoryClick = onHistoryClick,
                        exportedMp3Ids = exportedMp3Ids,
                    )
                    if (recentlyPlayedLoading) recentsPlaceholder(onHistoryClick)
                    if (tail.isNotEmpty()) {
                        itemsIndexedShelves(
                            shelves = tail,
                            onItemClick = onItemClick,
                            onItemLongPress = onItemLongPress,
                            currentSong = currentSong,
                            isPlaying = isPlaying,
                            onHistoryClick = onHistoryClick,
                            exportedMp3Ids = exportedMp3Ids,
                        )
                    }
                    if (loadingMore) feedMoreSkeleton()
                }
            }
        }
    }

    }
    }

    if (onLoadMore != null && state is UiState.Success) {
        val loadMore by rememberUpdatedState(onLoadMore)
        // Re-checked on every layout change, rather than on the rising edge of
        // "the tail is in view". A page that appends only a shelf or two leaves
        // the list still near its end, so an edge-triggered effect would never
        // fire a second time: the feed dead-ended at the bottom with no
        // skeleton and no request in flight to explain it. Restarting on
        // [loadingMore] re-checks the moment a page settles, so the next one is
        // asked for while the tail is still on screen to show it loading.
        LaunchedEffect(listState, loadingMore) {
            snapshotFlow {
                val layout = listState.layoutInfo
                (layout.visibleItemsInfo.lastOrNull()?.index ?: -1) to layout.totalItemsCount
            }.collect { (lastVisible, total) ->
                if (!loadingMore && total > 0 && lastVisible >= total - 3) loadMore()
            }
        }
    }
}

/** Recents mirrors the artist page's top-tracks pager; other shelves use square cards. */
private fun androidx.compose.foundation.lazy.LazyListScope.itemsIndexedShelves(
    shelves: List<HomeShelf>,
    onItemClick: (ShelfItem, String) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)?,
    currentSong: Song?,
    isPlaying: Boolean,
    onHistoryClick: (() -> Unit)? = null,
    exportedMp3Ids: Set<String> = emptySet(),
) {
    // The shelves are in hand and the list is declaring its items.
    LoadMarks.emit("home.shelves", LoadMarks.since("app.start") ?: 0L)
    shelves.forEachIndexed { index, shelf ->
        item(key = shelf.title + index, contentType = "shelf") {
            LoadMarks.emit("home.row1", LoadMarks.since("app.start") ?: 0L)
            val openItem: (ShelfItem) -> Unit = { item -> onItemClick(item, shelf.title) }
            val isRecents = shelf.title.equals(RECENTS_TITLE, ignoreCase = true)
            val isNewReleases = NEW_RELEASES_TITLES.any { shelf.title.equals(it, ignoreCase = true) }
            // v6: Recents becomes "Jump back in" and New releases joins it in
            // hairline rows; the other list shelves (Quick picks, Listen
            // again) keep the same row pager, unbadged.
            if (isRecents || isNewReleases || shelf.layout == ShelfLayout.LIST) {
                val newBadge = stringResource(Res.string.home_badge_new)
                RecentShelf(
                    shelf = shelf,
                    onItemClick = openItem,
                    onItemLongPress = onItemLongPress,
                    currentSong = currentSong,
                    isPlaying = isPlaying,
                    headerTitle = if (isRecents) stringResource(Res.string.home_jump_back_in) else null,
                    headerActionLabel = if (isRecents && onHistoryClick != null) {
                        stringResource(Res.string.home_recent)
                    } else {
                        null
                    },
                    onHeaderAction = onHistoryClick,
                    badge = when {
                        isRecents -> { item: ShelfItem ->
                            if (item.videoId != null && item.videoId in exportedMp3Ids) MP3_BADGE else null
                        }
                        isNewReleases -> ({ _: ShelfItem -> newBadge })
                        else -> null
                    },
                    // Flat Astryx: no hue accents on content labels.
                    badgeAccent = null,
                )
            } else {
                Shelf(
                    shelf = shelf,
                    onItemClick = openItem,
                    onItemLongPress = onItemLongPress,
                    currentSong = currentSong,
                    isPlaying = isPlaying,
                )
            }
        }
    }
}

/**
 * The Recents slot while that shelf is on its way.
 *
 * It is the real shelf drawn with four empty rows, not a separate skeleton:
 * the same heading, the same card, the same rows, so the shelf that lands
 * replaces the contents and moves nothing on the page. A skeleton of a
 * different height is what made every shelf under it jump when Recents
 * arrived and pushed them down.
 */
private fun LazyListScope.recentsPlaceholder(onHistoryClick: (() -> Unit)?) {
    item(key = "skeleton:recently-played", contentType = "skeleton") {
        RecentShelf(
            shelf = HomeShelf(
                title = RECENTS_TITLE,
                items = List(RECENT_TRACKS_PER_COLUMN) {
                    ShelfItem(title = "", subtitle = "", thumbnailUrl = null, videoId = null, browseId = null)
                },
                layout = ShelfLayout.LIST,
            ),
            onItemClick = { },
            onItemLongPress = null,
            currentSong = null,
            isPlaying = false,
            headerTitle = stringResource(Res.string.home_jump_back_in),
            headerActionLabel = if (onHistoryClick != null) stringResource(Res.string.home_recent) else null,
            onHeaderAction = onHistoryClick,
        )
    }
}

/** "New releases" in the languages the feed has arrived in - see localizeShelfTitle. */
private val NEW_RELEASES_TITLES = listOf("New releases", "Albums & singles", "Bản phát hành mới", "最新リリース")

/** The badge on a track with an exported .mp3 copy. A proper noun, never translated. */
private const val MP3_BADGE = "MP3"


/** The same four-rows-per-page treatment used by an artist's Top songs. */
@Composable
private fun RecentShelf(
    shelf: HomeShelf,
    onItemClick: (ShelfItem) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)?,
    currentSong: Song?,
    isPlaying: Boolean,
    /** v6 heading override ("Jump back in"); null keeps the feed's own title. */
    headerTitle: String? = null,
    /** The quiet trailing action ("Recent") and its tap. */
    headerActionLabel: String? = null,
    onHeaderAction: (() -> Unit)? = null,
    /** A trailing badge per row ("MP3", "New"); null badges every row off. */
    badge: ((ShelfItem) -> String?)? = null,
    /** Recolours the badge; null keeps the Astryx-neutral ink default. */
    badgeAccent: androidx.compose.ui.graphics.Color? = null,
) {
    Column(Modifier.padding(bottom = 26.dp)) {
        if (headerTitle != null || headerActionLabel != null) {
            V6SectionHeader(
                title = headerTitle ?: localizeShelfTitle(shelf.title),
                subtitle = if (headerTitle == null) localizeShelfSubtitle(shelf.subtitle) else "",
                actionLabel = headerActionLabel,
                onAction = onHeaderAction,
            )
        } else {
            RecentSectionHeader(title = localizeShelfTitle(shelf.title), subtitle = localizeShelfSubtitle(shelf.subtitle))
        }
        val isCurrentItem = shelf.items.playingItemMatcher(currentSong)
        BoxWithConstraints {
            val columnWidth = trackColumnWidth(maxWidth)
            ShelfRow(
                contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(shelf.items.chunked(RECENT_TRACKS_PER_COLUMN), contentType = { "recent-column" }) { column ->
                    Column(
                        Modifier
                            .width(columnWidth)
                            .clip(RoundedCornerShape(20.dp))
                            .background(MaterialTheme.colorScheme.surface)
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                    ) {
                        column.forEachIndexed { rowIndex, item ->
                            if (rowIndex > 0) com.music.bitchord.ui.components.V6Hairline()
                            RecentTrackRow(
                                item = item,
                                onClick = { onItemClick(item) },
                                onLongPress = onItemLongPress?.let { { it(item) } },
                                isCurrent = isCurrentItem(item),
                                isPlaying = isCurrentItem(item) && isPlaying,
                                badge = badge?.invoke(item),
                                badgeAccent = badgeAccent,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecentSectionHeader(title: String, subtitle: String) {
    Column(
        modifier = Modifier
            .padding(horizontal = PAGE_GUTTER, vertical = 10.dp)
            .fillMaxWidth(),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = androidx.compose.ui.text.font.FontWeight.W700,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (subtitle.isNotBlank()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun RecentTrackRow(
    item: ShelfItem,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)?,
    isCurrent: Boolean,
    isPlaying: Boolean,
    badge: String? = null,
    badgeAccent: androidx.compose.ui.graphics.Color? = null,
) {
    CompactTrackRow(
        title = item.title,
        subtitle = item.subtitle,
        thumbnailUrl = item.thumbnailUrl,
        onClick = onClick,
        onLongPress = onLongPress,
        isCurrent = isCurrent,
        isPlaying = isPlaying,
        isVideo = item.isVideo,
        badge = badge,
        badgeAccent = badgeAccent,
    )
}

/**
 * One row of Recents' four-to-a-column pager. Public so the desktop artist page
 * can list its top songs the same way.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CompactTrackRow(
    title: String,
    subtitle: String,
    thumbnailUrl: String?,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)?,
    isCurrent: Boolean = false,
    isPlaying: Boolean = false,
    /** A music video: its thumbnail at 16:9 rather than squared off. */
    isVideo: Boolean = false,
    /** A trailing v6 badge ("MP3", "New"), before the more button. */
    badge: String? = null,
    badgeAccent: androidx.compose.ui.graphics.Color? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .longPressMenuClickable(onClick = onClick, onLongClick = onLongPress)
            .contextClick(onLongPress)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowArtwork(
            model = thumbnailUrl.artworkAt(ROW_ART_PX),
            isVideo = isVideo,
            size = 48.dp,
            cornerRadius = 7.dp,
        ) {
            if (isCurrent && isPlaying) SearchPlayingBars(Modifier.align(Alignment.Center))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (badge != null) {
            V6Badge(label = badge, accent = badgeAccent)
            Spacer(Modifier.width(4.dp))
        }
        if (onLongPress != null) {
            RowMoreButton(onClick = onLongPress)
        }
    }
}

/**
 * Listen now's large heading, with the wordmark stacked above it.
 *
 * Only the home tab carries it — the top bar no longer shows the logo, so this
 * is where the app's mark lives. Its height is taken from the heading's own
 * font size rather than a fixed dp, so the two keep their proportion under the
 * system font scale.
 */
@Composable
private fun HomeTitle(
    title: String,
    showTitle: Boolean = true,
    modifier: Modifier = Modifier,
    festiveLogo: Boolean = false,
    onFestiveLogoClick: (() -> Unit)? = null,
    onHistoryClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val style = com.music.bitchord.ui.components.v6PageTitleStyle()
    Column(modifier = modifier.padding(horizontal = PAGE_GUTTER, vertical = 8.dp)) {
        if (festiveLogo) {
            val logoHeight = with(LocalDensity.current) { (style.fontSize * LOGO_TO_FONT).toDp() }
            GoldenLogo(
                painter = painterResource(Res.drawable.ic_logo),
                modifier = Modifier
                    .padding(bottom = 14.dp)
                    .height(logoHeight)
                    .aspectRatio(LOGO_ASPECT),
                onClick = onFestiveLogoClick,
            )
        }
        // The page's own name, v6: one big Figtree line, no wordmark above
        // it, and the circular history button the v6 title row carries.
        if (showTitle) Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = title,
                style = style,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f),
            )
            if (onHistoryClick != null) {
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surface)
                        .clickable(onClick = onHistoryClick),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.History,
                        contentDescription = stringResource(Res.string.home_history),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            if (trailing != null) {
                trailing()
            }
        }
    }
}

/**
 * The quick mood launchers under the search field: For you, then three
 * stations, then Show all - the chips replaced the mood tiles, and without
 * the last one the full moods page would have no way in. For you plays the
 * listener's own station rather than refreshing the feed under them.
 */
@Composable
private fun MoodChipRow(
    onMoodClick: (TopPickMood, String) -> Unit,
    onShowAll: () -> Unit,
    onForYouClick: ((String) -> Unit)?,
) {
    Row(
        modifier = Modifier.testTag("home-mood-chip-row")
            .padding(horizontal = PAGE_GUTTER)
            .padding(bottom = 14.dp)
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val forYou = stringResource(Res.string.shelf_for_you)
        V6Chip(label = forYou, selected = true, onClick = { onForYouClick?.invoke(forYou) })
        listOf(TopPickMood.CHILL, TopPickMood.FOCUS, TopPickMood.PARTY).forEach { mood ->
            val label = stringResource(mood.titleRes())
            V6Chip(label = label, selected = false, onClick = { onMoodClick(mood, label) })
        }
        V6Chip(label = stringResource(Res.string.show_all), selected = false, onClick = onShowAll)
        // The row scrolls, so the last chip has to be able to reach the edge: without this it is
        // cut mid-word however far it is scrolled, because the row's own padding sits outside the
        // scrollable content.
        Spacer(Modifier.width(12.dp))
    }
}

/** What a Top Pick is, for the pin kept on it. */
private fun dialPinKey(pick: TopPick): String =
    pick.mood?.let { "MOOD:${it.name}" } ?: pick.kind.name

/** One "Made for tonight" card: 4:3 artwork across the full card, text under it. */
@Composable
private fun MixCard(
    pick: TopPick,
    listenerName: String?,
    onClick: (TopPick, String) -> Unit,
    onLongPress: ((TopPick) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val text = cardText(pick, listenerName)
    Column(
        modifier
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surface)
            .longPressMenuClickable(
                onClick = { onClick(pick, text.title) },
                onLongClick = onLongPress?.let { handler -> { handler(pick) } },
            )
            .padding(bottom = 12.dp),
    ) {
        // Every card keeps the same 4:3 image space. Kinds with no cover to
        // load keep the same geometry; stations use their prepared queue covers,
        // the artist collage, the same as the Top Picks shelf paints them —
        // and anything left with no image at all keeps the flat tile behind
        // the space, so a missing cover never shrinks or blanks the card.
        val artModifier = Modifier
            .fillMaxWidth()
            .aspectRatio(4f / 3f)
            .background(MaterialTheme.colorScheme.surfaceVariant)
        when {
            pick.mood != null && pick.images.isEmpty() ->
                MoodArt(pick.mood!!, artModifier, square = true)
            pick.kind == TopPickKind.PERSONAL_STATION || pick.kind == TopPickKind.DISCOVERY_STATION ->
                StationQueueArt(pick.images, artModifier)
            pick.kind == TopPickKind.ARTIST_AND_SIMILAR && pick.images.isEmpty() ->
                ArtistCollageArt(pick.images, artModifier)
            else ->
                AsyncImage(
                    model = pick.images.firstOrNull().artworkAt(CARD_ART_PX),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = artModifier,
                )
        }
        Text(
            text = text.title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = androidx.compose.ui.text.font.FontWeight.W700,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 10.dp),
        )
        // The quiet line's height is the card's even when the kind has no
        // line to say: cards in the shelf stay one height.
        Text(
            text = text.subtitle.ifBlank { " " },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 14.dp),
        )
    }
}

/** The wordmark's height against the heading's font size. */
private const val LOGO_TO_FONT = 0.9f

/** The spool mark is square. */
private const val LOGO_ASPECT = 1f

/**
 * Shared by the home feed, Explore and Library so headings line up across tabs.
 *
 * [onShowAll] is only ever set on Library, whose rows stop at five cards
 * rather than running the shelf's whole length — see [LibraryGridShelf].
 * Home and Explore never pass it, so their heading is unchanged.
 */
@Composable
internal fun SectionHeader(title: String, subtitle: String = "", onShowAll: (() -> Unit)? = null) {
    val displayTitle = localizeShelfTitle(title)
    val displaySubtitle = localizeShelfSubtitle(subtitle)
    Row(
        modifier = Modifier
            .padding(horizontal = PAGE_GUTTER, vertical = 10.dp)
            .fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = displayTitle,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = androidx.compose.ui.text.font.FontWeight.W700,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (displaySubtitle.isNotBlank()) {
                Text(
                    text = displaySubtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (onShowAll != null) {
            Text(
                text = stringResource(Res.string.show_all),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .clickable(onClick = onShowAll)
                    .padding(start = 12.dp, top = 4.dp, bottom = 4.dp),
            )
        }
    }
}
@Composable
internal fun localizeShelfTitle(title: String): String {
    val trimmed = title.trim()
    return when {
        trimmed.equals("Recents", ignoreCase = true) ||
            trimmed.equals("Recently played", ignoreCase = true) ||
            trimmed.equals("Gần đây", ignoreCase = true) ||
            trimmed.equals("最近", ignoreCase = true) ->
            stringResource(Res.string.shelf_recents)
        trimmed.equals("Playlists", ignoreCase = true) ||
            trimmed.equals("Danh sách phát", ignoreCase = true) ||
            trimmed.equals("再生リスト", ignoreCase = true) ->
            stringResource(Res.string.playlists)
        trimmed.equals("Albums", ignoreCase = true) ||
            trimmed.equals("Album", ignoreCase = true) ||
            trimmed.equals("アルバム", ignoreCase = true) ->
            stringResource(Res.string.albums)
        trimmed.equals("Artists", ignoreCase = true) ||
            trimmed.equals("Nghệ sĩ", ignoreCase = true) ||
            trimmed.equals("アーティスト", ignoreCase = true) ->
            stringResource(Res.string.artists)
        trimmed.equals("Subscriptions", ignoreCase = true) ||
            trimmed.equals("Đã đăng ký", ignoreCase = true) ||
            trimmed.equals("登録チャンネル", ignoreCase = true) ->
            stringResource(Res.string.subscriptions)
        trimmed.equals("Trending community playlists", ignoreCase = true) ||
            trimmed.equals("Danh sách phát cộng đồng thịnh hành", ignoreCase = true) ||
            trimmed.equals("Danh sách phát thịnh hành trong cộng đồng người dùng", ignoreCase = true) ||
            trimmed.equals("急上昇のコミュニティ再生リスト", ignoreCase = true) ->
            stringResource(Res.string.shelf_trending_community_playlists)
        trimmed.equals("Featured playlists for you", ignoreCase = true) ||
            trimmed.equals("Danh sách phát đề xuất cho bạn", ignoreCase = true) ||
            trimmed.equals("Danh sách phát nổi bật dành cho bạn", ignoreCase = true) ||
            trimmed.equals("おすすめの再生リスト", ignoreCase = true) ->
            stringResource(Res.string.shelf_featured_playlists_for_you)
        trimmed.equals("Quick picks", ignoreCase = true) ||
            trimmed.equals("Lựa chọn nhanh", ignoreCase = true) ||
            trimmed.equals("Chọn nhanh đài phát", ignoreCase = true) ||
            trimmed.equals("クイック ミックス", ignoreCase = true) ->
            stringResource(Res.string.shelf_quick_picks)
        trimmed.equals("Listen again", ignoreCase = true) ||
            trimmed.equals("Nghe lại", ignoreCase = true) ||
            trimmed.equals("もう一度聴く", ignoreCase = true) ->
            stringResource(Res.string.shelf_listen_again)
        trimmed.equals("Mixed for you", ignoreCase = true) ||
            trimmed.equals("Dành riêng cho bạn", ignoreCase = true) ||
            trimmed.equals("ミックス", ignoreCase = true) ->
            stringResource(Res.string.shelf_mixed_for_you)
        trimmed.startsWith("Similar to", ignoreCase = true) -> {
            val rest = trimmed.substring(10).trim()
            stringResource(Res.string.shelf_similar_to, rest)
        }
        trimmed.startsWith("Tương tự như", ignoreCase = true) -> {
            val rest = trimmed.substring(12).trim()
            stringResource(Res.string.shelf_similar_to, rest)
        }
        trimmed.equals("Forgotten favorites", ignoreCase = true) ||
            trimmed.equals("Giai điệu quen thuộc", ignoreCase = true) ||
            trimmed.equals("よく聴いたお気に入りの曲", ignoreCase = true) ->
            stringResource(Res.string.shelf_forgotten_favorites)
        trimmed.equals("Recommended music videos", ignoreCase = true) ||
            trimmed.equals("Video âm nhạc đề xuất", ignoreCase = true) ||
            trimmed.equals("おすすめのミュージック ビデオ", ignoreCase = true) ->
            stringResource(Res.string.shelf_recommended_music_videos)
        trimmed.equals("From your library", ignoreCase = true) ||
            trimmed.equals("Từ thư viện của bạn", ignoreCase = true) ||
            trimmed.equals("ライブラリから", ignoreCase = true) ->
            stringResource(Res.string.shelf_from_your_library)
        trimmed.equals("Charts", ignoreCase = true) ||
            trimmed.equals("Bảng xếp hạng", ignoreCase = true) ||
            trimmed.equals("チャート", ignoreCase = true) ->
            stringResource(Res.string.shelf_charts)
        trimmed.equals("New releases", ignoreCase = true) ||
            trimmed.equals("Bản phát hành mới", ignoreCase = true) ||
            trimmed.equals("最新リリース", ignoreCase = true) ->
            stringResource(Res.string.shelf_new_releases)
        trimmed.equals("Top music videos", ignoreCase = true) ||
            trimmed.equals("Video âm nhạc hàng đầu", ignoreCase = true) ||
            trimmed.equals("人気のミュージック ビデオ", ignoreCase = true) ->
            stringResource(Res.string.shelf_top_music_videos)
        trimmed.equals("For you", ignoreCase = true) ||
            trimmed.equals("Dành cho bạn", ignoreCase = true) ||
            trimmed.equals("あなたへのおすすめ", ignoreCase = true) ->
            stringResource(Res.string.shelf_for_you)
        trimmed.equals("Hits today", ignoreCase = true) ||
            trimmed.equals("Today's Hits", ignoreCase = true) ||
            trimmed.equals("Bản hit hôm nay", ignoreCase = true) ||
            trimmed.equals("今日のヒット曲", ignoreCase = true) ->
            stringResource(Res.string.shelf_hits_today)
        trimmed.equals("Artists on the rise", ignoreCase = true) ||
            trimmed.equals("Nghệ sĩ đang lên", ignoreCase = true) ->
            stringResource(Res.string.shelf_artists_on_the_rise)
        trimmed.equals("Concerts", ignoreCase = true) ||
            trimmed.equals("Buổi hòa nhạc", ignoreCase = true) ||
            trimmed.equals("コンサート", ignoreCase = true) ->
            stringResource(Res.string.shelf_concerts)
        trimmed.startsWith("Shorts", ignoreCase = true) ||
            trimmed.equals("Shorts nổi bật", ignoreCase = true) ||
            trimmed.equals("ショート", ignoreCase = true) ->
            stringResource(Res.string.shelf_shorts)
        trimmed.equals("Trending", ignoreCase = true) ||
            trimmed.equals("Thịnh hành", ignoreCase = true) ||
            trimmed.equals("急上昇", ignoreCase = true) ->
            stringResource(Res.string.shelf_trending)
        else -> title
    }
}
@Composable
internal fun localizeShelfSubtitle(subtitle: String): String {
    val trimmed = subtitle.trim()
    return when {
        trimmed.equals("TOP TUNES RIGHT NOW", ignoreCase = true) ||
            trimmed.equals("Top tunes right now", ignoreCase = true) ||
            trimmed.equals("Giai điệu hàng đầu hiện nay", ignoreCase = true) ||
            trimmed.equals("注目の曲", ignoreCase = true) ->
            stringResource(Res.string.shelf_top_tunes_right_now)
        trimmed.equals("From the community", ignoreCase = true) ||
            trimmed.equals("Từ cộng đồng", ignoreCase = true) ||
            trimmed.equals("コミュニティより", ignoreCase = true) ->
            stringResource(Res.string.shelf_from_the_community)
        trimmed.equals("YouTube Charts", ignoreCase = true) ||
            trimmed.equals("Bảng xếp hạng YouTube", ignoreCase = true) ||
            trimmed.equals("YouTube チャート", ignoreCase = true) ->
            stringResource(Res.string.shelf_youtube_charts)
        else -> subtitle
    }
}

@Composable
internal fun localizeCardSubtitle(subtitle: String): String {
    if (subtitle.isBlank()) return subtitle
    val delimiter = " • "
    val parts = subtitle.split(delimiter)
    val songLabel = stringResource(Res.string.shelf_song_item)
    val singleLabel = stringResource(Res.string.shelf_single)
    val chartLabel = stringResource(Res.string.shelf_chart)
    val playlistLabel = stringResource(Res.string.playlist)
    val localizedParts = parts.map { part ->
        val trimmed = part.trim()
        val lower = trimmed.lowercase(Locale.ROOT)
        when {
            trimmed.equals("Song", ignoreCase = true) || trimmed.equals("Titre", ignoreCase = true) ||
                trimmed.equals("Bài hát", ignoreCase = true) || trimmed.equals("曲", ignoreCase = true) -> songLabel
            trimmed.equals("Single", ignoreCase = true) || trimmed.equals("Đĩa đơn", ignoreCase = true) ||
                trimmed.equals("シングル", ignoreCase = true) -> singleLabel
            trimmed.equals("Chart", ignoreCase = true) || trimmed.equals("Bảng xếp hạng", ignoreCase = true) ||
                trimmed.equals("チャート", ignoreCase = true) -> chartLabel
            trimmed.equals("Playlist", ignoreCase = true) || trimmed.equals("Danh sách phát", ignoreCase = true) ||
                trimmed.equals("再生リスト", ignoreCase = true) -> playlistLabel
            lower.endsWith(" views") || lower.endsWith(" view") || lower.endsWith(" lượt xem") ||
                lower.endsWith(" 回視聴") || lower.endsWith("回視聴") -> {
                val count = trimmed.substringBeforeLast(' ', "").trim()
                if (count.any { it.isDigit() }) stringResource(Res.string.card_views_format, count) else part
            }
            lower.endsWith(" plays") || lower.endsWith(" play") || lower.endsWith(" lượt phát") ||
                lower.endsWith(" 回再生") || lower.endsWith("回再生") -> {
                val count = trimmed.substringBeforeLast(' ', "").trim()
                if (count.any { it.isDigit() }) stringResource(Res.string.card_plays_format, count) else part
            }
            lower.endsWith(" songs") || lower.endsWith(" song") || lower.endsWith(" bài hát") ||
                lower.endsWith(" 曲") || lower.endsWith("曲") -> {
                val count = trimmed.substringBeforeLast(' ', "").trim()
                if (count.any { it.isDigit() }) stringResource(Res.string.card_songs_format, count) else part
            }
            else -> part
        }
    }
    return localizedParts.joinToString(delimiter)
}

/**
 * [leadingCard] rides at the head of the row, ahead of the content — the
 * Library tab's "New playlist" tile, which belongs among the playlists rather
 * than in a bar somewhere above them. [onItemLongPress] opens the album /
 * playlist menu, and is null only where a card points at something with no
 * track list behind it to act on.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Shelf(
    shelf: HomeShelf,
    onItemClick: (ShelfItem) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)? = null,
    leadingCard: (@Composable () -> Unit)? = null,
    currentSong: Song? = null,
    isPlaying: Boolean = false,
) {
    Column(Modifier.padding(bottom = 26.dp)) {
        SectionHeader(shelf.title, shelf.subtitle)
        val isCurrentItem = shelf.items.playingItemMatcher(currentSong)
        ShelfRow(
            contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            leadingCard?.let { card -> item(key = "leading", contentType = "leading") { card() } }
            items(shelf.items, contentType = { "shelf-card" }) { item ->
                if (shelf.layout == ShelfLayout.VIDEO) {
                    VideoShelfCard(
                        item = item,
                        onClick = { onItemClick(item) },
                        onLongPress = onItemLongPress?.let { { it(item) } },
                        isCurrent = isCurrentItem(item),
                        isPlaying = isCurrentItem(item) && isPlaying,
                    )
                } else {
                    ShelfCard(
                        item = item,
                        onClick = { onItemClick(item) },
                        onLongPress = onItemLongPress?.let { { it(item) } },
                        isCurrent = isCurrentItem(item),
                        isPlaying = isCurrentItem(item) && isPlaying,
                    )
                }
            }
        }
    }
}

/**
 * A music video, as the web player lays one out: the thumbnail at its own
 * 16:9 rather than cropped into a square, the title and credit under it. About
 * as tall as the square cards, so a video shelf sits in the feed's rhythm.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VideoShelfCard(
    item: ShelfItem,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)? = null,
    modifier: Modifier = Modifier.width(VIDEO_CARD_WIDTH),
    isCurrent: Boolean = false,
    isPlaying: Boolean = false,
    titleColor: Color = MaterialTheme.colorScheme.onBackground,
    subtitleColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    placeholderColor: Color = MaterialTheme.colorScheme.surfaceVariant,
) {
    Column(
        modifier = modifier
            .longPressMenuClickable(onClick = onClick, onLongClick = onLongPress)
            .contextClick(onLongPress),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(VIDEO_ASPECT)
                .clip(RoundedCornerShape(12.dp))
                .thumbnailBorder(RoundedCornerShape(12.dp))
                .background(placeholderColor),
        ) {
            AsyncImage(
                // Video stills are not resizable googleusercontent art; the
                // largest the row listed is already about card size.
                model = item.thumbnailUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            if (isCurrent && isPlaying) SearchPlayingBars(Modifier.align(Alignment.Center))
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = item.title,
            style = MaterialTheme.typography.titleMedium,
            color = titleColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = localizeCardSubtitle(item.subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = subtitleColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** A music video's frame, or a square one when the listener asked for that — see [VideoThumbnails]. */
val VIDEO_ASPECT: Float get() = if (VideoThumbnails.square) 1f else 16f / 9f

/** Wide enough that a 16:9 card stands about as tall as a square [SHELF_CARD_WIDTH] one. */
val VIDEO_CARD_WIDTH: Dp get() = if (VideoThumbnails.square) SHELF_CARD_WIDTH else 248.dp

/**
 * A card that isn't a thing yet — the dashed "New playlist" tile at the head
 * of the Library's playlist row, sized to sit in line with the covers beside
 * it rather than as a button bolted above them.
 */
@Composable
internal fun NewShelfCard(
    icon: ImageVector,
    label: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier.width(SHELF_CARD_WIDTH),
    /** A full-colour mark drawn in place of [icon], for a card that stands for a brand. */
    logo: DrawableResource? = null,
) {
    Column(
        modifier = modifier.clickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            if (logo != null) {
                // The mark is a disc with the bars cut out, so tinting it
                // leaves the bars clear: white on dark, black on light.
                Icon(
                    painter = painterResource(logo),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.size(44.dp),
                )
            } else {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(34.dp),
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        // Two lines: the action tiles carry a sentence ("Saved to YouTube
        // Music"), and one line at the card's width cut it mid-word.
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * A device-folder card: a flat neutral tile with its glyph on top. One
 * composable for local music, WebDAV and SMB rather than three copies of the
 * same box.
 */
@Composable
private fun ServiceCard(icon: ImageVector) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(40.dp),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ShelfCard(
    item: ShelfItem,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)? = null,
    modifier: Modifier = Modifier.width(SHELF_CARD_WIDTH),
    /** Set on a Library playlist card that's in [AppSettings.pinnedPlaylists][com.music.bitchord.data.settings.AppSettings.pinnedPlaylists]. */
    isPinned: Boolean = false,
    isCurrent: Boolean = false,
    isPlaying: Boolean = false,
) {
    Column(
        modifier = modifier
            .longPressMenuClickable(onClick = onClick, onLongClick = onLongPress)
            .contextClick(onLongPress),
    ) {
        when (item.browseId) {
            "local:downloads" -> ServiceCard(icon = BitChordIcons.Download)
            "local:all" -> ServiceCard(icon = Icons.Rounded.LibraryMusic)
            "local:cache" -> ServiceCard(icon = Icons.Rounded.Cached)
            "local:webdav" -> ServiceCard(icon = Icons.Rounded.Folder)
            "local:smb" -> ServiceCard(icon = Icons.Rounded.Storage)
            else -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .thumbnailBorder(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                ) {
                    // The card's own copy, with the row-size copy of the same
                    // cover standing in if it is slow — see CoverImage.
                    CoverImage(
                        full = item.thumbnailUrl.artworkAt(CARD_ART_PX),
                        small = item.thumbnailUrl.artworkAt(ROW_ART_PX),
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    if (isCurrent && isPlaying) SearchPlayingBars(Modifier.align(Alignment.Center))
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (isPinned) {
                Icon(
                    imageVector = BitChordIcons.Pin,
                    contentDescription = stringResource(Res.string.pinned),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(Modifier.width(4.dp))
            }
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
        val displaySubtitle = localizeCardSubtitle(item.subtitle)
        Text(
            text = displaySubtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * The first screen, drawn in one plain pass.
 *
 * Deliberately not lazy and deliberately not animated: a LazyColumn has to
 * stand its machinery up before it can draw anything, and the skeletons it used
 * to draw first each started their own shimmer. Both are gone from this path.
 * What is left is the heading and the shape of three shelves, which is enough
 * for the page to be on screen while the feed is still being read.
 */
@Composable
private fun HomeFirstDraw(
    title: String?,
    showTitle: Boolean,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding),
    ) {
        if (title != null && showTitle) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.padding(
                    start = PAGE_GUTTER,
                    end = PAGE_GUTTER,
                    top = 8.dp,
                    bottom = 18.dp,
                ),
            )
        }
        repeat(3) {
            Column(Modifier.padding(bottom = 26.dp)) {
                Box(
                    Modifier
                        .padding(horizontal = PAGE_GUTTER)
                        .width(150.dp)
                        .height(18.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                )
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.padding(horizontal = PAGE_GUTTER),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    repeat(4) {
                        Box(
                            Modifier
                                .width(SHELF_CARD_WIDTH)
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                        )
                    }
                }
            }
        }
    }
}
