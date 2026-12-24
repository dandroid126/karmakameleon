package com.karmakameleon.shared.data.api

import com.karmakameleon.shared.domain.model.ReportReason
import com.karmakameleon.shared.domain.model.SiteReason
import com.karmakameleon.shared.domain.model.SubredditRule
import com.karmakameleon.shared.testing.MockReddit
import com.karmakameleon.shared.testing.form
import io.ktor.client.request.forms.FormDataContent
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Checks the forms [RedditApi] posts to act on Reddit, and how it reads the answers. */
class RedditApiActionTest {
    private val reddit = MockReddit()

    private fun TestScope.api(): RedditApi = reddit.api(ioDispatcher = StandardTestDispatcher(testScheduler))

    private fun assertPost(
        path: String,
        form: Map<String, String>,
    ) {
        val request = reddit.request
        assertEquals(HttpMethod.Post, request.method)
        assertEquals("https://oauth.reddit.com$path", request.url.toString().substringBefore("?"))
        assertEquals("1", request.url.parameters["raw_json"])
        assertEquals(form, request.form().entries().associate { (name, values) -> name to values.single() })
        assertEquals("Bearer fake_token", request.headers[HttpHeaders.Authorization])
    }

    private val rateLimited = """{"json": {"errors": [["RATELIMIT", "Take a break for 3 minutes.", "ratelimit"]]}}"""

    // ==================== Votes, saves and hides ====================

    @Test
    fun vote() =
        runTest {
            assertTrue(api().vote("t3_abc", 1))

            assertPost("/api/vote", mapOf("id" to "t3_abc", "dir" to "1"))
        }

    @Test
    fun vote_throwsTheErrorRedditReports() =
        runTest {
            reddit.respond("/api/vote", rateLimited, HttpStatusCode.BadRequest)

            val error = assertFailsWith<RedditApiException> { api().vote("t3_abc", -1) }

            assertEquals("RATELIMIT", error.errorCode)
        }

    @Test
    fun vote_falseWhenItFailsWithoutAnError() =
        runTest {
            reddit.respond("/api/vote", "<html>Bad gateway</html>", HttpStatusCode.BadGateway)

            assertFalse(api().vote("t3_abc", 0))
        }

    @Test
    fun saveAndHide() =
        runTest {
            val api = api()
            val actions =
                mapOf<String, suspend () -> Boolean>(
                    "/api/save" to { api.save("t3_abc") },
                    "/api/unsave" to { api.unsave("t3_abc") },
                    "/api/hide" to { api.hide("t3_abc") },
                    "/api/unhide" to { api.unhide("t3_abc") },
                    "/api/del" to { api.deleteComment("t3_abc") },
                    "/api/read_message" to { api.markMessageRead("t3_abc") },
                    "/api/unread_message" to { api.markMessageUnread("t3_abc") },
                )

            actions.forEach { (path, action) ->
                reddit.requests.clear()
                assertTrue(action(), path)
                assertPost(path, mapOf("id" to "t3_abc"))
            }
        }

    @Test
    fun save_falseWhenItFails() =
        runTest {
            reddit.respond("/api/save", "", HttpStatusCode.InternalServerError)

            assertFalse(api().save("t3_abc"))
        }

    // ==================== Subreddits ====================

    @Test
    fun subscribe() =
        runTest {
            assertTrue(api().subscribe("Kotlin"))

            assertPost("/api/subscribe", mapOf("action" to "sub", "sr_name" to "Kotlin"))
        }

    @Test
    fun unsubscribe() =
        runTest {
            assertTrue(api().unsubscribe("Kotlin"))

            assertPost("/api/subscribe", mapOf("action" to "unsub", "sr_name" to "Kotlin"))
        }

    // ==================== Comments ====================

    @Test
    fun submitComment() =
        runTest {
            val comment = thing("user_comments.json", "comment1")
            reddit.respond("/api/comment", """{"json": {"errors": [], "data": {"things": [{"kind": "t1", "data": $comment}]}}}""")

            val result = api().submitComment("t1_parent", "Nice post")

            assertPost("/api/comment", mapOf("api_type" to "json", "thing_id" to "t1_parent", "text" to "Nice post"))
            assertEquals("comment1", result?.id)
        }

    @Test
    fun submitComment_throwsAnErrorReportedWithASuccessStatus() =
        runTest {
            reddit.respond("/api/comment", rateLimited)

            val error = assertFailsWith<RedditApiException> { api().submitComment("t1_parent", "Nice post") }

            assertEquals("Take a break for 3 minutes.", error.message)
        }

