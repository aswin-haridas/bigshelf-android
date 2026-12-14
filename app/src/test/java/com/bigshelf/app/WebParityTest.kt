package com.bigshelf.app

import com.bigshelf.app.ui.canOpen
import com.bigshelf.app.ui.screens.explore.ParsedSearch
import com.bigshelf.app.ui.screens.explore.SearchScope
import com.bigshelf.app.ui.screens.explore.parseSearchQuery
import android.app.DownloadManager
import com.bigshelf.app.data.CropBox
import com.bigshelf.app.data.CropCorner
import com.bigshelf.app.data.FaceList
import com.bigshelf.app.data.Person
import com.bigshelf.app.data.downloadsFinished
import com.bigshelf.app.data.sameOrigin
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class WebParityTest {
    @Test fun nativeProfileDestinationsMatchTheWeb() {
        val portrait = setOf("swipe")
        val advanced = setOf("organize", "duplicates", "rating")
        val gated = portrait + advanced
        val expected = mapOf(
            "Pokémon" to portrait + advanced,
            "Photographer" to advanced,
            "Normal user" to emptySet(),
            "Meme collector" to emptySet(),
            null to emptySet(),
        )
        for ((profile, allowed) in expected) {
            assertEquals(allowed, gated.filter { canOpen(profile, it) }.toSet())
            assertEquals(true, canOpen(profile, "albums/42"))
            assertEquals(true, canOpen(profile, "pipelines"))
        }
    }

    @Test fun archiveWaitsForEveryDownloadToSucceed() {
        val saved = DownloadManager.STATUS_SUCCESSFUL
        assertEquals(true, downloadsFinished(2, sequenceOf(saved, saved)))
        assertEquals(false, downloadsFinished(2, sequenceOf(saved, DownloadManager.STATUS_RUNNING)))
        assertThrows(IllegalStateException::class.java) {
            downloadsFinished(2, sequenceOf(saved, DownloadManager.STATUS_FAILED))
        }
        assertThrows(IllegalStateException::class.java) {
            downloadsFinished(2, sequenceOf(saved))
        }
    }

    @Test fun mediaCredentialsUseTheConfiguredOrigin() {
        val origin = "https://photos.example".toHttpUrl()
        assertEquals(true, origin.sameOrigin("https://photos.example:443/image".toHttpUrl()))
        for (url in listOf("https://media.example", "http://photos.example", "https://photos.example:8443")) {
            assertEquals(false, origin.sameOrigin(url.toHttpUrl()))
        }
    }

    @Test fun renameResponseCanIdentifyTheSurvivingProfile() {
        val response = Json { ignoreUnknownKeys = true }.decodeFromString<Person>(
            """{"id":"survivor","name":"Sam","photo_count":24,"merged":true}""",
        )
        assertEquals("survivor", response.id)
        assertEquals("Sam", response.name)
    }

    @Test fun faceGroupsRetainPhotoContextForSuggestions() {
        val response = Json.decodeFromString<FaceList>(
            """{"faces":[{"id":"face","photo_id":"photo","cluster_id":"group","face_count":3}]}""",
        )
        assertEquals("photo", response.faces.single().photoId)
        assertEquals("group", response.faces.single().groupKey)
    }

    @Test fun cropCornersResizeIndependentlyAndStayInBounds() {
        val box = CropBox(10, 20, 30, 40)
        assertEquals(CropBox(0, 25, 40, 35), box.adjust(100, 100, -50, 5, CropCorner.TopLeft))
        assertEquals(CropBox(10, 20, 90, 1), box.adjust(100, 100, 100, -100, CropCorner.BottomRight))
        assertEquals(CropBox(70, 0, 30, 40), box.adjust(100, 100, 100, -100))
    }

    @Test fun searchTagsParseMemePhotosAndPeopleScopes() {
        assertEquals(ParsedSearch(SearchScope.All, "sunset", false), parseSearchQuery("sunset"))
        assertEquals(ParsedSearch(SearchScope.Meme, "", true), parseSearchQuery("@meme"))
        assertEquals(ParsedSearch(SearchScope.Meme, "cat", true), parseSearchQuery(" @MEME  cat "))
        assertEquals(ParsedSearch(SearchScope.Photos, "", true), parseSearchQuery("@photos"))
        assertEquals(ParsedSearch(SearchScope.Photos, "beach", true), parseSearchQuery("@photos beach"))
        assertEquals(ParsedSearch(SearchScope.People, "", true), parseSearchQuery("@people"))
        assertEquals(ParsedSearch(SearchScope.People, "Alice", true), parseSearchQuery("@people Alice"))
    }
}
