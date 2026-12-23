package com.karmakameleon.shared.data.repository

import com.karmakameleon.shared.data.api.CommentOrMore
import com.karmakameleon.shared.data.api.RedditApi
import com.karmakameleon.shared.domain.model.Comment
import com.karmakameleon.shared.domain.model.CommentSort
import com.karmakameleon.shared.domain.model.Listing
import com.karmakameleon.shared.domain.model.MoreComments
import com.karmakameleon.shared.domain.model.Post
import com.karmakameleon.shared.domain.model.PostSort
import com.karmakameleon.shared.domain.model.SearchSort
import com.karmakameleon.shared.domain.model.TimeFilter
import com.karmakameleon.shared.util.RedditLink
import com.karmakameleon.shared.util.markdown.MarkdownParser
import com.karmakameleon.shared.util.runSuspendCatching
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

class PostRepository(
    private val redditApi: RedditApi,
    private val markdownParser: MarkdownParser,
) {
    private val cachedPosts = MutableStateFlow<Map<String, Post>>(emptyMap())

    suspend fun getPosts(
        subreddit: String? = null,
        sort: PostSort = PostSort.HOT,
        time: TimeFilter? = null,
        after: String? = null,
        limit: Int = 25,
    ): Result<Listing<Post>> =
        runSuspendCatching {
            val page = redditApi.getPosts(subreddit, sort, time, after, limit)
            // A post that was filled in before stays filled in, so it isn't requested again.
            val listing = page.copy(items = page.items.map { preserveCachedPreviewData(it) })
            // Cache posts
            cachedPosts.update { cache ->
                cache + listing.items.associateBy { it.id }
            }
            listing
        }

    /**
     * Loads the previews and thumbnails that a subreddit leaves out of its own pages, and returns the posts that got one.
     * Other posts without them have none to load. It takes a request per post, since Reddit blocks the ones for several
     * posts (#137). A failed request stops the loading, and what loaded is kept.
     */
    suspend fun enrichSparsePosts(posts: List<Post>): List<Post> {
        val enriched = mutableListOf<Post>()
        val sparsePosts = posts.filter { it.subredditHidesMedia && !it.hasPreviewData && !it.isTextPost }
        for (batch in sparsePosts.chunked(PARALLEL_REQUESTS)) {
            val results =
                coroutineScope {
                    batch.map { post -> async { runSuspendCatching { post to redditApi.getPost(post.id) } } }.awaitAll()
                }
            enriched +=
                results.mapNotNull { result ->
                    result.getOrNull()?.let { (post, full) -> full?.takeIf { it.hasPreviewData }?.let { post.withPreviewDataOf(it) } }
                }
            if (results.any { it.isFailure }) break
        }
        cachedPosts.update { cache -> cache + enriched.associateBy { it.id } }
        return enriched
    }

    // Finds the post a share link (reddit.com/r/<subreddit>/s/<id>) points to, as its subreddit and ID, or null if
    // it doesn't point to a post.
    suspend fun resolveShareLink(
        subreddit: String,
        shareId: String,
    ): RedditLink? = redditApi.resolveShareLink(subreddit, shareId)

    suspend fun getPostWithComments(
        subreddit: String,
        postId: String,
        sort: CommentSort? = CommentSort.CONFIDENCE,
        commentId: String? = null,
        context: Int? = null,
    ): Result<Pair<Post, List<CommentOrMore>>> =
        runSuspendCatching {
            val result = redditApi.getPostWithComments(subreddit, postId, sort, commentId = commentId, context = context)
            // Its comments' text is parsed already, as they were read.
            val post = parsed(preserveCachedPreviewData(result.first))
            post to result.second
        }

    private fun preserveCachedPreviewData(freshPost: Post): Post {
        val cached = cachedPosts.value[freshPost.id] ?: return freshPost
        if (freshPost.preview != null && freshPost.thumbnail != null) return freshPost
        return freshPost.withPreviewDataOf(cached)
    }

    private val Post.hasPreviewData: Boolean get() = preview != null || thumbnail != null

    // The post with what it lacks to show its preview, from another copy of it. Reddit leaves out the hint with the preview.
    private fun Post.withPreviewDataOf(other: Post): Post =
        copy(
            preview = preview ?: other.preview,
            thumbnail = thumbnail ?: other.thumbnail,
            thumbnailWidth = thumbnailWidth ?: other.thumbnailWidth,
            thumbnailHeight = thumbnailHeight ?: other.thumbnailHeight,
            postHint = postHint ?: other.postHint,
        )

    /**
     * Loads the next comments of [more], each with its replies and placed at the depth of [more]. Comments are loaded one
     * request each, since Reddit blocks /api/morechildren, so a long list takes several calls: what's left of it comes back
     * as the last item. [more] lists replies too, so comments that an earlier thread brought along, or holds in its own
     * "more" entries, aren't requested: they'd end up a level too high. A failed request stops the loading and its comments
     * stay in what's left, and it only fails the call if nothing loaded.
     */
    suspend fun getMoreComments(
        subreddit: String,
        postId: String,
        more: MoreComments,
        sort: CommentSort = CommentSort.CONFIDENCE,
    ): Result<List<CommentOrMore>> =
        runSuspendCatching {
            val threads = mutableListOf<CommentOrMore.CommentItem>()
            val loadedIds = mutableSetOf<String>()
            val inThreadMoreIds = mutableSetOf<String>()
            val requested = mutableSetOf<String>()
            val failed = mutableSetOf<String>()
            var failure: Throwable? = null
            while (failure == null && requested.size < MORE_COMMENTS_BATCH_SIZE) {
                val next =
                    more.children
                        .filter { it !in loadedIds && it !in inThreadMoreIds && it !in requested }
                        .take(minOf(PARALLEL_REQUESTS, MORE_COMMENTS_BATCH_SIZE - requested.size))
                if (next.isEmpty()) break
                requested += next
                val results =
                    coroutineScope {
                        next.map { id -> async { id to runSuspendCatching { loadThread(subreddit, postId, id, sort) } } }.awaitAll()
                    }
                for ((id, result) in results) {
                    result
                        .onSuccess { thread ->
                            thread?.let {
                                threads += CommentOrMore.CommentItem(it.atDepth(more.depth))
                                it.addIdsTo(loadedIds, inThreadMoreIds)
                            }
                        }.onFailure {
                            failed += id
                            failure = it
                        }
                }
            }
            failure?.takeIf { threads.isEmpty() }?.let { throw it }
            val remaining =
                more.children
                    .filter { it !in loadedIds && it !in inThreadMoreIds }
                    .filter { it !in requested || it in failed }
            threads + listOfNotNull(more.afterLoading(remaining, loadedIds.size))
        }

    // The comment with its replies, or null when it's deleted: then the thread is empty, or holds other comments.
    private suspend fun loadThread(
        subreddit: String,
        postId: String,
        commentId: String,
        sort: CommentSort,
    ): Comment? =
        redditApi
            .getPostWithComments(subreddit, postId, sort, commentId = commentId)
            .second
            .filterIsInstance<CommentOrMore.CommentItem>()
            .firstOrNull { it.comment.id == commentId }
            ?.comment

    private fun Comment.addIdsTo(
        loadedIds: MutableSet<String>,
        inMoreIds: MutableSet<String>,
    ) {
        loadedIds += id
        moreReplies?.let { inMoreIds += it.children }
        replies.forEach { it.addIdsTo(loadedIds, inMoreIds) }
    }

    private fun Comment.atDepth(newDepth: Int): Comment =
        copy(
            depth = newDepth,
            replies = replies.map { it.atDepth(newDepth + 1) },
            moreReplies = moreReplies?.copy(depth = newDepth + 1),
        )

    // What's left of this "more" entry after loading some of its comments, if anything.
    private fun MoreComments.afterLoading(
        remaining: List<String>,
        loadedCount: Int,
    ): CommentOrMore.More? =
        remaining.takeIf { it.isNotEmpty() }?.let {
            CommentOrMore.More(copy(children = it, count = maxOf(it.size, count - loadedCount)))
        }

    suspend fun search(
        query: String,
        subreddit: String? = null,
        sort: SearchSort = SearchSort.RELEVANCE,
        time: TimeFilter = TimeFilter.ALL,
        after: String? = null,
    ): Result<Listing<Post>> = runSuspendCatching { redditApi.search(query, subreddit, sort, time, after) }

    suspend fun submitPost(
        subreddit: String,
        title: String,
        text: String? = null,
        url: String? = null,
        nsfw: Boolean = false,
        spoiler: Boolean = false,
    ): Result<String> =
        runSuspendCatching {
            val kind = if (url != null) "link" else "self"
            redditApi.submitPost(subreddit, title, kind, text, url, nsfw, spoiler) ?: error("Failed to submit post")
        }

    fun getCachedPost(postId: String): Post? = cachedPosts.value[postId]

    /** [post] with its text parsed, like a post [getPostWithComments] returns, for a post that came from a feed. */
    suspend fun withParsedSelfText(post: Post): Post = parsed(post)

    // The post with its text parsed, and kept parsed for the next time it loads. When its text hasn't changed since,
    // it keeps the same blocks: the widths of its tables are kept by table, so new ones would be measured again.
    private suspend fun parsed(post: Post): Post {
        val known = cachedPosts.value[post.id]?.takeIf { it.selfText == post.selfText }?.selfTextBlocks
        val parsed = if (known != null) post.copy(selfTextBlocks = known) else markdownParser.withParsedSelfText(post)
        cachedPosts.update { it + (post.id to parsed) }
        return parsed
    }
}

// How many requests one tap on a "load more" button can make.
private const val MORE_COMMENTS_BATCH_SIZE = 20

// How many requests run at a time when comments or posts are loaded one by one.
private const val PARALLEL_REQUESTS = 5
