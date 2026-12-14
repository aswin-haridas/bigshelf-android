package com.bigshelf.app.ui.photos

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import com.bigshelf.app.ui.theme.BsText
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.bigshelf.app.BigShelfApp
import com.bigshelf.app.data.Photo
import com.bigshelf.app.ui.components.BsIcon
import com.bigshelf.app.ui.components.Skeleton
import com.bigshelf.app.ui.components.Spinner
import com.bigshelf.app.ui.theme.BsColors
import com.bigshelf.app.ui.theme.BsIcons
import com.bigshelf.app.ui.theme.BsShapes
import com.bigshelf.app.ui.theme.BsMotion

/**
 * Port of modules/common/components/image-card.tsx: sharp-cornered 3:4 tile with the
 * selection circle (top-left), AI tulip (top-right), video play badge (bottom-left),
 * processing ring + spinner (info) and a primary/30 wash when selected.
 *
 * Touch adaptation: the web reveals the circle on hover; here it shows while a selection
 * is active, and a long press starts one (the web's checkmark click).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ImageCard(
    photo: Photo,
    selected: Boolean,
    selectionActive: Boolean,
    onClick: () -> Unit,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    imageModifier: Modifier = Modifier,
    // null: the caller sizes the tile (the tall tiles of the explore mosaic)
    aspectRatio: Float? = 3f / 4f,
) {
    val processing = photo.isProcessing
    val name = photo.title ?: photo.filename
    val description = listOfNotNull(
        name,
        when {
            photo.isVideo -> "video"
            (photo.stackSize ?: 1) > 1 -> "stack of ${photo.stackSize}"
            photo.isAiImage -> "AI image"
            else -> null
        },
        if (photo.isLocal) "not backed up" else null,
    ).joinToString(", ")
    Box(
        modifier
            .then(if (aspectRatio != null) Modifier.fillMaxWidth().aspectRatio(aspectRatio) else Modifier)
            .background(BsColors.Surface.copy(alpha = 0.3f))
            .then(if (processing) Modifier.border(2.dp, BsColors.Info) else Modifier)
            .combinedClickable(
                role = Role.Button,
                onClickLabel = if (photo.isVideo) "Open video" else "Open photo",
                onClick = onClick,
                onLongClickLabel = if (selected) "Deselect" else "Select",
                onLongClick = onToggle,
            )
            .semantics { contentDescription = description },
    ) {
        val src = photo.thumbnailUrl ?: photo.imageSrc
        if (src != null) {
            // Skeleton pulses until the thumbnail lands (or fails)
            var loaded by remember(src) { mutableStateOf(false) }
            if (!loaded) Skeleton(Modifier.fillMaxSize())
            // Grid tiles use the 720x960 (3:4) thumbnail, like the web
            AsyncImage(
                model = BigShelfApp.api.mediaUrl(src),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = imageModifier.fillMaxSize(),
                onSuccess = { loaded = true },
                onError = { loaded = true },
            )
        }
        if (photo.isAiImage) {
            BsIcon(BsIcons.FlowerTulip, Modifier.align(Alignment.TopEnd).padding(8.dp), size = 16.dp, tint = BsColors.Foreground)
        }
        if (photo.isVideo) {
            BsIcon(
                BsIcons.Play,
                Modifier.align(Alignment.BottomStart).padding(8.dp),
                size = 20.dp,
                tint = Color.White.copy(alpha = 0.9f),
            )
        }
        val stack = photo.stackSize ?: 1
        if (stack > 1 && !processing) {
            Row(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(8.dp)
                    .clip(BsShapes.Full)
                    .background(BsColors.Background.copy(alpha = 0.6f))
                    .padding(start = 6.dp, end = 8.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                BsIcon(BsIcons.Stack, size = 12.dp, tint = BsColors.Foreground)
                Text("$stack", style = BsText.Xs2, color = BsColors.Foreground)
            }
        }
        // Selection tint: primary (purple) wash instead of an outline, under the checkmark
        if (selected) Box(Modifier.fillMaxSize().background(BsColors.Primary.copy(alpha = 0.3f)))

        AnimatedVisibility(
            visible = selected || selectionActive,
            modifier = Modifier.align(Alignment.TopStart).padding(6.dp),
            enter = fadeIn(BsMotion.fast()) + scaleIn(BsMotion.fast(), initialScale = 0.9f),
            exit = fadeOut(BsMotion.fast()) + scaleOut(BsMotion.fast(), targetScale = 0.9f),
        ) {
            Box(
                Modifier
                    .size(24.dp)
                    .clip(BsShapes.Full)
                    .background(if (selected) BsColors.Primary else Color.Black.copy(alpha = 0.4f))
                    .border(1.dp, BsColors.Muted.copy(alpha = 0.7f), BsShapes.Full)
                    .toggleable(value = selected, role = Role.Checkbox, onValueChange = { onToggle() })
                    .semantics { contentDescription = "Select $name" },
                contentAlignment = Alignment.Center,
            ) {
                if (selected) BsIcon(BsIcons.Check, size = 14.dp, tint = BsColors.Foreground)
            }
        }

        if (photo.isLocal) {
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(6.dp)
                    .clip(BsShapes.Full)
                    .background(BsColors.Background.copy(alpha = 0.6f))
                    .padding(5.dp),
            ) {
                BsIcon(BsIcons.CloudSlash, size = 14.dp, tint = BsColors.Foreground)
            }
        }
        if (processing) {
            Spinner(Modifier.align(Alignment.BottomEnd).padding(6.dp), size = 16.dp, tint = BsColors.Info)
        }
    }
}
