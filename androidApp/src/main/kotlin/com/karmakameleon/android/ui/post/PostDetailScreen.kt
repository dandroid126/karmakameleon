package com.karmakameleon.android.ui.post

import android.content.ClipData
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.karmakameleon.android.data.PendingQuote
import com.karmakameleon.android.ui.components.BlockedCommentPlaceholder
import com.karmakameleon.android.ui.components.CommentItem
import com.karmakameleon.android.ui.components.CommentLinks
import com.karmakameleon.android.ui.components.CommentScreenActions
import com.karmakameleon.android.ui.components.FullScreenImageViewer
import com.karmakameleon.android.ui.components.KeepPlaceOnRemoval
import com.karmakameleon.android.ui.components.LoadError
import com.karmakameleon.android.ui.components.MeasureTablesAhead
import com.karmakameleon.android.ui.components.ShowActionErrors
import com.karmakameleon.android.ui.components.ThreadNavigation
import com.karmakameleon.android.ui.components.UniversalTopAppBar
import com.karmakameleon.android.ui.components.ViewerMedia
import com.karmakameleon.android.ui.components.commentActions
import com.karmakameleon.android.ui.components.showShortToast
import com.karmakameleon.shared.data.api.CommentOrMore
import com.karmakameleon.shared.data.repository.SettingsRepository
import com.karmakameleon.shared.domain.markdown.MarkdownBlock
import com.karmakameleon.shared.domain.model.Comment
import com.karmakameleon.shared.domain.model.CommentSort
import com.karmakameleon.shared.domain.model.MoreComments
import com.karmakameleon.shared.domain.model.Post
import com.karmakameleon.shared.ui.comment.CommentUiState
import com.karmakameleon.shared.ui.comment.CommentViewModel
import com.karmakameleon.shared.ui.comment.FlatCommentItem
import com.karmakameleon.shared.ui.post.PostDetailTarget
import com.karmakameleon.shared.ui.post.PostDetailUiState
import com.karmakameleon.shared.ui.post.PostDetailViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import org.koin.core.parameter.parametersOf

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PostDetailScreen(
    subreddit: String,
    postId: String,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
    commentId: String? = null,
    commentContext: Int? = null,
    // The comment a link pointed to, which is marked. The post with all its comments has one when opened from its thread.
    linkedCommentId: String? = commentId,
    onGoToCommentNav: (commentId: String) -> Unit = {},
    // Opens the post with all its comments, from a single thread. It's a screen of its own, so back returns to the thread.
    onViewAllComments: () -> Unit = {},
    viewModel: PostDetailViewModel = koinViewModel { parametersOf(PostDetailTarget(subreddit, postId, commentId, commentContext)) },
    settingsRepository: SettingsRepository = koinInject(),
) {
    val uiState by viewModel.uiState.collectAsState()
    val commentState by viewModel.commentViewModel.uiState.collectAsState()
    val inlineImagesEnabled by settingsRepository.inlineImagesEnabled.collectAsState()
    val nsfwEnabled by settingsRepository.nsfwEnabled.collectAsState()
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val screen = rememberPostDetailScreenState()
    var isBodyExpanded by rememberSaveable { mutableStateOf(true) }

    // The post body and the comments are shown in bodyMedium, in PostHeader and CommentItem.
    MeasureTablesAhead(key = uiState.post?.selfTextBlocks to commentState.comments, style = MaterialTheme.typography.bodyMedium) {
        listOfNotNull(uiState.post?.selfTextBlocks) + commentState.comments.commentBodies()
    }
    ShowActionErrors(commentState.imageMessage, onConsumeError = viewModel.commentViewModel::clearImageMessage)
    ConsumePendingQuotes { text -> viewModel.handleQuote(text, commentState) }
    val replyActions = viewModel.replyActions(commentState, screen.draftDialogs, context)
    val isReplying = commentState.editingCommentId != null || commentState.replyingTo != null
    BackHandler(enabled = uiState.isLoggedIn && isReplying, onBack = replyActions.requestClose)

    Scaffold(
        modifier = modifier,
        topBar = { PostDetailTopBar(onBackClick = onBackClick) },
        bottomBar = {
            if (uiState.isLoggedIn) PostReplyBar(commentState = commentState, actions = replyActions)
        },
    ) { padding ->
        PostDetailBody(
            content =
                ThreadContent(
                    uiState = uiState,
                    commentState = commentState,
                    flattenedComments = rememberFlattenedComments(viewModel.commentViewModel, commentState),
                    renderInlineImages = inlineImagesEnabled,
                    linkedCommentId = linkedCommentId,
                ),
            padding = padding,
            screen = screen,
            isBodyExpanded = isBodyExpanded,
            headerActions = viewModel.headerActions(uiState.post, screen, onToggleBodyExpanded = { isBodyExpanded = !isBodyExpanded }),
            threadComments =
                viewModel.threadComments(screen, isSingleThread = uiState.focusedCommentId != null, clipboard, context, onGoToCommentNav),
            listActions = viewModel.listActions(onViewAllComments),
            nsfwEnabled = nsfwEnabled,
        )
    }

    PostDetailOverlays(
        screen = screen,
        uiState = uiState,
        onUseSuggestedSortChange = viewModel::setUseSuggestedSort,
        onSelectSort = viewModel::setCommentSort,
        onDeleteComment = viewModel.commentViewModel::deleteComment,
    )
    ReplyDraftDialogs(
        state = screen.draftDialogs,
        onSaveDraft = replyActions.saveDraft,
        onApplyDraft = viewModel.commentViewModel::applyDraft,
    )
}

