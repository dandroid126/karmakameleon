package com.karmakameleon.android.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.karmakameleon.android.navigation.NavigationHandler
import com.karmakameleon.android.ui.block.BlockUserMenuItem
import com.karmakameleon.android.ui.report.ReportMenuItem
import com.karmakameleon.android.ui.theme.commentColors
import com.karmakameleon.android.ui.theme.voteColors
import com.karmakameleon.shared.domain.markdown.MarkdownBlock
import com.karmakameleon.shared.domain.model.Comment
import com.karmakameleon.shared.domain.model.VoteState
import org.koin.compose.koinInject

@Composable
fun CommentItem(
    comment: Comment,
    isSelected: Boolean,
    isHidden: Boolean,
    actions: CommentActions,
    isLoggedIn: Boolean,
    modifier: Modifier = Modifier,
    loggedInUsername: String? = null,
    selectionVersion: Int = 0,
    renderInlineImages: Boolean = true,
    isSingleThreadMode: Boolean = false,
    showTopControls: Boolean = true,
    showSubreddit: Boolean = false,
    isLinked: Boolean = false,
    isReplyTarget: Boolean = false,
) {
    val navigationHandler = koinInject<NavigationHandler>()

    val commentColors = commentColors()
    val depthColor = commentColors.depthColors[comment.depth % commentColors.depthColors.size]
    val hasParentComment = comment.parentId.startsWith("t1_")
    val showParentControls = if (isSingleThreadMode) hasParentComment else comment.depth > 0

    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(start = (comment.depth * 12).dp)
                .linkedBackground(isLinked)
                .replyTargetOutline(isReplyTarget)
                .background(if (isSelected) commentColors.selectedBackground else Color.Transparent)
                .clickable { actions.onSelect() },
    ) {
        Row(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier =
                    Modifier
                        .weight(1f)
                        .then(if (comment.depth > 0) Modifier.depthBar(depthColor) else Modifier)
                        .padding(vertical = 8.dp, horizontal = 8.dp),
            ) {
                CommentHeader(
                    comment = comment,
                    showControls = isSelected && showTopControls,
                    controls = actions.navigationControls(showParentControls),
                    showSubreddit = showSubreddit,
                    isHidden = isHidden,
                    loggedInUsername = loggedInUsername,
                    navigationHandler = navigationHandler,
                )

                if (!isHidden) {
                    CommentBody(
                        body = comment.bodyBlocks,
                        selectionVersion = selectionVersion,
                        onTouchStart = actions.onTouchStart,
                        onTextClick = actions.onSelect,
                        renderInlineImages = renderInlineImages,
                        onInlineImageClick = actions.onInlineImageClick,
                        onInlineImageResize = actions.onInlineImageResize,
                    )
                }

                if (isSelected) {
                    Spacer(modifier = Modifier.height(8.dp))
                    CommentActionRow(
                        comment = comment,
                        isLoggedIn = isLoggedIn,
                        isOwnComment = loggedInUsername != null && comment.author == loggedInUsername,
                        onVote = actions.onVote,
                        actions = actions,
                    )
                }
            }
        }
    }
}

/**
 * One line in place of a comment by a blocked user, at the comment's depth in the thread. Tapping it calls [onShow] to
 * show the comment. The replies under it show as usual.
 */
@Composable
fun BlockedCommentPlaceholder(
    depth: Int,
    onShow: () -> Unit,
    modifier: Modifier = Modifier,
    isLinked: Boolean = false,
    isReplyTarget: Boolean = false,
) {
    val depthColors = commentColors().depthColors
    Text(
        text = "Blocked user · Tap to show",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier =
            modifier
                .fillMaxWidth()
                .padding(start = (depth * 12).dp)
                .linkedBackground(isLinked)
                .replyTargetOutline(isReplyTarget)
                .clickable(onClickLabel = "Show comment", onClick = onShow)
                .then(if (depth > 0) Modifier.depthBar(depthColors[depth % depthColors.size]) else Modifier)
                .padding(vertical = 8.dp, horizontal = 8.dp),
    )
}

// Marks the comment a link points to among its parents and replies. A selected comment's background goes over it.
@Composable
@ReadOnlyComposable
private fun Modifier.linkedBackground(isLinked: Boolean): Modifier = if (isLinked) background(commentColors().linkedBackground) else this

/**
 * Marks the comment or post being replied to, or the comment being edited, while the reply bar is open. An outline, since
 * the selected and the linked comment have a background, and one comment can be all of these.
 */
