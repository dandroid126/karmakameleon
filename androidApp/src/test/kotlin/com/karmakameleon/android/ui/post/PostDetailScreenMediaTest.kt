package com.karmakameleon.android.ui.post

import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.core.view.children
import com.karmakameleon.android.navigation.NavigationHandler
import com.karmakameleon.android.testing.FakeRedditRule
import com.karmakameleon.android.testing.postListing
import com.karmakameleon.android.ui.components.FakeImagesRule
import com.karmakameleon.android.ui.theme.KarmaKameleonTheme
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import org.robolectric.RobolectricTestRunner

/** Tapping a post's image or gallery, and what the gallery shows after the image viewer. */
@RunWith(RobolectricTestRunner::class)
class PostDetailScreenMediaTest {
    @get:Rule
    val composeRule = createComposeRule()

    @get:Rule
    val fakeImages = FakeImagesRule()

    @get:Rule
    val fakeReddit = FakeRedditRule()

    private lateinit var rootView: View

    @Test
    fun imagePost_opensItsImageFullScreen() {
        showPost { it.replace("\"post_hint\": \"rich:video\"", "\"post_hint\": \"image\"") }

        postImage().performClick()

        composeRule.onNodeWithContentDescription("Close").assertIsDisplayed()
    }

    @Test
    fun linkPost_opensTheLinkFromItsImage() {
        val links = mutableListOf<String>()
        GlobalContext.get().get<NavigationHandler>().onExternalLinkClick = { links += it }
        showPost {
            it
                .replace("\"post_hint\": \"rich:video\"", "\"post_hint\": \"link\"")
                .replace("\"url\": \"https://streamable.com/n1s649\"", "\"url\": \"https://example.com/story\"")
        }

        postImage().performClick()

        assertEquals(listOf("https://example.com/story"), links)
        composeRule.onNodeWithContentDescription("Close").assertDoesNotExist()
    }

    @Test
    fun viewer_playsTheGallerysAnimatedItems() {
        showGalleryPost()

        composeRule.onNodeWithContentDescription("Photo 1").performClick()
        composeRule.onNodeWithText("1 / 4").assertIsDisplayed()
        assertEquals(0, videoSurfaces())
        swipeToNextPage()

        // One video in the viewer, and one in the gallery behind it, which followed it to the animated item.
        composeRule.onNodeWithText("2 / 4").assertIsDisplayed()
        assertEquals(2, videoSurfaces())
    }

    @Test
    fun closingTheViewer_leavesTheGalleryOnTheImageSwipedTo() {
        showGalleryPost()

        composeRule.onNodeWithContentDescription("Photo 1").performClick()
        repeat(3) { swipeToNextPage() }
        composeRule.onNodeWithText("4 / 4").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Close").performClick()

        composeRule.onNodeWithContentDescription("Photo 4").assertIsDisplayed()
    }

    private fun swipeToNextPage() {
        composeRule.onRoot().performTouchInput { swipeLeft() }
        composeRule.waitForIdle()
    }

    private fun videoSurfaces(): Int {
        fun count(view: View): Int = (if (view is TextureView) 1 else 0) + ((view as? ViewGroup)?.children?.sumOf(::count) ?: 0)
        return composeRule.runOnIdle { count(rootView) }
    }

    // The post's image is the first thing on the screen with a long-press menu.
    private fun postImage() = composeRule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick)).onFirst()

    // The post in post_with_comments.json, as a gallery of three images with an animated item after the first.
    private fun showGalleryPost() = showPost(::withGallery)

    private fun showPost(thread: (String) -> String) {
        fakeReddit.reddit.respond(POST_PATH, thread(postListing("post_with_comments.json")))
        composeRule.setContent {
            rootView = LocalView.current
            KarmaKameleonTheme(dynamicColor = false) {
                PostDetailScreen(subreddit = "nba", postId = "1xawzaz", onBackClick = {})
            }
        }
        composeRule.waitForIdle()
    }

    private fun withGallery(thread: String): String {
        val listings = Json.parseToJsonElement(thread).jsonArray
        val postListing = listings[0].jsonObject
        val listingData = postListing.getValue("data").jsonObject
        val child = listingData.getValue("children").jsonArray[0].jsonObject
        val post = child.getValue("data").jsonObject
        val galleryPost = JsonObject(post - "preview" - "media" + galleryFields())
        val newChild = JsonObject(child + ("data" to galleryPost))
        val newListing = JsonObject(postListing + ("data" to JsonObject(listingData + ("children" to JsonArray(listOf(newChild))))))
        return JsonArray(listOf(newListing) + listings.drop(1)).toString()
    }

    private fun galleryFields(): Map<String, JsonElement> =
        Json
            .parseToJsonElement(
                """
                {
                  "is_gallery": true,
                  "gallery_data": {"items": [
                    {"media_id": "m1", "id": 1, "caption": "Photo 1"},
                    {"media_id": "m2", "id": 2, "caption": "Animation"},
                    {"media_id": "m3", "id": 3, "caption": "Photo 3"},
                    {"media_id": "m4", "id": 4, "caption": "Photo 4"}
                  ]},
                  "media_metadata": {
                    "m1": {"status": "valid", "e": "Image", "s": {"x": 640, "y": 480, "u": "https://i.redd.it/m1.jpg"}},
                    "m2": {"status": "valid", "e": "AnimatedImage",
                           "s": {"x": 640, "y": 480, "mp4": "https://i.redd.it/m2.mp4", "gif": "https://i.redd.it/m2.gif"}},
                    "m3": {"status": "valid", "e": "Image", "s": {"x": 640, "y": 480, "u": "https://i.redd.it/m3.jpg"}},
                    "m4": {"status": "valid", "e": "Image", "s": {"x": 640, "y": 480, "u": "https://i.redd.it/m4.jpg"}}
                  }
                }
                """.trimIndent(),
            ).jsonObject
}