// The screen's own UI state, apart from whether the post body is expanded, which survives configuration changes.
@Stable
private class PostDetailScreenState(
    val listState: LazyListState,
    val coroutineScope: CoroutineScope,
    endSpace: Int,
) {
    val pinnedComment = PinnedItem(listState, minEndSpace = endSpace)
    val draftDialogs = ReplyDraftDialogState()
    val selection = TextSelectionTracker()
    var showCommentSortSheet by mutableStateOf(false)
    var deleteConfirmCommentId by mutableStateOf<String?>(null)
    var imageViewer by mutableStateOf<ImageViewerRequest?>(null)

    fun openImages(
        media: List<ViewerMedia>,
        initialPage: Int = 0,
        onClosedAt: (Int) -> Unit = {},
    ) {
        imageViewer = ImageViewerRequest(media, initialPage, onClosedAt)
    }

    fun openImage(url: String) = openImages(listOf(ViewerMedia(url)))
}

@Composable
private fun rememberPostDetailScreenState(): PostDetailScreenState {
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    // Room at the end of the list for the reply bar.
    val endSpace = with(LocalDensity.current) { 80.dp.roundToPx() }
    return remember { PostDetailScreenState(listState, coroutineScope, endSpace) }
}

@Composable
private fun PostDetailTopBar(onBackClick: () -> Unit) {
    UniversalTopAppBar(
        title = { Text("Comments") },
        navigationIcon = {
            IconButton(onClick = onBackClick) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
        },
    )
}

private fun PostDetailViewModel.replyActions(
    commentState: CommentUiState,
    dialogs: ReplyDraftDialogState,
    context: Context,
) = ReplyActions(
    onReplyTextChange = commentViewModel::setReplyText,
    onSubmitEdit = commentViewModel::submitEdit,
    onSubmitReply = ::submitReply,
    onQuote = ::insertQuote,
    requestClose = {
        dialogs.requestClose(commentState.hasUnsavedReply) {
            if (commentState.editingCommentId != null) commentViewModel.cancelEdit() else commentViewModel.setReplyingTo(null)
        }
    },
    saveDraft = {
        commentViewModel.saveDraft()
        showShortToast(context, "Draft saved")
    },
    loadDraft = { draft -> dialogs.requestLoadDraft(draft, commentState.replyText, commentViewModel::applyDraft) },
    attachImage = commentViewModel::attachImage,
    attachImageFromUrl = commentViewModel::attachImageFromUrl,
    retryImage = commentViewModel::retryImage,
    removeImage = commentViewModel::removeImage,
)

