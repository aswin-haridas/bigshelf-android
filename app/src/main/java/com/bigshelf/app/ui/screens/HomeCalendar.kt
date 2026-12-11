package com.bigshelf.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.bigshelf.app.BigShelfApp
import com.bigshelf.app.data.Photo
import com.bigshelf.app.state.ViewerList
import com.bigshelf.app.ui.components.LoadError
import com.bigshelf.app.ui.components.bsClickable
import com.bigshelf.app.ui.photos.localDate
import com.bigshelf.app.ui.photos.photoCount
import com.bigshelf.app.ui.shell.LocalBottomBarInset
import com.bigshelf.app.ui.theme.BsColors
import com.bigshelf.app.ui.theme.BsShapes
import com.bigshelf.app.ui.theme.BsText
import com.bigshelf.app.ui.theme.BsWeight
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.flow.distinctUntilChanged

private val MONTH_YEAR = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.UK)
private val DAY_LONG = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", Locale.UK)

private class CalendarMonth(val month: YearMonth, val days: Map<Int, List<Photo>>)

private fun monthsOf(photos: List<Photo>): List<CalendarMonth> {
    val byDay = photos.groupBy { it.localDate() }.filterKeys { it != null }.mapKeys { it.key!! }
    return byDay.keys.groupBy { YearMonth.from(it) }
        .toSortedMap(compareByDescending { it })
        .map { (month, days) -> CalendarMonth(month, days.associate { it.dayOfMonth to byDay.getValue(it) }) }
}

/** Months as calendars: each day with photos shows its first photo; tapping it opens that day. */
@Composable
internal fun PhotoCalendar(
    photos: List<Photo>,
    hasNextPage: Boolean,
    isFetching: Boolean,
    isError: Boolean,
    retry: () -> Unit,
    fetchNextPage: () -> Unit,
    onOpenPhoto: (String) -> Unit,
) {
    val months = remember(photos) { monthsOf(photos) }
    val state = rememberLazyListState()
    val loadNext by rememberUpdatedState(fetchNextPage)
    LaunchedEffect(state, photos.size, hasNextPage, isFetching, isError) {
        if (!hasNextPage || isFetching || isError) return@LaunchedEffect
        snapshotFlow { months.isEmpty() || state.layoutInfo.visibleItemsInfo.lastOrNull()?.index == months.lastIndex }
            .distinctUntilChanged()
            .collect { atEnd -> if (atEnd) loadNext() }
    }
    val today = LocalDate.now()
    LazyColumn(
        Modifier.fillMaxSize(),
        state = state,
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = LocalBottomBarInset.current + 16.dp),
    ) {
        items(months, key = { it.month.toString() }) { month ->
            MonthGrid(month, today) { dayPhotos ->
                ViewerList.photos = dayPhotos
                onOpenPhoto(dayPhotos.first().id)
            }
        }
        if (isError) item { LoadError(retry) }
        if (months.isEmpty() && !isError && !isFetching && !hasNextPage) item {
            Text("No dated photos", Modifier.padding(16.dp), style = BsText.Sm, color = BsColors.Muted)
        }
        if (isFetching) item {
            Text("Loading…", Modifier.fillMaxWidth().padding(16.dp), style = BsText.Sm, color = BsColors.Muted)
        }
    }
}

@Composable
private fun MonthGrid(month: CalendarMonth, today: LocalDate, onOpenDay: (List<Photo>) -> Unit) {
    val first = month.month.atDay(1)
    val leading = (first.dayOfWeek.value - DayOfWeek.MONDAY.value + 7) % 7
    val cells = List(leading) { null } + (1..month.month.lengthOfMonth()).toList()
    Column(Modifier.padding(top = 20.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                first.format(MONTH_YEAR),
                Modifier.weight(1f).semantics { heading() },
                style = BsText.Sm.copy(fontWeight = BsWeight.Medium),
                color = BsColors.MutedSoft,
            )
            val total = month.days.values.sumOf { it.size }
            Text("$total", Modifier.semantics { contentDescription = photoCount(total) }, style = BsText.Xs.copy(fontFeatureSettings = "tnum"), color = BsColors.MutedFaint)
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            cells.chunked(7).forEach { week ->
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    week.forEach { day ->
                        Box(Modifier.weight(1f).aspectRatio(1f)) {
                            if (day != null) DayCell(month.month.atDay(day), month.days[day], today, onOpenDay)
                        }
                    }
                    repeat(7 - week.size) { Box(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun DayCell(date: LocalDate, photos: List<Photo>?, today: LocalDate, onOpenDay: (List<Photo>) -> Unit) {
    val cover = photos?.firstOrNull()
    val future = date.isAfter(today)
    Box(
        Modifier
            .fillMaxSize()
            .then(if (date == today) Modifier.border(2.dp, BsColors.Foreground, BsShapes.Md) else Modifier)
            .clip(BsShapes.Md)
            .background(if (future) Color.Transparent else BsColors.Surface)
            .then(
                if (photos == null) Modifier.semantics { contentDescription = "${date.format(DAY_LONG)}, no photos" }
                else Modifier
                    .bsClickable { onOpenDay(photos) }
                    .semantics { contentDescription = "${date.format(DAY_LONG)}, ${photoCount(photos.size)}" },
            ),
        contentAlignment = Alignment.BottomCenter,
    ) {
        if (cover != null) {
            AsyncImage(
                BigShelfApp.api.mediaUrl(cover.thumbnailUrl ?: cover.imageSrc),
                null,
                Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.7f))))
        }
        Text(
            "${date.dayOfMonth}",
            Modifier.padding(bottom = 4.dp),
            style = BsText.Xs.copy(fontWeight = if (cover != null) BsWeight.Semibold else androidx.compose.ui.text.font.FontWeight.Normal, fontFeatureSettings = "tnum"),
            color = when {
                cover != null -> BsColors.Foreground
                future -> BsColors.MutedFaint.copy(alpha = 0.35f)
                else -> BsColors.MutedFaint
            },
        )
    }
}
