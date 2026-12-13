package com.bigshelf.app.ui.shell

import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.Role
import com.bigshelf.app.ui.theme.BsWeight
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.drawBehind
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.bigshelf.app.state.HomeCache
import com.bigshelf.app.ui.screens.explore.rememberGalleryCollections
import com.bigshelf.app.state.SelectionStore
import com.bigshelf.app.state.rememberPagedPhotos
import com.bigshelf.app.state.rememberQuery
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import com.bigshelf.app.state.AuthStore
import com.bigshelf.app.ui.LocalProfile
import com.bigshelf.app.ui.WorkspaceProfile
import com.bigshelf.app.ui.canOpen
import com.bigshelf.app.ui.Routes
import com.bigshelf.app.ui.components.BsIcon
import com.bigshelf.app.ui.components.bsClickable
import com.bigshelf.app.ui.screens.ArchiveFolderScreen
import com.bigshelf.app.ui.screens.ArchiveScreen
import com.bigshelf.app.ui.screens.StorageScreen
import com.bigshelf.app.ui.screens.BinScreen
import com.bigshelf.app.ui.screens.HomeScreen
import com.bigshelf.app.ui.screens.rememberHomeBursts
import com.bigshelf.app.ui.components.BsModal
import com.bigshelf.app.ui.screens.SettingsScreen
import com.bigshelf.app.ui.screens.SharingScreen
import com.bigshelf.app.ui.screens.explore.MemeSearchScreen
import com.bigshelf.app.ui.screens.explore.searchGraph
import com.bigshelf.app.ui.screens.people.FacePhotosScreen
import com.bigshelf.app.ui.screens.people.FacesScreen
import com.bigshelf.app.ui.screens.people.PeopleScreen
import com.bigshelf.app.ui.screens.people.PeopleTab
import com.bigshelf.app.ui.screens.people.PersonScreen
import com.bigshelf.app.ui.screens.people.UntaggedScreen
import com.bigshelf.app.ui.screens.photo.PhotoScreen
import com.bigshelf.app.BigShelfApp
import com.bigshelf.app.ui.screens.tools.DuplicatesScreen
import com.bigshelf.app.ui.screens.tools.ComposerScreen
import com.bigshelf.app.ui.screens.tools.RatingScreen
import com.bigshelf.app.ui.screens.tools.SwipeScreen
import com.bigshelf.app.ui.screens.tools.OrganizeScreen
import com.bigshelf.app.ui.screens.tools.PipelinesScreen
import com.bigshelf.app.ui.screens.tools.RunScreen
import com.bigshelf.app.ui.theme.BsColors
import com.bigshelf.app.ui.theme.BsIcons
import com.bigshelf.app.ui.theme.BsText
import com.bigshelf.app.ui.theme.BsMotion

/** The concrete path of a back-stack entry, e.g. "people/42" (web `location.pathname`). */
private fun NavBackStackEntry.path(): String {
    val route = destination.route ?: return ""
    val args = arguments ?: return route
    return Regex("""\{(\w+)\}""").replace(route) { args.getString(it.groupValues[1]).orEmpty() }
}

/** Bottom-bar tabs: label, route, icon, filled icon when active. */
private data class Tab(val label: String, val route: String, val icon: ImageVector, val activeIcon: ImageVector)

private val TABS = listOf(
    Tab("Photos", Routes.HOME, BsIcons.Images, BsIcons.ImagesFill),
    Tab("Search", Routes.SEARCH, BsIcons.MagnifyingGlass, BsIcons.MagnifyingGlassFill),
    Tab("People", Routes.PEOPLE, BsIcons.Users, BsIcons.UsersFill),
    Tab("Library", Routes.LIBRARY, BsIcons.SquaresFour, BsIcons.SquaresFourFill),
)

// Pages the Search tab owns: albums, places and the map, events, colours, bursts, smart filters
private val SEARCH_PAGES = listOf("search", "albums", "places", "map", "events", "colors", "bursts", "filtered", "tags")

/** Which tab owns [path]: Library holds everything that isn't Photos, Search or People. */
private fun tabFor(path: String) = when {
    path.isEmpty() || path == Routes.HOME -> Routes.HOME
    SEARCH_PAGES.any { path == it || path.startsWith("$it/") || path.startsWith("$it?") } -> Routes.SEARCH
    path.startsWith("people") || path.startsWith("faces") -> Routes.PEOPLE
    else -> Routes.LIBRARY
}

