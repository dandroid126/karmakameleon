package com.karmakameleon.android.ui.post

import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Dp
import com.karmakameleon.android.testing.FakeRedditRule
import com.karmakameleon.android.testing.postListing
import com.karmakameleon.android.ui.components.FakeImagesRule
import com.karmakameleon.android.ui.theme.KarmaKameleonTheme
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Next puts each top-level comment where the one before it was: one too far down to show before it went, and the last
 * one, with too little below it to go that far up without the room the list makes at its end.
 */
@RunWith(RobolectricTestRunner::class)
// Tall enough that the first root starts well up the screen, so the last one needs room below it to get there.
@Config(qualifiers = "w360dp-h1400dp")
class PostDetailScreenNextTest {
    @get:Rule
    val composeRule = createComposeRule()

    @get:Rule
    val fakeImages = FakeImagesRule()

    @get:Rule
    val fakeReddit = FakeRedditRule()

    // "Root N" comments, each with a chain of replies long enough to push the next root off screen, except the last.
    private fun thread(listing: String): String {
        val root = Json.parseToJsonElement(listing).jsonArray
        val comments = root[1].jsonObject
        val commentsData = comments.getValue("data").jsonObject
        val template = commentsData.getValue("children").jsonArray[1].jsonObject

        fun comment(
            id: String,
            parentId: String,
            body: String,
            depth: Int,
            replies: List<JsonElement>,
        ): JsonObject {
            val repliesListing =
                if (replies.isEmpty()) {
                    JsonPrimitive("")
                } else {
                    JsonObject(mapOf("kind" to JsonPrimitive("Listing"), "data" to JsonObject(mapOf("children" to JsonArray(replies)))))
                }
            val data =
                template.getValue("data").jsonObject +
                    mapOf(
                        "id" to JsonPrimitive(id),
                        "name" to JsonPrimitive("t1_$id"),
                        "parent_id" to JsonPrimitive(parentId),
                        "body" to JsonPrimitive(body),
                        "depth" to JsonPrimitive(depth),
                        "replies" to repliesListing,
                    )
            return JsonObject(template + ("data" to JsonObject(data)))
        }

        fun replies(
            parentId: String,
            count: Int,
            depth: Int = 1,
        ): List<JsonElement> =
            if (count == 0) {
                emptyList()
            } else {
                val id = parentId + "r"
                val body = "A reply long enough to wrap onto a second line of the screen"
                listOf(comment(id, "t1_$parentId", body, depth, replies(id, count - 1, depth + 1)))
            }

        val roots =
            (1..ROOTS).map { n ->
                comment("root$n", "t3_threadpost", "Root $n", depth = 0, replies("root$n", if (n == ROOTS) LAST_REPLIES else REPLIES))
            }
        val newComments = JsonObject(comments + ("data" to JsonObject(commentsData + ("children" to JsonArray(roots)))))
        return JsonArray(listOf(root[0], newComments)).toString()
    }

    private fun nextTop() = composeRule.onNodeWithText("Next").getBoundsInRoot().top

    // Selects the first root and goes Next through the rest, giving where each one's Next button ended up.
    private fun nextThroughRoots(): List<Dp> {
        fakeReddit.reddit.respond(POST_PATH, thread(postListing("post_with_comments.json")))
        composeRule.setContent {
            KarmaKameleonTheme(dynamicColor = false) {
                PostDetailScreen(subreddit = "nba", postId = "threadpost", onBackClick = {})
            }
        }
        composeRule.onNodeWithText("Root 1").performClick()
        return listOf(nextTop()) +
            (2..ROOTS).map {
                composeRule.onNodeWithText("Next").performClick()
                composeRule.onNodeWithText("Root $it").assertExists()
                nextTop()
            }
    }

    // Up to a root off screen above, in a single thread, where "View all comments" is above the comments too.
    @Test
    fun rootInASingleThreadPutsTheRootWhereTheReplyWas() {
        fakeReddit.reddit.respond("$POST_PATH/comment/root1", thread(postListing("post_with_comments.json")))
        composeRule.setContent {
            KarmaKameleonTheme(dynamicColor = false) {
                PostDetailScreen(subreddit = "nba", postId = "threadpost", commentId = "root1", onBackClick = {})
            }
        }
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Root 2"))
        composeRule.onAllNodesWithText("A reply", substring = true)[1].performClick()
        composeRule.onNodeWithText("Root 1").assertDoesNotExist()
        val replyTop = composeRule.onNodeWithText("Root").getBoundsInRoot().top

        composeRule.onNodeWithText("Root").performClick()

        assertEquals(replyTop, nextTop())
    }

    @Test
    fun nextPutsEachRootWhereThePreviousOneWas() {
        val tops = nextThroughRoots()

        assertEquals(List(ROOTS) { tops.first() }, tops)
    }

    // Back up through roots that are off screen above.
    @Test
    fun prevPutsEachRootWhereTheNextOneWas() {
        val lastTop = nextThroughRoots().last()

        val tops =
            (ROOTS - 1 downTo 1).map {
                composeRule.onNodeWithText("Prev").performClick()
                composeRule.onNodeWithText("Root $it").assertExists()
                nextTop()
            }

        assertEquals(List(ROOTS - 1) { lastTop }, tops)
    }

    // The room made at the end is only for Next: the list ends where it put the last root.
    @Test
    fun theListDoesntScrollPastWhereNextLeftTheLastRoot() {
        val lastTop = nextThroughRoots().last()

        composeRule.onNodeWithText("Root $ROOTS").performTouchInput { swipeUp() }
        composeRule.waitForIdle()

        assertEquals(lastTop, nextTop())
    }

    private companion object {
        const val ROOTS = 4

        // Enough to take more than the screen, so each root starts off screen.
        const val REPLIES = 16
        const val LAST_REPLIES = 0
    }
}
