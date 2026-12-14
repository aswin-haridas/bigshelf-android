package com.bigshelf.app.ui.screens.people

import android.content.Context
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.ui.platform.LocalContext
import com.bigshelf.app.state.AuthStore
import com.bigshelf.app.ui.components.LoadError

import com.bigshelf.app.ui.shell.LocalBottomBarInset
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.bigshelf.app.BigShelfApp
import com.bigshelf.app.data.FaceItem
import com.bigshelf.app.data.PersonList
import com.bigshelf.app.data.PhotoPage
import com.bigshelf.app.state.PhotoEvents
import com.bigshelf.app.state.QueryState
import com.bigshelf.app.state.rememberQuery
import com.bigshelf.app.ui.components.BsButton
import com.bigshelf.app.ui.components.BsIconButton
import com.bigshelf.app.ui.components.BsInput
import com.bigshelf.app.ui.components.BsModal
import com.bigshelf.app.ui.components.PageHeader
import com.bigshelf.app.ui.components.BsSearchBar
import com.bigshelf.app.ui.components.BsTabs
import com.bigshelf.app.ui.components.ButtonVariant
import com.bigshelf.app.ui.components.EmptyState
import com.bigshelf.app.ui.photos.GalleryPlaceholder
import com.bigshelf.app.ui.components.TabItem
import com.bigshelf.app.ui.components.toast
import com.bigshelf.app.ui.photos.Avatar
import com.bigshelf.app.ui.photos.AvatarTile
import com.bigshelf.app.ui.photos.ImagesGrid
import com.bigshelf.app.ui.photos.Slideshow
import com.bigshelf.app.ui.photos.personImageSrc
import com.bigshelf.app.ui.theme.BsColors
import com.bigshelf.app.ui.theme.BsIcons
import com.bigshelf.app.ui.theme.BsText
import kotlinx.coroutines.launch

enum class PeopleTab { People, Untagged }

// Shared by every People-section page so the tab bar stays identical (web PEOPLE_TABS)
private val PEOPLE_TABS = listOf(
    TabItem(PeopleTab.People, "Profiles"),
    TabItem(PeopleTab.Untagged, "Untagged"),
)

/** Round avatar grid, three across with 16dp gutters. */
@Composable
private fun FaceGrid(content: androidx.compose.foundation.lazy.grid.LazyGridScope.() -> Unit) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp + LocalBottomBarInset.current),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        content = content,
    )
}

/** "People" title over the shared tab bar, with 16dp gutters. */
@Composable
private fun PeopleHeader(active: PeopleTab, onTab: (PeopleTab) -> Unit, below: @Composable () -> Unit = {}) {
    PageHeader("Profiles")
    Column(
        Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        BsTabs(PEOPLE_TABS, active, onTab)
        below()
    }
}

