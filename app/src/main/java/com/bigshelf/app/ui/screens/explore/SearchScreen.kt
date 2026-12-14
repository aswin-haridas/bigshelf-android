package com.bigshelf.app.ui.screens.explore

import android.net.Uri
import com.bigshelf.app.ui.shell.LocalBottomBarInset
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import com.bigshelf.app.ui.components.bsClickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import com.bigshelf.app.data.PersonList
import com.bigshelf.app.state.QueryState
import com.bigshelf.app.state.rememberPagedPhotos
import com.bigshelf.app.ui.components.EmptyState
import com.bigshelf.app.ui.components.LoadError
import com.bigshelf.app.ui.photos.AvatarTile
import com.bigshelf.app.ui.photos.GalleryPlaceholder
import com.bigshelf.app.ui.photos.personImageSrc
import com.bigshelf.app.ui.components.BsButton
import com.bigshelf.app.ui.components.BsIcon
import com.bigshelf.app.ui.components.ButtonVariant
import com.bigshelf.app.ui.components.toast
import com.bigshelf.app.ui.theme.BsShapes
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.bigshelf.app.ui.components.BsModal
import androidx.compose.ui.unit.dp
import com.bigshelf.app.BigShelfApp
import com.bigshelf.app.data.PhotoFilter
import com.bigshelf.app.state.rememberQuery
import com.bigshelf.app.ui.Routes
import com.bigshelf.app.ui.components.BsSearchBar
import com.bigshelf.app.ui.photos.ImagesGrid
import com.bigshelf.app.ui.theme.BsColors
import com.bigshelf.app.ui.theme.BsIcons
import com.bigshelf.app.ui.theme.BsText
import kotlinx.coroutines.delay

internal enum class SearchScope { All, Photos, Meme, People }

internal data class ParsedSearch(val scope: SearchScope, val query: String, val hasTag: Boolean)

private val TAG_REGEX = Regex("""^@(meme|photos|people)(?:\s+(.*))?$""", RegexOption.IGNORE_CASE)

internal fun parseSearchQuery(raw: String): ParsedSearch {
    val trimmed = raw.trim()
    val match = TAG_REGEX.matchEntire(trimmed)
        ?: return ParsedSearch(SearchScope.All, trimmed.take(200), hasTag = false)
    val scope = when (match.groupValues[1].lowercase()) {
        "meme" -> SearchScope.Meme
        "people" -> SearchScope.People
        else -> SearchScope.Photos
    }
    return ParsedSearch(scope, match.groupValues[2].trim().take(200), hasTag = true)
}

