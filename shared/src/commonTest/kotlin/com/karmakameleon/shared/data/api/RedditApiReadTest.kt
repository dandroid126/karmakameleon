package com.karmakameleon.shared.data.api

import com.karmakameleon.shared.domain.model.BlockedUser
import com.karmakameleon.shared.domain.model.InboxFilter
import com.karmakameleon.shared.domain.model.PostSort
import com.karmakameleon.shared.domain.model.SearchSort
import com.karmakameleon.shared.domain.model.TimeFilter
import com.karmakameleon.shared.testing.MockReddit
import com.karmakameleon.shared.testing.listingOf
import com.karmakameleon.shared.testing.query
import com.karmakameleon.shared.testing.readFixture
import com.karmakameleon.shared.testing.subredditThing
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Checks the requests [RedditApi] makes to read from Reddit, and what it makes of the answers. */
class RedditApiReadTest {
    private val reddit = MockReddit()

    // Background work (looking up whether subreddits are NSFW) waits until the test advances the scheduler.
    private fun TestScope.api(): RedditApi = reddit.api(ioDispatcher = StandardTestDispatcher(testScheduler))

    private fun assertGet(
        path: String,
        query: Map<String, String> = emptyMap(),
    ) {
        val request = reddit.request
        assertEquals(HttpMethod.Get, request.method)
        assertEquals("https://oauth.reddit.com$path", request.url.toString().substringBefore("?"))
        assertEquals(query, request.query())
        assertEquals("1", request.url.parameters["raw_json"])
        assertEquals("Bearer fake_token", request.headers[HttpHeaders.Authorization])
    }

    // ==================== Requests ====================

    @Test
    fun withoutAToken_requestsFail() =
        runTest {
            reddit.authManager.fakeAccessToken = null

            val error = assertFailsWith<IllegalStateException> { api().getPosts() }

            assertEquals("No Reddit Client ID configured. Please enter your Client ID in the Profile tab.", error.message)
            assertTrue(reddit.requests.isEmpty())
        }

    // Reddit answers an outage with an empty body or an HTML page, which isn't JSON (#87).
    @Test
    fun errorStatus_failsWithTheStatusInsteadOfAParserError() =
        runTest {
            reddit.respond("/hot", "", HttpStatusCode.ServiceUnavailable)

            val error = assertFailsWith<RedditHttpException> { api().getPosts() }

            assertEquals(HttpStatusCode.ServiceUnavailable.value, error.status)
            assertEquals("Reddit is unavailable right now. Try again later.", error.message)
        }

    @Test
    fun errorStatus_withAnHtmlPage() =
        runTest {
            reddit.respond("/r/Kotlin/about", "<html>Not found</html>", HttpStatusCode.NotFound)

            val error = assertFailsWith<RedditHttpException> { api().getSubreddit("Kotlin") }

            assertEquals(HttpStatusCode.NotFound.value, error.status)
        }

    @Test
    fun unauthorized_whenLoggedIn_asksToSignInAgain() =
        runTest {
            reddit.authManager.fakeIsLoggedIn = true
            reddit.respond("/hot", "", HttpStatusCode.Unauthorized)

            val error = assertFailsWith<RedditHttpException> { api().getPosts() }

            assertEquals("Reddit didn't accept your login. Try signing in again.", error.message)
            assertEquals("fake_token", reddit.authManager.fakeAccessToken)
        }

    // The anonymous token is kept until it expires, so a rejected one would fail every request until then.
    @Test
    fun unauthorized_whenLoggedOut_dropsTheAnonymousToken() =
        runTest {
            reddit.respond("/hot", "", HttpStatusCode.Unauthorized)

            val error = assertFailsWith<RedditHttpException> { api().getPosts() }

            assertEquals("Reddit didn't accept the request. Try again.", error.message)
            assertNull(reddit.authManager.fakeAccessToken)
        }

    // ==================== Posts ====================

    @Test
    fun getPosts_frontPage() =
        runTest {
            reddit.respond("/hot", readFixture("post_listing.json"))

            val posts = api().getPosts()

            assertGet("/hot", mapOf("limit" to "25", "sr_detail" to "true"))
            assertEquals(4, posts.items.size)
        }

    @Test
    fun getPosts_subredditWithSortTimeAndPage() =
        runTest {
            api().getPosts(subreddit = "Kotlin", sort = PostSort.TOP, time = TimeFilter.WEEK, after = "t3_abc", limit = 10)

            assertGet("/r/Kotlin/top", mapOf("limit" to "10", "after" to "t3_abc", "t" to "week", "sr_detail" to "true"))
        }

