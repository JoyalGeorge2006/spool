package com.music.bitchord.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Text
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.foundation.gestures.ScrollableState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import com.music.bitchord.ui.AppUi
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.BlendMode
import com.music.bitchord.ui.components.libraryGrid
import com.music.bitchord.ui.components.LIBRARY_GRID_SPACING
import com.music.bitchord.ui.components.ArtworkCaptionScrim
import com.music.bitchord.ui.components.CoverTile
import com.music.bitchord.data.LoadMarks
import com.music.bitchord.data.TopPicksDiag
import com.music.bitchord.ui.components.CardArt
import com.music.bitchord.ui.components.CardGrain
import com.music.bitchord.ui.components.CardPalette
import com.music.bitchord.ui.components.CoverImage
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.GridCells
import com.music.bitchord.ui.components.SHELF_CARD_WIDTH
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.PathOperation
import kotlin.math.exp
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import com.music.bitchord.data.model.CARD_ART_PX
import com.music.bitchord.data.model.HEADER_ART_PX
import com.music.bitchord.data.model.ROW_ART_PX
import com.music.bitchord.data.TrackLog
import com.music.bitchord.data.model.TopPick
import com.music.bitchord.data.model.TopPickKind
import com.music.bitchord.data.model.TopPickMood
import com.music.bitchord.data.model.artworkAt
import com.music.bitchord.data.model.coverStep
import com.music.bitchord.sharedui.resources.*
import org.jetbrains.compose.resources.imageResource
import com.music.bitchord.ui.components.MOTION_FRAME_GAP_MS
import com.music.bitchord.ui.components.PAGE_GUTTER
import com.music.bitchord.ui.components.ShelfRow
import com.music.bitchord.ui.components.SectionHeaderSkeleton
import com.music.bitchord.ui.components.ShimmerBox
import com.music.bitchord.ui.components.contextClick
import com.music.bitchord.ui.components.longPressMenuClickable
import com.music.bitchord.ui.components.thumbnailBorder
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/*
 * Home's "Top Picks for You": Apple Music's lead row of tall cards, each one
 * a station, a mood, an artist or a new release picked for this listener.
 *
 * The two "Made for You" stations are drawn here rather than shipped as video:
 * the same folded-paper chevrons and the fan of shards, as vector paths on a
 * Canvas whose phase is read only in the draw pass, so the animation repaints
 * the card without recomposing it, and stops when the row scrolls away and the
 * card leaves composition.
 */

/** Width over height: Apple's cards are a 3:4 portrait. */
private const val TOP_PICK_RATIO = 0.75f

/** Share of the row a card takes, so the next one shows past it. */
private const val TOP_PICK_FRACTION = 0.60f

/** Held back on a tablet, so a card doesn't blow up into a poster. */
private val TOP_PICK_MAX_WIDTH = 280.dp

private val TopPickShape = RoundedCornerShape(12.dp)

private fun topPickWidth(available: Dp): Dp = minOf(available * TOP_PICK_FRACTION, TOP_PICK_MAX_WIDTH)

/**
 * How many covers the row asks for before it is laid out.
 *
 * One screen's worth: the cards visible at rest, in the order they are drawn.
 * Beyond that the row is scrolling, and a prefetch for a card nobody has
 * scrolled to is bandwidth spent on a guess.
 */
private const val PREFETCH_COVERS = 6

/**
 * The URLs [pick] will ask for when it draws at [cardPx].
 *
 * The prefetch is only worth anything if it asks for the same URL the card
 * then asks for: a size the card does not use is a second download of the same
 * picture, which is worse than no prefetch at all. So each kind is warmed the
 * way it draws - the release and the featured artist at the card's own size
 * through the same crop the card uses, the dials at half a card, which is what
 * one cell of their collage asks for. The collage's circles are sized from the
 * measured card and are left to load on their own rather than guessed at.
 */
/**
 * The identity of one card in the row.
 *
 * The place, not the card: a place's kind and position are fixed for the day,
 * and what it holds changes as data lands. Keying on the title instead meant
 * every pass that filled a card threw that card away and built a new one, which
 * restarted its cover request.
 */
internal fun topPickKey(index: Int, pick: TopPick): String = "$index:${pick.kind}"

internal fun prefetchUrlsFor(pick: TopPick, cardPx: Int): List<String> = when (pick.kind) {
    TopPickKind.LATEST_RELEASE, TopPickKind.NEW_RELEASE_MIX ->
        listOfNotNull(pick.images.firstOrNull().croppedAt(cardPx))
    TopPickKind.FEATURED_ARTIST ->
        listOfNotNull(pick.images.firstOrNull().croppedAt(cardPx), pick.images.firstOrNull().croppedAt(ROW_ART_PX))
    TopPickKind.ARTIST_AND_SIMILAR ->
        listOfNotNull(pick.images.firstOrNull().croppedAt(ART_BLUR_PX))
    else ->
        pick.images.mapNotNull { it.artworkAt(requestPxFor(cardPx / 2)) }
}