@Composable
fun PeopleScreen(
    query: QueryState<PersonList>,
    faces: QueryState<List<FaceItem>>,
    onPerson: (String) -> Unit,
    onFace: (String) -> Unit,
    onTab: (PeopleTab) -> Unit,
) {
    var search by rememberSaveable { mutableStateOf("") }
    val term = search.trim()
    val descriptions = profileDescriptions()
    val account = profileAccount()
    val people = query.data?.items.orEmpty().filter {
        it.photoCount > 0 && it.name.contains(term, ignoreCase = true)
    }
    val unnamed = if ("Unnamed".contains(term, ignoreCase = true)) {
        faces.data.orEmpty().filter { !it.isIgnored && it.faceName.isNullOrBlank() }.distinctBy { it.groupKey }
    } else emptyList()

    Column(Modifier.fillMaxSize()) {
        PeopleHeader(PeopleTab.People, onTab) {
            BsSearchBar(search, { search = it }, Modifier.fillMaxWidth(), placeholder = "Search profiles")
        }
        when {
            people.isEmpty() && unnamed.isEmpty() && (query.isLoading || faces.isLoading) -> GalleryPlaceholder()
            people.isEmpty() && unnamed.isEmpty() && !query.isError && !faces.isError ->
                EmptyState(if (term.isNotEmpty()) "No profiles matching \"$term\"" else "No profiles yet")
            else -> FaceGrid {
                items(people, key = { "person-${it.id}" }) { person ->
                    AvatarTile(
                        personImageSrc(person), person.name, descriptions.getString("$account/${person.id}", null),
                        onClick = { onPerson(person.id) },
                    )
                }
                items(unnamed, key = { "face-${it.groupKey}" }) { face ->
                    AvatarTile(faceImageSrc(face), "Unnamed", null, onClick = { onFace(face.id) })
                }
                if (query.isError || faces.isError) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        LoadError(
                            onRetry = {
                                if (query.isError) query.refetch()
                                if (faces.isError) faces.refetch()
                            },
                            what = "profiles",
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun profileDescriptions() =
    LocalContext.current.getSharedPreferences("profile-descriptions", Context.MODE_PRIVATE)

private fun profileAccount() = "${BigShelfApp.api.baseUrl}/${AuthStore.user?.id.orEmpty()}"

@Composable
fun UntaggedScreen(query: QueryState<PhotoPage>, onOpenPhoto: (String) -> Unit, onTab: (PeopleTab) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        PeopleHeader(PeopleTab.Untagged, onTab)
        if (query.isLoading) GalleryPlaceholder()
        else ImagesGrid(
            photos = query.data?.items.orEmpty(),
            onOpen = { onOpenPhoto(it.id) },
            groupByDate = false,
        )
    }
}

/**
 * Profile description and actions above photos in the server's similarity order.
 */
@Composable
fun PersonScreen(personId: String, onBack: () -> Unit, onOpenPhoto: (String) -> Unit, onMerged: (String) -> Unit) {
    val api = BigShelfApp.api
    val scope = rememberCoroutineScope()
    val query = rememberQuery("person", personId, invalidatedBy = setOf("people")) { api.personPhotos(personId) }
    val data = query.data
    var editing by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    var merging by remember { mutableStateOf(false) }
    var slideshow by remember { mutableStateOf(false) }
    val descriptions = profileDescriptions()
    val descriptionKey = "${profileAccount()}/$personId"
    var description by remember(descriptionKey) { mutableStateOf(descriptions.getString(descriptionKey, "").orEmpty()) }
    var draft by rememberSaveable(descriptionKey) { mutableStateOf<String?>(null) }

    fun save() {
        val clean = name.trim()
        if (clean.isEmpty() || clean == data?.person?.name) {
            editing = false
            return
        }
        saving = true
        scope.launch {
            try {
                val renamed = api.renamePerson(personId, clean)
                PhotoEvents.invalidate("people", "faces", "photos", "photo")
                editing = false
                if (renamed.id != personId) {
                    toast.success("Merged into ${renamed.name}")
                    onMerged(renamed.id)
                } else toast.success("Profile renamed")
            } catch (_: Exception) {
                toast.error("Failed to rename person")
            } finally {
                saving = false
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        PageHeader(
            data?.person?.name ?: "…",
            leading = { BsIconButton(BsIcons.ArrowLeft, "Back", onClick = onBack, tint = BsColors.Foreground) },
        ) {
            if (!data?.items.isNullOrEmpty()) BsIconButton(BsIcons.Play, "Slideshow", onClick = { slideshow = true })
        }
        if (slideshow && data != null) Slideshow(data.items, onClose = { slideshow = false })
        when {
            query.isLoading -> GalleryPlaceholder()
            data == null -> EmptyState("No photos")
            else -> ImagesGrid(
                photos = data.items,
                onOpen = { onOpenPhoto(it.id) },
                groupByDate = false,
                header = {
                    // This endpoint's person has no cover, so fall back to their face in the first photo
                    val avatar = personImageSrc(data.person)
                        ?: data.items.firstNotNullOfOrNull { p ->
                            p.photoPerson?.let { it.thumbnailUrl ?: it.faceId?.let { id -> "/api/v1/faces/$id/thumbnail" } }
                        }
                        ?: data.items.firstOrNull()?.thumbnailUrl
                    ProfileHeader(avatar, data.person.name, description.takeIf { it.isNotBlank() }, onEdit = { draft = description }) {
                        BsButton(
                            onClick = {
                                name = data.person.name
                                editing = true
                            },
                            modifier = Modifier.weight(1f),
                            variant = ButtonVariant.Secondary,
                        ) { Text("Rename") }
                        BsButton(onClick = { merging = true }, modifier = Modifier.weight(1f), variant = ButtonVariant.Secondary) {
                            Text("Merge")
                        }
                    }
                },
            )
        }
    }

    draft?.let { text ->
        BsModal(
            title = "Profile description",
            onClose = { draft = null },
            footer = {
                BsButton(onClick = {
                    description = text.trim()
                    descriptions.edit().putString(descriptionKey, description).apply()
                    draft = null
                }) { Text("Save") }
            },
        ) {
            BsInput(
                value = text,
                onValueChange = { draft = it.take(120) },
                placeholder = "For example, a friend from school",
                accessibilityLabel = "Profile description",
                autoFocus = true,
            )
        }
    }

    if (merging && data != null) {
        MergePersonModal(data.person, onClose = { merging = false }, onMerged = onBack)
    }

    if (editing) {
        BsModal(
            title = "Rename person",
            onClose = { editing = false },
            footer = {
                BsButton(onClick = { editing = false }, variant = ButtonVariant.Ghost) { Text("Cancel") }
                BsButton(onClick = ::save, enabled = !saving && name.isNotBlank(), loading = saving) { Text("Save") }
            },
        ) {
            BsInput(
                value = name,
                onValueChange = { name = it },
                autoFocus = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { save() }),
            )
        }
    }
}

/**
 * Photos of one detected face group (web face-photos-view.tsx), with Tag, Merge (into
 * another group) and Forget.
 */
@Composable
fun FacePhotosScreen(faceId: String, onBack: () -> Unit, onOpenPhoto: (String) -> Unit) {
    val api = BigShelfApp.api
    val scope = rememberCoroutineScope()
    val query = rememberQuery("face", faceId, invalidatedBy = setOf("faces")) { api.facePhotos(faceId) }
    val data = query.data
    var modal by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf<String?>(null) }

    fun forget() {
        busy = "forget"
        scope.launch {
            try {
                api.ignoreFace(faceId)
                PhotoEvents.invalidate("faces", "people", "photos")
                toast.success("Face forgotten")
                onBack()
            } catch (_: Exception) {
                toast.error("Failed to forget face")
            } finally {
                busy = null
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        PageHeader(
            "Unnamed",
            leading = { BsIconButton(BsIcons.ArrowLeft, "Back", onClick = onBack, tint = BsColors.Foreground) },
        ) {
            BsIconButton(BsIcons.Trash, "Forget face", onClick = ::forget, loading = busy == "forget", enabled = data != null, tint = BsColors.Danger)
        }
        when {
            query.isLoading -> GalleryPlaceholder()
            data == null -> EmptyState("No photos found")
            else -> ImagesGrid(
                photos = data.items,
                onOpen = { onOpenPhoto(it.id) },
                groupByDate = false,
                header = {
                    ProfileHeader(faceImageSrc(data.face), "Unnamed") {
                        BsButton(onClick = { modal = "tag" }, modifier = Modifier.weight(1f)) { Text("Tag") }
                        BsButton(onClick = { modal = "merge" }, modifier = Modifier.weight(1f), variant = ButtonVariant.Secondary) { Text("Merge") }
                    }
                },
            )
        }
    }

    data?.face?.let { face ->
        when (modal) {
            "tag" -> TagFaceModal(face, onClose = { modal = null }, onDone = onBack, onOpenPhoto = onOpenPhoto)
            "merge" -> MergeFaceGroupModal(face, onClose = { modal = null }, onMerged = onBack)
        }
    }
}

@Composable
private fun ProfileHeader(
    imageSrc: String?,
    name: String,
    description: String? = null,
    onEdit: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Avatar(imageSrc, name, Modifier.size(72.dp))
            if (onEdit != null) {
                Column(Modifier.weight(1f)) {
                    if (description != null) Text(description, style = BsText.Sm, color = BsColors.Foreground)
                    BsButton(onClick = onEdit, variant = ButtonVariant.Ghost, textStyle = BsText.Xs) {
                        Text(if (description == null) "Add description" else "Edit description")
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), content = actions)
    }
}
