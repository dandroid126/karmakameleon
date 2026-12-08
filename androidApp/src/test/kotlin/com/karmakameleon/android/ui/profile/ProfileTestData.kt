package com.karmakameleon.android.ui.profile

import android.os.Looper
import com.karmakameleon.android.testing.FakeRedditRule
import com.karmakameleon.shared.data.repository.UserRepository
import com.karmakameleon.shared.testing.readFixture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.koin.core.context.GlobalContext
import org.robolectric.Shadows.shadowOf
import kotlin.time.Duration.Companion.days

// The logged in user: the author of the comment in user_comments.json.
const val OWN_USERNAME = "user37"

/**
 * user_about.json for [username], who joined two years ago, so screenshots show the same age whenever they run. The
 * user is a moderator with Reddit Premium. [fields] and [profileFields] replace fields of the user and of its profile.
 */
fun userAbout(
    username: String,
    fields: Map<String, JsonElement> = emptyMap(),
    profileFields: Map<String, JsonElement> = emptyMap(),
): JsonObject {
    val about = Json.parseToJsonElement(readFixture("user_about.json")).jsonObject
    // About two years ago, but never on the anniversary, which would show a cake day on some days and not others.
    val created = System.currentTimeMillis() / 1000 - (2 * 365 + 45).days.inWholeSeconds
    val user = about.getValue("data").jsonObject
    val profile = JsonObject(user.getValue("subreddit").jsonObject + profileFields)
    val data = user + mapOf("name" to JsonPrimitive(username), "created_utc" to JsonPrimitive(created), "subreddit" to profile) + fields
    return JsonObject(about + ("data" to JsonObject(data)))
}

/** When [fullProfile]'s user joined: Jan 5, 2012. */
const val FULL_PROFILE_CREATED = 1325741068L

/** A time to show [fullProfile] at, Jun 15, 2026, so its cake day and age don't change from day to day. */
const val FULL_PROFILE_NOW = 1781481600000L

/** A time on [fullProfile]'s cake day: Jan 5, 2026, at noon UTC. */
const val FULL_PROFILE_CAKE_DAY = 1767614400000L

/**
 * [userAbout] with everything the About tab shows: a banner, a Snoovatar, a display name, a bio, followers, an NSFW
 * profile, award karma and every status.
 */
fun fullProfile(username: String): JsonObject =
    userAbout(
        username,
        fields =
            mapOf(
                "created_utc" to JsonPrimitive(FULL_PROFILE_CREATED),
                "snoovatar_img" to JsonPrimitive("https://i.redd.it/snoovatar/avatars/full.png"),
                "awarder_karma" to JsonPrimitive(120),
                "awardee_karma" to JsonPrimitive(3400),
                "is_employee" to JsonPrimitive(true),
                "is_suspended" to JsonPrimitive(true),
            ),
        profileFields =
            mapOf(
                "title" to JsonPrimitive("The Kameleon"),
                "public_description" to JsonPrimitive("Changes colors **daily**. See r/kotlin."),
                "subscribers" to JsonPrimitive(1234),
                "over_18" to JsonPrimitive(true),
                "banner_img" to JsonPrimitive("https://styles.redditmedia.com/banner.png"),
                "is_default_banner" to JsonPrimitive(false),
            ),
    )

/**
 * Loads the logged in account, [OWN_USERNAME], as the app does when it starts, so a profile screen knows which profile
 * is its own. Requests run on the main thread, so this runs it until they're answered.
 */
fun loadOwnAccount(
    fakeReddit: FakeRedditRule,
    about: JsonObject = userAbout(OWN_USERNAME),
) {
    // /api/v1/me returns the user itself, not wrapped in a thing.
    fakeReddit.reddit.respond("/api/v1/me", about.getValue("data").toString())
    val userRepository = GlobalContext.get().get<UserRepository>()
    CoroutineScope(Dispatchers.Main).launch { userRepository.loadCurrentUser() }
    shadowOf(Looper.getMainLooper()).idle()
}
