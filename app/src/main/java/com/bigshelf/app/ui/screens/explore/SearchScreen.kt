package com.bigshelf.app.ui.screens.explore

import android.net.Uri
import com.bigshelf.app.ui.shell.LocalBottomBarInset
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import com.bigshelf.app.ui.components.BsButton
import com.bigshelf.app.ui.components.BsIcon
import com.bigshelf.app.ui.components.BsIconButton
import com.bigshelf.app.ui.components.ButtonVariant
import com.bigshelf.app.ui.components.toast
import com.bigshelf.app.ui.theme.BsShapes
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.bigshelf.app.ui.photos.AvatarTile
import com.bigshelf.app.ui.photos.personImageSrc
import com.bigshelf.app.ui.components.Skeleton
import androidx.compose.ui.unit.dp
import com.bigshelf.app.BigShelfApp
import com.bigshelf.app.data.PhotoFilter
import com.bigshelf.app.state.rememberQuery
import com.bigshelf.app.ui.Routes
import com.bigshelf.app.ui.components.BsSearchBar
import com.bigshelf.app.ui.components.bsClickable
import com.bigshelf.app.ui.components.PageHeader
import com.bigshelf.app.ui.photos.ImagesGrid
import com.bigshelf.app.ui.photos.photoCount
import com.bigshelf.app.ui.theme.BsColors
import com.bigshelf.app.ui.theme.BsIcons
import com.bigshelf.app.ui.theme.BsText
import kotlinx.coroutines.delay

private val CARD = 136.dp

/**
 * The Search tab. With no query it's the way into the library's groupings: albums, places
 * (and the map), events and trips, colours, then best shots and unorganized photos. Typing
 * searches people, albums, places and colours by name, and photos by content (MobileCLIP),
 * file name and tagged person.
 */
