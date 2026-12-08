package com.karmakameleon.android.ui.report

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import com.karmakameleon.android.ui.components.showShortToast
import com.karmakameleon.shared.domain.model.ReportReason
import com.karmakameleon.shared.domain.model.SiteReason
import com.karmakameleon.shared.domain.model.SubredditRule
import com.karmakameleon.shared.ui.report.ReasonsState
import com.karmakameleon.shared.ui.report.ReportChoice
import com.karmakameleon.shared.ui.report.ReportTarget
import com.karmakameleon.shared.ui.report.ReportUiState
import com.karmakameleon.shared.ui.report.ReportViewModel
import kotlinx.coroutines.flow.first
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

// Menus deep inside components that screens and tests also show on their own need it, like LocalCakeDays.

/**
 * Opens the report sheet for a post or comment. The app provides it with [ProvideReporting], so a Report item works
 * the same in every menu without each screen holding a sheet; without it, menus leave Report out.
 */
@Suppress("CompositionLocalAllowlist")
val LocalReport = compositionLocalOf<((ReportTarget) -> Unit)?> { null }

/** Provides [LocalReport] to [content], and shows the report sheet it opens. */
@Composable
fun ProvideReporting(content: @Composable () -> Unit) {
    var target by remember { mutableStateOf<ReportTarget?>(null) }
    val open = remember { { reported: ReportTarget -> target = reported } }
    CompositionLocalProvider(LocalReport provides open, content = content)
    target?.let { ReportSheet(it, onDismiss = { target = null }) }
}

/** A menu item that reports the post or comment [thingName] in [subreddit]. Left out without [LocalReport]. */
@Composable
fun ReportMenuItem(
    thingName: String,
    subreddit: String,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val report = LocalReport.current ?: return
    DropdownMenuItem(
        text = { Text("Report") },
        onClick = {
            onDone()
            report(ReportTarget(thingName, subreddit))
        },
        leadingIcon = { Icon(Icons.Outlined.Flag, contentDescription = null) },
        modifier = modifier,
    )
}

// Holds the sheet's view model while the sheet shows, so reporting again starts afresh.
private class SheetViewModels : ViewModelStoreOwner {
    override val viewModelStore = ViewModelStore()
}

/** The report sheet for [target]. It closes once the report is sent, saying who got it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportSheet(
    target: ReportTarget,
    onDismiss: () -> Unit,
) {
    val owner = remember(target) { SheetViewModels() }
    DisposableEffect(owner) { onDispose { owner.viewModelStore.clear() } }
    CompositionLocalProvider(LocalViewModelStoreOwner provides owner) {
        val viewModel = koinViewModel<ReportViewModel> { parametersOf(target) }
        val state by viewModel.uiState.collectAsState()
        val context = LocalContext.current
        val uriHandler = LocalUriHandler.current
        val currentOnDismiss by rememberUpdatedState(onDismiss)
        LaunchedEffect(viewModel) {
            val sent = viewModel.uiState.first { it.isSent }
            showShortToast(context, sentMessage(sent))
            currentOnDismiss()
        }
        val actions =
            remember(viewModel) {
                object : ReportSheetActions {
                    override fun chooseRule(rule: SubredditRule) = viewModel.chooseRule(rule)

                    override fun chooseFreeForm() = viewModel.chooseFreeForm()

                    override fun chooseSiteReason(reason: SiteReason) = viewModel.chooseSiteReason(reason)

                    override fun back() {
                        viewModel.back()
                    }

                    override fun retry() = viewModel.load()

                    override fun setFreeFormText(text: String) = viewModel.setFreeFormText(text)

                    override fun setNotes(text: String) = viewModel.setNotes(text)

                    override fun setUsernames(text: String) = viewModel.setUsernames(text)

                    override fun submit() = viewModel.submit()

                    override fun openComplaint(url: String) {
                        uriHandler.openUri(url)
                        currentOnDismiss()
                    }
                }
            }
        val inStep = state.path.isNotEmpty()
        // The sheet stays open while a report is sending: closing it would cancel the request, and the user wouldn't
        // know whether Reddit got the report.
        val sending by rememberUpdatedState(state.isSending)
        ModalBottomSheet(
            onDismissRequest = { if (!sending) onDismiss() },
            sheetState =
                rememberBottomSheetState(
                    initialValue = SheetValue.Hidden,
                    // Opens all the way, since the button that sends the report is at the bottom.
                    enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
                    confirmValueChange = { it != SheetValue.Hidden || !sending },
                ),
            // Back goes up a step of Reddit's reasons first.
            properties = ModalBottomSheetProperties(shouldDismissOnBackPress = !inStep && !state.isSending),
        ) {
            BackHandler(enabled = inStep || state.isSending) { if (!sending) viewModel.back() }
            ReportSheetContent(state = state, actions = actions)
        }
    }
}

private fun sentMessage(state: ReportUiState): String =
    if (state.choice is ReportChoice.Site) {
        "Reported to Reddit"
    } else {
        "Reported to r/${state.target.subreddit}'s moderators"
    }

/** What the report sheet's controls do. */
interface ReportSheetActions {
    fun chooseRule(rule: SubredditRule)

