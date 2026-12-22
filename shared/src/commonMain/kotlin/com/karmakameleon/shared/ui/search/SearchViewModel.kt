package com.karmakameleon.shared.ui.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.karmakameleon.shared.data.repository.ActionRepository
import com.karmakameleon.shared.data.repository.BlockedUsers
import com.karmakameleon.shared.data.repository.PostRepository
import com.karmakameleon.shared.data.repository.SettingsRepository
import com.karmakameleon.shared.data.repository.SubredditRepository
import com.karmakameleon.shared.data.repository.withPostChanges
import com.karmakameleon.shared.domain.model.Post
import com.karmakameleon.shared.domain.model.SearchSort
import com.karmakameleon.shared.domain.model.SearchType
import com.karmakameleon.shared.domain.model.Subreddit
import com.karmakameleon.shared.domain.model.TimeFilter
import com.karmakameleon.shared.ui.plusNew
import com.karmakameleon.shared.util.RedditLink
import com.karmakameleon.shared.util.parseRedditLink
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SearchUiState(
    val query: String = "",
    val posts: List<Post> = emptyList(),
    val subreddits: List<Subreddit> = emptyList(),
    val isLoading: Boolean = false,
    val error: String? = null,
    val searchType: SearchType = SearchType.POST,
    val searchSort: SearchSort = SearchSort.RELEVANCE,
    val timeFilter: TimeFilter = TimeFilter.ALL,
    val after: String? = null,
    val hasMore: Boolean = true,
    val detectedLink: RedditLink? = null,
    /**
     * Counts the searches whose first page replaced [posts], so the screen can tell new results, which start at the
     * top, from more of the same ones, which don't.
     */
    val resultsId: Int = 0,
    val blockedUsers: BlockedUsers = BlockedUsers(),
) {
    /**
     * The results to show: [posts] without those by blocked users. They stay in [posts], so unblocking a user brings
     * their posts back without searching again.
     */
    val shownPosts: List<Post> get() = posts.filterNot { blockedUsers.isBlocked(it.author) }
}

