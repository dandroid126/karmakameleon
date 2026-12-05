package com.karmakameleon.shared.ui.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.karmakameleon.shared.data.api.AuthManager
import com.karmakameleon.shared.data.api.OAuthRedirect
import com.karmakameleon.shared.data.repository.ActionRepository
import com.karmakameleon.shared.data.repository.ItemChanges
import com.karmakameleon.shared.data.repository.UserRepository
import com.karmakameleon.shared.data.repository.withChanges
import com.karmakameleon.shared.data.repository.withCommentChanges
import com.karmakameleon.shared.data.repository.withPostChanges
import com.karmakameleon.shared.domain.model.Comment
import com.karmakameleon.shared.domain.model.Listing
import com.karmakameleon.shared.domain.model.Post
import com.karmakameleon.shared.domain.model.PostSort
import com.karmakameleon.shared.domain.model.TimeFilter
import com.karmakameleon.shared.domain.model.Trophy
import com.karmakameleon.shared.domain.model.User
import com.karmakameleon.shared.ui.PagedList
import com.karmakameleon.shared.ui.comment.CommentViewModel
import com.karmakameleon.shared.ui.plusNew
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch

data class ProfileUiState(
    val account: User? = null,
    val user: User? = null,
    val posts: PagedList<Post> = PagedList(),
    val comments: PagedList<Comment> = PagedList(),
    val savedPosts: PagedList<Post> = PagedList(),
    val savedComments: PagedList<Comment> = PagedList(),
    val upvotedPosts: PagedList<Post> = PagedList(),
    val downvotedPosts: PagedList<Post> = PagedList(),
    // The About tab's trophies. Empty until they load, and if they fail to, which leaves the section out.
    val trophies: List<Trophy> = emptyList(),
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val error: String? = null,
    val isLoggedIn: Boolean = false,
    val selectedTab: ProfileTab = ProfileTab.POSTS,
    val postsSort: PostSort = PostSort.NEW,
    val postsTimeFilter: TimeFilter = TimeFilter.ALL,
    val commentsSort: PostSort = PostSort.NEW,
    val commentsTimeFilter: TimeFilter = TimeFilter.ALL,
    val authUrl: String? = null,
    val isOwnProfile: Boolean = false,
    val errorMessage: String? = null,
    val clientId: String = "",
    val redirectUri: String = AuthManager.DEFAULT_REDIRECT_URI,
    val isSigningIn: Boolean = false,
    // True once a sign-in succeeds, until the screen has acted on it (see consumeSignedIn).
    val signedIn: Boolean = false,
    val savedContentType: SavedContentType = SavedContentType.POSTS,
)

enum class ProfileTab(
    val displayName: String,
) {
    POSTS("Posts"),
    COMMENTS("Comments"),
    SAVED("Saved"),
    UPVOTED("Upvoted"),
    DOWNVOTED("Downvoted"),
    ABOUT("About"),
}

/** The profile's paged lists. */
enum class ProfileList {
    POSTS,
    COMMENTS,
    SAVED_POSTS,
    SAVED_COMMENTS,
    UPVOTED,
    DOWNVOTED,
}

enum class SavedContentType(
    val displayName: String,
) {
    POSTS("Posts"),
    COMMENTS("Comments"),
}

