package com.karmakameleon.shared.ui.post

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.karmakameleon.shared.data.api.CommentOrMore
import com.karmakameleon.shared.data.repository.ActionRepository
import com.karmakameleon.shared.data.repository.PostRepository
import com.karmakameleon.shared.data.repository.SettingsRepository
import com.karmakameleon.shared.data.repository.SubredditRepository
import com.karmakameleon.shared.data.repository.UserRepository
import com.karmakameleon.shared.data.repository.withChanges
import com.karmakameleon.shared.domain.model.Comment
import com.karmakameleon.shared.domain.model.CommentSort
import com.karmakameleon.shared.domain.model.MoreComments
import com.karmakameleon.shared.domain.model.Post
import com.karmakameleon.shared.ui.comment.CommentViewModel
import com.karmakameleon.shared.ui.comment.FlatCommentItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PostDetailUiState(
    val post: Post? = null,
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val error: String? = null,
    val commentSort: CommentSort = CommentSort.CONFIDENCE,
    val suggestedSort: CommentSort? = null,
    val useSuggestedSort: Boolean = true,
    val isLoggedIn: Boolean = false,
    val loggedInUsername: String? = null,
    val focusedCommentId: String? = null,
)

/** The post a detail screen shows, and optionally a comment to open its thread at, with context parent comments. */
data class PostDetailTarget(
    val subreddit: String,
    val postId: String,
    val commentId: String? = null,
    val context: Int? = null,
)