// Voting again in the same direction removes the vote.
private fun PostDetailViewModel.headerActions(
    post: Post?,
    screen: PostDetailScreenState,
    onToggleBodyExpanded: () -> Unit,
) = PostHeaderActions(
    onToggleBodyExpanded = onToggleBodyExpanded,
    onUpvote = { votePost(if (post?.likes == true) 0 else 1) },
    onDownvote = { votePost(if (post?.likes == false) 0 else -1) },
    onSave = { savePost() },
    onSortClick = { screen.showCommentSortSheet = true },
    onReply = { post?.let { commentViewModel.setReplyingTo(it.name) } },
    onImageClick = screen::openImages,
    onInlineImageClick = screen::openImage,
    onInlineImageResize = screen.pinnedComment::keepInPlace,
    onTouchStart = {
        screen.selection.onSelectableTouched()
        commentViewModel.setLastTouchedComment(null)
    },
)

private fun PostDetailViewModel.threadComments(
    screen: PostDetailScreenState,
    isSingleThread: Boolean,
    clipboard: Clipboard,
    context: Context,
    onGoToCommentNav: (commentId: String) -> Unit,
) = ThreadComments(
    viewModel = this,
    isSingleThread = isSingleThread,
    scrollTo = { targetId ->
        screen.coroutineScope.launch {
            screen.listState.scrollToSelectedComment(
                targetCommentId = targetId,
                previousSelectedId = commentViewModel.uiState.value.selectedCommentId,
                select = commentViewModel::selectComment,
                indexInList = { commentViewModel.getFlattenedComments().listIndexOf(it, isSingleThread) },
                pin = screen.pinnedComment,
            )
        }
    },
    keepInPlace = screen.pinnedComment::keepInPlace,
    context = context,
    screenActions = { thread ->
        CommentScreenActions(
            select = { commentViewModel.selectComment(it.id) },
            deselect = { commentViewModel.selectComment(null) },
            confirmDelete = { screen.deleteConfirmCommentId = it.id },
            links =
                CommentLinks(
                    copyLink = { link ->
                        screen.coroutineScope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("", link))) }
                    },
                    openThread = { _, commentId -> onGoToCommentNav(commentId) },
                    openImage = screen::openImage,
                ),
            onTouchStart = { comment ->
                screen.selection.onSelectableTouched()
                commentViewModel.setLastTouchedComment(comment.name)
            },
            thread = thread,
        )
    },
)

// Puts quoted text into the reply in progress, or starts a reply with it to the last touched comment (or the post).
private fun PostDetailViewModel.handleQuote(
    text: String,
    commentState: CommentUiState,
) {
    val post = uiState.value.post ?: return
    if (commentState.replyingTo != null || commentState.editingCommentId != null) {
        commentViewModel.insertQuote(text)
    } else {
        commentViewModel.startReplyWithQuote(commentState.lastTouchedCommentName ?: post.name, text)
    }
}

// Text quoted from another app with the Quote text action arrives through PendingQuote.
@Composable
private fun ConsumePendingQuotes(onQuote: (String) -> Unit) {
    val currentOnQuote by rememberUpdatedState(onQuote)
    LaunchedEffect(Unit) {
        PendingQuote.text.collect { text ->
            if (text != null) {
                PendingQuote.consume()
                currentOnQuote(text)
            }
        }
    }
}

// Images to show full screen, starting at one of them, and who to tell which one was showing when the viewer closed.
// The gallery behind only moves then: following each swipe, it would play an animated item there too, unseen.
private class ImageViewerRequest(
    val media: List<ViewerMedia>,
    val initialPage: Int,
    val onClosedAt: (Int) -> Unit,
) {
    var page = initialPage
}