@Composable
internal fun TopPicksShelf(
    picks: List<TopPick>,
    /** The account's name, for "Kushagra's Station". Null shows "Your Station". */
    listenerName: String?,
    /** The card, and the title it was showing — the station's name for the queue. */
    onClick: (TopPick, String) -> Unit,
    onLongPress: ((TopPick) -> Unit)?,
    /**
     * The places the row can see and the ones just behind them, as it scrolls.
     *
     * The caller prepares those stations. A card is asked for on approach, not
     * on arrival: asking when it appears is what left a card blank for the
     * length of its own queue request the moment it was scrolled to.
     */
    onApproach: (List<Int>) -> Unit = {},
) {
    val rowState = rememberLazyListState()
    // Two marks for the row's own part of a launch, on the same clock the rest
    // of the app's load marks use: when it composed, and when its first frame
    // reached the screen.
    LaunchedEffect(Unit) { LoadMarks.emit("row.composed", LoadMarks.since("app.start") ?: 0L) }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        LoadMarks.emit("row.first-frame", LoadMarks.since("app.start") ?: 0L)
    }
    // Which cards turned out to have a clip, by index, and which one plays.
    val hasClip = remember(picks) { mutableStateMapOf<Int, Boolean>() }
    var owner by remember(picks) { mutableIntStateOf(-1) }
    // Handed on only once a swipe has come to rest: passing it card to card
    // mid-swipe would start a decoder for every card the row slid past.
    LaunchedEffect(rowState, hasClip) {
        snapshotFlow { rowState.isScrollInProgress to clipOwner(rowState.layoutInfo, hasClip) }
            .collect { (scrolling, next) -> if (!scrolling) owner = next }
    }
    // What the row can see, plus the two places behind it, reported once per
    // change: the row that is coming is prepared before it arrives.
    LaunchedEffect(rowState, picks.size) {
        snapshotFlow {
            val info = rowState.layoutInfo
            val first = info.visibleItemsInfo.firstOrNull()?.index ?: return@snapshotFlow emptyList<Int>()
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: return@snapshotFlow emptyList<Int>()
            ((first - 1)..(last + 2)).filter { it >= 0 && it < picks.size }
        }.distinctUntilChanged().collect { onApproach(it) }
    }
    Column(Modifier.padding(bottom = 26.dp)) {
        SectionHeader(stringResource(Res.string.top_picks_for_you))
        BoxWithConstraints {
            val cardWidth = topPickWidth(maxWidth)
            // What the card's artwork box draws, so its cover is fetched at that
            // size instead of at the header constant it used to share.
            val cardPx = artworkPxFor(cardWidth.value, LocalDensity.current.density)
            // Ask for the covers the moment the row exists, at exactly the size
            // the cards will draw them, instead of waiting for each card to
            // compose. Same request either way, so a card that follows finds
            // its cover already in flight rather than starting one.
            val prefetchContext = coil3.compose.LocalPlatformContext.current
            // Keyed on the URLs, not on the row: the row is published again
            // every time a card fills, and warming the same six covers again on
            // each of those passes bought nothing.
            val prefetch = remember(picks, cardPx) {
                if (cardPx <= 0) emptyList() else picks.asSequence()
                    .flatMap { prefetchUrlsFor(it, cardPx).asSequence() }
                    .distinct()
                    .take(PREFETCH_COVERS)
                    .toList()
            }
            LaunchedEffect(prefetch) {
                if (prefetch.isEmpty()) return@LaunchedEffect
                val loader = coil3.SingletonImageLoader.get(prefetchContext)
                prefetch.forEach { url ->
                    loader.enqueue(
                        coil3.request.ImageRequest.Builder(prefetchContext)
                            .data(url)
                            .build(),
                    )
                }
            }
            PausedWhileScrolling(rowState) {
                ShelfRow(
                    contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    state = rowState,
                ) {
                    itemsIndexed(picks, key = { index, pick -> topPickKey(index, pick) }) { index, pick ->
                        CompositionLocalProvider(
                            LocalClipSlot provides ClipSlot(
                                mayPlay = index == owner,
                                onClipFound = { found -> hasClip[index] = found },
                            ),
                        ) {
                            TopPickCard(
                                pick = pick,
                                listenerName = listenerName,
                                cardPx = cardPx,
                                onClick = onClick,
                                onLongPress = onLongPress?.takeIf { pick.kind == TopPickKind.LATEST_RELEASE },
                                modifier = Modifier.width(cardWidth),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Stands in for the row while it is being built, at the same size, so the feed doesn't jump. */
fun LazyListScope.topPicksSkeleton() {
    item(key = "skeleton:top-picks", contentType = "skeleton") {
        Column(Modifier.padding(bottom = 26.dp)) {
            SectionHeaderSkeleton()
            BoxWithConstraints {
                val cardWidth = topPickWidth(maxWidth)
                LazyRow(
                    contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    userScrollEnabled = false,
                ) {
                    items(2, contentType = { "skeleton-card" }) {
                        ShimmerBox(
                            modifier = Modifier.width(cardWidth).aspectRatio(TOP_PICK_RATIO),
                            shape = TopPickShape,
                        )
                    }
                }
            }
        }
    }
}

/**
 * The Speed dial tiles that have no cover of their own: a 2x2 collage of the
 * first four songs' real covers; fewer than four covers show the lead cover
 * alone. Until covers load it is the neutral placeholder, never a gradient.
 */
/**
 * Source pixels for a surface drawn [widthDp] wide: what it draws, times the
 * screen's density, plus [oversample] to cover the crop and the odd half pixel.
 *
 * The point is that nothing asks for more than it draws. The old constants were
 * one number for every surface in the app, so a quarter of a speed-dial tile
 * fetched the same 480px square as a full-width card — bytes on a slow
 * connection, and a decode the phone paid for and then scaled away.
 */
internal fun artworkPxFor(widthDp: Float, density: Float, oversample: Float = 1.15f): Int =
    coverStep((widthDp * density * oversample).toInt().coerceIn(64, 1600))

/**
 * What to ask the catalogue for, given the pixels a surface draws.
 *
 * Every distinct pixel count is a distinct URL, a distinct disk entry and a
 * distinct download, so a surface asks at a step rather than at its own width:
 * a cover fetched for one surface is then the cover the next one draws. Asking
 * at the drawn width instead, which the collage cells used to do, meant a
 * 101px cell and a 108px cell were two downloads of the same picture.
 */
internal fun requestPxFor(drawnPx: Int): Int = coverStep(drawnPx)

/**
 * The size of the first-stage copy: a few kB, so a tile has the right picture
 * on it within a moment even when nothing is cached yet.
 */
internal const val SMALL_COVER_PX = 64

@Composable
internal fun DialCollageArt(
    images: List<String>,
    modifier: Modifier = Modifier,
    question: Boolean = false,
    /** What the tile is, for the monogram a coverless cell falls back to. */
    title: String = "",
    /** Pixels one of the four cells draws. Each cell asks for its own. */
    cellPx: Int = CARD_ART_PX,
    /** Whether the cells may ask for their covers yet. See [StationQueueArt]. */
    enabled: Boolean = true,
    /** The page's cover timing, when the caller is measuring one. */
    covers: CoverRun? = null,
) {
    Box(modifier) {
        if (images.size < 4) {
            StationQueueArt(
                images,
                Modifier.fillMaxSize(),
                px = cellPx,
                covers = covers,
                title = title,
                enabled = enabled,
            )
        } else {
            Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant)) {
                for (row in 0 until 2) {
                    Row(Modifier.weight(1f).fillMaxWidth()) {
                        for (col in 0 until 2) {
                            CollageCell(
                                url = images[row * 2 + col],
                                px = cellPx,
                                covers = covers,
                                modifier = Modifier.weight(1f).fillMaxSize(),
                                enabled = enabled,
                            )
                        }
                    }
                }
            }
        }
        if (question) {
            // Random Daily: a "?" over a darkened collage of real covers.
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)), contentAlignment = Alignment.Center) {
                Text("?", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 44.sp)
            }
        }
    }
}

/**
 * One quarter of a collage: its own cover, fetched at its own size, with one
 * retry.
 *
 * A cell that failed used to leave a hole in the artwork, because nothing
 * listened for the error at all. It now asks once more after a short wait — a
 * cover that dropped on a bad connection usually arrives on the second ask —
 * and then settles into the flat tone instead of retrying forever.
 */
@Composable
private fun CollageCell(
    url: String?,
    px: Int,
    covers: CoverRun? = null,
    modifier: Modifier = Modifier,
    /** Whether this cell may ask for its cover yet. See [StationQueueArt]. */
    enabled: Boolean = true,
) {
    var attempt by remember(url) { mutableIntStateOf(0) }
    var gaveUp by remember(url) { mutableStateOf(false) }
    var retryPending by remember(url) { mutableStateOf(false) }
    LaunchedEffect(retryPending) {
        if (retryPending) {
            delay(700L)
            attempt += 1
            retryPending = false
        }
    }
    // Each cell arrives the way a station tile's cover does: a short spring
    // rather than a hard cut into the grid.
    var arrived by remember(url) { mutableStateOf(false) }
    var skipPop by remember(url) { mutableStateOf(false) }
    val pop by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (arrived) 1f else 0.92f,
        animationSpec = androidx.compose.animation.core.spring(dampingRatio = 0.45f, stiffness = 3_000f),
        label = "cell-pop",
    )
    var tone by remember(url) { mutableStateOf(CoverColors.of(url)) }
    Box(modifier.background(tone ?: MaterialTheme.colorScheme.surfaceVariant)) {
        if (url != null && !gaveUp && enabled) {
            PerfCounters.imageRequests++
            key(attempt) {
                LaunchedEffect(url, attempt) {
                    if (attempt == 0) {
                        covers?.request(url)
                        TopPicksDiag.coverRequested(url)
                    }
                }
                // One request, at the size the cell draws. A quarter of a tile
                // is already small enough that a 64px copy is not a faster
                // picture, only a second download: four cells were eight
                // requests per collage.
                AsyncImage(
                    model = url.artworkAt(requestPxFor(px)),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().graphicsLayer {
                        scaleX = 1.08f * pop
                        scaleY = 1.08f * pop
                    },
                    onSuccess = { state ->
                        if (!LoadedCovers.firstTime(url)) skipPop = true
                        arrived = true
                        // This is the only image the cell asks for now, so it is
                        // also the moment a cover first drew: the page's own
                        // timing hangs off it.
                        covers?.drawn()
                        TopPicksDiag.coverDrawn(url, state.result.dataSource.name.lowercase())
                        CoverColors.learn(url, state) { colour -> tone = colour }
                        covers?.settled()
                    },
                    onError = {
                        if (attempt == 0) {
                            retryPending = true
                        } else {
                            gaveUp = true
                            TopPicksDiag.coverFailed(url, "gave-up")
                            covers?.settled()
                        }
                    },
                )
            }
        }
    }
}

/** What a card says: the small coloured line, the title, and an optional line under it. */
internal class CardText(val eyebrow: String, val title: String, val subtitle: String)

/**
 * What a place says while the row is still resolving it.
 *
 * A pending place carries its kind and nothing else: no artist, no release, no
 * mix. Every kind it can be still has a name of its own, so the card says that
 * name rather than drawing nothing; a kind that already knows its name - the
 * stations, a mood - keeps the one it would draw anyway.
 */
@Composable
internal fun pendingCardText(pick: TopPick, listenerName: String?): CardText = when (pick.kind) {
    TopPickKind.LATEST_RELEASE ->
        CardText(eyebrow = "", title = stringResource(Res.string.top_pick_new_release), subtitle = "")
    TopPickKind.NEW_RELEASE_MIX ->
        CardText(eyebrow = "", title = stringResource(Res.string.top_pick_new_release_mix), subtitle = "")
    TopPickKind.ARTIST_AND_SIMILAR ->
        CardText(eyebrow = "", title = stringResource(Res.string.top_pick_similar_artists), subtitle = "")
    TopPickKind.FEATURED_ARTIST ->
        CardText(eyebrow = "", title = stringResource(Res.string.top_pick_featured_artist), subtitle = "")
    else -> cardText(pick, listenerName)
}

@Composable
internal fun cardText(pick: TopPick, listenerName: String?): CardText {
    val artist = pick.artistName.orEmpty()
    return when (pick.kind) {
        TopPickKind.LATEST_RELEASE -> CardText(
            eyebrow = stringResource(Res.string.top_pick_new_from, artist),
            title = pick.title,
            subtitle = localizeCardSubtitle(pick.subtitle),
        )
        TopPickKind.PERSONAL_STATION -> CardText(
            eyebrow = stringResource(Res.string.top_pick_made_for_you),
            title = listenerName?.substringBefore(' ')?.takeIf { it.isNotBlank() }
                ?.let { stringResource(Res.string.top_pick_named_station, it) }
                ?: stringResource(Res.string.top_pick_your_station),
            subtitle = "",
        )
        TopPickKind.MOOD -> {
            val mood = pick.mood ?: TopPickMood.FEEL_GOOD
            CardText(
                eyebrow = stringResource(Res.string.top_pick_mood_for_you),
                title = stringResource(mood.titleRes()),
                subtitle = stringResource(mood.lineRes()),
            )
        }
        TopPickKind.ARTIST_AND_SIMILAR -> CardText(
            eyebrow = stringResource(Res.string.top_pick_featuring, artist),
            title = stringResource(Res.string.top_pick_and_similar, artist),
            subtitle = "",
        )
        TopPickKind.FEATURED_ARTIST -> CardText(
            eyebrow = stringResource(Res.string.top_pick_featuring, artist),
            title = pick.title,
            subtitle = pick.subtitle,
        )
        TopPickKind.NEW_RELEASE_MIX -> CardText(
            eyebrow = stringResource(Res.string.top_pick_made_for_you),
            title = pick.title,
            subtitle = pick.subtitle,
        )
        TopPickKind.DISCOVERY_STATION -> CardText(
            eyebrow = stringResource(Res.string.top_pick_made_for_you),
            title = stringResource(Res.string.top_pick_discovery_station),
            subtitle = "",
        )
        TopPickKind.DAILY -> CardText(eyebrow = "", title = "Daily", subtitle = pick.subtitle.ifBlank { "Same all day" })
        TopPickKind.RANDOM_DAILY -> CardText(eyebrow = "", title = "Random Daily", subtitle = "New mix each tap")
        TopPickKind.FRESH -> CardText(eyebrow = "", title = "Fresh", subtitle = pick.subtitle.ifBlank { "Never heard before" })
        TopPickKind.REPLAY_DAILY -> CardText(eyebrow = "", title = "Replay Daily", subtitle = pick.subtitle.ifBlank { "Your most replayed" })
    }
}

/**
 * One real cover over a card's own gradient.
 *
 * Nothing at all until it loads, so the gradient underneath is the loading
 * state; nothing at all if it never loads, so the gradient is the
 * nothing-available state too. A cover that arrives covers it edge to edge.
 */
@Composable
private fun CardCover(url: String?, cardPx: Int) {
    if (url == null) return
    CoverImage(
        full = url.croppedAt(cardPx).whenArtworkReady(),
        small = url.croppedAt(ROW_ART_PX).whenArtworkReady(),
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize(),
        onFullLoadedSource = { source -> TopPicksDiag.coverDrawn(url, source, TopPicksDiag.ART) },
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TopPickCard(
    pick: TopPick,
    listenerName: String?,
    /** Pixels the card's artwork box draws. */
    cardPx: Int,
    onClick: (TopPick, String) -> Unit,
    onLongPress: ((TopPick) -> Unit)?,
    modifier: Modifier,
) {
    // A reserved place still draws. Its own palette wash from the first frame,
    // and the name of the thing it is holding a place for, so a place waiting on
    // its artist page reads as a card on its way rather than as a hole in the
    // row. An empty rounded rectangle is what it used to be, and an empty
    // rectangle is not a card.
    if (pick.pending) {
        CoverTile(
            modifier = modifier.testTag("top-pick-card"),
            ratio = TOP_PICK_RATIO,
            wash = { CardArt(cardPalette(pick.kind, pick.mood), Modifier.fillMaxSize()) },
            caption = {
                CardCaption(pendingCardText(pick, listenerName), Modifier.align(Alignment.BottomStart))
            },
        )
        return
    }
    val text = cardText(pick, listenerName)
    val longPress = onLongPress?.let { { it(pick) } }
    // A drawn card is not a cover that failed to arrive: say which it is.
    LaunchedEffect(pick.kind, pick.title) {
        if (pick.images.isEmpty()) TopPicksDiag.coverNone(pick.kind.name)
    }
    // BitChord's card: the artwork fills the whole card, edge to edge, and the
    // caption sits on its foot. The eyebrow is the kind's own colour on a drawn
    // card and a let-through white on a photo, so the same three lines read on
    // any of them.
    //
    // The caption sits on whatever the card drew, and a card can draw a grid of
    // covers: white type straight on that is unreadable, which is what a scrim
    // under the caption is for. The scrim is a gradient and nothing else - see
    // ArtworkCaptionScrim, whose blurred half is not in the build - so the card
    // is not a haze source. It used to be one, and that crashed: a source inside
    // a lazy list is placed while detached during a scroll, and Haze asks it for
    // its screen position at that moment. A source with no consumer bought
    // nothing but that crash.
    // The same tile Radio's mixes are drawn with: one treatment for every
    // card, and one place it lives. What each kind puts behind its cover is
    // the kind's own business; the cover over it, the scrim and the caption
    // on the foot are not.
    CoverTile(
        modifier = modifier.testTag("top-pick-card"),
        ratio = TOP_PICK_RATIO,
        onClick = { onClick(pick, text.title) },
        onLongClick = longPress,
        wash = {
            when (pick.kind) {
                // The two stations keep their test tag: what those tests prove
                // is that the art is drawn, coloured and the row's 3:4, not how.
                TopPickKind.PERSONAL_STATION, TopPickKind.DISCOVERY_STATION -> {
                    Box(Modifier.fillMaxSize().testTag("station-art-drawn")) {
                        CardArt(cardPalette(pick.kind, pick.mood), Modifier.fillMaxSize())
                    }
                }
                // A mood or a dial card: its own gradient, with one real cover
                // from its own queue over it. No collage anywhere in Top Picks,
                // Random Daily included.
                TopPickKind.MOOD, TopPickKind.DAILY, TopPickKind.FRESH,
                TopPickKind.REPLAY_DAILY, TopPickKind.RANDOM_DAILY ->
                    CardArt(cardPalette(pick.kind, pick.mood), Modifier.fillMaxSize())
                // A card that shows a photograph keeps it, and takes the same
                // grain as the drawn ones: one texture across the row. Its own
                // wash is under the photograph, so the image area is a picture
                // or a wash and never a hole: an artist card waiting on its
                // face used to be a black rectangle for as long as the face
                // took, which on a slow network is most of a minute.
                TopPickKind.ARTIST_AND_SIMILAR -> {
                    CardArt(cardPalette(pick.kind, pick.mood), Modifier.fillMaxSize())
                    ArtistCollageArt(pick.images, Modifier.fillMaxSize())
                    CardGrain(Modifier.fillMaxSize())
                }
                TopPickKind.LATEST_RELEASE, TopPickKind.NEW_RELEASE_MIX -> {
                    CardArt(cardPalette(pick.kind, pick.mood), Modifier.fillMaxSize())
                    ReleaseArt(pick.images.firstOrNull(), Modifier.fillMaxSize(), px = cardPx)
                    CardGrain(Modifier.fillMaxSize())
                }
                TopPickKind.FEATURED_ARTIST -> {
                    CardArt(cardPalette(pick.kind, pick.mood), Modifier.fillMaxSize())
                    // The portrait at the size the card draws, with the row-size
                    // copy of it standing in if it is slow — see CoverImage.
                    LaunchedEffect(pick.images) { TopPicksDiag.coverRequested(pick.images.firstOrNull()) }
                    CoverImage(
                        full = pick.images.firstOrNull().croppedAt(cardPx).whenArtworkReady(),
                        small = pick.images.firstOrNull().croppedAt(ROW_ART_PX).whenArtworkReady(),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                        onFullLoadedSource = { source ->
                            TopPicksDiag.coverDrawn(pick.images.firstOrNull(), source, TopPicksDiag.FACE)
                        },
                    )
                    CardGrain(Modifier.fillMaxSize())
                }
                else -> {
                    CardArt(cardPalette(pick.kind, pick.mood), Modifier.fillMaxSize())
                    DialCollageArt(
                        pick.images,
                        Modifier.fillMaxSize(),
                        question = pick.kind == TopPickKind.RANDOM_DAILY,
                        cellPx = cardPx / 2,
                    )
                    CardGrain(Modifier.fillMaxSize())
                }
            }
        },
        // A drawn card's cover is the one song it is playing; a photograph
        // already is its own cover, and a release is drawn whole above.
        cover = {
            when (pick.kind) {
                TopPickKind.PERSONAL_STATION, TopPickKind.DISCOVERY_STATION,
                TopPickKind.MOOD, TopPickKind.DAILY, TopPickKind.FRESH,
                TopPickKind.REPLAY_DAILY, TopPickKind.RANDOM_DAILY ->
                    CardCover(pick.images.firstOrNull(), cardPx)
                else -> Unit
            }
        },
        caption = {
            CardCaption(text, Modifier.align(Alignment.BottomStart))
        },
    )
}

@Composable
private fun CardCaption(text: CardText, modifier: Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
    ) {
        Text(
            text = text.eyebrow,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 16.sp),
            color = PhotoEyebrow,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = text.title,
            style = MaterialTheme.typography.titleMedium.copy(
                fontSize = 17.sp,
                lineHeight = 21.sp,
                fontWeight = FontWeight.SemiBold,
            ),
            color = Color.White,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (text.subtitle.isNotBlank()) {
            Text(
                text = text.subtitle,
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 16.sp),
                color = Color.White.copy(alpha = 0.86f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** The line above the title on a photo card: white, let through, as on Apple Music's phone app. */
private val PhotoEyebrow = Color.White.copy(alpha = 0.62f)

/**
 * Which of the ten approved palettes a card draws.
 *
 * The stations, the four dailies and the moods the owner named are his, colour
 * for colour. The rest of the mood catalogue is grouped into the nearest of the
 * same ten by family rather than given a colour of its own, so the row stays ten
 * palettes and not thirty. A mood the list does not know draws silver.
 */
private fun cardPalette(kind: TopPickKind, mood: TopPickMood?): CardPalette = when (kind) {
    TopPickKind.PERSONAL_STATION -> CardPalette.Station
    TopPickKind.DISCOVERY_STATION -> CardPalette.DiscoveryStation
    TopPickKind.DAILY -> CardPalette.Daily
    TopPickKind.RANDOM_DAILY -> CardPalette.RandomDaily
    TopPickKind.FRESH -> CardPalette.Fresh
    TopPickKind.REPLAY_DAILY -> CardPalette.ReplayDaily
    TopPickKind.MOOD -> moodPalette(mood)
    else -> CardPalette.MusicVideos
}

private fun moodPalette(mood: TopPickMood?): CardPalette = when (mood) {
    TopPickMood.FOCUS, TopPickMood.WORK, TopPickMood.SLEEP,
    TopPickMood.FEELING_BLUE, TopPickMood.AFTER_HOURS -> CardPalette.Focus
    TopPickMood.CHILL, TopPickMood.RELAX, TopPickMood.ALONE_TIME, TopPickMood.EVENING,
    TopPickMood.HOME, TopPickMood.WELLBEING, TopPickMood.EATING_COOKING,
    TopPickMood.COMMUTING -> CardPalette.Chill
    TopPickMood.PARTY, TopPickMood.SOCIAL, TopPickMood.WEEKEND, TopPickMood.ENERGY,
    TopPickMood.MOTIVATION, TopPickMood.LOVE -> CardPalette.Party
    TopPickMood.FITNESS, TopPickMood.OUTDOORS, TopPickMood.SPORTS,
    TopPickMood.GAMING -> CardPalette.Fresh
    TopPickMood.MORNING, TopPickMood.SUMMERTIME, TopPickMood.HOLIDAY,
    TopPickMood.FEEL_GOOD, TopPickMood.HEARTBREAK -> CardPalette.Daily
    null -> CardPalette.MusicVideos
}

/**
 * A release's card: the cover whole, as a square at the top, and the caption
 * under it on the card's flat base — no blurred bleed of the cover into the
 * caption area.
 *
 * With a [motion] source, the release's motion cover plays over the square
 * once found, dissolving into the still the same way the still does.
 */
@Composable
private fun ReleaseArt(url: String?, modifier: Modifier, px: Int = HEADER_ART_PX) {
    // This card's cover, on the row's cover log.
    LaunchedEffect(url) { TopPicksDiag.coverRequested(url) }
    // How much of the still the clip has covered. Two faded layers stacked
    // would leave the still showing through the clip's own fade, so the still
    // steps out as the clip comes in.
    Box(modifier.background(Color.Black)) {
        // Toned down toward the caption so the white text reads on any cover.
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.6f to Color.Black.copy(alpha = 0.08f),
                        1f to Color.Black.copy(alpha = 0.38f),
                    ),
                ),
        )
        CoverImage(
            full = url.croppedAt(px).whenArtworkReady(),
            small = url.croppedAt(ROW_ART_PX).whenArtworkReady(),
            // The first card cover on screen: the end of "row to covers drawn",
            // and the only honest way to know the art is actually there.
            onFullLoaded = { LoadMarks.emit("topPicks.cover", LoadMarks.since("app.start") ?: 0L) },
            onFullLoadedSource = { source -> TopPicksDiag.coverDrawn(url, source) },
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                // Faded out over its last stretch, so the cover runs into the
                // blur under it instead of ending on a hard line. Offscreen so
                // the mask cuts the cover alone; the cover never animates, so
                // the layer is drawn once and reused while it scrolls.
                .graphicsLayer {
                    compositingStrategy = CompositingStrategy.Offscreen
                    alpha = 1f
                }
                .drawWithContent {
                    drawContent()
                    drawRect(
                        Brush.verticalGradient(0.78f to Color.Black, 1f to Color.Transparent),
                        blendMode = BlendMode.DstIn,
                    )
                },
        )
    }
}

/** The cover size the backdrop is cut from: it ends up 48px wide, so a small copy is plenty. */
private const val BACKDROP_SOURCE_PX = 160

// ---- Made for You stations ---------------------------------------------------

/**
 * Whether Top Picks' and Find Your Mood's artwork may move. Off while the
 * page isn't really being looked at — the app in the background, or Now
 * Playing pulled up over Home — when an endless animation would go on
 * redrawing a page nobody can see. The artwork then holds still where it is
 * and picks up again when the page is back.
 */
val LocalArtworkMotion = compositionLocalOf { true }

/**
 * Whether the page, or the row the artwork sits in, is being scrolled: every
 * loop is a redraw each frame, and a scroll is when the page can least spare
 * one. Handed down as something to ask rather than as a value, because a
 * value would recompose everything under it as each scroll starts and again
 * as it ends — on the very frames the scroll needs. Asked from the loops'
 * own coroutines instead, it recomposes nothing.
 */
val LocalArtworkScrolling = staticCompositionLocalOf<() -> Boolean> { { false } }

/** [content], with [state]'s scrolling added to what [LocalArtworkScrolling] answers. */
@Composable
internal fun PausedWhileScrolling(state: ScrollableState, content: @Composable () -> Unit) {
    val outer = LocalArtworkScrolling.current
    val scrolling = remember(outer, state) { { outer() || state.isScrollInProgress } }
    CompositionLocalProvider(LocalArtworkScrolling provides scrolling, content = content)
}

/**
 * One card's share of its row's clip: whether it [mayPlay], and where it says
 * whether it has one at all. A row of release and artist cards each decoding
 * their own video at once was a decoder per card; the row lets one play.
 */
private class ClipSlot(val mayPlay: Boolean, val onClipFound: (Boolean) -> Unit)

/** The card's [ClipSlot], or null outside a row that shares one out. */
private val LocalClipSlot = compositionLocalOf<ClipSlot?> { null }

/**
 * Which of the cards with a clip the row's slot goes to: the one most fully
 * in view, the earlier one on a tie. -1 when none in view has a clip.
 */
private fun clipOwner(layout: LazyListLayoutInfo, hasClip: Map<Int, Boolean>): Int {
    val start = layout.viewportStartOffset
    val end = layout.viewportEndOffset
    return layout.visibleItemsInfo
        .filter { hasClip[it.index] == true && it.size > 0 }
        .maxByOrNull { (minOf(it.offset + it.size, end) - maxOf(it.offset, start)).toFloat() / it.size }
        ?.index ?: -1
}

/**
 * Whether Top Picks may load its pictures yet. Off while Home is still
 * fetching its own feed: a cold start measured a third of a second slower to
 * Recents with the row's covers and photos decoding alongside it, so the
 * cards paint their colours and captions at once and their pictures follow
 * once the page they sit on has what it needs.
 */
val LocalArtworkImages = compositionLocalOf { true }

/** This image, or nothing yet while [LocalArtworkImages] is holding pictures back. */
@Composable
private fun String?.whenArtworkReady(): String? = if (LocalArtworkImages.current) this else null



/** One full breath of the stations' motion. Slow on purpose: it is a cover, not a spinner. */
private const val STATION_PERIOD_MS = 9_000

/**
 * A 0→1 loop of [periodMs], held wherever it is while [LocalArtworkMotion] is
 * off or [LocalArtworkScrolling] says a scroll is on, and carried on from
 * there after: a loop that went back to its first frame at every scroll would
 * jump. Read it only inside a draw lambda: then a frame of the loop costs a
 * redraw of that one canvas and never a recomposition.
 */
@Composable
private fun loopPhase(periodMs: Int): State<Float> {
    val phase = remember { mutableFloatStateOf(0f) }
    val running = LocalArtworkMotion.current
    val scrolling = LocalArtworkScrolling.current
    LaunchedEffect(running, periodMs, scrolling) {
        if (!running) return@LaunchedEffect
        var last = Long.MIN_VALUE
        while (true) {
            if (scrolling()) {
                // No frames asked for until it's over, so nothing is redrawn;
                // the time spent waiting isn't counted toward the loop.
                snapshotFlow { scrolling() }.first { !it }
                last = Long.MIN_VALUE
            }
            withFrameNanos { now ->
                if (last != Long.MIN_VALUE) {
                    phase.floatValue = (phase.floatValue + (now - last) / (periodMs * 1_000_000f)) % 1f
                }
                last = now
            }
            // A nine-second breath doesn't need every vsync, and each frame of
            // it redraws the page under the glass — see MOTION_FRAME_GAP_MS.
            delay(MOTION_FRAME_GAP_MS)
        }
    }
    return phase
}

/**
 * Keeps a card's drawn artwork as a finished picture between its own frames.
 *
 * With its loop held still for a scroll or for Now Playing passing over, a card
 * still has to be put back on screen on every frame of that movement, and once
 * more for each blur sampling the page. Drawn outright, that was every one of
 * the card's stacked gradient paths each time, for a picture that hadn't
 * changed. As a layer it is one texture, and a frame of the loop itself redraws
 * this canvas without re-recording the card around it.
 */
private val RetainedArt = Modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }

private fun wave(phase: Float, offset: Float): Float = sin(2f * PI.toFloat() * (phase + offset))

/**
 * Whatever a canvas can work out once per size rather than once per frame —
 * brushes, fixed paths — rebuilt only when the card's size changes.
 */
private class SizeCache<T : Any>(private val build: (Size) -> T) {
    private var size = Size.Unspecified
    private var value: T? = null

    fun get(current: Size): T {
        val cached = value
        if (cached != null && current == size) return cached
        size = current
        return build(current).also { value = it }
    }
}

/** Outermost to innermost: where each arrow's tip rests, and its fold's two tones. */
private val PersonalLayers = listOf(
    Triple(1.00f, Color(0xFFFE5E83), Color(0xFFFA6196)),
    Triple(0.66f, Color(0xFFFE5065), Color(0xFFFC657C)),
    Triple(0.43f, Color(0xFFFB594C), Color(0xFFFC776D)),
    Triple(0.21f, Color(0xFFFB6729), Color(0xFFF98A48)),
)

private class PersonalBrushes(val background: Brush, val layers: List<Brush>)

/**
 * The personal station: arrows nested inside one another, all on the left
 * edge and pointing right, warm orange in the middle out to pink. Their tips
 * drift in and out of step, so the stack seems to fold and unfold.
 */
@Composable
internal fun PersonalStationArt(modifier: Modifier) {
    val phase by loopPhase(STATION_PERIOD_MS)
    val path = remember { Path() }
    val brushes = remember {
        SizeCache { size ->
            PersonalBrushes(
                background = Brush.horizontalGradient(
                    0f to Color(0xFFF7334F),
                    0.38f to Color(0xFFFA6094),
                    0.75f to Color(0xFFF02A4A),
                    1f to Color(0xFFEE213D),
                ),
                // Each fold's shading runs to where its tip rests; the tip's
                // swing is small enough that the shading needn't chase it.
                layers = PersonalLayers.map { (rest, deep, light) ->
                    Brush.horizontalGradient(listOf(deep, light), startX = 0f, endX = size.width * rest)
                },
            )
        }
    }
    Canvas(modifier.then(RetainedArt)) {
        val w = size.width
        val h = size.height
        val cached = brushes.get(size)
        drawRect(cached.background)
        PersonalLayers.forEachIndexed { index, (rest, _, _) ->
            // The outer arrow is pinned to the card's edge; the inner ones swing.
            val tip = if (index == 0) rest else rest + 0.07f * wave(phase, index * 0.19f)
            path.reset()
            path.moveTo(0f, 0f)
            path.lineTo(w * tip, h / 2f)
            path.lineTo(0f, h)
            path.close()
            drawPath(path, cached.layers[index])
        }
    }
}

private val DiscoveryTopColors = listOf(
    Color(0xFF3A2496), Color(0xFF2F4FB0), Color(0xFF3B30A0),
    Color(0xFF2E7FB8), Color(0xFF27988A), Color(0xFF3C8DA8),
)
private val DiscoveryBottomColors = listOf(
    Color(0xFF3A2496), Color(0xFF333EA4), Color(0xFF2F62B6),
    Color(0xFF288B99), Color(0xFF3477BA), Color(0xFF42A296),
)

/** Where each shard meets the edge, as a share of the width; the inner ones swing. */
private val DiscoveryEdges = listOf(0f, 0.24f, 0.44f, 0.62f, 0.78f, 0.91f, 1.02f)

private class DiscoveryBrushes(val background: Brush, val top: List<Brush>, val bottom: List<Brush>, val arrow: Brush)

/**
 * The discovery station: a violet arrow across the card with a fan of blue,
 * indigo and teal shards opening around its tip, which sweep slowly to and fro.
 */
@Composable
internal fun DiscoveryStationArt(modifier: Modifier) {
    val phase by loopPhase(STATION_PERIOD_MS)
    val path = remember { Path() }
    val brushes = remember {
        SizeCache { size ->
            val apex = Offset(size.width, size.height / 2f)
            fun shards(edgeY: Float, colors: List<Color>) = (0 until DiscoveryEdges.lastIndex).map { i ->
                val mid = size.width * (DiscoveryEdges[i] + DiscoveryEdges[i + 1]) / 2f
                val base = colors[i % colors.size]
                Brush.linearGradient(listOf(lerp(base, Color.White, 0.10f), base), start = apex, end = Offset(mid, edgeY))
            }
            DiscoveryBrushes(
                background = Brush.linearGradient(
                    listOf(Color(0xFF2A869F), Color(0xFF3477BA)),
                    Offset.Zero,
                    Offset(size.width, size.height),
                ),
                top = shards(0f, DiscoveryTopColors),
                bottom = shards(size.height, DiscoveryBottomColors),
                arrow = Brush.horizontalGradient(
                    0f to Color(0xFF502798),
                    0.55f to Color(0xFF421C88),
                    1f to Color(0xFF4A2292),
                ),
            )
        }
    }
    Canvas(modifier.then(RetainedArt)) {
        val w = size.width
        val h = size.height
        val cached = brushes.get(size)
        drawRect(cached.background)
        fun fan(edgeY: Float, shards: List<Brush>, offset: Float) {
            var previous = DiscoveryEdges[0]
            for (i in 1..DiscoveryEdges.lastIndex) {
                val rest = DiscoveryEdges[i]
                val edge = if (i == DiscoveryEdges.lastIndex) rest else rest + 0.06f * wave(phase, offset + i * 0.11f)
                path.reset()
                path.moveTo(w, h / 2f)
                path.lineTo(w * previous, edgeY)
                path.lineTo(w * edge, edgeY)
                path.close()
                drawPath(path, shards[i - 1])
                previous = edge
            }
        }
        fan(0f, cached.top, 0f)
        fan(h, cached.bottom, 0.5f)

        // The arrow itself, with a darker inner arrow that breathes.
        path.reset()
        path.moveTo(0f, 0f)
        path.lineTo(w, h / 2f)
        path.lineTo(0f, h)
        path.close()
        drawPath(path, cached.arrow)
        val inner = 0.08f + 0.04f * wave(phase, 0.25f)
        path.reset()
        path.moveTo(0f, h * inner)
        path.lineTo(w * (0.9f - inner), h / 2f)
        path.lineTo(0f, h * (1f - inner))
        path.close()
        drawPath(path, DiscoveryInnerArrow)
    }
}

private val DiscoveryInnerArrow = Color(0xFF3C1981).copy(alpha = 0.35f)

// ---- The four dials' covers --------------------------------------------------

/**
 * One breath of a dial cover's motion. Eight seconds: the length of the loops
 * the listener approved, long enough that the bloom drifts rather than sweeps.
 */
private const val DIAL_PERIOD_MS = 8_000

/**
 * Fifteen frames a second, and no more.
 *
 * The bloom is soft and slow enough that the eye cannot tell fifteen from
 * sixty here, and a Top Picks card stays on screen for as long as Home is open:
 * a quarter of the frames is a quarter of the redraws, on the page that can
 * least afford them.
 */
private const val DIAL_FRAME_GAP_MS = 66L

/** The tile's own base: near-black, so the bloom is the only thing with light in it. */
private val DialBase = Color(0xFF0A0A0C)

/** A gaussian at half steps out to three sigma, for a radial brush's stops. */
private val DialFalloff = floatArrayOf(1f, 0.882f, 0.607f, 0.325f, 0.135f, 0.044f, 0.011f)

/**
 * How much of the picture shows through over the near-black base.
 *
 * High enough that the scene reads, low enough that the darkest part of every
 * picture still lands near the base's own black, which is what keeps the foot
 * scrim's type at the contrast it was measured for.
 */
private const val DIAL_BACKDROP_ALPHA = 0.70f

/**
 * What the lobes are worth once there is a picture behind them.
 *
 * Over a bare base the three lobes are the tile's whole colour. Over a scene
 * they would tint it, so they are scaled back to an accent glow: 0.6 of their
 * strength, which is enough for the Material You role to read and little
 * enough that the artwork keeps its own colour.
 */
private const val DIAL_GLOW_OVER_ART = 0.60f

/**
 * The frost's own alpha over a picture.
 *
 * Was 0.85 over a bare bloom, where it had to stand in for a picture. Over a
 * real one it veiled the scene: at 0.85 it lifted the tile's mean luminance
 * 31 percent, at 0.50 15 percent, while the grain it contributes barely moves
 * (speckle amplitude 0.0069 against 0.0055). 0.50 is the largest veil that
 * still reads as grit on the glass rather than haze over the view.
 */
private const val DIAL_FROST_ALPHA = 0.50f

/** Where the shards meet the card's edge, as a share of its width. */
private val DialShardEdges = floatArrayOf(0f, 0.22f, 0.42f, 0.60f, 0.77f, 0.91f, 1.03f)

/** One lobe of a bloom: where it rests, how wide it is, its hue and its strength. */
private data class DialLobe(val x: Float, val y: Float, val sigma: Float, val hue: Color, val strength: Float)

/** A dial's bloom: two or three lobes of one hue family, and how far it dims leftward. */
private class DialBloom(val lobes: List<DialLobe>, val asym: Float)

/**
 * The four dials' covers, as drawn.
 *
 * One construction for all four: a single soft bloom in a near-black tile,
 * with only the hue family changed, so they read as a set on the shelf and
 * still tell apart at a glance: amber for the mix that is the same all day,
 * green for the songs it has never played, violet for what it keeps coming
 * back to, and steel with a cold core for the one that is different every tap.
 */
/**
 * Whether the covers take their hues from the Material You palette.
 *
 * The theme's own colours are the source, not a second set of them: a
 * wallpaper change repaints the scheme, the card recomposes, and the four
 * covers come back in the new palette without a rebuild.
 */
val LocalMaterialYouCovers = compositionLocalOf { false }

/**
 * The same four covers in the theme's palette, when Material You is on.
 *
 * Four different roles, not one colour at four tints, so the dials stay
 * distinguishable at a glance: primary for Daily, tertiary for Fresh,
 * secondary for Replay Daily, and the neutral for Random Daily with the
 * accent as its cold core. Off, the fixed four are exactly as they were.
 */
private fun dynamicDialBloom(kind: TopPickKind, scheme: ColorScheme): DialBloom? {
    val fixed = DialBlooms[kind] ?: return null
    val base = when (kind) {
        TopPickKind.DAILY -> scheme.primary
        TopPickKind.FRESH -> scheme.tertiary
        TopPickKind.REPLAY_DAILY -> scheme.secondary
        TopPickKind.RANDOM_DAILY -> scheme.surfaceVariant
        else -> return null
    }
    val deep = lerp(base, Color.Black, 0.35f)
    val light = if (kind == TopPickKind.RANDOM_DAILY) {
        scheme.primary
    } else {
        lerp(base, Color.White, 0.45f)
    }
    return DialBloom(
        lobes = listOf(
            fixed.lobes[0].copy(hue = base),
            fixed.lobes[1].copy(hue = deep),
            fixed.lobes[2].copy(hue = light),
        ),
        asym = fixed.asym,
    )
}

/**
 * The frost's coarse noise, built once and shared by every tile of a size.
 *
 * A low-resolution field scaled up is what reads as frosted glass; per-pixel
 * noise reads as film grain, and rebuilding either per frame would be a texture
 * allocation on every frame of every tile. Four tiles of one size share this
 * one bitmap: 54 by 71 texels, about 15 kB.
 */
private object FrostTexture {
    private var key = 0
    private var cached: ImageBitmap? = null

    fun of(widthPx: Int, heightPx: Int): ImageBitmap {
        val wanted = widthPx * 100_000 + heightPx
        cached?.let { if (key == wanted) return it }
        val texelsW = (widthPx / 8).coerceIn(8, 96)
        val texelsH = (heightPx / 8).coerceIn(8, 128)
        val image = ImageBitmap(texelsW, texelsH)
        val canvas = androidx.compose.ui.graphics.Canvas(image)
        val paint = androidx.compose.ui.graphics.Paint()
        val random = Random(23)
        for (y in 0 until texelsH) {
            for (x in 0 until texelsW) {
                paint.color = Color.White.copy(alpha = 0.03f + random.nextFloat() * 0.13f)
                canvas.drawRect(Rect(x.toFloat(), y.toFloat(), x + 1f, y + 1f), paint)
            }
        }
        key = wanted
        cached = image
        return image
    }
}

private val DialBlooms: Map<TopPickKind, DialBloom> = mapOf(
    TopPickKind.DAILY to DialBloom(
        listOf(
            DialLobe(0.64f, 0.36f, 0.34f, Color(0xFFFF963A), 0.34f),
            DialLobe(0.44f, 0.50f, 0.26f, Color(0xFFFF5828), 0.22f),
            DialLobe(0.76f, 0.26f, 0.20f, Color(0xFFFFC884), 0.16f),
        ),
        asym = 0.55f,
    ),
    TopPickKind.FRESH to DialBloom(
        listOf(
            DialLobe(0.64f, 0.36f, 0.34f, Color(0xFF70E28E), 0.30f),
            DialLobe(0.44f, 0.50f, 0.26f, Color(0xFF28A874), 0.20f),
            DialLobe(0.76f, 0.26f, 0.20f, Color(0xFFBEF6AA), 0.15f),
        ),
        asym = 0.55f,
    ),
    TopPickKind.REPLAY_DAILY to DialBloom(
        listOf(
            DialLobe(0.64f, 0.36f, 0.34f, Color(0xFF966EFF), 0.34f),
            DialLobe(0.44f, 0.50f, 0.26f, Color(0xFFD25AE6), 0.20f),
            DialLobe(0.76f, 0.26f, 0.20f, Color(0xFF6E5AF5), 0.16f),
        ),
        asym = 0.55f,
    ),
    TopPickKind.RANDOM_DAILY to DialBloom(
        listOf(
            DialLobe(0.64f, 0.36f, 0.34f, Color(0xFF98AAC6), 0.26f),
            DialLobe(0.44f, 0.50f, 0.26f, Color(0xFF6888AC), 0.18f),
            DialLobe(0.76f, 0.28f, 0.18f, Color(0xFF4080FF), 0.24f),
        ),
        asym = 0.60f,
    ),
)

/** Everything a dial cover works out once per size: brushes, paths, and the two dot fields. */
private class DialArt(
    val lobes: List<Pair<Brush, Offset>>,
    val leftDim: Brush,
    val vignette: Brush,
    val shards: List<Pair<Path, Brush>>,
    val foot: Brush,
    val grain: List<Offset>,
    val dots: List<Offset>,
    val frost: ImageBitmap,
    val specks: List<Offset>,
    /** The scene behind the glass, or null on a dial with none. */
    val backdrop: ImageBitmap?,
)

private fun buildDialArt(bloom: DialBloom, size: Size, backdrop: ImageBitmap? = null): DialArt {
    val w = size.width
    val h = size.height
    val bloomCentre = Offset(bloom.lobes.first().x * w, bloom.lobes.first().y * h)
    val lobes = bloom.lobes.map { lobe ->
        val centre = Offset(lobe.x * w, lobe.y * h)
        val stops = Array(DialFalloff.size) { i ->
            (i / (DialFalloff.size - 1).toFloat()) to lobe.hue.copy(alpha = lobe.strength * DialFalloff[i])
        }
        // The brush is built at the lobe's resting width; a frame scales it.
        Brush.radialGradient(*stops, center = centre, radius = (3f * lobe.sigma * w).coerceAtLeast(1f)) to centre
    }
    // The shard fan and the chevron, kept, but sitting inside the bloom rather
    // than being the subject: each plane fades out with the light it crosses.
    val shards = buildList {
        for (edge in floatArrayOf(0f, 1f)) {
            for (i in 0 until DialShardEdges.lastIndex) {
                val path = Path().apply {
                    moveTo(0.97f * w, 0.45f * h)
                    lineTo(w * DialShardEdges[i], edge * h)
                    lineTo(w * DialShardEdges[i + 1], edge * h)
                    close()
                }
                val light = i % 2 == 0
                val hue = if (light) Color.White else Color.Black
                val peak = if (light) 0.032f else 0.048f
                add(
                    path to Brush.radialGradient(
                        0f to hue.copy(alpha = peak),
                        0.55f to hue.copy(alpha = peak * 0.45f),
                        1f to hue.copy(alpha = 0f),
                        center = bloomCentre,
                        radius = 0.95f * w,
                    ),
                )
            }
        }
    }
    // Fine grain over the whole tile, and a dot grid barely there: both are one
    // draw call, both are worked out once for this size.
    val random = Random(11)
    // The coarse field carries the frost now, so the per-pixel layer only has
    // to be a light tooth over it: a quarter of the points this used to draw.
    val grain = List(((w * h) / 64f).toInt().coerceIn(0, 12_000)) {
        Offset(random.nextFloat() * w, random.nextFloat() * h)
    }
    // About one pixel in seven hundred, lifted: the sparkle in frosted glass.
    val specks = List(((w * h) / 700f).toInt().coerceIn(0, 4_000)) {
        Offset(random.nextFloat() * w, random.nextFloat() * h)
    }
    val step = (w / 41.5f).coerceAtLeast(3f)
    val dots = buildList {
        var y = step / 2f
        while (y < h) {
            var x = step / 2f
            while (x < w) {
                add(Offset(x, y))
                x += step
            }
            y += step
        }
    }
    return DialArt(
        lobes = lobes,
        leftDim = Brush.horizontalGradient(
            0f to Color.Black.copy(alpha = bloom.asym * 0.5f),
            1f to Color.Transparent,
            startX = 0f,
            endX = w * 0.82f,
        ),
        vignette = Brush.radialGradient(
            0f to Color.Transparent,
            0.50f to Color.Transparent,
            0.75f to Color.Black.copy(alpha = 0.35f),
            1f to Color.Black.copy(alpha = 0.95f),
            center = bloomCentre,
            radius = w * 0.95f,
        ),
        shards = shards,
        foot = Brush.verticalGradient(
            0.62f to Color.Transparent,
            1f to Color.Black.copy(alpha = 0.62f),
            startY = 0f,
            endY = h,
        ),
        grain = grain,
        dots = dots,
        frost = FrostTexture.of(w.toInt(), h.toInt()),
        specks = specks,
        backdrop = backdrop,
    )
}

/**
 * A 0→1 loop of [DIAL_PERIOD_MS] at fifteen frames a second, held wherever it
 * is while [LocalArtworkMotion] is off or [LocalArtworkScrolling] says a scroll
 * is on, and carried on from where it stopped afterwards.
 */
@Composable
private fun dialPhase(): State<Float> {
    val phase = remember { mutableFloatStateOf(0f) }
    val running = LocalArtworkMotion.current
    val scrolling = LocalArtworkScrolling.current
    LaunchedEffect(running, scrolling) {
        if (!running) return@LaunchedEffect
        var last = Long.MIN_VALUE
        while (true) {
            if (scrolling()) {
                snapshotFlow { scrolling() }.first { !it }
                last = Long.MIN_VALUE
            }
            withFrameNanos { now ->
                if (last != Long.MIN_VALUE) {
                    phase.floatValue = (phase.floatValue + (now - last) / (DIAL_PERIOD_MS * 1_000_000f)) % 1f
                }
                last = now
            }
            delay(DIAL_FRAME_GAP_MS)
        }
    }
    return phase
}

/**
 * What a dial cover's repaint costs, reported every so often.
 *
 * A frame is three gradient blits, one texture and three point batches, and
 * what that comes to in milliseconds is a question only a phone can answer.
 * This times the draw pass itself — recording the commands and setting up the
 * texture, not the GPU's own work after it — and writes a mean and a worst
 * case to the app's own log every 120 frames: once every eight seconds per
 * tile at fifteen a second, which is a line in Copy log rather than a stream
 * in logcat.
 */
private object DialFrameStats {
    private const val REPORT_EVERY = 120
    private var count = 0
    private var totalNanos = 0L
    private var worstNanos = 0L

    @Synchronized
    fun record(nanos: Long) {
        count++
        totalNanos += nanos
        if (nanos > worstNanos) worstNanos = nanos
        if (count < REPORT_EVERY) return
        val meanMs = totalNanos.toDouble() / count / 1_000_000.0
        val worstMs = worstNanos.toDouble() / 1_000_000.0
        TrackLog.d(
            "BitChord",
            "dial cover draw: mean " + ((meanMs * 100).toInt() / 100.0) +
                " ms, worst " + ((worstMs * 100).toInt() / 100.0) + " ms over " + count + " frames",
        )
        count = 0
        totalNanos = 0L
        worstNanos = 0L
    }
}

private fun DrawScope.drawDialArt(art: DialArt, bloom: DialBloom, phase: Float) {
    val startedAt = System.nanoTime()
    val w = size.width
    val h = size.height
    drawRect(DialBase)
    // The picture sits on the base rather than replacing it: the base is what
    // keeps the darkest part of the tile black under the caption.
    art.backdrop?.let { backdrop ->
        drawImage(
            image = backdrop,
            dstOffset = IntOffset.Zero,
            dstSize = IntSize(size.width.toInt(), size.height.toInt()),
            alpha = DIAL_BACKDROP_ALPHA,
            filterQuality = FilterQuality.Low,
        )
    }
    // Over a scene the lobes are an accent glow, not the tile's colour.
    val glow = if (art.backdrop != null) DIAL_GLOW_OVER_ART else 1f
    bloom.lobes.forEachIndexed { index, _ ->
        val (brush, centre) = art.lobes[index]
        // The drift is the preview's: about 5% of the width sideways, 3% of the
        // height vertically, all on the loop's own period, so it wraps.
        val dx = 0.045f * wave(phase, index * 0.34f) * w
        val dy = 0.030f * wave(phase * 2f, index * 0.27f) * h
        val breath = 1f + 0.10f * wave(phase, index * 0.14f)
        val pulse = (1f + 0.06f * wave(phase * 2f, index * 0.21f)).coerceIn(0f, 1f)
        translate(dx, dy) {
            scale(breath, breath, pivot = centre) {
                drawRect(brush, alpha = pulse * glow)
            }
        }
    }
    drawRect(art.leftDim)
    drawRect(art.vignette)
    art.shards.forEach { (path, brush) -> drawPath(path, brush) }
    // The frost sits over the light, under the foot: the bloom is seen through
    // it, which is the whole difference between frosted glass and a gradient.
    drawImage(
        image = art.frost,
        dstOffset = IntOffset.Zero,
        dstSize = IntSize(size.width.toInt(), size.height.toInt()),
        alpha = DIAL_FROST_ALPHA,
        filterQuality = FilterQuality.Low,
    )
    drawRect(art.foot)
    drawPoints(art.specks, PointMode.Points, Color.White, strokeWidth = 1.6f, alpha = 0.10f)
    drawPoints(art.grain, PointMode.Points, Color.White, strokeWidth = 1f, alpha = 0.045f)
    drawPoints(art.dots, PointMode.Points, Color.White, strokeWidth = 1.1f, alpha = 0.035f)
    DialFrameStats.record(System.nanoTime() - startedAt)
}

/**
 * A dial's cover, drawn.
 *
 * A blurred original scene over a near-black tile, one soft glow of two or
 * three hues diffusing through it, a faint shard fan inside the light, the
 * frost's grit over the whole of it, and the foot darkened so the caption's
 * type passes.
 *
 * The scene is a still. Everything that moves is drawn: the glow is three
 * radial brushes whose
 * centres, widths and strengths are read from the loop's phase in the draw
 * pass, so a frame of it repaints this canvas without recomposing the card,
 * and the row scrolling away ends it with the card.
 */
@Composable
internal fun DialCoverArt(kind: TopPickKind, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val materialYou = LocalMaterialYouCovers.current
    val bloom = remember(kind, materialYou, scheme.primary, scheme.secondary, scheme.tertiary, scheme.surfaceVariant) {
        if (materialYou) dynamicDialBloom(kind, scheme) else DialBlooms[kind]
    } ?: return
    // One picture per dial, decoded once: imageResource remembers the bitmap it
    // decoded, so a scroll never decodes anything.
    val backdrop = when (kind) {
        TopPickKind.DAILY -> imageResource(Res.drawable.dial_bg_daily)
        TopPickKind.FRESH -> imageResource(Res.drawable.dial_bg_fresh)
        TopPickKind.REPLAY_DAILY -> imageResource(Res.drawable.dial_bg_replay)
        TopPickKind.RANDOM_DAILY -> imageResource(Res.drawable.dial_bg_random)
        else -> null
    }
    val phase by dialPhase()
    val art = remember(bloom, backdrop) { SizeCache { size -> buildDialArt(bloom, size, backdrop) } }
    Canvas(modifier.then(RetainedArt).testTag("dial-cover-art")) {
        drawDialArt(art.get(size), bloom, phase)
    }
}

/** The approved song-cover treatment, clipped once at the card edge, never stretched. */
@Composable
internal fun StationQueueArt(
    images: List<String>,
    modifier: Modifier = Modifier,
    /** Pixels this box draws, when the caller has already measured it. */
    px: Int? = null,
    /** The page's cover timing, when the caller is measuring one. */
    covers: CoverRun? = null,
    /**
     * What this tile is, for the one state that has no cover to draw: the
     * monogram. A tile is never blank and never a glyph.
     */
    title: String = "",
    /**
     * Whether this tile may ask for its cover yet. A tile below the fold holds
     * its flat colour and asks when it comes within a row of the screen, so the
     * work follows the scroll instead of landing on the first frame.
     */
    enabled: Boolean = true,
) {
    var index by remember(images) { mutableIntStateOf(0) }
    var loaded by remember(images, index) { mutableStateOf(false) }
    var widthPx by remember { mutableIntStateOf(0) }
    val artworkAllowed = LocalArtworkImages.current && enabled
    val url = images.getOrNull(index).takeIf { artworkAllowed }
    // Enough source pixels for the box's own width and the 8% zoom, and no
    // more. The old 640 floor made a 300px tile fetch 640px: twice the bytes
    // for pixels nothing draws. A caller that measured the box passes its
    // figure instead, so the fetch matches the surface exactly.
    val requestPx = requestPxFor(px ?: (widthPx * 1.08f).toInt().coerceIn(64, 1600))
    // Two seconds, then this tile stops waiting. The candidates behind the
    // first are covers the screen has already loaded, so the next attempt is
    // served from memory rather than from the network - which is the whole
    // reason a slow connection can no longer leave a tile empty.
    LaunchedEffect(url, loaded) {
        if (url != null && !loaded) {
            delay(2_000L)
            if (!loaded) index++
        }
    }
    // The cover arrives with a pop rather than a dissolve: he asked to see it
    // land. Scale only, no alpha, so the borrowed cover underneath never
    // shows through as a ghost.
    // A cover that came out of the memory cache is already there: animating it
    // in makes a scroll through cached art look like it is loading again. The
    // tile still counts as loaded either way; it is only the spring it skips.
    var skipPop by remember(url) { mutableStateOf(false) }
    val pop by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (loaded) 1f else 0.92f,
        animationSpec = androidx.compose.animation.core.spring(dampingRatio = 0.45f, stiffness = 3_000f),
        label = "cover-pop",
    )
    // The cover's own colour, flat, under everything: a block of the picture's
    // average reads as the cover arriving rather than as a grey hole.
    var pixels by remember(url) { mutableStateOf(false) }
    var tone by remember(url) { mutableStateOf(CoverColors.of(url)) }
    Box(modifier.testTag(if (loaded) "station-art-loaded" else if (url == null) "station-art-fallback" else "station-art-loading").clip(androidx.compose.ui.graphics.RectangleShape)
        .onSizeChanged { widthPx = it.width }
        .background(tone ?: MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
        // Behind the cover, always: the monogram of what this tile is. It is
        // what shows while a cover is in flight and what stays if none ever
        // comes, so a tile is never an empty box and never a music note.
        MonogramArt(title)
        LaunchedEffect(url) {
            if (url != null) {
                covers?.request(url)
                TopPicksDiag.coverRequested(url)
            }
        }
        if (url != null) {
            PerfCounters.imageRequests++
            // First stage: the 64px copy of the same cover. A few kB, so the
            // tile has the right picture on it almost at once; the size it
            // actually draws lands over the top of this.
            AsyncImage(
                model = remember(url) { url.artworkAt(SMALL_COVER_PX) },
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                onSuccess = { state ->
                    if (!pixels) {
                        pixels = true
                        covers?.drawn()
                        TopPicksDiag.coverDrawn(url, state.result.dataSource.name.lowercase())
                    }
                },
            )
            val context = coil3.compose.LocalPlatformContext.current
            AsyncImage(
                model = remember(url, requestPx) {
                    // Coil 3 has no per-request crossfade switch, so the pop
                    // below rides on the loader's own 200ms fade rather than
                    // replacing it. A hard swap needs the transition set on a
                    // dedicated loader; noted rather than pretended.
                    coil3.request.ImageRequest.Builder(context)
                        .data(url.artworkAt(requestPx))
                        .build()
                },
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().graphicsLayer {
                    val scale = if (skipPop) 1.08f else 1.08f * pop
                    scaleX = scale
                    scaleY = scale
                },
                onSuccess = { state ->
                    if (!LoadedCovers.firstTime(url)) skipPop = true
                    loaded = true
                    if (!pixels) {
                        pixels = true
                        covers?.drawn()
                        TopPicksDiag.coverDrawn(url, state.result.dataSource.name.lowercase())
                    }
                    CoverColors.learn(url, state) { colour -> tone = colour }
                    covers?.settled()
                },
                onError = {
                    TopPicksDiag.coverFailed(url, "gave-up")
                    index++
                    covers?.settled()
                },
            )
        }
    }
}

/**
 * The title's first letter on the theme's container colour.
 *
 * The one thing a tile can show when there is genuinely nothing to show: first
 * launch, offline, an empty borrow pool. A monogram is not a cover and does not
 * pretend to be one; a blank box and a music note were both ruled out.
 */
@Composable
internal fun MonogramArt(title: String) {
    val letter = title.trim().firstOrNull()?.uppercaseChar()?.toString().orEmpty()
    if (letter.isEmpty()) return
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.secondaryContainer), contentAlignment = Alignment.Center) {
        Text(
            text = letter,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            style = MaterialTheme.typography.displaySmall,
        )
    }
}

