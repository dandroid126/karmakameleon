package com.karmakameleon.shared.data.repository

import com.karmakameleon.shared.data.api.RedditApi
import com.karmakameleon.shared.domain.model.BlockedUser
import com.karmakameleon.shared.domain.model.User
import com.karmakameleon.shared.util.runSuspendCatching
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The users the account has blocked, most recently blocked first, while [isLoading] them, or why loading them failed in
 * [error].
 */
data class BlockedUsers(
    val users: List<BlockedUser> = emptyList(),
    val isLoading: Boolean = false,
    val error: String? = null,
) {
    // In lowercase, since Reddit's usernames aren't case-sensitive. Screens ask about every post and comment they show.
    private val names = users.mapTo(HashSet()) { it.name.lowercase() }

    /** Whether [username] is blocked. Reddit's usernames aren't case-sensitive. */
    fun isBlocked(username: String?): Boolean = username != null && username.lowercase() in names
}

/**
 * The users the logged-in account has blocked on Reddit. They're loaded when the account loads and dropped when it
 * logs out. Blocking and unblocking go through [ActionRepository], which tells this list, so every screen sees it.
 *
 * Runs on the main thread, like [ActionRepository], so its state needs no locks.
 */
class BlockedUsersRepository(
    private val redditApi: RedditApi,
    private val currentAccount: StateFlow<User?>,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) {
    private val _blockedUsers = MutableStateFlow(BlockedUsers())
    val blockedUsers: StateFlow<BlockedUsers> = _blockedUsers.asStateFlow()

    private var load: Job? = null

    init {
        currentAccount
            .map { it?.name }
            .distinctUntilChanged()
            .onEach { name ->
                load?.cancel()
                _blockedUsers.value = BlockedUsers()
                if (name != null) refresh()
            }.launchIn(scope)
    }

    /** The fullname (`t2_…`) of the logged-in account, which Reddit needs to unblock someone. */
    val accountFullname: String?
        get() = currentAccount.value?.id?.let { "t2_$it" }

    /** Loads the list again from Reddit, like after blocking someone on another device. */
    fun refresh() {
        if (currentAccount.value == null) return
        load?.cancel()
        _blockedUsers.update { it.copy(isLoading = true, error = null) }
        load =
            scope.launch {
                runSuspendCatching { redditApi.getBlockedUsers() }
                    .onSuccess { users -> _blockedUsers.value = BlockedUsers(newestFirst(users)) }
                    .onFailure { e ->
                        _blockedUsers.update { it.copy(isLoading = false, error = e.message ?: "Couldn't load blocked users") }
                    }
            }
    }

    /** Adds [username], whom Reddit has just blocked. */
    internal fun blocked(username: String) {
        if (_blockedUsers.value.isBlocked(username)) return
        _blockedUsers.update { it.copy(users = listOf(BlockedUser(username)) + it.users) }
        reloadIfLoading()
    }

    /** Takes out [username], whom Reddit has just unblocked. */
    internal fun unblocked(username: String) {
        _blockedUsers.update { state -> state.copy(users = state.users.filterNot { it.name.equals(username, ignoreCase = true) }) }
        reloadIfLoading()
    }

    // Reddit says when each user was blocked, but not that its list is in any order. One without a date goes last.
    private fun newestFirst(users: List<BlockedUser>): List<BlockedUser> = users.sortedByDescending { it.blockedAt ?: Long.MIN_VALUE }

    // A list Reddit sent before the change could leave it out, so ask again: Reddit has it now.
    private fun reloadIfLoading() {
        if (load?.isActive == true) refresh()
    }
}
