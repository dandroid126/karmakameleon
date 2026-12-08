package com.karmakameleon.android.ui.components

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import com.karmakameleon.shared.data.repository.AccountCreatedRepository
import com.karmakameleon.shared.testing.MockReddit
import com.russhwolf.settings.MapSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.asCoroutineDispatcher
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.concurrent.Executors

@RunWith(RobolectricTestRunner::class)
class CakeDayTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun show(
        cakeDays: CakeDays,
        authorFullname: String?,
    ) {
        composeRule.setContent {
            CompositionLocalProvider(LocalCakeDays provides cakeDays) { AuthorCakeDay(authorFullname) }
        }
    }

    @Test
    fun showsACakeOnTheAuthorsCakeDay() {
        show(cakeDayOf("t2_author"), "t2_author")

        composeRule.onNodeWithContentDescription("Cake day").assertExists()
    }

    @Test
    fun showsNothingForOtherAuthors() {
        show(cakeDayOf("t2_author"), "t2_someone_else")

        composeRule.onNodeWithContentDescription("Cake day").assertDoesNotExist()
    }

    // The app provides new cake days whenever an account is learned, which recomposes every username.
    @Test
    fun asksForTheAuthorsAccountOnce() {
        val requested = mutableListOf<String>()
        var cakeDays by mutableStateOf(CakeDays(request = { requested += it }))
        composeRule.setContent {
            CompositionLocalProvider(LocalCakeDays provides cakeDays) { AuthorCakeDay("t2_author") }
        }
        composeRule.waitForIdle()

        cakeDays = CakeDays(mapOf("t2_other" to 1L), request = { requested += it })
        composeRule.waitForIdle()

        assertEquals(listOf("t2_author"), requested)
    }

    @Test
    fun aDeletedAuthorAsksForNothing() {
        val requested = mutableListOf<String>()
        show(CakeDays(request = { requested += it }), null)
        composeRule.waitForIdle()

        assertEquals(emptyList<String>(), requested)
    }

    // Shows the cake for an author whose cake day it is at [now], once their account is looked up.
    private fun showProvidedCakeDay(now: () -> Long) {
        val reddit = MockReddit()
        reddit.respond("/api/user_data_by_account_ids", """{"t2_author": {"name": "author", "created_utc": 1325741068.0}}""")
        val accounts =
            AccountCreatedRepository(
                reddit.api(ioDispatcher = Executors.newSingleThreadExecutor().asCoroutineDispatcher()),
                MapSettings(),
                CoroutineScope(Executors.newSingleThreadExecutor().asCoroutineDispatcher()),
                nowMillis = now,
            )
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            ProvideCakeDays(accounts, nowMillis = now) { AuthorCakeDay("t2_author") }
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.onAllNodesWithContentDescription("Cake day").fetchSemanticsNodes().size == 1
        }
    }

    // A cached author is never looked up again, so the day has to change on its own.
    @Test
    fun provideCakeDays_movesToTheNextDayAtMidnightUtc() {
        var now = CAKE_DAY_NOW
        showProvidedCakeDay { now }

        // Noon to past midnight: 12 hours.
        now += HALF_DAY_MILLIS + 1
        composeRule.mainClock.advanceTimeBy(HALF_DAY_MILLIS + 1)

        composeRule.onNodeWithContentDescription("Cake day").assertDoesNotExist()
    }

    // A delay doesn't count the time the device sleeps: past midnight, the app may have waited only a minute.
    @Test
    fun provideCakeDays_movesToTheNextDayAMinuteAfterSleepingPastMidnight() {
        var now = CAKE_DAY_NOW
        showProvidedCakeDay { now }

        now += HALF_DAY_MILLIS + 1
        composeRule.mainClock.advanceTimeBy(61_000)

        composeRule.onNodeWithContentDescription("Cake day").assertDoesNotExist()
    }

    // The whole way: the author's account is looked up, and the cake shows once Reddit answers.
    @Test
    fun provideCakeDays_showsTheCakeOnceTheAccountIsLookedUp() {
        val reddit = MockReddit()
        reddit.respond("/api/user_data_by_account_ids", """{"t2_author": {"name": "author", "created_utc": 1325741068.0}}""")
        val accounts =
            AccountCreatedRepository(
                reddit.api(ioDispatcher = Executors.newSingleThreadExecutor().asCoroutineDispatcher()),
                MapSettings(),
                CoroutineScope(Executors.newSingleThreadExecutor().asCoroutineDispatcher()),
                nowMillis = { CAKE_DAY_NOW },
            )

        composeRule.setContent {
            ProvideCakeDays(accounts, nowMillis = { CAKE_DAY_NOW }) { AuthorCakeDay("t2_author") }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithContentDescription("Cake day").fetchSemanticsNodes().size == 1
        }
        assertEquals("t2_author", reddit.request.url.parameters["ids"])
    }

    private companion object {
        const val HALF_DAY_MILLIS = 12 * 60 * 60 * 1000L
    }
}