    @Test
    fun getPost() =
        runTest {
            reddit.respond("/comments/threadpost", readFixture("post_with_comments.json"))

            val post = api().getPost("threadpost")

            // Without the subreddit, which could leave out the preview.
            assertGet("/comments/threadpost", mapOf("limit" to "1", "depth" to "1"))
            assertEquals("threadpost", post?.id)
        }

    @Test
    fun getPost_nullWhenRedditReturnsNoPost() =
        runTest {
            reddit.respond("/comments/gone", "[${MockReddit.EMPTY_LISTING}]")

            assertNull(api().getPost("gone"))
        }

    @Test
    fun getPostWithComments() =
        runTest {
            reddit.respond("/r/nba/comments/threadpost", readFixture("post_with_comments.json"))

            val (post, comments) = api().getPostWithComments("nba", "threadpost")

            assertGet("/r/nba/comments/threadpost", mapOf("sort" to "confidence", "limit" to "200"))
            assertEquals("threadpost", post.id)
            assertEquals(4, comments.size)
        }

    @Test
    fun getPostWithComments_threadOfOneComment() =
        runTest {
            reddit.respond("/r/nba/comments/threadpost/comment/comment11", readFixture("post_with_comments.json"))

            api().getPostWithComments("nba", "threadpost", sort = null, limit = 50, commentId = "comment11", context = 3)

            assertGet("/r/nba/comments/threadpost/comment/comment11", mapOf("limit" to "50", "context" to "3"))
        }

    @Test
    fun getPostWithComments_threadWithoutContext() =
        runTest {
            reddit.respond("/r/nba/comments/threadpost/comment/comment11", readFixture("post_with_comments.json"))

            api().getPostWithComments("nba", "threadpost", commentId = "comment11")

            assertEquals("0", reddit.request.url.parameters["context"])
        }

    @Test
    fun getPostWithComments_postWithoutComments() =
        runTest {
            val postOnly = readFixture("post_with_comments.json").let { RedditParser.json.parseToJsonElement(it) }
            reddit.respond("/r/nba/comments/threadpost", "[${(postOnly as JsonArray)[0]}]")

            val (post, comments) = api().getPostWithComments("nba", "threadpost")

            assertEquals("threadpost", post.id)
            assertTrue(comments.isEmpty())
        }

    // ==================== Subreddits ====================

    @Test
    fun getSubreddit() =
        runTest {
            reddit.respond("/r/Kotlin/about", readFixture("subreddit_about.json"))

            val subreddit = api().getSubreddit("Kotlin")

            assertGet("/r/Kotlin/about")
            assertEquals("t5_2so2r", subreddit?.name)
        }

    @Test
    fun getSubscribedSubreddits() =
        runTest {
            reddit.respond("/subreddits/mine/subscriber", readFixture("subreddit_listing.json"))

            val subreddits = api().getSubscribedSubreddits(after = "t5_x")

            assertGet("/subreddits/mine/subscriber", mapOf("limit" to "100", "after" to "t5_x"))
            assertEquals(listOf("Home"), subreddits.items.map { it.displayName })
        }

    @Test
    fun getPopularSubreddits() =
        runTest {
            reddit.respond("/subreddits/popular", readFixture("subreddit_listing.json"))

            val subreddits = api().getPopularSubreddits()

            assertGet("/subreddits/popular", mapOf("limit" to "25"))
            assertEquals(1, subreddits.items.size)
        }

    @Test
    fun searchSubreddits() =
        runTest {
            reddit.respond(
                "/subreddits/search",
                listingOf(subredditThing("Kotlin", nsfw = false), subredditThing("KotlinNsfw", nsfw = true)),
            )

            val subreddits = api().searchSubreddits("kotlin")

            assertGet("/subreddits/search", mapOf("q" to "kotlin", "limit" to "10", "include_over_18" to "true"))
            assertEquals(listOf("Kotlin", "KotlinNsfw"), subreddits.map { it.displayName })
            // The search found subreddits, so the autocomplete isn't asked.
            assertEquals(1, reddit.requests.size)
        }

    @Test
    fun searchSubreddits_asksTheAutocompleteWhenTheSearchFindsNothing() =
        runTest {
            reddit.respond("/subreddits/search", MockReddit.EMPTY_LISTING)
            reddit.respond(
                "/api/subreddit_autocomplete_v2",
                listingOf(subredditThing("Kotlin", nsfw = false), subredditThing("KotlinNsfw", nsfw = true)),
            )

            val subreddits = api().searchSubreddits("kotlin", limit = 25, includeOver18 = false)

            val autocomplete = reddit.requests.last()
            assertEquals("/api/subreddit_autocomplete_v2", autocomplete.url.encodedPath)
            assertEquals(
                mapOf("query" to "kotlin", "limit" to "10", "include_over_18" to "false", "include_profiles" to "false"),
                autocomplete.query(),
            )
            assertEquals(listOf("Kotlin"), subreddits.map { it.displayName })
        }

