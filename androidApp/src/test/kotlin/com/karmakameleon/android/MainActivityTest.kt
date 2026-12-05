package com.karmakameleon.android

import android.content.ComponentName
import android.content.Intent
import android.content.pm.ActivityInfo
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ActivityScenario
import androidx.work.testing.WorkManagerTestInitHelper
import com.karmakameleon.android.notifications.NotificationHelper
import com.karmakameleon.android.testing.FakeRedditRule
import com.karmakameleon.android.testing.postListing
import com.karmakameleon.android.ui.components.FakeImagesRule
import com.karmakameleon.android.ui.profile.OWN_USERNAME
import com.karmakameleon.android.ui.profile.userAbout
import com.karmakameleon.shared.testing.listingOf
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class MainActivityTest {
    @get:Rule
    val composeRule = createEmptyComposeRule()

    @get:Rule
    val fakeImages = FakeImagesRule()

    @get:Rule
    val fakeReddit = FakeRedditRule()

    private val context = RuntimeEnvironment.getApplication()

    @Before
    fun setUp() {
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        fakeReddit.loggedIn = true
        fakeReddit.reddit.respond("/hot", postListing())
        fakeReddit.reddit.respond("/api/v1/me", userAbout(OWN_USERNAME).getValue("data").toString())
        fakeReddit.reddit.respond("/message/unread", listingOf())
    }

    private fun notificationIntent(flags: Int = 0) =
        Intent(context, MainActivity::class.java)
            .putExtra(NotificationHelper.EXTRA_OPEN_INBOX_UNREAD, true)
            .addFlags(flags)

    private fun assertOnInbox(expected: Boolean) {
        composeRule.waitForIdle()
        assertEquals(expected, composeRule.onAllNodes(hasText("Inbox")).fetchSemanticsNodes().isNotEmpty())
    }

    // With the default launch mode, opening the app from the launcher after a notification started it stacked a
    // second activity, and the next notification could open the inbox in the hidden one (#208).
    @Test
    fun thereIsOnlyEverOneActivity() {
        val info = context.packageManager.getActivityInfo(ComponentName(context, MainActivity::class.java), 0)

        assertEquals(ActivityInfo.LAUNCH_SINGLE_TASK, info.launchMode)
    }

    @Test
    fun notificationOpensTheInbox() {
        ActivityScenario.launch<MainActivity>(notificationIntent()).use {
            assertOnInbox(true)
        }
    }

    @Test
    fun recentsRelaunchDoesNotOpenTheInboxAgain() {
        ActivityScenario.launch<MainActivity>(notificationIntent(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)).use {
            assertOnInbox(false)
            composeRule.onNodeWithText("Feed").assertExists()
        }
    }

    @Test
    fun recreatingTheActivityDoesNotOpenTheInboxAgain() {
        ActivityScenario.launch<MainActivity>(notificationIntent()).use { scenario ->
            assertOnInbox(true)
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            assertOnInbox(false)

            scenario.recreate()

            assertOnInbox(false)
        }
    }
}
