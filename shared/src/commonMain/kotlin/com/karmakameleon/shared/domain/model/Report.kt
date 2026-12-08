package com.karmakameleon.shared.domain.model

/** What can be reported in a subreddit: its own rules, which go to its moderators, and Reddit's, which go to Reddit. */
data class ReportRules(
    val subredditRules: List<SubredditRule>,
    val siteReasons: List<SiteReason>,
)

/** A subreddit's rule. [kind] says what it's for: `link` (posts), `comment` or `all`. */
data class SubredditRule(
    val shortName: String,
    val description: String?,
    val kind: String,
) {
    /** Whether a post or comment, by its fullname (`t3_…` or `t1_…`), can be reported for breaking this rule. */
    fun appliesTo(thingName: String): Boolean =
        when (kind) {
            "link" -> thingName.startsWith(POST_PREFIX)
            "comment" -> thingName.startsWith(COMMENT_PREFIX)
            else -> true
        }

    private companion object {
        const val POST_PREFIX = "t3_"
        const val COMMENT_PREFIX = "t1_"
    }
}

/**
 * A reason to report something to Reddit, shown as [label]. It either leads to more specific reasons ([nextReasons],
 * under [nextHeader]), to a web form instead of a report ([complaint]), or is sent as [reasonText], with notes when
 * [notesTitle] is set and usernames when [usernamesTitle] is: only one when [oneUsername].
 */
data class SiteReason(
    val label: String,
    val reasonText: String,
    val nextHeader: String? = null,
    val nextReasons: List<SiteReason> = emptyList(),
    val notesTitle: String? = null,
    val usernamesTitle: String? = null,
    val oneUsername: Boolean = false,
    val complaint: Complaint? = null,
)

/** A web form to fill in instead of a report, like a copyright complaint. [url] holds `%(thing)s` where the thing goes. */
data class Complaint(
    val title: String?,
    val prompt: String?,
    val buttonText: String?,
    val url: String,
) {
    /** The form's address for the post or comment [thingName]. */
    fun urlFor(thingName: String): String = url.replace("%25%28thing%29s", thingName).replace("%(thing)s", thingName)
}

/** Why the user reports something. */
sealed interface ReportReason {
    /** Breaks the subreddit's rule [rule]. */
    data class Rule(
        val rule: SubredditRule,
    ) : ReportReason

    /** Breaks Reddit's rules, for [reason], with the user's [notes] and [usernames] if it asks for them. */
    data class Site(
        val reason: SiteReason,
        val notes: String = "",
        val usernames: String = "",
    ) : ReportReason

    /** Something else, in the user's words, which the subreddit allows. */
    data class FreeForm(
        val text: String,
    ) : ReportReason

    companion object {
        // The longest reason Reddit accepts, and the longest notes.
        const val MAX_REASON_LENGTH = 100
        const val MAX_NOTES_LENGTH = 2000
    }
}
