package com.karmakameleon.shared.data.repository

import com.karmakameleon.shared.FakeRedditApi
import com.karmakameleon.shared.createTestListing
import com.karmakameleon.shared.createTestSubreddit
import com.karmakameleon.shared.domain.model.ReportRules
import com.karmakameleon.shared.domain.model.SiteReason
import com.russhwolf.settings.MapSettings
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SubredditRepositoryTest {
    private fun createRepo(api: FakeRedditApi = FakeRedditApi()): Pair<SubredditRepository, FakeRedditApi> {
        val settingsRepo = SettingsRepository(MapSettings())
        return SubredditRepository(api, settingsRepo) to api
    }

    // ==================== getSubreddit ====================

    @Test
    fun getSubreddit_returnsSuccess() =
        runTest {
            val (repo, api) = createRepo()
            val sub = createTestSubreddit(displayName = "kotlin")
            api.subredditResult = sub

            val result = repo.getSubreddit("kotlin")
            assertTrue(result.isSuccess)
            assertEquals("kotlin", result.getOrThrow().displayName)
        }

    @Test
    fun getSubreddit_cachesResult() =
        runTest {
            val (repo, api) = createRepo()
            val sub = createTestSubreddit(displayName = "kotlin")
            api.subredditResult = sub

            repo.getSubreddit("kotlin")
            // Second call should use cache
            api.subredditResult = null
            val result = repo.getSubreddit("kotlin")
            assertTrue(result.isSuccess)
            assertEquals("kotlin", result.getOrThrow().displayName)
        }

    @Test
    fun getSubreddit_cacheIsCaseInsensitive() =
        runTest {
            val (repo, api) = createRepo()
            val sub = createTestSubreddit(displayName = "Kotlin")
            api.subredditResult = sub

            repo.getSubreddit("Kotlin")
            api.subredditResult = null
            val result = repo.getSubreddit("kotlin")
            assertTrue(result.isSuccess)
        }

    @Test
    fun getSubreddit_returnsFailureWhenNotFound() =
        runTest {
            val (repo, api) = createRepo()
            api.subredditResult = null

            val result = repo.getSubreddit("nonexistent")
            assertTrue(result.isFailure)
        }

    @Test
    fun getSubreddit_returnsFailureOnException() =
        runTest {
            val (repo, api) = createRepo()
            api.shouldThrow = Exception("Network error")

            val result = repo.getSubreddit("kotlin")
            assertTrue(result.isFailure)
        }

    // ==================== loadSubscribedSubreddits ====================

    @Test
    fun loadSubscribedSubreddits_returnsSuccess() =
        runTest {
            val (repo, api) = createRepo()
            val subs =
                listOf(
                    createTestSubreddit(displayName = "beta"),
                    createTestSubreddit(displayName = "alpha"),
                )
            api.subscribedSubredditsResult = createTestListing(items = subs)

            val result = repo.loadSubscribedSubreddits()
            assertTrue(result.isSuccess)
            // Should be sorted alphabetically
            assertEquals("alpha", result.getOrThrow()[0].displayName)
            assertEquals("beta", result.getOrThrow()[1].displayName)
        }

    @Test
    fun loadSubscribedSubreddits_updatesStateFlow() =
        runTest {
            val (repo, api) = createRepo()
            val subs = listOf(createTestSubreddit(displayName = "testsub"))
            api.subscribedSubredditsResult = createTestListing(items = subs)

            repo.loadSubscribedSubreddits()
            assertEquals(1, repo.subscribedSubreddits.value.size)
        }

    @Test
    fun loadSubscribedSubreddits_returnsFailureOnError() =
        runTest {
            val (repo, api) = createRepo()
            api.shouldThrow = Exception("Network error")

            val result = repo.loadSubscribedSubreddits()
            assertTrue(result.isFailure)
        }

    // ==================== subscribe ====================

    @Test
    fun subscribe_subscribesToUnsubscribed() =
        runTest {
            val (repo, api) = createRepo()
            val sub = createTestSubreddit(displayName = "kotlin", isSubscribed = false)
            api.subscribeResult = true

            val result = repo.subscribe(sub)
            assertTrue(result.isSuccess)
            assertTrue(result.getOrThrow().isSubscribed)
        }

    @Test
    fun subscribe_unsubscribesFromSubscribed() =
        runTest {
            val (repo, api) = createRepo()
            val sub = createTestSubreddit(displayName = "kotlin", isSubscribed = true)
            api.unsubscribeResult = true

            val result = repo.subscribe(sub)
            assertTrue(result.isSuccess)
            assertFalse(result.getOrThrow().isSubscribed)
        }

    @Test
    fun subscribe_failureReturnsError() =
        runTest {
            val (repo, api) = createRepo()
            val sub = createTestSubreddit(displayName = "kotlin", isSubscribed = false)
            api.subscribeResult = false

            val result = repo.subscribe(sub)
            assertTrue(result.isFailure)
        }

    @Test
    fun subscribe_addsToSubscribedList() =
        runTest {
            val (repo, api) = createRepo()
            val sub = createTestSubreddit(id = "s1", displayName = "kotlin", isSubscribed = false)
            api.subscribeResult = true

            repo.subscribe(sub)
            assertTrue(repo.subscribedSubreddits.value.any { it.displayName == "kotlin" })
        }

    @Test
    fun subscribe_removesFromSubscribedList() =
        runTest {
            val (repo, api) = createRepo()
            // First load subscribed
            val sub = createTestSubreddit(id = "s1", displayName = "kotlin", isSubscribed = true)
            api.subscribedSubredditsResult = createTestListing(items = listOf(sub))
            repo.loadSubscribedSubreddits()

            api.unsubscribeResult = true
            repo.subscribe(sub)
            assertFalse(repo.subscribedSubreddits.value.any { it.id == "s1" })
        }

    // ==================== searchSubreddits ====================

    @Test
    fun searchSubreddits_returnsResults() =
        runTest {
            val (repo, api) = createRepo()
            api.searchSubredditsResult =
                listOf(
                    createTestSubreddit(displayName = "kotlin"),
                    createTestSubreddit(displayName = "kotlindev"),
                )

            val result = repo.searchSubreddits("kotlin")
            assertTrue(result.isSuccess)
            assertEquals(2, result.getOrThrow().size)
        }

    @Test
    fun searchSubreddits_listsSubscriptionsFirstInRedditsOrder() =
        runTest {
            val (repo, api) = createRepo()
            api.searchSubredditsResult =
                listOf(
                    createTestSubreddit(id = "a", displayName = "kotlin"),
                    createTestSubreddit(id = "b", displayName = "KotlinAndroid", isSubscribed = true),
                    createTestSubreddit(id = "c", displayName = "androiddev"),
                    createTestSubreddit(id = "d", displayName = "KotlinMultiplatform", isSubscribed = true),
                )

            val result = repo.searchSubreddits("kotlin").getOrThrow()
            assertEquals(listOf("b", "d", "a", "c"), result.map { it.id })
        }

    @Test
    fun searchSubreddits_countsLocalSubscriptions() =
        runTest {
            val (repo, api) = createRepo()
            api.subscribedSubredditsResult = createTestListing(items = listOf(createTestSubreddit(id = "c", displayName = "AndroidDev")))
            repo.loadSubscribedSubreddits()
            api.searchSubredditsResult =
                listOf(
                    createTestSubreddit(id = "a", displayName = "kotlin"),
                    createTestSubreddit(id = "c", displayName = "androiddev"),
                )

            val result = repo.searchSubreddits("kotlin").getOrThrow()
            assertEquals(listOf("c", "a"), result.map { it.id })
        }

    @Test
    fun searchSubreddits_returnsFailureOnError() =
        runTest {
            val (repo, api) = createRepo()
            api.shouldThrow = Exception("Search failed")

            val result = repo.searchSubreddits("kotlin")
            assertTrue(result.isFailure)
        }

    // ==================== getPopularSubreddits ====================

    @Test
    fun getPopularSubreddits_returnsResults() =
        runTest {
            val (repo, api) = createRepo()
            api.popularSubredditsResult =
                createTestListing(
                    items = listOf(createTestSubreddit(displayName = "popular1")),
                )

            val result = repo.getPopularSubreddits()
            assertTrue(result.isSuccess)
            assertEquals(1, result.getOrThrow().items.size)
        }

    // ==================== getCachedSubreddit ====================

    @Test
    fun getCachedSubreddit_returnsNullWhenNotCached() {
        val (repo, _) = createRepo()
        assertNull(repo.getCachedSubreddit("nonexistent"))
    }

    @Test
    fun getCachedSubreddit_returnsCachedValue() =
        runTest {
            val (repo, api) = createRepo()
            val sub = createTestSubreddit(displayName = "kotlin")
            api.subredditResult = sub
            repo.getSubreddit("kotlin")

            val cached = repo.getCachedSubreddit("kotlin")
            assertEquals("kotlin", cached?.displayName)
        }

    @Test
    fun sortedSubscribedSubreddits_putsFavoritesFirstThenSortsByName() =
        runTest {
            val api = FakeRedditApi()
            val settingsRepo = SettingsRepository(MapSettings())
            val repo = SubredditRepository(api, settingsRepo)
            api.subscribedSubredditsResult =
                createTestListing(items = listOf("kotlin", "Android", "pics", "Zig").map { createTestSubreddit(displayName = it) })
            repo.loadSubscribedSubreddits()
            settingsRepo.toggleFavoriteSubreddit("Zig")
            settingsRepo.toggleFavoriteSubreddit("pics")

            val sorted = repo.sortedSubscribedSubreddits.first()

            assertEquals(listOf("pics", "Zig", "Android", "kotlin"), sorted.map { it.displayName })
        }

    // ==================== getReportRules ====================

    @Test
    fun getReportRules_loadsOncePerSubreddit() =
        runTest {
            val (repo, api) = createRepo()
            val rules = ReportRules(emptyList(), listOf(SiteReason("Spam", "Spam")))
            api.reportRulesResult = rules

            assertEquals(rules, repo.getReportRules("Kotlin").getOrThrow())
            assertEquals(rules, repo.getReportRules("kotlin").getOrThrow())

            assertEquals(listOf("Kotlin"), api.reportRulesRequests)
        }

    @Test
    fun getReportRules_triesAgainAfterAFailure() =
        runTest {
            val (repo, api) = createRepo()
            api.shouldThrow = IllegalStateException("Offline")

            assertEquals("Offline", repo.getReportRules("kotlin").exceptionOrNull()?.message)
            api.shouldThrow = null
            assertTrue(repo.getReportRules("kotlin").isSuccess)

            assertEquals(listOf("kotlin", "kotlin"), api.reportRulesRequests)
        }
}
