package com.karmakameleon.android.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallMerge
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.karmakameleon.android.ui.theme.mediaColors
import com.karmakameleon.android.ui.theme.postFlairColors
import com.karmakameleon.android.ui.theme.readStateColors
import com.karmakameleon.shared.domain.model.FlairRichtext
import com.karmakameleon.shared.domain.model.NsfwPreviewMode
import com.karmakameleon.shared.domain.model.Post
import com.karmakameleon.shared.util.flairNeedsDarkText
import com.karmakameleon.shared.util.markdown.markdownPreviewText
import com.karmakameleon.shared.util.parseFlairColor
import java.util.Locale
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val DAYS_PER_WEEK = 7
private const val DAYS_PER_MONTH = 30
private const val DAYS_PER_YEAR = 365
private const val THOUSAND = 1_000
private const val MILLION = 1_000_000

private val POST_CARD_MAX_CONTENT_HEIGHT = 400.dp

// Room for an emoji or a few letters.
private val MIN_CUT_OFF_FLAIR_WIDTH = 48.dp

@Composable
fun PostCard(
    post: Post,
    actions: PostActions,
    isLoggedIn: Boolean,
    modifier: Modifier = Modifier,
    isRead: Boolean = false,
    nsfwPreviewMode: NsfwPreviewMode = NsfwPreviewMode.DO_NOT_PREFETCH,
    spoilerPreviewsEnabled: Boolean = false,
) {
    val readStateColors = readStateColors()
    Card(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp)
                .clickable(onClick = actions.onClick),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            PostCardHeader(post = post, onSubredditClick = actions.onSubredditClick, onUserClick = actions.onUserClick)
            Spacer(modifier = Modifier.height(8.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                PostFlairChips(post)
            }
            if (post.hasFlairs) {
                Spacer(modifier = Modifier.height(4.dp))
            }

            Text(
                text = post.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = if (isRead) FontWeight.Normal else FontWeight.Bold,
                color = if (isRead) readStateColors.readTitleColor else MaterialTheme.colorScheme.onSurface,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )

            if (post.isSpoiler && !spoilerPreviewsEnabled) {
                Spacer(modifier = Modifier.height(8.dp))
                // Tapping it opens the post, like tapping anywhere else on the card.
                SpoilerBlackBox()
            } else {
                PostCardPreview(post = post, nsfwPreviewMode = nsfwPreviewMode)
            }

            Spacer(modifier = Modifier.height(8.dp))
            PostCardActionRow(post = post, isLoggedIn = isLoggedIn, actions = actions)
        }
    }
}

@Composable
private fun PostCardHeader(
    post: Post,
    onSubredditClick: () -> Unit,
    onUserClick: () -> Unit,
) {
    InlineLinks {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = "r/${post.subreddit}",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clickable(onClick = onSubredditClick),
            )
            Text(
                text = " • ",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            PostAuthorAndAge(post = post, onUserClick = onUserClick)
        }
    }
}

// The post's image, text or link, cut off at a maximum height.
@Composable
private fun PostCardPreview(
    post: Post,
    nsfwPreviewMode: NsfwPreviewMode,
) {
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(max = POST_CARD_MAX_CONTENT_HEIGHT)
                .clipToBounds(),
    ) {
        Column {
            // Thumbnail/Preview (for both videos and images)
            val previewImage = post.preview?.images?.firstOrNull()
            val galleryUrl =
                post.galleryData
                    ?.items
                    ?.firstOrNull()
                    ?.url
            val highResUrl =
                previewImage?.source?.url
                    ?: galleryUrl
                    ?: post.thumbnail?.takeIf { it.startsWith("http") }
                    ?: post.url.takeIf { post.isImagePost }
            val lowResUrl =
                previewImage?.resolutions?.firstOrNull()?.url
                    ?: post.thumbnail?.takeIf { it.startsWith("http") }

            if (highResUrl != null) {
                Spacer(modifier = Modifier.height(8.dp))
                PostPreviewImage(post = post, lowResUrl = lowResUrl, highResUrl = highResUrl, nsfwPreviewMode = nsfwPreviewMode)
            }

            // Self text preview: plain text without the markdown syntax, so it has no clickable links
            val selfText = post.selfText
            val preview = remember(selfText) { selfText?.let(::markdownPreviewText).orEmpty() }
            if (post.isTextPost && preview.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = preview,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 6,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (post.isLinkPost) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = post.domain,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary,
                )
            }
        }
    }
}