    fun chooseFreeForm()

    fun chooseSiteReason(reason: SiteReason)

    fun back()

    fun retry()

    fun setFreeFormText(text: String)

    fun setNotes(text: String)

    fun setUsernames(text: String)

    fun submit()

    fun openComplaint(url: String)
}

/**
 * The reasons to report for, in two groups that each say who gets the report: the subreddit's rules go to its
 * moderators, and Reddit's rules go to Reddit. Inside a step of Reddit's reasons, only that step's reasons show.
 */
@Composable
fun ReportSheetContent(
    state: ReportUiState,
    actions: ReportSheetActions,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier =
                Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
        ) {
            val step = state.path.lastOrNull()
            if (step == null) {
                SheetTitle(if (state.target.thingName.startsWith("t1_")) "Report comment" else "Report post")
                SubredditRulesGroup(state, actions)
                SiteReasonsGroup(title = "Breaks Reddit's rules", reasons = state.siteReasons, state = state, actions = actions)
            } else {
                SheetTitle(step.nextHeader ?: step.label, onBack = actions::back)
                SiteReasonsGroup(title = step.label, reasons = ReasonsState.Loaded(step.nextReasons), state = state, actions = actions)
            }
        }
        SheetFooter(state, actions)
    }
}

@Composable
private fun SheetTitle(
    title: String,
    onBack: (() -> Unit)? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(start = if (onBack == null) 24.dp else 8.dp, end = 24.dp, bottom = 8.dp),
    ) {
        onBack?.let {
            IconButton(onClick = it) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
        }
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
    }
}

