package com.karmakameleon.shared.domain.model

import com.karmakameleon.shared.domain.markdown.MarkdownBlock
import com.karmakameleon.shared.util.extractYouTubeVideoId
import com.karmakameleon.shared.util.markdown.parseMarkdownBlocks
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlin.time.Instant

@Serializable
data class Post(
    val id: String,
    val name: String, // fullname e.g., t3_xxxxx
    val title: String,
    val author: String,
    val subreddit: String,
    val subredditId: String,
    val selfText: String?,
    val selfTextHtml: String?,
    // [selfText] parsed, or null until it is: only the post's own page shows its text in full, so a feed, which shows
    // the start of it, doesn't parse it. See [withParsedSelfText].
    @Transient val selfTextBlocks: List<MarkdownBlock>? = null,
    val url: String,
    val permalink: String,
    val thumbnail: String?,
    val thumbnailWidth: Int?,
    val thumbnailHeight: Int?,
    val preview: Preview?,
    val score: Int,
    val upvoteRatio: Float,
    val numComments: Int,
    val created: Long,
    val createdUtc: Long,
    val isNsfw: Boolean,
    val subredditIsNsfw: Boolean = false,
    val subredditNsfwKnown: Boolean = false,
    val isSpoiler: Boolean,
    val isStickied: Boolean,
    val isLocked: Boolean,
    val isArchived: Boolean,
    val isSaved: Boolean,
    val isHidden: Boolean,
    val likes: Boolean?, // null = no vote, true = upvote, false = downvote
    val domain: String,
    val postHint: String?,
    val linkFlairText: String?,
    val linkFlairBackgroundColor: String?,
    val linkFlairTextColor: String?,
    // The flair's text and custom emojis, in order. Reddit only sends it for some flairs; the others just have the text.
    val linkFlairRichtext: List<FlairRichtext> = emptyList(),
    val authorFlairText: String?,
    val authorFlairBackgroundColor: String? = null,
    val authorFlairRichtext: List<FlairRichtext> = emptyList(),
    val distinguished: String?, // moderator, admin, etc.
    val media: Media?,
    val galleryData: GalleryData?,
    val crosspostParent: String?,
    val isCrosspost: Boolean = false,
    val crosspostParentSubreddit: String? = null,
    val crosspostParentPermalink: String? = null,
    val suggestedSort: CommentSort? = null,
    // The author's account fullname (t2_...), which looks up their account's creation date. Null for deleted authors.
    val authorFullname: String? = null,
    // Whether the subreddit leaves previews and thumbnails out of its own pages. Only known for a post from a listing.
    val subredditHidesMedia: Boolean = false,
) {
    val isTextPost: Boolean get() = postHint == "self" || (url.contains("reddit.com") && selfText != null)
    val isImagePost: Boolean get() =
        postHint == "image" || url.endsWith(".jpg") || url.endsWith(".jpeg") || url.endsWith(".png") ||
            url.endsWith(".gif")
    val isVideoPost: Boolean get() = postHint == "hosted:video" || postHint == "rich:video"
    val isLinkPost: Boolean get() = !isTextPost && !isImagePost && !isVideoPost && !isGallery
    val isGallery: Boolean get() = galleryData != null
    val hasPreviewData: Boolean get() = preview != null || thumbnail != null

    /** This post with what it lacks to show its preview, from [other], another copy of it. Reddit leaves out the hint with the preview. */
    fun withPreviewDataOf(other: Post): Post =
        copy(
            preview = preview ?: other.preview,
            thumbnail = thumbnail ?: other.thumbnail,
            thumbnailWidth = thumbnailWidth ?: other.thumbnailWidth,
            thumbnailHeight = thumbnailHeight ?: other.thumbnailHeight,
            postHint = postHint ?: other.postHint,
        )

    val voteState: VoteState get() =
        when (likes) {
            true -> VoteState.UPVOTED
            false -> VoteState.DOWNVOTED
            null -> VoteState.NONE
        }

    val isDeleted: Boolean get() = author == "[deleted]"

    val isVotingDisabled: Boolean get() = isLocked || isDeleted || isArchived

    val votingDisabledReason: String? get() =
        when {
            isLocked -> "This post is locked and cannot be voted on"
            isDeleted -> "This post has been deleted and cannot be voted on"
            isArchived -> "This post has been archived and cannot be voted on"
            else -> null
        }

    val isCommentingDisabled: Boolean get() = isLocked || isArchived

    val commentingDisabledReason: String? get() =
        when {
            isLocked -> "This post is locked and cannot be commented on"
            isArchived -> "This post has been archived and cannot be commented on"
            else -> null
        }

    val createdInstant: Instant get() = Instant.fromEpochSeconds(createdUtc)

    val isYouTubePost: Boolean get() = extractYouTubeVideoId(url) != null

    val contentLink: String? get() =
        when {
            isImagePost -> url
            isYouTubePost -> url
            isVideoPost -> media?.redditVideo?.fallbackUrl ?: preview?.redditVideoPreview?.fallbackUrl
            isGallery -> url
            isLinkPost -> url
            else -> null // text posts have no content link
        }
}

@Serializable
data class Preview(
    val images: List<PreviewImage>,
    val enabled: Boolean,
    val redditVideoPreview: RedditVideo? = null,
)

@Serializable
data class PreviewImage(
    val source: ImageSource,
    val resolutions: List<ImageSource>,
    val mp4Url: String? = null,
)

@Serializable
data class ImageSource(
    val url: String,
    val width: Int,
    val height: Int,
)

@Serializable
data class Media(
    val redditVideo: RedditVideo?,
)

@Serializable
data class RedditVideo(
    val fallbackUrl: String,
    val height: Int,
    val width: Int,
    val duration: Int,
    val isGif: Boolean,
)

@Serializable
data class GalleryData(
    val items: List<GalleryItem>,
)

@Serializable
data class GalleryItem(
    val mediaId: String,
    val id: Long,
    val caption: String?,
    val url: String? = null,
    val isVideo: Boolean = false,
    val gifUrl: String? = null,
)

enum class VoteState {
    NONE,
    UPVOTED,
    DOWNVOTED,
}

enum class PostSort(
    val value: String,
) {
    HOT("hot"),
    NEW("new"),
    TOP("top"),
    RISING("rising"),
    CONTROVERSIAL("controversial"),
    BEST("best"),
}

enum class TimeFilter(
    val value: String,
) {
    HOUR("hour"),
    DAY("day"),
    WEEK("week"),
    MONTH("month"),
    YEAR("year"),
    ALL("all"),
}

/** The post with its text parsed, for its own page. Parsing a long post takes a while, so call it off the main thread. */
fun Post.withParsedSelfText(): Post = copy(selfTextBlocks = selfText?.let(::parseMarkdownBlocks))