    @Test
    fun submitComment_nullWhenItFails() =
        runTest {
            reddit.respond("/api/comment", "", HttpStatusCode.InternalServerError)

            assertNull(api().submitComment("t1_parent", "Nice post"))
        }

    @Test
    fun editComment() =
        runTest {
            assertTrue(api().editComment("t1_abc", "Edited"))

            assertPost("/api/editusertext", mapOf("api_type" to "json", "thing_id" to "t1_abc", "text" to "Edited"))
        }

    // ==================== Messages ====================

    @Test
    fun sendMessage() =
        runTest {
            assertTrue(api().sendMessage("someone", "Hi", "Hello there"))

            assertPost("/api/compose", mapOf("api_type" to "json", "to" to "someone", "subject" to "Hi", "text" to "Hello there"))
        }

    @Test
    fun blockUser() =
        runTest {
            api().blockUser("someone")

            assertPost("/api/block_user", mapOf("name" to "someone"))
        }

    @Test
    fun blockUser_throwsTheSentenceRedditGivesOnItsOwn() =
        runTest {
            val cooldown = "You can't block someone for 24 hours after unblocking them"
            reddit.respond("/api/block_user", """{"explanation": "$cooldown", "message": "Bad Request"}""", HttpStatusCode.BadRequest)

            val error = assertFailsWith<IllegalStateException> { api().blockUser("someone") }

            // A toast fits two lines, and Reddit's sentence already says what failed.
            assertEquals(cooldown, error.message)
        }

    @Test
    fun blockUser_throwsABareStatusPhraseAfterWhatFailed() =
        runTest {
            reddit.respond("/api/block_user", """{"message": "Bad Request", "error": 400}""", HttpStatusCode.BadRequest)

            val error = assertFailsWith<IllegalStateException> { api().blockUser("someone") }

            assertEquals("Failed to block u/someone: Bad Request", error.message)
        }

    @Test
    fun blockUser_throwsAnErrorReportedWithASuccessStatus() =
        runTest {
            reddit.respond("/api/block_user", rateLimited)

            val error = assertFailsWith<RedditApiException> { api().blockUser("someone") }

            assertEquals("RATELIMIT", error.errorCode)
        }

    @Test
    fun blockUser_throwsTheStatusWhenRedditGivesNoReason() =
        runTest {
            reddit.respond("/api/block_user", "<html>Too many</html>", HttpStatusCode.TooManyRequests)

            val error = assertFailsWith<IllegalStateException> { api().blockUser("someone") }

            assertEquals("Failed to block u/someone (HTTP 429)", error.message)
        }

    @Test
    fun blockUser_forbiddenWithoutTheScope_saysToSignInAgain() =
        runTest {
            reddit.authManager.fakeScopes = setOf("read", "privatemessages")
            reddit.respond("/api/block_user", """{"message": "Forbidden", "error": 403}""", HttpStatusCode.Forbidden)

            val error = assertFailsWith<IllegalStateException> { api().blockUser("someone") }

            assertEquals("Log out and sign in again to block users", error.message)
        }

    @Test
    fun blockUser_forbiddenWithTheScope_givesRedditsReason() =
        runTest {
            reddit.authManager.fakeScopes = setOf("account")
            reddit.respond("/api/block_user", """{"message": "Forbidden", "error": 403}""", HttpStatusCode.Forbidden)

            val error = assertFailsWith<IllegalStateException> { api().blockUser("someone") }

            assertEquals("Failed to block u/someone: Forbidden", error.message)
        }

    @Test
    fun unblockUser() =
        runTest {
            api().unblockUser("someone", "t2_me")

            assertPost("/api/unfriend", mapOf("name" to "someone", "container" to "t2_me", "type" to "enemy"))
        }

    @Test
    fun unblockUser_throwsTheReasonRedditGives() =
        runTest {
            reddit.respond("/api/unfriend", """{"message": "Forbidden", "error": 403}""", HttpStatusCode.Forbidden)

            val error = assertFailsWith<IllegalStateException> { api().unblockUser("someone", "t2_me") }

            assertEquals("Failed to unblock u/someone: Forbidden", error.message)
        }