// Shows the posts with the user's votes, saves and hides from [ActionRepository] on top. A post the user hides stays in
// the results, marked hidden so it can be unhidden: only the feeds, which hiding is for, leave hidden posts out.
class SearchViewModel(
    private val postRepository: PostRepository,
    private val actionRepository: ActionRepository,
    private val subredditRepository: SubredditRepository,
    private val settingsRepository: SettingsRepository,
) : ViewModel() {
    private val _uiState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            actionRepository.changes.collect { changes -> _uiState.update { it.copy(posts = it.posts.withPostChanges(changes)) } }
        }
        viewModelScope.launch {
            actionRepository.blockedUsers.collect { blockedUsers -> _uiState.update { it.copy(blockedUsers = blockedUsers) } }
        }
    }

    private var searchJob: Job? = null

    fun setQuery(query: String) {
        val trimmed = query.trim()
        val link =
            if (trimmed.contains("reddit.com/") || trimmed.startsWith("/r/")) {
                val parsed = parseRedditLink(trimmed)
                if (parsed is RedditLink.External) null else parsed
            } else {
                null
            }

        // Any search still running is for the old query, so it's cancelled below, and its error goes with it. A
        // query that will be searched counts as loading straight away, so the screen doesn't say "No results found"
        // during the pause left for more typing.
        searchJob?.cancel()
        val willSearch = link == null && query.length >= MIN_QUERY_LENGTH
        _uiState.update { it.copy(query = query, detectedLink = link, error = null, isLoading = willSearch) }

        if (link != null) {
            _uiState.update { it.copy(posts = emptyList(), subreddits = emptyList()) }
            return
        }

        if (query.length >= MIN_QUERY_LENGTH) {
            searchJob =
                viewModelScope.launch {
                    delay(SEARCH_DEBOUNCE_MILLIS)
                    runSearch()
                }
        } else {
            _uiState.update { it.copy(posts = emptyList(), subreddits = emptyList()) }
        }
    }

    // Replaces any search still running, so only the latest one can set the results or the error.
    fun search() {
        if (_uiState.value.query.length < MIN_QUERY_LENGTH) return
        searchJob?.cancel()
        searchJob = viewModelScope.launch { runSearch() }
    }

    private suspend fun runSearch() {
        val query = _uiState.value.query
        _uiState.update { it.copy(isLoading = true, error = null) }

        when (_uiState.value.searchType) {
            SearchType.POST -> {
                searchPosts(query)
            }

            SearchType.SUBREDDIT -> {
                searchSubreddits(query)
            }
        }
    }

    private suspend fun searchPosts(query: String) {
        val nsfwEnabled = settingsRepository.nsfwEnabled.value
        val result =
            postRepository.search(
                query = query,
                sort = _uiState.value.searchSort,
                time = _uiState.value.timeFilter,
            )

        result.fold(
            onSuccess = { listing ->
                val posts = if (nsfwEnabled) listing.items else listing.items.filter { !it.isNsfw }
                _uiState.update {
                    it.copy(
                        posts = posts.withPostChanges(actionRepository.changes.value),
                        after = listing.after,
                        hasMore = listing.hasMore,
                        isLoading = false,
                        resultsId = it.resultsId + 1,
                    )
                }
            },
            onFailure = { error ->
                _uiState.update { it.copy(isLoading = false, error = error.message) }
            },
        )
    }

    private suspend fun searchSubreddits(query: String) {
        val nsfwEnabled = settingsRepository.nsfwEnabled.value
        val nsfwSearchEnabled = settingsRepository.nsfwSearchEnabled.value
        val includeOver18 = nsfwEnabled && nsfwSearchEnabled
        val result = subredditRepository.searchSubreddits(query, includeOver18 = includeOver18)

        result.fold(
            onSuccess = { subreddits ->
                _uiState.update {
                    it.copy(subreddits = subreddits, isLoading = false)
                }
            },
            onFailure = { error ->
                _uiState.update { it.copy(isLoading = false, error = error.message) }
            },
        )
    }

    fun setSearchType(type: SearchType) {
        if (_uiState.value.searchType == type) return
        _uiState.update {
            it.copy(
                searchType = type,
                posts = emptyList(),
                subreddits = emptyList(),
                after = null,
            )
        }
        if (_uiState.value.query.length >= MIN_QUERY_LENGTH) {
            search()
        }
    }

    fun setSearchSort(sort: SearchSort) {
        if (_uiState.value.searchSort == sort) return
        _uiState.update { it.copy(searchSort = sort, posts = emptyList(), after = null) }
        search()
    }

    fun setTimeFilter(time: TimeFilter) {
        if (_uiState.value.timeFilter == time) return
        _uiState.update { it.copy(timeFilter = time, posts = emptyList(), after = null) }
        search()
    }

    fun loadMore() {
        val currentState = _uiState.value
        if (currentState.isLoading || !currentState.hasMore || currentState.after == null) return

        viewModelScope.launch {
            val nsfwEnabled = settingsRepository.nsfwEnabled.value
            _uiState.update { it.copy(isLoading = true) }

            val result =
                postRepository.search(
                    query = currentState.query,
                    sort = currentState.searchSort,
                    time = currentState.timeFilter,
                    after = currentState.after,
                )

            result.fold(
                onSuccess = { listing ->
                    val posts = if (nsfwEnabled) listing.items else listing.items.filter { !it.isNsfw }
                    _uiState.update {
                        it.copy(
                            posts = it.posts.plusNew(posts.withPostChanges(actionRepository.changes.value), Post::id),
                            after = listing.after,
                            hasMore = listing.hasMore,
                            isLoading = false,
                        )
                    }
                },
                onFailure = { _ ->
                    _uiState.update { it.copy(isLoading = false) }
                },
            )
        }
    }

    companion object {
        /** Shorter queries aren't searched. */
        const val MIN_QUERY_LENGTH = 2
        private const val SEARCH_DEBOUNCE_MILLIS = 300L
    }
}