    @Test
    fun searchSubreddits_withoutNsfw() =
        runTest {
            reddit.respond(
                "/subreddits/search",
                listingOf(subredditThing("Kotlin", nsfw = false), subredditThing("KotlinNsfw", nsfw = true)),
            )

            val subreddits = api().searchSubreddits("kotlin", limit = 5, includeOver18 = false)

            assertGet("/subreddits/search", mapOf("q" to "kotlin", "limit" to "5", "include_over_18" to "false"))
            assertEquals(listOf("Kotlin"), subreddits.map { it.displayName })
        }

    @Test
    fun searchSubreddits_findsNothingWhenTheAutocompleteFails() =
        runTest {
            reddit.respond("/subreddits/search", MockReddit.EMPTY_LISTING)
            reddit.respond("/api/subreddit_autocomplete_v2", "", HttpStatusCode.InternalServerError)

            assertEquals(emptyList(), api().searchSubreddits("kotlin"))
        }

    // ==================== Users ====================

    @Test
    fun getMe() =
        runTest {
            // /api/v1/me returns the user itself, not wrapped in a thing.
            val user = RedditParser.json.parseToJsonElement(readFixture("user_about.json")).jsonObject["data"]
            reddit.respond("/api/v1/me", user.toString())

            assertEquals("AutoModerator", api().getMe()?.name)
            assertGet("/api/v1/me")
        }

    @Test
    fun getMe_nullWhenNotLoggedIn() =
        runTest {
            reddit.respond("/api/v1/me", """{"message": "Forbidden", "error": 403}""", HttpStatusCode.Forbidden)

            assertNull(api().getMe())
        }

    @Test
    fun getUser() =
        runTest {
            reddit.respond("/user/AutoModerator/about", readFixture("user_about.json"))

            assertEquals("6l4z3", api().getUser("AutoModerator")?.id)
            assertGet("/user/AutoModerator/about")
        }

    @Test
    fun getTrophies() =
        runTest {
            reddit.respond("/api/v1/user/someone/trophies", readFixture("user_trophies.json"))

            assertEquals(3, api().getTrophies("someone").size)
            assertGet("/api/v1/user/someone/trophies")
        }

    @Test
    fun getAccountCreationTimes() =
        runTest {
            reddit.respond(
                "/api/user_data_by_account_ids",
                """{"t2_a": {"name": "a", "created_utc": 1664982191.0, "link_karma": 1}, "t2_b": {"name": "b"}}""",
            )

            val times = api().getAccountCreationTimes(listOf("t2_a", "t2_b", "t2_a", "t2_gone"))

            assertEquals(mapOf("t2_a" to 1664982191L), times)
            assertGet("/api/user_data_by_account_ids", mapOf("ids" to "t2_a,t2_b,t2_gone"))
        }

    @Test
    fun getAccountCreationTimes_asksForAHundredAtATime() =
        runTest {
            reddit.respond("/api/user_data_by_account_ids", "{}")

            api().getAccountCreationTimes((1..201).map { "t2_$it" })

            assertEquals(
                listOf(100, 100, 1),
                reddit.requests.map {
                    it.url.parameters["ids"]!!
                        .split(",")
                        .size
                },
            )
        }

    @Test
    fun getAccountCreationTimes_noneFoundIsEmpty() =
        runTest {
            reddit.respond("/api/user_data_by_account_ids", "", HttpStatusCode.NotFound)

            assertEquals(emptyMap(), api().getAccountCreationTimes(listOf("t2_gone")))
        }

    @Test
    fun getAccountCreationTimes_otherErrorsFail() =
        runTest {
            reddit.respond("/api/user_data_by_account_ids", "", HttpStatusCode.Forbidden)

            val error = assertFailsWith<RedditHttpException> { api().getAccountCreationTimes(listOf("t2_a")) }
            assertEquals(HttpStatusCode.Forbidden.value, error.status)
        }

    @Test
    fun getUserPosts() =
        runTest {
            reddit.respond("/user/someone/submitted", readFixture("post_listing.json"))

            val posts = api().getUserPosts("someone")

            assertGet("/user/someone/submitted", mapOf("sort" to "new", "limit" to "25", "sr_detail" to "true"))
            assertEquals(4, posts.items.size)
        }

    @Test
    fun getUserPosts_topSortHasATimeFilter() =
        runTest {
            api().getUserPosts("someone", sort = PostSort.TOP, after = "t3_a", limit = 5)

            assertGet(
                "/user/someone/submitted",
                mapOf(
                    "sort" to "top",
                    "t" to "all",
                    "limit" to "5",
                    "after" to "t3_a",
                    "sr_detail" to "true",
                ),
            )
        }

