package com.karmakameleon.android.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.karmakameleon.android.ui.report.LocalReport
import com.karmakameleon.android.ui.theme.KarmaKameleonTheme
import com.karmakameleon.shared.domain.model.Post
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowToast

@RunWith(RobolectricTestRunner::class)
class CompactPostCardTest {
    @get:Rule
    val composeRule = createComposeRule()

    @get:Rule
    val fakeImages = FakeImagesRule()

    private val recorded = RecordedPostActions()

    private fun showCompactPostCard(
        post: Post = testPost(),
        isExpanded: Boolean = true,
        isLoggedIn: Boolean = true,
    ) {
        composeRule.setContent {
            KarmaKameleonTheme(dynamicColor = false) {
                CompositionLocalProvider(LocalReport provides { recorded.calls += "report ${it.thingName} ${it.subreddit}" }) {
                    CompactPostCard(
                        post = post,
                        isExpanded = isExpanded,
                        isHighlighted = isExpanded,
                        onToggleExpansion = { recorded.calls += "toggle" },
                        actions = recorded.actions,
                        isLoggedIn = isLoggedIn,
                    )
                }
            }
        }
    }

    private fun assertCalls(vararg calls: String) = assertEquals(calls.toList(), recorded.calls)

    @Test
    fun tappingCardTogglesControlsAndThumbnailOpensPost() {
        showCompactPostCard(isExpanded = false)
        composeRule.onNodeWithText(testPost().title).performClick()
        composeRule.onNodeWithContentDescription("Open post").performClick()
        assertCalls("toggle", "open")
    }

    // A long title makes the card taller than its thumbnail; the space below the thumbnail opens the post too (#224).
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun tappingBelowThumbnailOpensPost() {
        val post = testPost().copy(title = "A long title that takes many lines ".repeat(8).trim())
        showCompactPostCard(post, isExpanded = false)
        val thumbnail =
            composeRule
                .onNodeWithContentDescription("Open post", useUnmergedTree = true)
                .fetchSemanticsNode()
                .boundsInRoot
        val subreddit =
            composeRule
                .onNodeWithText("r/Kotlin", useUnmergedTree = true)
                .fetchSemanticsNode()
                .boundsInRoot
        val thumbnailSize = with(composeRule.density) { 72.dp.toPx() }
        assertTrue("The card is too short", subreddit.center.y > thumbnail.center.y + thumbnailSize)

        composeRule.onRoot().performTouchInput { click(Offset(thumbnail.center.x, subreddit.center.y)) }
        assertCalls("open")

        composeRule.onNodeWithText(post.title).performClick()
        assertCalls("open", "toggle")
    }

    // Compose grows a small link's touch area to 48 dp; the subreddit's mustn't reach into the title above it (#33).
    @Test
    fun tappingJustAboveSubredditExpandsCard() {
        showCompactPostCard(isExpanded = false)
        composeRule
            .onNodeWithText("r/Kotlin", useUnmergedTree = true)
            .performTouchInput { click(Offset(1f, -1f)) }
        assertCalls("toggle")
    }

    @Test
    fun collapsedCardHidesControlsAndAuthor() {
        showCompactPostCard(isExpanded = false)
        composeRule.onNodeWithContentDescription("Share").assertDoesNotExist()
        composeRule.onNodeWithText("by u/kotlinfan").assertDoesNotExist()
    }

    @Test
    fun loggedInActions() {
        val post = testLinkPost().copy(isCrosspost = true)
        showCompactPostCard(post)
        composeRule.onNodeWithContentDescription("Upvote").performClick()
        composeRule.onNodeWithContentDescription("Downvote").performClick()
        composeRule.onNodeWithText("r/Kotlin").performClick()
        composeRule.onNodeWithContentDescription("Save").performClick()
        composeRule.onNodeWithContentDescription("Hide").performClick()
        composeRule.onNodeWithContentDescription("Open link").performClick()
        composeRule.onNodeWithContentDescription("View original post").performClick()
        assertCalls("upvote", "downvote", "subreddit", "save", "hide", "link ${post.url}", "crosspost")
    }

    @Test
    fun loggedOutActionsAskToLogIn() {
        showCompactPostCard(isLoggedIn = false)
        listOf("Upvote", "Downvote", "Save", "Hide").forEach { action ->
            ShadowToast.reset()
            composeRule.onNodeWithContentDescription(action).performClick()
            assertEquals(action, "You need to be logged in to do that", ShadowToast.getTextOfLatestToast())
        }
        assertCalls()
    }

