package com.karmakameleon.shared.domain.model

import kotlinx.serialization.Serializable

@Serializable
data class User(
    val id: String,
    val name: String,
    val created: Long,
    val createdUtc: Long,
    val linkKarma: Int,
    val commentKarma: Int,
    val totalKarma: Int,
    val iconUrl: String?,
    val bannerUrl: String?,
    val isGold: Boolean,
    val isMod: Boolean,
    val isVerified: Boolean,
    val hasVerifiedEmail: Boolean,
    val isSuspended: Boolean,
    val isEmployee: Boolean,
    val subreddit: UserSubreddit?,
    // The full-body avatar Reddit shows on profiles, for users who made one.
    val snoovatarUrl: String? = null,
    val awarderKarma: Int = 0,
    val awardeeKarma: Int = 0,
    val acceptsFollowers: Boolean = false,
)

@Serializable
data class UserSubreddit(
    val displayName: String,
    val title: String,
    val publicDescription: String?,
    val subscribers: Int,
    val iconUrl: String?,
    val bannerUrl: String?,
    val isNsfw: Boolean,
)

/** A trophy on a user's profile, like "Verified Email" or "Five-Year Club". */
data class Trophy(
    val name: String,
    val description: String?,
    val iconUrl: String?,
    // When the user got it, in seconds since the epoch, if Reddit says.
    val grantedAt: Long?,
)

/** A user the account has blocked on Reddit, and when, in seconds since the epoch (UTC), if Reddit said. */
data class BlockedUser(
    val name: String,
    val blockedAt: Long? = null,
)