// The image viewer, comment sort sheet and delete confirmation, when they're open.
@Composable
private fun PostDetailOverlays(
    screen: PostDetailScreenState,
    uiState: PostDetailUiState,
    onUseSuggestedSortChange: (Boolean) -> Unit,
    onSelectSort: (CommentSort) -> Unit,
    onDeleteComment: (String) -> Unit,
) {
    screen.imageViewer?.let {
        FullScreenImageViewer(
            media = it.media,
            initialPage = it.initialPage,
            onPageChange = { page -> it.page = page },
            onDismiss = {
                screen.imageViewer = null
                it.onClosedAt(it.page)
            },
        )
    }
    if (screen.showCommentSortSheet) {
        CommentSortBottomSheet(
            currentSort = uiState.commentSort,
            suggestedSort = uiState.suggestedSort,
            useSuggestedSort = uiState.useSuggestedSort,
            onUseSuggestedSortChange = onUseSuggestedSortChange,
            onSelectSort = {
                onSelectSort(it)
                screen.showCommentSortSheet = false
            },
            onDismiss = { screen.showCommentSortSheet = false },
        )
    }
    screen.deleteConfirmCommentId?.let { commentId ->
        AlertDialog(
            onDismissRequest = { screen.deleteConfirmCommentId = null },
            title = { Text("Delete Comment") },
            text = { Text("Are you sure you want to delete this comment? This cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    onDeleteComment(commentId)
                    screen.deleteConfirmCommentId = null
                }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { screen.deleteConfirmCommentId = null }) {
                    Text("Cancel")
                }
            },
        )
    }
}

// Clears the text selection when a tap lands outside selectable text. Every touch first passes through here at the
// Initial pass and resets touchedSelectable; selectable text then sets it again. At the Main pass, a tap that didn't
// touch selectable text after one that did bumps version, which SelectableArea uses to drop its selection.
@Stable
private class TextSelectionTracker {
    var version by mutableIntStateOf(0)
        private set
    private var touchedSelectable = false
    private var selectionMayBeActive = false

    fun onSelectableTouched() {
        touchedSelectable = true
    }

    fun Modifier.clearSelectionOnOutsideTap(): Modifier =
        pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (event.changes.any { it.pressed && !it.previousPressed }) touchedSelectable = false
                }
            }
        }.pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Main)
                    if (event.changes.any { it.pressed && !it.previousPressed }) onTapReachedMainPass()
                }
            }
        }

    private fun onTapReachedMainPass() {
        if (touchedSelectable) {
            selectionMayBeActive = true
        } else if (selectionMayBeActive) {
            version++
            selectionMayBeActive = false
        }
    }
}

// What the comments in the thread do. It wraps the view models so the composables below don't take them.
private class ThreadComments(
    private val viewModel: PostDetailViewModel,
    private val isSingleThread: Boolean,
    private val scrollTo: (commentId: String) -> Unit,
    private val keepInPlace: () -> Unit,
    private val context: Context,
    // What the screen does with a comment, given how to move around the thread.
    screenActions: (ThreadNavigation) -> CommentScreenActions,
) {
    private val comments get() = viewModel.commentViewModel

    private val screenActions =
        screenActions(
            ThreadNavigation(
                hide = { comments.hideComment(it.id) },
                previous = ::previous,
                next = ::next,
                root = ::root,
                parent = ::parent,
                keepInPlace = keepInPlace,
            ),
        )

    fun actionsFor(comment: Comment) = commentActions(comment, comments, context, screenActions)

    fun previous(comment: Comment) {
        comments.findPrevRootCommentId(comment.id)?.let(scrollTo)
    }

    fun next(comment: Comment) {
        comments.findNextRootCommentId(comment.id)?.let(scrollTo)
    }

    // In a single thread, a root or parent that isn't loaded is fetched instead.
    fun root(comment: Comment) {
        val rootId = comments.findRootCommentId(comment.id)
        if (rootId != null && rootId != comment.id) {
            scrollTo(rootId)
        } else if (isSingleThread && comment.parentId.startsWith("t1_")) {
            viewModel.navigateToParentRoot(comment.id)
        }
    }

    fun parent(comment: Comment) {
        val parentId = comments.findParentCommentId(comment.id)
        if (parentId != null) {
            scrollTo(parentId)
        } else if (isSingleThread && comment.parentId.startsWith("t1_")) {
            viewModel.navigateToComment(comment.parentId.removePrefix("t1_"))
        }
    }
}