/**
 * App shell: the routed page over a bottom navigation bar and the upload progress box. While
 * photos are selected the selection actions take the bar's place; the viewer hides both.
 */
@Composable
fun AppShell() {
    // Live server updates (processing finished, another device's edits) while in the foreground

    val profile = remember(AuthStore.user?.id) { WorkspaceProfile(BigShelfApp.api) }
    val scope = rememberCoroutineScope()
    LifecycleResumeEffect(profile) {
        val request = scope.launch { profile.refresh() }
        onPauseOrDispose { request.cancel() }
    }
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val path = entry?.path().orEmpty()

    // Selection is per-section: carrying it into e.g. Bin would let its actions run on photos
    // picked elsewhere. Photo pages keep it, so opening a photo and coming back keeps it.
    val section = remember { mutableStateOf<String?>(null) }
    val from = remember { mutableStateOf(Routes.HOME) }
    LaunchedEffect(path) {
        if (path.isEmpty() || path.startsWith("photos/")) return@LaunchedEffect
        if (section.value != null && section.value != path) SelectionStore.clear()
        section.value = path
        from.value = path
    }

    // Keep each tab's saved scroll and navigation state when switching sections.
    fun go(route: String) {
        nav.navigate(route) {
            popUpTo(Routes.HOME) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }
    fun back() {
        if (!nav.popBackStack()) go(Routes.HOME)
    }

    val selecting = SelectionStore.count > 0
    val inViewer = path.startsWith("photos/")
    // Landscape-locked Duplicates needs every bit of height, and Swipe keeps its actions where the
    // thumb rests; Organize also keeps its exit and actions in focus, so these drop the bottom bar
    val fullScreen = inViewer || path == Routes.DUPLICATES || path == Routes.RATING || path == Routes.SWIPE || path == Routes.ORGANIZE
    // Nav and selection bar both dock below the page; selection replaces the nav
    val showNav = !selecting && !fullScreen
    Column(Modifier.fillMaxSize().background(BsColors.Background)) {
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .statusBarsPadding()
                // Landscape: keep the punch-hole camera off the grid (viewer stays full-bleed)
                .then(if (fullScreen) Modifier else Modifier.windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)))
                .then(if (selecting || showNav) Modifier else Modifier.navigationBarsPadding()),
        ) {
            CompositionLocalProvider(LocalProfile provides profile) {
                AppNavHost(nav, path, onTopLevel = ::go, onBack = ::back, sectionFrom = from.value)
            }
            UploadProgressModal(Modifier.align(Alignment.BottomCenter))
        }
        if (showNav) BottomBar(active = tabFor(path), onSelect = ::go)
        // One bar for the whole app: selection actions replace the nav while anything is picked
        if (selecting) SelectionActionBar(
            path = if (inViewer) from.value else path,
            onPersonGone = { go(Routes.PEOPLE) },
        )
    }
}

/**
 * Height a bar overlaying the bottom of the page covers; scrolling content pads by it. Always 0
 * now that the nav docks below the page instead of floating over it.
 */
val LocalBottomBarInset = staticCompositionLocalOf { 0.dp }

