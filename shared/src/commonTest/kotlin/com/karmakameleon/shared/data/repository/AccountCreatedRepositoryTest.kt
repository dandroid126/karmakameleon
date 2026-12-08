package com.karmakameleon.shared.data.repository

import com.karmakameleon.shared.FakeRedditApi
import com.russhwolf.settings.MapSettings
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class AccountCreatedRepositoryTest {
    private val api = FakeRedditApi().apply { accountCreationTimes = mapOf("t2_a" to 100L, "t2_b" to 200L) }
    private val settings = MapSettings()
    private var now = 1_800_000_000_000L

    private fun TestScope.repo() = AccountCreatedRepository(api, settings, this, nowMillis = { now })

    @Test
    fun request_looksUpAccountsAndPublishesWhenTheyWereMade() =
        runTest {
            val repo = repo()

            repo.request(listOf("t2_a", "t2_b", "t2_a", null, "not_an_account"))
            advanceUntilIdle()

            assertEquals(mapOf("t2_a" to 100L, "t2_b" to 200L), repo.createdUtc.value)
            assertEquals(listOf(listOf("t2_a", "t2_b")), api.accountCreationRequests)
        }

    @Test
    fun request_onlyAsksForAccountsItDoesNotKnow() =
        runTest {
            val repo = repo()

            repo.request(listOf("t2_a"))
            advanceUntilIdle()
            repo.request(listOf("t2_a", "t2_b"))
            advanceUntilIdle()

            assertEquals(listOf(listOf("t2_a"), listOf("t2_b")), api.accountCreationRequests)
        }

    @Test
    fun requestsMadeCloseTogether_areLookedUpTogether() =
        runTest {
            val repo = repo()

            repo.request(listOf("t2_a"))
            advanceTimeBy(50)
            repo.request(listOf("t2_b", "t2_a"))
            advanceUntilIdle()

            assertEquals(listOf(listOf("t2_a", "t2_b")), api.accountCreationRequests)
        }

    @Test
    fun request_withNothingToLookUpAsksNothing() =
        runTest {
            repo().request(listOf(null, "t3_post"))
            advanceUntilIdle()

            assertTrue(api.accountCreationRequests.isEmpty())
        }

    @Test
    fun theCacheIsKeptOnDisk() =
        runTest {
            repo().request(listOf("t2_a"))
            advanceUntilIdle()

            val restarted = repo()
            restarted.request(listOf("t2_a"))
            advanceUntilIdle()

            assertEquals(mapOf("t2_a" to 100L), restarted.createdUtc.value)
            assertEquals(1, api.accountCreationRequests.size)
        }

    @Test
    fun aBurstOfLookupsIsSavedOnceAfterAPause() =
        runTest {
            val repo = repo()

            repo.request(listOf("t2_a"))
            repo.request(listOf("t2_b"))
            runCurrent()
            assertFalse(settings.hasKey("accounts"))

            advanceTimeBy(BATCH_AND_SAVE_MILLIS)
            assertEquals(setOf("t2_a|100|$now", "t2_b|200|$now"), settings.getString("accounts", "").split(",").toSet())
        }

    @Test
    fun aChangeAfterASaveIsSavedToo() =
        runTest {
            val repo = repo()

            repo.request(listOf("t2_a"))
            advanceTimeBy(BATCH_AND_SAVE_MILLIS)
            repo.request(listOf("t2_b"))
            advanceTimeBy(BATCH_AND_SAVE_MILLIS)

            assertEquals(2, settings.getString("accounts", "").split(",").size)
        }

    @Test
    fun brokenSavedEntriesAreSkipped() =
        runTest {
            settings.putString("accounts", "t2_a|100|5,t2_b|200,t2_c|300|x,,t2_gone||5")

            assertEquals(mapOf("t2_a" to 100L), repo().createdUtc.value)
        }

    @Test
    fun unknownAccounts_areRememberedForAWeek() =
        runTest {
            val repo = repo()

            repo.request(listOf("t2_gone"))
            advanceUntilIdle()
            repo.request(listOf("t2_gone"))
            advanceUntilIdle()
            assertEquals(1, api.accountCreationRequests.size)
            assertEquals(emptyMap(), repo.createdUtc.value)

            now += 8 * DAY_MILLIS
            repo.request(listOf("t2_gone"))
            advanceUntilIdle()
            assertEquals(2, api.accountCreationRequests.size)
        }

    @Test
    fun afterAFailure_waitsAMinuteBeforeAskingAgain() =
        runTest {
            val repo = repo()
            api.accountCreationTimesError = IllegalStateException("HTTP 403")

            repo.request(listOf("t2_a"))
            advanceUntilIdle()
            repo.request(listOf("t2_a"))
            advanceUntilIdle()
            assertEquals(1, api.accountCreationRequests.size)

            api.accountCreationTimesError = null
            now += 61_000
            repo.request(listOf("t2_a"))
            advanceUntilIdle()
            assertEquals(2, api.accountCreationRequests.size)
            assertEquals(mapOf("t2_a" to 100L), repo.createdUtc.value)
        }

    @Test
    fun overTheLimit_dropsTheAccountsUsedLeastRecently() =
        runTest {
            val old = (0 until 10_000).map { "t2_$it" }
            api.accountCreationTimes = (old + "t2_new").associateWith { 1L }
            val repo = repo()
            repo.request(old)
            advanceUntilIdle()

            // A day later t2_0 is seen again, which keeps it.
            now += 2 * DAY_MILLIS
            repo.request(listOf("t2_0"))
            advanceUntilIdle()
            now += 1
            repo.request(listOf("t2_new"))
            advanceUntilIdle()

            val kept = repo.createdUtc.value
            assertEquals(10_000, kept.size)
            assertTrue("t2_0" in kept)
            assertTrue("t2_new" in kept)
        }

    private companion object {
        const val DAY_MILLIS = 24 * 60 * 60 * 1000L

        // Past the wait for more requests to look up together, and the wait before saving.
        const val BATCH_AND_SAVE_MILLIS = 100 + 2_000 + 1L
    }
}
