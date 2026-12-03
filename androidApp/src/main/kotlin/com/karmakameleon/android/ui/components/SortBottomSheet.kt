package com.karmakameleon.android.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.Whatshot
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.karmakameleon.shared.domain.model.PostSort
import com.karmakameleon.shared.domain.model.TimeFilter

// Top and Controversial go on to ask for a time filter; the other sorts close the sheet.
private class SortChoice(
    val sort: PostSort,
    val icon: ImageVector,
    val label: String,
) {
    val needsTimeFilter: Boolean get() = sort == PostSort.TOP || sort == PostSort.CONTROVERSIAL
}

private val sortChoices =
    listOf(
        SortChoice(PostSort.HOT, Icons.Default.Whatshot, "Hot"),
        SortChoice(PostSort.NEW, Icons.Default.NewReleases, "New"),
        SortChoice(PostSort.TOP, Icons.AutoMirrored.Default.TrendingUp, "Top"),
        SortChoice(PostSort.RISING, Icons.Default.ArrowUpward, "Rising"),
        SortChoice(PostSort.CONTROVERSIAL, Icons.Default.Forum, "Controversial"),
    )

/** The name the sort and search sheets show for the time filter. */
fun TimeFilter.label(): String =
    when (this) {
        TimeFilter.HOUR -> "Now"
        TimeFilter.DAY -> "Today"
        TimeFilter.WEEK -> "This Week"
        TimeFilter.MONTH -> "This Month"
        TimeFilter.YEAR -> "This Year"
        TimeFilter.ALL -> "All Time"
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SortBottomSheet(
    currentSort: PostSort,
    currentTimeFilter: TimeFilter,
    onSelectSort: (PostSort) -> Unit,
    onSelectTimeFilter: (TimeFilter) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden)
    var showTimeFilter by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = 32.dp),
        ) {
            Text(
                text = if (showTimeFilter) "Time Filter" else "Sort by",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            if (!showTimeFilter) {
                sortChoices.forEach { choice ->
                    SortSheetOption(
                        text = choice.label,
                        selected = currentSort == choice.sort,
                        onClick = {
                            onSelectSort(choice.sort)
                            if (choice.needsTimeFilter) showTimeFilter = true else onDismiss()
                        },
                        icon = choice.icon,
                        showArrow = choice.needsTimeFilter,
                    )
                }
            } else {
                TimeFilter.entries.forEach { timeFilter ->
                    SortSheetOption(
                        text = timeFilter.label(),
                        selected = currentTimeFilter == timeFilter,
                        onClick = {
                            onSelectTimeFilter(timeFilter)
                            onDismiss()
                        },
                    )
                }
            }
        }
    }
}

// A row in the sheet, highlighted when [selected]. A sort that needs a time filter shows an arrow instead of the check.
@Composable
private fun SortSheetOption(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    icon: ImageVector? = null,
    showArrow: Boolean = false,
) {
    val color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
    ListItem(
        leadingContent = icon?.let { { Icon(imageVector = it, contentDescription = null, tint = color) } },
        trailingContent =
            if (showArrow) {
                { Icon(Icons.Default.ChevronRight, contentDescription = null) }
            } else if (selected) {
                { Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary) }
            } else {
                null
            },
        modifier = Modifier.clickable(onClick = onClick),
        colors = ListItemDefaults.colors(headlineColor = color),
    ) { Text(text) }
}
