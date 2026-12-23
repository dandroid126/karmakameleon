package com.karmakameleon.shared.data.repository

import com.karmakameleon.shared.domain.model.Listing
import com.karmakameleon.shared.domain.model.Message

/**
 * The unread messages a check of the inbox found, to tell which ones are new in the next. Only the newest page is
 * loaded, so a message missing from [ids] isn't always new: reading one brings an older one onto the page, which can be
 * years old. [backTo] is when the page's oldest message was sent if there were more after it, and null if the page had
 * every unread message.
 */
data class SeenUnread(
    val ids: Set<String>,
    val backTo: Long?,
) {
    constructor(unread: Listing<Message>) : this(
        ids = unread.items.map { it.id }.toSet(),
        backTo = if (unread.hasMore) unread.items.minOfOrNull { it.createdUtc } else null,
    )

    fun hasNewIn(unread: Listing<Message>): Boolean = unread.items.any { it.id !in ids && (backTo == null || it.createdUtc > backTo) }
}