// NSFW previews are hidden, blurred or shown depending on the setting.
@Composable
private fun PostPreviewImage(
    post: Post,
    lowResUrl: String?,
    highResUrl: String,
    nsfwPreviewMode: NsfwPreviewMode,
) {
    when {
        !post.isNsfw || nsfwPreviewMode == NsfwPreviewMode.SHOW_PREVIEWS -> PreviewImage(post, lowResUrl, highResUrl)
        nsfwPreviewMode == NsfwPreviewMode.DO_NOT_PREFETCH -> NsfwBlackBox()
        else -> NsfwBlurredImage(lowResUrl = lowResUrl, highResUrl = highResUrl)
    }
}

// The preview image, marked "1/N" for a gallery.
@Composable
private fun PreviewImage(
    post: Post,
    lowResUrl: String?,
    highResUrl: String,
) {
    val mediaColors = mediaColors()
    Box {
        ProgressiveAsyncImage(
            lowResUrl = lowResUrl,
            highResUrl = highResUrl,
            contentDescription = null,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 300.dp)
                    .clip(RoundedCornerShape(8.dp)),
            // Commenting this out for now, but this is where we would add the clickability of the image to
            // follow the link.
            // I can't decide if I like it or not.
            // Maybe this will be configurable in the settings.
//                .then(
//                    if (post.isLinkPost) Modifier.clickable { onLinkClick(post.url) }
//                    else Modifier
//                ),
            contentScale = ContentScale.Crop,
        )
        val galleryCount = post.galleryData?.items?.size ?: 0
        if (galleryCount > 1) {
            Surface(
                color = mediaColors.overlayBadgeColor,
                shape = RoundedCornerShape(12.dp),
                modifier =
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp),
            ) {
                Text(
                    text = "1/$galleryCount",
                    style = MaterialTheme.typography.labelSmall,
                    color = mediaColors.onOverlayColor,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun PostCardActionRow(
    post: Post,
    isLoggedIn: Boolean,
    actions: PostActions,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        PostVotePill(post = post, isLoggedIn = isLoggedIn, onUpvote = actions.onUpvote, onDownvote = actions.onDownvote)
        PostCommentCount(post)
        Spacer(modifier = Modifier.weight(1f))

        if (post.isLinkPost) {
            PostActionIcon(Icons.AutoMirrored.Outlined.OpenInNew, "Open link") { actions.onLinkClick(post.url) }
        }
        if (post.isCrosspost) {
            PostActionIcon(Icons.AutoMirrored.Filled.CallMerge, "View original post", actions.onCrosspostClick)
        }
        if (isLoggedIn) {
            SavePostButton(
                post = post,
                onClick = actions.onSave,
                unsavedTint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(32.dp),
            )
        }
        PostMoreMenu(post = post, isLoggedIn = isLoggedIn, onHide = actions.onHide, onBlockSubreddit = actions.onBlockSubreddit)
    }
}

// The comment count. When commenting is closed it's dimmed and explains why when tapped.
@Composable
private fun PostCommentCount(post: Post) {
    val context = LocalContext.current
    val commentingDisabled = post.isCommentingDisabled
    val color =
        if (commentingDisabled) {
            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .background(
                    MaterialTheme.colorScheme.surfaceVariant,
                    RoundedCornerShape(20.dp),
                ).padding(horizontal = 12.dp, vertical = 6.dp)
                .then(
                    if (commentingDisabled) {
                        Modifier.clickable { showShortToast(context, post.commentingDisabledReason) }
                    } else {
                        Modifier
                    },
                ),
    ) {
        CommentCountLabel(count = post.numComments, color = color)
    }
}

/** A chat bubble and the number of comments, read out as "N comments". The feed's cards and the post screen use it. */
@Composable
fun CommentCountLabel(
    count: Int,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.clearAndSetSemantics { contentDescription = "${formatNumber(count)} comments" },
    ) {
        Icon(
            imageVector = Icons.Outlined.ChatBubbleOutline,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = color,
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = formatNumber(count),
            style = MaterialTheme.typography.labelMedium,
            color = color,
        )
    }
}

@Composable
private fun PostActionIcon(
    imageVector: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier.size(32.dp),
    ) {
        Icon(
            imageVector = imageVector,
            contentDescription = contentDescription,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun PostMoreMenu(
    post: Post,
    isLoggedIn: Boolean,
    onHide: () -> Unit,
    onBlockSubreddit: (() -> Unit)?,
) {
    var showMenu by remember { mutableStateOf(false) }
    Box {
        PostActionIcon(Icons.Default.MoreVert, "More options") { showMenu = true }

        DropdownMenu(
            expanded = showMenu,
            onDismissRequest = { showMenu = false },
        ) {
            if (isLoggedIn) {
                DropdownMenuItem(
                    text = { Text(if (post.isHidden) "Unhide" else "Hide") },
                    onClick = {
                        onHide()
                        showMenu = false
                    },
                    leadingIcon = {
                        Icon(
                            Icons.Default.VisibilityOff,
                            contentDescription = null,
                        )
                    },
                )
            }
            CopyLinkMenuItems(post = post, onDone = { showMenu = false })
            BlockAndReportMenuItems(post, isLoggedIn, onBlockSubreddit, onDone = { showMenu = false })
        }
    }
}

// The NSFW, Spoiler and Pinned chips: filled and bold, so the warnings stand out.

@Composable
internal fun NsfwChip() {
    val colors = postFlairColors()
    StatusChip(text = "NSFW", containerColor = colors.nsfwChipColor, contentColor = colors.onNsfwChipColor)
}

@Composable
internal fun SpoilerChip() {
    val colors = postFlairColors()
    StatusChip(text = "Spoiler", containerColor = colors.spoilerChipColor, contentColor = colors.onSpoilerChipColor)
}

@Composable
internal fun PinnedChip() {
    val colors = postFlairColors()
    StatusChip(text = "Pinned", containerColor = colors.pinnedChipColor, contentColor = colors.onPinnedChipColor)
}

@Composable
private fun StatusChip(
    text: String,
    containerColor: Color,
    contentColor: Color,
) {
    Surface(
        color = containerColor,
        shape = RoundedCornerShape(4.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = contentColor,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

// Whether RichFlairChip draws anything for this part of a flair.
private val FlairRichtext.isVisible: Boolean
    get() =
        when (type) {
            "text" -> !text.isNullOrBlank()
            "emoji" -> url != null
            else -> false
        }

/**
 * The author's flair in the subreddit, after their name. Cut off when there isn't room for all of it, and left out when
 * there's next to none.
 */
@Composable
internal fun RowScope.AuthorFlair(
    text: String?,
    richtext: List<FlairRichtext>,
    backgroundColor: String?,
) {
    if (!hasFlair(text, richtext)) return
    Spacer(modifier = Modifier.width(4.dp))
    FlairChip(
        text = text,
        richtext = richtext,
        backgroundColor = backgroundColor,
        modifier = Modifier.weight(1f, fill = false).leftOutWhenCutBelow(MIN_CUT_OFF_FLAIR_WIDTH),
    )
}

// Draws nothing when the content doesn't fit and would be cut off to less than [minWidth].
private fun Modifier.leftOutWhenCutBelow(minWidth: Dp): Modifier =
    layout { measurable, constraints ->
        val isCutOff = measurable.maxIntrinsicWidth(constraints.maxHeight) > constraints.maxWidth
        if (isCutOff && constraints.maxWidth < minWidth.roundToPx()) {
            layout(0, 0) {}
        } else {
            val placeable = measurable.measure(constraints)
            layout(placeable.width, placeable.height) { placeable.place(0, 0) }
        }
    }

/** Whether there's anything for [FlairChip] to show. */
internal fun hasFlair(
    text: String?,
    richtext: List<FlairRichtext>,
): Boolean = richtext.any { it.isVisible } || !text.isNullOrBlank()

/** A post's or user's flair: with its custom emojis when Reddit sends its [richtext], otherwise its plain [text]. */
@Composable
internal fun FlairChip(
    text: String?,
    richtext: List<FlairRichtext>,
    backgroundColor: String?,
    modifier: Modifier = Modifier,
) {
    if (richtext.any { it.isVisible }) {
        RichFlairChip(richtext = richtext, backgroundColor = backgroundColor, modifier = modifier)
    } else if (!text.isNullOrBlank()) {
        SubredditFlairChip(text = text, backgroundColor = backgroundColor, modifier = modifier)
    }
}

/**
 * Flair whose color is chosen by the subreddit. Drawn filled like on Reddit, with black or white
 * text (whichever is more readable) so it stays legible on any background in light and dark mode.
 * Flairs without a color get a neutral chip.
 */
@Composable
private fun SubredditFlairChip(
    text: String,
    backgroundColor: String?,
    modifier: Modifier = Modifier,
) {
    val (containerColor, contentColor) = subredditFlairColors(backgroundColor)
    Surface(
        color = containerColor,
        shape = RoundedCornerShape(4.dp),
        modifier = modifier,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

@Composable
@ReadOnlyComposable
private fun subredditFlairColors(backgroundColor: String?): Pair<Color, Color> {
    val argb =
        parseFlairColor(backgroundColor)
            ?: return MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
    val flairColors = postFlairColors()
    return Color(argb) to if (flairNeedsDarkText(argb)) flairColors.flairDarkTextColor else flairColors.flairLightTextColor
}

@Composable
private fun RichFlairChip(
    richtext: List<FlairRichtext>,
    backgroundColor: String?,
    modifier: Modifier = Modifier,
) {
    val (containerColor, contentColor) = subredditFlairColors(backgroundColor)
    Surface(
        color = containerColor,
        shape = RoundedCornerShape(4.dp),
        modifier = modifier.clipToBounds(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        ) {
            richtext.forEach { part ->
                when (part.type) {
                    "text" -> {
                        part.text?.let {
                            Text(
                                text = it,
                                style = MaterialTheme.typography.labelSmall,
                                color = contentColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    "emoji" -> {
                        part.url?.let { url ->
                            coil3.compose.AsyncImage(
                                model = url,
                                contentDescription = part.text,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

fun formatTimeAgo(
    timestampSeconds: Long,
    nowMillis: Long = System.currentTimeMillis(),
): String {
    val age = nowMillis.milliseconds - timestampSeconds.seconds
    val days = age.inWholeDays

    return when {
        age < 1.minutes -> "now"
        age < 1.hours -> "${age.inWholeMinutes}m"
        age < 1.days -> "${age.inWholeHours}h"
        days < DAYS_PER_WEEK -> "${days}d"
        days < DAYS_PER_MONTH -> "${days / DAYS_PER_WEEK}w"
        days < DAYS_PER_YEAR -> "${days / DAYS_PER_MONTH}mo"
        else -> "${days / DAYS_PER_YEAR}y"
    }
}

fun formatNumber(num: Int): String =
    when {
        num >= MILLION -> String.format(Locale.getDefault(), "%.1fM", num.toDouble() / MILLION)
        num >= THOUSAND -> String.format(Locale.getDefault(), "%.1fK", num.toDouble() / THOUSAND)
        else -> num.toString()
    }