// Selects a comment and slides it to where the previously selected comment was, from where it is or, when it isn't on
// screen, from a screen away. Selecting changes item heights (control bars appear and disappear), so this waits for
// the next layout before measuring where it starts.
private suspend fun LazyListState.scrollToSelectedComment(
    targetCommentId: String,
    previousSelectedId: String?,
    select: (String) -> Unit,
    indexInList: (commentId: String) -> Int?,
    pin: PinnedItem,
) {
    val goal = previousSelectedId?.let { id -> layoutInfo.visibleItemsInfo.find { it.key == id }?.offset } ?: 0
    select(targetCommentId)
    snapshotFlow { layoutInfo }.drop(1).first()

    val target = layoutInfo.visibleItemsInfo.find { it.key == targetCommentId }
    val index = target?.index ?: indexInList(targetCommentId) ?: return
    val isBelow = index > (layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0)
    val screenHeight = layoutInfo.viewportSize.height
    val start = target?.offset ?: if (isBelow) goal + screenHeight else goal - screenHeight
    pin.slide(targetCommentId, index, from = start, to = goal)
}

// The comments in display order, worked out again only when something they depend on changes.
@Composable
private fun rememberFlattenedComments(
    commentViewModel: CommentViewModel,
    commentState: CommentUiState,
): List<FlatCommentItem> =
    remember(
        commentState.comments,
        commentState.hiddenCommentIds,
        commentState.blockedUsers,
        commentState.shownBlockedCommentIds,
    ) { commentViewModel.getFlattenedComments() }

// The post header and the divider come before the comments in the list.
private const val COMMENTS_FIRST_INDEX = 2

// Where the comment is in the screen's list, or null when it isn't loaded. In a single thread, "View all comments" is
// above the comments too.
private fun List<FlatCommentItem>.listIndexOf(
    commentId: String,
    isSingleThread: Boolean,
): Int? {
    val firstIndex = if (isSingleThread) COMMENTS_FIRST_INDEX + 1 else COMMENTS_FIRST_INDEX
    return indexOfFirst { it is FlatCommentItem.CommentEntry && it.comment.id == commentId }.takeIf { it >= 0 }?.plus(firstIndex)
}

// What the post and its comments show.
private class ThreadContent(
    val uiState: PostDetailUiState,
    val commentState: CommentUiState,
    val flattenedComments: List<FlatCommentItem>,
    val renderInlineImages: Boolean,
    val linkedCommentId: String?,
) {
    // Only while the reply bar shows, which it doesn't after logging out.
    val replyTargetName = commentState.replyTargetName.takeIf { uiState.isLoggedIn }
}

private fun PostDetailViewModel.listActions(onViewAllComments: () -> Unit) =
    PostDetailListActions(
        onRefresh = { loadPostWithComments(forceRefresh = true) },
        onRetry = { loadPostWithComments() },
        onViewAllComments = onViewAllComments,
        onLoadMoreComments = ::loadMoreComments,
        onShowBlockedComment = commentViewModel::showBlockedComment,
    )

// What the list asks the view model to do.
private class PostDetailListActions(
    val onRefresh: () -> Unit,
    val onRetry: () -> Unit,
    val onViewAllComments: () -> Unit,
    val onLoadMoreComments: (MoreComments) -> Unit,
    val onShowBlockedComment: (commentId: String) -> Unit,
)

