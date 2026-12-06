package com.bigshelf.app.ui.screens.tools

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.bigshelf.app.BigShelfApp
import com.bigshelf.app.data.ComposerSet
import com.bigshelf.app.state.PhotoEvents
import com.bigshelf.app.state.ViewerList
import com.bigshelf.app.state.rememberQuery
import com.bigshelf.app.ui.components.BsButton
import com.bigshelf.app.ui.components.BsIcon
import com.bigshelf.app.ui.components.BsIconButton
import com.bigshelf.app.ui.components.BsModal
import com.bigshelf.app.ui.components.ButtonVariant
import com.bigshelf.app.ui.components.EmptyState
import com.bigshelf.app.ui.components.PageHeader
import com.bigshelf.app.ui.components.Spinner
import com.bigshelf.app.ui.components.toast
import com.bigshelf.app.ui.screens.people.PersonList
import com.bigshelf.app.ui.shell.LocalBottomBarInset
import com.bigshelf.app.ui.theme.BsColors
import com.bigshelf.app.ui.theme.BsIcons
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.coroutines.coroutineContext

private const val COMPOSER_PROMPT = """Use the body photo as the base image. Use the face crop to add the head and face, matching the body's pose, scale, lighting, and camera angle. Preserve the body's clothing, proportions, and background. If a supporting photo is included, use it as an additional visual reference."""

// Last position and person filter, kept outside composition so opening a photo and coming
// back resumes the same set. ponytail: in-memory only, an app restart starts over
private var lastOffset = 0
private var lastPerson: String? = null

