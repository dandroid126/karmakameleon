package com.karmakameleon.android.ui.post

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import com.karmakameleon.android.testing.FakeRedditRule
import com.karmakameleon.android.testing.captureScreen
import com.karmakameleon.android.testing.clickWithoutRipple
import com.karmakameleon.android.testing.postListing
import com.karmakameleon.android.testing.saveScreenshot
import com.karmakameleon.android.testing.showScreen
import com.karmakameleon.android.ui.components.FakeImagesRule
import com.karmakameleon.android.ui.profile.OWN_USERNAME
import com.karmakameleon.android.ui.profile.loadOwnAccount
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PostDetailScreenScreenshotTest {
    @get:Rule
    val composeRule = createComposeRule()

    @get:Rule
    val fakeImages = FakeImagesRule()

    @get:Rule
    val fakeReddit = FakeRedditRule().apply { loggedIn = true }

    @Before
    fun respond() {
        fakeReddit.reddit.respond(POST_PATH, postListing("post_with_comments.json"))
    }

    @Test
    fun postDetail() {
        composeRule.captureScreen("post_detail_screen") { PostDetailScreen(subreddit = "nba", postId = "1xawzaz", onBackClick = {}) }
    }

    @Test
    fun postDetailDark() {
        composeRule.captureScreen("post_detail_screen_dark", darkTheme = true) {
            PostDetailScreen(subreddit = "nba", postId = "1xawzaz", onBackClick = {})
        }
    }

    @Test
    fun replying() {
        composeRule.showScreen { PostDetailScreen(subreddit = "nba", postId = "1xawzaz", onBackClick = {}) }
        composeRule.onNodeWithContentDescription("Reply").clickWithoutRipple()
        composeRule.saveScreenshot("post_detail_screen_replying")
    }

    // The first comment's author is blocked, so a one-line placeholder stands in for it, above its replies.
    @Test
    fun blockedUsersComment() {
        fakeReddit.reddit.respond("/prefs/blocked", BLOCKED_FIRST_COMMENTER)
        loadOwnAccount(fakeReddit)
        composeRule.captureScreen("post_detail_screen_blocked_comment") {
            PostDetailScreen(subreddit = "nba", postId = "1xawzaz", onBackClick = {})
        }
    }

    // Images can't be added in an edit, so the image button is grayed out.
    @Test
    fun editing() {
        val ownComment = postListing("post_with_comments.json").replace(""""author": "user25"""", """"author": "$OWN_USERNAME"""")
        fakeReddit.reddit.respond(POST_PATH, ownComment)
        loadOwnAccount(fakeReddit)
        composeRule.showScreen { PostDetailScreen(subreddit = "nba", postId = "1xawzaz", onBackClick = {}) }
        composeRule.onNodeWithText(FIRST_COMMENT, substring = true).clickWithoutRipple()
        composeRule.onNodeWithContentDescription("Edit").clickWithoutRipple()
        composeRule.saveScreenshot("post_detail_screen_editing")
    }
}
