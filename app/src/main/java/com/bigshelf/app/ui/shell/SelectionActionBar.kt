package com.bigshelf.app.ui.shell

import android.net.Uri
import com.bigshelf.app.ui.photos.photoCountLabel
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.bigshelf.app.BigShelfApp
import com.bigshelf.app.data.Downloads
import com.bigshelf.app.state.PhotoEvents
import com.bigshelf.app.state.SelectionStore
import com.bigshelf.app.state.UploadStore
import com.bigshelf.app.ui.screens.explore.AlbumPickerModal
import com.bigshelf.app.state.rememberQuery
import com.bigshelf.app.ui.components.BsButton
import com.bigshelf.app.ui.components.BsIcon
import com.bigshelf.app.ui.components.BsInput
import com.bigshelf.app.ui.components.BsModal
import com.bigshelf.app.ui.components.ButtonVariant
import com.bigshelf.app.ui.components.ConfirmModal
import com.bigshelf.app.ui.components.Spinner
import com.bigshelf.app.ui.components.bsClickable
import com.bigshelf.app.ui.components.toast
import com.bigshelf.app.ui.theme.BsColors
import com.bigshelf.app.ui.theme.BsIcons
import com.bigshelf.app.ui.theme.BsShapes
import com.bigshelf.app.ui.theme.BsText
import com.bigshelf.app.ui.theme.BsWeight
import com.bigshelf.app.ui.theme.Neutral
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch


