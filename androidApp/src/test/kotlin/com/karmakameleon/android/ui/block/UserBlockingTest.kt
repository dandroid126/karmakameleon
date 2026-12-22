package com.karmakameleon.android.ui.block

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.karmakameleon.android.testing.FakeRedditRule
import com.karmakameleon.android.ui.profile.OWN_USERNAME
import com.karmakameleon.android.ui.profile.loadOwnAccount
import com.karmakameleon.android.ui.theme.KarmaKameleonTheme
import com.karmakameleon.shared.testing.form
import io.ktor.http.HttpStatusCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowToast

@RunWith(RobolectricTestRunner::class)
class UserBlockingTest {
    @get:Rule
    val composeRule = createComposeRule()

    @get:Rule
    val fakeReddit = FakeRedditRule()

    private val menuDone = mutableListOf<String>()

    private fun logIn(blocked: String = """{"kind": "UserList", "data": {"children": []}}""") {
        fakeReddit.loggedIn = true
        fakeReddit.reddit.respond("/prefs/blocked", blocked)
        loadOwnAccount(fakeReddit)
    }

    private fun showMenuItems(vararg usernames: String?) {
        composeRule.setContent {
            KarmaKameleonTheme(dynamicColor = false) {
                ProvideUserBlocking {
                    Column { usernames.forEach { BlockUserMenuItem(it, onDone = { menuDone += it.toString() }) } }
                }
            }
        }
    }

    // The forms posted to [path], one per request.
    private fun formsPostedTo(path: String): List<Map<String, String>> =
        fakeReddit.reddit.requests
            .filter { it.url.encodedPath == path }
            .map { request -> request.form().entries().associate { (name, values) -> name to values.single() } }

    @Test
    fun block_asksFirstThenBlocksAndOffersUnblock() {
        logIn()
        showMenuItems("troll")

        composeRule.onNodeWithText("Block u/troll").performClick()
        assertEquals(listOf("troll"), menuDone)
        assertTrue(formsPostedTo("/api/block_user").isEmpty())
        composeRule.onNodeWithText("Block").performClick()
        composeRule.waitForIdle()

        assertEquals(listOf(mapOf("name" to "troll")), formsPostedTo("/api/block_user"))
        assertEquals("Blocked u/troll", ShadowToast.getTextOfLatestToast())
        composeRule.onNodeWithText("Unblock u/troll").assertExists()
    }

    @Test
    fun block_canBeCancelled() {
        logIn()
        showMenuItems("troll")

        composeRule.onNodeWithText("Block u/troll").performClick()
        composeRule.onNodeWithText("Cancel").performClick()

        assertTrue(formsPostedTo("/api/block_user").isEmpty())
        composeRule.onNodeWithText("Block u/troll?").assertDoesNotExist()
    }

    @Test
    fun block_refused_keepsOfferingBlock() {
        logIn()
        fakeReddit.reddit.respond("/api/block_user", """{"explanation": "Try again later"}""", HttpStatusCode.BadRequest)
        showMenuItems("troll")

        composeRule.onNodeWithText("Block u/troll").performClick()
        composeRule.onNodeWithText("Block").performClick()

        composeRule.onNodeWithText("Block u/troll").assertExists()
    }

    @Test
    fun unblock_sendsTheAccountAndOffersBlockAgain() {
        logIn(blocked = """{"kind": "UserList", "data": {"children": [{"name": "troll", "date": 1600000000.0}]}}""")
        showMenuItems("troll")

        composeRule.onNodeWithText("Unblock u/troll").performClick()
        composeRule.waitForIdle()

        assertEquals(listOf(mapOf("name" to "troll", "container" to "t2_6l4z3", "type" to "enemy")), formsPostedTo("/api/unfriend"))
        assertEquals("Unblocked u/troll", ShadowToast.getTextOfLatestToast())
        composeRule.onNodeWithText("Block u/troll").assertExists()
    }

    @Test
    fun noItem_forTheAccountItselfDeletedUsersOrNobody() {
        logIn()
        showMenuItems(OWN_USERNAME, OWN_USERNAME.uppercase(), "[deleted]", null)

        composeRule.onNodeWithText("Block", substring = true).assertDoesNotExist()
    }

    @Test
    fun noItem_whenLoggedOut() {
        showMenuItems("troll")

        composeRule.onNodeWithText("Block u/troll").assertDoesNotExist()
    }
}
