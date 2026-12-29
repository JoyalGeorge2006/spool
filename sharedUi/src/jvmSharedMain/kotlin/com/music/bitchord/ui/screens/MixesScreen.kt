package com.music.bitchord.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.music.bitchord.data.LoadMarks
import com.music.bitchord.data.model.CARD_ART_PX
import com.music.bitchord.data.model.HEADER_ART_PX
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.KeyedMix
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.UiState
import com.music.bitchord.data.model.artworkAt
import com.music.bitchord.sharedui.resources.*
import com.music.bitchord.ui.components.CoverTile
import com.music.bitchord.ui.components.MessageState
import com.music.bitchord.ui.components.PAGE_GUTTER
import com.music.bitchord.ui.components.PullToRefresh
import com.music.bitchord.ui.components.ShelfRow
import com.music.bitchord.ui.components.SignInBanner
import com.music.bitchord.ui.components.contextClick
import com.music.bitchord.ui.components.feedSkeleton
import com.music.bitchord.ui.components.longPressMenuClickable
import com.music.bitchord.ui.components.thumbnailBorder
import com.music.bitchord.ui.theme.rememberArtworkPalette
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/**
 * YouTube Music's "Mixed for you" cards, laid out the way Apple Music lays out
 * its stations rather than as the web player's one undivided grid.
 *
 * The page is a single flat list of mixes, and it sorts itself into three kinds
 * by name (see [groupMixes]): the handful of named mixes everyone gets, the
 * My Mixes made from this listener's taste, and the mood mixes. Each kind gets
 * the shape that suits how many there are and how personal they are — tiles,
 * a feature carousel, and a shelf per mood.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MixesScreen(
    /** The large heading, drawn where Explore and Library draw theirs; null for none. */
    title: String?,
    state: UiState<List<KeyedMix>>,
    signedIn: Boolean,
    listState: LazyListState,
    onItemClick: (ShelfItem) -> Unit,
    onRetry: () -> Unit,
    onSignIn: () -> Unit,
    refreshing: Boolean,
    onRefresh: () -> Unit,
    pullState: PullToRefreshState,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    /** Holding a card: the playlist menu, as on Home. */
    onItemLongPress: ((ShelfItem) -> Unit)? = null,
    /**
     * Deep Cuts, drawn as the grid's first tile: a station this phone builds
     * rather than a mix the account returns, so it has no id to open.
     */
    onDeepCuts: (() -> Unit)? = null,
    /**
     * Real covers per mix, by the mix's browseId, as their own queues answer.
     * A mix with none yet draws its blurred wash, so the page never waits.
     */
    covers: Map<String, List<String>> = emptyMap(),
) {
    val sections = remember(state) { (state as? UiState.Success)?.data?.let(::groupMixes) }
    // The tab's first frame, then its content: timed from the tap, begun in the
    // activity. The skeleton landing is one number; a station tile on screen is
    // the one a listener is waiting for.
    LoadMarks.emit("radio.frame1", LoadMarks.since("radio.tap") ?: 0L)
    if (state is UiState.Success) {
        LoadMarks.emit("radio.firstdraw", LoadMarks.since("radio.tap") ?: 0L)
    }
    PullToRefresh(
        refreshing = refreshing,
        onRefresh = onRefresh,
        state = pullState,
        modifier = modifier,
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding,
        ) {
            if (title != null) {
                item(key = "title") {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.displayLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        // Explore's exact spacing, so the heading stays put when
                        // switching between the tabs that carry one.
                        modifier = Modifier.padding(
                            start = PAGE_GUTTER,
                            end = PAGE_GUTTER,
                            top = 8.dp,
                            bottom = 14.dp,
                        ),
                    )
                }
            }
            // Every mix here is made from an account's listening; signed out
            // there is nothing to show but the way in.
            if (!signedIn) {
                item(key = "sign-in") { SignInBanner(onSignIn = onSignIn) }
                return@LazyColumn
            }
            when (state) {
                is UiState.Loading -> feedSkeleton()
                is UiState.Error -> item(key = "error") {
                    MessageState(state.message, actionLabel = stringResource(Res.string.retry), onAction = onRetry)
                }
                is UiState.Success -> {
                    if (sections == null || sections.isEmpty) {
                        item(key = "empty") { MessageState(stringResource(Res.string.mixes_none)) }
                    } else {
                        if (sections.stations.isNotEmpty() || onDeepCuts != null) {
                            item(key = "stations") {
                                StationGrid(sections.stations, onItemClick, onItemLongPress, onDeepCuts, covers)
                            }
                        }
                        if (sections.yours.isNotEmpty()) {
                            item(key = "yours") {
                                FeatureCarousel(
                                    title = stringResource(Res.string.mixes_yours),
                                    items = sections.yours,
                                    onItemClick = onItemClick,
                                    onItemLongPress = onItemLongPress,
                                )
                            }
                        }
                        // A shelf per mood, its Supermix first — Home's own shelf,
                        // so these rows read exactly like the feed's.
                        sections.moods.forEach { mood ->
                            item(key = "mood:${mood.key}") {
                                Shelf(
                                    shelf = HomeShelf(title = mood.name, items = mood.items),
                                    onItemClick = onItemClick,
                                    onItemLongPress = onItemLongPress,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * The named mixes as square tiles, three across (six on a wide screen), the
 * way Apple Music opens with its stations.
 */
@Composable
private fun StationGrid(
    items: List<ShelfItem>,
    onItemClick: (ShelfItem) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)?,
    onDeepCuts: (() -> Unit)? = null,
    covers: Map<String, List<String>> = emptyMap(),
) {
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = PAGE_GUTTER)
            .padding(bottom = 26.dp),
    ) {
        val columns = if (maxWidth >= WIDE_GRID_WIDTH) 6 else 3
        // Deep Cuts leads the grid. It has no artwork of its own - it is built
        // from this phone's own listening, not fetched from the account - so it
        // draws as a tile draws without one: the mark, and its name.
        val deepCuts = onDeepCuts?.let {
            ShelfItem(
                title = stringResource(Res.string.deep_cuts),
                subtitle = stringResource(Res.string.deep_cuts_subtitle),
                thumbnailUrl = null,
                videoId = null,
                browseId = null,
            )
        }
        val tiles = buildList {
            items.forEach { item -> add(item to { onItemClick(item) }) }
            // Last, not first: it keeps the mixes he already knows where they are.
            if (deepCuts != null) add(deepCuts to { onDeepCuts.invoke() })
        }
        // One column's width, worked out once, so a short last row can be
        // centred instead of ending on an empty cell. The account returns only
        // the mixes it has - four of the six named ones is normal - and the
        // empty cell that used to sit beside them read as a mix that failed to
        // load. Five tiles on a phone are three and two, centred.
        val tile = (maxWidth - TILE_SPACING * (columns - 1)) / columns
        Column(verticalArrangement = Arrangement.spacedBy(TILE_SPACING)) {
            tiles.chunked(columns).forEachIndexed { rowIndex, row ->
                val inset = gridRowInset(columns, row.size, tile)
                Row(horizontalArrangement = Arrangement.spacedBy(TILE_SPACING)) {
                    if (inset > 0.dp) Spacer(Modifier.width(inset))
                    row.forEachIndexed { columnIndex, (item, click) ->
                        StationTile(
                            item = item,
                            onClick = click,
                            onLongPress = onItemLongPress?.let { { it(item) } },
                            modifier = Modifier.width(tile),
                            // The grid's top-left tile: the first station a
                            // listener sees, and what "time to the first tile"
                            // is measured to.
                            isFirst = rowIndex == 0 && columnIndex == 0,
                            covers = item.browseId?.let { covers[it] }.orEmpty(),
                        )
                    }
                    if (inset > 0.dp) Spacer(Modifier.width(inset))
                }
            }
        }
    }
}

/**
 * One named mix, as a station: a real song cover from its own queue over the
 * mix's own wash, the BitChord mark in the middle, and its name along the foot.
 *
 * The wash is what shows while the queue behind the mix is still being asked:
 * the mix's own artwork loaded tiny, so stretching it to the tile already
 * loses every edge — which is the whole effect on Android below 12, where
 * [blur] draws nothing. On 12 and up the blur on top smooths the stretched
 * pixels further. It is scaled past the tile so the blur's soft rim falls
 * outside the clip. The tile itself is [CoverTile], the one Home's cards are
 * drawn with, so the treatment cannot drift between the two screens again.
 */
@Composable
private fun StationTile(
    item: ShelfItem,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)?,
    modifier: Modifier = Modifier,
    /** The grid's first tile, whose placement and cover are timed. */
    isFirst: Boolean = false,
    /** Real covers from this mix's own queue; empty until they arrive. */
    covers: List<String> = emptyList(),
) {
    if (isFirst) LoadMarks.emit("radio.tile1", LoadMarks.since("radio.tap") ?: 0L)
    // The same tile Home's cards are drawn with: the mix's own wash underneath,
    // a real song cover from its own queue over it, and the name on the foot.
    // A mix with no cover yet, or none ever, keeps the wash.
    CoverTile(
        modifier = modifier,
        onClick = onClick,
        onLongClick = onLongPress,
        wash = {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Brush.linearGradient(DEEP_CUTS_WASH)),
            )
            // While the queue behind a mix is still being asked, the mix's own
            // account artwork stands in, blurred: the tile reads as itself
            // rather than as a colour. Scaled past the tile so the blur's soft
            // rim falls outside the clip.
            if (covers.isEmpty() && item.thumbnailUrl != null) {
                AsyncImage(
                    model = item.thumbnailUrl.artworkAt(TILE_BLUR_ART_PX),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    onSuccess = {
                        if (isFirst) LoadMarks.emit("radio.art1", LoadMarks.since("radio.tap") ?: 0L)
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = TILE_BLUR_OVERSCAN
                            scaleY = TILE_BLUR_OVERSCAN
                        }
                        .blur(TILE_BLUR_RADIUS),
                )
            }
        },
        cover = {
            if (covers.isNotEmpty()) {
                // A real song cover from the mix's own queue, the way a Home
                // dial draws its own: the mix's wash behind it while it loads,
                // and the cover over it once it lands. No blur here, this is
                // the picture.
                AsyncImage(
                    model = covers.first().artworkAt(CARD_ART_PX),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    onSuccess = {
                        if (isFirst) LoadMarks.emit("radio.art1", LoadMarks.since("radio.tap") ?: 0L)
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        },
        // A light veil, so a pale cover still carries the white mark and name.
        // Radio's mark sits in the middle of the tile, not on its foot, so the
        // foot scrim Home's cards carry would darken half a tile to no purpose.
        scrim = false,
        veil = {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = TILE_VEIL_ALPHA)),
            )
        },
        caption = {
            // The mark is centred in the room the name leaves above it, not in
            // the whole tile, so it sits in the middle of what is actually empty.
            Column(Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(Res.drawable.ic_logo),
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier
                            .fillMaxWidth(TILE_LOGO_FRACTION)
                            .aspectRatio(LOGO_ASPECT),
                    )
                }
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp)
                        .padding(bottom = 9.dp),
                )
            }
        },
    )
}

