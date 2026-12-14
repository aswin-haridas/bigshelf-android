package com.bigshelf.app

import androidx.compose.ui.geometry.Offset
import com.bigshelf.app.data.Photo
import com.bigshelf.app.data.PhotoPage
import com.bigshelf.app.data.PhotoPersonTag
import com.bigshelf.app.state.PagedPhotos
import com.bigshelf.app.state.QueryState
import com.bigshelf.app.state.mergeFirstPage
import com.bigshelf.app.state.mergeHomePhotos
import com.bigshelf.app.state.photoInstant
import java.time.Instant
import com.bigshelf.app.ui.screens.tools.Verdict
import com.bigshelf.app.ui.screens.tools.isQuickKeep
import com.bigshelf.app.ui.screens.tools.leanOf
import com.bigshelf.app.ui.screens.tools.swipeVerdictButtons
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.yield
import org.junit.Assert.*
import org.junit.Test

class FeedAndSwipeTest {
    private fun photo(id: String, vararg people: String) = Photo(
        id = id, people = people.map { PhotoPersonTag(it, it) },
    )

    @Test fun quickKeepsAreUnderOneAndAHalfSeconds() {
        assertEquals(true, isQuickKeep(1499))
        assertEquals(false, isQuickKeep(1500))
        assertEquals(false, isQuickKeep(10000))
    }

    @Test fun swipeDirectionsPreviewTheRequestedRatingActions() {
        assertEquals(Verdict.Skip to 1f, leanOf(Offset(-100f, 20f), 100f))
        assertEquals(Verdict.RaiseScore to 1f, leanOf(Offset(100f, 20f), 100f))
        assertEquals(Verdict.Rework to 1f, leanOf(Offset(20f, -100f), 100f))
        assertEquals(Verdict.Bin to 1.2f, leanOf(Offset(100f, 120f), 100f))
        assertNull(leanOf(Offset.Zero, 100f))
        assertEquals("skip", Verdict.Skip.apiValue)
        assertEquals("raise_score", Verdict.RaiseScore.apiValue)
        assertEquals("bin", Verdict.Bin.apiValue)
        assertEquals(listOf(Verdict.Bin, Verdict.Rework, Verdict.RaiseScore), swipeVerdictButtons)
    }

    @Test fun cachedPageAppearsBeforeRefreshAndSurvivesNetworkFailure() = runBlocking {
        val response = CompletableDeferred<PhotoPage>()
        val feed = PagedPhotos(this) { _, _ -> response.await() }
        feed.refresh { PhotoPage(items = listOf(photo("cached")), total = 1) }
        yield()
        assertTrue(feed.isFetching)
        assertEquals("cached", feed.photos.single().id)
        response.completeExceptionally(java.io.IOException("offline"))
        yield()
        assertTrue(feed.isError)
        assertEquals("cached", feed.photos.single().id)
    }

    @Test fun freshPageReplacesCachedPhotosAndCursor() = runBlocking {
        val feed = PagedPhotos(this) { page, cursor ->
            if (page == 1) PhotoPage(items = listOf(photo("new")), nextCursor = "next")
            else {
                assertEquals("next", cursor)
                PhotoPage(items = listOf(photo("more")))
            }
        }
        feed.refresh { PhotoPage(items = listOf(photo("old")), nextCursor = "stale") }
        yield()
        feed.fetchNextPage()
        yield()
        assertEquals(listOf("new", "more"), feed.photos.map { it.id })
    }

    @Test fun failedPagesExposeAnErrorAndRetryTheSamePage() = runBlocking {
        val calls = mutableListOf<Int>()
        var fail = true
        val feed = PagedPhotos(this) { page, _ ->
            calls += page
            if (fail) error("offline")
            PhotoPage(items = listOf(photo("$page")), total = 2, page = page, size = 1)
        }
        feed.refresh(); yield()
        assertTrue(feed.isError)
        assertFalse(feed.isFetching)
        fail = false
        feed.retry(); yield()
        assertFalse(feed.isError)
        fail = true
        feed.fetchNextPage(); yield()
        assertTrue(feed.isError)
        assertEquals(listOf("1"), feed.photos.map { it.id })
        fail = false
        feed.retry(); yield()
        assertEquals(listOf("1", "2"), feed.photos.map { it.id })
        assertEquals(listOf(1, 1, 2, 2), calls)
        fail = true
        feed.refresh(); yield()
        fail = false
        feed.retry(); yield()
        assertEquals(listOf(1, 1, 2, 2, 1, 1), calls)
    }

    @Test fun overlappingPagesKeepPhotoIdsUniqueAndInOrder() = runBlocking {
        var calls = 0
        val feed = PagedPhotos(this) { page, _ ->
            calls++
            PhotoPage(
                items = if (page == 1) listOf(photo("a"), photo("b"))
                    else listOf(photo("b"), photo("c"), photo("c"), photo("d")),
                nextCursor = if (page == 1) "next" else null,
            )
        }
        feed.refresh(); yield()
        feed.fetchNextPage(); feed.fetchNextPage(); yield()
        assertEquals(2, calls)
        assertEquals(listOf("a", "b", "c", "d"), feed.photos.map { it.id })
        assertFalse(feed.hasNextPage)
    }

