package com.karmakameleon.shared.data.repository

import com.karmakameleon.shared.FakeRedditApi
import com.karmakameleon.shared.createTestUser
import com.karmakameleon.shared.domain.model.BlockedUser
import com.karmakameleon.shared.domain.model.User
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class BlockedUsersRepositoryTest {
    private val api = FakeRedditApi()
    private val account = MutableStateFlow<User?>(null)

    private fun TestScope.repository() =
        BlockedUsersRepository(api, account, CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler)))

    private fun BlockedUsersRepository.names() = blockedUsers.value.users.map { it.name }

    @Test
    fun loadsTheListWhenTheAccountLoads() =
        runTest {
            api.blockedUsersResult = listOf(BlockedUser("troll", 1_600_000_000))
            val repository = repository()
            assertEquals(0, api.blockedUsersRequests)

            account.value = createTestUser(id = "abc", name = "me")

            assertEquals(BlockedUsers(listOf(BlockedUser("troll", 1_600_000_000))), repository.blockedUsers.value)
            assertEquals("t2_abc", repository.accountFullname)
        }

    @Test
    fun showsTheMostRecentlyBlockedFirst() =
        runTest {
            api.blockedUsersResult =
                listOf(BlockedUser("undated"), BlockedUser("older", 1_600_000_000), BlockedUser("newer", 1_700_000_000))
            account.value = createTestUser()
            val repository = repository()

            assertEquals(listOf("newer", "older", "undated"), repository.names())

            repository.blocked("newest")
            assertEquals(listOf("newest", "newer", "older", "undated"), repository.names())
        }

    @Test
    fun loggingOut_dropsTheList() =
        runTest {
            api.blockedUsersResult = listOf(BlockedUser("troll"))
            account.value = createTestUser()
            val repository = repository()

            account.value = null

            assertEquals(BlockedUsers(), repository.blockedUsers.value)
            assertNull(repository.accountFullname)
        }

    @Test
    fun refresh_withoutAnAccount_doesNothing() =
        runTest {
            val repository = repository()

            repository.refresh()

            assertEquals(0, api.blockedUsersRequests)
            assertFalse(repository.blockedUsers.value.isLoading)
        }

    @Test
    fun aFailedLoad_saysWhyAndKeepsTheList() =
        runTest {
            api.blockedUsersResult = listOf(BlockedUser("troll"))
            account.value = createTestUser()
            val repository = repository()
            api.shouldThrow = IllegalStateException("HTTP 403")

            repository.refresh()

            assertEquals(BlockedUsers(listOf(BlockedUser("troll")), error = "HTTP 403"), repository.blockedUsers.value)
        }

    @Test
    fun showsThatItsLoading() =
        runTest {
            val answer = CompletableDeferred<List<BlockedUser>>()
            api.slowBlockedUsers += answer
            account.value = createTestUser()
            val repository = repository()

            assertTrue(repository.blockedUsers.value.isLoading)
            answer.complete(listOf(BlockedUser("troll")))
            assertEquals(BlockedUsers(listOf(BlockedUser("troll"))), repository.blockedUsers.value)
        }

    @Test
    fun aChangeWhileLoading_loadsAgain() =
        runTest {
            val stale = CompletableDeferred<List<BlockedUser>>()
            val fresh = CompletableDeferred<List<BlockedUser>>()
            api.slowBlockedUsers += listOf(stale, fresh)
            account.value = createTestUser()
            val repository = repository()

            repository.blocked("spammer")
            stale.complete(emptyList())
            assertEquals(listOf("spammer"), repository.names())
            fresh.complete(listOf(BlockedUser("spammer")))

            assertEquals(2, api.blockedUsersRequests)
            assertEquals(listOf("spammer"), repository.names())
        }

    @Test
    fun blockedAndUnblocked_ignoreCase() =
        runTest {
            account.value = createTestUser()
            val repository = repository()

            repository.blocked("Spammer")
            repository.blocked("spammer")
            assertEquals(listOf("Spammer"), repository.names())
            assertTrue(repository.blockedUsers.value.isBlocked("SPAMMER"))
            assertFalse(repository.blockedUsers.value.isBlocked(null))

            repository.unblocked("spammer")
            assertEquals(emptyList(), repository.names())
        }
}
