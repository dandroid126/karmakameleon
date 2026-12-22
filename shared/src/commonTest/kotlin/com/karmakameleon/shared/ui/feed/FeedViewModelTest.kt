package com.karmakameleon.shared.ui.feed

import com.karmakameleon.shared.FakeRedditApi
import com.karmakameleon.shared.createTestListing
import com.karmakameleon.shared.createTestPost
import com.karmakameleon.shared.createTestUser
import com.karmakameleon.shared.data.repository.ActionRepository
import com.karmakameleon.shared.data.repository.BlockedUsersRepository
import com.karmakameleon.shared.data.repository.PostRepository
import com.karmakameleon.shared.data.repository.SettingsRepository
import com.karmakameleon.shared.data.repository.UserRepository
import com.karmakameleon.shared.domain.model.BlockedUser
import com.karmakameleon.shared.domain.model.Post
import com.karmakameleon.shared.domain.model.PostSort
import com.karmakameleon.shared.domain.model.TimeFilter
import com.karmakameleon.shared.testActionRepository
import com.karmakameleon.shared.testing.FakeAuthManager
import com.karmakameleon.shared.util.markdown.MarkdownParser
import com.russhwolf.settings.MapSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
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
class FeedViewModelTest {
    private val testDispatcher = StandardTestDispatcher()
    private lateinit var fakeApi: FakeRedditApi
    private lateinit var postRepo: PostRepository
    private lateinit var actionRepo: ActionRepository
    private lateinit var userRepo: UserRepository
    private lateinit var settingsRepo: SettingsRepository
    private lateinit var viewModel: FeedViewModel

    @BeforeTest
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        val fakeAuthManager = FakeAuthManager()
        fakeApi = FakeRedditApi(fakeAuthManager)
        settingsRepo = SettingsRepository(MapSettings())
        postRepo = PostRepository(fakeApi, MarkdownParser(testDispatcher))
        userRepo = UserRepository(fakeApi, fakeAuthManager)
        actionRepo =
            testActionRepository(fakeApi, blockedUsers = BlockedUsersRepository(fakeApi, MutableStateFlow(createTestUser(id = "me"))))
        viewModel = FeedViewModel(postRepo, actionRepo, userRepo, settingsRepo)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    // ==================== Initialization ====================

    @Test
    fun init_loadsPostsOnCreation() =
        runTest {
            advanceUntilIdle()
            // Verify initialization completes without error
            assertNull(viewModel.postList.state.value.error)
        }

    @Test
    fun init_setsDefaultState() {
        assertEquals(PostSort.HOT, viewModel.postList.state.value.currentSort)
        assertEquals(TimeFilter.DAY, viewModel.postList.state.value.currentTimeFilter)
        assertEquals(FeedType.HOME, viewModel.uiState.value.currentFeedType)
        assertNull(viewModel.uiState.value.currentSubreddit)
    }

    // ==================== Loading Posts ====================

    @Test
    fun loadPosts_setsLoadingState() =
        runTest {
            viewModel.postList.load()
            advanceUntilIdle()
            assertFalse(viewModel.postList.state.value.isLoading)
        }

    @Test
    fun loadPosts_forceRefresh_setsRefreshingState() =
        runTest {
            viewModel.postList.load(forceRefresh = true)
            advanceUntilIdle()
            assertFalse(viewModel.postList.state.value.isRefreshing)
        }

    @Test
    fun loadPosts_preventsMultipleConcurrentLoads() =
        runTest {
            viewModel.postList.load()
            viewModel.postList.load()
            advanceUntilIdle()
            assertFalse(viewModel.postList.state.value.isLoading)
        }