// A spinner or an error until the post loads, then the post and its comments, under pull to refresh.
@Composable
private fun PostDetailBody(
    content: ThreadContent,
    padding: PaddingValues,
    screen: PostDetailScreenState,
    isBodyExpanded: Boolean,
    headerActions: PostHeaderActions,
    threadComments: ThreadComments,
    listActions: PostDetailListActions,
    nsfwEnabled: Boolean,
) {
    val uiState = content.uiState
    PullToRefreshBox(
        isRefreshing = uiState.isRefreshing,
        onRefresh = listActions.onRefresh,
        state = rememberPullToRefreshState(),
        modifier =
            Modifier
                .fillMaxSize()
                .padding(padding),
    ) {
        val post = uiState.post
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .then(with(screen.selection) { Modifier.clearSelectionOnOutsideTap() })
                    .then(with(screen.pinnedComment) { Modifier.releaseOnTapEnd() }),
        ) {
            when {
                uiState.isLoading && post == null -> {
                    CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                }

                uiState.error != null && post == null -> {
                    LoadError(
                        error = uiState.error.orEmpty(),
                        onRetry = listActions.onRetry,
                        modifier = Modifier.align(Alignment.Center),
                    )
                }

                post != null -> {
                    LaunchedEffect(screen.pinnedComment) { screen.pinnedComment.followList() }
                    KeepPlaceOnRemoval(screen.listState, content.flattenedComments) { it.listKey() }
                    ScrollToLinkedComment(content, screen)
                    LazyColumn(state = screen.listState, modifier = Modifier.fillMaxSize()) {
                        item {
                            PostHeader(
                                post = post,
                                isBodyExpanded = isBodyExpanded,
                                isLoggedIn = uiState.isLoggedIn,
                                actions = headerActions,
                                selectionVersion = screen.selection.version,
                                renderInlineImages = content.renderInlineImages,
                                nsfwEnabled = nsfwEnabled,
                                isReplyTarget = post.name == content.replyTargetName,
                            )
                        }
                        commentItems(content = content, screen = screen, threadComments = threadComments, listActions = listActions)
                    }
                }
            }
        }
    }
}

// Starts the list of all comments at the linked one, once: not again after a reload, or when coming back to the screen.
// Where the linked comment isn't loaded yet, under a "load more" row, or the user has already scrolled, it stays put.
@Composable
private fun ScrollToLinkedComment(
    content: ThreadContent,
    screen: PostDetailScreenState,
) {
    var isDone by rememberSaveable { mutableStateOf(false) }
    val comments = content.flattenedComments
    val showsAllComments = content.uiState.focusedCommentId == null
    LaunchedEffect(comments, showsAllComments) {
        if (isDone || !showsAllComments || comments.isEmpty()) return@LaunchedEffect
        isDone = true
        val linkedId = content.linkedCommentId ?: return@LaunchedEffect
        val index = comments.listIndexOf(linkedId, isSingleThread = false) ?: return@LaunchedEffect
        if (!screen.listState.canScrollBackward) screen.pinnedComment.jumpTo(key = linkedId, index = index)
    }
}

// The comments under the post header: a way back to all comments in a single thread, a spinner while they load,
// the comments and "more" entries, and room at the end for the reply bar.
private fun LazyListScope.commentItems(
    content: ThreadContent,
    screen: PostDetailScreenState,
    threadComments: ThreadComments,
    listActions: PostDetailListActions,
) {
    val uiState = content.uiState
    val commentState = content.commentState
    item { HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp)) }
    if (uiState.focusedCommentId != null) {
        item {
            TextButton(
                onClick = listActions.onViewAllComments,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
            ) {
                Text("View all comments")
            }
        }
    }
    if (uiState.isLoading && commentState.comments.isEmpty()) {
        item {
            Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
    }
    items(
        items = content.flattenedComments,
        key = { it.listKey() },
    ) { item ->
        when (item) {
            is FlatCommentItem.CommentEntry -> {
                ThreadComment(
                    entry = item,
                    content = content,
                    screen = screen,
                    threadComments = threadComments,
                    onShowBlockedComment = listActions.onShowBlockedComment,
                )
            }

            is FlatCommentItem.MoreEntry -> {
                MoreCommentsButton(
                    more = item.more,
                    onClick = { listActions.onLoadMoreComments(item.more) },
                    isLoading = commentState.loadingMoreId == item.more.id,
                )
            }
        }
    }
    item(key = PinnedItem.END_SPACE_KEY) {
        Spacer(modifier = Modifier.height(with(LocalDensity.current) { screen.pinnedComment.endSpace.toDp() }))
    }
}