class PostDetailViewModel(
    target: PostDetailTarget,
    private val postRepository: PostRepository,
    private val actionRepository: ActionRepository,
    // The post's comments and the reply being written. Nothing clears it, so this view model collects its changes for it.
    val commentViewModel: CommentViewModel,
    private val userRepository: UserRepository,
    private val settingsRepository: SettingsRepository,
    private val subredditRepository: SubredditRepository? = null,
) : ViewModel() {
    private val subreddit = target.subreddit
    private val postId = target.postId

    // How many parent comments the focused comment's thread shows above it. Only a comment link asks for them, so moving
    // to another thread drops them. Refresh reloads the focused thread with these, so it shows what the screen shows.
    private var context = target.context

    private val _uiState =
        MutableStateFlow(
            PostDetailUiState(
                useSuggestedSort = settingsRepository.useSuggestedSort.value,
            ),
        )
    val uiState: StateFlow<PostDetailUiState> = _uiState.asStateFlow()

    private var isInitialLoad = true

    init {
        postRepository.getCachedPost(postId)?.let { cachedPost ->
            _uiState.update { it.copy(post = shown(cachedPost)) }
            // A post from a feed has its text unparsed, and parsing it is quicker than loading the post again.
            if (cachedPost.selfTextBlocks == null) {
                viewModelScope.launch {
                    val blocks = postRepository.withParsedSelfText(cachedPost).selfTextBlocks
                    _uiState.update { state ->
                        // Unless the post has loaded in the meantime, with its text parsed.
                        val post = state.post?.takeIf { it.selfTextBlocks == null } ?: return@update state
                        state.copy(post = post.copy(selfTextBlocks = blocks))
                    }
                }
            }
        }
        viewModelScope.launch {
            actionRepository.changes.collect { changes ->
                _uiState.update { it.copy(post = it.post?.withChanges(changes)) }
                commentViewModel.showChanges(changes)
            }
        }
        viewModelScope.launch {
            actionRepository.blockedUsers.collect { commentViewModel.showBlockedUsers(it) }
        }
        viewModelScope.launch {
            userRepository.isLoggedIn.collect { isLoggedIn ->
                _uiState.update { it.copy(isLoggedIn = isLoggedIn) }
            }
        }
        viewModelScope.launch {
            userRepository.currentAccount.collect { account ->
                _uiState.update { it.copy(loggedInUsername = account?.name) }
            }
        }
        if (userRepository.isLoggedIn.value && userRepository.currentAccount.value == null) {
            viewModelScope.launch { userRepository.loadCurrentUser() }
        }
        loadCommentMediaRules()
        _uiState.update { it.copy(focusedCommentId = target.commentId) }
        loadPostWithComments()
    }

    // What the subreddit allows in comments, which decides whether replies can have images. Only a logged-in user replies.
    // If that fails, it's tried again each time a reply starts.
    private fun loadCommentMediaRules() {
        val repository = subredditRepository ?: return
        viewModelScope.launch {
            userRepository.isLoggedIn.first { it }
            repository.getSubreddit(subreddit).onSuccess(commentViewModel::setCommentSubreddit)
            commentViewModel.uiState.map { it.replyingTo }.distinctUntilChanged().filterNotNull().collect {
                if (commentViewModel.uiState.value.commentSubreddit == null) {
                    repository.getSubreddit(subreddit).onSuccess(commentViewModel::setCommentSubreddit)
                }
            }
        }
    }

    fun navigateToComment(newCommentId: String) = reloadComments(focusedCommentId = newCommentId, errorMessage = "Failed to load comment")

    // Reloads the post and its comments: the thread under focusedCommentId, or all of them when it's null.
    private fun reloadComments(
        focusedCommentId: String?,
        errorMessage: String,
    ) {
        context = null
        viewModelScope.launch {
            _uiState.update { it.copy(focusedCommentId = focusedCommentId, isLoading = true) }
            commentViewModel.clearComments()
            val result =
                postRepository.getPostWithComments(
                    subreddit = subreddit,
                    postId = postId,
                    sort = _uiState.value.commentSort,
                    commentId = focusedCommentId,
                )
            result.fold(
                onSuccess = { (post, comments) ->
                    _uiState.update { it.copy(post = shown(post), isLoading = false) }
                    commentViewModel.setComments(comments)
                },
                onFailure = { error ->
                    _uiState.update { it.copy(isLoading = false, error = error.message ?: errorMessage) }
                },
            )
        }
    }

    private fun getEffectiveSort(): CommentSort? {
        val state = _uiState.value
        if (isInitialLoad && state.useSuggestedSort) return null
        return state.commentSort
    }

    fun loadPostWithComments(forceRefresh: Boolean = false) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoading = !forceRefresh,
                    isRefreshing = forceRefresh,
                    error = null,
                )
            }

            val result =
                postRepository.getPostWithComments(
                    subreddit = subreddit,
                    postId = postId,
                    sort = getEffectiveSort(),
                    commentId = _uiState.value.focusedCommentId,
                    context = context,
                )

            result.fold(
                onSuccess = { (post, comments) ->
                    val suggestedSort = post.suggestedSort
                    val effectiveSort =
                        if (isInitialLoad && _uiState.value.useSuggestedSort) {
                            suggestedSort ?: CommentSort.CONFIDENCE
                        } else {
                            _uiState.value.commentSort
                        }
                    isInitialLoad = false
                    _uiState.update {
                        it.copy(
                            post = shown(post),
                            isLoading = false,
                            isRefreshing = false,
                            suggestedSort = suggestedSort,
                            commentSort = effectiveSort,
                        )
                    }
                    commentViewModel.setComments(comments)
                },
                onFailure = { error ->
                    isInitialLoad = false
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            isRefreshing = false,
                            error = error.message ?: "Failed to load post",
                        )
                    }
                },
            )
        }
    }

    fun setCommentSort(sort: CommentSort) {
        if (_uiState.value.commentSort == sort) return
        _uiState.update { it.copy(commentSort = sort) }
        commentViewModel.clearComments()
        loadPostWithComments()
    }

    fun setUseSuggestedSort(enabled: Boolean) {
        settingsRepository.setUseSuggestedSort(enabled)
        _uiState.update { it.copy(useSuggestedSort = enabled) }
    }

    fun loadMoreComments(more: MoreComments) {
        val post = _uiState.value.post ?: return
        if (more.children.isEmpty()) return

        viewModelScope.launch {
            commentViewModel.setLoadingMore(more.id)

            val result =
                postRepository.getMoreComments(
                    subreddit = post.subreddit,
                    postId = post.id,
                    more = commentViewModel.withoutLoadedChildren(more),
                    sort = _uiState.value.commentSort,
                )

            result.fold(
                onSuccess = { newComments ->
                    commentViewModel.insertMoreComments(more, newComments)
                },
                onFailure = {
                    commentViewModel.setLoadingMore(null)
                },
            )
        }
    }

    fun votePost(direction: Int) {
        val post = _uiState.value.post ?: return
        actionRepository.vote(post, direction)
    }

    fun savePost() {
        val post = _uiState.value.post ?: return
        actionRepository.toggleSave(post)
    }

    // The post with the user's votes and saves on top, made here or on other screens.
    private fun shown(post: Post): Post = post.withChanges(actionRepository.changes.value)

    fun navigateToParentRoot(commentId: String) {
        val loaded = commentViewModel.getFlattenedComments().filterIsInstance<FlatCommentItem.CommentEntry>().map { it.comment }
        val start = loaded.find { it.id == commentId } ?: return
        // The top of the loaded thread. When its parent is a comment, the thread was opened partway down.
        val top = generateSequence(start) { comment -> loaded.find { it.name == comment.parentId } }.last()
        if (!top.parentId.startsWith("t1_")) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            commentViewModel.clearComments()
            val thread = loadTopLevelThread(top.parentId.removePrefix("t1_"))
            if (thread != null) {
                context = null
                _uiState.update { it.copy(focusedCommentId = thread.topComment.id, post = shown(thread.post), isLoading = false) }
                commentViewModel.setComments(thread.comments)
            } else {
                _uiState.update { it.copy(isLoading = false) }
                reloadComments(focusedCommentId = null, errorMessage = "Failed to load comments")
            }
        }
    }

    private class LoadedThread(
        val post: Post,
        val comments: List<CommentOrMore>,
        val topComment: Comment,
    )

    // Loads the thread at commentId, then at its parent, and so on until the thread starts at a top-level comment.
    // Null if a load fails.
    private tailrec suspend fun loadTopLevelThread(commentId: String): LoadedThread? {
        val (post, comments) =
            postRepository
                .getPostWithComments(subreddit = subreddit, postId = postId, sort = _uiState.value.commentSort, commentId = commentId)
                .getOrNull() ?: return null
        val topComment = comments.filterIsInstance<CommentOrMore.CommentItem>().firstOrNull()?.comment ?: return null
        return if (topComment.parentId.startsWith("t1_")) {
            loadTopLevelThread(topComment.parentId.removePrefix("t1_"))
        } else {
            LoadedThread(post, comments, topComment)
        }
    }

    fun getReplyParentText(): String {
        val parentId = commentViewModel.uiState.value.replyingTo ?: return ""
        val post = _uiState.value.post
        if (post != null && post.name == parentId) {
            return post.selfText?.takeIf { it.isNotBlank() } ?: post.title
        }
        return commentViewModel.findCommentByName(parentId)?.body.orEmpty()
    }

    fun insertQuote() {
        commentViewModel.insertQuote(getReplyParentText())
    }

    fun submitReply() {
        val parentId = commentViewModel.uiState.value.replyingTo ?: return
        val post = _uiState.value.post
        commentViewModel.submitReply(isReplyToPost = post != null && parentId == post.name)
    }
}
