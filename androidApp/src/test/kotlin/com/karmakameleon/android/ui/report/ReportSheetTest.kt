package com.karmakameleon.android.ui.report

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.espresso.Espresso.pressBack
import com.karmakameleon.android.testing.FakeRedditRule
import com.karmakameleon.android.ui.theme.KarmaKameleonTheme
import com.karmakameleon.shared.testing.form
import com.karmakameleon.shared.testing.readFixture
import io.ktor.http.HttpStatusCode
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowToast

/** Reports a post through the real sheet and view model, with Reddit answering from the saved r/androiddev rules. */
@RunWith(RobolectricTestRunner::class)
class ReportSheetTest {
    @get:Rule
    val composeRule = createComposeRule()

    @get:Rule
    val fakeReddit = FakeRedditRule()

    private fun openSheet(
        thingName: String = "t3_abc",
        rulesFail: Boolean = false,
    ) {
        fakeReddit.loggedIn = true
        if (rulesFail) {
            fakeReddit.reddit.respond("/r/androiddev/about/rules", "", HttpStatusCode.ServiceUnavailable)
        } else {
            fakeReddit.reddit.respond("/r/androiddev/about/rules", readFixture("subreddit_rules.json"))
        }
        fakeReddit.reddit.respond("/r/androiddev/about", readFixture("subreddit_about.json"))
        composeRule.setContent {
            KarmaKameleonTheme(dynamicColor = false) {
                ProvideReporting {
                    Column { ReportMenuItem(thingName = thingName, subreddit = "androiddev", onDone = {}) }
                }
            }
        }
        composeRule.onNodeWithText("Report").performClick()
    }

    private fun submitButton() = composeRule.onNodeWithText("Send report")

    private fun scrollTo(text: String) {
        composeRule.onNodeWithText(text).performScrollTo()
    }

    private fun reportForm(): Map<String, String> {
        composeRule.waitForIdle()
        val request = fakeReddit.reddit.requests.single { it.url.encodedPath == "/api/report" }
        return request.form().entries().associate { (name, values) -> name to values.single() }
    }

    private fun base(vararg fields: Pair<String, String>) =
        mapOf("api_type" to "json", "thing_id" to "t3_abc", "sr_name" to "androiddev") + fields

    @Test
    fun withoutAProvider_thereIsNoReportItem() {
        composeRule.setContent {
            KarmaKameleonTheme(dynamicColor = false) {
                Column { ReportMenuItem(thingName = "t3_abc", subreddit = "androiddev", onDone = {}) }
            }
        }

        composeRule.onNodeWithText("Report").assertDoesNotExist()
    }

    @Test
    fun showsBothGroups_withOnlyTheRulesForItsKind() {
        openSheet(thingName = "t1_abc")

        composeRule.onNodeWithText("Report comment").assertExists()
        composeRule.onNodeWithText("Goes to r/androiddev's moderators").assertExists()
        // A rule for posts only.
        composeRule.onNodeWithText("Research Before Posting").assertDoesNotExist()
        composeRule.onNodeWithText("Be Respectful and Professional").assertExists()
        scrollTo("Goes to Reddit, not to the moderators")
        composeRule.onNodeWithText("This is spam").assertExists()
    }

    @Test
    fun reportsASubredditRule_toItsModerators() {
        openSheet()

        composeRule.onNodeWithText("Research Before Posting").performClick()
        submitButton().performClick()

        assertEquals(base("reason" to "Research Before Posting", "rule_reason" to "Research Before Posting"), reportForm())
        assertEquals("Reported to r/androiddev's moderators", ShadowToast.getTextOfLatestToast())
        composeRule.onNodeWithText("Goes to r/androiddev's moderators").assertDoesNotExist()
    }

    @Test
    fun whileSending_backDoesntCloseTheSheet() {
        openSheet()
        fakeReddit.reddit.holdRequests("/api/report")

        composeRule.onNodeWithText("Research Before Posting").performClick()
        submitButton().performClick()
        composeRule.waitForIdle()
        pressBack()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Goes to r/androiddev's moderators").assertExists()
        fakeReddit.reddit.letThrough("/api/report")
        composeRule.waitForIdle()
        assertEquals("Reported to r/androiddev's moderators", ShadowToast.getTextOfLatestToast())
        composeRule.onNodeWithText("Goes to r/androiddev's moderators").assertDoesNotExist()
    }

    @Test
    fun reportsAFreeFormReason() {
        openSheet()

        scrollTo("Something else")
        composeRule.onNodeWithText("Something else").performClick()
        submitButton().assertIsNotEnabled()
        composeRule.onNodeWithText("Why are you reporting it?").performTextInput("Posted three times")
        submitButton().assertIsEnabled().performClick()

        assertEquals(base("reason" to "other", "other_reason" to "Posted three times"), reportForm())
    }

    @Test
    fun walksRedditsStepsForwardAndBack_thenReportsToReddit() {
        openSheet()

        scrollTo("This is abusive or harassing")
        composeRule.onNodeWithText("This is abusive or harassing").performClick()
        composeRule.onNodeWithText("In what way?").assertExists()
        composeRule.onNodeWithText("It's targeted harassment").performClick()
        composeRule.onNodeWithText("Who is the harassment targeted at?").assertExists()
        composeRule.onNodeWithContentDescription("Back").performClick()
        composeRule.onNodeWithText("In what way?").assertExists()
        composeRule.onNodeWithText("It's targeted harassment").performClick()
        composeRule.onNodeWithText("At me").performClick()
        submitButton().performClick()

        assertEquals(base("reason" to "site_reason_selected", "site_reason" to "It's targeted harassment at me"), reportForm())
        assertEquals("Reported to Reddit", ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun aReasonWithNotes_sendsThem() {
        openSheet()

        scrollTo("This is abusive or harassing")
        composeRule.onNodeWithText("This is abusive or harassing").performClick()
        composeRule.onNodeWithText("It's abusing the report button").performClick()
        composeRule.onNodeWithText("Additional information (optional)").performTextInput("Every post")
        submitButton().performClick()

        assertEquals(
            base("reason" to "site_reason_selected", "site_reason" to "It's abusing the report button", "custom_text" to "Every post"),
            reportForm(),
        )
    }

    @Test
    fun aComplaint_offersItsWebFormInsteadOfAReport() {
        openSheet()

        scrollTo("Other issues")
        composeRule.onNodeWithText("Other issues").performClick()
        composeRule.onNodeWithText("It infringes my copyright").performClick()

        composeRule.onNodeWithText("File a complaint").assertExists()
        submitButton().assertDoesNotExist()
    }

    @Test
    fun whenTheRulesFailToLoad_bothGroupsSayWhy_andTryAgain() {
        openSheet(rulesFail = true)

        val error = "Reddit is unavailable right now. Try again later."
        assertEquals(2, composeRule.onAllNodesWithText(error).fetchSemanticsNodes().size)
        submitButton().assertIsNotEnabled()
        fakeReddit.reddit.respond("/r/androiddev/about/rules", readFixture("subreddit_rules.json"))
        composeRule.onAllNodesWithText("Try again")[0].performClick()

        composeRule.onNodeWithText("Be Respectful and Professional").assertExists()
        composeRule.onNodeWithText(error).assertDoesNotExist()
    }
}
