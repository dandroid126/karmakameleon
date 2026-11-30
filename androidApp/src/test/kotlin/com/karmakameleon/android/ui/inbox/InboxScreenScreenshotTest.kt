package com.karmakameleon.android.ui.inbox

import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import com.karmakameleon.android.testing.FakeRedditRule
import com.karmakameleon.android.testing.captureScreen
import com.karmakameleon.android.testing.clickWithoutRipple
import com.karmakameleon.android.testing.saveScreenshot
import com.karmakameleon.android.testing.showScreen
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class InboxScreenScreenshotTest {
    @get:Rule
    val composeRule = createComposeRule()

    @get:Rule
    val fakeReddit = FakeRedditRule()

    @Test
    fun inbox() {
        fakeReddit.loggedIn = true
        fakeReddit.reddit.respond("/message/inbox", messageListing())
        composeRule.captureScreen("inbox_screen") { InboxScreen() }
    }

    @Test
    fun inboxDark() {
        fakeReddit.loggedIn = true
        fakeReddit.reddit.respond("/message/inbox", messageListing())
        composeRule.captureScreen("inbox_screen_dark", darkTheme = true) { InboxScreen() }
    }

    @Test
    fun replying() {
        fakeReddit.loggedIn = true
        fakeReddit.reddit.respond("/message/inbox", messageListing())
        composeRule.showScreen { InboxScreen() }
        composeRule.onNode(hasClickAction() and hasAnyDescendant(hasText(FIRST_MESSAGE)), useUnmergedTree = true).clickWithoutRipple()
        composeRule.onNodeWithContentDescription("Reply").clickWithoutRipple()
        composeRule.saveScreenshot("inbox_screen_replying")
    }

    @Test
    fun loggedOut() {
        composeRule.captureScreen("inbox_screen_logged_out") { InboxScreen() }
    }
}
