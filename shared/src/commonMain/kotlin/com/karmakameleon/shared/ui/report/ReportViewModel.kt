package com.karmakameleon.shared.ui.report

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.karmakameleon.shared.data.repository.ActionRepository
import com.karmakameleon.shared.data.repository.SubredditRepository
import com.karmakameleon.shared.domain.model.ReportReason
import com.karmakameleon.shared.domain.model.SiteReason
import com.karmakameleon.shared.domain.model.SubredditRule
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The post or comment to report, by its fullname (`t3_…` or `t1_…`), and the subreddit it's in. */
data class ReportTarget(
    val thingName: String,
    val subreddit: String,
)

/** A list of reasons being loaded. */
sealed interface ReasonsState<out T> {
    data object Loading : ReasonsState<Nothing>

    data class Loaded<T>(
        val reasons: List<T>,
    ) : ReasonsState<T>

    data class Failed(
        val message: String,
    ) : ReasonsState<Nothing>
}

/** The reason the user picked, before it's sent. */
sealed interface ReportChoice {
    data class Rule(
        val rule: SubredditRule,
    ) : ReportChoice

    data class Site(
        val reason: SiteReason,
    ) : ReportChoice

    data object FreeForm : ReportChoice
}

/**
 * The report sheet. [subredditRules] go to the subreddit's moderators and [siteReasons] to Reddit; both come from one
 * response, so they load and fail together. [path] holds the Reddit reasons the user went into, each leading to more
 * specific ones: while it isn't empty, the sheet shows the last one's next reasons instead of the two groups.
 */
data class ReportUiState(
    val target: ReportTarget,
    val subredditRules: ReasonsState<SubredditRule> = ReasonsState.Loading,
    val siteReasons: ReasonsState<SiteReason> = ReasonsState.Loading,
    val freeFormAllowed: Boolean = false,
    val path: List<SiteReason> = emptyList(),
    val choice: ReportChoice? = null,
    val freeFormText: String = "",
    val notes: String = "",
    val usernames: String = "",
    val isSending: Boolean = false,
    val isSent: Boolean = false,
) {
    /** The web form to open instead of sending a report, when the chosen reason has one. */
    val complaintUrl: String?
        get() = (choice as? ReportChoice.Site)?.reason?.complaint?.urlFor(target.thingName)

    val canSubmit: Boolean
        get() =
            !isSending &&
                !isSent &&
                when (choice) {
                    null -> false
                    is ReportChoice.Rule -> true
                    is ReportChoice.Site -> choice.reason.complaint == null
                    ReportChoice.FreeForm -> freeFormText.isNotBlank()
                }
}

/** Walks the user through choosing why they report a post or comment, then sends the report through [ActionRepository]. */
class ReportViewModel(
    target: ReportTarget,
    private val subredditRepository: SubredditRepository,
    private val actionRepository: ActionRepository,
) : ViewModel() {
    private val _uiState = MutableStateFlow(ReportUiState(target))
    val uiState: StateFlow<ReportUiState> = _uiState.asStateFlow()

    init {
        load()
    }

    /** Loads the reasons, again after they failed to load. */
    fun load() {
        val target = _uiState.value.target
        _uiState.update { it.copy(subredditRules = ReasonsState.Loading, siteReasons = ReasonsState.Loading) }
        viewModelScope.launch {
            // Whether the subreddit takes free-form reports only adds a choice, so its failing leaves that out.
            val freeForm = async { subredditRepository.getSubreddit(target.subreddit).getOrNull()?.freeFormReports == true }
            val rules = subredditRepository.getReportRules(target.subreddit)
            val allowed = freeForm.await()
            _uiState.update { state ->
                rules.fold(
                    onSuccess = {
                        state.copy(
                            subredditRules = ReasonsState.Loaded(it.subredditRules.filter { rule -> rule.appliesTo(target.thingName) }),
                            siteReasons = ReasonsState.Loaded(it.siteReasons),
                            freeFormAllowed = allowed,
                        )
                    },
                    onFailure = {
                        val failed = ReasonsState.Failed(it.message ?: "Couldn't load the rules")
                        state.copy(subredditRules = failed, siteReasons = failed, freeFormAllowed = allowed)
                    },
                )
            }
        }
    }

    fun chooseRule(rule: SubredditRule) = choose(ReportChoice.Rule(rule))

    fun chooseFreeForm() = choose(ReportChoice.FreeForm)

    /** Chooses a Reddit reason, or goes into it when it leads to more specific ones. */
    fun chooseSiteReason(reason: SiteReason) {
        if (reason.nextReasons.isEmpty()) {
            choose(ReportChoice.Site(reason))
        } else {
            _uiState.update { it.copy(path = it.path + reason, choice = null) }
        }
    }

    private fun choose(choice: ReportChoice) {
        _uiState.update { it.copy(choice = choice) }
    }

    /** Goes back from the reasons of the last Reddit reason gone into. Returns false when there's nothing to go back from. */
    fun back(): Boolean {
        if (_uiState.value.path.isEmpty()) return false
        _uiState.update { it.copy(path = it.path.dropLast(1), choice = null) }
        return true
    }

    fun setFreeFormText(text: String) {
        _uiState.update { it.copy(freeFormText = text.take(ReportReason.MAX_REASON_LENGTH)) }
    }

    fun setNotes(text: String) {
        _uiState.update { it.copy(notes = text.take(ReportReason.MAX_NOTES_LENGTH)) }
    }

    fun setUsernames(text: String) {
        _uiState.update { it.copy(usernames = text) }
    }

    /** Sends the report. A failure goes to [ActionRepository.errors], and the choice stays to try again. */
    fun submit() {
        val state = _uiState.value
        if (!state.canSubmit) return
        val reason =
            when (val choice = state.choice) {
                is ReportChoice.Rule -> {
                    ReportReason.Rule(choice.rule)
                }

                is ReportChoice.Site -> {
                    // What was typed for another reason isn't sent with one that doesn't ask for it.
                    val notes = state.notes.takeIf { choice.reason.notesTitle != null }.orEmpty()
                    val typed = state.usernames.takeIf { choice.reason.usernamesTitle != null }.orEmpty()
                    // A reason that takes one username gets the first one typed.
                    val usernames = if (choice.reason.oneUsername) typed.trim().split(USERNAME_SEPARATORS).first() else typed
                    ReportReason.Site(choice.reason, notes = notes, usernames = usernames)
                }

                ReportChoice.FreeForm -> {
                    ReportReason.FreeForm(state.freeFormText)
                }

                null -> {
                    return
                }
            }
        _uiState.update { it.copy(isSending = true) }
        viewModelScope.launch {
            val sent = actionRepository.report(state.target.thingName, state.target.subreddit, reason)
            _uiState.update { it.copy(isSending = false, isSent = sent) }
        }
    }
}

// What separates usernames typed into one field: commas and spaces.
private val USERNAME_SEPARATORS = Regex("[,\\s]+")