// ---- Mood for You -------------------------------------------------------------

internal fun TopPickMood.titleRes() = when (this) {
    TopPickMood.ENERGY -> Res.string.mood_energy
    TopPickMood.RELAX -> Res.string.mood_relax
    TopPickMood.FEELING_BLUE -> Res.string.mood_feeling_blue
    TopPickMood.FEEL_GOOD -> Res.string.mood_feel_good
    TopPickMood.FOCUS -> Res.string.mood_focus
    TopPickMood.HEARTBREAK -> Res.string.mood_heartbreak
    TopPickMood.LOVE -> Res.string.mood_love
    TopPickMood.AFTER_HOURS -> Res.string.mood_after_hours
    TopPickMood.ALONE_TIME -> Res.string.mood_alone_time
    TopPickMood.CHILL -> Res.string.mood_chill
    TopPickMood.COMMUTING -> Res.string.mood_commuting
    TopPickMood.EATING_COOKING -> Res.string.mood_eating_cooking
    TopPickMood.EVENING -> Res.string.mood_evening
    TopPickMood.FITNESS -> Res.string.mood_fitness
    TopPickMood.GAMING -> Res.string.mood_gaming
    TopPickMood.HOME -> Res.string.mood_home
    TopPickMood.MORNING -> Res.string.mood_morning
    TopPickMood.MOTIVATION -> Res.string.mood_motivation
    TopPickMood.OUTDOORS -> Res.string.mood_outdoors
    TopPickMood.PARTY -> Res.string.mood_party
    TopPickMood.SLEEP -> Res.string.mood_sleep
    TopPickMood.SOCIAL -> Res.string.mood_social
    TopPickMood.SPORTS -> Res.string.mood_sports
    TopPickMood.SUMMERTIME -> Res.string.mood_summertime
    TopPickMood.HOLIDAY -> Res.string.mood_holiday
    TopPickMood.WEEKEND -> Res.string.mood_weekend
    TopPickMood.WELLBEING -> Res.string.mood_wellbeing
    TopPickMood.WORK -> Res.string.mood_work
}

