package com.bigshelf.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.bigshelf.app.ui.theme.BsColors
import com.bigshelf.app.ui.theme.BsIcons
import com.bigshelf.app.ui.theme.BsMotion
import com.bigshelf.app.ui.theme.BsShapes
import com.bigshelf.app.ui.theme.BsText
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

object toast {
    internal enum class Kind { Success, Error, Info }
    internal data class Item(val id: Long, val kind: Kind, val text: String, val action: Pair<String, () -> Unit>? = null)

    internal val items = mutableStateListOf<Item>()
    private var nextId = 0L

    private fun show(kind: Kind, text: String, action: Pair<String, () -> Unit>? = null) {
        if (items.any { it.kind == kind && it.text == text && action == null }) return
        items += Item(nextId++, kind, text, action)
        while (items.size > 3) items.removeAt(0)
    }

    fun success(text: String) = show(Kind.Success, text)

    fun success(text: String, actionLabel: String, onAction: () -> Unit) = show(Kind.Success, text, actionLabel to onAction)
    fun error(text: String) = show(Kind.Error, text)
    fun info(text: String) = show(Kind.Info, text)

    internal fun dismiss(id: Long) {
        items.removeAll { it.id == id }
    }
}

private val SWIPE_DISMISS_PX = 240f

@Composable
fun Toaster(modifier: Modifier = Modifier, atBottom: Boolean = false) {
    Column(
        modifier
            .fillMaxWidth()
            .then(if (atBottom) Modifier else Modifier.statusBarsPadding())
            .padding(horizontal = 12.dp, vertical = if (atBottom) 12.dp else 16.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        toast.items.forEach { item ->
            key(item.id) { ToastCard(item, atBottom) }
        }
    }
}

@Composable
private fun ToastCard(item: toast.Item, fromBottom: Boolean) {
    val accessibility = LocalAccessibilityManager.current
    LaunchedEffect(accessibility) {
        val timeout = if (item.action != null) 6000L else 4000L
        delay(accessibility?.calculateRecommendedTimeoutMillis(
            timeout, containsIcons = true, containsText = true, containsControls = item.action != null,
        ) ?: timeout)
        toast.dismiss(item.id)
    }
    val drag = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val visible = remember { MutableTransitionState(false).apply { targetState = true } }
    AnimatedVisibility(
        visible,
        enter = fadeIn(BsMotion.spec()) + slideInVertically(BsMotion.spec()) { if (fromBottom) it else -it },
        exit = fadeOut(BsMotion.fast()),
    ) {
        Row(
            Modifier
                .widthIn(max = 400.dp)
                .fillMaxWidth()
                .graphicsLayer {
                    translationX = drag.value
                    alpha = 1f - (abs(drag.value) / (SWIPE_DISMISS_PX * 2)).coerceIn(0f, 0.6f)
                }
                .pointerInput(item.id) {
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            if (abs(drag.value) > SWIPE_DISMISS_PX) toast.dismiss(item.id)
                            else scope.launch { drag.animateTo(0f, BsMotion.spec()) }
                        },
                        onDragCancel = { scope.launch { drag.animateTo(0f, BsMotion.spec()) } },
                    ) { change, amount ->
                        change.consume()
                        scope.launch { drag.snapTo(drag.value + amount) }
                    }
                }
                .shadow(8.dp, BsShapes.Md, ambientColor = Color.Black, spotColor = Color.Black)
                .clip(BsShapes.Md)
                .background(BsColors.SurfaceHover)
                .border(1.dp, BsColors.Border, BsShapes.Md)
                .clickable(
                    remember { MutableInteractionSource() },
                    indication = null,
                    role = Role.Button,
                    onClickLabel = "Dismiss",
                ) { toast.dismiss(item.id) }
                .heightIn(min = 52.dp)
                .padding(start = 16.dp, end = if (item.action != null) 4.dp else 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val (icon, tint) = when (item.kind) {
                toast.Kind.Success -> BsIcons.CheckCircleFill to BsColors.Foreground
                toast.Kind.Error -> BsIcons.WarningCircleFill to BsColors.Danger
                toast.Kind.Info -> BsIcons.InfoFill to BsColors.Foreground
            }
            BsIcon(icon, size = 18.dp, tint = tint)
            Text(
                item.text,
                Modifier.weight(1f).padding(vertical = 14.dp),
                style = BsText.Sm,
                color = BsColors.Foreground,
            )
            item.action?.let { (label, onAction) ->
                BsButton(
                    onClick = {
                        toast.dismiss(item.id)
                        onAction()
                    },
                    variant = ButtonVariant.Ghost,
                ) { Text(label) }
            }
        }
    }
}
