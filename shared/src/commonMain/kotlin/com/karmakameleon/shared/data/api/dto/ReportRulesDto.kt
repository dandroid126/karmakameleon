package com.karmakameleon.shared.data.api.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** `GET /r/{sub}/about/rules`: the subreddit's own rules, and Reddit's, as a flat list and as a tree of steps. */
@Serializable
data class ReportRulesDto(
    val rules: List<SubredditRuleDto> = emptyList(),
    @SerialName("site_rules") val siteRules: List<String> = emptyList(),
    @SerialName("site_rules_flow") val siteRulesFlow: List<SiteRuleFlowDto> = emptyList(),
)

@Serializable
data class SubredditRuleDto(
    val kind: String = "all",
    @SerialName("short_name") val shortName: String,
    val description: String? = null,
)

/**
 * One step of `site_rules_flow`. A step with [nextStepReasons] leads to more specific ones under [nextStepHeader], one
 * with [fileComplaint] to a web form at [complaintUrl], and any other is a reason sent as [reasonText].
 */
@Serializable
data class SiteRuleFlowDto(
    val reasonTextToShow: String,
    val reasonText: String = "",
    val nextStepHeader: String? = null,
    val nextStepReasons: List<SiteRuleFlowDto> = emptyList(),
    val canWriteNotes: Boolean = false,
    val notesInputTitle: String? = null,
    val canSpecifyUsernames: Boolean = false,
    val usernamesInputTitle: String? = null,
    val oneUsername: Boolean = false,
    val fileComplaint: Boolean = false,
    val complaintUrl: String? = null,
    val complaintPrompt: String? = null,
    val complaintButtonText: String? = null,
    val complaintPageTitle: String? = null,
)