    @Test
    fun markAllMessagesRead_postsNoForm() =
        runTest {
            assertTrue(api().markAllMessagesRead())

            assertEquals(HttpMethod.Post, reddit.request.method)
            assertEquals("https://oauth.reddit.com/api/read_all_messages?raw_json=1", reddit.request.url.toString())
            assertFalse(reddit.request.body is FormDataContent)
        }

    // ==================== Submit ====================

    @Test
    fun submitPost_selfPostLeavesOutUnsetFields() =
        runTest {
            reddit.respond(
                "/api/submit",
                """{"json": {"errors": [], "data": {"url": "https://www.reddit.com/r/test/comments/abc/hi/", "name": "t3_abc"}}}""",
            )

            val name = api().submitPost("test", "Hi", "self", text = "Body")

            assertPost(
                "/api/submit",
                mapOf(
                    "api_type" to "json",
                    "sr" to "test",
                    "title" to "Hi",
                    "kind" to "self",
                    "text" to "Body",
                    "nsfw" to "false",
                    "spoiler" to "false",
                ),
            )
            assertEquals("t3_abc", name)
        }

    @Test
    fun submitPost_linkWithFlair() =
        runTest {
            api().submitPost(
                "test",
                "Look",
                "link",
                url = "https://example.com",
                nsfw = true,
                spoiler = true,
                flairId = "f1",
                flairText = "News",
            )

            assertPost(
                "/api/submit",
                mapOf(
                    "api_type" to "json",
                    "sr" to "test",
                    "title" to "Look",
                    "kind" to "link",
                    "url" to "https://example.com",
                    "nsfw" to "true",
                    "spoiler" to "true",
                    "flair_id" to "f1",
                    "flair_text" to "News",
                ),
            )
        }

    @Test
    fun submitPost_nullWhenItFails() =
        runTest {
            reddit.respond("/api/submit", "", HttpStatusCode.Forbidden)

            assertNull(api().submitPost("test", "Hi", "self"))
        }

    // ==================== Reports ====================

    private fun reportForm(vararg fields: Pair<String, String>) =
        mapOf("api_type" to "json", "thing_id" to "t3_abc", "sr_name" to "androiddev") + fields

    @Test
    fun report_forASubredditRule_sendsItsShortName() =
        runTest {
            api().report("t3_abc", "androiddev", ReportReason.Rule(SubredditRule("No spam", "Don't.", "all")))

            assertPost("/api/report", reportForm("reason" to "No spam", "rule_reason" to "No spam"))
        }

    @Test
    fun report_forARedditRule_sendsItsReasonAndWhatTheUserAdded() =
        runTest {
            val api = api()
            val reason = SiteReason("At me", "It's targeted harassment at me")

            api.report("t3_abc", "androiddev", ReportReason.Site(reason))
            assertPost("/api/report", reportForm("reason" to "site_reason_selected", "site_reason" to "It's targeted harassment at me"))

            reddit.requests.clear()
            api.report("t3_abc", "androiddev", ReportReason.Site(reason, notes = " Again ", usernames = " someone "))
            assertPost(
                "/api/report",
                reportForm(
                    "reason" to "site_reason_selected",
                    "site_reason" to "It's targeted harassment at me",
                    "custom_text" to "Again",
                    "usernames" to "someone",
                ),
            )
        }

    @Test
    fun report_forAFreeFormReason_sendsTheTextAsTheOtherReason() =
        runTest {
            api().report("t3_abc", "androiddev", ReportReason.FreeForm(" Off topic "))

            assertPost("/api/report", reportForm("reason" to "other", "other_reason" to "Off topic"))
        }

    @Test
    fun report_cutsTheReasonToRedditsLimit() =
        runTest {
            api().report("t3_abc", "androiddev", ReportReason.FreeForm("x".repeat(150)))

            assertEquals("x".repeat(100), reddit.request.form()["other_reason"])
        }

    @Test
    fun report_throwsAnErrorReportedWithASuccessStatus() =
        runTest {
            reddit.respond("/api/report", rateLimited)

            val error = assertFailsWith<RedditApiException> { api().report("t3_abc", "androiddev", ReportReason.FreeForm("Hi")) }

            assertEquals("RATELIMIT", error.errorCode)
        }

    @Test
    fun report_throwsWhenItFailsWithoutAnError() =
        runTest {
            reddit.respond("/api/report", "", HttpStatusCode.Forbidden)

            val error = assertFailsWith<IllegalStateException> { api().report("t3_abc", "androiddev", ReportReason.FreeForm("Hi")) }

            assertEquals("Report failed", error.message)
        }
}
