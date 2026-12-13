package com.bigshelf.app.ui.screens.explore

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import com.bigshelf.app.BigShelfApp
import com.bigshelf.app.data.AlbumListItem
import com.bigshelf.app.data.EventList
import com.bigshelf.app.data.NamedPlace
import com.bigshelf.app.data.PersonList
import com.bigshelf.app.data.PlaceNames
import com.bigshelf.app.data.TagSummary
import com.bigshelf.app.state.QueryState
import com.bigshelf.app.state.rememberQuery
import com.bigshelf.app.ui.photos.personImageSrc
import kotlinx.coroutines.delay

internal class GalleryCollections(
    val people: QueryState<PersonList>,
    val events: QueryState<EventList>,
    val albums: QueryState<List<AlbumListItem>>,
    val allAlbums: QueryState<List<AlbumListItem>>,
    val places: QueryState<List<NamedPlace>>,
    val things: QueryState<List<TagSummary>>,
)

@Composable
internal fun rememberGalleryCollections(searching: Boolean, homeReady: Boolean): GalleryCollections {
    val context = LocalContext.current.applicationContext
    val api = BigShelfApp.api
    var warm by remember { mutableStateOf(false) }
    LaunchedEffect(homeReady) {
        if (homeReady) {
            delay(350)
            warm = true
        }
    }
    val active = searching || warm
    val people = rememberQuery("people", invalidatedBy = setOf("people")) { api.people() }
    val events = rememberQuery("events-preview", invalidatedBy = setOf("photos")) { api.events(limit = 12) }
    val albums = rememberQuery("albums-top", invalidatedBy = setOf("albums", "photos"), active = active) {
        api.albums(topLevel = true)
    }
    val allAlbums = rememberQuery("albums-all", invalidatedBy = setOf("albums"), active = searching) { api.albums() }
    val places = rememberQuery("places", invalidatedBy = setOf("photos"), active = active) { PlaceNames.places(context) }
    val things = rememberQuery("tags", invalidatedBy = setOf("photos"), active = active) { api.tags() }

    // Warm only the first visible row of each collection, one request at a time.
    LaunchedEffect(warm, people.data, albums.data, places.data, things.data) {
        if (!warm) return@LaunchedEffect
        val covers = buildList {
            people.data?.items?.filter { it.photoCount > 0 && !it.isSkipped }?.take(5)?.mapNotNullTo(this, ::personImageSrc)
            albums.data?.take(3)?.mapNotNullTo(this) { it.coverPhoto?.thumbnailUrl }
            places.data?.take(3)?.mapNotNullTo(this) { it.cover?.thumbnailUrl }
            things.data?.take(3)?.mapNotNullTo(this) { it.cover?.thumbnailUrl }
        }
        val loader = SingletonImageLoader.get(context)
        for (src in covers.distinct()) {
            loader.execute(ImageRequest.Builder(context).data(api.mediaUrl(src)).size(480).build())
        }
    }
    return remember(people, events, albums, allAlbums, places, things) {
        GalleryCollections(people, events, albums, allAlbums, places, things)
    }
}
