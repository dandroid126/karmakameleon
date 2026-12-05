package com.karmakameleon.shared.ui.profile

import com.karmakameleon.shared.FakeRedditApi
import com.karmakameleon.shared.createTestUser
import com.karmakameleon.shared.data.repository.UserRepository
import com.karmakameleon.shared.domain.model.Trophy
import com.karmakameleon.shared.testActionRepository
import com.karmakameleon.shared.testing.FakeAuthManager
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
import kotlin.test.assertTrue

/** The About tab's trophies, which load the first time the tab opens (#188). */
@OptIn(ExperimentalCoroutinesApi::class)
class ProfileViewModelAboutTest {
    private val fakeAuthManager = FakeAuthManager()
    private val fakeApi = FakeRedditApi(fakeAuthManager)

    // Made on first use, after setup sets the Main dispatcher, which the view model starts collecting on.
    private val viewModel by lazy {
        ProfileViewModel(UserRepository(fakeApi, fakeAuthManager), testActionRepository(fakeApi), fakeAuthManager)
    }

    private val trophy = Trophy(name = "Verified Email", description = null, iconUrl = null, grantedAt = null)

    @BeforeTest
    fun setup() {
        Dispatchers.setMain(StandardTestDispatcher())
        fakeApi.userResult = createTestUser(name = "someone")
        fakeApi.trophiesResult = listOf(trophy)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun TestScope.showSomeone() {
        viewModel.showProfile("someone", "testuser")
        advanceUntilIdle()
    }

    @Test
    fun openingAbout_loadsTheTrophies_once() =
        runTest {
            showSomeone()
            assertTrue(fakeApi.trophyRequests.isEmpty())

            viewModel.setSelectedTab(ProfileTab.ABOUT)
            advanceUntilIdle()
            viewModel.setSelectedTab(ProfileTab.POSTS)
            viewModel.setSelectedTab(ProfileTab.ABOUT)
            advanceUntilIdle()

            assertEquals(listOf(trophy), viewModel.uiState.value.trophies)
            assertEquals(listOf("someone"), fakeApi.trophyRequests)
        }

    @Test
    fun refreshingAbout_reloadsTheTrophies() =
        runTest {
            showSomeone()
            viewModel.setSelectedTab(ProfileTab.ABOUT)
            advanceUntilIdle()
            val newTrophy = trophy.copy(name = "Five-Year Club")
            fakeApi.trophiesResult = listOf(trophy, newTrophy)

            viewModel.refresh()
            advanceUntilIdle()

            assertEquals(listOf(trophy, newTrophy), viewModel.uiState.value.trophies)
        }

    @Test
    fun trophiesThatFailToLoad_areLeftOut() =
        runTest {
            showSomeone()
            fakeApi.shouldThrow = Exception("No connection")

            viewModel.setSelectedTab(ProfileTab.ABOUT)
            advanceUntilIdle()

            assertTrue(
                viewModel.uiState.value.trophies
                    .isEmpty(),
            )
            // Only the profile's own load shows errors: the trophies only add to the tab.
            assertEquals(null, viewModel.uiState.value.errorMessage)
        }

    @Test
    fun reopeningAbout_triesTrophiesThatFailedAgain() =
        runTest {
            showSomeone()
            fakeApi.shouldThrow = Exception("No connection")
            viewModel.setSelectedTab(ProfileTab.ABOUT)
            advanceUntilIdle()
            fakeApi.shouldThrow = null

            viewModel.setSelectedTab(ProfileTab.POSTS)
            viewModel.setSelectedTab(ProfileTab.ABOUT)
            advanceUntilIdle()

            assertEquals(listOf(trophy), viewModel.uiState.value.trophies)
        }

    // The old profile's trophies, answered after the new profile is shown, used to show on it.
    @Test
    fun anotherProfile_dropsTheTrophiesStillLoading() =
        runTest {
            showSomeone()
            fakeApi.userRequestDelays += 1_000L
            viewModel.setSelectedTab(ProfileTab.ABOUT)
            runCurrent()

            fakeApi.userResult = createTestUser(name = "other")
            viewModel.showProfile("other", "testuser")
            advanceUntilIdle()

            assertTrue(
                viewModel.uiState.value.trophies
                    .isEmpty(),
            )
        }
}
