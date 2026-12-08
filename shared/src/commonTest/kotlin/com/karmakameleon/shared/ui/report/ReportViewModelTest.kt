package com.karmakameleon.shared.ui.report

import com.karmakameleon.shared.FakeRedditApi
import com.karmakameleon.shared.createTestSubreddit
import com.karmakameleon.shared.data.repository.SettingsRepository
import com.karmakameleon.shared.data.repository.SubredditRepository
import com.karmakameleon.shared.domain.model.Complaint
import com.karmakameleon.shared.domain.model.ReportReason
import com.karmakameleon.shared.domain.model.ReportRules
import com.karmakameleon.shared.domain.model.SiteReason
import com.karmakameleon.shared.domain.model.SubredditRule
import com.karmakameleon.shared.errorsOf
import com.karmakameleon.shared.testActionRepository
import com.russhwolf.settings.MapSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ReportViewModelTest {
    private val testDispatcher = StandardTestDispatcher()
    private val api = FakeRedditApi()
    private val actions by lazy { testActionRepository(api) }

    private val postRule = SubredditRule("No memes", "Memes go to r/memes.", "link")
    private val commentRule = SubredditRule("No insults", null, "comment")
    private val anyRule = SubredditRule("Be nice", null, "all")
    private val spam = SiteReason("This is spam", "This is spam")
    private val atMe = SiteReason("At me", "It's targeted harassment at me")
    private val harassment =
        SiteReason("It's targeted harassment", "", nextHeader = "Who is the harassment targeted at?", nextReasons = listOf(atMe))
    private val reportButton =
        SiteReason("It's abusing the report button", "It's abusing the report button", notesTitle = "Additional information")
    private val abusive =
        SiteReason("This is abusive or harassing", "", nextHeader = "In what way?", nextReasons = listOf(harassment, reportButton))
    private val copyright =
        SiteReason(
            "It infringes my copyright",
            "It infringes my copyright",
            complaint = Complaint("File a complaint?", "File it here:", "File a complaint", "https://www.reddit.com/r?thing=%(thing)s"),
        )

    @BeforeTest
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        api.reportRulesResult = ReportRules(listOf(anyRule, postRule, commentRule), listOf(spam, abusive, copyright))
        api.subredditResult = createTestSubreddit(displayName = "kotlin").copy(freeFormReports = true)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun TestScope.viewModel(thingName: String = "t3_p1"): ReportViewModel {
        val subreddits = SubredditRepository(api, SettingsRepository(MapSettings()))
        val viewModel = ReportViewModel(ReportTarget(thingName, "kotlin"), subreddits, actions)
        advanceUntilIdle()
        return viewModel
    }

    private val ReportViewModel.state get() = uiState.value

    // ==================== Loading ====================

    @Test
    fun aPost_showsTheRulesForPosts() =
        runTest {
            val state = viewModel("t3_p1").state

            assertEquals(ReasonsState.Loaded(listOf(anyRule, postRule)), state.subredditRules)
            assertEquals(ReasonsState.Loaded(listOf(spam, abusive, copyright)), state.siteReasons)
            assertTrue(state.freeFormAllowed)
        }

    @Test
    fun aComment_showsTheRulesForComments() =
        runTest {
            assertEquals(ReasonsState.Loaded(listOf(anyRule, commentRule)), viewModel("t1_c1").state.subredditRules)
        }

    @Test
    fun withoutFreeFormReports_thereIsNoFreeFormChoice() =
        runTest {
            api.subredditResult = createTestSubreddit(displayName = "kotlin")

            assertFalse(viewModel().state.freeFormAllowed)
        }

    @Test
    fun whenTheSubredditFailsToLoad_theRulesStillShow() =
        runTest {
            api.subredditResult = null

            val state = viewModel().state

            assertFalse(state.freeFormAllowed)
            assertEquals(ReasonsState.Loaded(listOf(anyRule, postRule)), state.subredditRules)
        }

    @Test
    fun whenTheRulesFailToLoad_bothGroupsShowTheError_andLoadAgain() =
        runTest {
            api.shouldThrow = IllegalStateException("Offline")
            val viewModel = viewModel()

            assertEquals(ReasonsState.Failed("Offline"), viewModel.state.subredditRules)
            assertEquals(ReasonsState.Failed("Offline"), viewModel.state.siteReasons)

            api.shouldThrow = null
            viewModel.load()
            assertEquals(ReasonsState.Loading, viewModel.state.siteReasons)
            advanceUntilIdle()
            assertEquals(ReasonsState.Loaded(listOf(spam, abusive, copyright)), viewModel.state.siteReasons)
        }

    // ==================== Choosing ====================

    @Test
    fun nothingChosen_cantSubmit() =
        runTest {
            val viewModel = viewModel()

            assertFalse(viewModel.state.canSubmit)
            viewModel.submit()
            advanceUntilIdle()

            assertTrue(api.reports.isEmpty())
        }

    @Test
    fun aSubredditRule_isSent() =
        runTest {
            val viewModel = viewModel()

            viewModel.chooseRule(postRule)
            viewModel.submit()
            assertTrue(viewModel.state.isSending)
            assertFalse(viewModel.state.canSubmit)
            advanceUntilIdle()

            assertEquals(listOf(FakeRedditApi.Report("t3_p1", "kotlin", ReportReason.Rule(postRule))), api.reports)
            assertTrue(viewModel.state.isSent)
            assertFalse(viewModel.state.isSending)
        }

    @Test
    fun aMultiStepRedditReason_isWalkedThroughAndBack() =
        runTest {
            val viewModel = viewModel()

            viewModel.chooseSiteReason(abusive)
            assertEquals(listOf(abusive), viewModel.state.path)
            assertNull(viewModel.state.choice)
            viewModel.chooseSiteReason(harassment)
            assertEquals(listOf(abusive, harassment), viewModel.state.path)
            viewModel.chooseSiteReason(atMe)
            assertEquals(ReportChoice.Site(atMe), viewModel.state.choice)

            assertTrue(viewModel.back())
            assertEquals(listOf(abusive), viewModel.state.path)
            assertNull(viewModel.state.choice)
            assertTrue(viewModel.back())
            assertFalse(viewModel.back())
            assertTrue(viewModel.state.path.isEmpty())
        }

    @Test
    fun aMultiStepRedditReason_sendsTheLastStepsReason() =
        runTest {
            val viewModel = viewModel()

            viewModel.chooseSiteReason(abusive)
            viewModel.chooseSiteReason(harassment)
            viewModel.chooseSiteReason(atMe)
            viewModel.submit()
            advanceUntilIdle()

            assertEquals(listOf(FakeRedditApi.Report("t3_p1", "kotlin", ReportReason.Site(atMe))), api.reports)
        }

    @Test
    fun notes_goWithAReasonThatAsksForThem() =
        runTest {
            val viewModel = viewModel()

            viewModel.setNotes("They report everything")
            viewModel.setUsernames("someone")
            viewModel.chooseSiteReason(abusive)
            viewModel.chooseSiteReason(reportButton)
            viewModel.submit()
            advanceUntilIdle()

            assertEquals(ReportReason.Site(reportButton, notes = "They report everything"), api.reports.single().reason)
        }

    @Test
    fun notes_dontGoWithAReasonThatDoesntAskForThem() =
        runTest {
            val viewModel = viewModel()

            viewModel.setNotes("Typed for another reason")
            viewModel.chooseSiteReason(spam)
            viewModel.submit()
            advanceUntilIdle()

            assertEquals(ReportReason.Site(spam), api.reports.single().reason)
        }

    @Test
    fun aReasonForOneUsername_sendsTheFirstOneTyped() =
        runTest {
            val selfHarm = SiteReason("Self-harm", "Self-harm", usernamesTitle = "Username", oneUsername = true)
            val anyNames = SiteReason("Ban evasion", "Ban evasion", usernamesTitle = "Usernames")
            api.reportRulesResult = ReportRules(emptyList(), listOf(selfHarm, anyNames))

            listOf(selfHarm, anyNames).forEach { reason ->
                val viewModel = viewModel()
                viewModel.setUsernames(" first, second third")
                viewModel.chooseSiteReason(reason)
                viewModel.submit()
                advanceUntilIdle()
            }

            assertEquals(
                listOf(ReportReason.Site(selfHarm, usernames = "first"), ReportReason.Site(anyNames, usernames = " first, second third")),
                api.reports.map { it.reason },
            )
        }

    @Test
    fun aComplaint_opensAWebFormInsteadOfSending() =
        runTest {
            val viewModel = viewModel()

            viewModel.chooseSiteReason(copyright)

            assertEquals("https://www.reddit.com/r?thing=t3_p1", viewModel.state.complaintUrl)
            assertFalse(viewModel.state.canSubmit)
            viewModel.chooseSiteReason(spam)
            assertNull(viewModel.state.complaintUrl)
        }

    @Test
    fun freeForm_needsText() =
        runTest {
            val viewModel = viewModel()

            viewModel.chooseFreeForm()
            assertFalse(viewModel.state.canSubmit)
            viewModel.setFreeFormText("x".repeat(150))
            assertEquals(100, viewModel.state.freeFormText.length)
            viewModel.setFreeFormText("Posted three times")
            assertTrue(viewModel.state.canSubmit)
            viewModel.submit()
            advanceUntilIdle()

            assertEquals(ReportReason.FreeForm("Posted three times"), api.reports.single().reason)
        }

    @Test
    fun aFailedReport_keepsTheChoiceToTryAgain() =
        runTest {
            val viewModel = viewModel()
            val errors = errorsOf(actions)
            api.reportError = IllegalStateException("Report failed")

            viewModel.chooseRule(anyRule)
            viewModel.submit()
            advanceUntilIdle()

            assertFalse(viewModel.state.isSent)
            assertTrue(viewModel.state.canSubmit)
            assertEquals(listOf("Report failed"), errors)
        }
}
