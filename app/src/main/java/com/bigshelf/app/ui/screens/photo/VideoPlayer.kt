package com.bigshelf.app.ui.screens.photo

import android.media.MediaPlayer
import android.net.Uri
import android.widget.VideoView
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.bigshelf.app.ui.components.BsIcon
import com.bigshelf.app.ui.components.Pulse
import com.bigshelf.app.ui.components.bsClickable
import com.bigshelf.app.ui.theme.BsColors
import com.bigshelf.app.ui.theme.BsIcons
import com.bigshelf.app.ui.theme.BsShapes
import com.bigshelf.app.ui.theme.BsText
import kotlinx.coroutines.delay

private const val POSITION_POLL_MS = 250L

class VideoState {
    var playing by mutableStateOf(true)
    var position by mutableIntStateOf(0)
    var duration by mutableIntStateOf(0)
    var muted by mutableStateOf(false)
    var buffering by mutableStateOf(true)
    internal var view: VideoView? = null
    internal var player: MediaPlayer? = null

    fun toggle() {
        playing = !playing
    }

    fun seek(ms: Int) {
        position = ms.coerceIn(0, duration)
        val player = player
        if (player != null) runCatching { player.seekTo(position.toLong(), MediaPlayer.SEEK_CLOSEST) } else view?.seekTo(position)
    }

    fun toggleMute() {
        muted = !muted
        applyVolume()
    }

    internal fun applyVolume() {
        val volume = if (muted) 0f else 1f
        runCatching { player?.setVolume(volume, volume) }
    }

    internal fun sync(active: Boolean) {
        val view = view ?: return
        if (playing && active && player != null) view.start() else if (view.isPlaying) view.pause()
    }
}

fun formatVideoTime(ms: Int): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

@Composable
fun VideoSurface(url: String, state: VideoState, isCurrent: Boolean, onTap: () -> Unit) {
    val active by rememberUpdatedState(isCurrent)
    Box(
        Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures(onTap = { onTap() }) },
        contentAlignment = Alignment.Center,
    ) {
        AndroidView(
            factory = { context ->
                VideoView(context).apply {
                    state.view = this
                    setOnPreparedListener { player ->
                        state.player = player
                        state.duration = player.duration
                        state.buffering = false
                        state.applyVolume()
                        player.setOnInfoListener { _, what, _ ->
                            when (what) {
                                MediaPlayer.MEDIA_INFO_BUFFERING_START -> state.buffering = true
                                MediaPlayer.MEDIA_INFO_BUFFERING_END, MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START -> state.buffering = false
                            }
                            false
                        }
                        state.sync(active)
                    }
                    setOnCompletionListener {
                        state.playing = false
                        state.position = state.duration
                    }
                    setVideoURI(Uri.parse(url))
                }
            },
            modifier = Modifier.fillMaxSize(),
            onRelease = { view ->
                view.stopPlayback()
                state.view = null
                state.player = null
            },
        )
        if (state.playing && state.buffering) Pulse(tint = BsColors.Foreground)
        if (!state.playing) {
            Box(
                Modifier
                    .size(64.dp)
                    .clip(BsShapes.Full)
                    .background(BsColors.Background.copy(alpha = 0.6f))
                    .bsClickable(onClick = state::toggle),
                contentAlignment = Alignment.Center,
            ) {
                BsIcon(BsIcons.PlayFill, size = 32.dp, tint = BsColors.Foreground, contentDescription = "Play")
            }
        }
    }
    LaunchedEffect(isCurrent, state.playing) {
        state.sync(isCurrent)
        while (isCurrent && state.playing) {
            state.view?.let { if (it.isPlaying) state.position = it.currentPosition }
            delay(POSITION_POLL_MS)
        }
    }
}

@Composable
fun VideoControls(state: VideoState, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        ControlButton(
            if (state.playing) BsIcons.PauseFill else BsIcons.PlayFill,
            if (state.playing) "Pause" else "Play",
            state::toggle,
        )
        Text(
            "${formatVideoTime(state.position)} / ${formatVideoTime(state.duration)}",
            style = BsText.Xs,
            color = BsColors.MutedSoft,
        )
        Scrubber(state, Modifier.weight(1f))
        ControlButton(
            if (state.muted) BsIcons.SpeakerSlash else BsIcons.SpeakerHigh,
            if (state.muted) "Unmute" else "Mute",
            state::toggleMute,
        )
    }
}

@Composable
private fun ControlButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(48.dp).clip(BsShapes.Full).bsClickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        BsIcon(icon, size = 20.dp, tint = BsColors.Foreground, contentDescription = label)
    }
}

@Composable
private fun Scrubber(state: VideoState, modifier: Modifier) {
    val duration = state.duration
    val fraction = if (duration > 0) state.position.toFloat() / duration else 0f
    Box(
        modifier
            .height(48.dp)
            .semantics {
                contentDescription = "Seek"
                stateDescription = "${formatVideoTime(state.position)} of ${formatVideoTime(duration)}"
                progressBarRangeInfo = ProgressBarRangeInfo(state.position.toFloat(), 0f..duration.coerceAtLeast(1).toFloat())
                setProgress { target ->
                    state.seek(target.toInt())
                    true
                }
            }
            .pointerInput(duration) {
                detectTapGestures { offset -> state.seek((offset.x / size.width * duration).toInt()) }
            }
            .pointerInput(duration) {
                detectHorizontalDragGestures { change, _ ->
                    state.seek((change.position.x / size.width * duration).toInt())
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(Modifier.fillMaxWidth().height(4.dp).clip(BsShapes.Full).background(BsColors.SurfaceActive)) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(fraction.coerceIn(0f, 1f)).background(BsColors.Primary))
        }
    }
}