private fun TopPickMood.lineRes() = when (this) {
    TopPickMood.ENERGY -> Res.string.mood_energy_line
    TopPickMood.RELAX -> Res.string.mood_relax_line
    TopPickMood.FEELING_BLUE -> Res.string.mood_feeling_blue_line
    TopPickMood.FEEL_GOOD -> Res.string.mood_feel_good_line
    TopPickMood.FOCUS -> Res.string.mood_focus_line
    TopPickMood.HEARTBREAK -> Res.string.mood_heartbreak_line
    TopPickMood.LOVE -> Res.string.mood_love_line
    TopPickMood.AFTER_HOURS -> Res.string.mood_after_hours_line
    TopPickMood.ALONE_TIME -> Res.string.mood_alone_time_line
    TopPickMood.CHILL -> Res.string.mood_chill_line
    TopPickMood.COMMUTING -> Res.string.mood_commuting_line
    TopPickMood.EATING_COOKING -> Res.string.mood_eating_cooking_line
    TopPickMood.EVENING -> Res.string.mood_evening_line
    TopPickMood.FITNESS -> Res.string.mood_fitness_line
    TopPickMood.GAMING -> Res.string.mood_gaming_line
    TopPickMood.HOME -> Res.string.mood_home_line
    TopPickMood.MORNING -> Res.string.mood_morning_line
    TopPickMood.MOTIVATION -> Res.string.mood_motivation_line
    TopPickMood.OUTDOORS -> Res.string.mood_outdoors_line
    TopPickMood.PARTY -> Res.string.mood_party_line
    TopPickMood.SLEEP -> Res.string.mood_sleep_line
    TopPickMood.SOCIAL -> Res.string.mood_social_line
    TopPickMood.SPORTS -> Res.string.mood_sports_line
    TopPickMood.SUMMERTIME -> Res.string.mood_summertime_line
    TopPickMood.HOLIDAY -> Res.string.mood_holiday_line
    TopPickMood.WEEKEND -> Res.string.mood_weekend_line
    TopPickMood.WELLBEING -> Res.string.mood_wellbeing_line
    TopPickMood.WORK -> Res.string.mood_work_line
}