    @Test fun replacingARefreshKeepsLoadingUntilTheReplacementFinishes() = runBlocking {
        var calls = 0
        val replacement = CompletableDeferred<PhotoPage>()
        val feed = PagedPhotos(this) { _, _ ->
            if (++calls == 1) awaitCancellation() else replacement.await()
        }
        feed.refresh(); yield()
        feed.refresh(); yield()
        assertTrue(feed.isFetching)
        replacement.complete(PhotoPage(items = listOf(photo("new"))))
        yield()
        assertFalse(feed.isFetching)
        assertEquals(listOf("new"), feed.photos.map { it.id })
    }

    @Test fun queriesAndPagesCancelTheirRequestsWhenDisposed() = runBlocking {
        var queryCancelled = false
        var pageCancelled = false
        val query = QueryState<String>(this) {
            try { awaitCancellation() } finally { queryCancelled = true }
        }
        val feed = PagedPhotos(this) { _, _ ->
            try { awaitCancellation() } finally { pageCancelled = true }
        }
        query.refetch(); feed.refresh(); yield()
        query.cancel(); feed.cancel(); yield()
        assertTrue(queryCancelled)
        assertTrue(pageCancelled)
        assertFalse(query.isError)
        assertFalse(feed.isError)
    }

    private fun ids(list: List<Photo>) = list.map { it.id }

    @Test fun firstPageMergeKeepsDeeperPagesAndAppliesEditsAndRemovals() {
        val old = listOf("a", "b", "c", "d", "e", "f").map { photo(it) }
        // b was removed, c gained a tag, e shifted up from page 2, and n is new at the top
        val first = listOf(photo("n"), photo("a"), photo("c", "Sam"), photo("d"), photo("e"))
        val (shown, held) = mergeFirstPage(old, first, holdNew = true)!!
        assertEquals(listOf("a", "c", "d", "e", "f"), ids(shown))
        assertEquals(listOf("Sam"), shown[1].people?.map { it.name })
        assertEquals(listOf("n"), ids(held))
        assertEquals(listOf("n", "a", "c", "d", "e", "f"), ids(mergeFirstPage(old, first, holdNew = false)!!.first))
        assertNull(mergeFirstPage(old, listOf(photo("x")), holdNew = true))
    }

    @Test fun syncKeepsLoadedPagesAndHoldsNewPhotosUntilShown() = runBlocking {
        var top = listOf("a", "b")
        val feed = PagedPhotos(this) { page, _ ->
            if (page == 1) PhotoPage(items = top.map { photo(it) }, nextCursor = "next")
            else PhotoPage(items = listOf(photo("c"), photo("d")))
        }
        feed.holdNew = true
        feed.refresh(); yield()
        feed.fetchNextPage(); yield()
        top = listOf("new", "a")
        feed.sync(); yield()
        assertEquals(listOf("a", "b", "c", "d"), ids(feed.photos))
        assertEquals(listOf("new"), ids(feed.newPhotos))
        feed.showNew()
        assertEquals(listOf("new", "a", "b", "c", "d"), ids(feed.photos))
        assertTrue(feed.newPhotos.isEmpty())
        // Page 1 no longer overlaps: Show reloads from the top instead of leaving a gap
        top = listOf("x", "y")
        feed.sync(); yield()
        assertTrue(feed.newNeedsReload)
        feed.showNew(); yield()
        assertEquals(listOf("x", "y"), ids(feed.photos))
        assertFalse(feed.newNeedsReload)
    }

    @Test fun homeMergePlacesUnbackedDeviceMediaInChronologicalOrderAndGatesOlderPages() {
        fun dated(id: String, takenAt: String) = Photo(id = id, takenAt = takenAt)
        val cloud = listOf(
            dated("c1", "2026-12-10T10:00:00Z"),
            dated("c2", "2026-11-10T10:00:00Z"),
        )
        val local = listOf(
            dated("local:i:external:1", "2026-12-12T10:00:00+05:30"),
            dated("local:v:external:2", "2026-11-20T10:00:00Z"),
            dated("local:i:external:3", "2025-05-01T10:00:00Z"),
        )
        assertTrue(local.all { it.isLocal })
        assertFalse(cloud.first().isLocal)

        val oldestCloud = cloud.mapNotNull { photoInstant(it.takenAt) }.minOrNull()
        assertEquals(Instant.parse("2026-11-10T10:00:00Z"), oldestCloud)

        // While more cloud pages exist, older device items wait so cloud paging stays reachable
        val gated = mergeHomePhotos(cloud, local, oldestCloud, gateByOldestCloud = true)
        assertEquals(listOf("local:i:external:1", "c1", "local:v:external:2", "c2"), ids(gated))

        // Once all cloud pages are loaded (or offline/empty), all unbacked-up device items appear
        val ungated = mergeHomePhotos(cloud, local, oldestCloud, gateByOldestCloud = false)
        assertEquals(
            listOf("local:i:external:1", "c1", "local:v:external:2", "c2", "local:i:external:3"),
            ids(ungated),
        )
        assertEquals(ids(local), ids(mergeHomePhotos(emptyList(), local, null, gateByOldestCloud = false)))
    }
}
