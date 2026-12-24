package com.karmakameleon.shared.domain.model

import com.karmakameleon.shared.domain.markdown.MarkdownBlock
import kotlinx.serialization.Serializable
import kotlin.time.Instant

data class Comment(
    val id: String,
    val name: String, // fullname e.g., t1_xxxxx
    val parentId: String,
    val linkId: String,
    val author: String,
    val body: String,
    // [body] parsed, so the comment's text shows on its first frame. It's parsed with the comment, off the main thread,
    // and again whenever [body] changes, like after an edit.
    val bodyBlocks: List<MarkdownBlock>,
    val bodyHtml: String,
    val score: Int,
    val created: Long,
    val createdUtc: Long,
    val isSubmitter: Boolean, // is OP
    val distinguished: String?, // moderator, admin
    val isStickied: Boolean,
    val isLocked: Boolean,
    val isArchived: Boolean,
    val isSaved: Boolean,
    val isCollapsed: Boolean,
    val likes: Boolean?, // null = no vote
    val depth: Int,
    val replies: List<Comment>,
    val moreReplies: MoreComments?,
    val authorFlairText: String?,
    val authorFlairBackgroundColor: String?,
    val authorFlairRichtext: List<FlairRichtext> = emptyList(),
    val scoreHidden: Boolean,
    val edited: Long?, // timestamp if edited, null if not
    val subreddit: String,
    val permalink: String,
    // Reddit's text, which an edit starts from. [body] can differ: it shows images in place of their placeholders.
    val sourceBody: String = body,
    // The images Reddit has finished processing, by media ID, which [body] shows in place of their placeholders.
    val readyMedia: Map<String, String> = emptyMap(),
    // The author's account fullname (t2_...), which looks up their account's creation date. Null for deleted authors.
    val authorFullname: String? = null,
) {
    val voteState: VoteState get() =
        when (likes) {
            true -> VoteState.UPVOTED
            false -> VoteState.DOWNVOTED
            null -> VoteState.NONE
        }

    val createdInstant: Instant get() = Instant.fromEpochSeconds(createdUtc)
    val isEdited: Boolean get() = edited != null
}

@Serializable
data class MoreComments(
    val id: String,
    val name: String,
    val parentId: String,
    val count: Int,
    val depth: Int,
    // List of comment IDs
    val children: List<String>,
)

@Serializable
data class FlairRichtext(
    val type: String, // "text" or "emoji"
    val text: String? = null, // An emoji's is its name, like ":cat3:"
    val url: String? = null,
)

enum class CommentSort(
    val value: String,
    val displayName: String,
) {
    CONFIDENCE("confidence", "Best"),
    TOP("top", "Top"),
    NEW("new", "New"),
    CONTROVERSIAL("controversial", "Controversial"),
    OLD("old", "Old"),
    QA("qa", "Q&A"),
}
