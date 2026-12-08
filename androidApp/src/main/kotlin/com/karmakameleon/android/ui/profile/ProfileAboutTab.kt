package com.karmakameleon.android.ui.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.karmakameleon.android.ui.components.CakeDayIcon
import com.karmakameleon.android.ui.components.MarkdownText
import com.karmakameleon.android.ui.components.formatNumber
import com.karmakameleon.shared.domain.model.Trophy
import com.karmakameleon.shared.domain.model.User
import com.karmakameleon.shared.util.isCakeDay
import com.karmakameleon.shared.util.markdown.parseMarkdownBlocks
import java.text.DateFormat
import java.util.Calendar
import java.util.Date
import java.util.TimeZone
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

// Reddit's profile banners are 1280 by 384.
private const val BANNER_ASPECT_RATIO = 1280f / 384f

/**
 * Everything Reddit tells about the user: their banner, their profile (avatar, display name, bio, followers), their
 * account (cake day, age, status), their karma and their trophies, which are left out until they load.
 * [showAccountStatus] shows Premium and moderator status, which only your own profile shows.
 */
@Composable
internal fun ProfileAboutTab(
    user: User,
    trophies: List<Trophy>,
    showAccountStatus: Boolean,
    nowMillis: Long,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        user.bannerUrl?.let { bannerUrl ->
            item {
                AsyncImage(
                    model = bannerUrl,
                    contentDescription = "Banner",
                    modifier = Modifier.fillMaxWidth().aspectRatio(BANNER_ASPECT_RATIO).clip(MaterialTheme.shapes.medium),
                    contentScale = ContentScale.Crop,
                )
            }
        }
        item { AboutSection("Profile") { ProfileInfo(user) } }
        item { AboutSection("Account") { AccountInfo(user, showAccountStatus, nowMillis) } }
        item { AboutSection("Karma") { KarmaInfo(user) } }
        if (trophies.isNotEmpty()) {
            item { AboutSection("Trophies") { TrophyList(trophies) } }
        }
    }
}

// A heading and a card holding [content].
@Composable
private fun AboutSection(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(8.dp))
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), content = content)
        }
    }
}

// The avatar, the display name over u/name, followers and NSFW, then the bio.
@Composable
private fun ProfileInfo(user: User) {
    val profile = user.subreddit
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val snoovatarUrl = user.snoovatarUrl
            val iconUrl = user.iconUrl
            when {
                // The full-body avatar is taller than wide, so it isn't cropped to a circle.
                snoovatarUrl != null -> {
                    AsyncImage(
                        model = snoovatarUrl,
                        contentDescription = "Avatar",
                        modifier = Modifier.size(width = 80.dp, height = 120.dp),
                        contentScale = ContentScale.Fit,
                    )
                }

                iconUrl != null -> {
                    AsyncImage(
                        model = iconUrl,
                        contentDescription = "Avatar",
                        modifier = Modifier.size(80.dp).clip(CircleShape),
                        contentScale = ContentScale.Crop,
                    )
                }
            }
            if (snoovatarUrl != null || iconUrl != null) Spacer(modifier = Modifier.width(16.dp))
            Column {
                profile?.title?.takeIf { it.isNotBlank() }?.let { displayName ->
                    Text(displayName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                Text("u/${user.name}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (user.acceptsFollowers && profile != null) {
                    Text(countOf(profile.subscribers, "follower"), style = MaterialTheme.typography.bodyMedium)
                }
                if (profile?.isNsfw == true) {
                    Text("NSFW profile", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.error)
                }
            }
        }
        profile?.publicDescription?.takeIf { it.isNotBlank() }?.let { bio ->
            Spacer(modifier = Modifier.height(12.dp))
            MarkdownText(blocks = remember(bio) { parseMarkdownBlocks(bio) })
        }
    }
}