@Composable
internal fun SearchScreen(collections: GalleryCollections, onNavigate: (String) -> Unit, onOpenPhoto: (String) -> Unit) {
    var search by rememberSaveable { mutableStateOf("") }
    var q by rememberSaveable { mutableStateOf("") }
    // Debounced 300ms, like Home's search box
    LaunchedEffect(search) {
        delay(300)
        q = search.trim()
    }
    // Reverse image search: the picked photo's look-alikes replace the text results
    var image by rememberSaveable { mutableStateOf<Uri?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            search = "" // image and text queries are exclusive
            image = uri
        }
    }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            BsSearchBar(
                search,
                {
                    search = it
                    image = null
                },
                Modifier.weight(1f),
                placeholder = "Search your photos",
            )
            BsIconButton(
                BsIcons.Image,
                "Search by image",
                onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                active = image != null,
            )
        }
        val searching = image
        when {
            searching != null -> ImageResults(searching, onClear = { image = null }, onOpenPhoto)
            q.isEmpty() -> Explore(collections, onNavigate)
            else -> Results(q, collections, onNavigate, onOpenPhoto)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Explore(collections: GalleryCollections, onNavigate: (String) -> Unit) {
    val api = BigShelfApp.api
    val albums = collections.albums
    val events = collections.events
    val places = collections.places
    val people = collections.people.data?.items.orEmpty().filter { !it.isSkipped && it.photoCount > 0 }.take(16)
    val bursts = rememberQuery("bursts-count", invalidatedBy = setOf("photos")) { api.bursts(limit = 1).total }
    val things = collections.things
    val unorganized = rememberQuery("unorganized-count", invalidatedBy = setOf("photos", "albums")) {
        api.photos(1, size = 1, filter = PhotoFilter(unorganized = true)).total
    }
    var creating by rememberSaveable { mutableStateOf(false) }
    val row = PaddingValues(horizontal = 16.dp)

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp + LocalBottomBarInset.current),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        item(key = "shortcuts") {
            LazyRow(contentPadding = row, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { Chip("Map", { onNavigate(Routes.map()) }, icon = BsIcons.MapTrifold) }
                item { Chip("Trips & events", { onNavigate(Routes.EVENTS) }, icon = BsIcons.CalendarBlank) }
                item { Chip("Best shots", { onNavigate(Routes.BURSTS) }, icon = BsIcons.Sparkle) }
            }
        }
        if (people.isNotEmpty()) item(key = "people") {
            SectionHeader("People", actions = listOf("See all" to { onNavigate(Routes.PEOPLE) }))
            LazyRow(contentPadding = row, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(people, key = { it.id }) { person ->
                    AvatarTile(personImageSrc(person), person.name, null, { onNavigate(Routes.person(person.id)) }, Modifier.width(76.dp))
                }
            }
        }
        item(key = "albums") {
            SectionHeader("Albums", actions = listOf("New album" to { creating = true }, "See all" to { onNavigate(Routes.ALBUMS) }))
            if (albums.data.isNullOrEmpty()) {
                BrowseStatus(albums.isLoading, albums.isError, "No albums yet", albums::refetch)
            } else {
                LazyRow(contentPadding = row, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(albums.data.orEmpty(), key = { it.id }) { album ->
                        CoverCard(
                            album.title,
                            albumSubtitle(album),
                            album.coverPhoto,
                            onClick = { onNavigate(Routes.album(album.id)) },
                            Modifier.width(CARD),
                            icon = BsIcons.Stack,
                        )
                    }
                }
            }
        }
        item(key = "places") {
            SectionHeader(
                "Places",
                actions = listOf("Map" to { onNavigate(Routes.map()) }, "See all" to { onNavigate(Routes.PLACES) }),
            )
            val list = places.data.orEmpty()
            if (list.isEmpty()) {
                BrowseStatus(places.isLoading, places.isError, "No places yet", places::refetch)
            } else {
                LazyRow(contentPadding = row, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(list.take(15), key = { "${it.name}-${it.latitude}" }) { place ->
                        CoverCard(
                            place.name,
                            photoCount(place.count),
                            place.cover,
                            onClick = { onNavigate(Routes.filtered(place.name, PhotoFilter(bbox = place.bbox))) },
                            Modifier.width(CARD),
                        )
                    }
                }
            }
        }
        item(key = "events") {
            SectionHeader("Events & trips", actions = listOf("See all" to { onNavigate(Routes.EVENTS) }))
            val list = events.data?.items.orEmpty()
            if (list.isEmpty()) {
                BrowseStatus(events.isLoading, events.isError, "No events yet", events::refetch)
            } else {
                LazyRow(contentPadding = row, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(list, key = { it.id }) { event ->
                        EventCard(event, onNavigate, Modifier.width(CARD))
                    }
                }
            }
        }
        // Auto tags: scene labels (MobileCLIP) and people tags, busiest first
        if (!things.data.isNullOrEmpty()) {
            item(key = "things") {
                SectionHeader("Things")
                LazyRow(contentPadding = row, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(things.data.orEmpty(), key = { it.tag }) { thing ->
                        CoverCard(
                            thing.tag.replaceFirstChar { it.uppercase() },
                            photoCount(thing.count),
                            thing.cover,
                            onClick = { onNavigate(Routes.tag(thing.tag)) },
                            Modifier.width(CARD),
                        )
                    }
                }
            }
        }
        item(key = "colors") {
            SectionHeader("Colours")
            FlowRow(
                Modifier.padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PHOTO_COLORS.forEach { (id, label, swatch) ->
                    Chip(label, onClick = { onNavigate(Routes.color(id)) }, swatch = swatch)
                }
            }
        }
        item(key = "tidy") {
            SectionHeader("Tidy up")
            RowGroup(
                Modifier.padding(horizontal = 16.dp),
                listOf(
                    Triple("Best shots", BsIcons.Sparkle, bursts.data?.let { countLabel(it, "burst") }) to { onNavigate(Routes.BURSTS) },
                    Triple("Unorganized", BsIcons.Broom, unorganized.data?.let(::photoCount)) to {
                        onNavigate(Routes.filtered("Unorganized", PhotoFilter(unorganized = true)))
                    },
                ),
            )
        }
    }

    if (creating) {
        AlbumFormModal(
            title = "New album",
            onClose = { creating = false },
            onCreated = { onNavigate(Routes.album(it.id)) },
        )
    }
}

@Composable
private fun BrowseStatus(loading: Boolean, error: Boolean, emptyText: String, retry: () -> Unit) {
    if (error) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp).bsClickable(onClick = retry).padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Couldn't load. Try again", style = BsText.Xs, color = BsColors.Muted)
        }
    } else {
        if (loading) {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(3) { Skeleton(Modifier.size(CARD).clip(BsShapes.Xl)) }
            }
        } else Text(emptyText, Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = BsText.Xs, color = BsColors.Muted)
    }
}

