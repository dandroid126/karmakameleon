package com.karmakameleon.shared.ui.subreddit

import com.karmakameleon.shared.FakeRedditApi
import com.karmakameleon.shared.createTestListing
import com.karmakameleon.shared.createTestPost
import com.karmakameleon.shared.createTestSubreddit
import com.karmakameleon.shared.createTestUser
import com.karmakameleon.shared.data.repository.ActionRepository
import com.karmakameleon.shared.data.repository.PostRepository
import com.karmakameleon.shared.data.repository.SettingsRepository
import com.karmakameleon.shared.data.repository.SubredditRepository
import com.karmakameleon.shared.data.repository.UserRepository
import com.karmakameleon.shared.domain.model.Post
import com.karmakameleon.shared.domain.model.PostSort
import com.karmakameleon.shared.domain.model.TimeFilter
import com.karmakameleon.shared.testActionRepository
import com.karmakameleon.shared.testing.FakeAuthManager
import com.karmakameleon.shared.util.markdown.MarkdownParser
import com.russhwolf.settings.MapSettings
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class SubredditViewModelTest {
    private val testDispatcher = StandardTestDispatcher()
    private lateinit var fakeApi: FakeRedditApi
    private lateinit var postRepo: PostRepository
    private lateinit var actionRepo: ActionRepository
    private lateinit var subredditRepo: SubredditRepository
    private lateinit var userRepo: UserRepository
    private lateinit var settingsRepo: SettingsRepository
    private lateinit var viewModel: SubredditViewModel

    @BeforeTest
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        val fakeAuthManager = FakeAuthManager()
        fakeApi = FakeRedditApi(fakeAuthManager)
        settingsRepo = SettingsRepository(MapSettings())
        postRepo = PostRepository(fakeApi, MarkdownParser(testDispatcher))
        subredditRepo = SubredditRepository(fakeApi, settingsRepo)
        userRepo = UserRepository(fakeApi, fakeAuthManager)
        actionRepo = testActionRepository(fakeApi)
        viewModel = SubredditViewModel("kotlin", subredditRepo, postRepo, actionRepo, userRepo, settingsRepo)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    // ==================== Initialization ====================

    @Test
    fun init_loadsTheSubredditAndItsPosts() =
        runTest {
            fakeApi.subredditResult = createTestSubreddit(displayName = "Kotlin")
            fakeApi.postsResult = createTestListing(items = listOf(createTestPost(id = "p1")))

            val viewModel = createViewModel()
            advanceUntilIdle()

            assertEquals(
                "Kotlin",
                viewModel.uiState.value.subreddit
                    ?.displayName,
            )
            assertEquals(
                listOf("p1"),
                viewModel.postList.state.value.posts
                    .map { it.id },
            )
            assertEquals("kotlin", fakeApi.postsRequests.last())
        }

    @Test
    fun init_withoutTheSubredditStillLoadsPosts() =
        runTest {
            fakeApi.postsResult = createTestListing(items = listOf(createTestPost(id = "p1")))

            val viewModel = createViewModel()
            advanceUntilIdle()

            assertNull(viewModel.uiState.value.subreddit)
            assertEquals(
                listOf("p1"),
                viewModel.postList.state.value.posts
                    .map { it.id },
            )
        }

    @Test
    fun init_setsDefaultState() {
        assertEquals(PostSort.HOT, viewModel.postList.state.value.currentSort)
        assertEquals(TimeFilter.DAY, viewModel.postList.state.value.currentTimeFilter)
        assertFalse(viewModel.postList.state.value.isLoading)
    }

    // ==================== Loading Posts ====================

    @Test
    fun loadPosts_replacesThePosts() =
        runTest {
            loadPosts(createTestPost(id = "p1"))
            fakeApi.postsResult = createTestListing(items = listOf(createTestPost(id = "p2")))

            viewModel.postList.load(forceRefresh = true)
            advanceUntilIdle()

            assertEquals(
                listOf("p2"),
                viewModel.postList.state.value.posts
                    .map { it.id },
            )
            assertFalse(viewModel.postList.state.value.isRefreshing)
            assertFalse(viewModel.postList.state.value.isLoading)
        }

    @Test
    fun loadPosts_skipsALoadWhileOneIsRunning() =
        runTest {
            advanceUntilIdle()
            fakeApi.postsRequests.clear()
            fakeApi.responseDelayMillis = 1000

            viewModel.postList.load()
            runCurrent()
            viewModel.postList.load()
            advanceUntilIdle()

            assertEquals(1, fakeApi.postsRequests.size)
        }

    @Test
    fun loadPosts_clearsTheErrorOnTheNextLoad() =
        runTest {
            fakeApi.shouldThrow = Exception("No connection")
            viewModel.postList.load()
            advanceUntilIdle()
            assertEquals("No connection", viewModel.postList.state.value.error)

            fakeApi.shouldThrow = null
            viewModel.postList.load()
            advanceUntilIdle()

            assertNull(viewModel.postList.state.value.error)
        }

    @Test
    fun loadPosts_filtersNsfwPostsWhenDisabled() =
        runTest {
            settingsRepo.setNsfwEnabled(false)
            viewModel.postList.load()
            advanceUntilIdle()
            val posts = viewModel.postList.state.value.posts
            assertTrue(posts.all { !it.isNsfw })
        }

    @Test
    fun loadPosts_includesNsfwPostsWhenEnabled() =
        runTest {
            settingsRepo.setNsfwEnabled(true)
            viewModel.postList.load()
            advanceUntilIdle()
            assertNull(viewModel.postList.state.value.error)
        }

    @Test
    fun loadPosts_setsAfterAndHasMore() =
        runTest {
            viewModel.postList.load()
            advanceUntilIdle()
            val state = viewModel.postList.state.value
            assertNull(state.error)
        }

    // ==================== Loading More Posts ====================

    @Test
    fun loadMorePosts_keepsThePostsWhenTheNextPageFails() =
        runTest {
            fakeApi.postsResult = createTestListing(items = listOf(createTestPost(id = "p1")), after = "t3_p1")
            viewModel.postList.load()
            advanceUntilIdle()
            fakeApi.shouldThrow = Exception("No connection")

            viewModel.postList.loadMore()
            advanceUntilIdle()

            assertEquals(
                listOf("p1"),
                viewModel.postList.state.value.posts
                    .map { it.id },
            )
            assertFalse(viewModel.postList.state.value.isLoadingMore)
        }

    @Test
    fun loadPosts_fillsInPostsSentWithoutTheirDetails() =
        runTest {
            // The subreddit leaves the thumbnail out of its own pages, so it's fetched with the post.
            val sparse = createTestPost(id = "p1").copy(subredditHidesMedia = true)
            fakeApi.fullPosts["p1"] = sparse.copy(thumbnail = "https://example.com/thumb.jpg")

            loadPosts(sparse)

            assertEquals(
                "https://example.com/thumb.jpg",
                viewModel.postList.state.value.posts
                    .single()
                    .thumbnail,
            )
        }

    @Test
    fun previewsThatLoadAfterARefresh_keepTheRefreshedPosts() =
        runTest {
            val sparse = createTestPost(id = "p1", score = 1).copy(subredditHidesMedia = true)
            fakeApi.fullPosts["p1"] = sparse.copy(thumbnail = "https://example.com/thumb.jpg")
            val answer = CompletableDeferred<Unit>()
            fakeApi.slowPosts["p1"] = answer
            loadPosts(sparse)

            fakeApi.postsResult = createTestListing(items = listOf(sparse.copy(score = 2)))
            viewModel.postList.load(forceRefresh = true)
            advanceUntilIdle()
            answer.complete(Unit)
            advanceUntilIdle()

            val post =
                viewModel.postList.state.value.posts
                    .single()
            assertEquals(2, post.score)
            assertEquals("https://example.com/thumb.jpg", post.thumbnail)
        }

    // The first five posts are requested together, and the rest once those are answered.
    private fun TestScope.loadSevenPostsWithSlowPreviews(): CompletableDeferred<Unit> {
        val posts = (1..7).map { createTestPost(id = "p$it").copy(subredditHidesMedia = true) }
        val answer = CompletableDeferred<Unit>()
        posts.forEach { fakeApi.fullPosts[it.id] = it.copy(thumbnail = "https://example.com/thumb.jpg") }
        fakeApi.slowPosts["p1"] = answer
        loadPosts(*posts.toTypedArray())
        return answer
    }

    @Test
    fun refresh_stopsLoadingThePreviewsOfTheOldList() =
        runTest {
            val answer = loadSevenPostsWithSlowPreviews()

            viewModel.postList.load(forceRefresh = true)
            advanceUntilIdle()
            answer.complete(Unit)
            advanceUntilIdle()

            assertEquals(1, fakeApi.postRequests.count { it == "p6" })
            assertTrue(
                viewModel.postList.state.value.posts
                    .all { it.hasPreviewData },
            )
        }

    @Test
    fun newSort_stopsLoadingThePreviewsOfTheOldList() =
        runTest {
            val answer = loadSevenPostsWithSlowPreviews()
            fakeApi.postsResult = createTestListing(items = listOf(createTestPost(id = "other")))

            viewModel.postList.setSort(PostSort.NEW)
            advanceUntilIdle()
            answer.complete(Unit)
            advanceUntilIdle()

            assertFalse("p6" in fakeApi.postRequests)
        }

    @Test
    fun loadMorePosts_appendsToExistingPosts() =
        runTest {
            viewModel.postList.load()
            advanceUntilIdle()
            val initialCount = viewModel.postList.state.value.posts.size

            viewModel.postList.loadMore()
            advanceUntilIdle()

            assertTrue(viewModel.postList.state.value.posts.size >= initialCount)
        }

    @Test
    fun loadMorePosts_preventsLoadWhenNoMore() =
        runTest {
            viewModel.postList.load()
            advanceUntilIdle()

            viewModel.postList.loadMore()
            advanceUntilIdle()

            assertFalse(viewModel.postList.state.value.isLoadingMore)
        }

    @Test
    fun loadMorePosts_preventsMultipleConcurrentLoads() =
        runTest {
            viewModel.postList.load()
            advanceUntilIdle()

            viewModel.postList.loadMore()
            viewModel.postList.loadMore()
            advanceUntilIdle()

            assertFalse(viewModel.postList.state.value.isLoadingMore)
        }

    // ==================== Sorting ====================

    @Test
    fun setSort_changesCurrentSort() =
        runTest {
            viewModel.postList.setSort(PostSort.NEW)
            advanceUntilIdle()
            assertEquals(PostSort.NEW, viewModel.postList.state.value.currentSort)
        }

    @Test
    fun setSort_clearsPostsAndAfter() =
        runTest {
            viewModel.postList.load()
            advanceUntilIdle()

            viewModel.postList.setSort(PostSort.TOP)
            advanceUntilIdle()

            assertEquals(PostSort.TOP, viewModel.postList.state.value.currentSort)
        }

    @Test
    fun setSort_preventsDuplicateSort() =
        runTest {
            viewModel.postList.setSort(PostSort.HOT)
            advanceUntilIdle()

            viewModel.postList.setSort(PostSort.HOT)
            advanceUntilIdle()

            assertEquals(PostSort.HOT, viewModel.postList.state.value.currentSort)
        }

    // ==================== Time Filter ====================

    @Test
    fun setTimeFilter_changesCurrentTimeFilter() =
        runTest {
            viewModel.postList.setTimeFilter(TimeFilter.WEEK)
            advanceUntilIdle()
            assertEquals(TimeFilter.WEEK, viewModel.postList.state.value.currentTimeFilter)
        }

    @Test
    fun setTimeFilter_clearsPostsAndAfter() =
        runTest {
            viewModel.postList.load()
            advanceUntilIdle()

            viewModel.postList.setTimeFilter(TimeFilter.MONTH)
            advanceUntilIdle()

            assertEquals(TimeFilter.MONTH, viewModel.postList.state.value.currentTimeFilter)
        }

    @Test
    fun setTimeFilter_preventsDuplicateFilter() =
        runTest {
            viewModel.postList.setTimeFilter(TimeFilter.DAY)
            advanceUntilIdle()

            viewModel.postList.setTimeFilter(TimeFilter.DAY)
            advanceUntilIdle()

            assertEquals(TimeFilter.DAY, viewModel.postList.state.value.currentTimeFilter)
        }

    // ==================== Subscription ====================

    @Test
    fun toggleSubscribe_subscribesAndUnsubscribes() =
        runTest {
            fakeApi.subredditResult = createTestSubreddit(displayName = "Kotlin", isSubscribed = false)
            val viewModel = createViewModel()
            advanceUntilIdle()

            viewModel.toggleSubscribe()
            advanceUntilIdle()
            assertEquals(
                true,
                viewModel.uiState.value.subreddit
                    ?.isSubscribed,
            )

            viewModel.toggleSubscribe()
            advanceUntilIdle()
            assertEquals(
                false,
                viewModel.uiState.value.subreddit
                    ?.isSubscribed,
            )
            assertEquals(listOf("sub Kotlin", "unsub Kotlin"), fakeApi.subscriptionChanges)
        }

    @Test
    fun toggleSubscribe_keepsTheSubredditWhenItFails() =
        runTest {
            fakeApi.subredditResult = createTestSubreddit(displayName = "Kotlin", isSubscribed = false)
            fakeApi.subscribeResult = false
            val viewModel = createViewModel()
            advanceUntilIdle()

            viewModel.toggleSubscribe()
            advanceUntilIdle()

            assertEquals(
                false,
                viewModel.uiState.value.subreddit
                    ?.isSubscribed,
            )
        }

    @Test
    fun toggleSubscribe_beforeTheSubredditLoadsDoesNothing() =
        runTest {
            advanceUntilIdle()

            viewModel.toggleSubscribe()
            advanceUntilIdle()

            assertTrue(fakeApi.subscriptionChanges.isEmpty())
        }

    // ==================== Voting ====================

    @Test
    fun vote_upvote_updatesPost() =
        runTest {
            loadPosts(createTestPost(id = "1", score = 100, likes = null))

            actionRepo.vote(
                viewModel.postList.state.value.posts
                    .first(),
                1,
            )
            advanceUntilIdle()

            val post =
                viewModel.postList.state.value.posts
                    .single()
            assertEquals(true, post.likes)
            assertEquals(101, post.score)
        }

    @Test
    fun vote_downvote_updatesPost() =
        runTest {
            loadPosts(createTestPost(id = "1", score = 100, likes = null))

            actionRepo.vote(
                viewModel.postList.state.value.posts
                    .first(),
                -1,
            )
            advanceUntilIdle()

            val post =
                viewModel.postList.state.value.posts
                    .single()
            assertEquals(false, post.likes)
            assertEquals(99, post.score)
        }

    @Test
    fun vote_clearVote_updatesPost() =
        runTest {
            loadPosts(createTestPost(id = "1", score = 101, likes = true))

            actionRepo.vote(
                viewModel.postList.state.value.posts
                    .first(),
                0,
            )
            advanceUntilIdle()

            val post =
                viewModel.postList.state.value.posts
                    .single()
            assertNull(post.likes)
            assertEquals(100, post.score)
        }

    // ==================== Saving ====================

    @Test
    fun save_savesPost() =
        runTest {
            loadPosts(createTestPost(id = "1", isSaved = false))

            actionRepo.toggleSave(
                viewModel.postList.state.value.posts
                    .first(),
            )
            advanceUntilIdle()

            assertTrue(
                viewModel.postList.state.value.posts
                    .single()
                    .isSaved,
            )
        }

    // ==================== Hiding ====================

    @Test
    fun hide_removesPostFromList() =
        runTest {
            loadPosts(createTestPost(id = "1"), createTestPost(id = "2"))

            actionRepo.toggleHide(
                viewModel.postList.state.value.posts
                    .first(),
            )
            advanceUntilIdle()

            assertEquals(
                listOf("2"),
                viewModel.postList.state.value.posts
                    .map { it.id },
            )
        }

    // ==================== Post Updates ====================

    // These change the post through the repository, as another screen would, so only its changes reach the list.

    @Test
    fun changesFromOtherScreens_updateThePost() =
        runTest {
            loadPosts(createTestPost(id = "1", likes = null), createTestPost(id = "2", likes = null))

            actionRepo.vote(
                viewModel.postList.state.value.posts
                    .first(),
                1,
            )
            advanceUntilIdle()

            assertEquals(
                listOf(true, null),
                viewModel.postList.state.value.posts
                    .map { it.likes },
            )
        }

    @Test
    fun changesFromOtherScreens_removeAHiddenPost() =
        runTest {
            loadPosts(createTestPost(id = "1"), createTestPost(id = "2"))

            actionRepo.toggleHide(
                viewModel.postList.state.value.posts
                    .first(),
            )
            advanceUntilIdle()

            assertEquals(
                listOf("2"),
                viewModel.postList.state.value.posts
                    .map { it.id },
            )
        }

    // ==================== Login State ====================

    @Test
    fun loggingIn_updatesIsLoggedIn() =
        runTest {
            advanceUntilIdle()
            assertFalse(viewModel.uiState.value.isLoggedIn)

            fakeApi.meResult = createTestUser()
            userRepo.loadCurrentUser()
            advanceUntilIdle()

            assertTrue(viewModel.uiState.value.isLoggedIn)
        }

    private fun createViewModel(): SubredditViewModel =
        SubredditViewModel("kotlin", subredditRepo, postRepo, actionRepo, userRepo, settingsRepo)

    // Loads the post list with [posts], so the tests that act on a post have one.
    private fun TestScope.loadPosts(vararg posts: Post) {
        fakeApi.postsResult = createTestListing(items = posts.toList())
        viewModel.postList.load()
        advanceUntilIdle()
    }
}
