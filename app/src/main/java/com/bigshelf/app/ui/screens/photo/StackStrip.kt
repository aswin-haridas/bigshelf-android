package com.bigshelf.app.ui.screens.photo

import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.bigshelf.app.BigShelfApp
import com.bigshelf.app.data.Photo
import com.bigshelf.app.ui.components.bsClickable
import com.bigshelf.app.ui.theme.BsColors
import com.bigshelf.app.ui.theme.BsShapes

fun Photo.isStacked() = !isVideo && (stackOf != null || (stackSize ?: 1) > 1)

@Composable
fun StackStrip(photo: Photo, onPick: (Photo) -> Unit) {
    if (!photo.isStacked()) return
    val api = BigShelfApp.api
    val cover = photo.stackOf ?: photo.id
    val shots by produceState(emptyList<Photo>(), cover) {
        value = runCatching { api.stack(cover).items }.getOrDefault(emptyList())
    }
    if (shots.size < 2) return
    Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
        Row(
            Modifier
                .clip(BsShapes.Md)
                .background(BsColors.Background.copy(alpha = 0.6f))
                .horizontalScroll(rememberScrollState())
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            shots.forEachIndexed { i, shot ->
                val current = shot.id == photo.id
                val label = "Shot ${i + 1} of ${shots.size}" + if (shot.quality?.best == true) ", best" else ""
                AsyncImage(
                    api.mediaUrl(shot.thumbnailUrl),
                    null,
                    Modifier
                        .size(width = 42.dp, height = 56.dp)
                        .clip(BsShapes.Sm)
                        .border(2.dp, if (current) BsColors.Foreground else Color.Transparent, BsShapes.Sm)
                        .alpha(if (current) 1f else 0.6f)
                        .bsClickable { if (!current) onPick(shot) }
                        .semantics {
                            contentDescription = label
                            selected = current
                        },
                    contentScale = ContentScale.Crop,
                )
            }
        }
    }
}
