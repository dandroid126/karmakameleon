package com.karmakameleon.shared.data.api

import com.karmakameleon.shared.data.api.dto.ReportRulesDto
import com.karmakameleon.shared.domain.model.Complaint
import com.karmakameleon.shared.domain.model.SiteReason
import com.karmakameleon.shared.domain.model.SubredditRule
import com.karmakameleon.shared.testing.readFixture
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Reads `/r/{sub}/about/rules`, saved from r/androiddev in `subreddit_rules.json`. */
class ReportRulesMappingTest {
    private fun parse(body: String) = RedditParser.json.decodeFromString<ReportRulesDto>(body).toReportRules()

    private val rules = parse(readFixture("subreddit_rules.json"))

    @Test
    fun subredditRules() {
        assertEquals(7, rules.subredditRules.size)
        val first = rules.subredditRules.first()
        assertEquals("Be Respectful and Professional", first.shortName)
        assertEquals("all", first.kind)
        assertTrue(first.description!!.startsWith("Engage respectfully and professionally"))
        // The short name is what's shown and sent, not the violation reason, which differs for this rule.
        assertEquals("Demonstrate Effort, Do Not Generate Content", rules.subredditRules[4].shortName)
    }

    @Test
    fun subredditRules_applyToPostsOrComments() {
        val forPosts = SubredditRule("Posts", null, "link")
        val forComments = SubredditRule("Comments", null, "comment")
        val forBoth = SubredditRule("Both", null, "all")

        assertTrue(forPosts.appliesTo("t3_a"))
        assertFalse(forPosts.appliesTo("t1_a"))
        assertTrue(forComments.appliesTo("t1_a"))
        assertFalse(forComments.appliesTo("t3_a"))
        assertTrue(forBoth.appliesTo("t3_a"))
        assertTrue(forBoth.appliesTo("t1_a"))
    }

    @Test
    fun siteReasons_followTheFlow() {
        assertEquals(
            listOf("This is spam", "This is misinformation", "This is abusive or harassing", "Other issues"),
            rules.siteReasons.map { it.label },
        )
        val spam = rules.siteReasons[0]
        assertEquals("This is spam", spam.reasonText)
        assertTrue(spam.nextReasons.isEmpty())
        assertNull(spam.nextHeader)

        val abusive = rules.siteReasons[2]
        assertEquals("In what way?", abusive.nextHeader)
        val harassment = abusive.nextReasons[0]
        assertEquals("Who is the harassment targeted at?", harassment.nextHeader)
        assertEquals(
            listOf(
                SiteReason("At me", "It's targeted harassment at me"),
                SiteReason("At someone else", "It's targeted harassment at someone else"),
            ),
            harassment.nextReasons,
        )
    }

    @Test
    fun siteReasons_askForNotesAndUsernames() {
        val reportButton = rules.siteReasons[2].nextReasons.single { it.label == "It's abusing the report button" }
        assertEquals("Additional information (optional)", reportButton.notesTitle)
        assertNull(reportButton.usernamesTitle)

        val selfHarm = rules.siteReasons[3].nextReasons.last()
        assertEquals("Someone is considering suicide or serious self-harm.", selfHarm.reasonText)
        assertEquals("Username", selfHarm.usernamesTitle)
        assertTrue(selfHarm.oneUsername)
        assertFalse(reportButton.oneUsername)
        assertNull(selfHarm.notesTitle)
    }

    @Test
    fun siteReasons_complaintsOpenAWebForm() {
        val copyright = rules.siteReasons[3].nextReasons.first()

        assertEquals("It infringes my copyright", copyright.label)
        assertEquals(
            Complaint(
                title = "File a complaint?",
                prompt = "If you think content on Reddit violates your intellectual property, please file a complaint at the link below:",
                buttonText = "File a complaint",
                url = "https://www.reddit.com/api/report_redirect?thing=%25%28thing%29s&reason_code=COPYRIGHT&feature=from_r2",
            ),
            copyright.complaint,
        )
        assertEquals(
            "https://www.reddit.com/api/report_redirect?thing=t3_abc&reason_code=COPYRIGHT&feature=from_r2",
            copyright.complaint!!.urlFor("t3_abc"),
        )
    }

    @Test
    fun withoutAFlow_siteRulesAreReasons() {
        val parsed = parse("""{"rules": [], "site_rules": ["Spam", "Threatening"]}""")

        assertEquals(listOf(SiteReason("Spam", "Spam"), SiteReason("Threatening", "Threatening")), parsed.siteReasons)
    }

    @Test
    fun flowStepsThatLeadNowhere_areLeftOut() {
        val body =
            """
            {"site_rules_flow": [
              {"reasonTextToShow": "Empty", "reasonText": ""},
              {"reasonTextToShow": "Empty steps", "reasonText": "", "nextStepHeader": "Which?",
               "nextStepReasons": [{"reasonTextToShow": "Nothing", "reasonText": " "}]},
              {"reasonTextToShow": "Form without a link", "reasonText": "", "fileComplaint": true},
              {"reasonTextToShow": "Notes", "reasonText": "Notes", "canWriteNotes": true, "canSpecifyUsernames": true}
            ]}
            """.trimIndent()

        val parsed = parse(body)

        assertEquals(
            listOf(SiteReason("Notes", "Notes", notesTitle = "Additional information", usernamesTitle = "Usernames")),
            parsed.siteReasons,
        )
    }
}
