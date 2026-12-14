package com.bigshelf.app.ui.screens

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import coil3.compose.AsyncImage
import com.bigshelf.app.BigShelfApp
import com.bigshelf.app.data.Photo
import com.bigshelf.app.state.AuthStore
import com.bigshelf.app.state.DeviceMedia
import com.bigshelf.app.state.PagedPhotos
import com.bigshelf.app.state.UploadStore
import com.bigshelf.app.state.mergeHomePhotos
import com.bigshelf.app.state.photoInstant
import com.bigshelf.app.ui.components.BsButton
import com.bigshelf.app.ui.components.BsIcon
import com.bigshelf.app.ui.components.BsIconButton
import com.bigshelf.app.ui.components.ButtonVariant
import com.bigshelf.app.ui.components.Spinner
import com.bigshelf.app.ui.components.bsClickable
import com.bigshelf.app.ui.photos.ImagesGrid
import com.bigshelf.app.state.ViewerList
import com.bigshelf.app.ui.shell.rememberUploadPicker
import com.bigshelf.app.ui.theme.BsColors
import com.bigshelf.app.ui.theme.BsIcons
import com.bigshelf.app.ui.theme.BsShapes
import com.bigshelf.app.ui.theme.BsText
import com.bigshelf.app.ui.theme.BsWeight
import com.bigshelf.app.ui.Routes
import kotlinx.coroutines.launch

@Composable
internal fun HomeScreen(
    feed: PagedPhotos,
    onNavigate: (String) -> Unit,
    onOpenPhoto: (String) -> Unit,
) {
    val upload = rememberUploadPicker()
    val context = LocalContext.current
    val userId = AuthStore.user?.id
    var hasMediaAccess by remember { mutableStateOf(DeviceMedia.hasAccess(context)) }
    var bannerDismissed by rememberSaveable { mutableStateOf(false) }
    var deniedPermanently by remember { mutableStateOf(false) }
    val askMediaPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        val granted = DeviceMedia.hasAccess(context)
        hasMediaAccess = granted
        if (granted) {
            deniedPermanently = false
            DeviceMedia.start(userId)
        } else {
            val activity = context as? Activity
            val canAskAgain = activity != null && DeviceMedia.requestedPermissions.any {
                ActivityCompat.shouldShowRequestPermissionRationale(activity, it)
            }
            if (!canAskAgain) deniedPermanently = true
        }
    }
    LifecycleResumeEffect(userId) {
        val granted = DeviceMedia.hasAccess(context)
        hasMediaAccess = granted
        if (granted) {
            deniedPermanently = false
            DeviceMedia.start(userId)
        }
        onPauseOrDispose {}
    }
    LaunchedEffect(userId, hasMediaAccess) {
        if (hasMediaAccess) {
            DeviceMedia.start(userId)
        } else if (!BigShelfApp.settings.askedMediaPermission) {
            BigShelfApp.settings.markMediaPermissionAsked()
            askMediaPermission.launch(DeviceMedia.requestedPermissions)
        }
    }

    val showAi = BigShelfApp.settings.showAi
    val filter: (List<Photo>) -> List<Photo> = { all -> if (showAi) all else all.filterNot { it.isAiImage } }
    val listedIds = remember(feed.photos) { feed.photos.mapTo(HashSet()) { it.id } }
    val previews = UploadStore.previews.filterNot { it.photoId in listedIds }
    LaunchedEffect(listedIds, UploadStore.previews) {
        if (previews.size != UploadStore.previews.size) UploadStore.removeListedPreviews(listedIds)
    }
    val showPermissionBanner = !hasMediaAccess && !bannerDismissed
    val homeHeader: (@Composable () -> Unit)? = if (!showPermissionBanner && previews.isEmpty()) null else {
        {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (showPermissionBanner) {
                    DeviceMediaBanner(
                        openSettings = deniedPermanently,
                        onAllow = {
                            if (deniedPermanently) {
                                context.startActivity(
                                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")),
                                )
                            } else {
                                askMediaPermission.launch(DeviceMedia.requestedPermissions)
                            }
                        },
                        onDismiss = { bannerDismissed = true },
                    )
                }
                if (previews.isNotEmpty()) UploadPreviews(previews, onOpenPhoto)
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Photos", Modifier.weight(1f), style = BsText.Xl2.copy(fontWeight = BsWeight.Semibold))
            BsIconButton(BsIcons.PaperPlaneTilt, "Sharing", iconSize = 24.dp, onClick = { onNavigate(Routes.SHARING) })
            BsIconButton(BsIcons.Camera, "Open camera", iconSize = 24.dp, onClick = { onNavigate(Routes.CAMERA) })
            BsIconButton(BsIcons.Plus, "Upload", iconSize = 24.dp, onClick = upload)
        }
        // Hoisted so the "New photos" button can scroll them to the top
        val gridState = rememberLazyGridState()
        val scope = rememberCoroutineScope()
        val atTop by remember(gridState) {
            derivedStateOf {
                gridState.firstVisibleItemIndex == 0 && gridState.firstVisibleItemScrollOffset == 0
            }
        }
        val newCount = filter(feed.newPhotos).size
        val hasNew = newCount > 0 || feed.newNeedsReload
        val jumpToNew: suspend () -> Unit = {
            feed.showNew()
            // Lists keep their place by key, so without this the new photos land just above view
            gridState.scrollToItem(0)
        }
        // Nobody is reading below the top: show new photos straight away
        LaunchedEffect(hasNew, atTop) { if (hasNew && atTop) jumpToNew() }
        Box(Modifier.fillMaxSize()) {
            val cloud = remember(feed.photos, showAi) { filter(feed.photos) }
            val oldestCloud = remember(feed.photos) {
                feed.photos.mapNotNull { photoInstant(it.takenAt ?: it.createdAt) }.minOrNull()
            }
            val localPhotos = DeviceMedia.unbackedUp
            val photos = remember(cloud, localPhotos, oldestCloud, feed.hasNextPage, feed.isError, feed.isFetching) {
                mergeHomePhotos(
                    cloud = cloud,
                    local = localPhotos,
                    oldestCloud = oldestCloud,
                    gateByOldestCloud = feed.hasNextPage && !feed.isError && (feed.photos.isNotEmpty() || feed.isFetching),
                )
            }
            ImagesGrid(
                photos = photos,
                onOpen = { onOpenPhoto(it.id) },
                fetchNextPage = feed::fetchNextPage,
                hasNextPage = feed.hasNextPage,
                isFetchingNextPage = feed.isFetching,
                isError = feed.isError,
                onRetry = feed::retry,
                header = homeHeader,
                showEmptyState = previews.isEmpty() && !DeviceMedia.isScanning,
                state = gridState,
            )
            if ((hasNew || previews.isNotEmpty()) && !atTop) {
                NewPhotosButton(
                    when {
                        previews.isNotEmpty() -> "New uploads"
                        feed.newNeedsReload -> "New photos"
                        else -> "$newCount new ${if (newCount == 1) "photo" else "photos"}"
                    },
                    Modifier.align(Alignment.TopCenter).padding(top = 8.dp),
                ) { scope.launch { jumpToNew() } }
            }
        }
    }
}