private val SEARCH_TAG_CHIPS = listOf(
    Triple("@photos ", "@photos", BsIcons.Images),
    Triple("@meme ", "@meme", BsIcons.SquaresFour),
    Triple("@people ", "@people", BsIcons.Users),
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SearchScreen(collections: GalleryCollections, onNavigate: (String) -> Unit, onOpenPhoto: (String) -> Unit) {
    var filtersOpen by rememberSaveable { mutableStateOf(false) }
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
    val liveTrimmed = search.trimStart()
    val showTagChips = image == null && (liveTrimmed.isEmpty() || (liveTrimmed.startsWith("@") && !liveTrimmed.contains(' ')))
    val matchingChips = if (liveTrimmed.startsWith("@")) {
        SEARCH_TAG_CHIPS.filter { (_, label) -> label.startsWith(liveTrimmed, ignoreCase = true) }
    } else SEARCH_TAG_CHIPS
    val parsed = parseSearchQuery(q)

    Column(Modifier.fillMaxSize()) {
        BsSearchBar(
            search,
            {
                search = it
                image = null
            },
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            placeholder = "Search photos, @meme, @people, @photos",
            onFilters = { filtersOpen = true },
        )
        if (showTagChips && matchingChips.isNotEmpty()) {
            FlowRow(
                Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                matchingChips.forEach { (prefix, label, icon) ->
                    Chip(label, onClick = {
                        search = prefix
                        image = null
                    }, icon = icon)
                }
            }
        }
        val searching = image
        when {
            searching != null -> ImageResults(searching, onClear = { image = null }, onOpenPhoto)
            q.isEmpty() || q == "@" -> Explore(onNavigate) {
                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }
            parsed.scope == SearchScope.People -> PeopleSearchResults(parsed.query, collections.people) {
                onNavigate(Routes.person(it))
            }
            parsed.scope == SearchScope.Meme -> MemeResults(parsed.query, onOpenPhoto)
            parsed.scope == SearchScope.Photos && parsed.query.isEmpty() -> AllPhotosResults(onOpenPhoto)
            else -> Results(parsed.query, collections, onNavigate, onOpenPhoto)
        }
    }
    if (filtersOpen) {
        fun select(route: String) {
            filtersOpen = false
            onNavigate(route)
        }
        BsModal("Filters", onClose = { filtersOpen = false }) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Chip("Unorganized", {
                    select(Routes.filtered("Unorganized", PhotoFilter(unorganized = true)))
                }, icon = BsIcons.Broom)
                Text("Colours", style = BsText.Sm)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PHOTO_COLORS.forEach { (id, label, swatch) ->
                        Chip(label, { select(Routes.color(id)) }, swatch = swatch)
                    }
                }
                val things = collections.things.data.orEmpty()
                if (things.isNotEmpty()) {
                    Text("Things", style = BsText.Sm)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        things.forEach { thing ->
                            Chip(thing.tag.replaceFirstChar { it.uppercase() }, { select(Routes.tag(thing.tag)) })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Explore(onNavigate: (String) -> Unit, onPickImage: () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp).padding(bottom = LocalBottomBarInset.current),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SearchTile("Albums", BsIcons.Stack) { onNavigate(Routes.ALBUMS) }
            SearchTile("Places", BsIcons.MapPin) { onNavigate(Routes.PLACES) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SearchTile("Events & trips", BsIcons.CalendarBlank) { onNavigate(Routes.EVENTS) }
            SearchTile("Search by image", BsIcons.Image, onPickImage)
        }
    }
}

@Composable
private fun RowScope.SearchTile(label: String, icon: ImageVector, onClick: () -> Unit) {
    Column(
        Modifier.weight(1f).heightIn(min = 112.dp)
            .clip(BsShapes.Xl).background(BsColors.Surface)
            .bsClickable(role = Role.Button, onClick = onClick)
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
    ) {
        BsIcon(icon, size = 28.dp)
        Text(label, style = BsText.Sm, textAlign = TextAlign.Center)
    }
}

/** Query typed: matching albums, places and colours as chips over the photo results. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Results(q: String, collections: GalleryCollections, onNavigate: (String) -> Unit, onOpenPhoto: (String) -> Unit) {
    val api = BigShelfApp.api
    val showAi = BigShelfApp.settings.showAi
    val albums = collections.allAlbums
    val places = collections.places
    val photos = rememberQuery("search", q, invalidatedBy = setOf("photos")) { api.searchPhotos(q) }

    fun matches(name: String) = name.contains(q, ignoreCase = true)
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
            if (albumHits.isNotEmpty() || placeHits.isNotEmpty() || colorHits.isNotEmpty()) {
                FlowRow(
                    Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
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
private fun PeopleSearchResults(q: String, peopleQuery: QueryState<PersonList>, onPerson: (String) -> Unit) {
    val people = peopleQuery.data?.items.orEmpty().filter {
        it.photoCount > 0 && (q.isEmpty() || it.name.contains(q, ignoreCase = true))
    }
    when {
        people.isEmpty() && peopleQuery.isLoading -> GalleryPlaceholder()
        people.isEmpty() && peopleQuery.isError -> LoadError(onRetry = peopleQuery::refetch)
        people.isEmpty() -> EmptyState(if (q.isNotEmpty()) "No people matching \"$q\"" else "No people yet")
        else -> LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp + LocalBottomBarInset.current,
            ),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            items(people, key = { it.id }) { person ->
                AvatarTile(personImageSrc(person), person.name, null, onClick = { onPerson(person.id) })
            }
        }
    }
}

@Composable
private fun MemeResults(q: String, onOpenPhoto: (String) -> Unit) {
    val showAi = BigShelfApp.settings.showAi
    val result = rememberQuery("search-meme", q, invalidatedBy = setOf("photos")) {
        BigShelfApp.api.searchPhotos(q, scope = "meme")
    }
    val photos = result.data.orEmpty().let { all -> if (showAi) all else all.filterNot { it.isAiImage } }
    ImagesGrid(
        photos = photos,
        onOpen = { onOpenPhoto(it.id) },
        isFetchingNextPage = result.isLoading,
        isError = result.isError,
        onRetry = result::refetch,
        groupByDate = false,
    )
}

@Composable
private fun AllPhotosResults(onOpenPhoto: (String) -> Unit) {
    val showAi = BigShelfApp.settings.showAi
    val feed = rememberPagedPhotos("search-all-photos", invalidatedBy = setOf("photos")) { page, cursor ->
        BigShelfApp.api.photos(page, cursor = cursor, sort = "uploaded")
    }
    val photos = feed.photos.let { all -> if (showAi) all else all.filterNot { it.isAiImage } }
    ImagesGrid(
        photos = photos,
        onOpen = { onOpenPhoto(it.id) },
        fetchNextPage = feed::fetchNextPage,
        hasNextPage = feed.hasNextPage,
        isFetchingNextPage = feed.isFetching,
        isError = feed.isError,
        onRetry = feed::retry,
    )
}
