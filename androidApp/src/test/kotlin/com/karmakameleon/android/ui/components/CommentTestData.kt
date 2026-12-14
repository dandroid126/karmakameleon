package com.karmakameleon.android.ui.components

import com.karmakameleon.android.navigation.NavigationHandler
import com.karmakameleon.shared.domain.model.Comment
import com.karmakameleon.shared.util.markdown.MarkdownParser
import com.karmakameleon.shared.util.markdown.parseMarkdownBlocks
import kotlinx.coroutines.Dispatchers
import org.junit.rules.ExternalResource
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module

// A top-level comment. Tests change what they need with copy().
fun testComment(): Comment {
    val created = threeHoursAgo
    val body = "Sealed classes are great, but **value classes** are underrated."
    return Comment(
        id = "c1",
        name = "t1_c1",
        parentId = "t3_abc123",
        linkId = "t3_abc123",
        author = "commenter",
        body = body,
        bodyBlocks = parseMarkdownBlocks(body),
        bodyHtml = "",
        score = 42,
        created = created,
        createdUtc = created,
        isSubmitter = false,
        distinguished = null,
        isStickied = false,
        isLocked = false,
        isArchived = false,
        isSaved = false,
        isCollapsed = false,
        likes = null,
        depth = 0,
        replies = emptyList(),
        moreReplies = null,
        authorFlairText = null,
        authorFlairBackgroundColor = null,
        scoreHidden = false,
        edited = null,
        subreddit = "Kotlin",
        permalink = "/r/Kotlin/comments/abc123/_/c1/",
    )
}

/** Records which of a comment's actions ran, in order. */
class RecordedCommentActions {
    val calls = mutableListOf<String>()

    val actions =
        CommentActions(
            onSelect = { calls += "select" },
            onDone = { calls += "done" },
            onShare = { calls += "share" },
            onReply = { calls += "reply" },
            onEdit = { calls += "edit" },
            onDelete = { calls += "delete" },
            onSave = { calls += "save" },
            onVote = { calls += "vote $it" },
            onGoToCommentNav = { calls += "go to $it" },
            onHide = { calls += "hide" },
            onPrev = { calls += "prev" },
            onNext = { calls += "next" },
            onRoot = { calls += "root" },
            onParent = { calls += "parent" },
            onTouchStart = {},
            onInlineImageClick = { calls += "image $it" },
            onInlineImageResize = {},
        )
}

/**
 * Gives the components what they get from Koin: a [NavigationHandler] that records where it was asked to go, the
 * tables' [TableColumnWidths], and a [MarkdownParser] for the reply preview.
 */
class NavigationRule : ExternalResource() {
    val calls = mutableListOf<String>()

    private val handler =
        NavigationHandler().apply {
            onSubredditClick = { calls += "subreddit $it" }
            onUserClick = { calls += "user $it" }
            onExternalLinkClick = { calls += "external $it" }
        }

    override fun before() {
        startKoin {
            modules(
                module {
                    single { handler }
                    single { TableColumnWidths(Dispatchers.Main) }
                    single { MarkdownParser(Dispatchers.Main) }
                },
            )
        }
    }

    override fun after() {
        stopKoin()
    }
}

// When cakeDayOf's account was made: Jan 5, 2012, at 05:24 UTC.
private const val CAKE_DAY_ACCOUNT_CREATED = 1325741068L

/** A time on cakeDayOf's cake day: Jan 5, 2026, at noon UTC. */
const val CAKE_DAY_NOW = 1767614400000L

/** Cake days where only [authorFullname]'s account has its cake day, at a fixed time. */
fun cakeDayOf(authorFullname: String): CakeDays = CakeDays(mapOf(authorFullname to CAKE_DAY_ACCOUNT_CREATED), CAKE_DAY_NOW)
