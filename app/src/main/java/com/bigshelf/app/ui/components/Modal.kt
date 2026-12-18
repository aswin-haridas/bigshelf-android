package com.bigshelf.app.ui.components

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bigshelf.app.ui.theme.BsColors
import com.bigshelf.app.ui.theme.BsIcons
import com.bigshelf.app.ui.theme.BsShapes
import com.bigshelf.app.ui.theme.BsText
import com.bigshelf.app.ui.theme.BsWeight
import kotlinx.coroutines.launch

/**
 * Port of components/CustomModal.tsx as a bottom sheet: slides up from the bottom over a
 * `bg-black/50` scrim, drag down or tap outside to close. Title with an X button, scrolling
 * body, optional bordered footer that stays pinned under it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BsModal(
    title: String,
    onClose: () -> Unit,
    footer: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    // The X slides the sheet down before it leaves, like a drag or a tap outside
    val close: () -> Unit = { scope.launch { state.hide(); onClose() } }
    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = state,
        containerColor = BsColors.Background,
        contentColor = BsColors.Foreground,
        scrimColor = Color.Black.copy(alpha = 0.5f),
        shape = BsShapes.Xl.copy(bottomStart = CornerSize(0.dp), bottomEnd = CornerSize(0.dp)),
        dragHandle = { BottomSheetDefaults.DragHandle(color = BsColors.BorderFocus) },
    ) {
        Column(Modifier.fillMaxWidth().imePadding()) {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                // Titles carry names ("Share \"…\"", "Edit: …"): never push the X off the sheet
                Text(
                    title,
                    Modifier.weight(1f).padding(end = 8.dp).semantics { heading() },
                    style = BsText.Base.copy(fontWeight = BsWeight.Semibold),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                BsIconButton(BsIcons.X, "Close dialog", onClick = close, tint = BsColors.Muted)
            }
            // Tall content scrolls between a fixed header and footer, so the buttons stay reachable
            Box(
                Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            ) { content() }
            if (footer != null) {
                Layout(
                    content = footer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .drawBehind { drawLine(BsColors.Border, Offset.Zero, Offset(size.width, 0f), 1.dp.toPx()) }
                        .padding(16.dp),
                ) { buttons, constraints ->
                    val gap = 8.dp.roundToPx()
                    val width = ((constraints.maxWidth - gap * (buttons.size - 1)) / buttons.size.coerceAtLeast(1)).coerceAtLeast(0)
                    val placed = buttons.map { it.measure(constraints.copy(minWidth = width, maxWidth = width, minHeight = 0)) }
                    val height = placed.maxOfOrNull { it.height } ?: 0
                    layout(constraints.maxWidth, height) {
                        placed.forEachIndexed { i, button -> button.placeRelative(i * (width + gap), (height - button.height) / 2) }
                    }
                }
            }
        }
    }
}

/** Confirm step for irreversible actions (the web uses `window.confirm`). */
@Composable
fun ConfirmModal(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onClose: () -> Unit,
    // Red confirm button for actions that delete or can't be undone; false for safe ones
    destructive: Boolean = true,
) {
    BsModal(
        title = title,
        onClose = onClose,
        footer = {
            BsButton(onClick = onClose, variant = ButtonVariant.Ghost) { Text("Cancel") }
            BsButton(
                onClick = { onClose(); onConfirm() },
                variant = if (destructive) ButtonVariant.Danger else ButtonVariant.Primary,
            ) {
                Text(confirmLabel)
            }
        },
    ) {
        Text(message, color = BsColors.Muted)
    }
}

