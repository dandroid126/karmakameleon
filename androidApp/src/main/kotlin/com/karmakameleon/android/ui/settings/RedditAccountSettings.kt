package com.karmakameleon.android.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.karmakameleon.shared.data.repository.BlockedUsers

/**
 * Settings kept on Reddit, for the logged-in account, unlike the app's own settings. Blocked users can be a long list,
 * so they get their own screen, opened with [onBlockedUsersClick].
 */
internal fun LazyListScope.redditAccountSettings(
    blockedUsers: BlockedUsers,
    onBlockedUsersClick: () -> Unit,
) {
    item { SettingsSectionHeader("Reddit Account") }
    item {
        Row(
            modifier = Modifier.fillMaxWidth().clickable(onClick = onBlockedUsersClick).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SettingTitle(title = "Blocked Users", description = blockedUsersSummary(blockedUsers), modifier = Modifier.weight(1f))
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

// How many users are blocked, once that's known.
private fun blockedUsersSummary(blockedUsers: BlockedUsers): String =
    when {
        blockedUsers.isLoading && blockedUsers.users.isEmpty() -> "Loading…"
        blockedUsers.error != null && blockedUsers.users.isEmpty() -> "Couldn't load blocked users"
        blockedUsers.users.size == 1 -> "1 user blocked on Reddit"
        else -> "${blockedUsers.users.size} users blocked on Reddit"
    }
