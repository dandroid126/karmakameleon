package com.karmakameleon.android.ui.components

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cake
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.karmakameleon.android.ui.theme.userColors
import com.karmakameleon.shared.data.repository.AccountCreatedRepository
import org.koin.compose.koinInject
import com.karmakameleon.shared.util.isCakeDay as isAccountCakeDay

/**
 * Which authors have their cake day at [nowMillis], from when their accounts were made ([createdUtc], by account
 * fullname). [request] asks for an account that isn't known yet. The app provides one with [ProvideCakeDays]; without
 * it, no cake shows and nothing is asked for.
 */
@Immutable
class CakeDays(
    private val createdUtc: Map<String, Long> = emptyMap(),
    private val nowMillis: Long = 0,
    val request: (String) -> Unit = {},
) {
    fun isCakeDay(authorFullname: String): Boolean = createdUtc[authorFullname]?.let { isAccountCakeDay(it, nowMillis) } == true
}

// Every username needs it, deep inside components that screens and tests also show on their own. Its default shows no
// cake, so those need no setup, where an injected one would need Koin in every test that shows a username.
@Suppress("CompositionLocalAllowlist")
val LocalCakeDays = compositionLocalOf { CakeDays() }

/** Provides [LocalCakeDays] to [content], from what [accounts] knows. */
@Composable
fun ProvideCakeDays(
    accounts: AccountCreatedRepository = koinInject(),
    nowMillis: () -> Long = System::currentTimeMillis,
    content: @Composable () -> Unit,
) {
    val createdUtc by accounts.createdUtc.collectAsState()
    // The clock is read again whenever an account is added, which happens often enough to catch a new day.
    val cakeDays = remember(createdUtc) { CakeDays(createdUtc, nowMillis()) { accounts.request(listOf(it)) } }
    CompositionLocalProvider(LocalCakeDays provides cakeDays, content = content)
}

/**
 * A cake after an author's name on their account's cake day. Asks for the account's creation date when it's first
 * shown, so only the authors on screen are looked up.
 */
@Composable
fun AuthorCakeDay(
    authorFullname: String?,
    modifier: Modifier = Modifier,
) {
    authorFullname ?: return
    val cakeDays = LocalCakeDays.current
    SideEffect(authorFullname) { cakeDays.request(authorFullname) }
    if (cakeDays.isCakeDay(authorFullname)) CakeDayIcon(modifier.padding(start = 4.dp))
}

@Composable
fun CakeDayIcon(modifier: Modifier = Modifier) {
    Icon(Icons.Filled.Cake, contentDescription = "Cake day", tint = userColors().cakeDayColor, modifier = modifier.size(14.dp))
}