@Composable
private fun DeviceMediaBanner(openSettings: Boolean, onAllow: () -> Unit, onDismiss: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(BsShapes.Xl)
            .background(BsColors.Surface)
            .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        BsIcon(BsIcons.CloudSlash, size = 20.dp, tint = BsColors.Muted)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Device photos & videos", style = BsText.Sm.copy(fontWeight = BsWeight.Medium))
            Text("Show local media not backed up to BigShelf", style = BsText.Xs, color = BsColors.Muted)
        }
        BsButton(
            onClick = onAllow,
            variant = ButtonVariant.Secondary,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            textStyle = BsText.Xs,
        ) {
            Text(if (openSettings) "Settings" else "Allow")
        }
        BsIconButton(BsIcons.X, "Dismiss", iconSize = 16.dp, onClick = onDismiss)
    }
}

@Composable
private fun UploadPreviews(previews: List<UploadStore.Preview>, onOpenPhoto: (String) -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        items(previews, key = { it.id }) { preview ->
            val photoId = preview.photoId
            val open = if (photoId == null) Modifier else Modifier.bsClickable {
                ViewerList.photos = emptyList()
                onOpenPhoto(photoId)
            }
            Box(
                Modifier.size(96.dp, 128.dp).clip(BsShapes.Md).background(BsColors.Surface).then(open),
            ) {
                AsyncImage(
                    model = preview.uri,
                    contentDescription = if (photoId == null) "Upload preview, adding to library" else "Uploaded photo",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                if (photoId == null) Spinner(Modifier.align(Alignment.BottomEnd).padding(6.dp), size = 16.dp)
            }
        }
    }
}

/** Floating pill over the top of Home for photos that arrived while scrolled down; tap jumps up to them. */
@Composable
private fun NewPhotosButton(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    BsButton(
        onClick,
        modifier,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
        textStyle = BsText.Xs,
        shape = BsShapes.Full,
    ) {
        BsIcon(BsIcons.ArrowUp, size = 14.dp)
        Text(label)
    }
}
