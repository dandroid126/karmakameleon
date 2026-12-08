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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.karmakameleon.android.ui.theme.userColors
import com.karmakameleon.shared.data.repository.AccountCreatedRepository
import kotlinx.coroutines.delay
import org.koin.compose.koinInject
import com.karmakameleon.shared.util.isCakeDay as isAccountCakeDay

private const val MINUTE_MILLIS = 60 * 1000L
private const val DAY_MILLIS = 24 * 60 * MINUTE_MILLIS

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
    // Moves to the next day at midnight UTC, when the cake days change, even if no account is added. It checks every
    // minute instead of waiting until midnight, since a delay doesn't count the time the device sleeps, and only a new
    // day changes the state.
    val currentNowMillis by rememberUpdatedState(nowMillis)
    val now by produceState(nowMillis()) {
        while (true) {
            delay(minOf(DAY_MILLIS - value % DAY_MILLIS, MINUTE_MILLIS))
            val time = currentNowMillis()
            if (time / DAY_MILLIS != value / DAY_MILLIS) value = time
        }
    }
    val cakeDays = remember(createdUtc, now) { CakeDays(createdUtc, now) { accounts.request(listOf(it)) } }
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
