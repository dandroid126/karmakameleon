package com.karmakameleon.shared.data.api

import com.karmakameleon.shared.data.api.dto.ListingData
import com.karmakameleon.shared.data.api.dto.ThingData
import com.karmakameleon.shared.data.repository.SettingsRepository
import com.karmakameleon.shared.domain.model.CommentSort
import com.karmakameleon.shared.domain.model.FlairRichtext
import com.karmakameleon.shared.domain.model.ImageSource
import com.karmakameleon.shared.domain.model.Post
import com.karmakameleon.shared.domain.model.RedditVideo
import com.russhwolf.settings.MapSettings
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Parses posts from saved Reddit responses (see `RedditParserFixtures.kt`). */
class RedditParserPostTest {
    private val parser = RedditParser(settingsRepository = null)

    private fun post(
        id: String,
        fixture: String = "post_listing.json",
    ): Post = parser.post(thing(fixture, id))

    // ==================== Posts ====================

    @Test
    fun postListing_keepsEveryPostInOrder() {
        val posts = parser.postListing(listing("post_listing.json"))

        assertEquals(listOf("contestpost", "imagepost", "videopost", "gallerypost"), posts.items.map { it.id })
        assertNull(posts.after)
        assertNull(posts.before)
        assertEquals(2, posts.dist)
    }

    @Test
    fun postListing_skipsThingsThatAreNotPosts() {
        val data = listing("post_listing.json")
        val withComment = data.copy(children = data.children + ThingData("t1", thing("user_comments.json", "comment1")))

        assertEquals(4, parser.postListing(withComment).items.size)
    }

    @Test
    fun post_selfPost() {
        val post = post("contestpost")

        assertEquals("t3_contestpost", post.name)
        assertEquals("t2_user1", post.authorFullname)
        assertEquals("Enter the Example Photo Contest!", post.title)
        assertEquals("pics", post.subreddit)
        assertEquals("t5_2qh0u", post.subredditId)
        assertEquals("/r/pics/comments/contestpost/enter_the_example_photo_contest/", post.permalink)
        assertTrue(post.selfText!!.startsWith("**It's an Example Photo Contest!**\n\nPost your best photo of a circle,"))
        assertTrue(post.selfTextHtml!!.startsWith("<!-- SC_OFF --><div class=\"md\"><p><strong>"))
        // Reddit sends "self" for a self post's thumbnail, which isn't an image.
        assertNull(post.thumbnail)
        assertNull(post.preview)
        assertEquals(22, post.score)
        assertEquals(0.88f, post.upvoteRatio)
        assertEquals(11, post.numComments)
        assertEquals(1792018080L, post.createdUtc)
        assertTrue(post.isStickied)
        assertEquals("moderator", post.distinguished)
        assertEquals("Contest", post.linkFlairText)
        assertTrue(post.linkFlairRichtext.isEmpty())
        assertEquals("🍿", post.authorFlairText)
        assertEquals(CommentSort.NEW, post.suggestedSort)
        assertEquals("self.pics", post.domain)
        assertFalse(post.isCrosspost)
    }

    @Test
    fun post_imagePost() {
        val post = post("imagepost")

        assertEquals("https://i.redd.it/exampleimage1.jpeg", post.url)
        assertEquals("image", post.postHint)
        assertEquals(
            "https://preview.redd.it/exampleimage1.jpeg?width=140&height=93&auto=webp&s=0000000000000000000000000000000000000001",
            post.thumbnail,
        )
        assertEquals(140, post.thumbnailWidth)
        assertEquals(93, post.thumbnailHeight)
        assertEquals("dark", post.linkFlairTextColor)
        assertFalse(post.isStickied)
        assertNull(post.suggestedSort)

        val preview = assertNotNull(post.preview)
        assertTrue(preview.enabled)
        val image = preview.images.single()
        assertEquals(
            ImageSource("https://preview.redd.it/exampleimage1.jpeg?auto=webp&s=0000000000000000000000000000000000000002", 2400, 1600),
            image.source,
        )
        assertEquals(6, image.resolutions.size)
        assertEquals(
            ImageSource(
                "https://preview.redd.it/exampleimage1.jpeg?width=108&crop=smart&auto=webp&s=0000000000000000000000000000000000000003",
                108,
                72,
            ),
            image.resolutions.first(),
        )
        assertNull(image.mp4Url)
    }

    @Test
    fun post_videoPost() {
        val post = post("videopost")

        assertEquals("https://v.redd.it/examplevideo1", post.url)
        assertEquals("hosted:video", post.postHint)
        assertEquals(
            RedditVideo(
                fallbackUrl = "https://v.redd.it/examplevideo1/CMAF_720.mp4?source=fallback",
                height = 1280,
                width = 720,
                duration = 26,
                isGif = false,
            ),
            post.media?.redditVideo,
        )
        assertEquals(
            720,
            post.preview
                ?.images
                ?.single()
                ?.source
                ?.width,
        )
    }