/** The emblem's square, in card pixels; [x] and [y] take shares of its side. */
private class Frame(val left: Float, val top: Float, val side: Float) {
    fun x(f: Float) = left + side * f
    fun y(f: Float) = top + side * f
    fun at(x: Float, y: Float) = Offset(x(x), y(y))
    val center get() = Offset(x(0.5f), y(0.5f))
}

/**
 * A mood as BitChord draws it: a flat colour, one pale outline emblem, and the
 * length of the loop that emblem moves on.
 */
private class MoodStyle(
    val background: Color,
    val stroke: Color,
    val periodMs: Int,
    val eyebrow: Color = lerp(stroke, Color.White, 0.35f),
)

private fun TopPickMood.style(): MoodStyle = when (this) {
    TopPickMood.ENERGY -> MoodStyle(Color(0xFF1EBD38), Color(0xFFE2F6A2), 3_000, Color(0xFFE8FF9C))
    TopPickMood.RELAX -> MoodStyle(Color(0xFF31AFF3), Color(0xFFB4E9FF), 5_600, Color(0xFFD6F3FF))
    TopPickMood.FEELING_BLUE -> MoodStyle(Color(0xFF253AB2), Color(0xFF6CC4FF), 3_700, Color(0xFFA9DBFF))
    TopPickMood.FEEL_GOOD -> MoodStyle(Color(0xFFF2A900), Color(0xFFFFE8A0), 4_000, Color(0xFFFFF27A))
    TopPickMood.FOCUS -> MoodStyle(Color(0xFFF28400), Color(0xFFFFD6A4), 3_600, Color(0xFFFFE2B8))
    TopPickMood.HEARTBREAK -> MoodStyle(Color(0xFFEA3520), Color(0xFFFFA690), 2_700, Color(0xFFFFC9BC))
    TopPickMood.LOVE -> MoodStyle(Color(0xFFF34CA0), Color(0xFFFFB8DC), 1_700, Color(0xFFFFD0EA))
    TopPickMood.AFTER_HOURS -> MoodStyle(Color(0xFF3A1F78), Color(0xFFC9B6FF), 4_500)
    TopPickMood.ALONE_TIME -> MoodStyle(Color(0xFF2C6E8C), Color(0xFFA9E2F5), 4_000)
    TopPickMood.CHILL -> MoodStyle(Color(0xFF138A86), Color(0xFFA6F0E6), 5_000)
    TopPickMood.COMMUTING -> MoodStyle(Color(0xFF17855F), Color(0xFFA8EFD0), 2_400)
    TopPickMood.EATING_COOKING -> MoodStyle(Color(0xFFD9621A), Color(0xFFFFD3A8), 3_200)
    TopPickMood.EVENING -> MoodStyle(Color(0xFF2A3A8C), Color(0xFFB8C6FF), 6_000)
    TopPickMood.FITNESS -> MoodStyle(Color(0xFF8DB014), Color(0xFFEFFFA8), 2_000)
    TopPickMood.GAMING -> MoodStyle(Color(0xFF239A2A), Color(0xFFB8FFB0), 6_000)
    TopPickMood.HOME -> MoodStyle(Color(0xFF0E8A6C), Color(0xFFA8F2DB), 4_000)
    TopPickMood.MORNING -> MoodStyle(Color(0xFFF08C1A), Color(0xFFFFE2A6), 5_000)
    TopPickMood.MOTIVATION -> MoodStyle(Color(0xFFC01E4A), Color(0xFFFFB3C6), 1_800)
    TopPickMood.OUTDOORS -> MoodStyle(Color(0xFF4C8A1E), Color(0xFFD4F5A8), 6_000)
    TopPickMood.PARTY -> MoodStyle(Color(0xFFC2287A), Color(0xFFFFC0E0), 3_000)
    TopPickMood.SLEEP -> MoodStyle(Color(0xFF26266E), Color(0xFFC2C6FF), 4_500)
    TopPickMood.SOCIAL -> MoodStyle(Color(0xFFE0507A), Color(0xFFFFD0DE), 3_000)
    TopPickMood.SPORTS -> MoodStyle(Color(0xFF1C6CD0), Color(0xFFB8D8FF), 3_000)
    TopPickMood.SUMMERTIME -> MoodStyle(Color(0xFFFF8C00), Color(0xFFFFE6A8), 8_000)
    TopPickMood.HOLIDAY -> MoodStyle(Color(0xFFC62828), Color(0xFFFFC8C8), 8_000)
    TopPickMood.WEEKEND -> MoodStyle(Color(0xFF7A3CC2), Color(0xFFE2CCFF), 2_400)
    TopPickMood.WELLBEING -> MoodStyle(Color(0xFF36A98A), Color(0xFFC6F7E6), 5_000)
    TopPickMood.WORK -> MoodStyle(Color(0xFF3E63C9), Color(0xFFC4D2FF), 2_000)
}