    @Test
    fun lockedPostExplainsWhyItCanNotBeVotedOn() {
        showCompactPostCard(testPost().copy(isLocked = true))
        composeRule.onNodeWithContentDescription("Upvote").performClick()
        assertEquals("This post is locked and cannot be voted on", ShadowToast.getTextOfLatestToast())
        assertCalls()
    }

    @Test
    fun shareMenuCopiesCommentsLink() {
        showCompactPostCard()
        composeRule.onNodeWithContentDescription("Share").performClick()
        composeRule.onNodeWithText("Copy comments link").performClick()
        composeRule.waitForIdle()
        assertEquals("https://www.reddit.com${testPost().permalink}", copiedText())
    }

    @Test
    fun menuReportsPost_whenLoggedIn() {
        showCompactPostCard()
        composeRule.onNodeWithContentDescription("More options").performClick()
        composeRule.onNodeWithText("Report").performClick()
        assertCalls("report ${testPost().name} ${testPost().subreddit}")
    }

    @Test
    fun menuLeavesOutReport_whenLoggedOut() {
        showCompactPostCard(isLoggedIn = false)
        composeRule.onNodeWithContentDescription("More options").performClick()
        composeRule.onNodeWithText("Report").assertDoesNotExist()
    }

    @Test
    fun menuOpensAuthorAndBlocksSubreddit() {
        showCompactPostCard()
        composeRule.onNodeWithContentDescription("More options").performClick()
        composeRule.onNodeWithText("u/kotlinfan's profile").performClick()
        composeRule.onNodeWithContentDescription("More options").performClick()
        composeRule.onNodeWithText("Block r/Kotlin").performClick()
        assertCalls("user", "block")
    }

    @Test
    fun selectionHighlightsAndExpandsTappedPost() {
        val selection = CompactPostSelection()

        selection.toggle("a")
        assertTrue(selection.isHighlighted("a"))
        assertTrue(selection.isExpanded("a"))

        // Tapping it again collapses it but keeps the highlight.
        selection.toggle("a")
        assertTrue(selection.isHighlighted("a"))
        assertFalse(selection.isExpanded("a"))

        // Tapping another post moves both to it.
        selection.toggle("b")
        assertFalse(selection.isHighlighted("a"))
        assertTrue(selection.isExpanded("b"))
    }

    @Test
    fun tappingThumbnailHighlightsPostWithoutExpandingIt() {
        val selection = CompactPostSelection()
        val first = testPost().copy(id = "a", title = "First")
        val second = testPost().copy(id = "b", title = "Second")
        composeRule.setContent {
            KarmaKameleonTheme(dynamicColor = false) {
                Column {
                    listOf(first, second).forEach { post ->
                        PostListItem(
                            post = post,
                            compact = true,
                            compactSelection = selection,
                            actions = recorded.actions,
                            isLoggedIn = true,
                        )
                    }
                }
            }
        }

        // Another post's thumbnail moves the highlight to that post and collapses the expanded one.
        composeRule.onNodeWithText("First").performClick()
        composeRule.onNodeWithContentDescription("Share").assertExists()
        composeRule.onAllNodesWithContentDescription("Open post")[1].performClick()
        assertFalse(selection.isHighlighted("a"))
        assertTrue(selection.isHighlighted("b"))
        composeRule.onNodeWithContentDescription("Share").assertDoesNotExist()

        // An expanded post's own thumbnail collapses it but keeps the highlight.
        composeRule.onNodeWithText("Second").performClick()
        composeRule.onNodeWithContentDescription("Share").assertExists()
        composeRule.onAllNodesWithContentDescription("Open post")[1].performClick()
        assertTrue(selection.isHighlighted("b"))
        composeRule.onNodeWithContentDescription("Share").assertDoesNotExist()

        assertCalls("open", "open")
    }

    @Test
    fun selectionSurvivesRecreation() {
        val restorationTester = StateRestorationTester(composeRule)
        lateinit var selection: CompactPostSelection
        restorationTester.setContent { selection = rememberCompactPostSelection() }

        selection.toggle("a")
        restorationTester.emulateSavedInstanceStateRestore()

        assertTrue(selection.isExpanded("a"))
    }
}
