package com.karmakameleon.shared.data.repository

import com.karmakameleon.shared.FakeRedditApi
import com.karmakameleon.shared.createTestComment
import com.karmakameleon.shared.createTestListing
import com.karmakameleon.shared.createTestMoreComments
import com.karmakameleon.shared.createTestPost
import com.karmakameleon.shared.data.api.CommentOrMore
import com.karmakameleon.shared.domain.model.CommentSort
import com.karmakameleon.shared.util.RedditLink
import com.karmakameleon.shared.util.markdown.MarkdownParser
import com.karmakameleon.shared.util.markdown.parseMarkdownBlocks
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PostRepositoryTest {
    // Parses as soon as it's asked to, so the texts are cached by the time a call returns.
    @OptIn(ExperimentalCoroutinesApi::class)
    private val markdown = MarkdownParser(UnconfinedTestDispatcher())

    private fun createRepo(api: FakeRedditApi = FakeRedditApi()) = PostRepository(api, markdown) to api

    // ==================== getPosts ====================

    @Test
    fun getPosts_returnsSuccess() =
        runTest {
            val (repo, api) = createRepo()
            val posts = listOf(createTestPost(id = "1"), createTestPost(id = "2"))
            api.postsResult = createTestListing(items = posts, after = "after1")

            val result = repo.getPosts()
            assertTrue(result.isSuccess)
            assertEquals(2, result.getOrThrow().items.size)
            assertEquals("after1", result.getOrThrow().after)
        }

    @Test
    fun getPosts_cachesPostsInternally() =
        runTest {
            val (repo, api) = createRepo()
            val post = createTestPost(id = "cached1")
            api.postsResult = createTestListing(items = listOf(post))

            repo.getPosts()
            assertEquals(post, repo.getCachedPost("cached1"))
        }

    @Test
    fun getPosts_returnsFailureOnException() =
        runTest {
            val (repo, api) = createRepo()
            api.shouldThrow = Exception("Network error")

            val result = repo.getPosts()
            assertTrue(result.isFailure)
        }

    // ==================== resolveShareLink ====================

    @Test
    fun resolveShareLink_returnsThePostFromTheApi() =
        runTest {
            val (repo, api) = createRepo()
            api.resolveShareLinkResult = RedditLink.Post("Kotlin", "abc123")

            assertEquals(RedditLink.Post("Kotlin", "abc123"), repo.resolveShareLink("kotlin", "AbCdEf"))
        }

    // ==================== getPostWithComments ====================

    @Test
    fun getPostWithComments_returnsPostAndComments() =
        runTest {
            val (repo, api) = createRepo()
            val post = createTestPost(id = "p1")
            val comment = createTestComment(id = "c1")
            api.postWithCommentsResult = post to listOf(CommentOrMore.CommentItem(comment))

            val result = repo.getPostWithComments("sub", "p1")
            assertTrue(result.isSuccess)
            val (resultPost, resultComments) = result.getOrThrow()
            assertEquals("p1", resultPost.id)
            assertEquals(1, resultComments.size)
        }

    @Test
    fun getPostWithComments_parsesThePostsText() =
        runTest {
            val (repo, api) = createRepo()
            api.postWithCommentsResult = createTestPost(id = "p1", selfText = "the **post**") to emptyList()

            val post = repo.getPostWithComments("sub", "p1").getOrThrow().first

            // So the screen doesn't parse it while drawing.
            assertEquals(parseMarkdownBlocks("the **post**"), post.selfTextBlocks)
            assertEquals(post, repo.getCachedPost("p1"))
        }

    @Test
    fun withParsedSelfText_parsesAFeedPostsText() =
        runTest {
            val (repo, _) = createRepo()
            val post = createTestPost(selfText = "a *feed* post")

            assertEquals(null, post.selfTextBlocks)
            assertEquals(parseMarkdownBlocks("a *feed* post"), repo.withParsedSelfText(post).selfTextBlocks)
        }

    // ==================== getMoreComments ====================

    @Test
    fun getMoreComments_loadsEachThreadAtTheDepthOfTheMoreEntry() =
        runTest {
            val (repo, api) = createRepo()
            val reply = createTestComment(id = "r1", depth = 1)
            val thread = createTestComment(id = "c1", depth = 0).copy(replies = listOf(reply))
            api.commentThreadResults["c1"] = createTestPost() to listOf(CommentOrMore.CommentItem(thread))
            val more = createTestMoreComments(depth = 2, count = 1, children = listOf("c1"))

            val loaded = repo.getMoreComments("sub", "p1", more).getOrThrow().single() as CommentOrMore.CommentItem

            assertEquals(2, loaded.comment.depth)
            assertEquals(
                3,
                loaded.comment.replies
                    .single()
                    .depth,
            )
        }

    @Test
    fun getMoreComments_keepsWhatItDidNotLoad() =
        runTest {
            val (repo, api) = createRepo()
            val thread = createTestComment(id = "k0")
            api.postWithCommentsResult = createTestPost() to emptyList()
            api.commentThreadResults["k0"] = createTestPost() to listOf(CommentOrMore.CommentItem(thread))
            val more = createTestMoreComments(count = 100, children = List(30) { "k$it" })

            val items = repo.getMoreComments("sub", "p1", more).getOrThrow()

            assertEquals(CommentSort.CONFIDENCE, api.postWithCommentsRequests.first().sort)
            assertEquals(List(20) { "k$it" }.toSet(), api.postWithCommentsRequests.map { it.commentId }.toSet())
            assertEquals(listOf("k0"), items.filterIsInstance<CommentOrMore.CommentItem>().map { it.comment.id })
            val left = (items.last() as CommentOrMore.More).more
            assertEquals(List(10) { "k${it + 20}" }, left.children)
            assertEquals(99, left.count)
        }

    @Test
    fun getMoreComments_doesNotRequestOrKeepCommentsThatCameAsReplies() =
        runTest {
            val (repo, api) = createRepo()
            api.postWithCommentsResult = createTestPost() to emptyList()
            val reply = createTestComment(id = "k6", depth = 1)
            val thread = createTestComment(id = "k0").copy(replies = listOf(reply))
            api.commentThreadResults["k0"] = createTestPost() to listOf(CommentOrMore.CommentItem(thread))
            val more = createTestMoreComments(count = 7, children = List(7) { "k$it" })

            val items = repo.getMoreComments("sub", "p1", more).getOrThrow()

            assertEquals(List(6) { "k$it" }, api.postWithCommentsRequests.map { it.commentId })
            assertEquals(listOf("k0"), items.map { (it as CommentOrMore.CommentItem).comment.id })
        }

    @Test
    fun getMoreComments_leavesCommentsInAThreadsOwnMoreToThatThread() =
        runTest {
            val (repo, api) = createRepo()
            api.postWithCommentsResult = createTestPost() to emptyList()
            val nestedMore = createTestMoreComments(id = "nested", children = listOf("k6"))
            val thread = createTestComment(id = "k0").copy(moreReplies = nestedMore)
            api.commentThreadResults["k0"] = createTestPost() to listOf(CommentOrMore.CommentItem(thread))
            val more = createTestMoreComments(count = 7, children = List(7) { "k$it" })

            val items = repo.getMoreComments("sub", "p1", more).getOrThrow()

            assertEquals(List(6) { "k$it" }, api.postWithCommentsRequests.map { it.commentId })
            assertEquals(listOf("k0"), items.map { (it as CommentOrMore.CommentItem).comment.id })
        }

    @Test
    fun getMoreComments_keepsWhatLoadedWhenARequestFails() =
        runTest {
            val (repo, api) = createRepo()
            // Without a default result, the requests for the other comments fail.
            val thread = createTestComment(id = "k0")
            api.commentThreadResults["k0"] = createTestPost() to listOf(CommentOrMore.CommentItem(thread))
            val more = createTestMoreComments(count = 8, children = List(8) { "k$it" })

            val items = repo.getMoreComments("sub", "p1", more).getOrThrow()

            // It stops after the first few requests, and tries the failed ones again on the next tap.
            assertEquals(5, api.postWithCommentsRequests.size)
            assertEquals(listOf("k0"), items.filterIsInstance<CommentOrMore.CommentItem>().map { it.comment.id })
            assertEquals(List(7) { "k${it + 1}" }, (items.last() as CommentOrMore.More).more.children)
        }

    @Test
    fun getMoreComments_failsWhenARequestFails() =
        runTest {
            val (repo, api) = createRepo()
            api.shouldThrow = Exception("No connection")

            assertTrue(repo.getMoreComments("sub", "p1", createTestMoreComments()).isFailure)
        }

    // ==================== search ====================

    @Test
    fun search_returnsResults() =
        runTest {
            val (repo, api) = createRepo()
            val posts = listOf(createTestPost(id = "s1"), createTestPost(id = "s2"))
            api.searchResult = createTestListing(items = posts)

            val result = repo.search("test query")
            assertTrue(result.isSuccess)
            assertEquals(2, result.getOrThrow().items.size)
        }

    @Test
    fun search_returnsFailureOnError() =
        runTest {
            val (repo, api) = createRepo()
            api.shouldThrow = Exception("Search failed")

            val result = repo.search("test")
            assertTrue(result.isFailure)
        }

    // ==================== submitPost ====================

    @Test
    fun submitPost_returnsPostName() =
        runTest {
            val (repo, api) = createRepo()
            api.submitPostResult = "t3_newpost"

            val result = repo.submitPost("testsub", "Title", text = "Body")
            assertTrue(result.isSuccess)
            assertEquals("t3_newpost", result.getOrThrow())
        }

    @Test
    fun submitPost_linkPost() =
        runTest {
            val (repo, api) = createRepo()
            api.submitPostResult = "t3_linkpost"

            val result = repo.submitPost("testsub", "Title", url = "https://example.com")
            assertTrue(result.isSuccess)
        }

    @Test
    fun submitPost_returnsFailureWhenNull() =
        runTest {
            val (repo, api) = createRepo()
            api.submitPostResult = null

            val result = repo.submitPost("testsub", "Title")
            assertTrue(result.isFailure)
        }

    // ==================== preserveCachedPreviewData ====================

    @Test
    fun getPostWithComments_preservesCachedPreviewWhenFreshPostLacksIt() =
        runTest {
            val (repo, api) = createRepo()
            val preview =
                com.karmakameleon.shared.domain.model.Preview(
                    images =
                        listOf(
                            com.karmakameleon.shared.domain.model.PreviewImage(
                                source =
                                    com.karmakameleon.shared.domain.model.ImageSource(
                                        url = "https://preview.redd.it/image.jpg",
                                        width = 1024,
                                        height = 768,
                                    ),
                                resolutions = emptyList(),
                            ),
                        ),
                    enabled = true,
                )
            val cachedPost = createTestPost(id = "p1", preview = preview, thumbnail = "https://thumb.redd.it/thumb.jpg")
            api.postsResult = createTestListing(items = listOf(cachedPost))
            repo.getPosts()

            val freshPost = createTestPost(id = "p1", preview = null, thumbnail = null)
            api.postWithCommentsResult = freshPost to emptyList()

            val result = repo.getPostWithComments("sub", "p1")
            assertTrue(result.isSuccess)
            val resultPost = result.getOrThrow().first
            assertEquals(preview, resultPost.preview)
            assertEquals("https://thumb.redd.it/thumb.jpg", resultPost.thumbnail)
        }

    @Test
    fun getPostWithComments_usesFreshPreviewWhenAvailable() =
        runTest {
            val (repo, api) = createRepo()
            val cachedPreview =
                com.karmakameleon.shared.domain.model.Preview(
                    images =
                        listOf(
                            com.karmakameleon.shared.domain.model.PreviewImage(
                                source =
                                    com.karmakameleon.shared.domain.model
                                        .ImageSource(url = "https://old.jpg", width = 100, height = 100),
                                resolutions = emptyList(),
                            ),
                        ),
                    enabled = true,
                )
            val freshPreview =
                com.karmakameleon.shared.domain.model.Preview(
                    images =
                        listOf(
                            com.karmakameleon.shared.domain.model.PreviewImage(
                                source =
                                    com.karmakameleon.shared.domain.model
                                        .ImageSource(url = "https://new.jpg", width = 200, height = 200),
                                resolutions = emptyList(),
                            ),
                        ),
                    enabled = true,
                )
            val cachedPost = createTestPost(id = "p1", preview = cachedPreview)
            api.postsResult = createTestListing(items = listOf(cachedPost))
            repo.getPosts()

            val freshPost = createTestPost(id = "p1", preview = freshPreview, thumbnail = "https://new-thumb.jpg")
            api.postWithCommentsResult = freshPost to emptyList()

            val result = repo.getPostWithComments("sub", "p1")
            assertTrue(result.isSuccess)
            val resultPost = result.getOrThrow().first
            assertEquals(freshPreview, resultPost.preview)
            assertEquals("https://new-thumb.jpg", resultPost.thumbnail)
        }

    @Test
    fun getPostWithComments_preservesCachedThumbnailWhenFreshLacksIt() =
        runTest {
            val (repo, api) = createRepo()
            val preview =
                com.karmakameleon.shared.domain.model.Preview(
                    images =
                        listOf(
                            com.karmakameleon.shared.domain.model.PreviewImage(
                                source =
                                    com.karmakameleon.shared.domain.model
                                        .ImageSource(url = "https://preview.jpg", width = 100, height = 100),
                                resolutions = emptyList(),
                            ),
                        ),
                    enabled = true,
                )
            val cachedPost =
                createTestPost(id = "p1", preview = null, thumbnail = "https://thumb.jpg", thumbnailWidth = 140, thumbnailHeight = 90)
            api.postsResult = createTestListing(items = listOf(cachedPost))
            repo.getPosts()

            val freshPost = createTestPost(id = "p1", preview = preview, thumbnail = null, thumbnailWidth = null, thumbnailHeight = null)
            api.postWithCommentsResult = freshPost to emptyList()

            val result = repo.getPostWithComments("sub", "p1")
            assertTrue(result.isSuccess)
            val resultPost = result.getOrThrow().first
            assertEquals(preview, resultPost.preview)
            assertEquals("https://thumb.jpg", resultPost.thumbnail)
            assertEquals(140, resultPost.thumbnailWidth)
            assertEquals(90, resultPost.thumbnailHeight)
        }

    // ==================== getCachedPost ====================

    @Test
    fun getCachedPost_returnsNullWhenNotCached() {
        val (repo, _) = createRepo()
        assertNull(repo.getCachedPost("nonexistent"))
    }

    // ==================== loadHiddenPreviews ====================

    // A post as a subreddit that hides media sends it on its own pages, and as it is elsewhere.
    private fun sparsePost(id: String) = createTestPost(id = id).copy(subredditHidesMedia = true)

    private fun fullPost(id: String) = createTestPost(id = id, thumbnail = "https://example.com/$id.jpg", postHint = "link", score = 1)

    @Test
    fun loadHiddenPreviews_fillsInTheCachedPost() =
        runTest {
            val (repo, api) = createRepo()
            api.postsResult = createTestListing(items = listOf(sparsePost("p1")))
            api.fullPosts["p1"] = fullPost("p1")

            val loaded = repo.loadHiddenPreviews(repo.getPosts().getOrThrow().items).toList()

            assertEquals(listOf(listOf(fullPost("p1"))), loaded)
            // Only what's missing is filled in, so the score stays the listing's.
            val expected = sparsePost("p1").copy(thumbnail = "https://example.com/p1.jpg", postHint = "link")
            assertEquals(expected, repo.getCachedPost("p1"))
        }

    @Test
    fun loadHiddenPreviews_onlyRequestsPostsThatCanHaveMore() =
        runTest {
            val (repo, api) = createRepo()
            val posts =
                listOf(
                    createTestPost(id = "mediaShown"),
                    sparsePost("complete").copy(thumbnail = "https://example.com/t.jpg"),
                    sparsePost("text").copy(postHint = "self", selfText = "text"),
                )

            assertEquals(emptyList(), repo.loadHiddenPreviews(posts).toList())
            assertEquals(emptyList(), api.postRequests)
        }

    @Test
    fun loadHiddenPreviews_leavesOutPostsThatStayWithoutAPreview() =
        runTest {
            val (repo, api) = createRepo()
            api.fullPosts["p1"] = createTestPost(id = "p1")

            assertEquals(emptyList(), repo.loadHiddenPreviews(listOf(sparsePost("p1"), sparsePost("deleted"))).toList())
            assertNull(repo.getCachedPost("p1"))
        }

    @Test
    fun loadHiddenPreviews_afterAFailure_keepsWhatLoadedAndStops() =
        runTest {
            val (repo, api) = createRepo()
            val ids = (1..7).map { "p$it" }
            api.fullPosts += ids.associateWith { fullPost(it) }
            api.failingPosts += "p2"

            val loaded = repo.loadHiddenPreviews(ids.map { sparsePost(it) }).toList()

            assertEquals(listOf(listOf("p1", "p3", "p4", "p5")), loaded.map { posts -> posts.map { it.id } })
            assertEquals(ids.take(5), api.postRequests)
        }

    @Test
    fun loadHiddenPreviews_keepsWhatLoadedWhenItIsStoppedPartway() =
        runTest {
            val (repo, api) = createRepo()
            val ids = (1..7).map { "p$it" }
            api.fullPosts += ids.associateWith { fullPost(it) }
            api.postsResult = createTestListing(items = ids.map { sparsePost(it) })

            repo.loadHiddenPreviews(repo.getPosts().getOrThrow().items).first()
            assertEquals(ids.take(5), api.postRequests)

            // Loading the page again only leaves the rest to request.
            repo.loadHiddenPreviews(repo.getPosts().getOrThrow().items).toList()
            assertEquals(ids, api.postRequests)
        }
}