    @Test
    fun post_galleryPost() {
        val post = post("gallerypost")

        assertEquals("https://www.reddit.com/gallery/gallerypost", post.url)
        val items = assertNotNull(post.galleryData).items
        assertEquals(listOf("galleryimage1", "galleryimage2", "galleryimage3", "galleryimage4"), items.map { it.mediaId })
        assertEquals(1903L, items.first().id)
        assertEquals(
            "https://preview.redd.it/galleryimage1.jpg?width=3024&format=pjpg&auto=webp&s=0000000000000000000000000000000000000004",
            items.first().url,
        )
        assertTrue(items.none { it.isVideo })
        assertTrue(items.all { it.gifUrl == null })
    }

    @Test
    fun post_gifPreviewHasItsVideoAndMp4() {
        val image =
            thing("post_listing.json", "imagepost")["preview"]!!
                .jsonObject["images"]!!
                .jsonArray
                .single()
                .jsonObject
        val mp4 =
            buildJsonObject {
                put(
                    "source",
                    buildJsonObject {
                        put("url", "https://preview.redd.it/a.gif?format=mp4&amp;s=1")
                        put("width", 320)
                        put("height", 240)
                    },
                )
            }
        val preview =
            buildJsonObject {
                put("images", JsonArray(listOf(image.with("variants" to buildJsonObject { put("mp4", mp4) }))))
                put("enabled", true)
                put(
                    "reddit_video_preview",
                    buildJsonObject {
                        put("fallback_url", "https://v.redd.it/abc/DASH_480.mp4")
                        put("height", 480)
                        put("width", 640)
                        put("duration", 4)
                        put("is_gif", true)
                    },
                )
            }

        val result = assertNotNull(parser.post(thing("post_listing.json", "imagepost").with("preview" to preview)).preview)

        assertEquals("https://preview.redd.it/a.gif?format=mp4&s=1", result.images.single().mp4Url)
        assertEquals(
            RedditVideo(fallbackUrl = "https://v.redd.it/abc/DASH_480.mp4", height = 480, width = 640, duration = 4, isGif = true),
            result.redditVideoPreview,
        )
    }

    @Test
    fun post_crosspostTakesTheVideoFromItsParent() {
        val post = post("crossvideo", "crosspost_listing.json")

        assertTrue(post.isCrosspost)
        assertEquals("t3_originalvideo", post.crosspostParent)
        assertEquals("cats", post.crosspostParentSubreddit)
        assertEquals("/r/cats/comments/originalvideo/example_crosspost_video/", post.crosspostParentPermalink)
        assertEquals("https://v.redd.it/examplevideo2/CMAF_720.mp4?source=fallback", post.media?.redditVideo?.fallbackUrl)
        assertEquals(27, post.media?.redditVideo?.duration)
        // Reddit sends "default" when there's no thumbnail.
        assertNull(post.thumbnail)
    }

    @Test
    fun post_flairWithCustomEmojis() {
        val post = post("crossvideo", "crosspost_listing.json")

        assertEquals(":cat3: CATS :cat1:", post.linkFlairText)
        assertEquals(
            listOf(
                FlairRichtext(type = "emoji", text = ":cat3:", url = "https://emoji.redditmedia.com/ieeths6flo751_t5_2uqcm/cat3"),
                FlairRichtext(type = "text", text = " CATS ", url = null),
                FlairRichtext(type = "emoji", text = ":cat1:", url = "https://emoji.redditmedia.com/5e01dzzxun751_t5_2uqcm/cat1"),
            ),
            post.linkFlairRichtext,
        )
    }

    @Test
    fun post_authorFlair() {
        val richtext =
            """[{"a": ":tbr-2:", "e": "emoji", "u": "https://emoji.redditmedia.com/tbr-2"}, {"e": "text", "t": " Raptors"}]"""
        val data =
            thing("post_listing.json", "imagepost").with(
                "author_flair_text" to JsonPrimitive(":tbr-2: Raptors"),
                "author_flair_background_color" to JsonPrimitive("#edeff1"),
                "author_flair_richtext" to Json.parseToJsonElement(richtext),
            )

        val post = parser.post(data)

        assertEquals(":tbr-2: Raptors", post.authorFlairText)
        assertEquals("#edeff1", post.authorFlairBackgroundColor)
        assertEquals(
            listOf(
                FlairRichtext(type = "emoji", text = ":tbr-2:", url = "https://emoji.redditmedia.com/tbr-2"),
                FlairRichtext(type = "text", text = " Raptors", url = null),
            ),
            post.authorFlairRichtext,
        )
    }

    @Test
    fun post_crosspostTakesTheGalleryFromItsParent() {
        val post = post("crossgallery", "crosspost_listing.json")

        val items = assertNotNull(post.galleryData).items
        assertEquals(listOf("galleryimage5", "galleryimage6", "galleryimage7", "galleryimage8"), items.map { it.mediaId })
        assertEquals(
            "https://preview.redd.it/galleryimage5.jpg?width=4284&format=pjpg&auto=webp&s=0000000000000000000000000000000000000005",
            items.first().url,
        )
        assertEquals("pugs", post.crosspostParentSubreddit)
    }

