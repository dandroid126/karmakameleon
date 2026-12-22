package com.karmakameleon.shared.ui.post

import com.karmakameleon.shared.FakeRedditApi
import com.karmakameleon.shared.createTestComment
import com.karmakameleon.shared.createTestPost
import com.karmakameleon.shared.createTestUser
import com.karmakameleon.shared.data.api.CommentOrMore
import com.karmakameleon.shared.data.repository.BlockedUsersRepository
import com.karmakameleon.shared.data.repository.PostRepository
import com.karmakameleon.shared.data.repository.SettingsRepository
import com.karmakameleon.shared.data.repository.UserRepository
import com.karmakameleon.shared.testActionRepository
import com.karmakameleon.shared.testing.FakeAuthManager
import com.karmakameleon.shared.ui.comment.CommentViewModel
import com.karmakameleon.shared.ui.comment.FlatCommentItem
import com.karmakameleon.shared.util.markdown.MarkdownParser
import com.russhwolf.settings.MapSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

// How the post's comments show the users the account has blocked.
@OptIn(ExperimentalCoroutinesApi::class)
class PostDetailViewModelBlockingTest {
    private val testDispatcher = StandardTestDispatcher()
    private val authManager = FakeAuthManager()
    private val fakeApi = FakeRedditApi(authManager)

    // Made on first use, after setup sets the Main dispatcher, which it sends its requests on.
    private val actionRepo by lazy {
        testActionRepository(fakeApi, blockedUsers = BlockedUsersRepository(fakeApi, MutableStateFlow(createTestUser(id = "me"))))
    }

    @BeforeTest
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        fakeApi.postWithCommentsResult =
            createTestPost(id = "abc123") to
            listOf(
                CommentOrMore.CommentItem(createTestComment(id = "c1", author = "troll")),
                CommentOrMore.CommentItem(createTestComment(id = "c2", author = "kind")),
            )
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun createViewModel(): PostDetailViewModel {
        val settingsRepo = SettingsRepository(MapSettings())
        return PostDetailViewModel(
            PostDetailTarget("kotlin", "abc123"),
            PostRepository(fakeApi, MarkdownParser(testDispatcher)),
            actionRepo,
            CommentViewModel(actionRepo),
            UserRepository(fakeApi, authManager),
            settingsRepo,
        )
    }

    private fun PostDetailViewModel.blockedCommentIds(): List<String> =
        commentViewModel
            .getFlattenedComments()
            .filterIsInstance<FlatCommentItem.CommentEntry>()
            .filter { it.isBlocked }
            .map { it.comment.id }

    @Test
    fun blockingAnAuthor_collapsesTheirCommentsAtOnce_andUnblockingShowsThemAgain() =
        runTest {
            val viewModel = createViewModel()
            advanceUntilIdle()
            assertEquals(emptyList(), viewModel.blockedCommentIds())

            actionRepo.blockUser("Troll")
            advanceUntilIdle()
            assertEquals(listOf("c1"), viewModel.blockedCommentIds())

            actionRepo.unblockUser("troll")
            advanceUntilIdle()
            assertEquals(emptyList(), viewModel.blockedCommentIds())
        }
}
