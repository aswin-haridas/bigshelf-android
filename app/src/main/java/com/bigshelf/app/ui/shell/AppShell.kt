package com.bigshelf.app.ui.shell

import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.height
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import com.bigshelf.app.ui.theme.BsShapes
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.bigshelf.app.ui.photos.photoDestination
import com.bigshelf.app.ui.photos.PhotoTransitions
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
import com.bigshelf.app.ui.components.pressScale
import com.bigshelf.app.ui.components.bsClickable
import com.bigshelf.app.ui.screens.ArchiveFolderScreen
import com.bigshelf.app.ui.screens.ArchiveScreen
import com.bigshelf.app.ui.screens.StorageScreen
import com.bigshelf.app.ui.screens.BinScreen
import com.bigshelf.app.ui.screens.CameraScreen
import com.bigshelf.app.ui.screens.HomeScreen
import com.bigshelf.app.ui.components.BsModal
import com.bigshelf.app.ui.screens.SettingsScreen
import com.bigshelf.app.ui.screens.SharingScreen
import com.bigshelf.app.ui.screens.explore.searchGraph
import com.bigshelf.app.ui.screens.people.FacePhotosScreen
import com.bigshelf.app.ui.screens.people.PeopleScreen
import com.bigshelf.app.ui.screens.people.PeopleTab
import com.bigshelf.app.ui.screens.people.PersonScreen
import com.bigshelf.app.ui.screens.people.UntaggedScreen
import com.bigshelf.app.ui.screens.photo.PhotoScreen
import com.bigshelf.app.BigShelfApp
import com.bigshelf.app.ui.screens.tools.DuplicatesScreen
import com.bigshelf.app.ui.screens.tools.RatingScreen
import com.bigshelf.app.ui.screens.tools.SwipeScreen
import com.bigshelf.app.ui.screens.tools.OrganizeScreen
import com.bigshelf.app.ui.screens.tools.PipelinesScreen
import com.bigshelf.app.ui.theme.BsColors
import com.bigshelf.app.ui.theme.BsIcons
import com.bigshelf.app.ui.theme.BsMotion

/** The concrete path of a back-stack entry, e.g. "people/42" (web `location.pathname`). */
private fun NavBackStackEntry.path(): String {
    val route = destination.route ?: return ""
    val args = arguments ?: return route
    return Regex("""\{(\w+)\}""").replace(route) { args.getString(it.groupValues[1]).orEmpty() }
}

private data class Tab(val label: String, val route: String, val icon: ImageVector)

private val TABS = listOf(
    Tab("Photos", Routes.HOME, BsIcons.Images),
    Tab("Search", Routes.SEARCH, BsIcons.MagnifyingGlass),
    Tab("People", Routes.PEOPLE, BsIcons.Users),
    Tab("Library", Routes.LIBRARY, BsIcons.SquaresFour),
)

// Pages the Search tab owns: albums, places and the map, events, colours, smart filters
private val SEARCH_PAGES = listOf("search", "albums", "places", "map", "events", "colors", "filtered", "tags")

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

    // Tab taps open the section root, even when reselecting the current tab.
    fun go(route: String) {
        nav.navigate(route) {
            popUpTo(Routes.HOME) { inclusive = false }
            launchSingleTop = true
        }
    }
    fun back() {
        if (!nav.popBackStack()) go(Routes.HOME)
    }

    val selecting = SelectionStore.count > 0
    val inViewer = path.startsWith("photos/")
    // Landscape-locked Duplicates needs every bit of height, and Swipe keeps its actions where the
    // thumb rests; Organize also keeps its exit and actions in focus, so these drop the bottom bar
    val fullScreen = inViewer || path == Routes.CAMERA || path == Routes.DUPLICATES || path == Routes.RATING || path == Routes.SWIPE || path == Routes.ORGANIZE
    val showNav = !selecting && !fullScreen
    val haze = remember { HazeState() }
    val density = LocalDensity.current
    var hidden by remember(entry, showNav) { mutableStateOf(false) }
    val scroll = remember(entry, showNav, density) {
        object : NestedScrollConnection {
            private var distance = 0f
            private val threshold = with(density) { 24.dp.toPx() }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (available.y > 0f) {
                    hidden = false
                    distance = 0f
                } else if (source == NestedScrollSource.UserInput && consumed.y != 0f) {
                    if (distance * consumed.y < 0) distance = 0f
                    distance += consumed.y
                    if (kotlin.math.abs(distance) >= threshold) {
                        hidden = distance < 0f
                        distance = 0f
                    }
                }
                return Offset.Zero
            }
        }
    }
    val inset = if (showNav) BottomBarHeight else 0.dp
    Column(Modifier.fillMaxSize().background(BsColors.Background)) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            val backdrop = if (showNav) Modifier.nestedScroll(scroll).hazeSource(haze) else Modifier
            Box(Modifier.fillMaxSize().then(backdrop)) {
                CompositionLocalProvider(LocalProfile provides profile, LocalBottomBarInset provides inset) {
                    PhotoTransitions {
                        AppNavHost(nav, path, onTopLevel = ::go, onBack = ::back, sectionFrom = from.value)
                    }
                }
            }
            if (path != Routes.CAMERA) {
                UploadProgressModal(Modifier.align(Alignment.BottomCenter).padding(bottom = inset))
            }
            if (showNav) {
                androidx.compose.animation.AnimatedVisibility(
                    visible = !hidden,
                    modifier = Modifier.align(Alignment.BottomCenter),
                    enter = slideInVertically(spring(dampingRatio = 0.9f, stiffness = 450f)) { it } + fadeIn(),
                    exit = slideOutVertically(tween(200)) { it } + fadeOut(tween(180)),
                ) {
                    BottomBar(active = tabFor(path), haze = haze, onSelect = ::go)
                }
            }
        }
        // One bar for the whole app: selection actions replace the nav while anything is picked
        if (selecting) SelectionActionBar(
            path = if (inViewer) from.value else path,
            onPersonGone = { go(Routes.PEOPLE) },
        )
    }
}