@Composable
@ReadOnlyComposable
internal fun Modifier.replyTargetOutline(isReplyTarget: Boolean): Modifier =
    if (isReplyTarget) border(width = 2.dp, color = commentColors().replyTargetOutline) else this

// The thread's depth line at the comment's left edge, as tall as the comment. It's drawn behind the comment because
// an empty Box in the Row has no height of its own, so the line used to be invisible.
private fun Modifier.depthBar(color: Color): Modifier =
    drawBehind { drawRect(color.copy(alpha = 0.5f), size = Size(2.dp.toPx(), size.height)) }
        .padding(start = 10.dp)

@Composable
private fun CommentBody(
    body: List<MarkdownBlock>,
    selectionVersion: Int,
    onTouchStart: () -> Unit,
    onTextClick: () -> Unit,
    renderInlineImages: Boolean,
    onInlineImageClick: (String) -> Unit,
    onInlineImageResize: () -> Unit,
) {
    SelectableArea(
        selectionVersion = selectionVersion,
        onTouchStart = onTouchStart,
        modifier = Modifier.padding(top = 4.dp),
    ) {
        MarkdownText(
            blocks = body,
            style = MaterialTheme.typography.bodyMedium,
            onTextClick = onTextClick,
            renderInlineImages = renderInlineImages,
            onImageClick = onInlineImageClick,
            onImageResize = onInlineImageResize,
        )
    }
}

// Done and Hide, then a pair of buttons for moving to another comment: Root and Parent move up the thread, Prev and
// Next move between top-level comments.
private class CommentControls(
    val onDone: () -> Unit,
    val onHide: () -> Unit,
    val first: Pair<String, () -> Unit>,
    val second: Pair<String, () -> Unit>,
)

private fun CommentActions.navigationControls(showParentControls: Boolean) =
    if (showParentControls) {
        CommentControls(onDone, onHide, "Root" to onRoot, "Parent" to onParent)
    } else {
        CommentControls(onDone, onHide, "Prev" to onPrev, "Next" to onNext)
    }

// The controls of a selected comment, its subreddit when shown outside its thread, and the byline.
@Composable
private fun CommentHeader(
    comment: Comment,
    showControls: Boolean,
    controls: CommentControls,
    showSubreddit: Boolean,
    isHidden: Boolean,
    loggedInUsername: String?,
    navigationHandler: NavigationHandler,
) {
    Column {
        if (showControls) {
            CommentTopControls(controls)
            Spacer(modifier = Modifier.height(4.dp))
        }
        if (showSubreddit) {
            InlineLinks {
                Text(
                    text = "r/${comment.subreddit}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.clickable { navigationHandler.onSubredditClick(comment.subreddit) },
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
        }
        InlineLinks {
            CommentByline(
                comment = comment,
                isHidden = isHidden,
                loggedInUsername = loggedInUsername,
                onUserClick = { navigationHandler.onUserClick(comment.author) },
            )
        }
    }
}

@Composable
private fun CommentTopControls(controls: CommentControls) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            CommentControlButton("Done", controls.onDone)
            CommentControlButton("Hide", controls.onHide)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            CommentControlButton(controls.first.first, controls.first.second)
            CommentControlButton(controls.second.first, controls.second.second)
        }
    }
}

@Composable
private fun CommentControlButton(
    text: String,
    onClick: () -> Unit,
) {
    TextButton(onClick = onClick, modifier = Modifier.height(32.dp)) {
        Text(text, style = MaterialTheme.typography.labelMedium)
    }
}