/**
 * A mood's artwork. [square] is a Find Your Mood tile, where the emblem sits
 * in the middle; otherwise it's a tall Top Picks card and keeps to the part
 * above the caption.
 */
@Composable
internal fun MoodArt(
    mood: TopPickMood,
    modifier: Modifier,
    square: Boolean = false,
    /** Drawn at rest, for a grid of them, and never asks for a frame. */
    still: Boolean = false,
) {
    val style = mood.style()
    val cache = remember(mood) { EmblemCache() }
    // Read only in the draw below, so a frame of the loop redraws this canvas
    // and recomposes nothing.
    val loop = if (still) null else loopPhase(style.periodMs)
    Canvas(if (still) modifier else modifier.then(RetainedArt)) {
        drawRect(style.background)
        val w = size.width
        val h = size.height
        val f = if (square) {
            val side = w * 0.70f
            Frame(left = (w - side) / 2f, top = (h - side) / 2f, side = side)
        } else {
            // Most of the card's width, but never down into the caption: the
            // emblem keeps to the card's top two thirds whatever its proportions.
            val side = minOf(w * 0.84f, h * 0.62f)
            Frame(left = (w - side) / 2f, top = h * 0.37f - side / 2f, side = side)
        }
        val stroke = cache.stroke((if (square) 2.dp else 2.5.dp).toPx())
        drawEmblem(mood, f, loop?.value ?: mood.stillPhase(), style.stroke, stroke, cache)
    }
}

/**
 * Where in its loop a mood's emblem is drawn when it holds still: its start,
 * where nearly every one is whole and at rest, but for the two that are only
 * part-way drawn there.
 */
private fun TopPickMood.stillPhase(): Float = when (this) {
    // The pulse partway along the trace, rather than not yet set out.
    TopPickMood.FITNESS -> 0.55f
    // A line half typed, with the cursor showing.
    TopPickMood.WORK -> 0.6f
    else -> 0f
}

private val TAU = 2f * PI.toFloat()

/**
 * One mood card's drawing state, kept across frames: the emblem's fixed
 * outline is built once per card size instead of on every frame of its loop
 * (the spiral alone is 320 points and a path measure), along with the stroke.
 * [scratch] is for the parts that genuinely change frame to frame.
 */
private class EmblemCache {
    private var builtFor = Size.Unspecified
    private val outline = Path()
    val scratch = Path()
    val segment = Path()
    val measure = PathMeasure()
    var length = 0f
        private set
    private var strokeWidth = -1f
    private var strokeStyle = Stroke()

    /** The mood's fixed outline at [size], built by [build] the first time. */
    fun outline(size: Size, measured: Boolean = false, build: (Path) -> Unit): Path {
        if (size != builtFor) {
            outline.reset()
            build(outline)
            if (measured) {
                measure.setPath(outline, false)
                length = measure.length
            }
            builtFor = size
        }
        return outline
    }

    fun stroke(width: Float): Stroke {
        if (width != strokeWidth) {
            strokeWidth = width
            strokeStyle = Stroke(width = width, cap = StrokeCap.Round, join = StrokeJoin.Round)
        }
        return strokeStyle
    }
}

