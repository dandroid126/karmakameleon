package com.karmakameleon.shared.ui.profile

import com.karmakameleon.shared.FakeRedditApi
import com.karmakameleon.shared.createTestListing
import com.karmakameleon.shared.createTestPost
import com.karmakameleon.shared.createTestUser
import com.karmakameleon.shared.data.repository.UserRepository
import com.karmakameleon.shared.domain.model.PostSort
import com.karmakameleon.shared.testActionRepository
import com.karmakameleon.shared.testing.FakeAuthManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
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

/** Which profile the screen shows, and that showing it again keeps what it loaded (#188). */
@OptIn(ExperimentalCoroutinesApi::class)
class ProfileViewModelShowProfileTest {
    private val fakeAuthManager = FakeAuthManager()
    private val fakeApi = FakeRedditApi(fakeAuthManager)

    // Made on first use, after setup sets the Main dispatcher, which the view model starts collecting on.
    private val viewModel by lazy {
        ProfileViewModel(UserRepository(fakeApi, fakeAuthManager), testActionRepository(fakeApi), fakeAuthManager)
    }

    @BeforeTest
    fun setup() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun showProfile_again_keepsWhatItLoaded() =
        runTest {
            fakeApi.meResult = createTestUser(name = "testuser")
            fakeApi.userPostsResult = createTestListing(items = listOf(createTestPost(id = "p1")))
            viewModel.showProfile("testuser", "testuser")
            advanceUntilIdle()
            viewModel.setSelectedTab(ProfileTab.COMMENTS)
            viewModel.setCommentsSort(PostSort.TOP)
            advanceUntilIdle()
            fakeApi.userContentRequests.clear()

            viewModel.showProfile("testuser", "testuser")
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertTrue(fakeApi.userContentRequests.isEmpty())
            assertEquals(ProfileTab.COMMENTS, state.selectedTab)
            assertEquals(PostSort.TOP, state.commentsSort)
            assertEquals(listOf("p1"), state.posts.items.map { it.id })
        }

    @Test
    fun showProfile_ofSomeoneElse_loadsTheirProfile() =
        runTest {
            fakeApi.userResult = createTestUser(name = "someone")
            viewModel.showProfile("someone", "testuser")
            advanceUntilIdle()

            assertFalse(viewModel.uiState.value.isOwnProfile)
            assertEquals(
                "someone",
                viewModel.uiState.value.user
                    ?.name,
            )
        }

    @Test
    fun showProfile_withAnotherAccount_startsOver() =
        runTest {
            fakeApi.userResult = createTestUser(name = "someone")
            viewModel.showProfile("someone", "testuser")
            advanceUntilIdle()
            viewModel.setSelectedTab(ProfileTab.COMMENTS)
            fakeApi.userContentRequests.clear()

            viewModel.showProfile("someone", "other")
            advanceUntilIdle()

            assertEquals(ProfileTab.POSTS, viewModel.uiState.value.selectedTab)
            assertEquals(listOf("submitted"), fakeApi.userContentRequests.map { it.list })
        }

    @Test
    fun showProfile_loggedOut_clearsTheProfile() =
        runTest {
            fakeApi.meResult = createTestUser(name = "testuser")
            viewModel.showProfile("testuser", "testuser")
            advanceUntilIdle()

            viewModel.showProfile(null, null)
            advanceUntilIdle()

            assertNull(viewModel.uiState.value.account)
            assertFalse(viewModel.uiState.value.isOwnProfile)
        }

    @Test
    fun showProfile_again_triesAProfileThatFailedAgain() =
        runTest {
            viewModel.showProfile("someone", "testuser")
            advanceUntilIdle()
            fakeApi.userResult = createTestUser(name = "someone")

            viewModel.showProfile("someone", "testuser")
            advanceUntilIdle()

            assertEquals(
                "someone",
                viewModel.uiState.value.user
                    ?.name,
            )
        }

    // The old account's profile, answered after the new one's, used to replace it.
    @Test
    fun showProfile_withAnotherAccountWhileTheOldOneLoads_showsTheNewOne() =
        runTest {
            fakeApi.meResult = createTestUser(name = "old")
            fakeApi.userRequestDelays += 1_000L
            viewModel.showProfile("old", "old")
            runCurrent()
            fakeApi.meResult = createTestUser(name = "new")

            viewModel.showProfile("new", "new")
            advanceUntilIdle()

            assertEquals(
                "new",
                viewModel.uiState.value.account
                    ?.name,
            )
            assertEquals(listOf("new"), fakeApi.userContentRequests.map { it.username })
        }
}
