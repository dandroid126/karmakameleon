package com.karmakameleon.android.ui.report

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.test.junit4.v2.createComposeRule
import com.karmakameleon.android.testing.captureScreen
import com.karmakameleon.shared.domain.model.Complaint
import com.karmakameleon.shared.domain.model.SiteReason
import com.karmakameleon.shared.domain.model.SubredditRule
import com.karmakameleon.shared.ui.report.ReasonsState
import com.karmakameleon.shared.ui.report.ReportChoice
import com.karmakameleon.shared.ui.report.ReportTarget
import com.karmakameleon.shared.ui.report.ReportUiState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** The report sheet's content, with rules from the saved r/androiddev response. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReportSheetScreenshotTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val respectful =
        SubredditRule(
            "Be Respectful and Professional",
            "Engage respectfully and professionally with the community. Participate in good faith. Do not encourage illegal " +
                "or inadvisable activity. Do not target users based on race, ethnicity, or other personal qualities. Give " +
                "feedback in a constructive manner.",
            "all",
        )
    private val research = SubredditRule("Research Before Posting", "Search the subreddit and the web before asking.", "link")
    private val english = SubredditRule("English Only, No Paywall or Sign-Up", null, "all")

    private val reportButton =
        SiteReason("It's abusing the report button", "It's abusing the report button", notesTitle = "Additional information (optional)")
    private val abusive =
        SiteReason(
            "This is abusive or harassing",
            "",
            nextHeader = "In what way?",
            nextReasons =
                listOf(
                    SiteReason("It's targeted harassment", "", nextHeader = "Who?", nextReasons = listOf(SiteReason("At me", "At me"))),
                    SiteReason("It's rude, vulgar or offensive", "It's rude, vulgar or offensive"),
                    reportButton,
                ),
        )
    private val copyright =
        SiteReason(
            "It infringes my copyright",
            "It infringes my copyright",
            complaint =
                Complaint(
                    title = "File a complaint?",
                    prompt =
                        "If you think content on Reddit violates your intellectual property, please file a complaint at the link " +
                            "below:",
                    buttonText = "File a complaint",
                    url = "https://www.reddit.com/api/report_redirect?thing=%25%28thing%29s&reason_code=COPYRIGHT",
                ),
        )
    private val otherIssues =
        SiteReason(
            "Other issues",
            "",
            nextHeader = "What issue?",
            nextReasons =
                listOf(
                    copyright,
                    SiteReason("It's personal and confidential information", "It's personal and confidential information"),
                ),
        )

    private val loaded =
        ReportUiState(
            target = ReportTarget("t3_abc", "androiddev"),
            subredditRules = ReasonsState.Loaded(listOf(respectful, research, english)),
            siteReasons =
                ReasonsState.Loaded(
                    listOf(
                        SiteReason("This is spam", "This is spam"),
                        SiteReason("This is misinformation", "This is misinformation"),
                        abusive,
                        otherIssues,
                    ),
                ),
            freeFormAllowed = true,
        )

    private val actions =
        object : ReportSheetActions {
            override fun chooseRule(rule: SubredditRule) = Unit

            override fun chooseFreeForm() = Unit

            override fun chooseSiteReason(reason: SiteReason) = Unit

            override fun back() = Unit

            override fun retry() = Unit

            override fun setFreeFormText(text: String) = Unit

            override fun setNotes(text: String) = Unit

            override fun setUsernames(text: String) = Unit

            override fun submit() = Unit

            override fun openComplaint(url: String) = Unit
        }

    private fun capture(
        name: String,
        state: ReportUiState,
        darkTheme: Boolean = false,
    ) {
        composeRule.captureScreen(name, darkTheme) {
            Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) { ReportSheetContent(state, actions) }
        }
    }

    private val ruleChosen = loaded.copy(choice = ReportChoice.Rule(respectful))

    @Test
    fun ruleChosen() = capture("report_sheet", ruleChosen)

    @Test
    fun ruleChosen_dark() = capture("report_sheet_dark", ruleChosen, darkTheme = true)

    @Test
    fun freeForm() =
        capture("report_sheet_free_form", loaded.copy(choice = ReportChoice.FreeForm, freeFormText = "Posted three times today"))

    @Test
    fun stepWithNotes() =
        capture(
            "report_sheet_step",
            loaded.copy(path = listOf(abusive), choice = ReportChoice.Site(reportButton), notes = "They report every post"),
        )

    @Test
    fun stepWithNotes_dark() =
        capture(
            "report_sheet_step_dark",
            loaded.copy(path = listOf(abusive), choice = ReportChoice.Site(reportButton), notes = "They report every post"),
            darkTheme = true,
        )

    @Test
    fun complaint() = capture("report_sheet_complaint", loaded.copy(path = listOf(otherIssues), choice = ReportChoice.Site(copyright)))

    @Test
    fun failedToLoad() {
        val failed = ReasonsState.Failed("Reddit is unavailable right now. Try again later.")
        capture("report_sheet_failed", loaded.copy(subredditRules = failed, siteReasons = failed, freeFormAllowed = false))
    }
}
