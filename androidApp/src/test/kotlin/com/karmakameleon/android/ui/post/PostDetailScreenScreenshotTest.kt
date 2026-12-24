package com.karmakameleon.android.ui.post

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onLast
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
        composeRule.captureScreen("post_detail_screen") { PostDetailScreen(subreddit = "nba", postId = "threadpost", onBackClick = {}) }
    }

    @Test
    fun postDetailDark() {
        composeRule.captureScreen("post_detail_screen_dark", darkTheme = true) {
            PostDetailScreen(subreddit = "nba", postId = "threadpost", onBackClick = {})
        }
    }

    // The header draws the flair's custom emoji as an image, instead of its name.
    @Test
    fun emojiFlair() {
        val richtext = """[{"e": "emoji", "a": ":ball:", "u": "https://emoji.redditmedia.com/ball"}, {"e": "text", "t": " Highlight"}]"""
        fakeReddit.reddit.respond(
            POST_PATH,
            postListing("post_with_comments.json")
                .replace(""""link_flair_richtext": []""", """"link_flair_richtext": $richtext""")
                .replace(""""link_flair_text": null""", """"link_flair_text": ":ball: Highlight""""),
        )
        composeRule.captureScreen("post_detail_screen_emoji_flair") {
            PostDetailScreen(subreddit = "nba", postId = "threadpost", onBackClick = {})
        }
    }

    @Test
    fun authorFlair() = captureAuthorFlair("post_detail_screen_author_flair", richtext = "[]", darkTheme = false)

    @Test
    fun authorFlairWithEmojiDark() =
        captureAuthorFlair(
            "post_detail_screen_author_flair_emoji_dark",
            richtext = """[{"e": "emoji", "a": ":ball:", "u": "https://emoji.redditmedia.com/ball"}, {"e": "text", "t": " Raptors"}]""",
            darkTheme = true,
        )

    // Gives the post's author a flair. The post comes before its comments in the response, so its fields come first.
    private fun captureAuthorFlair(
        name: String,
        richtext: String,
        darkTheme: Boolean,
    ) {
        fakeReddit.reddit.respond(
            POST_PATH,
            postListing("post_with_comments.json")
                .replaceFirst(""""author_flair_text": null""", """"author_flair_text": "Raptors"""")
                .replaceFirst(""""author_flair_background_color": null""", """"author_flair_background_color": "#ffd635"""")
                .replaceFirst(""""author_flair_richtext": []""", """"author_flair_richtext": $richtext"""),
        )
        composeRule.captureScreen(name, darkTheme = darkTheme) {
            PostDetailScreen(subreddit = "nba", postId = "threadpost", onBackClick = {})
        }
    }

    // The linked comment is tinted, and its parent and replies aren't.
    @Test
    fun contextLink() = captureContextLink("post_detail_screen_context_link", darkTheme = false)

    @Test
    fun contextLinkDark() = captureContextLink("post_detail_screen_context_link_dark", darkTheme = true)

    private fun captureContextLink(
        name: String,
        darkTheme: Boolean,
    ) {
        fakeReddit.reddit.respond("$POST_PATH/comment/comment12", postListing("post_with_comments.json"))
        composeRule.showScreen(darkTheme) {
            PostDetailScreen(subreddit = "nba", postId = "threadpost", commentId = "comment12", commentContext = 3, onBackClick = {})
        }
        // Makes room for the comments.
        composeRule.onNodeWithContentDescription("Collapse post body").clickWithoutRipple()
        composeRule.saveScreenshot(name)
    }

    // The placeholder of a blocked user's comment is tinted too.
    @Test
    fun contextLinkToABlockedUsersComment() {
        fakeReddit.reddit.respond("/prefs/blocked", BLOCKED_FIRST_COMMENTER)
        fakeReddit.reddit.respond("$POST_PATH/comment/comment11", postListing("post_with_comments.json"))
        loadOwnAccount(fakeReddit)
        composeRule.showScreen {
            PostDetailScreen(subreddit = "nba", postId = "threadpost", commentId = "comment11", onBackClick = {})
        }
        composeRule.onNodeWithContentDescription("Collapse post body").clickWithoutRipple()
        composeRule.saveScreenshot("post_detail_screen_context_link_blocked")
    }

    @Test
    fun replying() {
        composeRule.showScreen { PostDetailScreen(subreddit = "nba", postId = "threadpost", onBackClick = {}) }
        composeRule.onNodeWithContentDescription("Reply").clickWithoutRipple()
        composeRule.saveScreenshot("post_detail_screen_replying")
    }

    // The first comment's author is blocked, so a one-line placeholder stands in for it, above its replies.
    @Test
    fun blockedUsersComment() {
        fakeReddit.reddit.respond("/prefs/blocked", BLOCKED_FIRST_COMMENTER)
        loadOwnAccount(fakeReddit)
        composeRule.captureScreen("post_detail_screen_blocked_comment") {
            PostDetailScreen(subreddit = "nba", postId = "threadpost", onBackClick = {})
        }
    }

    @Test
    fun replyingToAComment() = captureCommentAction("Reply", "post_detail_screen_replying_to_comment", darkTheme = false)

    @Test
    fun replyingToACommentDark() = captureCommentAction("Reply", "post_detail_screen_replying_to_comment_dark", darkTheme = true)

    // Images can't be added in an edit, so the image button is grayed out.
    @Test
    fun editing() = captureCommentAction("Edit", "post_detail_screen_editing", darkTheme = false)

    @Test
    fun editingDark() = captureCommentAction("Edit", "post_detail_screen_editing_dark", darkTheme = true)

    // Replies to or edits the first comment, which gets an outline while the reply bar is open.
    private fun captureCommentAction(
        action: String,
        name: String,
        darkTheme: Boolean,
    ) {
        val ownComment = postListing("post_with_comments.json").replace(""""author": "user25"""", """"author": "$OWN_USERNAME"""")
        fakeReddit.reddit.respond(POST_PATH, ownComment)
        loadOwnAccount(fakeReddit)
        composeRule.showScreen(darkTheme) { PostDetailScreen(subreddit = "nba", postId = "threadpost", onBackClick = {}) }
        // Makes room for the comments.
        composeRule.onNodeWithContentDescription("Collapse post body").clickWithoutRipple()
        composeRule.onNodeWithText(FIRST_COMMENT, substring = true).clickWithoutRipple()
        // The post has a Reply button too, above the comment's.
        composeRule.onAllNodesWithContentDescription(action).onLast().clickWithoutRipple()
        composeRule.saveScreenshot(name)
    }
}
