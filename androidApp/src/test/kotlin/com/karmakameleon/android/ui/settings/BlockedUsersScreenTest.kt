package com.karmakameleon.android.ui.settings

import android.os.Looper
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.karmakameleon.android.testing.FakeRedditRule
import com.karmakameleon.android.ui.block.ProvideUserBlocking
import com.karmakameleon.android.ui.profile.loadOwnAccount
import com.karmakameleon.android.ui.theme.KarmaKameleonTheme
import com.karmakameleon.shared.data.repository.BlockedUsersRepository
import com.karmakameleon.shared.testing.form
import io.ktor.http.HttpStatusCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class BlockedUsersScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @get:Rule
    val fakeReddit = FakeRedditRule()

    private var backClicks = 0

    private fun showBlockedUsers(
        blocked: String,
        status: HttpStatusCode = HttpStatusCode.OK,
    ) {
        fakeReddit.loggedIn = true
        fakeReddit.reddit.respond("/prefs/blocked", blocked, status)
        loadOwnAccount(fakeReddit)
        composeRule.setContent {
            KarmaKameleonTheme(dynamicColor = false) {
                ProvideUserBlocking { BlockedUsersScreen(onBackClick = { backClicks++ }) }
            }
        }
    }

    private fun blockedListRequests() = fakeReddit.reddit.requests.count { it.url.encodedPath == "/prefs/blocked" }

    @Test
    fun showsTheMostRecentlyBlockedFirst() {
        showBlockedUsers(BLOCKED_USERS)

        val troll =
            composeRule
                .onNodeWithText("u/troll")
                .fetchSemanticsNode()
                .boundsInRoot.top
        val spammer =
            composeRule
                .onNodeWithText("u/spammer")
                .fetchSemanticsNode()
                .boundsInRoot.top
        // spammer was blocked a second after troll.
        assertTrue(spammer < troll)
    }

    @Test
    fun opening_loadsTheListAgain() {
        showBlockedUsers(BLOCKED_USERS)

        // Once when the account loaded, and again when the screen opened.
        assertEquals(2, blockedListRequests())
    }

    @Test
    fun unblock_sendsItAndTakesThemOut() {
        showBlockedUsers(BLOCKED_USERS)

        composeRule.onAllNodesWithText("Unblock")[0].performClick()
        composeRule.waitForIdle()

        val unblock = fakeReddit.reddit.requests.single { it.url.encodedPath == "/api/unfriend" }
        assertEquals("spammer", unblock.form()["name"])
        composeRule.onNodeWithText("u/spammer").assertDoesNotExist()
        composeRule.onNodeWithText("u/troll").assertExists()
    }

    @Test
    fun none() {
        showBlockedUsers("""{"kind": "UserList", "data": {"children": []}}""")

        composeRule.onNodeWithText("No blocked users").assertExists()
    }

    @Test
    fun failedToLoad_canRetry() {
        showBlockedUsers("", HttpStatusCode.ServiceUnavailable)

        fakeReddit.reddit.respond("/prefs/blocked", BLOCKED_USERS)
        composeRule.onNodeWithText("Retry").performClick()

        composeRule.onNodeWithText("u/troll").assertExists()
    }

    @Test
    fun failedReload_keepsTheListAndSaysSo() {
        fakeReddit.loggedIn = true
        fakeReddit.reddit.respond("/prefs/blocked", BLOCKED_USERS)
        loadOwnAccount(fakeReddit)
        // Koin makes the repository when it's first asked for, which the app does at startup; it then loads the list.
        GlobalContext.get().get<BlockedUsersRepository>()
        shadowOf(Looper.getMainLooper()).idle()
        // The reload when the screen opens fails.
        fakeReddit.reddit.respond("/prefs/blocked", "", HttpStatusCode.ServiceUnavailable)
        composeRule.setContent {
            KarmaKameleonTheme(dynamicColor = false) {
                ProvideUserBlocking { BlockedUsersScreen(onBackClick = {}) }
            }
        }

        composeRule.onNodeWithText("Couldn't refresh", substring = true).assertExists()
        composeRule.onNodeWithText("u/troll").assertExists()
        fakeReddit.reddit.respond("/prefs/blocked", BLOCKED_USERS)
        composeRule.onNodeWithText("Retry").performClick()
        composeRule.onNodeWithText("Couldn't refresh", substring = true).assertDoesNotExist()
    }

    @Test
    fun backGoesBack() {
        showBlockedUsers(BLOCKED_USERS)

        composeRule.onNodeWithContentDescription("Back").performClick()

        assertEquals(1, backClicks)
    }
}
