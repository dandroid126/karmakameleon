package com.karmakameleon.shared.data.api

import com.karmakameleon.shared.data.api.dto.AccountDataDto
import com.karmakameleon.shared.data.api.dto.ListingData
import com.karmakameleon.shared.data.api.dto.RedditResponse
import com.karmakameleon.shared.data.api.dto.ReportRulesDto
import com.karmakameleon.shared.data.api.dto.SubredditDto
import com.karmakameleon.shared.data.api.dto.TrophyListDto
import com.karmakameleon.shared.data.api.dto.UserDto
import com.karmakameleon.shared.data.repository.SettingsRepository
import com.karmakameleon.shared.domain.model.BlockedUser
import com.karmakameleon.shared.domain.model.Comment
import com.karmakameleon.shared.domain.model.CommentSort
import com.karmakameleon.shared.domain.model.InboxFilter
import com.karmakameleon.shared.domain.model.Listing
import com.karmakameleon.shared.domain.model.Message
import com.karmakameleon.shared.domain.model.MoreComments
import com.karmakameleon.shared.domain.model.Post
import com.karmakameleon.shared.domain.model.PostSort
import com.karmakameleon.shared.domain.model.ReportReason
import com.karmakameleon.shared.domain.model.ReportRules
import com.karmakameleon.shared.domain.model.SearchSort
import com.karmakameleon.shared.domain.model.Subreddit
import com.karmakameleon.shared.domain.model.TimeFilter
import com.karmakameleon.shared.domain.model.Trophy
import com.karmakameleon.shared.domain.model.User
import com.karmakameleon.shared.util.RedditLink
import com.karmakameleon.shared.util.parseRedditLink
import com.karmakameleon.shared.util.runSuspendCatching
import io.github.aakira.napier.Napier
import io.ktor.client.HttpClient
import io.ktor.client.plugins.timeout
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.forms.FormDataContent
import io.ktor.client.request.forms.formData
import io.ktor.client.request.forms.submitFormWithBinaryData
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.request.url
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.Parameters
import io.ktor.http.isSuccess
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

