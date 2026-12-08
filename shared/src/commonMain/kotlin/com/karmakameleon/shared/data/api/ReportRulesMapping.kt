package com.karmakameleon.shared.data.api

import com.karmakameleon.shared.data.api.dto.ReportRulesDto
import com.karmakameleon.shared.data.api.dto.SiteRuleFlowDto
import com.karmakameleon.shared.domain.model.Complaint
import com.karmakameleon.shared.domain.model.ReportRules
import com.karmakameleon.shared.domain.model.SiteReason
import com.karmakameleon.shared.domain.model.SubredditRule

/**
 * The rules something can be reported for. Reddit's come from the tree in `site_rules_flow`, or from the flat
 * `site_rules` when there's no tree.
 */
internal fun ReportRulesDto.toReportRules(): ReportRules =
    ReportRules(
        subredditRules =
            rules.map { SubredditRule(shortName = it.shortName, description = it.description?.ifBlank { null }, kind = it.kind) },
        siteReasons =
            siteRulesFlow.mapNotNull { it.toSiteReason() }.ifEmpty {
                siteRules.map { SiteReason(label = it, reasonText = it) }
            },
    )

// A step that leads nowhere, with no reason to send and no form to open, is left out.
private fun SiteRuleFlowDto.toSiteReason(): SiteReason? {
    val next = nextStepReasons.mapNotNull { it.toSiteReason() }
    val complaint =
        complaintUrl?.takeIf { fileComplaint }?.let {
            Complaint(title = complaintPageTitle, prompt = complaintPrompt, buttonText = complaintButtonText, url = it)
        }
    if (next.isEmpty() && complaint == null && reasonText.isBlank()) return null
    return SiteReason(
        label = reasonTextToShow,
        reasonText = reasonText,
        nextHeader = nextStepHeader.takeIf { next.isNotEmpty() },
        nextReasons = next,
        notesTitle = if (canWriteNotes) notesInputTitle ?: DEFAULT_NOTES_TITLE else null,
        usernamesTitle = if (canSpecifyUsernames) usernamesInputTitle ?: DEFAULT_USERNAMES_TITLE else null,
        oneUsername = canSpecifyUsernames && oneUsername,
        complaint = complaint,
    )
}

private const val DEFAULT_NOTES_TITLE = "Additional information"
private const val DEFAULT_USERNAMES_TITLE = "Usernames"
