package com.bigshelf.app.ui.photos

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.bigshelf.app.BigShelfApp
import com.bigshelf.app.data.Photo
import com.bigshelf.app.ui.components.BsIconButton
import com.bigshelf.app.ui.theme.BsColors
import com.bigshelf.app.ui.theme.BsIcons
import com.bigshelf.app.ui.theme.BsText
import kotlinx.coroutines.delay

private const val SLIDE_MS = 4000L

@Composable
fun Slideshow(photos: List<Photo>, onClose: () -> Unit, onNearEnd: (() -> Unit)? = null) {
    val slides = remember(photos) { photos.filter { !it.isVideo && it.imageSrc != null } }
    val count = slides.size
    var index by remember { mutableIntStateOf(0) }
    var playing by remember { mutableStateOf(true) }
    val context = LocalContext.current
    fun step(by: Int) { if (count > 0) index = (index + by + count) % count }

    LaunchedEffect(playing, index, count) {
        if (!playing || count < 2) return@LaunchedEffect
        delay(SLIDE_MS)
        step(1)
    }
    LaunchedEffect(index, count) {
        if (count == 0) return@LaunchedEffect
        slides[(index + 1) % count].imageSrc?.let {
            SingletonImageLoader.get(context).enqueue(ImageRequest.Builder(context).data(BigShelfApp.api.mediaUrl(it)).build())
        }
        if (index >= count - 3) onNearEnd?.invoke()
    }

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val view = LocalView.current
        DisposableEffect(view) {
            view.keepScreenOn = true
            onDispose { view.keepScreenOn = false }
        }
        Box(Modifier.fillMaxSize().background(BsColors.Background)) {
            val current = slides.getOrNull(index.coerceAtMost(count - 1))
            if (current == null) {
                Text("No photos to show", Modifier.align(Alignment.Center), style = BsText.Sm, color = BsColors.Muted)
            } else {
                Crossfade(current, animationSpec = tween(400), label = "slide") { photo ->
                    AsyncImage(
                        BigShelfApp.api.mediaUrl(photo.imageSrc),
                        photo.filename,
                        Modifier.fillMaxSize(),
                        contentScale = ContentScale.Fit,
                    )
                }
            }
            BsIconButton(
                BsIcons.X, "Close slideshow", onClick = onClose,
                modifier = Modifier.align(Alignment.TopEnd).safeDrawingPadding().padding(8.dp),
                active = true,
            )
            if (count > 1) {
                Row(
                    Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BsIconButton(BsIcons.CaretLeft, "Previous", onClick = { step(-1) }, active = true)
                    BsIconButton(
                        if (playing) BsIcons.Pause else BsIcons.Play,
                        if (playing) "Pause" else "Play",
                        onClick = { playing = !playing },
                        active = true,
                    )
                    BsIconButton(BsIcons.CaretRight, "Next", onClick = { step(1) }, active = true)
                    Text("${index + 1} / $count", style = BsText.Xs, color = BsColors.Muted)
                }
            }
        }
    }
}
