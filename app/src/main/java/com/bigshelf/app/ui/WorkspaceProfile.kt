package com.bigshelf.app.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import com.bigshelf.app.data.Api
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal val workspaceProfiles = listOf("Normal user", "Photographer", "Pokémon", "Meme collector")

internal fun canOpen(profile: String?, route: String): Boolean = when (route.substringBefore('/')) {
    Routes.COMPOSER, Routes.SWIPE, Routes.MATCHES -> profile == "Pokémon"
    Routes.ORGANIZE, Routes.DUPLICATES, Routes.RATING, Routes.PIPELINES, Routes.REVIEWS, Routes.LOGS ->
        profile == "Pokémon" || profile == "Photographer"
    Routes.FAMILY_TREE -> profile == "Normal user" || profile == "Meme collector"
    Routes.MEME_SEARCH -> profile == "Meme collector"
    else -> true
}

internal class WorkspaceProfile(private val api: Api) {
    private val mutex = Mutex()
    var value by mutableStateOf<String?>(null)
        private set
    var failed by mutableStateOf(false)
        private set

    suspend fun refresh() = mutex.withLock {
        failed = false
        try {
            value = api.workspaceProfile()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
        }
    }

    suspend fun select(profile: String) = mutex.withLock {
        api.saveWorkspaceProfile(profile)
        value = profile
        failed = false
    }
}

internal val LocalProfile = staticCompositionLocalOf<WorkspaceProfile> { error("Workspace profile unavailable") }