/**
 * Cards a size up from Home's, each with its caption on a band tinted from its
 * own artwork — Apple Music's On Air Now, at a fixed width so a tablet shows
 * more of them rather than the same few blown up.
 */
@Composable
private fun FeatureCarousel(
    title: String,
    items: List<ShelfItem>,
    onItemClick: (ShelfItem) -> Unit,
    onItemLongPress: ((ShelfItem) -> Unit)?,
) {
    Column(Modifier.padding(bottom = 26.dp)) {
        SectionHeader(title)
        ShelfRow(
            contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            items(items, key = { it.browseId ?: it.title }, contentType = { "mix-item" }) { item ->
                FeatureCard(
                    item = item,
                    onClick = { onItemClick(item) },
                    onLongPress = onItemLongPress?.let { { it(item) } },
                    modifier = Modifier.width(FEATURE_CARD_WIDTH),
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FeatureCard(
    item: ShelfItem,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val palette = rememberArtworkPalette(item.thumbnailUrl, artPx = HEADER_ART_PX)
    val shape = RoundedCornerShape(FEATURE_CORNER)
    Column(
        modifier = modifier
            .clip(shape)
            .thumbnailBorder(shape)
            .background(palette.wash)
            .longPressMenuClickable(onClick = onClick, onLongClick = onLongPress)
            .contextClick(onLongPress),
    ) {
        AsyncImage(
            model = item.thumbnailUrl.artworkAt(HEADER_ART_PX),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .background(MaterialTheme.colorScheme.surfaceVariant),
        )
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleMedium,
                color = palette.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = localizeCardSubtitle(item.subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = palette.onBackgroundVariant,
                // Two lines held even when the credit is short, so every card
                // in the row stands the same height.
                minLines = 2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * One mood's mixes: its Supermix first, then the numbered ones in order.
 *
 * @property key the mood's English name, lower-case — stable across languages.
 * @property name the heading, in the language the mixes are shown in.
 */
internal data class MoodMixes(val key: String, val name: String, val items: List<ShelfItem>)

/** The mixes sorted into the page's three kinds; see [groupMixes]. */
internal class MixSections(
    val stations: List<ShelfItem>,
    val yours: List<ShelfItem>,
    val moods: List<MoodMixes>,
) {
    val isEmpty: Boolean get() = stations.isEmpty() && yours.isEmpty() && moods.isEmpty()
}

/**
 * Sorts the "Mixed for you" cards by name, since the page itself lists them in
 * one undivided run.
 *
 * Sorted by each card's English title, which says what kind of mix it is in
 * every language the app is shown in; the cards keep their own titles to show.
 *
 * - The named mixes ([SIGNATURE_MIXES]) become the tiles, in a fixed order.
 * - A mood's mixes — "Feel Good Supermix", "Feel Good Mix 1", "Feel Good Mix
 *   2" — are gathered under the name in front of them, in the order the page
 *   first names each mood; the heading is worked out from the shown titles
 *   (see [moodHeading]).
 * - Everything else is the listener's own: the My Mixes, which YouTube titles
 *   by what they sound like ("Modern Punjabi Beats") rather than by number.
 */
internal fun groupMixes(mixes: List<KeyedMix>): MixSections {
    val unique = mixes.distinctBy { it.item.browseId ?: it.item.title }
    val stations = mutableListOf<Pair<Int, ShelfItem>>()
    val yours = mutableListOf<ShelfItem>()
    // Keyed by the lower-cased English name; the value keeps the English
    // name as the page first spelled it. A Supermix sorts ahead of the
    // numbered mixes, as number zero.
    val moods = LinkedHashMap<String, Pair<String, MutableList<Pair<Int, ShelfItem>>>>()
    fun addMood(name: String, order: Int, item: ShelfItem) {
        moods.getOrPut(name.lowercase()) { name to mutableListOf() }.second += order to item
    }
    unique.forEach { mix ->
        val key = mix.englishTitle.trim()
        val rank = SIGNATURE_MIXES.indexOf(key.lowercase())
        val supermix = MOOD_SUPERMIX.matchEntire(key)
        val numbered = NUMBERED_MIX.matchEntire(key)
        when {
            rank >= 0 -> stations += rank to mix.item
            supermix != null -> addMood(supermix.groupValues[1], 0, mix.item)
            numbered != null && !numbered.groupValues[1].equals("My", ignoreCase = true) ->
                addMood(numbered.groupValues[1], numbered.groupValues[2].toInt(), mix.item)
            else -> yours += mix.item
        }
    }
    val englishByItem = unique.associate { it.item to it.englishTitle.trim() }
    return MixSections(
        stations = stations.sortedBy { it.first }.map { it.second },
        yours = yours,
        moods = moods.map { (key, entry) ->
            val (englishName, members) = entry
            val sorted = members.sortedBy { it.first }
            MoodMixes(
                key = key,
                name = moodHeading(englishName, sorted, englishByItem),
                items = sorted.map { it.second },
            )
        },
    )
}

/**
 * A mood row's heading, in the language its mixes are shown in.
 *
 * Shown in English, it is the mood's own name ("Feel Good"). In any other
 * language there is no word list to look the mood up in, so it is read off
 * the mixes themselves: what their shown titles have in common up to the
 * number — "Chill-Mix 1" and "Chill-Mix 2" give "Chill-Mix", "Mix Détente 1"
 * and "Mix Détente 2" give "Mix Détente". Wherever the language puts the
 * mood's name, the numbered mixes all carry it and differ only in the number.
 * With one numbered mix, its title loses the number; with none, the
 * Supermix's title is the heading as it stands.
 */
private fun moodHeading(
    englishName: String,
    members: List<Pair<Int, ShelfItem>>,
    englishByItem: Map<ShelfItem, String>,
): String {
    val shownInEnglish = members.all { (_, item) -> item.title.trim() == englishByItem[item] }
    if (shownInEnglish) return englishName
    val numbered = members.filter { it.first > 0 }.map { it.second.title.trim() }
    val heading = when {
        numbered.size >= 2 -> numbered.reduce { acc, title -> acc.commonPrefixWith(title) }
        numbered.size == 1 -> numbered.single()
        else -> members.firstOrNull()?.second?.title?.trim().orEmpty()
    }.trimEnd { !it.isLetter() }
    // Too little left to name anything — titles that differ before the
    // number does. The first mix's own title still says which mood it is.
    return heading.takeIf { it.length >= 2 }
        ?: members.firstOrNull()?.second?.title?.trim()
        ?: englishName
}

/** The named mixes' English titles, lower-case, in the order the tiles show them. */
private val SIGNATURE_MIXES = listOf(
    "my supermix", "discover mix", "new release mix", "replay mix", "archive mix", "liked music",
)

/** "Feel Good Supermix" → "Feel Good". "My Supermix" is a tile, matched before this. */
private val MOOD_SUPERMIX = Regex("""^(.+?)\s+supermix$""", RegexOption.IGNORE_CASE)

/** "Feel Good Mix 2" → "Feel Good", 2. */
private val NUMBERED_MIX = Regex("""^(.+?)\s+mix\s*(\d+)$""", RegexOption.IGNORE_CASE)

private val TILE_SPACING = 12.dp
private val WIDE_GRID_WIDTH = 600.dp

/**
 * The space to leave at each end of a row that does not fill the grid, so its
 * tiles sit centred rather than against one edge with an empty cell beside
 * them.
 *
 * A full row gets none. The missing cells are shared equally by the two ends,
 * and each missing cell is worth one tile plus the gap that would have followed
 * it.
 */
internal fun gridRowInset(columns: Int, rowSize: Int, tile: Dp, spacing: Dp = TILE_SPACING): Dp {
    val missing = (columns - rowSize).coerceAtLeast(0)
    if (missing == 0) return 0.dp
    return (tile + spacing) * missing / 2
}

/**
 * Small enough that stretching it to a tile leaves only colour, and the ladder's
 * smallest rung rather than a size of its own: 48 was a download nothing else in
 * the app asked for, and 64 is the first-stage copy the shelves already fetched.
 */
private const val TILE_BLUR_ART_PX = 64
private val TILE_BLUR_RADIUS = 24.dp

/**
 * Deep Cuts' wash: the two colours its tile is painted with, because it has no
 * artwork to blur. Deep enough to carry the white mark and name the way the
 * blurred tiles do, and in the family of the washes beside it rather than a
 * flat surface dropped into the grid.
 */
private val DEEP_CUTS_WASH = listOf(Color(0xFF3B2A7A), Color(0xFF1F2A55))

/** How far past the tile the blurred art is drawn, so its soft rim is clipped off. */
private const val TILE_BLUR_OVERSCAN = 1.5f
private const val TILE_VEIL_ALPHA = 0.18f

/** The mark's width against the tile's. */
private const val TILE_LOGO_FRACTION = 0.42f

/** ic_logo's viewport, 730 x 484 — see HomeTitle. */
private const val LOGO_ASPECT = 730f / 484f

/** One fixed width on every screen; about one and a half Home cards. */
private val FEATURE_CARD_WIDTH = 240.dp
private val FEATURE_CORNER = 14.dp
