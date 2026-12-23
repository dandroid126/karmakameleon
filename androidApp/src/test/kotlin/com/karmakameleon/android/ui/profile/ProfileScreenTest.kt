package com.karmakameleon.android.ui.profile

import android.os.Looper
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import com.karmakameleon.android.testing.FakeRedditRule
import com.karmakameleon.android.testing.assertTopIsInList
import com.karmakameleon.android.testing.lastPage
import com.karmakameleon.android.testing.postListing
import com.karmakameleon.android.testing.reversedListing
import com.karmakameleon.android.ui.block.ProvideUserBlocking
import com.karmakameleon.android.ui.components.FakeImagesRule
import com.karmakameleon.android.ui.feed.FIRST_POST_TITLE
import com.karmakameleon.android.ui.feed.LAST_POST_TITLE
import com.karmakameleon.android.ui.theme.KarmaKameleonTheme
import com.karmakameleon.shared.data.api.AuthManager
import com.karmakameleon.shared.testing.form
import com.karmakameleon.shared.testing.query
import com.karmakameleon.shared.testing.readFixture
import com.karmakameleon.shared.ui.profile.ProfileViewModel
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowToast

// The comment in user_comments.json, which its author sees on their own profile.
const val OWN_COMMENT = "Thanks for sharing this"