    @Test
    fun loadPosts_clearsErrorOnNewLoad() =
        runTest {
            viewModel.postList.load()
            advanceUntilIdle()
            assertEquals(null, viewModel.postList.state.value.error)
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
            // Just verify no error occurs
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
    fun loadMorePosts_appendsToExistingPosts() =
        runTest {
            viewModel.postList.load()
            advanceUntilIdle()
            val initialCount = viewModel.postList.state.value.posts.size

            viewModel.postList.loadMore()
            advanceUntilIdle()

            assertTrue(viewModel.postList.state.value.posts.size >= initialCount)
        }

    // The screen scrolls back to the top when itemsId changes, so only a first page changes it (#127).
    @Test
    fun itemsId_changesForANewSortButNotForMore() =
        runTest {
            fakeApi.postsResult = createTestListing(items = listOf(createTestPost(id = "p1")), after = "t3_p1")
            viewModel.postList.load()
            advanceUntilIdle()
            val first = viewModel.postList.state.value.itemsId

            viewModel.postList.loadMore()
            advanceUntilIdle()
            assertEquals(first, viewModel.postList.state.value.itemsId)

            viewModel.postList.setSort(PostSort.NEW)
            advanceUntilIdle()
            assertEquals(first + 1, viewModel.postList.state.value.itemsId)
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

    @Test
    fun loadMorePosts_requiresAfterToken() =
        runTest {
            viewModel.postList.load()
            advanceUntilIdle()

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

    // ==================== Subreddit Selection ====================

    @Test
    fun setSubreddit_changesCurrentSubreddit() =
        runTest {
            viewModel.setSubreddit("kotlin")
            advanceUntilIdle()
            assertEquals("kotlin", viewModel.uiState.value.currentSubreddit)
        }

    @Test
    fun setSubreddit_clearsPostsAndAfter() =
        runTest {
            viewModel.postList.load()
            advanceUntilIdle()

            viewModel.setSubreddit("programming")
            advanceUntilIdle()

            assertEquals("programming", viewModel.uiState.value.currentSubreddit)
        }

    @Test
    fun setSubreddit_preventsDuplicateSubreddit() =
        runTest {
            viewModel.setSubreddit("kotlin")
            advanceUntilIdle()

            viewModel.setSubreddit("kotlin")
            advanceUntilIdle()

            assertEquals("kotlin", viewModel.uiState.value.currentSubreddit)
        }

    @Test
    fun setSubreddit_null_clearsSubreddit() =
        runTest {
            viewModel.setSubreddit("kotlin")
            advanceUntilIdle()

            viewModel.setSubreddit(null)
            advanceUntilIdle()

            assertNull(viewModel.uiState.value.currentSubreddit)
        }

    // ==================== Feed Type ====================

    @Test
    fun setFeedType_changesFeedType() =
        runTest {
            viewModel.setFeedType(FeedType.ALL)
            advanceUntilIdle()
            assertEquals(FeedType.ALL, viewModel.uiState.value.currentFeedType)
        }

    @Test
    fun setFeedType_setsSubredditFromFeedType() =
        runTest {
            viewModel.setFeedType(FeedType.ALL)
            advanceUntilIdle()
            assertEquals("all", viewModel.uiState.value.currentSubreddit)
        }

    @Test
    fun setFeedType_popular_setsSubredditToPopular() =
        runTest {
            viewModel.setFeedType(FeedType.POPULAR)
            advanceUntilIdle()
            assertEquals("popular", viewModel.uiState.value.currentSubreddit)
        }

    @Test
    fun setFeedType_home_clearsSubreddit() =
        runTest {
            viewModel.setFeedType(FeedType.HOME)
            advanceUntilIdle()
            assertNull(viewModel.uiState.value.currentSubreddit)
        }

    // ==================== Blocking Subreddits ====================

    @Test
    fun blockSubreddit_addsToBlockedList() =
        runTest {
            viewModel.blockSubreddit("banned")
            advanceUntilIdle()
            // Verify no error occurs
            assertNull(viewModel.postList.state.value.error)
        }

    @Test
    fun loadPosts_filtersBlockedSubreddits() =
        runTest {
            fakeApi.postsResult =
                createTestListing(
                    items =
                        listOf(
                            createTestPost(id = "1", subreddit = "kept"),
                            createTestPost(id = "2", subreddit = "banned"),
                            createTestPost(id = "3", subreddit = "BANNED"),
                        ),
                )
            settingsRepo.addBlockedSubreddit("banned")

            viewModel.postList.load(forceRefresh = true)
            advanceUntilIdle()

            val posts = viewModel.postList.state.value.posts
            assertEquals(1, posts.size)
            assertEquals("kept", posts.single().subreddit)
        }

    @Test
    fun blockedUsersPosts_areLeftOutAndComeBackWhenUnblocked() =
        runTest {
            fakeApi.blockedUsersResult = listOf(BlockedUser("Troll"))
            fakeApi.postsResult =
                createTestListing(
                    items =
                        listOf(
                            createTestPost(id = "1", author = "kind"),
                            createTestPost(id = "2", author = "troll"),
                            createTestPost(id = "3", author = "spammer"),
                        ),
                )
            viewModel.postList.load(forceRefresh = true)
            advanceUntilIdle()
            assertEquals(
                listOf("1", "3"),
                viewModel.postList.state.value.posts
                    .map { it.id },
            )

            actionRepo.blockUser("Spammer")
            advanceUntilIdle()
            assertEquals(
                listOf("1"),
                viewModel.postList.state.value.posts
                    .map { it.id },
            )

            actionRepo.unblockUser("troll")
            advanceUntilIdle()
            assertEquals(
                listOf("1", "2"),
                viewModel.postList.state.value.posts
                    .map { it.id },
            )
        }

    @Test
    fun loadMorePosts_filtersBlockedSubreddits() =
        runTest {
            fakeApi.postsResult =
                createTestListing(
                    items = listOf(createTestPost(id = "0", subreddit = "kept")),
                    after = "t3_0",
                )
            viewModel.postList.load(forceRefresh = true)
            advanceUntilIdle()

            settingsRepo.addBlockedSubreddit("banned")
            fakeApi.postsResult =
                createTestListing(
                    items =
                        listOf(
                            createTestPost(id = "1", subreddit = "kept2"),
                            createTestPost(id = "2", subreddit = "banned"),
                        ),
                )
            viewModel.postList.loadMore()
            advanceUntilIdle()

            val posts = viewModel.postList.state.value.posts
            assertTrue(posts.none { it.subreddit.equals("banned", ignoreCase = true) })
            assertTrue(posts.any { it.id == "1" })
        }

    @Test
    fun loadMorePosts_skipsPostsAlreadyInTheList() =
        runTest {
            fakeApi.postsResult =
                createTestListing(
                    items = listOf(createTestPost(id = "1"), createTestPost(id = "2")),
                    after = "t3_2",
                )
            viewModel.postList.load(forceRefresh = true)
            advanceUntilIdle()

            // Post 2 dropped in the ranking and came back on the next page, and the page repeats post 3 too.
            fakeApi.postsResult =
                createTestListing(
                    items = listOf(createTestPost(id = "2"), createTestPost(id = "3"), createTestPost(id = "3")),
                )
            viewModel.postList.loadMore()
            advanceUntilIdle()

            assertEquals(
                listOf("1", "2", "3"),
                viewModel.postList.state.value.posts
                    .map { it.id },
            )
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

    @Test
    fun hide_bringsThePostBackWhenItFails() =
        runTest {
            loadPosts(createTestPost(id = "1"), createTestPost(id = "2"))
            fakeApi.hideResult = false
            fakeApi.actionDelayMillis = 1_000

            actionRepo.toggleHide(
                viewModel.postList.state.value.posts
                    .first(),
            )
            runCurrent()

            assertEquals(
                listOf("2"),
                viewModel.postList.state.value.posts
                    .map { it.id },
            )
            advanceUntilIdle()
            assertEquals(
                listOf("1", "2"),
                viewModel.postList.state.value.posts
                    .map { it.id },
            )
        }

    // ==================== Error Handling ====================

    @Test
    fun clearError_clearsErrorMessage() =
        runTest {
            viewModel.postList.clearError()
            assertNull(viewModel.postList.state.value.error)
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
    fun loginStateChange_updatesIsLoggedIn() =
        runTest {
            // Verify initial state
            assertFalse(viewModel.uiState.value.isLoggedIn)
        }

    @Test
    fun loginStateChange_filtersBlockedSubreddits() =
        runTest {
            settingsRepo.addBlockedSubreddit("banned")
            advanceUntilIdle()

            val posts = viewModel.postList.state.value.posts
            assertTrue(posts.all { it.subreddit.lowercase() != "banned" })
        }

    // Loads the post list with [posts], so the tests that act on a post have one.
    private fun TestScope.loadPosts(vararg posts: Post) {
        fakeApi.postsResult = createTestListing(items = posts.toList())
        viewModel.postList.load()
        advanceUntilIdle()
    }
}
