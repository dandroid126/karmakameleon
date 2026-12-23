package com.karmakameleon.android.testing

import com.karmakameleon.shared.data.api.AuthManager
import com.karmakameleon.shared.data.api.RedditApi
import com.karmakameleon.shared.data.api.createHttpClientWithConfig
import com.karmakameleon.shared.domain.model.InboxFilter
import com.karmakameleon.shared.domain.model.Listing
import com.karmakameleon.shared.domain.model.Message
import com.karmakameleon.shared.domain.model.MessageType
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondError
import io.ktor.client.request.forms.FormDataContent
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import java.io.IOException

// No request reaches Reddit: the fakes below answer before anything is sent.
internal fun offlineClient() = HttpClient(MockEngine { respondError(HttpStatusCode.ServiceUnavailable) })

private const val SIGN_IN_TOKEN =
    """{"access_token": "access", "token_type": "bearer", "expires_in": 86400, "refresh_token": "refresh", "scope": "*"}"""

// Reddit's token endpoint for AuthManager: it answers a sign-in's code exchange with a token, and fails every other
// grant, as offlineClient does. Configured like the app's own client, so the token is decoded the same way.
internal fun tokenClient(): HttpClient =
    createHttpClientWithConfig {
        HttpClient(
            MockEngine { request ->
                if ((request.body as? FormDataContent)?.formData?.get("grant_type") == "authorization_code") {
                    respond(SIGN_IN_TOKEN, headers = headersOf(HttpHeaders.ContentType, "application/json"))
                } else {
                    respondError(HttpStatusCode.ServiceUnavailable)
                }
            },
        )
    }

class FakeRedditApi(
    authManager: AuthManager,
) : RedditApi(offlineClient(), authManager, createShareLinkClient = ::offlineClient) {
    // Null makes the request fail, like it would without a network.
    var unreadMessages: List<Message>? = emptyList()

    // Whether Reddit has more unread messages than those, on a next page.
    var hasMoreUnread = false
    val requestedFilters = mutableListOf<InboxFilter>()

    // Each vote as "<thing ID> <direction>".
    val votes = mutableListOf<String>()

    override suspend fun getInbox(
        filter: InboxFilter,
        after: String?,
        limit: Int,
    ): Listing<Message> {
        requestedFilters += filter
        val messages = unreadMessages ?: throw IOException("offline")
        return Listing(items = messages, after = if (hasMoreUnread) messages.last().name else null, before = null, dist = messages.size)
    }

    override suspend fun vote(
        thingId: String,
        direction: Int,
    ): Boolean {
        votes += "$thingId $direction"
        return true
    }
}

fun testMessage(
    id: String,
    type: MessageType = MessageType.PRIVATE_MESSAGE,
    author: String? = "sender",
    body: String = "Message body",
    createdUtc: Long = 1_700_000_000L,
) = Message(
    id = id,
    name = "t4_$id",
    author = author,
    dest = "testuser",
    subject = "Subject",
    body = body,
    bodyHtml = "<p>$body</p>",
    created = createdUtc,
    createdUtc = createdUtc,
    isNew = true,
    wasComment = type != MessageType.PRIVATE_MESSAGE,
    context = null,
    subreddit = null,
    parentId = null,
    firstMessageName = null,
    replies = emptyList(),
    type = type,
)