/** Query typed: matching people, albums, places and colours as chips over the photo results. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Results(q: String, collections: GalleryCollections, onNavigate: (String) -> Unit, onOpenPhoto: (String) -> Unit) {
    val api = BigShelfApp.api
    val showAi = BigShelfApp.settings.showAi
    val people = collections.people
    val albums = collections.allAlbums
    val places = collections.places
    val photos = rememberQuery("search", q, invalidatedBy = setOf("photos")) { api.searchPhotos(q) }

    fun matches(name: String) = name.contains(q, ignoreCase = true)
    val personHits = people.data?.items.orEmpty().filter { !it.isSkipped && matches(it.name) }.take(8)
    val albumHits = (albums.data ?: collections.albums.data.orEmpty()).filter { matches(it.title) }.take(8)
    val placeHits = places.data.orEmpty().filter { matches(it.name) }.take(8)
    val colorHits = PHOTO_COLORS.filter { (id, label) -> matches(label) || id.startsWith(q, ignoreCase = true) }
    val results = photos.data.orEmpty().let { all -> if (showAi) all else all.filterNot { it.isAiImage } }

    ImagesGrid(
        photos = results,
        onOpen = { onOpenPhoto(it.id) },
        isFetchingNextPage = photos.isLoading,
        isError = photos.isError,
        onRetry = photos::refetch,
        groupByDate = false,
        header = {
            if (personHits.isNotEmpty() || albumHits.isNotEmpty() || placeHits.isNotEmpty() || colorHits.isNotEmpty()) {
                FlowRow(
                    Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    personHits.forEach { Chip(it.name, onClick = { onNavigate(Routes.person(it.id)) }, icon = BsIcons.Users) }
                    albumHits.forEach { Chip(it.title, onClick = { onNavigate(Routes.album(it.id)) }, icon = BsIcons.Stack) }
                    placeHits.forEach {
                        Chip(it.name, onClick = { onNavigate(Routes.filtered(it.name, PhotoFilter(bbox = it.bbox))) }, icon = BsIcons.MapPin)
                    }
                    colorHits.forEach { (id, label, swatch) -> Chip(label, onClick = { onNavigate(Routes.color(id)) }, swatch = swatch) }
                }
            }
        },
    )
}

/** Port of the web's image search: library photos that look like [image], best match first. */
@Composable
private fun ImageResults(image: Uri, onClear: () -> Unit, onOpenPhoto: (String) -> Unit) {
    val showAi = BigShelfApp.settings.showAi
    val matches = rememberQuery("search-image", image, invalidatedBy = setOf("photos")) { BigShelfApp.api.searchByImage(image) }
    LaunchedEffect(matches.isError) { if (matches.isError) toast.error("Reverse image search failed") }
    val results = matches.data.orEmpty().let { all -> if (showAi) all else all.filterNot { it.isAiImage } }
    ImagesGrid(
        photos = results,
        onOpen = { onOpenPhoto(it.id) },
        isFetchingNextPage = matches.isLoading,
        isError = matches.isError,
        onRetry = matches::refetch,
        // Ranked by similarity, so no date grouping
        groupByDate = false,
        header = {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AsyncImage(image, "Current image search", Modifier.size(40.dp).clip(BsShapes.Md), contentScale = ContentScale.Crop)
                Text("Current search", Modifier.weight(1f), style = BsText.Xs, color = BsColors.Muted)
                BsButton(onClick = onClear, variant = ButtonVariant.Ghost, textStyle = BsText.Xs) {
                    BsIcon(BsIcons.X, size = 12.dp)
                    Text("Clear")
                }
            }
        },
    )
}

@Composable
fun MemeSearchScreen(onOpenPhoto: (String) -> Unit, onBack: () -> Unit) {
    var search by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(search) {
        delay(300)
        query = search.trim()
    }
    Column(Modifier.fillMaxSize()) {
        PageHeader("Meme search", leading = { BsIconButton(BsIcons.ArrowLeft, "Back", onClick = onBack) })
        BsSearchBar(search, { search = it }, Modifier.fillMaxWidth().padding(16.dp), placeholder = "Caption, filename or description")
        if (query.isNotEmpty()) {
            val result = rememberQuery("search", query, invalidatedBy = setOf("photos")) { BigShelfApp.api.searchPhotos(query) }
            ImagesGrid(photos = result.data.orEmpty(), onOpen = { onOpenPhoto(it.id) }, isFetchingNextPage = result.isLoading,
                isError = result.isError, onRetry = result::refetch, groupByDate = false)
        }
    }
}