// Shows the posts and comments with the user's votes and saves from [ActionRepository] on top. One the user unsaves
// stays in the saved lists until they're reloaded, so tapping save again brings it back.
class ProfileViewModel(
    private val userRepository: UserRepository,
    private val actionRepository: ActionRepository,
    private val authManager: AuthManager,
) : ViewModel() {
    val commentViewModel = CommentViewModel(actionRepository)

    private val _uiState = MutableStateFlow(initialState())
    val uiState: StateFlow<ProfileUiState> = _uiState.asStateFlow()

    private var pendingLoginState: String? = null

    // The profile asked for last, as the username and the account it was asked for with, so showing the screen again
    // keeps what it had loaded.
    private var shownProfile: Pair<String?, String?>? = null

    // The profile's load still running, so a newer one, or clearing the profile, can stop it. Left running, it would show
    // the profile it loaded in place of the one shown now.
    private var profileJob: Job? = null

    // The user whose trophies were loaded or are loading, and that load, so opening the About tab again doesn't repeat it.
    private var trophiesUsername: String? = null
    private var trophiesJob: Job? = null

    // The load running for each list, so a newer one can replace it.
    private val listJobs = mutableMapOf<ListSource<*>, Job>()

    // Follows the account, like the other screens, so another user's profile can be voted on and replied to too (#87).
    init {
        viewModelScope.launch {
            userRepository.isLoggedIn.collect { isLoggedIn -> _uiState.update { it.copy(isLoggedIn = isLoggedIn) } }
        }
        viewModelScope.launch {
            actionRepository.changes.collect { changes ->
                _uiState.update { it.withChanges(changes) }
                commentViewModel.showChanges(changes)
            }
        }
    }

    // Clearing the data keeps whether you're logged in, which is about the account, not the profile shown.
    private fun initialState() =
        ProfileUiState(
            clientId = authManager.getClientId(),
            redirectUri = authManager.getRedirectUri(),
            isLoggedIn = userRepository.isLoggedIn.value,
        )

    fun clearAllData() {
        shownProfile = null
        profileJob?.cancel()
        trophiesJob?.cancel()
        trophiesUsername = null
        listJobs.values.forEach { it.cancel() }
        listJobs.clear()
        _uiState.value = initialState()
    }

    /**
     * Shows [username]'s profile, or the login prompt when it's null. [accountName] is the logged-in account's name: the
     * profile is the user's own when they match. Asked again for the same profile with the same account, it keeps what's
     * loaded, so going back to the screen lands where the user left it. A profile that failed to load is tried again.
     */
    fun showProfile(
        username: String?,
        accountName: String?,
    ) {
        val profile = username to accountName
        val state = _uiState.value
        val hasProfile = state.isLoading || (if (state.isOwnProfile) state.account else state.user) != null
        if (profile == shownProfile && (username == null || hasProfile)) return
        clearAllData()
        shownProfile = profile
        when (username) {
            null -> {}

            accountName -> {
                loadOwnProfile()
            }

            else -> {
                loadUserProfile(username)
            }
        }
    }

    fun clearErrorMessage() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    fun consumeSignedIn() {
        _uiState.update { it.copy(signedIn = false) }
    }

    fun setClientId(clientId: String) {
        authManager.setClientId(clientId)
        _uiState.update { it.copy(clientId = authManager.getClientId()) }
    }

    fun setRedirectUri(redirectUri: String) {
        authManager.setRedirectUri(redirectUri)
        _uiState.update { it.copy(redirectUri = authManager.getRedirectUri()) }
    }

    fun loadOwnProfile(forceRefresh: Boolean = false) {
        profileJob?.cancel()
        profileJob =
            viewModelScope.launch {
                _uiState.update {
                    it.copy(
                        isLoading = !forceRefresh,
                        isRefreshing = forceRefresh,
                        isOwnProfile = true,
                    )
                }
                val result = userRepository.loadCurrentUser()
                result.fold(
                    onSuccess = { account ->
                        _uiState.update {
                            it.copy(
                                account = account,
                                isLoading = false,
                                isRefreshing = false,
                            )
                        }
                        load(userPosts, account.name)
                    },
                    onFailure = { error ->
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                isRefreshing = false,
                                errorMessage = error.message,
                            )
                        }
                    },
                )
            }
    }

    fun loadUserProfile(
        username: String,
        forceRefresh: Boolean = false,
    ) {
        profileJob?.cancel()
        profileJob =
            viewModelScope.launch {
                _uiState.update {
                    it.copy(
                        isLoading = !forceRefresh,
                        isRefreshing = forceRefresh,
                        isOwnProfile = false,
                    )
                }
                val result = userRepository.getUser(username)
                result.fold(
                    onSuccess = { user ->
                        _uiState.update {
                            it.copy(
                                user = user,
                                isLoading = false,
                                isRefreshing = false,
                            )
                        }
                        load(userPosts, username)
                    },
                    onFailure = { error ->
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                isRefreshing = false,
                                errorMessage = error.message,
                            )
                        }
                    },
                )
            }
    }

    private fun getUsername(): String? =
        if (_uiState.value.isOwnProfile) {
            _uiState.value.account?.name
        } else {
            _uiState.value.user?.name
        }

    // How to read one paged list from the state, write it back, and fetch a page of it for a user.
    private class ListSource<T>(
        val get: (ProfileUiState) -> PagedList<T>,
        val set: (ProfileUiState, PagedList<T>) -> ProfileUiState,
        val id: (T) -> String,
        val fetchPage: suspend (username: String, after: String?) -> Result<Listing<T>>,
    ) {
        fun update(
            state: ProfileUiState,
            change: (PagedList<T>) -> PagedList<T>,
        ): ProfileUiState = set(state, change(get(state)))
    }

    private val userPosts =
        ListSource({ it.posts }, { state, list -> state.copy(posts = list) }, Post::id) { username, after ->
            userRepository.getUserPosts(username, _uiState.value.postsSort, _uiState.value.postsTimeFilter, after)
        }
    private val userComments =
        ListSource({ it.comments }, { state, list -> state.copy(comments = list) }, Comment::id) { username, after ->
            userRepository.getUserComments(username, _uiState.value.commentsSort, _uiState.value.commentsTimeFilter, after)
        }

    // The saved, upvoted and downvoted lists are the logged-in account's, so they don't need the username.
    private val savedPosts =
        ListSource({
            it.savedPosts
        }, { state, list -> state.copy(savedPosts = list) }, Post::id) { _, after -> userRepository.getSavedPosts(after) }
    private val savedComments =
        ListSource({ it.savedComments }, { state, list -> state.copy(savedComments = list) }, Comment::id) { _, after ->
            userRepository.getSavedComments(after)
        }
    private val upvotedPosts =
        ListSource({ it.upvotedPosts }, { state, list -> state.copy(upvotedPosts = list) }, Post::id) { _, after ->
            userRepository.getUpvotedPosts(after)
        }
    private val downvotedPosts =
        ListSource({ it.downvotedPosts }, { state, list -> state.copy(downvotedPosts = list) }, Post::id) { _, after ->
            userRepository.getDownvotedPosts(after)
        }

    // Loads the first page of a list, replacing a load or a next page still running for it. [clear] empties the list at
    // once, for a new sort or time filter. Otherwise, as on a refresh, its items stay until the new page replaces them,
    // and stay if that fails.
    private fun <T> load(
        source: ListSource<T>,
        username: String,
        clear: Boolean = false,
    ): Job {
        listJobs[source]?.cancel()
        _uiState.update { state ->
            source.update(state) {
                if (clear) PagedList(isLoading = true, itemsId = it.itemsId) else it.copy(isLoading = true, isLoadingMore = false)
            }
        }
        return viewModelScope
            .launch {
                val result = source.fetchPage(username, null)
                _uiState.update { state ->
                    result
                        .fold(
                            onSuccess = { listing ->
                                source.update(state) {
                                    it.copy(
                                        items = listing.items,
                                        after = listing.after,
                                        hasMore = listing.hasMore,
                                        isLoading = false,
                                        itemsId = it.itemsId + 1,
                                    )
                                }
                            },
                            onFailure = { error ->
                                source
                                    .update(state) { it.copy(isLoading = false) }
                                    .copy(errorMessage = error.message ?: "Failed to load")
                            },
                        ).withChanges(actionRepository.changes.value)
                }
            }.also { listJobs[source] = it }
    }

    fun loadMore(list: ProfileList) {
        when (list) {
            ProfileList.POSTS -> loadMore(userPosts)
            ProfileList.COMMENTS -> loadMore(userComments)
            ProfileList.SAVED_POSTS -> loadMore(savedPosts)
            ProfileList.SAVED_COMMENTS -> loadMore(savedComments)
            ProfileList.UPVOTED -> loadMore(upvotedPosts)
            ProfileList.DOWNVOTED -> loadMore(downvotedPosts)
        }
    }

    // Appends the next page of a list.
    private fun <T> loadMore(source: ListSource<T>) {
        val current = source.get(_uiState.value)
        if (!current.canLoadMore) return
        val username = getUsername() ?: return
        _uiState.update { state -> source.update(state) { it.copy(isLoadingMore = true) } }
        listJobs[source] =
            viewModelScope.launch {
                val result = source.fetchPage(username, current.after)
                _uiState.update { state ->
                    source
                        .update(state) { list ->
                            result.fold(
                                onSuccess = { listing ->
                                    list.copy(
                                        items = list.items.plusNew(listing.items, source.id),
                                        after = listing.after,
                                        hasMore = listing.hasMore,
                                        isLoadingMore = false,
                                    )
                                },
                                onFailure = { list.copy(isLoadingMore = false) },
                            )
                        }.withChanges(actionRepository.changes.value)
                }
            }
    }

    fun setSelectedTab(tab: ProfileTab) {
        _uiState.update { it.copy(selectedTab = tab) }
        val username = getUsername() ?: return
        when (tab) {
            ProfileTab.ABOUT -> {
                if (trophiesUsername != username) loadTrophies(username)
            }

            else -> {
                sourcesFor(tab).filter { it.get(_uiState.value).items.isEmpty() }.forEach { load(it, username) }
            }
        }
    }

    // The lists a tab shows.
    private fun sourcesFor(tab: ProfileTab): List<ListSource<*>> =
        when (tab) {
            ProfileTab.POSTS -> listOf(userPosts)
            ProfileTab.COMMENTS -> listOf(userComments)
            ProfileTab.SAVED -> listOf(savedPosts, savedComments)
            ProfileTab.UPVOTED -> listOf(upvotedPosts)
            ProfileTab.DOWNVOTED -> listOf(downvotedPosts)
            ProfileTab.ABOUT -> emptyList()
        }

    fun setPostsSort(sort: PostSort) {
        _uiState.update { it.copy(postsSort = sort) }
        val username = getUsername() ?: return
        load(userPosts, username, clear = true)
    }

    fun setPostsTimeFilter(timeFilter: TimeFilter) {
        _uiState.update { it.copy(postsTimeFilter = timeFilter) }
        val username = getUsername() ?: return
        load(userPosts, username, clear = true)
    }

    fun setCommentsSort(sort: PostSort) {
        _uiState.update { it.copy(commentsSort = sort) }
        val username = getUsername() ?: return
        load(userComments, username, clear = true)
    }

    fun setCommentsTimeFilter(timeFilter: TimeFilter) {
        _uiState.update { it.copy(commentsTimeFilter = timeFilter) }
        val username = getUsername() ?: return
        load(userComments, username, clear = true)
    }

    fun setSavedContentType(type: SavedContentType) {
        _uiState.update { it.copy(savedContentType = type) }
    }

    fun refresh() {
        val username = getUsername() ?: return
        when (val tab = _uiState.value.selectedTab) {
            ProfileTab.ABOUT -> {
                if (_uiState.value.isOwnProfile) loadOwnProfile(forceRefresh = true) else loadUserProfile(username, forceRefresh = true)
                loadTrophies(username)
            }

            // The lists keep their items, with the pull indicator spinning, until the new ones arrive.
            else -> {
                _uiState.update { it.copy(isRefreshing = true) }
                val jobs = sourcesFor(tab).map { load(it, username) }
                viewModelScope.launch {
                    jobs.joinAll()
                    _uiState.update { it.copy(isRefreshing = false) }
                }
            }
        }
    }

    // A failure keeps the trophies already shown, if any: they only add to the About tab. Opening the tab again tries
    // again, like an empty list or a profile that failed to load.
    private fun loadTrophies(username: String) {
        trophiesUsername = username
        trophiesJob?.cancel()
        trophiesJob =
            viewModelScope.launch {
                userRepository
                    .getTrophies(username)
                    .onSuccess { trophies -> _uiState.update { it.copy(trophies = trophies) } }
                    .onFailure { trophiesUsername = null }
            }
    }

    fun initiateLogin() {
        val state = generateState()
        pendingLoginState = state
        val authUrl = userRepository.getAuthorizationUrl(state)
        _uiState.update { it.copy(authUrl = authUrl) }
    }

    fun cancelLogin() {
        pendingLoginState = null
        _uiState.update { it.copy(authUrl = null) }
    }

    /**
     * Called for each page the login WebView is about to load. Returns true if [url] is Reddit's
     * redirect back to the app, in which case the WebView must not load it.
     */
    fun handleLoginRedirect(url: String): Boolean {
        val redirect = OAuthRedirect.parse(url, authManager.getRedirectUri()) ?: return false
        // The WebView can report the same redirect more than once; only the first one counts.
        val expectedState = pendingLoginState ?: return true
        pendingLoginState = null
        _uiState.update { it.copy(authUrl = null) }

        val code = redirect.code
        when {
            redirect.state != expectedState -> {
                showLoginError("Sign in failed. Please try again.")
            }

            redirect.error == "access_denied" -> {
                // The user declined on Reddit's page.
            }

            redirect.error != null -> {
                showLoginError("Sign in failed: ${redirect.error}")
            }

            code == null -> {
                showLoginError("Sign in failed. Please try again.")
            }

            else -> {
                _uiState.update { it.copy(isSigningIn = true) }
                viewModelScope.launch {
                    val success = userRepository.handleAuthCallback(code)
                    _uiState.update { it.copy(isSigningIn = false, signedIn = success) }
                    if (!success) showLoginError("Sign in failed. Check your client ID and redirect URI.")
                }
            }
        }
        return true
    }

    private fun showLoginError(message: String) {
        _uiState.update { it.copy(errorMessage = message) }
    }

    fun logout() {
        userRepository.logout()
        clearAllData()
    }

    private fun ProfileUiState.withChanges(changes: Map<String, ItemChanges>): ProfileUiState {
        fun PagedList<Post>.changed() = copy(items = items.withPostChanges(changes))

        fun PagedList<Comment>.changed() = copy(items = items.withCommentChanges(changes))
        return copy(
            posts = posts.changed(),
            comments = comments.changed(),
            savedPosts = savedPosts.changed(),
            savedComments = savedComments.changed(),
            upvotedPosts = upvotedPosts.changed(),
            downvotedPosts = downvotedPosts.changed(),
        )
    }

    fun submitReply() = commentViewModel.submitReply()

    fun submitEdit() = commentViewModel.submitEdit(::findCommentById)

    fun deleteComment(commentId: String) = commentViewModel.deleteComment(commentId, ::findCommentById)

    fun findCommentById(commentId: String): Comment? =
        _uiState.value.comments.items
            .find { it.id == commentId }
            ?: _uiState.value.savedComments.items
                .find { it.id == commentId }

    private fun generateState(): String {
        val chars = "abcdefghijklmnopqrstuvwxyz0123456789"
        return (1..OAUTH_STATE_LENGTH).map { chars.random() }.joinToString("")
    }

    companion object {
        private const val OAUTH_STATE_LENGTH = 16
    }
}