/** Stable end padding keeps the final item reachable without shifting content during scroll. */
val LocalBottomBarInset = staticCompositionLocalOf { 0.dp }

private val BottomBarHeight = 70.dp

/** Slide a fixed circle between equally spaced tab centres. */
@Composable
private fun BottomBar(active: String, haze: HazeState, onSelect: (String) -> Unit) {
    val activeIndex = TABS.indexOfFirst { it.route == active }.coerceAtLeast(0)
    val position by animateFloatAsState(
        activeIndex.toFloat(), spring(dampingRatio = 0.9f, stiffness = 420f), label = "tabPosition",
    )

    Row(
        Modifier
            .widthIn(max = 250.dp)
            .fillMaxWidth()
            .height(BottomBarHeight)
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .clip(BsShapes.Full)
            .hazeEffect(haze) {
                backgroundColor = BsColors.Background
                blurRadius = 24.dp
                noiseFactor = 0.035f
                tints = listOf(HazeTint(BsColors.Surface.copy(alpha = 0.78f)))
            }
            .border(1.dp, BsColors.Foreground.copy(alpha = 0.14f), BsShapes.Full)
            .padding(5.dp)
            .drawBehind {
                val radius = size.height / 2f
                val fraction = (position / TABS.lastIndex).coerceIn(0f, 1f)
                val x = radius + (size.width - size.height) * fraction
                drawCircle(
                    color = BsColors.Foreground.copy(alpha = 0.16f),
                    radius = radius,
                    center = Offset(if (layoutDirection == LayoutDirection.Rtl) size.width - x else x, radius),
                )
            }
            .selectableGroup(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        TABS.forEach { tab ->
            val interaction = remember { MutableInteractionSource() }
            val selected = tab.route == active
            val lift by animateFloatAsState(
                if (selected) 1f else 0f,
                spring(dampingRatio = 0.72f, stiffness = 480f),
                label = "tabLift",
            )
            val tint by animateColorAsState(if (selected) BsColors.Foreground else BsColors.Muted, BsMotion.spec(), label = "tabTint")
            Box(
                Modifier
                    .width(48.dp)
                    .fillMaxHeight()
                    .semantics { contentDescription = tab.label }
                    .pressScale(interaction)
                    .selectable(
                        selected = selected,
                        interactionSource = interaction,
                        indication = null,
                        role = Role.Tab,
                        onClick = { onSelect(tab.route) },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                BsIcon(
                    tab.icon,
                    modifier = Modifier.graphicsLayer { scaleX = 1f + 0.06f * lift; scaleY = scaleX },
                    size = 24.dp,
                    tint = tint,
                )
            }
        }
    }
}

@Composable
private fun AppNavHost(nav: NavHostController, path: String, onTopLevel: (String) -> Unit, onBack: () -> Unit, sectionFrom: String) {
    val openPhoto: (String) -> Unit = { nav.navigate(Routes.photo(it)) }
    val api = BigShelfApp.api
    val userId = AuthStore.user?.id
    val cache = remember(userId) { userId?.let(::HomeCache) }
    val homeFeed = rememberPagedPhotos(
        "home", userId, invalidatedBy = setOf("photos"), holdNew = true,
        cachedPage = { cache?.read() },
    ) { page, cursor ->
        val result = api.photos(page, cursor = cursor, people = true, sort = "uploaded")
        if (page == 1) cache?.save(result)
        result
    }
    val collections = rememberGalleryCollections(
        searching = path == Routes.SEARCH,
        homeReady = homeFeed.total != null || homeFeed.isError || path == Routes.ALBUMS || path == Routes.PLACES,
    )
    val people = collections.people
    val faces = rememberQuery("faces", invalidatedBy = setOf("faces"), active = path == Routes.PEOPLE) { api.faces() }
    val untagged = rememberQuery("untagged", invalidatedBy = setOf("people"), active = path == Routes.UNTAGGED) { api.untaggedPhotos() }
    val peopleTab: (PeopleTab) -> Unit = { tab ->
        onTopLevel(
            when (tab) {
                PeopleTab.People -> Routes.PEOPLE
                PeopleTab.Untagged -> Routes.UNTAGGED
            },
        )
    }
    NavHost(
        nav,
        startDestination = Routes.HOME,
        enterTransition = {
            if (targetState.destination.route == Routes.PHOTO) fadeIn(tween(300, easing = LinearEasing))
            else fadeIn(BsMotion.spec())
        },
        exitTransition = {
            if (targetState.destination.route == Routes.PHOTO) fadeOut(tween(300, easing = LinearEasing))
            else fadeOut(BsMotion.fast())
        },
        popEnterTransition = { fadeIn(BsMotion.spec()) },
        popExitTransition = {
            if (initialState.destination.route == Routes.PHOTO) fadeOut(tween(300, easing = LinearEasing))
            else fadeOut(BsMotion.fast())
        },
    ) {
        composable(Routes.CAMERA) { CameraScreen(onBack) }
        photoDestination(Routes.HOME) {
            HomeScreen(
                feed = homeFeed,
                onNavigate = { nav.navigate(it) },
                onOpenPhoto = openPhoto,
            )
        }
        composable(Routes.LIBRARY) { LibraryScreen(onNavigate = { nav.navigate(it) }) }
        searchGraph(nav, collections, onBack = onBack, openPhoto = openPhoto)
        composable(Routes.PEOPLE) {
            PeopleScreen(
                people, faces,
                onPerson = { nav.navigate(Routes.person(it)) },
                onFace = { nav.navigate(Routes.face(it)) },
                onTab = peopleTab,
            )
        }
        composable("faces") {
            // Previously saved navigation stacks can still contain the former Faces tab.
            LaunchedEffect(Unit) {
                nav.navigate(Routes.PEOPLE) {
                    popUpTo("faces") { inclusive = true }
                    launchSingleTop = true
                }
            }
        }
        photoDestination(Routes.UNTAGGED) { UntaggedScreen(untagged, onOpenPhoto = openPhoto, onTab = peopleTab) }
        photoDestination(Routes.PERSON, arguments = listOf(navArgument("personId") { type = NavType.StringType })) {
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
        photoDestination(Routes.FACE, arguments = listOf(navArgument("faceId") { type = NavType.StringType })) {
            FacePhotosScreen(
                faceId = it.arguments?.getString("faceId").orEmpty(),
                onBack = onBack,
                onOpenPhoto = openPhoto,
            )
        }
        photoDestination(Routes.BIN) { BinScreen(onOpenPhoto = openPhoto, onBack = onBack) }
        composable(Routes.ARCHIVE) { ArchiveScreen(onFolder = { nav.navigate(Routes.archiveFolder(it)) }, onBack = onBack) }
        photoDestination(Routes.ARCHIVE_FOLDER, arguments = listOf(navArgument("folder") { type = NavType.StringType })) {
            ArchiveFolderScreen(
                folder = it.arguments?.getString("folder").orEmpty(),
                onBack = onBack,
                onOpenPhoto = openPhoto,
            )
        }
        composable(Routes.SETTINGS) { SettingsScreen(onBack = onBack, onPipelines = { nav.navigate(Routes.PIPELINES) }) }
        composable(Routes.STORAGE) { StorageScreen(onBack = onBack) }
        composable(Routes.SHARING) { SharingScreen(onBack = onBack, onNavigate = { nav.navigate(it) }) }
        composable(Routes.PIPELINES) { PipelinesScreen(onBack = onBack) }
        profilePage(Routes.DUPLICATES, onBack) { DuplicatesScreen(onBack = onBack, onOpenPhoto = openPhoto) }
        profilePage(Routes.ORGANIZE, onBack) { OrganizeScreen(onBack = onBack, onOpenPhoto = openPhoto) }
        photoDestination(Routes.PHOTO, arguments = listOf(navArgument("photoId") { type = NavType.StringType })) {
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
        profilePage(Routes.SWIPE, onBack) { SwipeScreen(onBack = onBack, onOpenPhoto = openPhoto) }
    }
}

private fun androidx.navigation.NavGraphBuilder.profilePage(route: String, onBack: () -> Unit, content: @Composable () -> Unit) {
    photoDestination(route) { ProfileGate(route, onBack, content) }
}

@Composable
private fun ProfileGate(route: String, onBack: () -> Unit, content: @Composable () -> Unit) {
    val profile = LocalProfile.current
    if (canOpen(profile.value, route)) content()
    else if (profile.value != null || profile.failed) LaunchedEffect(route) { onBack() }
}