// The cake day and the account's age, then its status: Premium and moderator when shown, verified, employee, suspended.
@Composable
private fun AccountInfo(
    user: User,
    showAccountStatus: Boolean,
    nowMillis: Long,
) {
    Column {
        InfoRow("Cake day", formatCakeDay(user.createdUtc), showCake = isCakeDay(user.createdUtc, nowMillis))
        InfoRow("Account age", formatAccountAge(user.createdUtc, nowMillis))
        val badges =
            listOfNotNull(
                (Icons.Default.Star to "Reddit Premium").takeIf { showAccountStatus && user.isGold },
                (Icons.Default.Verified to "Moderator").takeIf { showAccountStatus && user.isMod },
                (Icons.Default.CheckCircle to "Verified").takeIf { user.isVerified },
                (Icons.Default.Badge to "Reddit employee").takeIf { user.isEmployee },
                (Icons.Default.Block to "Suspended").takeIf { user.isSuspended },
            )
        if (badges.isNotEmpty()) {
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                badges.forEach { (icon, label) -> AccountBadge(icon, label) }
            }
        }
    }
}

// Post and comment karma, karma from giving and getting awards when there is any, then the total.
@Composable
private fun KarmaInfo(user: User) {
    Column {
        InfoRow("Post Karma", formatNumber(user.linkKarma))
        InfoRow("Comment Karma", formatNumber(user.commentKarma))
        if (user.awarderKarma != 0) InfoRow("Awarder Karma", formatNumber(user.awarderKarma))
        if (user.awardeeKarma != 0) InfoRow("Awardee Karma", formatNumber(user.awardeeKarma))
        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
        InfoRow("Total Karma", formatNumber(user.totalKarma), bold = true)
    }
}

@Composable
private fun TrophyList(trophies: List<Trophy>) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        trophies.forEach { trophy ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                AsyncImage(model = trophy.iconUrl, contentDescription = null, modifier = Modifier.size(40.dp))
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(trophy.name, style = MaterialTheme.typography.bodyLarge)
                    trophy.description?.let { description ->
                        Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun AccountBadge(
    icon: ImageVector,
    label: String,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Spacer(modifier = Modifier.width(8.dp))
        Text(label, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun InfoRow(
    label: String,
    value: String,
    bold: Boolean = false,
    showCake: Boolean = false,
) {
    val weight = if (bold) FontWeight.Bold else FontWeight.Normal
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, fontWeight = weight)
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (showCake) CakeDayIcon(Modifier.padding(end = 6.dp))
            Text(value, fontWeight = weight)
        }
    }
}

// Dates are in UTC, like Reddit's cake days, and so they're the same wherever the app runs. java.time would be simpler,
// but it needs API 26 or desugaring.
private val utc = TimeZone.getTimeZone("UTC")

private fun utcCalendar(epochMillis: Long): Calendar = Calendar.getInstance(utc).apply { timeInMillis = epochMillis }

/** The day the account was made, like "Jan 5, 2012" in English. */
internal fun formatCakeDay(createdUtc: Long): String =
    DateFormat.getDateInstance(DateFormat.MEDIUM).apply { timeZone = utc }.format(Date(createdUtc.seconds.inWholeMilliseconds))

/** How old the account is at [nowMillis], in its largest whole unit: "14 years", "3 months" or "12 days". */
internal fun formatAccountAge(
    createdUtc: Long,
    nowMillis: Long,
): String {
    val createdMillis = createdUtc.seconds.inWholeMilliseconds
    val created = utcCalendar(createdMillis)
    val now = utcCalendar(nowMillis)
    // Whole months between the two days, counting a month only once its day of the month is reached.
    var months =
        (now.get(Calendar.YEAR) - created.get(Calendar.YEAR)) * MONTHS_PER_YEAR + now.get(Calendar.MONTH) - created.get(Calendar.MONTH)
    if (now.get(Calendar.DAY_OF_MONTH) < created.get(Calendar.DAY_OF_MONTH)) months--
    return when {
        months >= MONTHS_PER_YEAR -> {
            countOf(months / MONTHS_PER_YEAR, "year")
        }

        months > 0 -> {
            countOf(months, "month")
        }

        else -> {
            countOf(
                (nowMillis - createdMillis)
                    .milliseconds.inWholeDays
                    .toInt()
                    .coerceAtLeast(0),
                "day",
            )
        }
    }
}

private const val MONTHS_PER_YEAR = 12

// "1 follower", "2 followers", "1.2K followers".
private fun countOf(
    count: Int,
    noun: String,
): String = "${formatNumber(count)} $noun${if (count == 1) "" else "s"}"
