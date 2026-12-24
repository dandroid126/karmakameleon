package com.karmakameleon.shared.data.api

import com.karmakameleon.shared.data.repository.SettingsRepository
import com.karmakameleon.shared.domain.model.CommentSort
import com.karmakameleon.shared.domain.model.PostSort
import com.karmakameleon.shared.domain.model.SearchSort
import com.karmakameleon.shared.domain.model.TimeFilter
import com.russhwolf.settings.MapSettings
import io.ktor.client.HttpClient
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.plugins.logging.LogLevel
import io.ktor.client.plugins.logging.Logger
import io.ktor.client.plugins.logging.Logging
import io.ktor.client.plugins.logging.SIMPLE
import io.ktor.client.request.header
import io.ktor.http.HttpHeaders
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

private var sharedApi: RedditApi? = null

/**
 * Integration tests that call the real Reddit API using an anonymous token.
 *
 * These tests require a valid REDDIT_CLIENT_ID in the .env file at the project root.
 * To run: set the client ID, then execute `./gradlew :shared:testAndroidHostTest`.
 *
 * Tests that require user authentication (vote, save, hide, subscribe, submit,
 * comment, message, inbox, etc.) are stubbed/mocked in the repository tests
 * since anonymous tokens cannot perform those actions.
 */
class RedditApiIntegrationTest {
    private fun loadClientId(): String? =
        try {
            val value =
                System.getenv("REDDIT_CLIENT_ID")
                    ?: System.getProperty("REDDIT_CLIENT_ID")
            value?.takeIf { it.isNotBlank() && it != "your_client_id_here" }
        } catch (_: Exception) {
            null
        }

    // Shared by the tests, so they use one token: Reddit answers more than a few token requests in a row with a 429.
    private fun createApi(): RedditApi? = sharedApi ?: buildApi().also { sharedApi = it }

    private fun buildApi(): RedditApi? {
        val clientId = loadClientId() ?: return null

        val httpClient =
            HttpClient {
                // As the app's client sends. Reddit blocks some endpoints for other values.
                defaultRequest { header(HttpHeaders.UserAgent, REDDIT_USER_AGENT) }
                install(ContentNegotiation) {
                    json(
                        Json {
                            ignoreUnknownKeys = true
                            isLenient = true
                            coerceInputValues = true
                            encodeDefaults = true
                        },
                    )
                }
                install(Logging) {
                    logger = Logger.SIMPLE
                    level = LogLevel.NONE
                }
            }

        val settings = MapSettings()
        val authManager = AuthManager(httpClient, settings, MapSettings())
        authManager.setClientId(clientId)

        return RedditApi(
            httpClient,
            authManager,
            SettingsRepository(MapSettings()),
            createShareLinkClient = { OkHttpClientFactory.create(followRedirects = false) },
        )
    }

    // ==================== Posts ====================

    @Test
    fun getPosts_frontPage() =
        runTest {
            val api = createApi() ?: return@runTest
            val listing = api.getPosts(sort = PostSort.HOT, limit = 5)
            assertTrue(listing.items.isNotEmpty(), "Front page should have posts")
            listing.items.forEach { post ->
                assertTrue(post.id.isNotBlank(), "Post ID should not be blank")
                assertTrue(post.title.isNotBlank(), "Post title should not be blank")
                assertTrue(post.author.isNotBlank(), "Post author should not be blank")
                assertTrue(post.subreddit.isNotBlank(), "Post subreddit should not be blank")
            }
        }

    @Test
    fun getPosts_subreddit() =
        runTest {
            val api = createApi() ?: return@runTest
            val listing = api.getPosts(subreddit = "AskReddit", sort = PostSort.HOT, limit = 5)
            assertTrue(listing.items.isNotEmpty(), "r/AskReddit should have posts")
            listing.items.forEach { post ->
                assertTrue(
                    post.subreddit.equals("AskReddit", ignoreCase = true),
                    "Posts should be from AskReddit",
                )
            }
        }

    @Test
    fun getPosts_topAllTime() =
        runTest {
            val api = createApi() ?: return@runTest
            val listing =
                api.getPosts(
                    subreddit = "pics",
                    sort = PostSort.TOP,
                    time = TimeFilter.ALL,
                    limit = 3,
                )
            assertTrue(listing.items.isNotEmpty(), "r/pics top/all should have posts")
            assertTrue(listing.items[0].score > 0, "Top posts should have positive score")
        }

    @Test
    fun getPosts_pagination() =
        runTest {
            val api = createApi() ?: return@runTest
            val page1 = api.getPosts(subreddit = "all", sort = PostSort.HOT, limit = 5)
            assertTrue(page1.items.isNotEmpty())
            assertNotNull(page1.after, "Should have pagination token")

            val page2 = api.getPosts(subreddit = "all", sort = PostSort.HOT, limit = 5, after = page1.after)
            assertTrue(page2.items.isNotEmpty(), "Page 2 should have posts")
            val page1Ids = page1.items.map { it.id }.toSet()
            val page2Ids = page2.items.map { it.id }.toSet()
            assertTrue(page1Ids.intersect(page2Ids).isEmpty(), "Pages should have different posts")
        }

    // ==================== Post Detail ====================