/** The indicator's leading edge accelerates first, then the trailing edge catches up. */
@Composable
private fun BottomBar(active: String, onSelect: (String) -> Unit) {
    val activeIndex = TABS.indexOfFirst { it.route == active }.coerceAtLeast(0)
    val indicator = updateTransition(targetState = activeIndex, label = "Bottom bar indicator")
    val startEdge by indicator.animateFloat(
        transitionSpec = {
            spring(dampingRatio = 0.78f, stiffness = if (targetState < initialState) 720f else 420f)
        },
        label = "Indicator start edge",
    ) { it + 0.1f }
    val endEdge by indicator.animateFloat(
        transitionSpec = {
            spring(dampingRatio = 0.78f, stiffness = if (targetState > initialState) 720f else 420f)
        },
        label = "Indicator end edge",
    ) { it + 0.9f }

    Row(
        Modifier
            .fillMaxWidth()
            .background(BsColors.Background)
            .drawBehind { drawLine(BsColors.Border, Offset.Zero, Offset(size.width, 0f), 1.dp.toPx()) }
            .navigationBarsPadding()
            .height(64.dp)
            .drawBehind {
                val tabWidth = size.width / TABS.size
                val widthInTabs = (endEdge - startEdge).coerceIn(0.64f, 1.55f)
                val width = tabWidth * widthInTabs
                val height = (52f - (widthInTabs - 0.8f) * 12f).dp.toPx()
                val center = (startEdge + endEdge) * 0.5f * tabWidth
                val physicalCenter = if (layoutDirection == LayoutDirection.Rtl) size.width - center else center
                val left = (physicalCenter - width / 2f).coerceIn(0f, size.width - width)
                drawRoundRect(
                    color = BsColors.SurfaceActive.copy(alpha = 0.65f),
                    topLeft = Offset(left, (size.height - height) / 2f),
                    size = Size(width, height),
                    cornerRadius = CornerRadius(height / 2f),
                )
            }
            .selectableGroup(),
    ) {
        TABS.forEach { tab ->
            val selected = tab.route == active
            val tint by animateColorAsState(if (selected) BsColors.Foreground else BsColors.Muted, BsMotion.fast(), label = "tabTint")
            Column(
                Modifier.weight(1f).fillMaxHeight().selectable(
                    selected = selected,
                    role = Role.Tab,
                    onClick = { if (!selected) onSelect(tab.route) },
                ),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
            ) {
                BsIcon(if (selected) tab.activeIcon else tab.icon, size = 24.dp, tint = tint)
                Text(tab.label, style = BsText.Xs2, color = tint)
            }
        }
    }
}