private fun DrawScope.drawEmblem(
    mood: TopPickMood,
    f: Frame,
    phase: Float,
    color: Color,
    stroke: Stroke,
    cache: EmblemCache,
) {
    val side = f.side
    val path = cache.scratch
    val segment = cache.segment
    when (mood) {
        TopPickMood.ENERGY -> {
            val path = cache.outline(size) { bolt(it, f) }
            // Every loop the bolt flickers: an echo jumps out to either side
            // of it and fades, like a strobe.
            val t = (phase - 0.28f) / 0.26f
            val flash = if (t in 0f..1f) sin(PI.toFloat() * t) else 0f
            if (flash > 0f) {
                translate(left = side * 0.07f * flash) { drawPath(path, color.copy(alpha = 0.55f * flash), style = stroke) }
                translate(left = -side * 0.05f * flash) { drawPath(path, color.copy(alpha = 0.35f * flash), style = stroke) }
            }
            drawPath(path, color, style = stroke)
        }
        TopPickMood.RELAX -> {
            // Three stones, balanced and swaying a little out of step.
            val stones = listOf(
                Triple(0.17f, 0.44f, 0.18f),
                Triple(0.38f, 0.68f, 0.28f),
                Triple(0.66f, 0.84f, 0.36f),
            )
            stones.forEachIndexed { index, (cy, width, height) ->
                val sway = wave(phase, index * 0.22f)
                val center = Offset(f.x(0.5f + 0.015f * sway), f.y(cy))
                rotate(degrees = 4f * sway, pivot = center) {
                    drawOval(
                        color = color,
                        topLeft = Offset(center.x - side * width / 2f, center.y - side * height / 2f),
                        size = Size(side * width, side * height),
                        style = stroke,
                    )
                }
            }
        }
        TopPickMood.FEELING_BLUE -> {
            cache.outline(size, measured = true) { spiral(it, f) }
            val length = cache.length
            // Whole, then unwinding from the top, then drawn back in.
            val from: Float
            val to: Float
            when {
                phase < 0.35f -> { from = 0f; to = length }
                phase < 0.8f -> { from = length * easeInOut((phase - 0.35f) / 0.45f); to = length }
                else -> { from = 0f; to = length * easeInOut((phase - 0.8f) / 0.2f) }
            }
            segment.reset()
            if (to > from) cache.measure.getSegment(from, to, segment, true)
            drawPath(segment, color, style = stroke)
        }
        TopPickMood.FEEL_GOOD -> {
            val path = cache.outline(size) { star(it, f) }
            val pulse = 0.9f + 0.1f * (0.5f + 0.5f * cos(TAU * phase))
            withTransform({
                rotate(8f * wave(phase, 0f), f.center)
                scale(pulse, pulse, f.center)
            }) { drawPath(path, color, style = stroke) }
        }
        TopPickMood.FOCUS -> {
            // Rings drawn in toward the centre: each one shrinks, the innermost
            // fades away and a new one fades in at the edge.
            for (i in 0 until 4) {
                val share = (i + 1 - phase) / 4
                drawCircle(color.copy(alpha = edgeFade(share)), radius = side * 0.5f * share, center = f.center, style = stroke)
            }
        }
        TopPickMood.HEARTBREAK -> {
            val path = cache.outline(size) { heart(it, f) }
            val dash = side * 0.075f
            val gap = side * 0.055f
            drawPath(
                path,
                color,
                style = Stroke(
                    width = stroke.width,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, gap), -phase * (dash + gap) * 2f),
                ),
            )
        }
        TopPickMood.LOVE -> {
            val path = cache.outline(size) { heart(it, f) }
            // Lub-dub: two quick swells, then rest.
            fun bump(at: Float): Float {
                val d = (phase - at) / 0.06f
                return exp(-d * d)
            }
            val beat = 1f + 0.07f * (bump(0.15f) + 0.7f * bump(0.38f))
            scale(beat, beat, f.center) { drawPath(path, color, style = stroke) }
        }
        TopPickMood.AFTER_HOURS -> {
            drawPath(cache.outline(size) { crescent(it, f, 0.42f, 0.52f, 0.34f) }, color, style = stroke)
            listOf(Triple(0.80f, 0.22f, 0.07f), Triple(0.86f, 0.58f, 0.05f), Triple(0.68f, 0.82f, 0.04f))
                .forEachIndexed { index, (x, y, r) ->
                    val twinkle = 0.25f + 0.75f * (0.5f + 0.5f * wave(phase, index / 3f))
                    sparkle(path, f.at(x, y), side * r)
                    drawPath(path, color.copy(alpha = twinkle), style = stroke)
                }
        }
        TopPickMood.ALONE_TIME -> {
            // A drop's ripples spreading out across still water.
            val center = f.at(0.5f, 0.55f)
            for (i in 0 until 4) {
                val share = (i + phase) / 4
                val rx = side * 0.5f * share
                drawOval(
                    color.copy(alpha = edgeFade(share)),
                    topLeft = Offset(center.x - rx, center.y - rx * 0.42f),
                    size = Size(rx * 2f, rx * 0.84f),
                    style = stroke,
                )
            }
        }
        TopPickMood.CHILL -> {
            // Three waves rolling slowly sideways.
            clipRect(f.left, f.top, f.x(1f), f.y(1f)) {
                listOf(0.32f, 0.5f, 0.68f).forEachIndexed { row, y ->
                    path.reset()
                    for (k in 0..80) {
                        val u = k / 80f
                        val py = y + 0.05f * sin(TAU * (u / 0.33f - phase - row * 0.15f))
                        if (k == 0) path.moveTo(f.x(u), f.y(py)) else path.lineTo(f.x(u), f.y(py))
                    }
                    drawPath(path, color, style = stroke)
                }
            }
        }
        TopPickMood.COMMUTING -> {
            // A road to the horizon, its centre line rushing toward you.
            drawLine(color, f.at(0.06f, 0.95f), f.at(0.44f, 0.14f), stroke.width, StrokeCap.Round)
            drawLine(color, f.at(0.94f, 0.95f), f.at(0.56f, 0.14f), stroke.width, StrokeCap.Round)
            drawLine(color, f.at(0.15f, 0.14f), f.at(0.85f, 0.14f), stroke.width, StrokeCap.Round)
            for (k in 0 until 5) {
                val u = (k / 5f + phase) % 1f
                val y0 = 0.18f + 0.77f * u * u
                val y1 = (y0 + 0.02f + 0.08f * u).coerceAtMost(0.95f)
                drawLine(color.copy(alpha = edgeFade(u)), f.at(0.5f, y0), f.at(0.5f, y1), stroke.width, StrokeCap.Round)
            }
        }
        TopPickMood.EATING_COOKING -> {
            // A bowl with steam curling up off it.
            path.reset()
            path.arcTo(Rect(f.x(0.12f), f.y(0.25f), f.x(0.88f), f.y(0.95f)), 0f, 180f, true)
            drawPath(path, color, style = stroke)
            drawLine(color, f.at(0.05f, 0.6f), f.at(0.95f, 0.6f), stroke.width, StrokeCap.Round)
            listOf(0.36f, 0.5f, 0.64f).forEachIndexed { index, x ->
                val rise = (phase + index / 3f) % 1f
                path.reset()
                for (k in 0..30) {
                    val u = k / 30f
                    val px = x + 0.035f * sin(TAU * (u * 1.2f + rise))
                    val py = 0.5f - 0.3f * u - 0.1f * rise
                    if (k == 0) path.moveTo(f.x(px), f.y(py)) else path.lineTo(f.x(px), f.y(py))
                }
                drawPath(path, color.copy(alpha = sin(PI.toFloat() * rise)), style = stroke)
            }
        }
        TopPickMood.EVENING -> {
            // The sun sinking behind the horizon and rising back.
            val horizon = 0.62f
            val sink = 0.1f * (0.5f - 0.5f * cos(TAU * phase))
            clipRect(f.left - side, f.top - side, f.x(2f), f.y(horizon)) {
                drawCircle(color, radius = side * 0.26f, center = f.at(0.5f, horizon - 0.02f + sink), style = stroke)
            }
            drawLine(color, f.at(0.04f, horizon), f.at(0.96f, horizon), stroke.width, StrokeCap.Round)
            drawLine(color, f.at(0.2f, horizon + 0.11f), f.at(0.8f, horizon + 0.11f), stroke.width, StrokeCap.Round)
            drawLine(color, f.at(0.36f, horizon + 0.22f), f.at(0.64f, horizon + 0.22f), stroke.width, StrokeCap.Round)
        }
        TopPickMood.FITNESS -> {
            // A heartbeat trace, a bright pulse running along it.
            val trace = cache.outline(size, measured = true) { out ->
                listOf(0f to 0.55f, 0.28f to 0.55f, 0.36f to 0.42f, 0.44f to 0.76f, 0.52f to 0.18f, 0.6f to 0.84f, 0.67f to 0.55f, 1f to 0.55f)
                    .forEachIndexed { index, (x, y) -> if (index == 0) out.moveTo(f.x(x), f.y(y)) else out.lineTo(f.x(x), f.y(y)) }
            }
            drawPath(trace, color.copy(alpha = 0.3f), style = stroke)
            val length = cache.length
            val head = phase * 1.4f * length
            segment.reset()
            cache.measure.getSegment((head - 0.45f * length).coerceAtLeast(0f), head.coerceAtMost(length), segment, true)
            drawPath(segment, color, style = stroke)
        }
        TopPickMood.GAMING -> {
            // Squares inside squares, turning against each other.
            listOf(0.9f, 0.62f, 0.34f).forEachIndexed { index, size ->
                val turn = (if (index % 2 == 0) 1f else -1f) * phase * 90f
                rotate(turn, f.center) {
                    drawRect(
                        color,
                        topLeft = f.at(0.5f - size / 2f, 0.5f - size / 2f),
                        size = Size(side * size, side * size),
                        style = stroke,
                    )
                }
            }
        }
        TopPickMood.HOME -> {
            val house = cache.outline(size) { out ->
                listOf(0.5f to 0.1f, 0.94f to 0.5f, 0.82f to 0.5f, 0.82f to 0.92f, 0.18f to 0.92f, 0.18f to 0.5f, 0.06f to 0.5f)
                    .forEachIndexed { index, (x, y) -> if (index == 0) out.moveTo(f.x(x), f.y(y)) else out.lineTo(f.x(x), f.y(y)) }
                out.close()
            }
            drawPath(house, color, style = stroke)
            drawRect(color, topLeft = f.at(0.41f, 0.66f), size = Size(side * 0.18f, side * 0.26f), style = stroke)
            // A lamp coming on and off in the window.
            val glow = 0.5f + 0.5f * wave(phase, 0f)
            drawRect(color.copy(alpha = 0.15f + 0.45f * glow), topLeft = f.at(0.27f, 0.56f), size = Size(side * 0.1f, side * 0.1f))
            drawRect(color, topLeft = f.at(0.27f, 0.56f), size = Size(side * 0.1f, side * 0.1f), style = stroke)
        }
        TopPickMood.MORNING -> {
            // The sun coming up, its rays turning.
            val horizon = 0.72f
            val sun = f.at(0.5f, horizon - 0.03f - 0.05f * (0.5f + 0.5f * wave(phase, 0f)))
            clipRect(f.left - side, f.top - side, f.x(2f), f.y(horizon)) {
                drawCircle(color, radius = side * 0.2f, center = sun, style = stroke)
                for (k in 0 until 9) {
                    val angle = PI.toFloat() + (k + 0.5f) * PI.toFloat() / 9f + phase * 0.35f
                    val a = Offset(sun.x + side * 0.28f * cos(angle), sun.y + side * 0.28f * sin(angle))
                    val b = Offset(sun.x + side * 0.38f * cos(angle), sun.y + side * 0.38f * sin(angle))
                    drawLine(color, a, b, stroke.width, StrokeCap.Round)
                }
            }
            drawLine(color, f.at(0.04f, horizon), f.at(0.96f, horizon), stroke.width, StrokeCap.Round)
        }
        TopPickMood.MOTIVATION -> {
            // Chevrons climbing up and out of the frame.
            for (k in 0 until 3) {
                val u = (k / 3f + phase) % 1f
                val y = 0.82f - 0.66f * u
                path.reset()
                path.moveTo(f.x(0.22f), f.y(y + 0.17f))
                path.lineTo(f.x(0.5f), f.y(y))
                path.lineTo(f.x(0.78f), f.y(y + 0.17f))
                drawPath(path, color.copy(alpha = sin(PI.toFloat() * u)), style = stroke)
            }
        }
        TopPickMood.OUTDOORS -> {
            val ridge = cache.outline(size) { out ->
                listOf(0.02f to 0.86f, 0.36f to 0.36f, 0.55f to 0.62f, 0.7f to 0.44f, 0.98f to 0.86f)
                    .forEachIndexed { index, (x, y) -> if (index == 0) out.moveTo(f.x(x), f.y(y)) else out.lineTo(f.x(x), f.y(y)) }
            }
            drawPath(ridge, color, style = stroke)
            drawLine(color, f.at(0.02f, 0.86f), f.at(0.98f, 0.86f), stroke.width, StrokeCap.Round)
            drawCircle(color, radius = side * 0.09f, center = f.at(0.78f + 0.02f * wave(phase, 0.25f), 0.2f + 0.02f * wave(phase, 0f)), style = stroke)
        }
        TopPickMood.PARTY -> {
            // Confetti stars, spinning and popping.
            listOf(
                Triple(0.24f, 0.24f, 0.14f), Triple(0.72f, 0.18f, 0.11f), Triple(0.52f, 0.5f, 0.17f),
                Triple(0.2f, 0.72f, 0.1f), Triple(0.8f, 0.66f, 0.13f), Triple(0.56f, 0.88f, 0.08f),
            ).forEachIndexed { index, (x, y, r) ->
                val pop = 0.85f + 0.15f * wave(phase, index / 6f)
                val spin = (if (index % 2 == 0) 1f else -1f) * phase * 360f
                fivePointStar(path, f.at(x, y), side * r)
                withTransform({
                    rotate(spin, f.at(x, y))
                    scale(pop, pop, f.at(x, y))
                }) { drawPath(path, color, style = stroke) }
            }
        }
        TopPickMood.SLEEP -> {
            // A closed eye, breathing.
            val breath = 1f + 0.04f * wave(phase, 0f)
            scale(breath, breath, f.center) {
                path.reset()
                path.arcTo(Rect(f.x(0.12f), f.y(0.2f), f.x(0.88f), f.y(0.66f)), 10f, 160f, true)
                drawPath(path, color, style = stroke)
                for (k in 0 until 5) {
                    val angle = (30f + k * 30f) * PI.toFloat() / 180f
                    val base = Offset(f.x(0.5f + 0.38f * cos(angle)), f.y(0.43f + 0.23f * sin(angle)))
                    val tip = Offset(base.x + side * 0.08f * cos(angle), base.y + side * 0.1f * sin(angle))
                    drawLine(color, base, tip, stroke.width, StrokeCap.Round)
                }
            }
        }
        TopPickMood.SOCIAL -> {
            // Two circles drifting together and apart.
            val gap = 0.12f + 0.07f * wave(phase, 0f)
            drawCircle(color, radius = side * 0.27f, center = f.at(0.5f - gap, 0.5f), style = stroke)
            drawCircle(color, radius = side * 0.27f, center = f.at(0.5f + gap, 0.5f), style = stroke)
        }
        TopPickMood.SPORTS -> {
            // A ball, spinning.
            val r = side * 0.44f
            drawCircle(color, radius = r, center = f.center, style = stroke)
            path.reset()
            path.addOval(Rect(f.center, r))
            clipPath(path) {
                rotate(phase * 360f, f.center) {
                    drawCircle(color, radius = r * 0.95f, center = Offset(f.center.x - r * 1.25f, f.center.y), style = stroke)
                    drawCircle(color, radius = r * 0.95f, center = Offset(f.center.x + r * 1.25f, f.center.y), style = stroke)
                }
            }
        }
        TopPickMood.SUMMERTIME -> {
            drawCircle(color, radius = side * 0.22f, center = f.center, style = stroke)
            rotate(phase * 30f, f.center) {
                for (k in 0 until 12) {
                    val angle = k * TAU / 12f
                    drawLine(
                        color,
                        Offset(f.center.x + side * 0.31f * cos(angle), f.center.y + side * 0.31f * sin(angle)),
                        Offset(f.center.x + side * 0.46f * cos(angle), f.center.y + side * 0.46f * sin(angle)),
                        stroke.width,
                        StrokeCap.Round,
                    )
                }
            }
        }
        TopPickMood.HOLIDAY -> {
            // A snowflake, turning.
            rotate(phase * 60f, f.center) {
                for (k in 0 until 6) {
                    val angle = k * TAU / 6f
                    val dir = Offset(cos(angle), sin(angle))
                    fun point(d: Float) = Offset(f.center.x + side * d * dir.x, f.center.y + side * d * dir.y)
                    drawLine(color, f.center, point(0.46f), stroke.width, StrokeCap.Round)
                    listOf(0.22f, 0.34f).forEach { d ->
                        val base = point(d)
                        listOf(-0.785f, 0.785f).forEach { turn ->
                            val a = angle + turn
                            drawLine(color, base, Offset(base.x + side * 0.1f * cos(a), base.y + side * 0.1f * sin(a)), stroke.width, StrokeCap.Round)
                        }
                    }
                }
            }
        }
        TopPickMood.WEEKEND -> {
            // A record spinning.
            drawCircle(color, radius = side * 0.46f, center = f.center, style = stroke)
            drawCircle(color, radius = side * 0.16f, center = f.center, style = stroke)
            drawCircle(color, radius = side * 0.025f, center = f.center)
            rotate(phase * 360f, f.center) {
                listOf(0.36f, 0.27f).forEach { r ->
                    val box = Rect(f.center, side * r)
                    drawArc(color, 200f, 70f, false, box.topLeft, box.size, style = stroke)
                    drawArc(color, 20f, 70f, false, box.topLeft, box.size, style = stroke)
                }
            }
        }
        TopPickMood.WELLBEING -> {
            // A lotus, its petals opening with each breath.
            val open = 0.85f + 0.15f * wave(phase, 0f)
            val base = f.at(0.5f, 0.84f)
            listOf(-62f, -31f, 0f, 31f, 62f).forEach { angle ->
                rotate(angle * open, base) {
                    path.reset()
                    path.moveTo(base.x, base.y)
                    path.quadraticTo(f.x(0.66f), f.y(0.52f), f.x(0.5f), f.y(0.14f + (1f - open) * 0.3f))
                    path.quadraticTo(f.x(0.34f), f.y(0.52f), base.x, base.y)
                    drawPath(path, color, style = stroke)
                }
            }
        }
        TopPickMood.WORK -> {
            // A laptop, a line of text being typed and the cursor blinking.
            drawRoundRect(
                color,
                topLeft = f.at(0.16f, 0.18f),
                size = Size(side * 0.68f, side * 0.48f),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(side * 0.03f),
                style = stroke,
            )
            drawLine(color, f.at(0.04f, 0.78f), f.at(0.96f, 0.78f), stroke.width, StrokeCap.Round)
            drawLine(color, f.at(0.16f, 0.66f), f.at(0.04f, 0.78f), stroke.width, StrokeCap.Round)
            drawLine(color, f.at(0.84f, 0.66f), f.at(0.96f, 0.78f), stroke.width, StrokeCap.Round)
            val typed = 0.28f + 0.36f * (phase * 1.25f).coerceAtMost(1f)
            drawLine(color, f.at(0.28f, 0.36f), f.at(0.64f, 0.36f), stroke.width, StrokeCap.Round)
            drawLine(color, f.at(0.28f, 0.48f), f.at(typed, 0.48f), stroke.width, StrokeCap.Round)
            if ((phase * 4f).toInt() % 2 == 0) {
                drawLine(color, f.at(typed + 0.04f, 0.43f), f.at(typed + 0.04f, 0.53f), stroke.width, StrokeCap.Round)
            }
        }
    }
}

