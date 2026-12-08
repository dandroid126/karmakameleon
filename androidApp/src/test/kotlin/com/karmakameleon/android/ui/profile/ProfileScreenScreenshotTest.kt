package com.karmakameleon.android.ui.profile

import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import com.karmakameleon.android.testing.FakeRedditRule
import com.karmakameleon.android.testing.captureScreen
import com.karmakameleon.android.testing.clickWithoutRipple
import com.karmakameleon.android.testing.saveScreenshot
import com.karmakameleon.android.testing.showScreen
import com.karmakameleon.android.ui.components.FakeImagesRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProfileScreenScreenshotTest {
    @get:Rule
    val composeRule = createComposeRule()

    @get:Rule
    val fakeImages = FakeImagesRule()

    @get:Rule
    val fakeReddit = FakeRedditRule()

    private fun showOwnProfile(darkTheme: Boolean = false) {
        fakeReddit.loggedIn = true
        respondWithProfile(fakeReddit, OWN_USERNAME)
        loadOwnAccount(fakeReddit)
        composeRule.showScreen(darkTheme) { ProfileScreen(username = OWN_USERNAME, onPostClick = { _, _ -> }, onSubredditClick = {}) }
    }

    @Test
    fun ownProfile() {
        showOwnProfile()
        composeRule.saveScreenshot("profile_screen")
    }

    @Test
    fun ownProfileDark() {
        showOwnProfile(darkTheme = true)
        composeRule.saveScreenshot("profile_screen_dark")
    }

    @Test
    fun comments() {
        showOwnProfile()
        composeRule.onNodeWithText("Comments").clickWithoutRipple()
        composeRule.saveScreenshot("profile_screen_comments")
    }

    private fun showCommentAction(description: String) {
        showOwnProfile()
        composeRule.onNodeWithText("Comments").clickWithoutRipple()
        composeRule.onNodeWithText(OWN_COMMENT, substring = true).clickWithoutRipple()
        composeRule.onNodeWithContentDescription(description).clickWithoutRipple()
    }

    @Test
    fun replying() {
        showCommentAction("Reply")
        composeRule.saveScreenshot("profile_screen_replying")
    }

    @Test
    fun editing() {
        showCommentAction("Edit")
        composeRule.saveScreenshot("profile_screen_editing")
    }

    // Your own profile with everything the About tab shows, at a fixed time, so its cake day and age stay the same.
    private fun showOwnAbout(
        darkTheme: Boolean = false,
        nowMillis: Long = FULL_PROFILE_NOW,
    ) {
        fakeReddit.loggedIn = true
        respondWithProfile(fakeReddit, OWN_USERNAME)
        loadOwnAccount(fakeReddit, fullProfile(OWN_USERNAME))
        composeRule.showScreen(darkTheme) {
            ProfileScreen(username = OWN_USERNAME, onPostClick = {
                _,
                _,
                ->
            }, onSubredditClick = {}, currentTimeMillis = { nowMillis })
        }
        composeRule.onNodeWithText("About").performScrollTo().clickWithoutRipple()
    }

    @Test
    fun about() {
        showOwnAbout()
        composeRule.saveScreenshot("profile_screen_about")
    }

    @Test
    fun aboutDark() {
        showOwnAbout(darkTheme = true)
        composeRule.saveScreenshot("profile_screen_about_dark")
    }

    // A cake next to the name on the user card, and next to the date in the Account section.
    @Test
    fun aboutOnCakeDay() {
        showOwnAbout(nowMillis = FULL_PROFILE_CAKE_DAY)
        composeRule.saveScreenshot("profile_screen_about_cake_day")
    }

    // The rest of the tab, below the profile: the account, the karma and the trophies.
    @Test
    fun aboutAccountAndTrophies() {
        showOwnAbout()
        composeRule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Inciteful Link"))
        composeRule.saveScreenshot("profile_screen_about_trophies")
    }

    @Test
    fun signIn() {
        composeRule.captureScreen("profile_screen_sign_in") { ProfileScreen(onPostClick = { _, _ -> }, onSubredditClick = {}) }
    }
}