open class RedditApi(
    private val httpClient: HttpClient,
    private val authManager: AuthManager,
    private val settingsRepository: SettingsRepository? = null,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    // Where comments are read, which parses their text: off the main thread, which a long thread would hold up.
    private val parseDispatcher: CoroutineDispatcher = Dispatchers.Default,
    // Share links are resolved by reading where they redirect to, so this client doesn't follow redirects.
    createShareLinkClient: () -> HttpClient,
) {
    private val apiScope = CoroutineScope(ioDispatcher + SupervisorJob())

    private val shareLinkClient by lazy(createShareLinkClient)

    private val json = RedditParser.json

    private val parser = RedditParser(settingsRepository)

    companion object {
        const val BASE_URL = "https://oauth.reddit.com"
        const val WWW_URL = "https://www.reddit.com"
        private const val PROFILE_SUBREDDIT_PREFIX = "u_"

        // The OAuth scope /api/block_user needs.
        private const val BLOCK_SCOPE = "account"
        const val AUTH_URL = "https://www.reddit.com/api/v1"

        private const val UPLOAD_TIMEOUT_MILLIS = 5 * 60 * 1000L

        // Reddit's /api/info returns at most 100 items per request.
        private const val MAX_SUBREDDITS_PER_INFO_REQUEST = 100

        // Reddit doesn't document a limit for /api/user_data_by_account_ids. PRAW sends 100 per request.
        private const val MAX_ACCOUNTS_PER_REQUEST = 100

        // The most results the subreddit autocomplete gives.
        private const val AUTOCOMPLETE_LIMIT = 10
    }

    private suspend fun authenticatedRequest(block: HttpRequestBuilder.() -> Unit): HttpResponse {
        val token =
            authManager.getAccessToken()
                ?: error("No Reddit Client ID configured. Please enter your Client ID in the Profile tab.")
        return httpClient.request {
            block()
            header(HttpHeaders.Authorization, "Bearer $token")
        }
    }

    // GETs an API path and decodes the response. raw_json=1 stops Reddit from HTML-escaping the text. An error status
    // throws RedditHttpException, since its body is empty or an HTML page that would only give a JSON parser error.
    private suspend inline fun <reified T> getJson(
        path: String,
        crossinline params: HttpRequestBuilder.() -> Unit = {},
    ): T {
        val response =
            authenticatedRequest {
                method = HttpMethod.Get
                url("$BASE_URL$path")
                params()
                parameter("raw_json", 1)
            }
        val body = response.bodyAsText() // Always read the body, which releases the connection.
        if (!response.status.isSuccess()) {
            Napier.w("GET $path failed with HTTP ${response.status.value}")
            val isLoggedIn = authManager.isLoggedIn()
            // The anonymous token is kept until it expires, so drop one Reddit rejected and let the next request get a new one.
            if (response.status == HttpStatusCode.Unauthorized && !isLoggedIn) authManager.clearToken()
            throw RedditHttpException(response.status.value, isLoggedIn)
        }
        return json.decodeFromString<T>(body)
    }

    private suspend fun getListing(
        path: String,
        params: HttpRequestBuilder.() -> Unit = {},
    ): ListingData = getJson<RedditResponse<ListingData>>(path, params).data

    private class FormResponse(
        val isSuccess: Boolean,
        val body: String,
        val status: Int,
    )

    // Throws why Reddit refused the request, if it did: the error in the body, which Reddit can send with a success
    // status too, or else the reason it gave with an error status. Errors show in a toast, which fits two lines, so a
    // sentence of Reddit's, which already says what failed, shows on its own. A bare status phrase like "Forbidden"
    // says nothing alone, so it comes after [failure].
    private fun FormResponse.checkAccepted(failure: String) {
        parser.parseApiErrors(body)?.let { throw it }
        if (!isSuccess) {
            val reason = parser.refusalReason(body)
            val statusPhrase = HttpStatusCode.fromValue(status).description
            error(
                when {
                    reason == null -> "$failure (HTTP $status)"
                    reason.equals(statusPhrase, ignoreCase = true) -> "$failure: $reason"
                    else -> reason
                },
            )
        }
    }

    // POSTs a form to an API path, leaving out fields whose value is null. The body is always read, which releases
    // the connection. raw_json=1 stops Reddit from HTML-escaping the text in the response, like a new comment's body.
    private suspend fun postForm(
        path: String,
        vararg fields: Pair<String, String?>,
    ): FormResponse {
        val response =
            authenticatedRequest {
                method = HttpMethod.Post
                url("$BASE_URL$path")
                parameter("raw_json", 1)
                if (fields.isNotEmpty()) {
                    setBody(FormDataContent(Parameters.build { fields.forEach { (name, value) -> value?.let { append(name, it) } } }))
                }
            }
        val body = response.bodyAsText()
        return FormResponse(response.status.isSuccess(), body, response.status.value)
    }

    private fun HttpRequestBuilder.page(
        after: String?,
        limit: Int,
    ) {
        parameter("limit", limit)
        after?.let { parameter("after", it) }
    }

    // The time filter only applies to the top and controversial sorts.
    private fun HttpRequestBuilder.userContent(
        sort: PostSort,
        timeFilter: TimeFilter?,
        after: String?,
        limit: Int,
    ) {
        parameter("sort", sort.value)
        if (sort == PostSort.TOP || sort == PostSort.CONTROVERSIAL) {
            parameter("t", (timeFilter ?: TimeFilter.ALL).value)
        }
        page(after, limit)
    }

    // Parses a page of posts, and looks up in the background whether their subreddits are NSFW when that isn't known.
    private fun parsePostListing(data: ListingData): Listing<Post> {
        val uncachedSubreddits = parser.postSubreddits(data).filter { settingsRepository?.isSubredditNsfwCached(it) != true }
        if (uncachedSubreddits.isNotEmpty()) {
            apiScope.launch {
                fetchSubredditsBatch(uncachedSubreddits)
            }
        }
        return parser.postListing(data)
    }

    // ==================== Posts ====================

    open suspend fun getPosts(
        subreddit: String? = null,
        sort: PostSort = PostSort.HOT,
        time: TimeFilter? = null,
        after: String? = null,
        limit: Int = 25,
    ): Listing<Post> {
        val path = if (subreddit != null) "/r/$subreddit/${sort.value}" else "/${sort.value}"
        return parsePostListing(
            getListing(path) {
                page(after, limit)
                time?.let { parameter("t", it.value) }
            },
        )
    }

    open suspend fun fetchPostsByIds(fullnames: List<String>): List<Post> =
        runSuspendCatching {
            parsePostListing(getListing("/api/info") { parameter("id", fullnames.joinToString(",")) }).items
        }.getOrDefault(emptyList())

    open suspend fun getPost(
        subreddit: String,
        postId: String,
    ): Post? {
        val listings = getJson<List<RedditResponse<ListingData>>>("/r/$subreddit/comments/$postId") { parameter("limit", 1) }
        val postData =
            listings
                .firstOrNull()
                ?.data
                ?.children
                ?.firstOrNull()
                ?.data ?: return null
        return parser.post(postData)
    }

    open suspend fun getPostWithComments(
        subreddit: String,
        postId: String,
        sort: CommentSort? = CommentSort.CONFIDENCE,
        limit: Int = 200,
        commentId: String? = null,
        context: Int? = null,
    ): Pair<Post, List<CommentOrMore>> {
        val commentPath = if (commentId != null) "/comment/$commentId" else ""
        val listings =
            getJson<List<RedditResponse<ListingData>>>("/r/$subreddit/comments/$postId$commentPath") {
                if (sort != null) parameter("sort", sort.value)
                parameter("limit", limit)
                if (commentId != null) {
                    parameter("context", context ?: 0)
                }
            }
        val post =
            parser.post(
                listings[0]
                    .data.children
                    .first()
                    .data,
            )
        // The second listing holds the comments; it is missing when the post has none.
        val commentChildren = listings.getOrNull(1)?.data?.children
        val comments = withContext(parseDispatcher) { parser.commentsOrMore(commentChildren.orEmpty()) }
        return post to comments
    }

    // ==================== Voting ====================

    open suspend fun vote(
        thingId: String,
        direction: Int,
    ): Boolean {
        val response = postForm("/api/vote", "id" to thingId, "dir" to direction.toString())
        if (!response.isSuccess) parser.parseApiErrors(response.body)?.let { throw it }
        return response.isSuccess
    }

    // ==================== Save ====================

    open suspend fun save(thingId: String): Boolean = postForm("/api/save", "id" to thingId).isSuccess

    open suspend fun unsave(thingId: String): Boolean = postForm("/api/unsave", "id" to thingId).isSuccess

    // ==================== Hide ====================

    open suspend fun hide(thingId: String): Boolean = postForm("/api/hide", "id" to thingId).isSuccess

    open suspend fun unhide(thingId: String): Boolean = postForm("/api/unhide", "id" to thingId).isSuccess

    // ==================== Subreddits ====================

    open suspend fun getSubreddit(name: String): Subreddit? = parser.subreddit(getJson<RedditResponse<SubredditDto>>("/r/$name/about").data)

    open suspend fun getSubscribedSubreddits(
        after: String? = null,
        limit: Int = 100,
    ): Listing<Subreddit> = parser.subredditListing(getListing("/subreddits/mine/subscriber") { page(after, limit) })

    open suspend fun subscribe(subredditName: String): Boolean =
        postForm("/api/subscribe", "action" to "sub", "sr_name" to subredditName).isSuccess

    open suspend fun unsubscribe(subredditName: String): Boolean =
        postForm("/api/subscribe", "action" to "unsub", "sr_name" to subredditName).isSuccess

    // Reddit's subreddit search sometimes answers with an empty listing for a few minutes at a time, even for queries
    // like "hockey". When it finds nothing, the subreddit autocomplete, which the search box on reddit.com uses, is
    // asked instead.
    open suspend fun searchSubreddits(
        query: String,
        limit: Int = 10,
        includeOver18: Boolean = true,
    ): List<Subreddit> {
        val searched =
            subredditSearchListing(
                "search",
                query,
                getListing("/subreddits/search") {
                    parameter("q", query)
                    parameter("limit", limit)
                    parameter("include_over_18", includeOver18)
                },
            )
        // The autocomplete is only a fallback, so its failing leaves the search's empty result rather than failing it.
        val subreddits =
            searched.ifEmpty {
                runSuspendCatching {
                    subredditSearchListing(
                        "autocomplete",
                        query,
                        getListing("/api/subreddit_autocomplete_v2") {
                            parameter("query", query)
                            parameter("limit", limit.coerceAtMost(AUTOCOMPLETE_LIMIT))
                            parameter("include_over_18", includeOver18)
                            parameter("include_profiles", false)
                        },
                    )
                }.onFailure { Napier.w("Subreddit autocomplete for \"$query\" failed", it) }
                    .getOrDefault(emptyList())
            }
        return if (includeOver18) subreddits else subreddits.filter { !it.isNsfw }
    }

    // A listing of subreddits. It's logged, so an empty search shows whether Reddit sent nothing or sent things that
    // aren't subreddits.
    private fun subredditSearchListing(
        source: String,
        query: String,
        listing: ListingData,
    ): List<Subreddit> {
        val kinds = listing.children.groupingBy { it.kind }.eachCount()
        Napier.d("Subreddit $source for \"$query\": Reddit sent ${listing.children.size} $kinds")
        return parser.subredditListing(listing).items
    }

    open suspend fun getPopularSubreddits(
        after: String? = null,
        limit: Int = 25,
    ): Listing<Subreddit> = parser.subredditListing(getListing("/subreddits/popular") { page(after, limit) })

    // ==================== User ====================

    open suspend fun getMe(): User? {
        val response =
            authenticatedRequest {
                method = HttpMethod.Get
                url("$BASE_URL/api/v1/me")
                parameter("raw_json", 1)
            }

        val body = response.bodyAsText() // Always consume body to release connection
        if (!response.status.isSuccess()) return null
        return parser.user(json.decodeFromString<UserDto>(body))
    }

    open suspend fun getUser(username: String): User? = parser.user(getJson<RedditResponse<UserDto>>("/user/$username/about").data)

    /**
     * Looks up when each account was made, in seconds since the epoch (UTC), by account fullname (t2_...). Accounts
     * Reddit doesn't know, like deleted or suspended ones, are left out of the result.
     */
    open suspend fun getAccountCreationTimes(fullnames: Collection<String>): Map<String, Long> =
        fullnames.distinct().chunked(MAX_ACCOUNTS_PER_REQUEST).fold(emptyMap()) { found, batch ->
            val accounts =
                try {
                    getJson<Map<String, AccountDataDto>>("/api/user_data_by_account_ids") { parameter("ids", batch.joinToString(",")) }
                } catch (e: RedditHttpException) {
                    // Reddit answers 404 when none of the accounts exist.
                    if (e.status == HttpStatusCode.NotFound.value) emptyMap() else throw e
                }
            found + accounts.mapNotNull { (fullname, account) -> account.createdUtc?.let { fullname to it.toLong() } }
        }

    open suspend fun getTrophies(username: String): List<Trophy> =
        parser.trophies(getJson<RedditResponse<TrophyListDto>>("/api/v1/user/$username/trophies").data)

    open suspend fun getUserPosts(
        username: String,
        sort: PostSort = PostSort.NEW,
        timeFilter: TimeFilter? = null,
        after: String? = null,
        limit: Int = 25,
    ): Listing<Post> = parsePostListing(getListing("/user/$username/submitted") { userContent(sort, timeFilter, after, limit) })

    open suspend fun getUserComments(
        username: String,
        sort: PostSort = PostSort.NEW,
        timeFilter: TimeFilter? = null,
        after: String? = null,
        limit: Int = 25,
    ): Listing<Comment> = readComments(getListing("/user/$username/comments") { userContent(sort, timeFilter, after, limit) })

    open suspend fun getSavedPosts(
        username: String,
        after: String? = null,
        limit: Int = 25,
    ): Listing<Post> =
        parsePostListing(
            getListing("/user/$username/saved") {
                parameter("type", "links")
                page(after, limit)
            },
        )

    open suspend fun getSavedComments(
        username: String,
        after: String? = null,
        limit: Int = 25,
    ): Listing<Comment> =
        readComments(
            getListing("/user/$username/saved") {
                parameter("type", "comments")
                page(after, limit)
            },
        )

    open suspend fun getUpvotedPosts(
        username: String,
        after: String? = null,
        limit: Int = 25,
    ): Listing<Post> = parsePostListing(getListing("/user/$username/upvoted") { page(after, limit) })

    open suspend fun getDownvotedPosts(
        username: String,
        after: String? = null,
        limit: Int = 25,
    ): Listing<Post> = parsePostListing(getListing("/user/$username/downvoted") { page(after, limit) })

    // ==================== Search ====================

    open suspend fun search(
        query: String,
        subreddit: String? = null,
        sort: SearchSort = SearchSort.RELEVANCE,
        time: TimeFilter = TimeFilter.ALL,
        after: String? = null,
        limit: Int = 25,
    ): Listing<Post> {
        val path = if (subreddit != null) "/r/$subreddit/search" else "/search"
        return parsePostListing(
            getListing(path) {
                parameter("q", query)
                parameter("sort", sort.value)
                parameter("t", time.value)
                parameter("type", "link")
                parameter("restrict_sr", subreddit != null)
                page(after, limit)
            },
        )
    }

    // ==================== Comments ====================

    open suspend fun submitComment(
        parentId: String,
        text: String,
    ): Comment? = postComment(parentId, "text" to text)

    /** Submits a comment as a richtext document from [convertToRichtext], which is how a comment gets an uploaded image. */
    open suspend fun submitRichtextComment(
        parentId: String,
        richtext: JsonObject,
    ): Comment? = postComment(parentId, "richtext_json" to richtext.toString())

    private suspend fun postComment(
        parentId: String,
        content: Pair<String, String>,
    ): Comment? {
        val response = postForm("/api/comment", "api_type" to "json", "thing_id" to parentId, content)
        // Reddit reports errors such as rate limits in the body, with a success status too.
        parser.parseApiErrors(response.body)?.let { throw it }
        return if (response.isSuccess) withContext(parseDispatcher) { parser.submittedComment(response.body) } else null
    }

    private suspend fun readComments(data: ListingData): Listing<Comment> = withContext(parseDispatcher) { parser.commentListing(data) }

    /**
     * Converts a comment's markdown to Reddit's richtext document. An uploaded image goes in the markdown as
     * `![img](<asset ID>)`, the ID [uploadCommentImage] returns.
     */
    open suspend fun convertToRichtext(markdown: String): JsonObject {
        val response = postForm("/api/convert_rte_body_format", "output_mode" to "rtjson", "markdown_text" to markdown)
        parser.parseApiErrors(response.body)?.let { throw it }
        check(response.isSuccess) { "Couldn't prepare the comment's images (HTTP error)" }
        return parser.richtextDocument(response.body) ?: error("Couldn't prepare the comment's images")
    }

    /** Uploads an image to put in a comment, and returns its asset ID. */
    open suspend fun uploadCommentImage(
        fileName: String,
        mimeType: String,
        bytes: ByteArray,
    ): String {
        val leaseResponse = postForm("/api/media/asset.json", "filepath" to fileName, "mimetype" to mimeType)
        parser.parseApiErrors(leaseResponse.body)?.let { throw it }
        check(leaseResponse.isSuccess) { "Reddit didn't accept the image upload" }
        val lease = parser.uploadLease(leaseResponse.body) ?: error("Reddit didn't accept the image upload")
        // The upload goes to Amazon S3, so it must not carry the Reddit token that authenticatedRequest adds.
        val response =
            httpClient.submitFormWithBinaryData(
                url = lease.uploadUrl,
                formData =
                    formData {
                        lease.fields.forEach { (name, value) -> append(name, value) }
                        append(
                            "file",
                            bytes,
                            Headers.build {
                                append(HttpHeaders.ContentType, mimeType)
                                append(HttpHeaders.ContentDisposition, "filename=\"${fileName.toSafeFileName()}\"")
                            },
                        )
                    },
            ) {
                // The client's 30-second limit is for API calls. A 20 MB image on a slow connection takes longer.
                timeout { requestTimeoutMillis = UPLOAD_TIMEOUT_MILLIS }
            }
        response.bodyAsText() // Always read the body, which releases the connection.
        check(response.status.isSuccess()) { "Couldn't upload the image (HTTP ${response.status.value})" }
        return lease.assetId
    }

    // The name goes in a quoted header value, so drop what would end it or the header.
    private fun String.toSafeFileName(): String = filterNot { it == '"' || it == '\\' || it == '\r' || it == '\n' }.ifEmpty { "image" }

    open suspend fun editComment(
        thingId: String,
        text: String,
    ): Boolean = postForm("/api/editusertext", "api_type" to "json", "thing_id" to thingId, "text" to text).isSuccess

    open suspend fun deleteComment(thingId: String): Boolean = postForm("/api/del", "id" to thingId).isSuccess

    // ==================== Messages ====================

    open suspend fun getInbox(
        filter: InboxFilter = InboxFilter.ALL,
        after: String? = null,
        limit: Int = 25,
    ): Listing<Message> = parser.messageListing(getListing("/message/${filter.value}") { page(after, limit) })

    open suspend fun sendMessage(
        to: String,
        subject: String,
        body: String,
    ): Boolean = postForm("/api/compose", "api_type" to "json", "to" to to, "subject" to subject, "text" to body).isSuccess

    open suspend fun markMessageRead(thingId: String): Boolean = postForm("/api/read_message", "id" to thingId).isSuccess

    open suspend fun markMessageUnread(thingId: String): Boolean = postForm("/api/unread_message", "id" to thingId).isSuccess

    /**
     * Blocks [username]. Throws why Reddit refused, if it did. Reddit answers a bare 403 to a login made before the app
     * asked for the account scope, so that says to sign in again.
     */
    open suspend fun blockUser(username: String) {
        val response = postForm("/api/block_user", "name" to username)
        if (response.status == HttpStatusCode.Forbidden.value && !authManager.hasScope(BLOCK_SCOPE)) {
            error("Log out and sign in again to block users")
        }
        response.checkAccepted("Failed to block u/$username")
    }

    /**
     * Unblocks [username]. Reddit needs the fullname of the account doing it, [accountFullname] (`t2_…`), and answers
     * without doing anything when it's missing. Throws why Reddit refused, if it did.
     */
    open suspend fun unblockUser(
        username: String,
        accountFullname: String,
    ) {
        postForm("/api/unfriend", "name" to username, "container" to accountFullname, "type" to "enemy")
            .checkAccepted("Failed to unblock u/$username")
    }

    /** The users the account has blocked. */
    open suspend fun getBlockedUsers(): List<BlockedUser> = parser.blockedUsers(getJson<JsonElement>("/prefs/blocked"))

    open suspend fun markAllMessagesRead(): Boolean = postForm("/api/read_all_messages").isSuccess

    // ==================== Reports ====================

    /** The rules a post or comment in [subreddit] can be reported for: the subreddit's own, and Reddit's. */
    open suspend fun getReportRules(subreddit: String): ReportRules = getJson<ReportRulesDto>("/r/$subreddit/about/rules").toReportRules()

    /**
     * Reports the post or comment [thingId] in [subreddit] for [reason]. Throws when Reddit refuses, which it can say in
     * the body with a success status.
     *
     * The fields follow the report form of Reddit's website, which `/api/report` was made for: `reason` holds what
     * was chosen, or a marker that says which other field holds it. A subreddit rule goes by its short name, which
     * Reddit's form sent, in both `reason` and the newer `rule_reason`.
     */
    open suspend fun report(
        thingId: String,
        subreddit: String,
        reason: ReportReason,
    ) {
        val rule = (reason as? ReportReason.Rule)?.rule?.shortName?.take(ReportReason.MAX_REASON_LENGTH)
        val site = reason as? ReportReason.Site
        val other = (reason as? ReportReason.FreeForm)?.text?.trim()?.take(ReportReason.MAX_REASON_LENGTH)
        val response =
            postForm(
                "/api/report",
                "api_type" to "json",
                "thing_id" to thingId,
                "sr_name" to subreddit,
                "reason" to (rule ?: if (site != null) "site_reason_selected" else "other"),
                "rule_reason" to rule,
                "site_reason" to site?.reason?.reasonText?.take(ReportReason.MAX_REASON_LENGTH),
                "custom_text" to
                    site
                        ?.notes
                        ?.trim()
                        ?.take(ReportReason.MAX_NOTES_LENGTH)
                        ?.ifEmpty { null },
                "usernames" to site?.usernames?.trim()?.ifEmpty { null },
                "other_reason" to other,
            )
        parser.parseApiErrors(response.body)?.let { throw it }
        check(response.isSuccess) { "Report failed" }
    }

    // ==================== Submit ====================

    open suspend fun submitPost(
        subreddit: String,
        title: String,
        kind: String, // "self", "link", "image", "video"
        text: String? = null,
        url: String? = null,
        nsfw: Boolean = false,
        spoiler: Boolean = false,
        flairId: String? = null,
        flairText: String? = null,
    ): String? {
        val response =
            postForm(
                "/api/submit",
                "api_type" to "json",
                "sr" to subreddit,
                "title" to title,
                "kind" to kind,
                "text" to text,
                "url" to url,
                "nsfw" to nsfw.toString(),
                "spoiler" to spoiler.toString(),
                "flair_id" to flairId,
                "flair_text" to flairText,
            )
        return if (response.isSuccess) parser.submittedPostName(response.body) else null
    }

    // ==================== NSFW status of subreddits ====================

    private suspend fun fetchSubredditsBatch(subredditNames: List<String>) {
        subredditNames.chunked(MAX_SUBREDDITS_PER_INFO_REQUEST).forEach { batch ->
            runSuspendCatching {
                val listing = getListing("/api/info.json") { parameter("sr_name", batch.joinToString(",")) }
                parser.subredditListing(listing).items.forEach { subreddit ->
                    settingsRepository?.setSubredditNsfw(subreddit.displayName, subreddit.isNsfw)
                }
            }.onFailure { e ->
                Napier.e("Failed to batch fetch subreddits", e)
                batch.forEach { fetchAndCacheSubredditNsfw(it) }
            }
        }
    }

    private suspend fun fetchAndCacheSubredditNsfw(subredditName: String) {
        runSuspendCatching {
            val subreddit = getSubreddit(subredditName)
            settingsRepository?.setSubredditNsfw(subredditName, subreddit?.isNsfw ?: false)
        }.onFailure { e ->
            Napier.e("Failed to fetch subreddit NSFW status: $subredditName", e)
            settingsRepository?.setSubredditNsfw(subredditName, false)
        }
    }

    // The post or comment a share link redirects to. A profile's share links are only served under /u/<name>/, not /r/u_<name>/.
    open suspend fun resolveShareLink(
        subreddit: String,
        shareId: String,
    ): RedditLink? =
        runSuspendCatching {
            val profile = subreddit.removePrefix(PROFILE_SUBREDDIT_PREFIX).takeIf { it != subreddit }
            val path = if (profile != null) "u/$profile" else "r/$subreddit"
            val response =
                shareLinkClient.get("$WWW_URL/$path/s/$shareId") {
                    header(HttpHeaders.UserAgent, REDDIT_USER_AGENT)
                }
            val locationUrl = response.headers[HttpHeaders.Location] ?: return null
            parseRedditLink(locationUrl).takeIf { it is RedditLink.Post || it is RedditLink.Comment }
        }.getOrNull()
}

sealed interface CommentOrMore {
    data class CommentItem(
        val comment: Comment,
    ) : CommentOrMore

    data class More(
        val more: MoreComments,
    ) : CommentOrMore
}
