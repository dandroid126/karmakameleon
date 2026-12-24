package com.karmakameleon.shared.data.api

import com.karmakameleon.shared.data.api.dto.CommentDto
import com.karmakameleon.shared.data.api.dto.FlairRichtextDto
import com.karmakameleon.shared.data.api.dto.GalleryDataDto
import com.karmakameleon.shared.data.api.dto.ListingData
import com.karmakameleon.shared.data.api.dto.MediaDto
import com.karmakameleon.shared.data.api.dto.MediaMetadataDto
import com.karmakameleon.shared.data.api.dto.MessageDto
import com.karmakameleon.shared.data.api.dto.MoreCommentsDto
import com.karmakameleon.shared.data.api.dto.PostDto
import com.karmakameleon.shared.data.api.dto.PreviewDto
import com.karmakameleon.shared.data.api.dto.SubredditDto
import com.karmakameleon.shared.data.api.dto.ThingData
import com.karmakameleon.shared.data.api.dto.TrophyListDto
import com.karmakameleon.shared.data.api.dto.UserDto
import com.karmakameleon.shared.data.api.dto.UserSubredditDto
import com.karmakameleon.shared.data.repository.SettingsRepository
import com.karmakameleon.shared.domain.model.BlockedUser
import com.karmakameleon.shared.domain.model.Comment
import com.karmakameleon.shared.domain.model.CommentSort
import com.karmakameleon.shared.domain.model.FlairRichtext
import com.karmakameleon.shared.domain.model.GalleryData
import com.karmakameleon.shared.domain.model.GalleryItem
import com.karmakameleon.shared.domain.model.ImageSource
import com.karmakameleon.shared.domain.model.Listing
import com.karmakameleon.shared.domain.model.Media
import com.karmakameleon.shared.domain.model.Message
import com.karmakameleon.shared.domain.model.MessageType
import com.karmakameleon.shared.domain.model.MoreComments
import com.karmakameleon.shared.domain.model.Post
import com.karmakameleon.shared.domain.model.Preview
import com.karmakameleon.shared.domain.model.PreviewImage
import com.karmakameleon.shared.domain.model.RedditVideo
import com.karmakameleon.shared.domain.model.Subreddit
import com.karmakameleon.shared.domain.model.Trophy
import com.karmakameleon.shared.domain.model.User
import com.karmakameleon.shared.domain.model.UserSubreddit
import com.karmakameleon.shared.domain.model.withProcessedMedia
import com.karmakameleon.shared.util.markdown.decodeHtmlEntities
import com.karmakameleon.shared.util.markdown.parseMarkdownBlocks
import io.github.aakira.napier.Napier
import io.ktor.client.request.url
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.double
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

// "%" and two hex digits.
private const val PERCENT_ESCAPE_LENGTH = 3

/**
 * Turns Reddit's JSON into the app's models. A comment's text is parsed with it, which takes a while for a long thread,
 * so read comments off the main thread.
 */