    @Test
    fun getUserComments() =
        runTest {
            reddit.respond("/user/someone/comments", readFixture("user_comments.json"))

            val comments = api().getUserComments("someone", sort = PostSort.CONTROVERSIAL, timeFilter = TimeFilter.MONTH)

            assertGet("/user/someone/comments", mapOf("sort" to "controversial", "t" to "month", "limit" to "25"))
            assertEquals(listOf("comment1"), comments.items.map { it.id })
        }

    @Test
    fun getSavedPosts() =
        runTest {
            api().getSavedPosts("someone", after = "t3_a")

            assertGet("/user/someone/saved", mapOf("type" to "links", "limit" to "25", "after" to "t3_a", "sr_detail" to "true"))
        }

    @Test
    fun getSavedComments() =
        runTest {
            reddit.respond("/user/someone/saved", readFixture("user_comments.json"))

            val comments = api().getSavedComments("someone")

            assertGet("/user/someone/saved", mapOf("type" to "comments", "limit" to "25"))
            assertEquals(1, comments.items.size)
        }

    @Test
    fun getUpvotedPosts() =
        runTest {
            api().getUpvotedPosts("someone")

            assertGet("/user/someone/upvoted", mapOf("limit" to "25", "sr_detail" to "true"))
        }

    @Test
    fun getDownvotedPosts() =
        runTest {
            api().getDownvotedPosts("someone", limit = 3)

            assertGet("/user/someone/downvoted", mapOf("limit" to "3", "sr_detail" to "true"))
        }

    // ==================== Search and inbox ====================

    @Test
    fun search_everywhere() =
        runTest {
            reddit.respond("/search", readFixture("post_listing.json"))

            val posts = api().search("contest")

            assertGet(
                "/search",
                mapOf(
                    "q" to "contest",
                    "sort" to "relevance",
                    "t" to "all",
                    "type" to "link",
                    "restrict_sr" to "false",
                    "limit" to "25",
                    "sr_detail" to "true",
                ),
            )
            assertEquals(4, posts.items.size)
        }

    @Test
    fun search_inASubreddit() =
        runTest {
            api().search("cats", subreddit = "aww", sort = SearchSort.NEW, time = TimeFilter.DAY, after = "t3_a", limit = 5)

            assertGet(
                "/r/aww/search",
                mapOf(
                    "q" to "cats",
                    "sort" to "new",
                    "t" to "day",
                    "type" to "link",
                    "restrict_sr" to "true",
                    "limit" to "5",
                    "after" to "t3_a",
                    "sr_detail" to "true",
                ),
            )
        }

    @Test
    fun getInbox() =
        runTest {
            reddit.respond("/message/unread", readFixture("message_listing.json"))

            val messages = api().getInbox(InboxFilter.UNREAD, after = "t4_a")

            assertGet("/message/unread", mapOf("limit" to "25", "after" to "t4_a"))
            assertEquals(4, messages.items.size)
        }

    @Test
    fun getInbox_everything() =
        runTest {
            api().getInbox()

            assertGet("/message/inbox", mapOf("limit" to "25"))
        }

    // ==================== Reports ====================

    @Test
    fun getReportRules() =
        runTest {
            reddit.respond("/r/androiddev/about/rules", readFixture("subreddit_rules.json"))

            val rules = api().getReportRules("androiddev")

            assertGet("/r/androiddev/about/rules")
            assertEquals("Be Respectful and Professional", rules.subredditRules.first().shortName)
            assertEquals("This is spam", rules.siteReasons.first().reasonText)
        }

    // ==================== Blocked users ====================

    @Test
    fun getBlockedUsers() =
        runTest {
            reddit.respond(
                "/prefs/blocked",
                """{"kind": "UserList", "data": {"children": [
                    {"date": 1600000000.0, "rel_id": "r9_1", "name": "troll", "id": "t2_1"},
                    {"rel_id": "r9_2", "name": "spammer", "id": "t2_2"}
                ]}}""",
            )

            val users = api().getBlockedUsers()

            assertGet("/prefs/blocked")
            assertEquals(listOf(BlockedUser("troll", 1_600_000_000), BlockedUser("spammer")), users)
        }

    @Test
    fun getBlockedUsers_inAnArray() =
        runTest {
            reddit.respond("/prefs/blocked", """[{"kind": "UserList", "data": {"children": [{"name": "troll"}, {"id": "t2_x"}]}}, 1]""")

            assertEquals(listOf(BlockedUser("troll")), api().getBlockedUsers())
        }

    @Test
    fun getBlockedUsers_none() =
        runTest {
            reddit.respond("/prefs/blocked", """{"kind": "UserList", "data": {"children": []}}""")

            assertEquals(emptyList(), api().getBlockedUsers())
        }
}