/** Fades a ring in at the outer edge and out at the centre. */
private fun edgeFade(share: Float): Float = when {
    share > 0.85f -> (1f - share) / 0.15f
    share < 0.15f -> share / 0.15f
    else -> 1f
}.coerceIn(0f, 1f)

private fun easeInOut(t: Float): Float = 0.5f - 0.5f * cos(PI.toFloat() * t.coerceIn(0f, 1f))

/** Apple's slanted bolt, corner by corner off their artwork. */
private fun bolt(path: Path, f: Frame) {
    val points = listOf(
        0.486f to 0.123f, 0.886f to 0.123f, 0.532f to 0.509f, 0.877f to 0.509f,
        0.114f to 0.895f, 0.409f to 0.614f, 0.105f to 0.614f,
    )
    path.reset()
    points.forEachIndexed { index, (x, y) ->
        if (index == 0) path.moveTo(f.x(x), f.y(y)) else path.lineTo(f.x(x), f.y(y))
    }
    path.close()
}

/** Four points joined by inward curves. */
private fun star(path: Path, f: Frame) {
    path.reset()
    path.moveTo(f.x(0.5f), f.y(0.06f))
    path.quadraticTo(f.x(0.56f), f.y(0.44f), f.x(0.94f), f.y(0.5f))
    path.quadraticTo(f.x(0.56f), f.y(0.56f), f.x(0.5f), f.y(0.94f))
    path.quadraticTo(f.x(0.44f), f.y(0.56f), f.x(0.06f), f.y(0.5f))
    path.quadraticTo(f.x(0.44f), f.y(0.44f), f.x(0.5f), f.y(0.06f))
    path.close()
}

/** The same four-pointed star, small, around [center]. */
private fun sparkle(path: Path, center: Offset, r: Float) {
    path.reset()
    path.moveTo(center.x, center.y - r)
    path.quadraticTo(center.x + r * 0.12f, center.y - r * 0.12f, center.x + r, center.y)
    path.quadraticTo(center.x + r * 0.12f, center.y + r * 0.12f, center.x, center.y + r)
    path.quadraticTo(center.x - r * 0.12f, center.y + r * 0.12f, center.x - r, center.y)
    path.quadraticTo(center.x - r * 0.12f, center.y - r * 0.12f, center.x, center.y - r)
    path.close()
}

private fun fivePointStar(path: Path, center: Offset, r: Float) {
    path.reset()
    for (i in 0 until 10) {
        val radius = if (i % 2 == 0) r else r * 0.45f
        val angle = i * PI.toFloat() / 5f - PI.toFloat() / 2f
        val x = center.x + radius * cos(angle)
        val y = center.y + radius * sin(angle)
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
}

/** A crescent: a disc with a bite taken out of its upper right. */
private fun crescent(path: Path, f: Frame, cx: Float, cy: Float, r: Float) {
    val disc = Path().apply { addOval(Rect(f.at(cx, cy), f.side * r)) }
    val bite = Path().apply { addOval(Rect(f.at(cx + r * 0.5f, cy - r * 0.3f), f.side * r * 0.88f)) }
    path.reset()
    path.op(disc, bite, PathOperation.Difference)
}

/** Two round lobes and straight sides down to a point. */
private fun heart(path: Path, f: Frame) {
    val r = 0.24f
    path.reset()
    path.moveTo(f.x(0.5f), f.y(0.92f))
    path.lineTo(f.x(0.28f - r * 0.707f), f.y(0.30f + r * 0.707f))
    path.arcTo(Rect(f.x(0.28f - r), f.y(0.30f - r), f.x(0.28f + r), f.y(0.30f + r)), 135f, 195f, false)
    path.arcTo(Rect(f.x(0.72f - r), f.y(0.30f - r), f.x(0.72f + r), f.y(0.30f + r)), 210f, 195f, false)
    path.close()
}

/** A coil that narrows as it falls, like Apple's Feeling Blue twister. */
private fun spiral(path: Path, f: Frame) {
    val turns = 5.5f
    val steps = 320
    path.reset()
    for (k in 0..steps) {
        val t = k.toFloat() / steps
        val angle = PI.toFloat() + t * turns * TAU
        val rx = 0.38f * (1f - 0.72f * t)
        val ry = 0.075f * (1f - 0.55f * t)
        val x = f.x(0.5f + rx * cos(angle))
        val y = f.y(0.10f + 0.78f * t + ry * sin(angle))
        if (k == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
}

// ---- Find Your Mood -----------------------------------------------------------

/**
 * Apple Music's Find Your Mood shelf: its seven moods as square tiles, each
 * named under it, and Show all on the heading for the activities as well —
 * the grid [MoodGridPage] lays out. A tile plays that mood's station, the same
 * queue a Mood for You card starts.
 */
@Composable
internal fun FindYourMoodShelf(onClick: (TopPickMood, String) -> Unit, onShowAll: () -> Unit) {
    val rowState = rememberLazyListState()
    Column(Modifier.padding(bottom = 26.dp)) {
        SectionHeader(stringResource(Res.string.find_your_mood), onShowAll = onShowAll)
        ShelfRow(
            contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            state = rowState,
        ) {
            items(TopPickMood.entries.filter { it.isCoreMood }, key = { it.name }, contentType = { "mood" }) { mood ->
                MoodTile(mood, onClick, Modifier.width(SHELF_CARD_WIDTH))
            }
        }
    }
}

/**
 * Every mood and activity, laid out as the Library's Show all grid is — the
 * same columns, card width and spacing — with Apple's seven moods first.
 */
@Composable
fun MoodGridPage(
    gridState: LazyGridState,
    onClick: (TopPickMood, String) -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    /** "India · Malayalam, Tamil": shown as a pill under the title when set. */
    regionLabel: String? = null,
    onRegionClick: () -> Unit = {},
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val grid = libraryGrid(maxWidth - PAGE_GUTTER * 2)
        LazyVerticalGrid(
            columns = GridCells.Fixed(grid.columns),
            state = gridState,
            contentPadding = contentPadding,
            horizontalArrangement = Arrangement.spacedBy(LIBRARY_GRID_SPACING),
            verticalArrangement = Arrangement.spacedBy(20.dp),
            modifier = Modifier.padding(horizontal = PAGE_GUTTER),
        ) {
            item(key = "moods:title", span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                com.music.bitchord.ui.components.V6PageTitle(stringResource(Res.string.find_your_mood))
            }
            if (regionLabel != null) {
                item(key = "moods:region", span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                    MoodRegionCard(regionLabel, onRegionClick)
                }
            }
            gridItems(TopPickMood.entries, key = { it.name }) { mood ->
                MoodTile(mood, onClick, Modifier.fillMaxWidth())
            }
        }
    }
}

/**
 * Country and languages as a full-width card with a Change button.
 *
 * Every colour here is the theme's, not a fixed one. It was written as a dark
 * card with white type, which is what it is on a dark page and what it stayed on
 * a light one: the only surface on Explore that ignored the page it sat on, and
 * it read as broken rather than deliberate. The tokens are chosen to leave the
 * dark page looking exactly as it did - `surfaceContainer` is 0xFF262626 there,
 * the value this card used to hardcode - and to give the light page a light card.
 */
@Composable
fun MoodRegionCard(label: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    val scheme = MaterialTheme.colorScheme
    androidx.compose.foundation.layout.Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(scheme.surfaceContainer)
            .border(1.dp, scheme.outlineVariant, shape)
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(scheme.surfaceContainerHighest), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(22.dp)) {
                val c = scheme.onSurfaceVariant
                val w = 1.6.dp.toPx()
                drawCircle(c, radius = size.minDimension * 0.46f, style = androidx.compose.ui.graphics.drawscope.Stroke(w))
                drawLine(c, Offset(size.width * 0.04f, size.height / 2), Offset(size.width * 0.96f, size.height / 2), w)
                drawOval(c, topLeft = Offset(size.width * 0.33f, size.height * 0.04f),
                    size = androidx.compose.ui.geometry.Size(size.width * 0.34f, size.height * 0.92f),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(w))
            }
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = stringResource(Res.string.explore_region_eyebrow),
                fontSize = 11.5.sp,
                letterSpacing = 0.3.sp,
                color = scheme.onSurfaceVariant,
            )
            Text(
                text = label,
                fontSize = 16.sp,
                fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                color = scheme.onSurface,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
        }
        ChangeButton(onClick)
    }
}

@Composable
private fun ChangeButton(onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Box(
        Modifier.clip(RoundedCornerShape(17.dp)).background(scheme.surfaceContainerHighest).padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Text(
            text = stringResource(Res.string.explore_region_change) + "  \u203a",
            fontSize = 13.sp,
            color = scheme.onSurface,
        )
    }
}

/** A mood's square tile and its name under it, sized like a [ShelfCard]. */
@Composable
private fun MoodTile(mood: TopPickMood, onClick: (TopPickMood, String) -> Unit, modifier: Modifier) {
    val title = stringResource(mood.titleRes())
    Column(modifier.clickable { onClick(mood, title) }) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(12.dp))
                .thumbnailBorder(RoundedCornerShape(12.dp)),
        ) {
            // Still. A shelf of tiles each breathing on its own loop kept the
            // page under the glass bars redrawing — and the bars' blur with
            // it — for as long as the shelf was in view; the motion is Top
            // Picks' own, one card at a time.
            MoodArt(mood, Modifier.fillMaxSize(), square = true)
            Icon(
                painter = painterResource(Res.drawable.ic_logo),
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 8.dp, end = 8.dp)
                    .height(11.dp)
                    .aspectRatio(1f),
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

// ---- Featuring … & Similar Artists ----------------------------------------------

/**
 * The artist in a large circle, with up to two related artists in smaller
 * ones beneath it, on the flat neutral tile every other stand-in art uses.
 *
 * Still, unlike the single-artist photo card: an artist's clip is shot for a
 * full portrait frame, and cut down to a circle among other faces it reads as
 * a small moving tile rather than the artist.
 */
@Composable
internal fun ArtistCollageArt(
    images: List<String>,
    modifier: Modifier,
) {
    // The artist's own picture fills the card behind the circles. It is loaded
    // at a thumbnail's size and stretched to the card, so the blur lives in the
    // bitmap the loader hands back rather than in a live backdrop effect: Haze
    // inside a lazy list is what crashed this card, and a stretched 64-pixel
    // copy is both cheaper and incapable of throwing.
    val backdrop = images.firstOrNull() ?: images.getOrNull(1)
    BoxWithConstraints(
        modifier.background(MaterialTheme.colorScheme.surfaceVariant),
    ) {
        val w = maxWidth
        val h = maxHeight
        if (backdrop != null) {
            LaunchedEffect(backdrop) { TopPicksDiag.coverRequested(backdrop) }
            AsyncImage(
                model = backdrop.croppedAt(ART_BLUR_PX).whenArtworkReady(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                onSuccess = { state ->
                    TopPicksDiag.coverDrawn(backdrop, state.result.dataSource.name.lowercase(), TopPicksDiag.FACE)
                },
                onError = { TopPicksDiag.coverFailed(backdrop, "backdrop", TopPicksDiag.FACE) },
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = ART_BLUR_OVERSCAN
                        scaleY = ART_BLUR_OVERSCAN
                    },
            )
            // Darkened towards the foot, where the eyebrow and the title sit,
            // and just enough at the top that a pale photograph still holds the
            // circles. The type is white on every card in the row, so the card
            // has to earn that.
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.22f),
                            0.55f to Color.Black.copy(alpha = 0.34f),
                            1f to Color.Black.copy(alpha = 0.74f),
                        ),
                    ),
            )
        }
        // Centre x, centre y (as shares of the card) and diameter (of its width).
        val slots = when (images.size) {
            0 -> emptyList()
            1 -> listOf(Triple(0.5f, 0.34f, 0.66f))
            2 -> listOf(Triple(0.40f, 0.28f, 0.60f), Triple(0.72f, 0.52f, 0.36f))
            else -> listOf(Triple(0.37f, 0.257f, 0.594f), Triple(0.76f, 0.48f, 0.333f), Triple(0.457f, 0.608f, 0.29f))
        }
        slots.zip(images).forEach { (slot, url) ->
            val (cx, cy, d) = slot
            val diameter = w * d
            val circle = Modifier
                .offset(x = w * cx - diameter / 2, y = h * cy - diameter / 2)
                .size(diameter)
                .clip(CircleShape)
            LaunchedEffect(url) { TopPicksDiag.coverRequested(url) }
            AsyncImage(
                model = url.croppedAt(if (d > 0.5f) HEADER_ART_PX else CARD_ART_PX).whenArtworkReady(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = circle.background(Color.Black.copy(alpha = 0.18f)),
                onSuccess = { state ->
                    TopPicksDiag.coverDrawn(url, state.result.dataSource.name.lowercase(), TopPicksDiag.FACE)
                },
                onError = { TopPicksDiag.coverFailed(url, "circle", TopPicksDiag.FACE) },
            )
        }
    }
}

/** The size the backdrop is asked for before it is stretched: a blur, in pixels. */
private const val ART_BLUR_PX = 64

/** How far past the card the stretched backdrop is drawn, so its rim is clipped. */
private const val ART_BLUR_OVERSCAN = 1.12f

private val GOOGLE_SIZE_SUFFIX = Regex("""=w\d+-h\d+[^/?]*$""")

/**
 * Artwork cut to the card's own shape by Google's image server rather than by
 * the view. An artist's header picture is a wide banner; asked for a portrait
 * or a square with `-p`, the server crops it around the subject, which a
 * centre crop of the banner does not. Anything else is sized as usual.
 */
private fun String?.croppedAt(width: Int, height: Int = width): String? {
    if (this == null) return null
    // Apple Music's photos: the last path segment is the size. Their artist
    // portraits are square, and asking for a portrait crop gets the square
    // back anyway, so the square is asked for and the card crops it.
    if ("mzstatic.com/image/thumb/" in this) {
        val side = maxOf(width, height)
        return substringBeforeLast('/') + "/${side}x${side}cc.jpg"
    }
    return if (GOOGLE_SIZE_SUFFIX.containsMatchIn(this)) {
        replace(GOOGLE_SIZE_SUFFIX, "=w$width-h$height-p-l90-rj")
    } else {
        artworkAt(maxOf(width, height))
    }
}
