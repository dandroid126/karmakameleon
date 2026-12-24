package com.karmakameleon.shared.data.api

import com.karmakameleon.shared.data.repository.SettingsRepository
import com.karmakameleon.shared.testing.MockReddit
import com.karmakameleon.shared.testing.readFixture
import com.karmakameleon.shared.testing.subredditThing
import com.russhwolf.settings.MapSettings
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Checks how [RedditApi] finds out whether the subreddits in a page of posts are NSFW. */
@OptIn(ExperimentalCoroutinesApi::class)
class RedditApiNsfwLookupTest {
    private val reddit = MockReddit().apply { respond("/hot", readFixture("post_listing.json")) }
    private val settings = SettingsRepository(MapSettings())

    private fun TestScope.api(): RedditApi = reddit.api(settings, StandardTestDispatcher(testScheduler))

    // The saved listing, with whether this subreddit is NSFW added to its posts.
    private fun String.withDetail(
        subreddit: String,
        nsfw: Boolean,
    ) = replace(""""subreddit": "$subreddit",""", """"subreddit": "$subreddit", "sr_detail": {"over_18": $nsfw},""")

    @Test
    fun readsItFromTheListing() =
        runTest {
            reddit.respond("/hot", readFixture("post_listing.json").withDetail("pics", nsfw = false).withDetail("aww", nsfw = true))

            val posts = api().getPosts().items
            advanceUntilIdle()

            assertEquals(listOf("/hot"), reddit.requests.map { it.url.encodedPath })
            assertTrue(settings.isSubredditNsfwCached("pics"))
            assertFalse(settings.getSubredditNsfw("pics"))
            assertTrue(settings.getSubredditNsfw("aww"))
            // The posts of the same page know it already.
            assertTrue(posts.all { it.subredditNsfwKnown })
            assertEquals(listOf(false, false, true, true), posts.map { it.subredditIsNsfw })
        }

    @Test
    fun updatesWhatIsKnown() =
        runTest {
            settings.setSubredditNsfw("pics", isNsfw = false)
            reddit.respond("/hot", readFixture("post_listing.json").withDetail("pics", nsfw = true).withDetail("aww", nsfw = false))

            api().getPosts()

            assertTrue(settings.getSubredditNsfw("pics"))
        }

    @Test
    fun looksUpOnlySubredditsTheListingDoesNotTellAndItDoesNotKnow() =
        runTest {
            settings.setSubredditNsfw("pics", isNsfw = false)
            reddit.respond("/r/aww/about", subredditThing("aww", nsfw = true).toString())

            api().getPosts()
            advanceUntilIdle()

            assertEquals(listOf("/hot", "/r/aww/about"), reddit.requests.map { it.url.encodedPath })
            assertTrue(settings.getSubredditNsfw("aww"))
        }

    @Test
    fun whenALookupFails_takesTheSubredditAsNotNsfw() =
        runTest {
            reddit.respond("/r/pics/about", "<html>Not found</html>", HttpStatusCode.NotFound)
            reddit.respond("/r/aww/about", subredditThing("aww", nsfw = true).toString())

            api().getPosts()
            advanceUntilIdle()

            // So it isn't looked up again.
            assertTrue(settings.isSubredditNsfwCached("pics"))
            assertFalse(settings.getSubredditNsfw("pics"))
            assertTrue(settings.getSubredditNsfw("aww"))
        }
}
