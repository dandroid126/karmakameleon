package com.karmakameleon.android.ui.block

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.karmakameleon.android.ui.components.showShortToast
import com.karmakameleon.shared.data.repository.ActionRepository
import com.karmakameleon.shared.data.repository.BlockedUsers
import com.karmakameleon.shared.data.repository.BlockedUsersRepository
import com.karmakameleon.shared.data.repository.UserRepository
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

/**
 * Blocking and unblocking users, for the account [accountName]. [block] asks the user to confirm first, since a block
 * also stops them messaging the account. Both go through ActionRepository, which reports failures.
 */
class UserBlocking(
    val accountName: String?,
    val blockedUsers: BlockedUsers,
    val block: (String) -> Unit,
    val unblock: (String) -> Unit,
) {
    /** Whether [username] can be blocked: there's an account, and it's someone else, not a deleted one. */
    fun canBlock(username: String?): Boolean =
        accountName != null && username != null && username != DELETED_USER && !username.equals(accountName, ignoreCase = true)

    /** What a menu item for [username] says: Block, or Unblock when they're blocked. Null when they can't be blocked. */
    fun menuLabel(username: String?): String? {
        if (username == null || !canBlock(username)) return null
        return if (blockedUsers.isBlocked(username)) "Unblock u/$username" else "Block u/$username"
    }

    /** Blocks [username], or unblocks them when they're blocked. */
    fun toggle(username: String) {
        if (blockedUsers.isBlocked(username)) unblock(username) else block(username)
    }

    private companion object {
        const val DELETED_USER = "[deleted]"
    }
}

// Menus deep inside components that screens and tests also show on their own need it, like LocalReport.

/**
 * Blocks and unblocks users. The app provides it with [ProvideUserBlocking], so a Block item works the same in every
 * menu without each screen holding a dialog; without it, menus leave Block out.
 */
@Suppress("CompositionLocalAllowlist")
val LocalUserBlocking = compositionLocalOf<UserBlocking?> { null }

/** Provides [LocalUserBlocking] to [content], and shows the dialog that confirms a block. */
@Composable
fun ProvideUserBlocking(
    actions: ActionRepository = koinInject(),
    blockedUsersRepository: BlockedUsersRepository = koinInject(),
    userRepository: UserRepository = koinInject(),
    content: @Composable () -> Unit,
) {
    val account by userRepository.currentAccount.collectAsState()
    val blockedUsers by blockedUsersRepository.blockedUsers.collectAsState()
    var confirming by remember { mutableStateOf<String?>(null) }
    // The app's scope, not a screen's, so leaving the screen doesn't cancel the request.
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val accountName = account?.name
    val blocking =
        remember(accountName, blockedUsers) {
            UserBlocking(
                accountName = accountName,
                blockedUsers = blockedUsers,
                block = { confirming = it },
                unblock = { username ->
                    scope.launch { if (actions.unblockUser(username)) showShortToast(context, "Unblocked u/$username") }
                },
            )
        }
    CompositionLocalProvider(LocalUserBlocking provides blocking, content = content)
    confirming?.let { username ->
        BlockUserDialog(
            username = username,
            onConfirm = {
                confirming = null
                scope.launch { if (actions.blockUser(username)) showShortToast(context, "Blocked u/$username") }
            },
            onDismiss = { confirming = null },
        )
    }
}

/**
 * A menu item that blocks [username], or unblocks them when they're blocked. Left out without [LocalUserBlocking], or
 * when they can't be blocked, like the account's own posts.
 */
@Composable
fun BlockUserMenuItem(
    username: String?,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val blocking = LocalUserBlocking.current ?: return
    val label = blocking.menuLabel(username) ?: return
    DropdownMenuItem(
        text = { Text(label) },
        onClick = {
            onDone()
            username?.let(blocking::toggle)
        },
        leadingIcon = { Icon(Icons.Default.Block, contentDescription = null) },
        modifier = modifier,
    )
}

@Composable
private fun BlockUserDialog(
    username: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Block u/$username?") },
        text = { Text("They won't be able to message you or reply to your posts and comments. You can unblock them in Settings.") },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text("Block", color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}