    @Test
    fun post_crosspostWithoutItsOwnPreviewTakesTheParents() {
        val data = thing("crosspost_listing.json", "crossvideo").without("preview")

        val preview = assertNotNull(parser.post(data).preview)

        assertEquals(
            405,
            preview.images
                .single()
                .source.width,
        )
    }

    @Test
    fun post_keepsTheSelfTextAsTyped() {
        val selfText = "Tom &amp; Jerry &lt;3 &nbsp; & <b>"
        val data = thing("post_listing.json", "imagepost").with("selftext" to JsonPrimitive(selfText))

        assertEquals(selfText, parser.post(data).selfText)
    }

    @Test
    fun post_decodesHtmlEntitiesInTheTitle() {
        val data =
            thing(
                "post_listing.json",
                "imagepost",
            ).with("title" to JsonPrimitive("Tom &amp; Jerry &lt;3 &quot;cats&quot; &#39;n&nbsp;dogs&gt;"))

        assertEquals("Tom & Jerry <3 \"cats\" 'n\u00A0dogs>", parser.post(data).title)
    }

    @Test
    fun post_resolvesRedditMediaLinksToTheImage() {
        val data =
            thing("post_listing.json", "imagepost").with(
                "url" to JsonPrimitive("https://www.reddit.com/media?url=https%3A%2F%2Fi.redd.it%2Fabc.jpg%zz"),
            )

        // An escape that isn't hex is left as it is.
        assertEquals("https://i.redd.it/abc.jpg%zz", parser.post(data).url)
    }

    @Test
    fun post_ignoresASuggestedSortTheAppDoesNotKnow() {
        val data = thing("post_listing.json", "contestpost").with("suggested_sort" to JsonPrimitive("random"))

        assertNull(parser.post(data).suggestedSort)
    }

    @Test
    fun post_galleryWithAnAnimatedImageUsesItsMp4() {
        val metadata =
            buildJsonObject {
                put(
                    "galleryimage1",
                    buildJsonObject {
                        put("status", "valid")
                        put("e", "AnimatedImage")
                        put("m", "image/gif")
                        put(
                            "s",
                            buildJsonObject {
                                put("y", 200)
                                put("x", 300)
                                put("gif", "https://i.redd.it/galleryimage1.gif")
                                put("mp4", "https://preview.redd.it/galleryimage1.gif?format=mp4&amp;s=1")
                            },
                        )
                    },
                )
            }
        val data = thing("post_listing.json", "gallerypost").with("media_metadata" to metadata)

        val items = assertNotNull(parser.post(data).galleryData).items

        // The other three images have no metadata now, so they're dropped.
        val item = items.single()
        assertEquals("https://preview.redd.it/galleryimage1.gif?format=mp4&s=1", item.url)
        assertTrue(item.isVideo)
        assertEquals("https://i.redd.it/galleryimage1.gif", item.gifUrl)
    }

    @Test
    fun post_galleryWithoutMetadataKeepsItsItems() {
        val data = thing("post_listing.json", "gallerypost").without("media_metadata")

        val items = assertNotNull(parser.post(data).galleryData).items

        assertEquals(4, items.size)
        assertTrue(items.all { it.url == null })
    }

    @Test
    fun post_subredditNsfwComesFromTheCache() {
        val settings = SettingsRepository(MapSettings())
        settings.setSubredditNsfw("Pics", isNsfw = true)
        val parser = RedditParser(settings)

        val pics = parser.post(thing("post_listing.json", "imagepost"))
        val aww = parser.post(thing("post_listing.json", "videopost"))

        assertTrue(pics.subredditNsfwKnown)
        assertTrue(pics.subredditIsNsfw)
        assertFalse(aww.subredditNsfwKnown)
        assertFalse(aww.subredditIsNsfw)
    }

    @Test
    fun postSubreddits_listsEachSubredditOnce() {
        assertEquals(mapOf("pics" to null, "aww" to null), parser.postSubreddits(listing("post_listing.json")))
    }

    @Test
    fun postSubreddits_skipsPostsThatCannotBeRead() {
        val data = listing("post_listing.json")
        val broken = ThingData("t3", buildJsonObject { put("id", "broken") })

        assertEquals(mapOf("pics" to null, "aww" to null), parser.postSubreddits(data.copy(children = listOf(broken) + data.children)))
    }

    @Test
    fun subredditDetail_tellsWhetherTheSubredditIsNsfwAndHidesMedia() {
        val detail =
            buildJsonObject {
                put("over_18", true)
                put("show_media", false)
            }
        val data = JsonObject(thing("post_listing.json", "imagepost").jsonObject + ("sr_detail" to detail))

        assertTrue(parser.post(data).subredditHidesMedia)
        assertFalse(post("imagepost").subredditHidesMedia)
        assertEquals(mapOf("pics" to true), parser.postSubreddits(ListingData(children = listOf(ThingData("t3", data)))))
    }
}
