package com.bigshelf.app.ui.photos

import androidx.compose.foundation.layout.heightIn
import java.time.format.DateTimeFormatter
import java.time.ZoneId
import java.time.OffsetDateTime
import java.time.LocalDate
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import com.bigshelf.app.ui.components.LoadError
import com.bigshelf.app.ui.components.BsIcon
import com.bigshelf.app.ui.theme.BsIcons
import com.bigshelf.app.ui.theme.BsShapes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.layout.PaddingValues
import com.bigshelf.app.ui.shell.LocalBottomBarInset
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import coil3.SingletonImageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import com.bigshelf.app.BigShelfApp
import com.bigshelf.app.data.Photo
import com.bigshelf.app.state.SelectionStore
import com.bigshelf.app.state.ViewerList
import com.bigshelf.app.ui.theme.BsColors
import com.bigshelf.app.ui.theme.BsText
import com.bigshelf.app.ui.theme.BsWeight
import com.bigshelf.app.ui.theme.MonoFamily
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import java.text.NumberFormat
import java.time.format.TextStyle
import java.util.Locale

private data class DateGroup(val key: String, val label: String, val photos: MutableList<Photo> = mutableListOf())

fun Photo.localDate(): LocalDate? = (takenAt ?: createdAt)?.let {
    runCatching { OffsetDateTime.parse(it).atZoneSameInstant(ZoneId.systemDefault()).toLocalDate() }.getOrNull()
}

private val WEEKDAY_DAY_MONTH = DateTimeFormatter.ofPattern("EEEE d MMM", Locale.UK)
private val DAY_MONTH_YEAR = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.UK)

fun dayLabel(day: LocalDate, today: LocalDate = LocalDate.now()): String = when {
    day == today -> "Today"
    day == today.minusDays(1) -> "Yesterday"
    day.isAfter(today.minusDays(7)) && !day.isAfter(today) -> day.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.UK)
    day.year == today.year -> day.format(WEEKDAY_DAY_MONTH)
    else -> day.format(DAY_MONTH_YEAR)
}

private fun groupByDay(photos: List<Photo>): List<DateGroup> {
    val today = LocalDate.now()
    val map = LinkedHashMap<String, DateGroup>()
    for (photo in photos) {
        val day = photo.localDate()
        val key = day?.toString() ?: "unknown"
        map.getOrPut(key) { DateGroup(key, day?.let { dayLabel(it, today) } ?: "Undated") }.photos += photo
    }
    return map.values.toList()
}

private fun columnsFor(widthDp: Float) = when {
    widthDp >= 1900 -> 9
    widthDp >= 1300 -> 8
    widthDp >= 950 -> 6
    widthDp >= 600 -> 5
    else -> 4
}

private val GRID_GAP = 4.dp
private val GRID_EDGE = 12.dp

// Instagram Explore rhythm: a tall tile beside four squares, a row of three, the same block
// mirrored, another row of three
private val EXPLORE_PATTERN = intArrayOf(5, 3, 5, 3)

private fun exploreBlocks(photos: List<Photo>): List<List<Photo>> {
    val blocks = mutableListOf<List<Photo>>()
    var i = 0
    while (i < photos.size) {
        val n = EXPLORE_PATTERN[blocks.size % EXPLORE_PATTERN.size]
        blocks += photos.subList(i, minOf(i + n, photos.size))
        i += n
    }
    return blocks
}

// Keep speculative work close to the viewport.
private const val PREFETCH_AHEAD = 12

fun photoCount(n: Int) = "${NumberFormat.getIntegerInstance(Locale.US).format(n)} ${if (n == 1) "photo" else "photos"}"

/**
 * Rounded 3:4 tiles in responsive columns under day headers ("Today", "Yesterday", "Friday"),
 * with infinite scroll and the "Loading…" / "No photos found" footer.
 *
 * Tap opens a photo, or toggles it while a selection is active (web usePhotoSelectClick).
 */
