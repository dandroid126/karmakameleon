package com.karmakameleon.android.ui.settings

import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.performScrollToNode
import com.karmakameleon.android.testing.FakeRedditRule
import com.karmakameleon.android.testing.captureScreen
import com.karmakameleon.android.testing.saveScreenshot
import com.karmakameleon.android.testing.showScreen
import com.karmakameleon.android.ui.block.ProvideUserBlocking
import com.karmakameleon.android.ui.profile.loadOwnAccount
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SettingsScreenScreenshotTest {
    @get:Rule
    val composeRule = createComposeRule()

    @get:Rule
    val fakeReddit = FakeRedditRule()

    @Test
    fun settings() {
        composeRule.captureScreen("settings_screen") { SettingsScreen(onBackClick = {}) }
    }

    @Test
    fun settingsDark() {
        composeRule.captureScreen("settings_screen_dark", darkTheme = true) { SettingsScreen(onBackClick = {}) }
    }

    // The Reddit account section, scrolled to, with two blocked users.
    @Test
    fun redditAccount() {
        fakeReddit.loggedIn = true
        fakeReddit.reddit.respond("/prefs/blocked", BLOCKED_USERS)
        loadOwnAccount(fakeReddit)
        composeRule.showScreen { ProvideUserBlocking { SettingsScreen(onBackClick = {}) } }
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("2 users blocked on Reddit"))
        composeRule.saveScreenshot("settings_screen_reddit_account")
    }

    @Test
    fun blockedUsers() {
        fakeReddit.loggedIn = true
        fakeReddit.reddit.respond("/prefs/blocked", BLOCKED_USERS)
        loadOwnAccount(fakeReddit)
        composeRule.captureScreen("blocked_users_screen") { ProvideUserBlocking { BlockedUsersScreen(onBackClick = {}) } }
    }
}