/**
 * Port of components/SelectionActionBar.tsx: one bulk bar for the whole app, docked in place
 * of the bottom nav while anything is selected.
 * Bin and Archive get restore / unarchive instead of the library actions; a person's page
 * adds Untag. Back clears the selection (the web's Escape).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SelectionActionBar(path: String, onPersonGone: () -> Unit, modifier: Modifier = Modifier) {
    val count = SelectionStore.count
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var pending by remember { mutableStateOf<String?>(null) }
    // "copy" (add to album) or "move" (out of this album into another)
    var albumPicker by remember { mutableStateOf<String?>(null) }
    var confirmPurge by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(false) }
    val busy = pending != null
    val api = BigShelfApp.api

    BackHandler(enabled = count > 0 && albumPicker == null) { SelectionStore.clear() }

    // Inside an album, photos can be moved to another album or taken out of this one
    val albumId = Regex("""^albums/([^/]+)$""").find(path)?.groupValues?.get(1)
    val mode = when {
        path.startsWith("bin") -> "bin"
        path.startsWith("archive") -> "archive"
        albumId != null -> "album"
        else -> "library"
    }
    val personId = Regex("""^people/([^/]+)$""").find(path)?.groupValues?.get(1)?.takeIf { it != "untagged" }
    val unselected = SelectionStore.visible.filterNot { SelectionStore.isSelected(it.id) }
    val selectedPhotos = SelectionStore.photos.values.toList()
    val localSelected = selectedPhotos.filter { it.isLocal }
    val cloudSelected = selectedPhotos.filterNot { it.isLocal }
    val cloudIds = cloudSelected.mapTo(HashSet()) { it.id }

    // Every action moves photos out of the view they're in, so all photo views refresh after
    // [undo] puts the photos back; it's offered on the success toast
    fun runBulk(
        name: String,
        success: (Int) -> String,
        failure: String,
        undo: (suspend (Set<String>) -> Unit)? = null,
        request: suspend (Set<String>) -> Unit,
    ) {
        if (cloudIds.isEmpty() || busy) return
        val ids = cloudIds
        pending = name
        scope.launch {
            try {
                request(ids)
                if (undo == null) toast.success(success(ids.size))
                else toast.success(success(ids.size), "Undo") {
                    scope.launch {
                        try {
                            undo(ids)
                        } catch (_: Exception) {
                            toast.error("Couldn't undo")
                        } finally {
                            PhotoEvents.invalidateAll()
                            PhotoEvents.invalidate("albums")
                        }
                    }
                }
                SelectionStore.clear()
            } catch (_: Exception) {
                toast.error(failure)
            } finally {
                PhotoEvents.invalidateAll()
                PhotoEvents.invalidate("albums")
                pending = null
            }
        }
    }

    @Composable
    fun Actions(overflow: Boolean) {
        @Composable
        fun Action(name: String, icon: ImageVector, label: String, danger: Boolean = false, onClick: () -> Unit) {
            val primary = name in setOf("backup", "album", "copy", "share", "download", "restore")
            if (primary != overflow) {
                val tint = if (danger) BsColors.Danger else BsColors.Foreground
                BsButton(
                    onClick = { more = false; onClick() },
                    modifier = if (overflow) Modifier.fillMaxWidth() else Modifier,
                    enabled = !busy,
                    variant = ButtonVariant.Ghost,
                    loading = pending == name,
                    contentColor = tint,
                    alignment = if (overflow) Alignment.Start else Alignment.CenterHorizontally,
                ) {
                    BsIcon(icon, size = 20.dp, tint = tint)
                    Text(label)
                }
            }
        }
            if (localSelected.isNotEmpty()) {
                Action("backup", BsIcons.CloudArrowUp, "Back up") {
                    val uris = localSelected.mapNotNull { it.url?.let(Uri::parse) }
                    if (uris.isNotEmpty()) {
                        UploadStore.start(uris)
                        toast.info("Backing up ${photoCountLabel(uris.size)}")
                        SelectionStore.clear()
                    }
                }
            }
            if (cloudSelected.isNotEmpty()) {
            if (mode == "bin") {
                Action("restore", BsIcons.ArrowCounterClockwise, "Restore") {
                    runBulk("restore", { "${photoCountLabel(it)} restored" }, "Failed to restore photos") { api.flagDeleted(it, false) }
                }
                Action("permanent-delete", BsIcons.Trash, "Delete forever", danger = true) { confirmPurge = true }
            } else {
                if (albumId != null) {
                    Action("move", BsIcons.ArrowBendUpRight, "Move") { albumPicker = "move" }
                    Action("copy", BsIcons.Copy, "Copy") { albumPicker = "copy" }
                    Action("remove", BsIcons.MinusCircle, "Remove") {
                        runBulk(
                            "remove", { "Removed ${photoCountLabel(it)} from album" }, "Failed to remove from album",
                            undo = { api.addToAlbum(albumId, it) },
                        ) { api.removeFromAlbum(albumId, it) }
                    }
                } else {
                    Action("album", BsIcons.Stack, "Album") { albumPicker = "copy" }
                }
                if (personId != null) {
                    Action("untag", BsIcons.Tag, "Untag") {
                        runBulk("untag", { "Untagged ${photoCountLabel(it)}" }, "Failed to untag photos") {
                            if (api.untagPhotos(personId, it).personDeleted) onPersonGone()
                        }
                    }
                }
                // No bulk endpoint: one PATCH per photo, in parallel (the web does the same)
                Action("mark-ai", BsIcons.FlowerTulip, "Mark AI") {
                    runBulk("mark-ai", { "${photoCountLabel(it)} marked as AI" }, "Failed to mark photos as AI") { ids ->
                        coroutineScope { ids.map { async { api.markAi(it, true) } }.awaitAll() }
                    }
                }
                Action("download", BsIcons.DownloadSimple, "Download") {
                    val selected = cloudSelected
                    pending = "download"
                    scope.launch {
                        try {
                            Downloads.save(context, selected)
                            toast.success("Downloading ${photoCountLabel(selected.size)}")
                            SelectionStore.clear()
                        } catch (_: Exception) {
                            toast.error("Failed to download")
                        } finally {
                            pending = null
                        }
                    }
                }
                if (mode == "archive") {
                    Action("unarchive", BsIcons.Archive, "Unarchive") {
                        runBulk("unarchive", { "${photoCountLabel(it)} unarchived" }, "Failed to unarchive photos") { api.flagArchived(it, false) }
                    }
                } else {
                    Action("archive", BsIcons.Archive, "Archive") {
                        runBulk(
                            "archive", { "${photoCountLabel(it)} archived" }, "Failed to archive photos",
                            undo = { api.flagArchived(it, false) },
                        ) { api.flagArchived(it, true) }
                    }
                }
                Action("delete", BsIcons.Trash, "Bin", danger = true) {
                    runBulk(
                        "delete", { "${photoCountLabel(it)} moved to Bin" }, "Failed to move photos to Bin",
                        undo = { api.flagDeleted(it, false) },
                    ) { api.flagDeleted(it, true) }
                }
            }
            }
    }

    // Docked where the bottom nav sits: count row, then a row of icon actions
    Column(
        modifier
            .fillMaxWidth()
            .background(BsColors.Background)
            .drawBehind { drawLine(BsColors.Border, Offset.Zero, Offset(size.width, 0f), 1.dp.toPx()) }
            .navigationBarsPadding(),
    ) {
        Row(
            Modifier.fillMaxWidth().height(48.dp).padding(start = 4.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(48.dp).clip(BsShapes.Full).bsClickable(enabled = !busy, onClick = SelectionStore::clear), contentAlignment = Alignment.Center) {
                BsIcon(BsIcons.X, size = 20.dp, tint = BsColors.Foreground, contentDescription = "Clear selection")
            }
            Text("$count selected", Modifier.weight(1f), style = BsText.Sm.copy(fontWeight = BsWeight.Medium))
            if (unselected.isNotEmpty()) {
                Text(
                    "Select all",
                    Modifier
                        .clip(BsShapes.Md)
                        .bsClickable(enabled = !busy, scale = 0.96f) { SelectionStore.selectMany(unselected) }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    style = BsText.Sm.copy(fontWeight = BsWeight.Medium),
                    color = Neutral.N300,
                )
            }
        }
        FlowRow(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            Actions(overflow = false)
            if (cloudSelected.isNotEmpty()) {
                BsButton(onClick = { more = true }, enabled = !busy, variant = ButtonVariant.Ghost) {
                    BsIcon(BsIcons.DotsThreeVertical, size = 20.dp)
                    Text("More")
                }
            }
        }
    }

    if (more) BsModal(title = "Photo actions", onClose = { more = false }) {
        Column(Modifier.fillMaxWidth()) { Actions(overflow = true) }
    }

    if (confirmPurge) {
        ConfirmModal(
            title = "Delete permanently",
            message = "Permanently delete ${photoCountLabel(count)}? This cannot be undone.",
            confirmLabel = "Delete permanently",
            onConfirm = {
                runBulk("permanent-delete", { "${photoCountLabel(it)} permanently deleted" }, "Failed to permanently delete photos") {
                    api.permanentDelete(it)
                }
            },
            onClose = { confirmPurge = false },
        )
    }
    albumPicker?.let { kind ->
        val moving = kind == "move"
        // Copy adds to the picked album; Move also takes the photos out of this one
        suspend fun into(targetId: String, label: String) {
            val ids = cloudIds
            if (ids.isEmpty()) return
            api.addToAlbum(targetId, ids)
            if (moving && albumId != null) api.removeFromAlbum(albumId, ids)
            PhotoEvents.invalidate("albums")
            toast.success("${if (moving) "Moved" else "Added"} ${photoCountLabel(ids.size)} to $label")
            SelectionStore.clear()
        }
        AlbumPickerModal(
            title = if (moving) "Move to album" else "Add to album",
            onClose = { albumPicker = null },
            exclude = albumId,
            onCreate = { title ->
                val album = api.createAlbum(title)
                into(album.id, album.title)
            },
        ) { album -> if (album != null) into(album.id, album.title) }
    }
}