@Composable
fun ImagesGrid(
    photos: List<Photo>,
    onOpen: (Photo) -> Unit,
    modifier: Modifier = Modifier,
    fetchNextPage: (() -> Unit)? = null,
    hasNextPage: Boolean = false,
    isFetchingNextPage: Boolean = false,
    groupByDate: Boolean = true,
    // Square mosaic with tall tiles (Instagram Explore) instead of 3:4 tiles; never date-grouped
    explore: Boolean = false,
    isError: Boolean = false,
    onRetry: (() -> Unit)? = null,
    // Full-width content above the photos (search matches, sub-albums), scrolling with them
    header: (@Composable () -> Unit)? = null,
    showEmptyState: Boolean = true,
    // Pass one in to scroll the grid from outside (Home's "New photos" button)
    state: LazyGridState = rememberLazyGridState(),
) {
    // Publish this grid's photos as the current view; cleared when the grid leaves
    DisposableEffect(photos) {
        SelectionStore.visible = photos
        onDispose { SelectionStore.visible = emptyList() }
    }
    val groups = remember(photos, groupByDate, explore) { if (groupByDate && !explore) groupByDay(photos) else emptyList() }
    val blocks = remember(photos, explore) { if (explore) exploreBlocks(photos) else emptyList() }
    val loadMore by rememberUpdatedState(fetchNextPage)
    val canLoad by rememberUpdatedState(hasNextPage && !isFetchingNextPage && !isError)

    // Fetch the next page when the last few rows come into view (rootMargin: 400px)
    LaunchedEffect(state) {
        snapshotFlow {
            val info = state.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            info.totalItemsCount > 0 && last >= info.totalItemsCount - 12
        }.distinctUntilChanged().collect { nearEnd -> if (nearEnd && canLoad) loadMore?.invoke() }
    }
    // A page that didn't fill the screen still needs the next one
    LaunchedEffect(photos.size, hasNextPage, isFetchingNextPage, isError) {
        val info = state.layoutInfo
        val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
        if (canLoad && info.totalItemsCount > 0 && last >= info.totalItemsCount - 12) loadMore?.invoke()
    }

    // Thumbnails of the next photos past the last visible tile go into Coil's disk cache ahead
    // of the scroll, so flings land on cached tiles instead of starting downloads a row ahead.
    // Memory cache is skipped: prefetches would evict what's on screen.
    val context = LocalContext.current
    val indexById = remember(photos) { photos.withIndex().associate { it.value.id to it.index } }
    LaunchedEffect(state, indexById) {
        snapshotFlow {
            // Tiles are keyed by photo id; explore blocks by "block-" + their first photo's id
            state.layoutInfo.visibleItemsInfo.maxOfOrNull { indexById[(it.key as? String)?.removePrefix("block-")] ?: -1 } ?: -1
        }.distinctUntilChanged().collectLatest { last ->
            val loader = SingletonImageLoader.get(context)
            val requests = photos.subList(minOf(last + 1, photos.size), minOf(last + 1 + PREFETCH_AHEAD, photos.size)).mapNotNull { photo ->
                val src = photo.thumbnailUrl ?: photo.imageSrc ?: return@mapNotNull null
                loader.enqueue(
                    ImageRequest.Builder(context)
                        .data(BigShelfApp.api.mediaUrl(src))
                        .size(480)
                        .memoryCachePolicy(CachePolicy.DISABLED)
                        .build(),
                )
            }
            try {
                awaitCancellation()
            } finally {
                requests.forEach { it.dispose() }
            }
        }
    }

    val selectionActive = SelectionStore.count > 0
    val open: (Photo) -> Unit = { photo ->
        if (selectionActive) SelectionStore.toggle(photo)
        else {
            ViewerList.photos = photos
            onOpen(photo)
        }
    }

    BoxWithConstraints(modifier.fillMaxSize()) {
        val cols = if (explore) 3 else columnsFor(maxWidth.value)
        val gap = GRID_GAP
        val tile = (maxWidth - GRID_EDGE * 2 - gap * 2) / 3
        LazyVerticalGrid(
            columns = GridCells.Fixed(cols),
            state = state,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = GRID_EDGE, end = GRID_EDGE, bottom = LocalBottomBarInset.current + 16.dp),
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalArrangement = Arrangement.spacedBy(gap),
        ) {
            // Fixed first item: the grid anchors on it, so pages arriving above the footer
            // don't drag the view down to "Loading…"
            item(key = "top", span = { GridItemSpan(maxLineSpan) }) { Box(Modifier.fillMaxWidth()) }
            if (header != null) item(key = "header", span = { GridItemSpan(maxLineSpan) }) { header() }
            if (explore) {
                blocks.forEachIndexed { i, block ->
                    item(key = "block-${block.first().id}", span = { GridItemSpan(maxLineSpan) }) {
                        // Every other five-tile block puts its tall tile on the right
                        ExploreBlock(block, tallLeft = i % 4 == 0, tile, gap, selectionActive, open)
                    }
                }
            } else if (groupByDate && groups.isNotEmpty()) {
                groups.forEach { group ->
                    item(key = "header-${group.key}", span = { GridItemSpan(maxLineSpan) }) {
                        DateHeader(group.label, group.photos.size, if (selectionActive) group.photos else null)
                    }
                    items(group.photos, key = { it.id }, contentType = { "photo" }) { photo -> Tile(photo, selectionActive, open) }
                }
            } else {
                items(photos, key = { it.id }, contentType = { "photo" }) { photo -> Tile(photo, selectionActive, open) }
            }
            item(key = "footer", span = { GridItemSpan(maxLineSpan) }) {
                when {
                    isFetchingNextPage -> FooterText("Loading…", 16.dp)
                    isError -> LoadError(onRetry = onRetry)
                    photos.isEmpty() -> if (showEmptyState) FooterText("No photos found", 64.dp)
                }
            }
        }
    }
}