@Composable
private fun SubredditRulesGroup(
    state: ReportUiState,
    actions: ReportSheetActions,
) {
    val subreddit = state.target.subreddit
    ReasonGroup(
        title = "Breaks r/$subreddit's rules",
        recipient = "Goes to r/$subreddit's moderators",
        icon = Icons.Default.Groups,
        containerColor = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Reasons(state.subredditRules, onRetry = actions::retry) { rules ->
            if (rules.isEmpty() && !state.freeFormAllowed) {
                Text(
                    "r/$subreddit has no rules for ${if (state.target.thingName.startsWith("t1_")) "comments" else "posts"}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }
            rules.forEach { rule ->
                val selected = (state.choice as? ReportChoice.Rule)?.rule == rule
                ReasonRow(rule.shortName, rule.description, selected = selected, onClick = { actions.chooseRule(rule) })
            }
            if (state.freeFormAllowed) {
                val selected = state.choice == ReportChoice.FreeForm
                ReasonRow("Something else", description = null, selected = selected, onClick = actions::chooseFreeForm)
                if (selected) {
                    ReasonTextField(
                        value = state.freeFormText,
                        onValueChange = actions::setFreeFormText,
                        label = "Why are you reporting it?",
                        maxLength = ReportReason.MAX_REASON_LENGTH,
                    )
                }
            }
        }
    }
}

@Composable
private fun SiteReasonsGroup(
    title: String,
    reasons: ReasonsState<SiteReason>,
    state: ReportUiState,
    actions: ReportSheetActions,
) {
    ReasonGroup(
        title = title,
        recipient = "Goes to Reddit, not to the moderators",
        icon = Icons.Default.Shield,
        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
    ) {
        Reasons(reasons, onRetry = actions::retry) { loaded ->
            loaded.forEach { reason -> SiteReasonRow(reason, state, actions) }
        }
    }
}

@Composable
private fun SiteReasonRow(
    reason: SiteReason,
    state: ReportUiState,
    actions: ReportSheetActions,
) {
    if (reason.nextReasons.isNotEmpty()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button) { actions.chooseSiteReason(reason) }
                    // Lines its text up with the text of the rows that have a radio button.
                    .padding(start = REASON_TEXT_START, end = 12.dp, top = 12.dp, bottom = 12.dp),
        ) {
            Text(reason.label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Icon(Icons.Default.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    val selected = (state.choice as? ReportChoice.Site)?.reason == reason
    ReasonRow(reason.label, description = null, selected = selected, onClick = { actions.chooseSiteReason(reason) })
    if (!selected) return
    reason.notesTitle?.let {
        ReasonTextField(state.notes, actions::setNotes, label = it, maxLength = ReportReason.MAX_NOTES_LENGTH)
    }
    reason.usernamesTitle?.let {
        ReasonTextField(state.usernames, actions::setUsernames, label = it, maxLength = null)
    }
}

// A group of reasons under a heading that says who gets the report.
@Composable
private fun ReasonGroup(
    title: String,
    recipient: String,
    icon: ImageVector,
    containerColor: Color,
    contentColor: Color,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier =
            Modifier
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.shapes.medium),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .background(containerColor, MaterialTheme.shapes.medium)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .semantics(mergeDescendants = true) { heading() },
        ) {
            Icon(icon, contentDescription = null, tint = contentColor)
            Spacer(Modifier.width(12.dp))
            Column {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = contentColor)
                Text(recipient, style = MaterialTheme.typography.bodySmall, color = contentColor)
            }
        }
        content()
    }
}

// Reasons while they load, the error and a retry if they failed, or the loaded ones.
@Composable
private fun <T> Reasons(
    reasons: ReasonsState<T>,
    onRetry: () -> Unit,
    loaded: @Composable (List<T>) -> Unit,
) {
    when (reasons) {
        ReasonsState.Loading -> {
            CircularProgressIndicator(modifier = Modifier.padding(16.dp).size(24.dp))
        }

        is ReasonsState.Failed -> {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 16.dp, end = 8.dp)) {
                Text(
                    reasons.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onRetry) { Text("Try again") }
            }
        }

        is ReasonsState.Loaded -> {
            loaded(reasons.reasons)
        }
    }
}

// A reason to pick, with its description cut to two lines until it's picked.
@Composable
private fun ReasonRow(
    label: String,
    description: String?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .selectable(selected = selected, onClick = onClick, role = Role.RadioButton)
                .padding(end = 16.dp, top = 4.dp, bottom = 4.dp),
    ) {
        RadioButton(selected = selected, onClick = null, modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            description?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = if (selected) Int.MAX_VALUE else 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun ReasonTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    maxLength: Int?,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        supportingText = maxLength?.let { { Text("${value.length}/$it") } },
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
    )
}

// The button that sends the report, or, for a reason Reddit takes through a web form, what the form is and a button
// that opens it.
@Composable
private fun SheetFooter(
    state: ReportUiState,
    actions: ReportSheetActions,
) {
    val complaint = (state.choice as? ReportChoice.Site)?.reason?.complaint
    val complaintUrl = state.complaintUrl
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 12.dp),
    ) {
        if (complaint != null && complaintUrl != null) {
            (complaint.prompt ?: complaint.title)?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            Button(onClick = { actions.openComplaint(complaintUrl) }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(complaint.buttonText ?: "File a complaint")
            }
        } else {
            Button(onClick = actions::submit, enabled = state.canSubmit, modifier = Modifier.fillMaxWidth()) {
                if (state.isSending) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Text("Send report")
                }
            }
        }
    }
}

// Where a reason's text starts: after its radio button, which takes 24 dp with 14 dp on each side.
private val REASON_TEXT_START = 52.dp
