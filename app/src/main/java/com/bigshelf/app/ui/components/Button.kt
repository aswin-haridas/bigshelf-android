package com.bigshelf.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bigshelf.app.ui.theme.BsColors
import com.bigshelf.app.ui.theme.BsShapes
import com.bigshelf.app.ui.theme.BsText
import com.bigshelf.app.ui.theme.BsWeight
import com.bigshelf.app.ui.theme.BsMotion

enum class ButtonVariant { Primary, Secondary, Ghost, Danger, DangerGhost }

/**
 * Minimal buttons, rounded and flat:
 * - primary: white with black text, dimming while pressed
 * - secondary: surface grey, lighter while pressed
 * - ghost: transparent, surface grey while pressed
 * - danger / dangerGhost: secondary / ghost fill with danger-red text, for destructive actions
 * Loading swaps to the surface + muted text with a 14dp spinner; disabled dims the whole button.
 */
@Composable
fun BsButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: ButtonVariant = ButtonVariant.Primary,
    enabled: Boolean = true,
    loading: Boolean = false,
    contentColor: Color? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = 14.dp, vertical = 11.dp),
    textStyle: TextStyle = BsText.Sm,
    gap: Dp = 6.dp,
    shape: Shape = BsShapes.Lg,
    alignment: Alignment.Horizontal = Alignment.CenterHorizontally,
    content: @Composable RowScope.() -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val target = when {
        loading -> BsColors.Surface
        variant == ButtonVariant.Primary -> if (pressed) BsColors.MutedSoft else BsColors.Foreground
        variant == ButtonVariant.Secondary || variant == ButtonVariant.Danger ->
            if (pressed) BsColors.SurfaceHover else BsColors.Surface
        else -> if (pressed) BsColors.Surface else Color.Transparent
    }
    val bg by animateColorAsState(target, BsMotion.fast(), label = "buttonBg")
    val clickable = enabled && !loading

    Row(
        modifier = modifier
            .pressScale(interaction, if (clickable) 0.97f else 1f)
            .alpha(if (enabled) 1f else 0.4f)
            .clip(shape)
            .background(bg)
            .clickable(interaction, indication = null, enabled = clickable, role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(contentPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(gap, alignment),
    ) {
        CompositionLocalProvider(
            LocalContentColor provides when {
                loading -> BsColors.Muted
                contentColor != null -> contentColor
                variant == ButtonVariant.Primary -> BsColors.Background
                variant == ButtonVariant.Danger || variant == ButtonVariant.DangerGhost -> BsColors.Danger
                else -> BsColors.Foreground
            },
            LocalTextStyle provides textStyle.copy(fontWeight = BsWeight.Medium),
        ) {
            if (loading) Spinner(size = 14.dp)
            content()
        }
    }
}

/** Borderless icon button: a bare glyph in a 48dp target, on a surface circle when [active]. */
@Composable
fun BsIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    enabled: Boolean = true,
    loading: Boolean = false,
    tint: Color? = null,
    iconSize: Dp = 20.dp,
) {
    Box(
        modifier = modifier
            .clip(BsShapes.Full)
            .background(if (active) BsColors.Surface else Color.Transparent)
            .bsClickable(enabled = enabled && !loading, role = Role.Button, onClick = onClick)
            .semantics { this.contentDescription = contentDescription }
            .alpha(if (enabled) 1f else 0.4f)
            .size(48.dp),
        contentAlignment = Alignment.Center,
    ) {
        val color = tint ?: BsColors.Foreground
        if (loading) Spinner(size = 20.dp, tint = color)
        else BsIcon(icon, size = iconSize, tint = color)
    }
}
