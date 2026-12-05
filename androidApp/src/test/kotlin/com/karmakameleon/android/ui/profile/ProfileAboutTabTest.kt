package com.karmakameleon.android.ui.profile

import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.karmakameleon.android.testing.FakeRedditRule
import com.karmakameleon.android.ui.components.FakeImagesRule
import com.karmakameleon.android.ui.theme.KarmaKameleonTheme
import io.ktor.http.HttpStatusCode
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The About tab of someone else's profile, from their /about response and their trophies (#188). */
@RunWith(RobolectricTestRunner::class)
class ProfileAboutTabTest {
    @get:Rule
    val composeRule = createComposeRule()

    @get:Rule
    val fakeImages = FakeImagesRule()

    @get:Rule
    val fakeReddit = FakeRedditRule()

    private fun showAbout(about: () -> Unit = { fakeReddit.reddit.respond("/user/someone/about", fullProfile("someone").toString()) }) {
        fakeReddit.loggedIn = true
        loadOwnAccount(fakeReddit)
        respondWithProfile(fakeReddit, "someone")
        about()
        composeRule.setContent {
            KarmaKameleonTheme(dynamicColor = false) {
                ProfileScreen(username = "someone", onPostClick = {
                    _,
                    _,
                    ->
                }, onSubredditClick = {}, currentTimeMillis = { FULL_PROFILE_NOW })
            }
        }
        composeRule.onNodeWithText("About").performClick()
    }

    private fun scrollTo(text: String) = composeRule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(text, substring = true))

    @Test
    fun showsTheProfile() {
        showAbout()
        composeRule.onNodeWithContentDescription("Banner").assertExists()
        composeRule.onNodeWithText("The Kameleon").assertExists()
        composeRule.onNodeWithText("Changes colors", substring = true).assertExists()
        composeRule.onNodeWithText("1.2K followers").assertExists()
        composeRule.onNodeWithText("NSFW profile").assertExists()
        // The full-body avatar, not the icon.
        assertEquals(true, fakeImages.requested.any { it.toString().contains("snoovatar/avatars/full.png") })
    }

    @Test
    fun showsTheAccount() {
        showAbout()
        scrollTo("Account age")
        composeRule.onNodeWithText("Jan 5, 2012").assertExists()
        composeRule.onNodeWithText("14 years").assertExists()
        composeRule.onNodeWithText("Verified").assertExists()
        composeRule.onNodeWithText("Reddit employee").assertExists()
        composeRule.onNodeWithText("Suspended").assertExists()
        // Only shown on your own profile.
        composeRule.onNodeWithText("Reddit Premium").assertDoesNotExist()
    }

    @Test
    fun showsAwardKarma() {
        showAbout()
        scrollTo("Total Karma")
        composeRule.onNodeWithText("Awarder Karma").assertExists()
        composeRule.onNodeWithText("Awardee Karma").assertExists()
    }

    @Test
    fun leavesOutAwardKarmaWithoutAny() {
        showAbout { fakeReddit.reddit.respond("/user/someone/about", userAbout("someone").toString()) }
        scrollTo("Total Karma")
        composeRule.onNodeWithText("Awardee Karma").assertDoesNotExist()
        composeRule.onNodeWithText("Awarder Karma").assertDoesNotExist()
    }

    @Test
    fun showsTheTrophies() {
        showAbout()
        scrollTo("Inciteful Link")
        composeRule.onNodeWithText("Trophies").assertExists()
        composeRule.onNodeWithText("Shared a link that sparked a discussion & more").assertExists()
    }

    @Test
    fun leavesOutTrophiesThatFailToLoad() {
        showAbout {
            fakeReddit.reddit.respond("/user/someone/about", fullProfile("someone").toString())
            fakeReddit.reddit.respond("/api/v1/user/someone/trophies", "{}", HttpStatusCode.InternalServerError)
        }
        scrollTo("Total Karma")
        composeRule.onNodeWithText("Trophies").assertDoesNotExist()
        composeRule.onNodeWithText("Verified Email").assertDoesNotExist()
    }
}