// A comment, or the placeholder that stands in for a blocked user's.
@Composable
private fun ThreadComment(
    entry: FlatCommentItem.CommentEntry,
    content: ThreadContent,
    screen: PostDetailScreenState,
    threadComments: ThreadComments,
    onShowBlockedComment: (commentId: String) -> Unit,
) {
    val comment = entry.comment
    val isLinked = comment.id == content.linkedCommentId
    val isReplyTarget = comment.name == content.replyTargetName
    if (entry.isBlocked) {
        BlockedCommentPlaceholder(
            depth = comment.depth,
            onShow = { onShowBlockedComment(comment.id) },
            isLinked = isLinked,
            isReplyTarget = isReplyTarget,
        )
    } else {
        CommentItem(
            comment = comment,
            isSelected = content.commentState.selectedCommentId == comment.id,
            isHidden = comment.id in content.commentState.hiddenCommentIds,
            actions = threadComments.actionsFor(comment),
            isLoggedIn = content.uiState.isLoggedIn,
            loggedInUsername = content.uiState.loggedInUsername,
            selectionVersion = screen.selection.version,
            renderInlineImages = content.renderInlineImages,
            isSingleThreadMode = content.uiState.focusedCommentId != null,
            isLinked = isLinked,
            isReplyTarget = isReplyTarget,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CommentSortBottomSheet(
    currentSort: CommentSort,
    suggestedSort: CommentSort?,
    useSuggestedSort: Boolean,
    onUseSuggestedSortChange: (Boolean) -> Unit,
    onSelectSort: (CommentSort) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState =
        rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = 32.dp),
        ) {
            SuggestedSortToggle(useSuggestedSort = useSuggestedSort, onToggle = onUseSuggestedSortChange)

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

            Text(
                text = "Sort comments by",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )

            CommentSort.entries.forEach { sort ->
                val isActive = currentSort == sort
                val isSuggested = sort == suggestedSort
                ListItem(
                    trailingContent =
                        if (isActive) {
                            {
                                Icon(
                                    Icons.Filled.Check,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        } else {
                            null
                        },
                    modifier = Modifier.clickable { onSelectSort(sort) },
                ) {
                    Text(
                        buildString {
                            append(sort.displayName)
                            if (isSuggested) append(" (suggested)")
                        },
                        color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

@Composable
private fun SuggestedSortToggle(
    useSuggestedSort: Boolean,
    onToggle: (Boolean) -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable { onToggle(!useSuggestedSort) }
                .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = "Use suggested sort",
            style = MaterialTheme.typography.bodyLarge,
        )
        Switch(
            checked = useSuggestedSort,
            onCheckedChange = onToggle,
        )
    }
}

@Composable
private fun MoreCommentsButton(
    more: MoreComments,
    onClick: () -> Unit,
    isLoading: Boolean,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(start = (more.depth * 12).dp)
                .clickable(enabled = !isLoading, onClick = onClick)
                .padding(vertical = 10.dp, horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (isLoading) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
            Spacer(modifier = Modifier.width(8.dp))
        }
        Text(
            text = "Load ${more.count} more ${if (more.count == 1) "reply" else "replies"}",
            color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.labelLarge,
        )
    }
}

// The text of the comments and all their replies.
private fun List<CommentOrMore>.commentBodies(): List<List<MarkdownBlock>> {
    val bodies = mutableListOf<List<MarkdownBlock>>()

    fun add(comment: Comment) {
        bodies += comment.bodyBlocks
        comment.replies.forEach(::add)
    }
    filterIsInstance<CommentOrMore.CommentItem>().forEach { add(it.comment) }
    return bodies
}

// A comment's or a "load more" row's key in the thread's list.
private fun FlatCommentItem.listKey(): Any =
    when (this) {
        is FlatCommentItem.CommentEntry -> comment.id
        is FlatCommentItem.MoreEntry -> "more_${more.id}"
    }
