package com.karmakameleon.android.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.karmakameleon.android.ui.block.LocalUserBlocking
import com.karmakameleon.android.ui.components.UniversalTopAppBar
import com.karmakameleon.shared.data.repository.BlockedUsers
import com.karmakameleon.shared.data.repository.BlockedUsersRepository
import org.koin.compose.koinInject

/**
 * The users the account has blocked on Reddit, most recently blocked first, each with a button that unblocks them.
 * Opening it, or pulling it down, loads the list again, to pick up blocks made elsewhere, like on Reddit's site.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BlockedUsersScreen(
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
    blockedUsersRepository: BlockedUsersRepository = koinInject(),
) {
    val blockedUsers by blockedUsersRepository.blockedUsers.collectAsState()
    val unblock = LocalUserBlocking.current?.unblock
    LaunchedEffect(blockedUsersRepository) { blockedUsersRepository.refresh() }

    Scaffold(
        modifier = modifier,
        topBar = {
            UniversalTopAppBar(
                title = { Text("Blocked Users") },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        PullToRefreshBox(
            // The first load shows its own spinner in the middle.
            isRefreshing = blockedUsers.isLoading && blockedUsers.users.isNotEmpty(),
            onRefresh = blockedUsersRepository::refresh,
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            BlockedUsersContent(blockedUsers, onUnblock = { unblock?.invoke(it) }, onRetry = blockedUsersRepository::refresh)
        }
    }
}

@Composable
private fun BlockedUsersContent(
    blockedUsers: BlockedUsers,
    onUnblock: (String) -> Unit,
    onRetry: () -> Unit,
) {
    when {
        blockedUsers.users.isNotEmpty() -> {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                // A failed reload keeps the list it had, so it says so above it.
                blockedUsers.error?.let { error ->
                    item { RefreshFailedRow(error, onRetry) }
                }
                item {
                    Text(
                        text = "They can't message you or reply to your posts and comments",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }
                items(blockedUsers.users, key = { it.name.lowercase() }) { user ->
                    BlockedUserRow(user.name, onUnblock = { onUnblock(user.name) })
                }
            }
        }

        blockedUsers.isLoading -> {
            CenteredBox { CircularProgressIndicator() }
        }

        blockedUsers.error != null -> {
            CenteredBox {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "Couldn't load blocked users: ${blockedUsers.error}",
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center,
                    )
                    TextButton(onClick = onRetry) { Text("Retry") }
                }
            }
        }

        else -> {
            CenteredBox { Text("No blocked users", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

@Composable
private fun RefreshFailedRow(
    error: String,
    onRetry: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "Couldn't refresh: $error",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onRetry) { Text("Retry") }
    }
}

@Composable
private fun BlockedUserRow(
    username: String,
    onUnblock: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text("u/$username", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        OutlinedButton(onClick = onUnblock) { Text("Unblock") }
    }
}

@Composable
private fun CenteredBox(content: @Composable () -> Unit) {
    Box(modifier = Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) { content() }
}