@Composable
private fun Tile(
    photo: Photo,
    selectionActive: Boolean,
    open: (Photo) -> Unit,
    modifier: Modifier = Modifier,
    aspectRatio: Float? = 3f / 4f,
) {
    ImageCard(
        photo = photo,
        selected = SelectionStore.isSelected(photo.id),
        selectionActive = selectionActive,
        onClick = { open(photo) },
        onToggle = { SelectionStore.toggle(photo) },
        modifier = modifier,
        aspectRatio = aspectRatio,
    )
}

/** One explore block: a tall tile beside a 2x2 of squares, or plain rows of three squares. */
@Composable
private fun ExploreBlock(
    photos: List<Photo>,
    tallLeft: Boolean,
    tile: Dp,
    gap: Dp,
    selectionActive: Boolean,
    open: (Photo) -> Unit,
) {
    @Composable
    fun Square(photo: Photo) = Tile(photo, selectionActive, open, Modifier.size(tile), aspectRatio = null)

    if (photos.size < 5) {
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            photos.chunked(3).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(gap)) { row.forEach { Square(it) } }
            }
        }
        return
    }
    Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
        val tall = @Composable {
            Tile(photos[0], selectionActive, open, Modifier.size(tile, tile * 2 + gap), aspectRatio = null)
        }
        if (tallLeft) tall()
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            photos.drop(1).chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(gap)) { row.forEach { Square(it) } }
            }
        }
        if (!tallLeft) tall()
    }
}

@Composable
private fun DateHeader(label: String, count: Int, selectable: List<Photo>?, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .padding(start = 4.dp, end = 4.dp, top = 12.dp, bottom = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // While selecting, a tap on the month's circle picks (or drops) the whole month
        if (selectable != null) {
            val selectedCount = selectable.count { SelectionStore.isSelected(it.id) }
            val state = when (selectedCount) {
                0 -> ToggleableState.Off
                selectable.size -> ToggleableState.On
                else -> ToggleableState.Indeterminate
            }
            Box(
                Modifier
                    .padding(end = 10.dp)
                    .size(24.dp)
                    .clip(BsShapes.Full)
                    .background(if (state != ToggleableState.Off) BsColors.Primary else Color.Transparent)
                    .border(1.dp, BsColors.Muted.copy(alpha = 0.7f), BsShapes.Full)
                    .triStateToggleable(state, role = Role.Checkbox) {
                        if (state == ToggleableState.On) selectable.forEach { SelectionStore.toggle(it) }
                        else SelectionStore.selectMany(selectable)
                    }
                    .semantics { contentDescription = "Select photos from $label" },
                contentAlignment = Alignment.Center,
            ) {
                if (state == ToggleableState.On) BsIcon(BsIcons.Check, size = 14.dp, tint = BsColors.OnPrimary)
                if (state == ToggleableState.Indeterminate) Box(Modifier.size(10.dp, 2.dp).background(BsColors.OnPrimary))
            }
        }
        Text(
            label,
            Modifier.weight(1f).semantics { heading() },
            style = BsText.Sm.copy(fontWeight = BsWeight.Medium),
            color = BsColors.MutedSoft,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            "$count",
            Modifier.semantics { contentDescription = photoCount(count) },
            style = BsText.Xs.copy(fontFeatureSettings = "tnum"),
            color = BsColors.MutedFaint,
        )
    }
}

@Composable
private fun FooterText(text: String, vertical: androidx.compose.ui.unit.Dp, style: androidx.compose.ui.text.TextStyle = BsText.Sm) {
    Text(
        text,
        Modifier.fillMaxWidth().padding(vertical = vertical),
        style = style,
        color = BsColors.Muted,
        textAlign = TextAlign.Center,
    )
}

