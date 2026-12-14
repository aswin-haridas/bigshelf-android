package com.bigshelf.app.ui.screens.explore

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import com.bigshelf.app.ui.photos.photoDestination
import androidx.navigation.navArgument
import com.bigshelf.app.data.PhotoFilter
import com.bigshelf.app.ui.Routes

private fun optional(name: String) = navArgument(name) {
    type = NavType.StringType
    nullable = true
    defaultValue = null
}

/** The Search tab's pages: albums, places and the map, events, colours, smart filters. */
internal fun NavGraphBuilder.searchGraph(nav: NavHostController, collections: GalleryCollections, onBack: () -> Unit, openPhoto: (String) -> Unit) {
    val go: (String) -> Unit = { nav.navigate(it) }
    photoDestination(Routes.SEARCH) { SearchScreen(collections, onNavigate = go, onOpenPhoto = openPhoto) }
    composable(Routes.ALBUMS) { AlbumsScreen(collections.albums, onBack = onBack, onNavigate = go) }
    photoDestination(Routes.ALBUM, arguments = listOf(navArgument("albumId") { type = NavType.StringType })) {
        AlbumScreen(it.arguments?.getString("albumId").orEmpty(), onBack = onBack, onNavigate = go, onOpenPhoto = openPhoto)
    }
    composable(Routes.PLACES) { PlacesScreen(collections.places, onBack = onBack, onNavigate = go) }
    composable(Routes.MAP, arguments = listOf(optional("lat"), optional("lon"))) {
        MapScreen(
            lat = it.arguments?.getString("lat")?.toDoubleOrNull(),
            lon = it.arguments?.getString("lon")?.toDoubleOrNull(),
            onBack = onBack,
            onNavigate = go,
        )
    }
    composable(Routes.EVENTS) { EventsScreen(collections.events.data, onBack = onBack, onNavigate = go) }
    photoDestination(Routes.COLOR, arguments = listOf(navArgument("color") { type = NavType.StringType })) {
        ColorScreen(it.arguments?.getString("color").orEmpty(), onBack = onBack, onOpenPhoto = openPhoto)
    }
    photoDestination(Routes.TAG, arguments = listOf(navArgument("tag") { type = NavType.StringType })) {
        TagScreen(it.arguments?.getString("tag").orEmpty(), onBack = onBack, onOpenPhoto = openPhoto)
    }
    photoDestination(
        Routes.FILTERED,
        arguments = listOf(optional("title"), optional("from"), optional("to"), optional("bbox"), optional("unorganized")),
    ) {
        val args = it.arguments
        val filter = PhotoFilter(
            takenFrom = args?.getString("from"),
            takenTo = args?.getString("to"),
            bbox = args?.getString("bbox")?.split(",")?.mapNotNull(String::toDoubleOrNull)?.takeIf { box -> box.size == 4 },
            unorganized = args?.getString("unorganized") == "true",
        )
        FilteredPhotosScreen(args?.getString("title") ?: "Photos", filter, onBack = onBack, onOpenPhoto = openPhoto, onNavigate = go)
    }
}
