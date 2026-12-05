package com.karmakameleon.android.ui.profile

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.karmakameleon.shared.ui.profile.SavedContentType

// A menu to switch the Saved tab between saved posts and saved comments.
@Composable
internal fun SavedContentTypeMenu(
    savedContentType: SavedContentType,
    onSetSavedContentType: (SavedContentType) -> Unit,
) {
    var showSavedTypeMenu by remember { mutableStateOf(false) }

    Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.clickable { showSavedTypeMenu = true },
        ) {
            Text(
                savedContentType.displayName,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            Icon(Icons.Default.ArrowDropDown, contentDescription = "Change saved type")
        }
        DropdownMenu(
            expanded = showSavedTypeMenu,
            onDismissRequest = { showSavedTypeMenu = false },
        ) {
            SavedContentType.entries.forEach { type ->
                DropdownMenuItem(
                    text = { Text(type.displayName) },
                    onClick = {
                        onSetSavedContentType(type)
                        showSavedTypeMenu = false
                    },
                )
            }
        }
    }
}