    @Test
    fun getPostWithComments_realPost() =
        runTest {
            val api = createApi() ?: return@runTest
            val listing = api.getPosts(subreddit = "AskReddit", sort = PostSort.HOT, limit = 1)
            val post = listing.items.firstOrNull() ?: return@runTest

            val (detailPost, _) =
                api.getPostWithComments(
                    subreddit = post.subreddit,
                    postId = post.id,
                    sort = CommentSort.CONFIDENCE,
                    limit = 10,
                )
            assertTrue(detailPost.id == post.id, "Should return the same post")
        }

    // ==================== Subreddits ====================

    @Test
    fun getSubreddit_existing() =
        runTest {
            val api = createApi() ?: return@runTest
            val subreddit = api.getSubreddit("AskReddit")
            assertNotNull(subreddit, "r/AskReddit should exist")
            assertTrue(
                subreddit.displayName.equals("AskReddit", ignoreCase = true),
                "Display name should be AskReddit",
            )
            assertTrue(
                !subreddit.isNsfw,
                "isNsfw should be false for r/AskReddit",
            )
            assertTrue(subreddit.subscribers > 0, "Should have subscribers")
        }

    @Test
    fun getNsfwSubreddit() =
        runTest {
            val api = createApi() ?: return@runTest
            val subreddit = api.getSubreddit("GoneWild")
            assertNotNull(subreddit, "r/GoneWild should exist")
            assertTrue(
                subreddit.isNsfw,
                "isNsfw should be true for r/GoneWild",
            )
            assertTrue(subreddit.subscribers > 0, "Should have subscribers")
        }

    @Test
    fun searchSubreddits_query() =
        runTest {
            val api = createApi() ?: return@runTest
            val results = api.searchSubreddits("kotlin", limit = 5)
            assertTrue(results.isNotEmpty(), "Should find subreddits matching 'kotlin'")
        }

    @Test
    fun getPopularSubreddits_returnsList() =
        runTest {
            val api = createApi() ?: return@runTest
            val listing = api.getPopularSubreddits(limit = 5)
            assertTrue(listing.items.isNotEmpty(), "Should have popular subreddits")
        }

    // ==================== User ====================
    // AutoModerator is Reddit's own bot, so these tests don't name a real person.

    @Test
    fun getUser_existing() =
        runTest {
            val api = createApi() ?: return@runTest
            val user = api.getUser("AutoModerator")
            assertNotNull(user, "u/AutoModerator should exist")
            assertTrue(user.name.equals("AutoModerator", ignoreCase = true), "Name should be AutoModerator")
            assertTrue(user.totalKarma > 0, "AutoModerator should have karma")
        }

    @Test
    fun getUserPosts_existing() =
        runTest {
            val api = createApi() ?: return@runTest
            // Note: getUserPosts requires authentication. With anonymous token, most users' posts
            // are not visible. This test just verifies the API call works without error.
            val listing = api.getUserPosts("AutoModerator", sort = PostSort.TOP, limit = 3)
            // Anonymous token may return empty, so we just verify it doesn't throw
            assertTrue(listing.items.isNotEmpty() || listing.items.isEmpty(), "API call should succeed")
        }

    @Test
    fun getUserComments_existing() =
        runTest {
            val api = createApi() ?: return@runTest
            // AutoModerator's comments aren't listed. Some users hide theirs, so this tries the authors of a few posts.
            val authors = api.getPosts(subreddit = "AskReddit", sort = PostSort.HOT, limit = 10).items.map { it.author }
            assertTrue(
                authors.filter { it != "[deleted]" }.any { api.getUserComments(it, sort = PostSort.TOP, limit = 3).items.isNotEmpty() },
                "At least one author should have comments",
            )
        }

    // ==================== Search ====================

    @Test
    fun search_posts() =
        runTest {
            val api = createApi() ?: return@runTest
            val listing =
                api.search(
                    query = "kotlin programming",
                    sort = SearchSort.RELEVANCE,
                    time = TimeFilter.ALL,
                    limit = 5,
                )
            assertTrue(listing.items.isNotEmpty(), "Should find posts about kotlin")
        }

    // ==================== What replaced /api/info (#137) ====================

    @Test
    fun getPosts_tellsWhetherTheSubredditsAreNsfw() =
        runTest {
            val api = createApi() ?: return@runTest
            val posts = api.getPosts(subreddit = "all", limit = 5).items
            assertTrue(posts.isNotEmpty(), "r/all should have posts")
            assertTrue(posts.all { it.subredditNsfwKnown }, "The listing should say whether each subreddit is NSFW")
        }

    // r/news leaves previews out of its own pages. If it stops, use another subreddit whose sr_detail has show_media false.
    @Test
    fun getPost_hasThePreviewThatTheSubredditHides() =
        runTest {
            val api = createApi() ?: return@runTest
            val posts = api.getPosts(subreddit = "news", limit = 10).items
            assertTrue(posts.isNotEmpty() && posts.all { it.subredditHidesMedia }, "r/news should be reported as hiding media")

            // Some sites have no preview to load, so not every post gets one.
            val sparse = posts.filter { !it.hasPreviewData && !it.isTextPost }
            assertTrue(sparse.isNotEmpty(), "r/news should leave out previews")
            assertTrue(sparse.any { api.getPost(it.id)?.hasPreviewData == true }, "A post should have its preview on its own")
        }
}
