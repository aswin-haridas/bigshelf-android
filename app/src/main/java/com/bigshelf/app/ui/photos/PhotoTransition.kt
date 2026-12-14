@file:OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)

package com.bigshelf.app.ui.photos

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.navigation.NamedNavArgument
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable

private val LocalTransition = staticCompositionLocalOf<SharedTransitionScope?> { null }
private val LocalDestination = staticCompositionLocalOf<AnimatedVisibilityScope?> { null }

@Composable
internal fun PhotoTransitions(content: @Composable () -> Unit) {
    SharedTransitionLayout {
        CompositionLocalProvider(LocalTransition provides this, content = content)
    }
}

internal fun NavGraphBuilder.photoDestination(
    route: String,
    arguments: List<NamedNavArgument> = emptyList(),
    content: @Composable (NavBackStackEntry) -> Unit,
) {
    composable(route, arguments = arguments) { entry ->
        CompositionLocalProvider(LocalDestination provides this) { content(entry) }
    }
}

@Composable
internal fun Modifier.photoBounds(id: String, preview: Boolean = false): Modifier {
    val transition = LocalTransition.current ?: return this
    val destination = LocalDestination.current ?: return this
    return with(transition) {
        sharedBounds(
            sharedContentState = rememberSharedContentState(id),
            animatedVisibilityScope = destination,
            boundsTransform = { _, _ -> tween(300) },
            // Keep the fitted preview above the crop until it reaches the tile.
            enter = fadeIn(tween(60, delayMillis = if (preview) 0 else 240)),
            exit = fadeOut(tween(60, delayMillis = if (preview) 240 else 0)),
            zIndexInOverlay = if (preview) 1f else 0f,
            resizeMode = SharedTransitionScope.ResizeMode.RemeasureToBounds,
        )
    }
}