@Composable
fun ComposerScreen(onBack: () -> Unit, onOpenPhoto: (String) -> Unit) {
    val api = BigShelfApp.api
    val settings = BigShelfApp.settings
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var offset by remember { mutableStateOf(lastOffset) }
    var onlyPerson by remember { mutableStateOf(lastPerson) }
    // A change of filter starts fresh sets
    val includeAi = settings.includeAi

    // Keep the visible set and one prefetched set.
    val cache = remember(includeAi, onlyPerson) { mutableStateMapOf<Int, ComposerSet>() }
    var failed by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf<String?>(null) }
    var picking by remember { mutableStateOf(false) }
    // Keep the last set on screen while the next one loads
    var shown by remember(includeAi, onlyPerson) { mutableStateOf<ComposerSet?>(null) }
    var revision by remember { mutableStateOf(0) }

    fun moveTo(next: Int) {
        offset = next
        lastOffset = next
    }

    val current = cache[offset]
    val loading = current == null && !failed
    LaunchedEffect(current) {
        if (current != null) shown = current
    }

    // One loader per filter, so Next can adopt the request already preparing that set.
    LaunchedEffect(includeAi, onlyPerson, revision) {
        snapshotFlow { offset }.collect {
            failed = false
            try {
                while (true) {
                    cache.keys.filter { it < offset || it >= offset + 2 }.forEach { cache.remove(it) }
                    val at = (offset until offset + 2).firstOrNull { it !in cache } ?: break
                    val next = api.composerSet(includeAi, onlyPerson)
                    coroutineContext.ensureActive()
                    cache[at] = next
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // A failed warm-up retries when the user reaches its position.
                failed = cache[offset] == null
            }
        }
    }

    fun refetchShifted() {
        cache.keys.filter { it >= offset }.forEach { cache.remove(it) }
        revision++
    }

    fun setPerson(id: String?) {
        onlyPerson = id
        lastPerson = id
        moveTo(0)
    }

    val set = current ?: shown
    val images = set?.images.orEmpty()
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri == null) {
            busy = null
        } else {
            scope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        val stream = checkNotNull(context.contentResolver.openOutputStream(uri))
                        ZipOutputStream(stream).use { zip ->
                            for (image in images) {
                                zip.putNextEntry(ZipEntry("composer-${image.part}.jpg"))
                                zip.write(Base64.decode(image.image.substringAfter(','), Base64.DEFAULT))
                                zip.closeEntry()
                            }
                        }
                    }
                    toast.success("Composer images saved")
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    toast.error("Couldn’t save the images")
                } finally {
                    busy = null
                }
            }
        }
    }

    fun skipPerson() {
        val personId = set?.personId ?: return
        if (busy != null) return
        busy = "skip"
        scope.launch {
            try {
                api.skipPerson(personId)
                PhotoEvents.invalidate("people")
                toast.success("${set.personName ?: "This person"} won't appear in Composer again")
                // Filtered to them: they have no sets left, so go back to everyone
                if (onlyPerson == personId) setPerson(null) else refetchShifted()
            } catch (_: Exception) {
                toast.error("Couldn't skip this person")
            } finally {
                busy = null
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        PageHeader(
            "Composer",
            count = "A body photo and a face to use as AI editing references",
            leading = { BsIconButton(BsIcons.ArrowLeft, "Back", onClick = onBack, tint = BsColors.Foreground) },
        ) {
            BsIconButton(BsIcons.Funnel, "Only this person", onClick = { picking = true }, active = onlyPerson != null)
            BsIconButton(BsIcons.Copy, "Copy prompt", onClick = {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("Prompt", COMPOSER_PROMPT))
                toast.success("Prompt copied")
            })
        }

        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                set == null && loading -> Spinner(Modifier.align(Alignment.Center), size = 20.dp, tint = BsColors.Muted)
                failed -> Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Unable to load composer sets")
                    BsButton(onClick = { revision++ }) { Text("Retry") }
                }
                images.isEmpty() -> EmptyState("No pair found this round", Modifier.padding(horizontal = 24.dp), "Try Next for a different set.")
                else -> LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    items(images, key = { it.part }) { image ->
                        val label = when (image.part) {
                            "body" -> "Body photo"
                            "face" -> if (image.confirmed) "Face crop" else "Face crop · Suggested match"
                            else -> "Supporting photo"
                        }
                        val bytes = remember(image.image) {
                            Base64.decode(image.image.substringAfter(','), Base64.DEFAULT)
                        }
                        Column(Modifier.clickable {
                            ViewerList.photos = emptyList()
                            onOpenPhoto(image.photoId)
                        }) {
                            AsyncImage(
                                model = bytes,
                                contentDescription = null,
                                modifier = Modifier.fillMaxWidth().aspectRatio(0.75f),
                                contentScale = ContentScale.Fit,
                            )
                            Text(label, Modifier.padding(4.dp))
                        }
                    }
                }
            }
        }

        if (set != null && !failed) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp).padding(bottom = LocalBottomBarInset.current),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (set?.personId != null) {
                    BsButton(
                        onClick = ::skipPerson,
                        modifier = Modifier.fillMaxWidth(),
                        variant = ButtonVariant.DangerGhost,
                        enabled = busy == null && !loading,
                        loading = busy == "skip",
                    ) {
                        BsIcon(BsIcons.UserMinus, size = 16.dp)
                        Text("Skip ${set.personName ?: "person"}")
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BsButton(
                        onClick = {
                            busy = "download"
                            save.launch("bigshelf-composer.zip")
                        },
                        modifier = Modifier.weight(1f),
                        enabled = images.isNotEmpty() && busy == null && !loading,
                        loading = busy == "download",
                    ) {
                        BsIcon(BsIcons.DownloadSimple, size = 16.dp)
                        Text("Download")
                    }
                    BsButton(
                        onClick = { moveTo(offset + 1) },
                        modifier = Modifier.weight(1f),
                        variant = ButtonVariant.Secondary,
                        enabled = busy == null && !loading && !failed,
                        loading = loading,
                    ) {
                        BsIcon(BsIcons.ArrowRight, size = 16.dp)
                        Text("Next")
                    }
                }
            }
        }
    }

    if (picking) {
        // Skipped people never appear here, so they're left out
        val people = rememberQuery("people-all", invalidatedBy = setOf("people")) { api.people().items }
        BsModal(
            title = "Only this person",
            onClose = { picking = false },
            footer = {
                BsButton(onClick = { setPerson(null); picking = false }, variant = ButtonVariant.Secondary, enabled = onlyPerson != null) {
                    Text("All people")
                }
            },
        ) {
            PersonList(
                people = people.data.orEmpty().filter { !it.isSkipped && it.photoCount > 0 },
                selectedId = onlyPerson,
                empty = if (people.isLoading) null else "No people found",
                onPick = {
                    setPerson(it.id)
                    picking = false
                },
            )
        }
    }
}