@Composable
private fun AppNavHost(nav: NavHostController, path: String, onTopLevel: (String) -> Unit, onBack: () -> Unit, sectionFrom: String) {
    val openPhoto: (String) -> Unit = { nav.navigate(Routes.photo(it)) }
    val api = BigShelfApp.api
    // The saved Home scroll position needs the same pages and burst grouping when Back recomposes it.
    val homeFeedView = rememberSaveable { mutableStateOf(false) }
    val stackHome = !homeFeedView.value
    val userId = AuthStore.user?.id
    val cache = remember(userId, stackHome) { userId?.let { HomeCache(it, stackHome) } }
    val homeFeed = rememberPagedPhotos(
        "home", userId, stackHome, invalidatedBy = setOf("photos"), holdNew = true,
        cachedPage = { cache?.read() },
    ) { page, cursor ->
        val result = api.photos(page, cursor = cursor, people = true, sort = "uploaded", stack = stackHome.takeIf { it })
        if (page == 1) cache?.save(result)
        result
    }
    val homeBursts = rememberHomeBursts(active = path == Routes.HOME && homeFeedView.value)
    val collections = rememberGalleryCollections(
        searching = path == Routes.SEARCH,
        homeReady = homeFeed.total != null || homeFeed.isError || path == Routes.ALBUMS || path == Routes.PLACES,
    )
    val people = collections.people
    val faces = rememberQuery("faces", invalidatedBy = setOf("faces"), active = path == Routes.FACES) { api.faces() }
    val untagged = rememberQuery("untagged", invalidatedBy = setOf("people"), active = path == Routes.UNTAGGED) { api.untaggedPhotos() }
    val peopleTab: (PeopleTab) -> Unit = { tab ->
        onTopLevel(
            when (tab) {
                PeopleTab.People -> Routes.PEOPLE
                PeopleTab.Faces -> Routes.FACES
                PeopleTab.Untagged -> Routes.UNTAGGED
            },
        )
    }
    NavHost(
        nav,
        startDestination = Routes.HOME,
        enterTransition = { fadeIn(BsMotion.spec()) },
        exitTransition = { fadeOut(BsMotion.fast()) },
        popEnterTransition = { fadeIn(BsMotion.spec()) },
        popExitTransition = { fadeOut(BsMotion.fast()) },
    ) {
        composable(Routes.HOME) {
            HomeScreen(
                feed = homeFeed,
                events = collections.events.data?.items.orEmpty(),
                onNavigate = { nav.navigate(it) },
                burstOf = homeBursts.data.orEmpty(),
                feedView = homeFeedView.value,
                onFeedViewChange = { homeFeedView.value = it },
                onOpenPhoto = openPhoto,
            )
        }
        profilePage(Routes.MEME_SEARCH, onBack) { MemeSearchScreen(openPhoto, onBack) }
        composable(Routes.LIBRARY) { LibraryScreen(onNavigate = { nav.navigate(it) }) }
        searchGraph(nav, collections, onBack = onBack, openPhoto = openPhoto)
        composable(Routes.PEOPLE) { PeopleScreen(people, onPerson = { nav.navigate(Routes.person(it)) }, onTab = peopleTab) }
        composable(Routes.FACES) { FacesScreen(faces, onFace = { nav.navigate(Routes.face(it)) }, onTab = peopleTab, onOpenPhoto = openPhoto) }
        composable(Routes.UNTAGGED) { UntaggedScreen(untagged, onOpenPhoto = openPhoto, onTab = peopleTab) }
        composable(Routes.PERSON, arguments = listOf(navArgument("personId") { type = NavType.StringType })) {
            PersonScreen(
                personId = it.arguments?.getString("personId").orEmpty(),
                onMerged = { id ->
                    nav.navigate(Routes.person(id)) {
                        popUpTo(Routes.PERSON) { inclusive = true }
                    }
                },
                onBack = onBack,
                onOpenPhoto = openPhoto,
            )
        }
        composable(Routes.FACE, arguments = listOf(navArgument("faceId") { type = NavType.StringType })) {
            FacePhotosScreen(
                faceId = it.arguments?.getString("faceId").orEmpty(),
                onBack = onBack,
                onOpenPhoto = openPhoto,
            )
        }
        composable(Routes.BIN) { BinScreen(onOpenPhoto = openPhoto, onBack = onBack) }
        composable(Routes.ARCHIVE) { ArchiveScreen(onFolder = { nav.navigate(Routes.archiveFolder(it)) }, onBack = onBack) }
        composable(Routes.ARCHIVE_FOLDER, arguments = listOf(navArgument("folder") { type = NavType.StringType })) {
            ArchiveFolderScreen(
                folder = it.arguments?.getString("folder").orEmpty(),
                onBack = onBack,
                onOpenPhoto = openPhoto,
            )
        }
        composable(Routes.SETTINGS) { SettingsScreen(onBack = onBack) }
        composable(Routes.STORAGE) { StorageScreen(onBack = onBack) }
        composable(Routes.SHARING) { SharingScreen(onBack = onBack, onNavigate = { nav.navigate(it) }) }
        profilePage(Routes.PIPELINES, onBack) { PipelinesScreen(onBack = onBack, onRun = { nav.navigate(Routes.run(it)) }) }
        composable(Routes.RUN, arguments = listOf(navArgument("runId") { type = NavType.StringType })) {
            ProfileGate(Routes.PIPELINES, onBack) { RunScreen(runId = it.arguments?.getString("runId").orEmpty(), onBack = onBack) }
        }
        profilePage(Routes.DUPLICATES, onBack) { DuplicatesScreen(onBack = onBack, onOpenPhoto = openPhoto) }
        profilePage(Routes.ORGANIZE, onBack) { OrganizeScreen(onBack = onBack, onOpenPhoto = openPhoto) }
        composable(Routes.PHOTO, arguments = listOf(navArgument("photoId") { type = NavType.StringType })) {
            PhotoScreen(
                photoId = it.arguments?.getString("photoId").orEmpty(),
                onBack = { if (!nav.popBackStack()) onTopLevel(sectionFrom) },
                onPerson = { nav.navigate(Routes.person(it)) },
                onMap = { lat, lon -> nav.navigate(Routes.map(lat, lon)) },
                onOpenPhoto = { id -> nav.navigate(Routes.photo(id)) },
                onDeleted = { if (!nav.popBackStack(sectionFrom, inclusive = false)) onTopLevel(sectionFrom) },
            )
        }
        profilePage(Routes.RATING, onBack) { RatingScreen(onBack = onBack, onOpenPhoto = openPhoto) }
        profilePage(Routes.SWIPE, onBack) { SwipeScreen(onBack = onBack) }
        profilePage(Routes.COMPOSER, onBack) { ComposerScreen(onBack = onBack, onOpenPhoto = openPhoto) }
    }
}

private fun androidx.navigation.NavGraphBuilder.profilePage(route: String, onBack: () -> Unit, content: @Composable () -> Unit) {
    composable(route) { ProfileGate(route, onBack, content) }
}

@Composable
private fun ProfileGate(route: String, onBack: () -> Unit, content: @Composable () -> Unit) {
    val profile = LocalProfile.current
    if (canOpen(profile.value, route)) content()
    else if (profile.value != null || profile.failed) LaunchedEffect(route) { onBack() }
}
