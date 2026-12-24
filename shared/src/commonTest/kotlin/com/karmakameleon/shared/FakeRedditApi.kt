package com.karmakameleon.shared

import com.karmakameleon.shared.data.api.CommentOrMore
import com.karmakameleon.shared.data.api.RedditApi
import com.karmakameleon.shared.domain.model.BlockedUser
import com.karmakameleon.shared.domain.model.Comment
import com.karmakameleon.shared.domain.model.CommentSort
import com.karmakameleon.shared.domain.model.InboxFilter
import com.karmakameleon.shared.domain.model.Listing
import com.karmakameleon.shared.domain.model.Message
import com.karmakameleon.shared.domain.model.Post
import com.karmakameleon.shared.domain.model.PostSort
import com.karmakameleon.shared.domain.model.ReportReason
import com.karmakameleon.shared.domain.model.ReportRules
import com.karmakameleon.shared.domain.model.SearchSort
import com.karmakameleon.shared.domain.model.Subreddit
import com.karmakameleon.shared.domain.model.TimeFilter
import com.karmakameleon.shared.domain.model.Trophy
import com.karmakameleon.shared.domain.model.User
import com.karmakameleon.shared.testing.FakeAuthManager
import com.karmakameleon.shared.util.RedditLink
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay

class FakeRedditApi(
    fakeAuthManager: FakeAuthManager = FakeAuthManager(),
) : RedditApi(
        httpClient = HttpClient(MockEngine { respond("", HttpStatusCode.OK) }),
        authManager = fakeAuthManager,
        createShareLinkClient = { HttpClient(MockEngine { respond("", HttpStatusCode.OK) }) },
    ) {
    var postsResult: Listing<Post> = createTestListing()

    /** The posts [getPost] finds, by ID. */
    val fullPosts = mutableMapOf<String, Post>()

    /** Holds back the answers of [getPost] for these posts until the test completes them, by ID. */
    val slowPosts = mutableMapOf<String, CompletableDeferred<Unit>>()

    /** The posts [getPost] fails for, by ID. */
    val failingPosts = mutableSetOf<String>()
    var postWithCommentsResult: Pair<Post, List<CommentOrMore>>? = null
    var voteResult: Boolean = true
    var saveResult: Boolean = true
    var unsaveResult: Boolean = true
    var hideResult: Boolean = true
    var unhideResult: Boolean = true
    var subredditResult: Subreddit? = null
    var subscribedSubredditsResult: Listing<Subreddit> = createTestListing()
    var subscribeResult: Boolean = true
    var unsubscribeResult: Boolean = true
    var searchSubredditsResult: List<Subreddit> = emptyList()
    var popularSubredditsResult: Listing<Subreddit> = createTestListing()
    var meResult: User? = null
    var userResult: User? = null
    var trophiesResult: List<Trophy> = emptyList()
    val trophyRequests = mutableListOf<String>()
    var accountCreationTimes: Map<String, Long> = emptyMap()
    var accountCreationTimesError: Throwable? = null
    val accountCreationRequests = mutableListOf<List<String>>()
    var userPostsResult: Listing<Post> = createTestListing()
    var userCommentsResult: Listing<Comment> = createTestListing()
    var savedPostsResult: Listing<Post> = createTestListing()
    var savedCommentsResult: Listing<Comment> = createTestListing()
    var upvotedPostsResult: Listing<Post> = createTestListing()
    var downvotedPostsResult: Listing<Post> = createTestListing()
    var searchResult: Listing<Post> = createTestListing()
    var submitCommentResult: Comment? = null
    var editCommentResult: Boolean = true
    var deleteCommentResult: Boolean = true
    var inboxResult: Listing<Message> = createTestListing()
    var sendMessageResult: Boolean = true
    var markMessageReadResult: Boolean = true
    var markMessageUnreadResult: Boolean = true
    var blockUserResult: Boolean = true
    var unblockUserResult: Boolean = true
    var blockedUsersResult: List<BlockedUser> = emptyList()

    // Answers for the next loads of the blocked users, each waiting until the test completes it.
    val slowBlockedUsers = mutableListOf<CompletableDeferred<List<BlockedUser>>>()
    var markAllMessagesReadResult: Boolean = true
    var submitPostResult: String? = null
    var resolveShareLinkResult: RedditLink? = null
    var reportRulesResult: ReportRules = ReportRules(emptyList(), emptyList())
    var reportError: Exception? = null

    var shouldThrow: Exception? = null

    // What the code under test asked for, in order.
    val postWithCommentsRequests = mutableListOf<CommentsRequest>()
    val submittedComments = mutableListOf<Pair<String, String>>()
    val editedComments = mutableListOf<Pair<String, String>>()
    val deletedComments = mutableListOf<String>()
    val userContentRequests = mutableListOf<UserContentRequest>()
    val searchRequests = mutableListOf<SearchRequest>()
    val subredditSearchesIncludingNsfw = mutableListOf<Boolean>()
    val messagesMarkedUnread = mutableListOf<String>()
    val blockedUsers = mutableListOf<String>()
    val unblockedUsers = mutableListOf<Pair<String, String>>()
    var blockedUsersRequests = 0
    val inboxRequests = mutableListOf<InboxFilter>()
    val postsRequests = mutableListOf<String?>()
    val postRequests = mutableListOf<String>()
    val subscriptionChanges = mutableListOf<String>()
    val reportRulesRequests = mutableListOf<String>()
    val reports = mutableListOf<Report>()

    data class Report(
        val thingId: String,
        val subreddit: String,
        val reason: ReportReason,
    )

    /** The votes, saves and hides sent, like "vote t3_p1 1" or "unsave t1_c1". */
    val actions = mutableListOf<String>()

    /** How long a vote, save or hide takes, so a test can act while one is in flight. */
    var actionDelayMillis = 0L

    /** Results for the threads of particular comments, by comment ID. Other requests get [postWithCommentsResult]. */
    val commentThreadResults = mutableMapOf<String, Pair<Post, List<CommentOrMore>>>()

    data class CommentsRequest(
        val sort: CommentSort?,
        val commentId: String?,
        val context: Int?,
    )

    /** A request for one of a user's lists, such as "submitted" or "saved_comments". */
    data class UserContentRequest(
        val list: String,
        val username: String,
        val sort: PostSort? = null,
        val timeFilter: TimeFilter? = null,
        val after: String? = null,
    )

    data class SearchRequest(
        val query: String,
        val sort: SearchSort,
        val time: TimeFilter,
        val after: String?,
    )

    /** How long getPosts, search and getInbox take, so a test can act while one is in flight. */
    var responseDelayMillis = 0L

    private suspend fun respondLater() {
        if (responseDelayMillis > 0) delay(responseDelayMillis)
    }

    /**
     * How long each of the next requests for a user or their lists takes, in order, so a test can have an earlier one
     * answered after a later one. Each request answers with the result that was set when it was made.
     */
    val userRequestDelays = ArrayDeque<Long>()

    private suspend fun <T> answerUserRequest(result: T): T {
        userRequestDelays.removeFirstOrNull()?.let { delay(it) }
        return throwOrReturn(result)
    }

    private fun <T> throwOrReturn(value: T): T {
        shouldThrow?.let { throw it }
        return value
    }

    override suspend fun getPosts(
        subreddit: String?,
        sort: PostSort,
        time: TimeFilter?,
        after: String?,
        limit: Int,
    ): Listing<Post> {
        postsRequests += subreddit
        respondLater()
        return throwOrReturn(postsResult)
    }

    override suspend fun resolveShareLink(
        subreddit: String,
        shareId: String,
    ): RedditLink? = throwOrReturn(resolveShareLinkResult)

    override suspend fun getPost(postId: String): Post? {
        postRequests += postId
        slowPosts[postId]?.await()
        if (postId in failingPosts) error("Request failed")
        return throwOrReturn(fullPosts[postId])
    }

    override suspend fun getPostWithComments(
        subreddit: String,
        postId: String,
        sort: CommentSort?,
        limit: Int,
        commentId: String?,
        context: Int?,
    ): Pair<Post, List<CommentOrMore>> {
        postWithCommentsRequests += CommentsRequest(sort, commentId, context)
        val result = commentId?.let { commentThreadResults[it] } ?: postWithCommentsResult
        return throwOrReturn(result ?: error("No result configured"))
    }

    override suspend fun vote(
        thingId: String,
        direction: Int,
    ): Boolean = act("vote $thingId $direction") { voteResult }

    override suspend fun save(thingId: String): Boolean = act("save $thingId") { saveResult }

    override suspend fun unsave(thingId: String): Boolean = act("unsave $thingId") { unsaveResult }

    override suspend fun hide(thingId: String): Boolean = act("hide $thingId") { hideResult }

    override suspend fun unhide(thingId: String): Boolean = act("unhide $thingId") { unhideResult }

    // Reads the result once the delay is over, so a test can change it while the request is in flight.
    private suspend fun act(
        action: String,
        result: () -> Boolean,
    ): Boolean {
        actions += action
        if (actionDelayMillis > 0) delay(actionDelayMillis)
        return throwOrReturn(result())
    }

    override suspend fun getSubreddit(name: String): Subreddit? = throwOrReturn(subredditResult)

    override suspend fun getSubscribedSubreddits(
        after: String?,
        limit: Int,
    ): Listing<Subreddit> = throwOrReturn(subscribedSubredditsResult)

    override suspend fun subscribe(subredditName: String): Boolean {
        subscriptionChanges += "sub $subredditName"
        return throwOrReturn(subscribeResult)
    }

    override suspend fun unsubscribe(subredditName: String): Boolean {
        subscriptionChanges += "unsub $subredditName"
        return throwOrReturn(unsubscribeResult)
    }

    override suspend fun searchSubreddits(
        query: String,
        limit: Int,
        includeOver18: Boolean,
    ): List<Subreddit> {
        subredditSearchesIncludingNsfw += includeOver18
        return throwOrReturn(searchSubredditsResult)
    }

    override suspend fun getPopularSubreddits(
        after: String?,
        limit: Int,
    ): Listing<Subreddit> = throwOrReturn(popularSubredditsResult)

    override suspend fun getMe(): User? = answerUserRequest(meResult)

    override suspend fun getUser(username: String): User? = answerUserRequest(userResult)

    override suspend fun getAccountCreationTimes(fullnames: Collection<String>): Map<String, Long> {
        accountCreationRequests += fullnames.toList()
        accountCreationTimesError?.let { throw it }
        val wanted = fullnames.toSet()
        return accountCreationTimes.filterKeys { it in wanted }
    }

    override suspend fun getTrophies(username: String): List<Trophy> {
        trophyRequests += username
        return answerUserRequest(trophiesResult)
    }

    override suspend fun getUserPosts(
        username: String,
        sort: PostSort,
        timeFilter: TimeFilter?,
        after: String?,
        limit: Int,
    ): Listing<Post> {
        userContentRequests += UserContentRequest("submitted", username, sort, timeFilter, after)
        return answerUserRequest(userPostsResult)
    }

    override suspend fun getUserComments(
        username: String,
        sort: PostSort,
        timeFilter: TimeFilter?,
        after: String?,
        limit: Int,
    ): Listing<Comment> {
        userContentRequests += UserContentRequest("comments", username, sort, timeFilter, after)
        return answerUserRequest(userCommentsResult)
    }

    override suspend fun getSavedPosts(
        username: String,
        after: String?,
        limit: Int,
    ): Listing<Post> {
        userContentRequests += UserContentRequest("saved_posts", username, after = after)
        return answerUserRequest(savedPostsResult)
    }

    override suspend fun getSavedComments(
        username: String,
        after: String?,
        limit: Int,
    ): Listing<Comment> {
        userContentRequests += UserContentRequest("saved_comments", username, after = after)
        return answerUserRequest(savedCommentsResult)
    }

    override suspend fun getUpvotedPosts(
        username: String,
        after: String?,
        limit: Int,
    ): Listing<Post> {
        userContentRequests += UserContentRequest("upvoted", username, after = after)
        return answerUserRequest(upvotedPostsResult)
    }

    override suspend fun getDownvotedPosts(
        username: String,
        after: String?,
        limit: Int,
    ): Listing<Post> {
        userContentRequests += UserContentRequest("downvoted", username, after = after)
        return answerUserRequest(downvotedPostsResult)
    }

    override suspend fun search(
        query: String,
        subreddit: String?,
        sort: SearchSort,
        time: TimeFilter,
        after: String?,
        limit: Int,
    ): Listing<Post> {
        searchRequests += SearchRequest(query, sort, time, after)
        respondLater()
        return throwOrReturn(searchResult)
    }

    override suspend fun submitComment(
        parentId: String,
        text: String,
    ): Comment? {
        submittedComments += parentId to text
        return throwOrReturn(submitCommentResult)
    }

    override suspend fun editComment(
        thingId: String,
        text: String,
    ): Boolean {
        editedComments += thingId to text
        return throwOrReturn(editCommentResult)
    }

    override suspend fun deleteComment(thingId: String): Boolean {
        deletedComments += thingId
        return throwOrReturn(deleteCommentResult)
    }

    override suspend fun getInbox(
        filter: InboxFilter,
        after: String?,
        limit: Int,
    ): Listing<Message> {
        inboxRequests += filter
        respondLater()
        return throwOrReturn(inboxResult)
    }

    override suspend fun sendMessage(
        to: String,
        subject: String,
        body: String,
    ): Boolean = throwOrReturn(sendMessageResult)

    override suspend fun markMessageRead(thingId: String): Boolean = act("read $thingId") { markMessageReadResult }

    override suspend fun markMessageUnread(thingId: String): Boolean {
        messagesMarkedUnread += thingId
        return throwOrReturn(markMessageUnreadResult)
    }

    override suspend fun blockUser(username: String) {
        blockedUsers += username
        check(throwOrReturn(blockUserResult)) { "Failed to block u/$username" }
    }

    override suspend fun unblockUser(
        username: String,
        accountFullname: String,
    ) {
        unblockedUsers += username to accountFullname
        check(throwOrReturn(unblockUserResult)) { "Failed to unblock u/$username" }
    }

    override suspend fun getBlockedUsers(): List<BlockedUser> {
        blockedUsersRequests++
        if (slowBlockedUsers.isNotEmpty()) return slowBlockedUsers.removeAt(0).await()
        return throwOrReturn(blockedUsersResult)
    }

    override suspend fun getReportRules(subreddit: String): ReportRules {
        reportRulesRequests += subreddit
        return throwOrReturn(reportRulesResult)
    }

    override suspend fun report(
        thingId: String,
        subreddit: String,
        reason: ReportReason,
    ) {
        reports += Report(thingId, subreddit, reason)
        reportError?.let { throw it }
    }

    override suspend fun markAllMessagesRead(): Boolean = throwOrReturn(markAllMessagesReadResult)

    override suspend fun submitPost(
        subreddit: String,
        title: String,
        kind: String,
        text: String?,
        url: String?,
        nsfw: Boolean,
        spoiler: Boolean,
        flairId: String?,
        flairText: String?,
    ): String? = throwOrReturn(submitPostResult)
}
