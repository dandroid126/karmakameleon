package com.karmakameleon.android.ui.components

import com.karmakameleon.android.ui.block.UserBlocking
import com.karmakameleon.shared.data.repository.BlockedUsers
import com.karmakameleon.shared.domain.model.BlockedUser

/** Blocking for the account "me", who has blocked [alreadyBlocked], recording each block and unblock. */
fun blocking(
    blocked: (String) -> Unit = {},
    unblocked: (String) -> Unit = {},
    alreadyBlocked: List<String> = emptyList(),
) = UserBlocking("me", BlockedUsers(alreadyBlocked.map { BlockedUser(it) }), blocked, unblocked)
