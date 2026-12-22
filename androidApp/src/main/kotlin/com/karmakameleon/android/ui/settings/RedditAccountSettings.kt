package com.karmakameleon.android.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.karmakameleon.shared.data.repository.BlockedUsers

/**
 * Settings kept on Reddit, for the logged-in account, unlike the app's own settings: the users it has blocked, each
 * with a button that unblocks them.
 */
internal fun LazyListScope.redditAccountSettings(
    blockedUsers: BlockedUsers,
    onUnblock: (String) -> Unit,
    onRetry: () -> Unit,
) {
    item { SettingsSectionHeader("Reddit Account") }
    item {
        SettingTitle(
            title = "Blocked Users",
            description = "Blocked on Reddit. They can't message you or reply to your posts and comments",
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        )
    }
    when {
        blockedUsers.users.isNotEmpty() -> {
            items(blockedUsers.users, key = { it.name.lowercase() }) { user ->
                BlockedUserRow(user.name, onUnblock = { onUnblock(user.name) })
            }
        }

        blockedUsers.isLoading -> {
            item { LoadingRow() }
        }

        blockedUsers.error != null -> {
            item { LoadFailedRow(blockedUsers.error.orEmpty(), onRetry) }
        }

        else -> {
            item { NoteText("No blocked users") }
        }
    }
}

@Composable
private fun BlockedUserRow(
    username: String,
    onUnblock: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text("u/$username", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        OutlinedButton(onClick = onUnblock) { Text("Unblock") }
    }
}

@Composable
private fun LoadingRow() {
    Row(modifier = Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.Center) {
        CircularProgressIndicator()
    }
}

@Composable
private fun LoadFailedRow(
    error: String,
    onRetry: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "Couldn't load blocked users: $error",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onRetry) { Text("Retry") }
    }
}

@Composable
private fun NoteText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    )
}