internal class RedditParser(
    private val settingsRepository: SettingsRepository?,
) {
    companion object {
        /** Reads Reddit's JSON: it has many fields the app doesn't use, and sends null for some that have a default. */
        val json =
            Json {
                ignoreUnknownKeys = true
                isLenient = true
                coerceInputValues = true
            }
    }

    // ==================== Listings ====================

    fun postListing(data: ListingData): Listing<Post> = data.toListing("t3") { post(it) }

    fun subredditListing(data: ListingData): Listing<Subreddit> =
        data.toListing("t5") { mapSubreddit(json.decodeFromJsonElement<SubredditDto>(it)) }

    fun commentListing(data: ListingData): Listing<Comment> = data.toListing("t1") { comment(it) }

    fun messageListing(data: ListingData): Listing<Message> =
        data.toListing("t4", "t1") { mapMessage(json.decodeFromJsonElement<MessageDto>(it)) }

    private fun <T> ListingData.toListing(
        vararg kinds: String,
        parse: (JsonElement) -> T,
    ): Listing<T> =
        Listing(
            items = children.filter { it.kind in kinds }.map { parse(it.data) },
            after = after,
            before = before,
            dist = dist,
        )

    /** The subreddits of the posts in a listing, and whether each is NSFW, or null when the listing doesn't say. */
    fun postSubreddits(data: ListingData): Map<String, Boolean?> =
        data.children
            .filter { it.kind == "t3" }
            .mapNotNull { runCatching { json.decodeFromJsonElement<PostDto>(it.data) }.getOrNull() }
            .associate { it.subreddit to it.subredditDetail?.over18 }

    // ==================== Things ====================

    fun post(data: JsonElement): Post = mapPost(json.decodeFromJsonElement<PostDto>(data))

    fun comment(
        data: JsonElement,
        depth: Int = 0,
    ): Comment = mapComment(json.decodeFromJsonElement<CommentDto>(data), depth)

    /** Top-level comments and "more" entries, as returned with a post. */
    fun commentsOrMore(children: List<ThingData>): List<CommentOrMore> =
        children.mapNotNull { thing ->
            when (thing.kind) {
                "t1" -> CommentOrMore.CommentItem(comment(thing.data))
                "more" -> CommentOrMore.More(parseMoreComments(json.decodeFromJsonElement<MoreCommentsDto>(thing.data)))
                else -> null
            }
        }

    fun subreddit(dto: SubredditDto): Subreddit = mapSubreddit(dto)

    fun user(dto: UserDto): User = mapUser(dto)

    // ==================== Responses to actions ====================

    /** The first error Reddit reported in a response body, if any. */
    fun parseApiErrors(body: String): RedditApiException? =
        try {
            val jsonResponse = json.parseToJsonElement(body).jsonObject
            val errors =
                jsonResponse["json"]?.jsonObject?.get("errors")?.jsonArray
                    ?: jsonResponse["errors"]?.jsonArray
            if (!errors.isNullOrEmpty()) {
                val firstError = errors.firstOrNull()?.jsonArray
                val errorCode = firstError?.getOrNull(0)?.jsonPrimitive?.content ?: "UNKNOWN"
                val errorMessage = firstError?.getOrNull(1)?.jsonPrimitive?.content ?: "Unknown error"
                RedditApiException(errorCode, errorMessage)
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }

    /**
     * Why Reddit refused a request, from a response with an error status: its `explanation`, or else its `reason` or
     * `message`, like `{"message": "Bad Request", "error": 400}`. Null when the body says nothing usable.
     */
    fun refusalReason(body: String): String? =
        try {
            val response = json.parseToJsonElement(body).jsonObject
            listOf("explanation", "reason", "message").firstNotNullOfOrNull { field ->
                (response[field] as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotBlank() }
            }
        } catch (_: SerializationException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }

    /**
     * The users in `/prefs/blocked`: a `UserList` whose children have a `name` and the `date` they were blocked. Reddit
     * has sent it on its own and inside an array, so both are read.
     */
    fun blockedUsers(response: JsonElement): List<BlockedUser> {
        val lists =
            when (response) {
                is JsonArray -> response.mapNotNull { it as? JsonObject }
                is JsonObject -> listOf(response)
                else -> emptyList()
            }
        return lists
            .flatMap { (it["data"] as? JsonObject)?.get("children") as? JsonArray ?: JsonArray(emptyList()) }
            .mapNotNull { child ->
                val user = child as? JsonObject ?: return@mapNotNull null
                val name = (user["name"] as? JsonPrimitive)?.content ?: return@mapNotNull null
                BlockedUser(name, (user["date"] as? JsonPrimitive)?.doubleOrNull?.toLong())
            }
    }

    /**
     * The comment in a response to submitting one, or null if it can't be read. A comment sent as richtext comes back as
     * the bare comment object, not wrapped in `json.data.things` like one sent as text.
     */
    fun submittedComment(body: String): Comment? =
        try {
            val response = json.parseToJsonElement(body).jsonObject
            val wrapped = response["json"]
            if (wrapped == null) {
                response.takeIf { it["name"]?.jsonPrimitive?.content?.startsWith("t1_") == true }?.let { comment(it) }
            } else {
                val thing =
                    wrapped.jsonObject["data"]
                        ?.jsonObject
                        ?.get("things")
                        ?.jsonArray
                        ?.firstOrNull()
                        ?.jsonObject
                thing?.get("data")?.let { comment(it) }
            }
        } catch (e: IllegalArgumentException) {
            Napier.e("Failed to parse comment response", e)
            null
        }

    /** Where and how to upload a comment's image, from the response to asking for an upload lease, or null if it can't be read. */
    fun uploadLease(body: String): UploadLease? =
        try {
            val response = json.parseToJsonElement(body).jsonObject
            val args = response["args"]?.jsonObject
            val action = args?.get("action")?.jsonPrimitive?.content
            val assetId =
                response["asset"]
                    ?.jsonObject
                    ?.get("asset_id")
                    ?.jsonPrimitive
                    ?.content
            val fields =
                args?.get("fields")?.jsonArray?.map {
                    val field = it.jsonObject
                    field.getValue("name").jsonPrimitive.content to field.getValue("value").jsonPrimitive.content
                }
            if (action == null || assetId == null || fields == null) {
                null
            } else {
                // The action has no scheme, like "//reddit-uploaded-media.s3-accelerate.amazonaws.com".
                UploadLease(
                    uploadUrl = if (action.startsWith("//")) "https:$action" else action,
                    fields = fields,
                    assetId = assetId,
                )
            }
        } catch (e: IllegalArgumentException) {
            Napier.e("Failed to parse upload lease", e)
            null
        } catch (e: NoSuchElementException) {
            Napier.e("Upload lease field without a name or value", e)
            null
        }

    /** The richtext document in a response to converting markdown, or null if it can't be read. */
    fun richtextDocument(body: String): JsonObject? =
        try {
            json
                .parseToJsonElement(body)
                .jsonObject["output"]
                ?.jsonObject
                ?.takeIf { it["document"] != null }
        } catch (e: IllegalArgumentException) {
            Napier.e("Failed to parse converted richtext", e)
            null
        }

    /** The fullname of the post in a response to submitting one, or null if it can't be read. */
    fun submittedPostName(body: String): String? =
        try {
            val data =
                json
                    .parseToJsonElement(body)
                    .jsonObject["json"]
                    ?.jsonObject
                    ?.get("data")
                    ?.jsonObject
            data?.get("name")?.jsonPrimitive?.content
        } catch (e: IllegalArgumentException) {
            Napier.e("Failed to parse submit response", e)
            null
        }

    // ==================== Mappers ====================

    private fun parseMoreComments(dto: MoreCommentsDto): MoreComments =
        MoreComments(
            id = dto.id,
            name = dto.name,
            parentId = dto.parentId,
            count = dto.count,
            depth = dto.depth,
            children = dto.children,
        )

    private fun mapPost(dto: PostDto): Post {
        val subredditNsfwKnown = settingsRepository?.isSubredditNsfwCached(dto.subreddit) == true
        val subredditIsNsfw = if (subredditNsfwKnown) settingsRepository.getSubredditNsfw(dto.subreddit) else false
        return Post(
            id = dto.id,
            name = dto.name,
            title = decodeHtmlEntities(dto.title),
            author = dto.author,
            authorFullname = dto.authorFullname,
            subreddit = dto.subreddit,
            subredditId = dto.subredditId,
            selfText = dto.selftext,
            selfTextHtml = dto.selftextHtml,
            url = resolveRedditMediaUrl(decodeHtmlEntities(dto.url)),
            permalink = dto.permalink,
            thumbnail = dto.thumbnail?.takeIf { it.startsWith("http") },
            thumbnailWidth = dto.thumbnailWidth,
            thumbnailHeight = dto.thumbnailHeight,
            preview = (dto.preview ?: dto.crosspostParentList?.firstOrNull()?.preview)?.let { mapPreview(it) },
            score = dto.score,
            upvoteRatio = dto.upvoteRatio,
            numComments = dto.numComments,
            created = dto.created.toLong(),
            createdUtc = dto.createdUtc.toLong(),
            isNsfw = dto.over18,
            subredditIsNsfw = subredditIsNsfw,
            subredditNsfwKnown = subredditNsfwKnown,
            isSpoiler = dto.spoiler,
            isStickied = dto.stickied,
            isLocked = dto.locked,
            isArchived = dto.archived,
            isSaved = dto.saved,
            isHidden = dto.hidden,
            likes = dto.likes,
            domain = dto.domain,
            postHint = dto.postHint,
            linkFlairText = dto.linkFlairText,
            linkFlairBackgroundColor = dto.linkFlairBackgroundColor,
            linkFlairTextColor = dto.linkFlairTextColor,
            linkFlairRichtext = mapFlairRichtext(dto.linkFlairRichtext),
            authorFlairText = dto.authorFlairText,
            authorFlairBackgroundColor = dto.authorFlairBackgroundColor,
            authorFlairRichtext = mapFlairRichtext(dto.authorFlairRichtext),
            distinguished = dto.distinguished,
            media = (dto.media ?: dto.crosspostParentList?.firstOrNull()?.media)?.let { mapMedia(it) },
            galleryData =
                (dto.galleryData ?: dto.crosspostParentList?.firstOrNull()?.galleryData)?.let {
                    mapGallery(it, dto.mediaMetadata ?: dto.crosspostParentList?.firstOrNull()?.mediaMetadata)
                },
            crosspostParent = dto.crosspostParent,
            isCrosspost = dto.crosspostParent != null,
            crosspostParentSubreddit = dto.crosspostParentList?.firstOrNull()?.subreddit,
            crosspostParentPermalink = dto.crosspostParentList?.firstOrNull()?.permalink,
            suggestedSort =
                dto.suggestedSort?.let { sortValue ->
                    CommentSort.entries.firstOrNull { it.value == sortValue }
                },
            subredditHidesMedia = dto.subredditDetail?.showMedia == false,
        )
    }

    private fun mapFlairRichtext(richtext: List<FlairRichtextDto>?): List<FlairRichtext> =
        richtext?.map { FlairRichtext(type = it.e, text = it.t ?: it.a, url = it.u) }.orEmpty()

    private fun mapPreview(dto: PreviewDto): Preview =
        Preview(
            images =
                dto.images.map { img ->
                    PreviewImage(
                        source =
                            ImageSource(
                                url = decodeHtmlEntities(img.source.url),
                                width = img.source.width,
                                height = img.source.height,
                            ),
                        resolutions =
                            img.resolutions.map { res ->
                                ImageSource(
                                    url = decodeHtmlEntities(res.url),
                                    width = res.width,
                                    height = res.height,
                                )
                            },
                        mp4Url =
                            img.variants
                                ?.mp4
                                ?.source
                                ?.url
                                ?.let { decodeHtmlEntities(it) },
                    )
                },
            enabled = dto.enabled,
            redditVideoPreview =
                dto.redditVideoPreview?.let {
                    RedditVideo(
                        fallbackUrl = it.fallbackUrl,
                        height = it.height,
                        width = it.width,
                        duration = it.duration,
                        isGif = it.isGif,
                    )
                },
        )

    private fun mapMedia(dto: MediaDto): Media =
        Media(
            redditVideo =
                dto.redditVideo?.let {
                    RedditVideo(
                        fallbackUrl = it.fallbackUrl,
                        height = it.height,
                        width = it.width,
                        duration = it.duration,
                        isGif = it.isGif,
                    )
                },
        )

    private fun mapGallery(
        dto: GalleryDataDto,
        metadata: Map<String, MediaMetadataDto>?,
    ): GalleryData =
        GalleryData(
            items =
                dto.items.mapNotNull { item ->
                    val meta = metadata?.get(item.mediaId)
                    val isAnimated = meta?.e == "AnimatedImage"
                    val mp4Url = meta?.s?.mp4?.let { decodeHtmlEntities(it) }
                    val gifUrl = meta?.s?.gif?.let { decodeHtmlEntities(it) }
                    val imageUrl = meta?.s?.u?.let { decodeHtmlEntities(it) }
                    val url = if (isAnimated) mp4Url ?: imageUrl else imageUrl
                    if (url != null || metadata == null) {
                        GalleryItem(
                            mediaId = item.mediaId,
                            id = item.id,
                            caption = item.caption,
                            url = url,
                            isVideo = isAnimated && mp4Url != null,
                            gifUrl = gifUrl,
                        )
                    } else {
                        null
                    }
                },
        )

    // The comment's images that Reddit has finished processing, by media ID: the GIF itself for a GIF.
    private fun readyMedia(mediaMetadata: Map<String, MediaMetadataDto>?): Map<String, String> =
        mediaMetadata
            .orEmpty()
            .mapNotNull { (id, media) ->
                media.s
                    ?.let { it.gif ?: it.u }
                    ?.takeIf { media.status == "valid" }
                    ?.let { id to it }
            }.toMap()

    private fun mapComment(
        dto: CommentDto,
        depth: Int,
    ): Comment {
        val replies = parseReplies(dto.replies, depth + 1)
        val commentReplies = replies.filterIsInstance<CommentOrMore.CommentItem>().map { it.comment }
        val moreReplies = replies.filterIsInstance<CommentOrMore.More>().firstOrNull()?.more
        val readyMedia = readyMedia(dto.mediaMetadata)
        val body = dto.body.withProcessedMedia(readyMedia)

        return Comment(
            id = dto.id,
            name = dto.name,
            parentId = dto.parentId,
            linkId = dto.linkId,
            author = dto.author,
            authorFullname = dto.authorFullname,
            body = body,
            bodyBlocks = parseMarkdownBlocks(body),
            sourceBody = dto.body,
            readyMedia = readyMedia,
            bodyHtml = dto.bodyHtml,
            score = dto.score,
            created = dto.created.toLong(),
            createdUtc = dto.createdUtc.toLong(),
            isSubmitter = dto.isSubmitter,
            distinguished = dto.distinguished,
            isStickied = dto.stickied,
            isLocked = dto.locked,
            isArchived = dto.archived,
            isSaved = dto.saved,
            isCollapsed = dto.collapsed,
            likes = dto.likes,
            depth = dto.depth,
            replies = commentReplies,
            moreReplies = moreReplies,
            authorFlairText = dto.authorFlairText,
            authorFlairBackgroundColor = dto.authorFlairBackgroundColor,
            authorFlairRichtext = mapFlairRichtext(dto.authorFlairRichtext),
            scoreHidden = dto.scoreHidden,
            edited = parseEdited(dto.edited),
            subreddit = dto.subreddit,
            permalink = dto.permalink.orEmpty(),
        )
    }

    private fun parseReplies(
        replies: JsonElement?,
        depth: Int,
    ): List<CommentOrMore> {
        if (replies == null) return emptyList()

        return try {
            when {
                replies is JsonPrimitive && replies.isString && replies.content.isEmpty() -> {
                    emptyList()
                }

                replies is JsonObject -> {
                    val data = replies["data"]?.jsonObject
                    val children = data?.get("children")?.jsonArray ?: return emptyList()
                    children.mapNotNull { child ->
                        val childObj = child.jsonObject
                        val kind = childObj["kind"]?.jsonPrimitive?.content
                        val childData = childObj["data"]
                        when (kind) {
                            "t1" -> {
                                childData?.let { CommentOrMore.CommentItem(comment(it, depth)) }
                            }

                            "more" -> {
                                childData?.let {
                                    val more = json.decodeFromJsonElement<MoreCommentsDto>(it)
                                    CommentOrMore.More(parseMoreComments(more))
                                }
                            }

                            else -> {
                                null
                            }
                        }
                    }
                }

                else -> {
                    emptyList()
                }
            }
        } catch (e: IllegalArgumentException) {
            Napier.e("Failed to parse replies", e)
            emptyList()
        }
    }

    private fun parseEdited(edited: JsonElement?): Long? {
        if (edited == null) return null
        return when {
            edited is JsonPrimitive && edited.booleanOrNull == false -> null
            edited is JsonPrimitive && edited.doubleOrNull != null -> edited.double.toLong()
            else -> null
        }
    }

    private fun mapSubreddit(dto: SubredditDto): Subreddit =
        Subreddit(
            id = dto.id,
            name = dto.name,
            displayName = dto.displayName,
            displayNamePrefixed = dto.displayNamePrefixed,
            title = decodeHtmlEntities(dto.title),
            description = dto.description?.let { decodeHtmlEntities(it) },
            descriptionHtml = dto.descriptionHtml,
            publicDescription = dto.publicDescription?.let { decodeHtmlEntities(it) },
            subscribers = dto.subscribers,
            activeUserCount = dto.activeUserCount,
            created = dto.created.toLong(),
            createdUtc = dto.createdUtc.toLong(),
            isNsfw = dto.over18,
            isSubscribed = dto.userIsSubscriber,
            isFavorite = dto.userHasFavorited,
            iconUrl =
                imageUrl(dto.communityIcon) ?: imageUrl(dto.iconImg),
            bannerUrl = imageUrl(dto.bannerImg),
            communityIcon = dto.communityIcon?.let { decodeHtmlEntities(it) },
            primaryColor = dto.primaryColor,
            keyColor = dto.keyColor,
            url = dto.url,
            subredditType = dto.subredditType,
            allowImages = dto.allowImages,
            allowVideos = dto.allowVideos,
            allowPolls = dto.allowPolls,
            spoilersEnabled = dto.spoilersEnabled,
            userIsModerator = dto.userIsModerator,
            userIsBanned = dto.userIsBanned,
            userIsContributor = dto.userIsContributor,
            userIsMuted = dto.userIsMuted,
            allowedMediaInComments = dto.allowedMediaInComments.toSet(),
            freeFormReports = dto.freeFormReports,
        )

    private fun mapUser(dto: UserDto): User =
        User(
            id = dto.id,
            name = dto.name,
            created = dto.created.toLong(),
            createdUtc = dto.createdUtc.toLong(),
            linkKarma = dto.linkKarma,
            commentKarma = dto.commentKarma,
            totalKarma = dto.totalKarma,
            iconUrl = imageUrl(dto.iconImg) ?: imageUrl(dto.snoovatarImg),
            bannerUrl = dto.subreddit?.takeUnless { it.isDefaultBanner }?.let { imageUrl(it.bannerImg) },
            isGold = dto.isGold,
            isMod = dto.isMod,
            isVerified = dto.verified,
            hasVerifiedEmail = dto.hasVerifiedEmail,
            isSuspended = dto.isSuspended,
            isEmployee = dto.isEmployee,
            subreddit = dto.subreddit?.let { mapUserSubreddit(it) },
            snoovatarUrl = imageUrl(dto.snoovatarImg),
            awarderKarma = dto.awarderKarma,
            awardeeKarma = dto.awardeeKarma,
            acceptsFollowers = dto.acceptFollowers,
        )

    fun trophies(dto: TrophyListDto): List<Trophy> =
        dto.trophies.map { it.data }.map { trophy ->
            Trophy(
                name = decodeHtmlEntities(trophy.name),
                description = trophy.description?.takeIf { it.isNotBlank() }?.let(::decodeHtmlEntities),
                iconUrl = imageUrl(trophy.icon70) ?: imageUrl(trophy.icon40),
                grantedAt = trophy.grantedAt?.toLong(),
            )
        }

    private fun mapUserSubreddit(dto: UserSubredditDto): UserSubreddit =
        UserSubreddit(
            displayName = dto.displayName,
            title = dto.title.orEmpty(),
            publicDescription = dto.publicDescription,
            subscribers = dto.subscribers,
            iconUrl = imageUrl(dto.iconImg),
            bannerUrl = imageUrl(dto.bannerImg),
            isNsfw = dto.over18,
        )

    private fun mapMessage(dto: MessageDto): Message =
        Message(
            id = dto.id,
            name = dto.name,
            author = dto.author,
            authorFullname = dto.authorFullname,
            dest = dto.dest,
            subject = decodeHtmlEntities(dto.subject),
            body = decodeHtmlEntities(dto.body),
            bodyHtml = dto.bodyHtml,
            created = dto.created.toLong(),
            createdUtc = dto.createdUtc.toLong(),
            isNew = dto.new,
            wasComment = dto.wasComment,
            context = dto.context,
            subreddit = dto.subreddit,
            parentId = dto.parentId,
            firstMessageName = dto.firstMessageName,
            replies = emptyList(), // Nested replies aren't parsed.
            linkTitle = dto.linkTitle?.let { decodeHtmlEntities(it) },
            likes = dto.likes,
            type =
                when (dto.type) {
                    "comment_reply" -> {
                        MessageType.COMMENT_REPLY
                    }

                    "post_reply" -> {
                        MessageType.POST_REPLY
                    }

                    "username_mention" -> {
                        MessageType.USERNAME_MENTION
                    }

                    else -> {
                        when {
                            dto.wasComment && dto.context?.contains("/comments/") == true -> MessageType.COMMENT_REPLY
                            dto.wasComment -> MessageType.POST_REPLY
                            dto.subreddit != null -> MessageType.MOD_MESSAGE
                            else -> MessageType.PRIVATE_MESSAGE
                        }
                    }
                },
        )

    private fun resolveRedditMediaUrl(url: String): String {
        if (url.startsWith("https://www.reddit.com/media?url=") || url.startsWith("https://reddit.com/media?url=")) {
            val encoded = url.substringAfter("url=")
            return try {
                decodePercent(encoded)
            } catch (_: Exception) {
                url
            }
        }
        return url
    }

    private fun decodePercent(encoded: String): String {
        val sb = StringBuilder()
        var i = 0
        while (i < encoded.length) {
            if (encoded[i] == '%' && i + 2 < encoded.length) {
                val hex = encoded.substring(i + 1, i + PERCENT_ESCAPE_LENGTH)
                val code = hex.toIntOrNull(16)
                if (code != null) {
                    sb.append(code.toChar())
                    i += PERCENT_ESCAPE_LENGTH
                    continue
                }
            }
            sb.append(encoded[i])
            i++
        }
        return sb.toString()
    }

    // Reddit sends an empty string, not null, for an image that isn't set.
    private fun imageUrl(url: String?): String? = url?.takeIf { it.isNotEmpty() }?.let { decodeHtmlEntities(it) }
}
