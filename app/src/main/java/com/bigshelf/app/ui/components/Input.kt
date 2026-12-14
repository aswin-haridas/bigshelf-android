package com.bigshelf.app.ui.components

import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bigshelf.app.ui.theme.BsColors
import com.bigshelf.app.ui.theme.BsIcons
import com.bigshelf.app.ui.theme.BsShapes
import com.bigshelf.app.ui.theme.BsText
import com.bigshelf.app.ui.theme.BsWeight
import androidx.compose.runtime.LaunchedEffect
import com.bigshelf.app.ui.theme.BsMotion

/**
 * Port of components/Input.tsx:
 * `bg-surface border border-border focus:border-border-focus rounded-xl px-3.5 py-2.5 text-xs`
 * (`text-xs` is what the web shows below the `sm` breakpoint, i.e. on phones).
 */
@Composable
fun BsInput(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    textStyle: TextStyle = BsText.Base,
    singleLine: Boolean = true,
    autoFocus: Boolean = false,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    accessibilityLabel: String = placeholder,
    trailing: (@Composable () -> Unit)? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val focusRequester = remember { FocusRequester() }
    if (autoFocus) LaunchedEffect(Unit) { focusRequester.requestFocus() }

    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth().focusRequester(focusRequester).semantics {
            if (accessibilityLabel.isNotEmpty()) contentDescription = accessibilityLabel
        },
        singleLine = singleLine,
        textStyle = textStyle.copy(color = BsColors.Foreground),
        cursorBrush = SolidColor(BsColors.Foreground),
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        visualTransformation = visualTransformation,
        interactionSource = interaction,
        decorationBox = { inner ->
            Row(
                modifier = Modifier
                    .clip(BsShapes.Xl)
                    .background(BsColors.Surface)
                    .border(1.dp, BsColors.ControlBorder, BsShapes.Xl)
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 14.dp, vertical = if (trailing == null) 12.dp else 0.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(Modifier.weight(1f)) {
                    if (value.isEmpty() && placeholder.isNotEmpty()) Text(placeholder, style = textStyle, color = BsColors.MutedFaint, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    inner()
                }
                trailing?.invoke()
            }
        },
    )
}

/**
 * Port of components/Field.tsx: the [label] sits above the [BsInput] so it stays readable once
 * there's a value. Eye toggle for passwords, and an optional
 * `text-2xs text-muted-faint font-light` hint.
 */
@Composable
fun BsField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    hint: String? = null,
    password: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Next,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
    var show by rememberSaveable { mutableStateOf(false) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, Modifier.clearAndSetSemantics {}, style = BsText.Xs, color = BsColors.MutedSoft)
        BsInput(
            value = value,
            onValueChange = onValueChange,
            accessibilityLabel = listOfNotNull(label, hint).joinToString(". "),
            keyboardOptions = KeyboardOptions(
                keyboardType = if (password) KeyboardType.Password else keyboardType,
                imeAction = imeAction,
            ),
            keyboardActions = keyboardActions,
            visualTransformation = if (password && !show) PasswordVisualTransformation() else VisualTransformation.None,
            trailing = if (password) {
                {
                    BsIconButton(
                        icon = if (show) BsIcons.EyeSlash else BsIcons.Eye,
                        onClick = { show = !show },
                        tint = BsColors.MutedFaint,
                        contentDescription = if (show) "Hide password" else "Show password",
                    )
                }
            } else null,
        )
        if (hint != null) {
            Text(
                hint,
                Modifier.padding(top = 4.dp).clearAndSetSemantics {},
                style = BsText.Xs2.copy(fontWeight = BsWeight.Light),
                color = BsColors.MutedFaint,
            )
        }
    }
}

/**
 * Pill search field with a magnifying glass, lighter while focused, and a clear button
 * once there's text.
 */
@Composable
fun BsSearchBar(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "Search",
    onFilters: (() -> Unit)? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val bg by animateColorAsState(if (focused) BsColors.SurfaceHover else BsColors.Surface, BsMotion.fast(), label = "searchBg")
    val focusRequester = remember { FocusRequester() }
    val emphasis by animateFloatAsState(
        if (focused) 1f else 0f, spring(dampingRatio = 0.8f, stiffness = 450f), label = "searchEmphasis",
    )
    val style = BsText.Base
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.focusRequester(focusRequester).semantics { contentDescription = placeholder },
        singleLine = true,
        textStyle = style.copy(color = BsColors.Foreground),
        cursorBrush = SolidColor(BsColors.Foreground),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        interactionSource = interaction,
        decorationBox = { inner ->
            Row(
                Modifier
                    .heightIn(min = 56.dp)
                    .clip(BsShapes.Full)
                    .background(bg)
                    .border(1.dp, BsColors.Border, BsShapes.Full)
                    .padding(start = 18.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BsIcon(
                    BsIcons.MagnifyingGlass,
                    Modifier.graphicsLayer {
                        scaleX = 1f + emphasis * 0.1f
                        scaleY = scaleX
                        rotationZ = -12f * emphasis
                    },
                    size = 22.dp,
                    tint = BsColors.MutedSoft,
                )
                Box(Modifier.padding(start = 12.dp).weight(1f)) {
                    if (value.isEmpty()) Text(placeholder, style = style, color = BsColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    inner()
                }
                AnimatedVisibility(
                    visible = value.isNotEmpty(),
                    enter = fadeIn(BsMotion.spec()) + scaleIn(initialScale = 0.7f),
                    exit = fadeOut(BsMotion.fast()) + scaleOut(targetScale = 0.7f),
                ) {
                    BsIconButton(
                        BsIcons.XCircle,
                        "Clear search",
                        onClick = {
                            focusRequester.requestFocus()
                            onValueChange("")
                        },
                        tint = BsColors.Muted,
                        iconSize = 22.dp,
                    )
                }
                if (onFilters != null) {
                    Box(Modifier.size(1.dp, 22.dp).background(BsColors.SurfaceActive))
                    BsIconButton(BsIcons.Funnel, "Filters", onFilters, iconSize = 22.dp)
                }
            }
        },
    )
}