// The author (colored for OP, moderators, admins and you), their flair, the score, the age, and whether the comment
// was edited or is hidden.
@Composable
private fun CommentByline(
    comment: Comment,
    isHidden: Boolean,
    loggedInUsername: String?,
    onUserClick: () -> Unit,
) {
    val commentColors = commentColors()
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = comment.author,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color =
                when {
                    comment.isSubmitter -> commentColors.submitterColor
                    comment.distinguished == "moderator" -> commentColors.moderatorColor
                    comment.distinguished == "admin" -> commentColors.adminColor
                    loggedInUsername != null && comment.author == loggedInUsername -> commentColors.ownCommentColor
                    else -> MaterialTheme.colorScheme.onSurface
                },
            modifier = Modifier.clickable(onClick = onUserClick),
        )
        AuthorCakeDay(comment.authorFullname)
        if (comment.isSubmitter) {
            Spacer(modifier = Modifier.width(4.dp))
            Text("OP", style = MaterialTheme.typography.labelSmall, color = commentColors.submitterColor)
        }
        AuthorFlair(comment)
        Spacer(modifier = Modifier.width(8.dp))
        CommentScore(comment)
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = formatTimeAgo(comment.createdUtc) + if (comment.isEdited) " (edited)" else "",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (isHidden) {
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                Icons.Filled.VisibilityOff,
                contentDescription = "Hidden",
                modifier = Modifier.size(14.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

// Rich flair (with emoji) when the author has it, otherwise plain flair text.
@Composable
private fun RowScope.AuthorFlair(comment: Comment) {
    val flairText = comment.authorFlairText
    if (comment.authorFlairRichtext.isNotEmpty()) {
        Spacer(modifier = Modifier.width(4.dp))
        RichFlairChip(
            richtext = comment.authorFlairRichtext,
            backgroundColor = comment.authorFlairBackgroundColor,
            modifier = Modifier.weight(1f, fill = false),
        )
    } else if (!flairText.isNullOrBlank()) {
        Spacer(modifier = Modifier.width(4.dp))
        SubredditFlairChip(
            text = flairText,
            backgroundColor = comment.authorFlairBackgroundColor,
            modifier = Modifier.weight(1f, fill = false),
        )
    }
}

// The score in the color of your vote. Subreddits can hide scores for a while; tapping explains the [~].
@Composable
private fun CommentScore(comment: Comment) {
    val voteColors = voteColors()
    val context = LocalContext.current
    Text(
        text = if (comment.scoreHidden) "[~]" else formatNumber(comment.score),
        style = MaterialTheme.typography.labelSmall,
        color =
            when (comment.voteState) {
                VoteState.UPVOTED -> voteColors.upvoteColor
                VoteState.DOWNVOTED -> voteColors.downvoteColor
                VoteState.NONE -> MaterialTheme.colorScheme.onSurfaceVariant
            },
        modifier =
            if (comment.scoreHidden) {
                Modifier.clickable { showShortToast(context, "Score hidden by subreddit rules") }
            } else {
                Modifier
            },
    )
}

// Shown under a selected comment: edit and delete for your own, votes, more options, and reply. Voting again in the
// same direction removes the vote.
@Composable
private fun CommentActionRow(
    comment: Comment,
    isLoggedIn: Boolean,
    isOwnComment: Boolean,
    onVote: (direction: Int) -> Unit,
    actions: CommentActions,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
    ) {
        if (isLoggedIn && isOwnComment) {
            ActionIconButton(Icons.Default.Edit, "Edit", actions.onEdit)
            ActionIconButton(Icons.Default.Delete, "Delete", actions.onDelete, tint = MaterialTheme.colorScheme.error)
        }
        VoteArrows(comment.likes, enabled = isLoggedIn, onVote = onVote)
        CommentOverflowMenu(comment = comment, isLoggedIn = isLoggedIn, actions = actions)
        if (isLoggedIn) ReplyButton(actions.onReply)
    }
}

// Share, save, block the author and report (which need an account) and opening the comment on its own.
@Composable
private fun CommentOverflowMenu(
    comment: Comment,
    isLoggedIn: Boolean,
    actions: CommentActions,
) {
    var showContextMenu by remember { mutableStateOf(false) }
    val runAndClose = { action: () -> Unit ->
        showContextMenu = false
        action()
    }
    Box {
        ActionIconButton(Icons.Default.MoreVert, "More", onClick = { showContextMenu = true })
        DropdownMenu(
            expanded = showContextMenu,
            onDismissRequest = { showContextMenu = false },
        ) {
            DropdownMenuItem(
                text = { Text("Share") },
                onClick = { runAndClose(actions.onShare) },
                leadingIcon = { Icon(Icons.Default.Share, contentDescription = null) },
            )
            if (isLoggedIn) {
                DropdownMenuItem(
                    text = { Text(if (comment.isSaved) "Unsave" else "Save") },
                    onClick = { runAndClose(actions.onSave) },
                    leadingIcon = {
                        Icon(
                            if (comment.isSaved) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                            contentDescription = null,
                        )
                    },
                )
            }
            DropdownMenuItem(
                text = { Text("Go to comment") },
                onClick = { runAndClose { actions.onGoToCommentNav(comment.id) } },
                leadingIcon = { Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null) },
            )
            if (isLoggedIn) {
                BlockUserMenuItem(username = comment.author, onDone = { showContextMenu = false })
                ReportMenuItem(thingName = comment.name, subreddit = comment.subreddit, onDone = { showContextMenu = false })
            }
        }
    }
}