@RunWith(RobolectricTestRunner::class)
class ProfileScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @get:Rule
    val fakeImages = FakeImagesRule()

    @get:Rule
    val fakeReddit = FakeRedditRule()

    private val calls = mutableListOf<String>()

    private fun showProfile(
        username: String?,
        viewModel: ProfileViewModel = GlobalContext.get().get(),
    ) {
        composeRule.setContent {
            KarmaKameleonTheme(dynamicColor = false) {
                ProvideUserBlocking {
                    ProfileScreen(
                        username = username,
                        viewModel = viewModel,
                        onBackClick = { calls += "back" },
                        onPostClick = { subreddit, id -> calls += "post $subreddit $id" },
                        onSubredditClick = { calls += "subreddit $it" },
                        onCommentClick = { subreddit, post, comment -> calls += "comment $subreddit $post $comment" },
                    )
                }
            }
        }
    }

    // Whether the profile is on screen, so a test can leave it, as opening a post does, and come back to it.
    private val profileShown = mutableStateOf(true)

    // Someone else's profile, which a post opened from it covers until going back. As in the app, the view model outlives
    // the screen, and the screen's saved state is kept for when it comes back, like a back stack entry's.
    private fun showOtherProfileThatCanBeLeft() {
        fakeReddit.loggedIn = true
        loadOwnAccount(fakeReddit)
        respondWithProfile(fakeReddit, "someone")
        fakeReddit.reddit.respond("/user/someone/submitted", lastPage(postListing()))
        val viewModel: ProfileViewModel = GlobalContext.get().get()
        composeRule.setContent {
            KarmaKameleonTheme(dynamicColor = false) {
                val savedState = rememberSaveableStateHolder()
                if (profileShown.value) {
                    savedState.SaveableStateProvider("profile") {
                        ProfileScreen(
                            username = "someone",
                            viewModel = viewModel,
                            onPostClick = { _, _ -> profileShown.value = false },
                            onSubredditClick = {},
                            onCommentClick = { _, _, _ -> profileShown.value = false },
                        )
                    }
                } else {
                    Text("Post")
                }
            }
        }
    }

    private fun goBack() {
        profileShown.value = true
        composeRule.waitForIdle()
    }

    private fun showOwnProfile() {
        fakeReddit.loggedIn = true
        respondWithProfile(fakeReddit, OWN_USERNAME)
        loadOwnAccount(fakeReddit)
        showProfile(OWN_USERNAME)
    }

    // Logged in, so the screen knows the profile isn't yours.
    private fun showOtherProfile() {
        fakeReddit.loggedIn = true
        loadOwnAccount(fakeReddit)
        respondWithProfile(fakeReddit, "someone")
        showProfile("someone")
    }

    private fun requests(path: String) = fakeReddit.reddit.requests.filter { it.url.encodedPath == path }

    @Test
    fun loggedOutAsksToSignIn() {
        showProfile(username = null)
        composeRule.onNodeWithText("Access your profile, saved posts, and more").assertExists()
        composeRule.onNodeWithText("Sign In").assertIsNotEnabled()
        composeRule.onNode(hasSetTextAction() and hasText("Reddit Client ID")).performTextInput("client-id")
        composeRule.onNodeWithText("Sign In").assertIsEnabled()
    }

    // The client ID is hidden like a password, so it doesn't show up in screenshots, until it's revealed. Only the
    // laid out text is checked: the field's semantics hold the real ID either way.
    @Test
    fun clientIdIsHiddenUntilRevealed() {
        showProfile(username = null)
        val field = composeRule.onNode(hasSetTextAction() and hasText("Reddit Client ID"))
        val shownText = {
            val layouts = mutableListOf<TextLayoutResult>()
            val getLayout = field.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!
            assertTrue(getLayout(layouts))
            layouts
                .single()
                .layoutInput.text.text
        }
        field.performTextInput("client-id")
        assertEquals("•".repeat("client-id".length), shownText())
        composeRule.onNodeWithContentDescription("Show client ID").performClick()
        assertEquals("client-id", shownText())
        composeRule.onNodeWithContentDescription("Hide client ID").performClick()
        assertEquals("•".repeat("client-id".length), shownText())
    }

    private fun clientIdField() = composeRule.onNode(hasSetTextAction() and hasText("Reddit Client ID"))

    private fun clientIdInField() = clientIdField().fetchSemanticsNode().config[SemanticsProperties.EditableText].text

    private fun savedClientId() = composeRule.runOnIdle { GlobalContext.get().get<AuthManager>().getClientId() }

    @Test
    fun clientId_typed_isSaved_andTakesTheViewModelsWhenItChanges() {
        val viewModel = GlobalContext.get().get<ProfileViewModel>()
        showProfile(username = null, viewModel = viewModel)
        clientIdField().performTextInput("client-id")
        assertEquals("client-id", savedClientId())
        assertEquals("client-id", clientIdInField())

        // As when a backup is restored.
        composeRule.runOnIdle { viewModel.setClientId("restored-id") }
        assertEquals("restored-id", clientIdInField())
    }

    @Test
    fun clientId_leavesOutWhitespace_likeTheSavedOne() {
        showProfile(username = null)
        clientIdField().performTextInput(" client id\n")
        assertEquals("clientid", clientIdInField())
        assertEquals("clientid", savedClientId())
    }

    // Two edits in one frame, each given to the view model before the screen shows the next client ID: the second
    // edit equals the client ID the screen still has from before both, and it's saved all the same. Sending the
    // snapshots' changes, running the main thread and moving the clock less than a frame hands each edit to the field
    // without a frame.
    @Test
    fun clientId_editedTwiceInOneFrame_savesTheLastEdit() {
        showProfile(username = null)
        clientIdField().performTextInput("a")
        val setText = clientIdField().fetchSemanticsNode().config[SemanticsActions.SetText].action!!
        composeRule.mainClock.autoAdvance = false
        assertTrue(setText(AnnotatedString("ab")))
        Snapshot.sendApplyNotifications()
        shadowOf(Looper.getMainLooper()).idle()
        composeRule.mainClock.advanceTimeBy(1, ignoreFrameDuration = true)
        assertTrue(setText(AnnotatedString("a")))
        Snapshot.sendApplyNotifications()
        shadowOf(Looper.getMainLooper()).idle()
        composeRule.mainClock.advanceTimeBy(1, ignoreFrameDuration = true)
        composeRule.mainClock.autoAdvance = true
        assertEquals("a", clientIdInField())
        assertEquals("a", savedClientId())
    }

    @Test
    fun ownProfileHasEveryTab() {
        showOwnProfile()
        composeRule.onNodeWithText("u/$OWN_USERNAME").assertExists()
        composeRule.onNodeWithText("2.0K karma").assertExists()
        composeRule.onNodeWithText(FIRST_POST_TITLE).assertExists()
        listOf("Saved", "Upvoted", "Downvoted").forEach { composeRule.onNodeWithText(it).assertExists() }
        composeRule.onNodeWithContentDescription("Logout").assertExists()
    }

    @Test
    fun otherProfileHasPostsCommentsAndAbout() {
        showOtherProfile()
        composeRule.onNodeWithText("u/someone").assertExists()
        composeRule.onNodeWithText("Saved").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Logout").assertDoesNotExist()
        composeRule.onNodeWithText(FIRST_POST_TITLE).performClick()
        assertEquals(listOf("post pics 1x65iks"), calls)
    }

    // Someone else's profile used to treat you as logged out, which turned off voting and replying (#87).
    @Test
    fun otherProfileCanBeVotedOn() {
        showOtherProfile()
        composeRule
            .onAllNodesWithContentDescription("Upvote")
            .onFirst()
            .assertIsEnabled()
            .performClick()
        composeRule.waitForIdle()
        assertEquals("1", requests("/api/vote").single().form()["dir"])
    }

    @Test
    fun choosingSortReloadsPosts() {
        showOtherProfile()
        composeRule.onNodeWithContentDescription("Sort").performClick()
        composeRule.onNodeWithText("New").performClick()
        composeRule.waitForIdle()
        assertEquals("new", requests("/user/someone/submitted").last().query()["sort"])
    }

    // A new sort used to land on the post that was on screen, partway down the new posts (#127).
    @Test
    fun newSortStartsAtTheTop() {
        fakeReddit.loggedIn = true
        loadOwnAccount(fakeReddit)
        respondWithProfile(fakeReddit, "someone")
        val posts = lastPage(postListing())
        fakeReddit.reddit.respond("/user/someone/submitted", posts)
        showProfile("someone")
        composeRule.onNode(hasScrollToIndexAction()).performScrollToIndex(2)
        composeRule.onNodeWithText(FIRST_POST_TITLE).assertIsNotDisplayed()

        fakeReddit.reddit.respond("/user/someone/submitted", reversedListing(posts))
        composeRule.onNodeWithContentDescription("Sort").performClick()
        composeRule.onNodeWithText("New").performClick()
        composeRule.onNodeWithText(LAST_POST_TITLE).assertIsDisplayed()
    }

    @Test
    fun commentOpensInItsThread() {
        showOtherProfile()
        composeRule.onNodeWithText("Comments").performClick()
        composeRule.onNodeWithText(OWN_COMMENT, substring = true).performClick()
        composeRule.onNodeWithContentDescription("More").performClick()
        composeRule.onNodeWithText("Go to comment").performClick()
        assertEquals(listOf("comment Kotlin 1wovlgy phx2cm1"), calls)
    }

    // Going back to the profile used to load it again from the start, on the Posts tab (#188).
    @Test
    fun goingBackFromACommentLandsOnTheCommentsTab_withoutLoadingAgain() {
        showOtherProfileThatCanBeLeft()
        composeRule.onNodeWithText("Comments").performClick()
        composeRule.onNodeWithText(OWN_COMMENT, substring = true).performClick()
        composeRule.onNodeWithContentDescription("More").performClick()
        composeRule.onNodeWithText("Go to comment").performClick()
        composeRule.onNodeWithText("Post").assertExists()
        val requestCount = fakeReddit.reddit.requests.size

        goBack()

        composeRule.onNodeWithText(OWN_COMMENT, substring = true).assertIsDisplayed()
        assertEquals(requestCount, fakeReddit.reddit.requests.size)
    }

    @Test
    fun goingBackKeepsTheScrollPosition() {
        showOtherProfileThatCanBeLeft()
        composeRule.onNode(hasScrollToIndexAction()).performScrollToIndex(2)
        composeRule.onNodeWithText(FIRST_POST_TITLE).assertIsNotDisplayed()
        profileShown.value = false
        composeRule.waitForIdle()

        goBack()

        composeRule.onNodeWithText(FIRST_POST_TITLE).assertIsNotDisplayed()
        composeRule.onNode(hasScrollToIndexAction()).assertExists()
    }

    // The user card, the tabs and the sort button used to stay above the list and take a third of the screen (#188).
    @Test
    fun headerScrollsAwayWithTheList_andComesBackAtTheTop() {
        showOtherProfileThatCanBeLeft()
        val list = composeRule.onNode(hasScrollToIndexAction())
        list.performTouchInput { swipeUp() }
        list.performTouchInput { swipeUp() }
        composeRule.onNodeWithText("u/someone").assertIsNotDisplayed()
        composeRule.onNodeWithContentDescription("Sort").assertIsNotDisplayed()
        val collapsedTop = list.getBoundsInRoot().top

        // A short, slow scroll up, which doesn't fling, only scrolls the list, which isn't back at its top yet: none of
        // the header comes back.
        list.performTouchInput { swipeDown(startY = centerY, endY = centerY + 50f, durationMillis = 2_000) }
        assertEquals(collapsedTop, list.getBoundsInRoot().top)

        repeat(4) { list.performTouchInput { swipeDown() } }
        composeRule.onNodeWithText("u/someone").assertIsDisplayed()
        composeRule.onNodeWithText(FIRST_POST_TITLE).assertIsDisplayed()
    }

    @Test
    fun goingBackKeepsTheHeaderScrolledAway() {
        showOtherProfileThatCanBeLeft()
        composeRule.onNode(hasScrollToIndexAction()).performTouchInput { swipeUp() }
        composeRule.onNodeWithText("u/someone").assertIsNotDisplayed()
        profileShown.value = false
        composeRule.waitForIdle()

        goBack()

        composeRule.onNodeWithText("u/someone").assertIsNotDisplayed()
    }

    @Test
    fun switchingSavedPostsToCommentsShowsTheHeaderAgain() {
        fakeReddit.loggedIn = true
        respondWithProfile(fakeReddit, OWN_USERNAME)
        fakeReddit.reddit.respond("/user/$OWN_USERNAME/saved", lastPage(postListing()))
        loadOwnAccount(fakeReddit)
        showProfile(OWN_USERNAME)
        composeRule.onNodeWithText("Saved").performClick()
        composeRule.onNode(hasScrollToIndexAction()).performTouchInput { swipeUp() }
        composeRule.onNodeWithText("u/$OWN_USERNAME").assertIsNotDisplayed()

        composeRule.onNodeWithContentDescription("Change saved type").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNode(hasText("Comments") and hasAnyAncestor(isPopup())).performClick()

        composeRule.onNodeWithText("u/$OWN_USERNAME").assertIsDisplayed()
    }

    @Test
    fun switchingTabsShowsTheHeaderAgain() {
        showOtherProfileThatCanBeLeft()
        composeRule.onNode(hasScrollToIndexAction()).performTouchInput { swipeUp() }
        composeRule.onNodeWithText("u/someone").assertIsNotDisplayed()

        composeRule.onNodeWithText("Comments").performSemanticsAction(SemanticsActions.OnClick)

        composeRule.onNodeWithText("u/someone").assertIsDisplayed()
    }

    @Test
    fun aboutShowsKarmaAndOwnBadges() {
        showOwnProfile()
        // Your own profile has more tabs than fit, so About starts off screen.
        composeRule.onNodeWithText("About").performScrollTo().performClick()
        composeRule.onNodeWithText("Comment Karma").assertExists()
        composeRule.onNodeWithText("Reddit Premium").assertExists()
        composeRule.onNodeWithText("Moderator").assertExists()
    }

    @Test
    fun othersBadgesAreNotShown() {
        showOtherProfile()
        composeRule.onNodeWithText("About").performClick()
        composeRule.onNodeWithText("Comment Karma").assertExists()
        composeRule.onNodeWithText("Reddit Premium").assertDoesNotExist()
    }

    @Test
    fun savedCanSwitchToComments() {
        showOwnProfile()
        composeRule.onNodeWithText("Saved").performClick()
        composeRule.onNodeWithContentDescription("Change saved type").performClick()
        composeRule.onNode(hasText("Comments") and hasAnyAncestor(isPopup())).performClick()
        composeRule.waitForIdle()
        assertEquals("comments", requests("/user/$OWN_USERNAME/saved").last().query()["type"])
    }

    @Test
    fun imageButtonSaysWhyItsDisabled() {
        showOwnProfile()
        composeRule.onNodeWithText("Comments").performClick()
        composeRule.onNodeWithText(OWN_COMMENT, substring = true).performClick()
        composeRule.onNodeWithContentDescription("Reply").performClick()
        composeRule.onNodeWithContentDescription("Add image, disabled").performClick()
        assertEquals("Images can only be added when replying from the post", ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun deletingOwnCommentAsksFirst() {
        showOwnProfile()
        composeRule.onNodeWithText("Comments").performClick()
        composeRule.onNodeWithText(OWN_COMMENT, substring = true).performClick()
        composeRule.onNodeWithContentDescription("Delete").performClick()
        composeRule.onNodeWithText("Delete Comment").assertExists()
        composeRule.onNodeWithText("Delete").performClick()
        composeRule.waitForIdle()

        assertEquals("t1_phx2cm1", requests("/api/del").single().form()["id"])
        composeRule.onNodeWithText(OWN_COMMENT, substring = true).assertDoesNotExist()
    }

    // Deleting a long comment after scrolling down to its Delete button used to leave the next comments above the
    // screen (#179).
    @Test
    fun deletingTheCommentOnScreenShowsTheNextAtTheTop() {
        fakeReddit.loggedIn = true
        respondWithProfile(fakeReddit, OWN_USERNAME)
        fakeReddit.reddit.respond("/user/$OWN_USERNAME/comments", longCommentFirst())
        loadOwnAccount(fakeReddit)
        showProfile(OWN_USERNAME)
        composeRule.onNodeWithText("Comments").performClick()
        composeRule.onNodeWithText(LONG_COMMENT_START, substring = true).performClick()
        composeRule.onNodeWithContentDescription("Delete").performScrollTo().performClick()
        composeRule.onNodeWithText("Delete").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText(LONG_COMMENT_START, substring = true).assertDoesNotExist()
        composeRule.assertTopIsInList(composeRule.onNodeWithText("Short comment 1"))
    }

    @Test
    fun backGoesBack() {
        showOtherProfile()
        composeRule.onNodeWithContentDescription("Back").performClick()
        assertEquals(listOf("back"), calls)
    }

    // ==================== Blocking ====================

    // Opens the top bar's menu, the highest of the menus on screen: each post has one too.
    private fun openTopBarMenu() {
        val menus = composeRule.onAllNodesWithContentDescription("More options")
        val top =
            menus
                .fetchSemanticsNodes()
                .withIndex()
                .filter { !it.value.boundsInRoot.isEmpty }
                .minBy { it.value.boundsInRoot.top }
                .index
        menus[top].performClick()
    }

    @Test
    fun otherProfile_canBeBlockedAndUnblocked() {
        showOtherProfile()

        openTopBarMenu()
        composeRule.onNodeWithText("Block u/someone").performClick()
        composeRule.onNodeWithText("Block").performClick()
        composeRule.waitForIdle()
        assertEquals("someone", requests("/api/block_user").single().form()["name"])

        openTopBarMenu()
        composeRule.onNodeWithText("Unblock u/someone").performClick()
        composeRule.waitForIdle()
        assertEquals("someone", requests("/api/unfriend").single().form()["name"])
    }

    @Test
    fun ownProfile_hasNoBlock() {
        showOwnProfile()

        openTopBarMenu()
        composeRule.onNodeWithText("Block", substring = true).assertDoesNotExist()
    }
}

/** Answers for [username]'s profile: the user, and a page each of their posts and comments. */
fun respondWithProfile(
    fakeReddit: FakeRedditRule,
    username: String,
) {
    fakeReddit.reddit.respond("/user/$username/about", userAbout(username).toString())
    fakeReddit.reddit.respond("/user/$username/submitted", postListing())
    fakeReddit.reddit.respond("/user/$username/comments", lastPage(postListing("user_comments.json")))
    fakeReddit.reddit.respond("/api/v1/user/$username/trophies", readFixture("user_trophies.json"))
}

private const val LONG_COMMENT_START = "Long paragraph 1,"

// The comment in user_comments.json as a long one, taller than the screen, followed by short ones.
private fun longCommentFirst(): String {
    val listing = Json.parseToJsonElement(readFixture("user_comments.json")).jsonObject
    val data = listing.getValue("data").jsonObject
    val template =
        data
            .getValue("children")
            .jsonArray
            .first()
            .jsonObject

    fun comment(
        id: String,
        body: String,
    ): JsonObject {
        val fields = mapOf("id" to JsonPrimitive(id), "name" to JsonPrimitive("t1_$id"), "body" to JsonPrimitive(body))
        return JsonObject(template + ("data" to JsonObject(template.getValue("data").jsonObject + fields)))
    }
    val long = (1..40).joinToString("\n\n") { "Long paragraph $it, with enough words to wrap across the line." }
    val comments = listOf(comment("long", long)) + (1..8).map { comment("short$it", "Short comment $it") }
    return lastPage(JsonObject(listing + ("data" to JsonObject(data + ("children" to JsonArray(comments))))).toString())
}
