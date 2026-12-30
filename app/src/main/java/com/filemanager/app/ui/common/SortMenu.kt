package com.filemanager.app.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.filemanager.app.R
import com.filemanager.app.data.Settings
import com.filemanager.app.domain.SortField
import com.filemanager.app.domain.SortOrder
import kotlinx.coroutines.launch

/** Grid/list toggle and sort menu. Choosing the active field again reverses the direction. */
@Composable
fun ViewOptions(settings: Settings) {
    val repository = LocalContext.current.container.settings
    val scope = rememberCoroutineScope()
    IconButton({ scope.launch { repository.setGridView(!settings.gridView) } }) {
        Icon(
            if (settings.gridView) Icons.AutoMirrored.Rounded.ViewList else Icons.Rounded.GridView,
            stringResource(if (settings.gridView) R.string.view_list else R.string.view_grid),
        )
    }
    Box {
        var open by remember { mutableStateOf(false) }
        IconButton({ open = true }) { Icon(Icons.AutoMirrored.Rounded.Sort, stringResource(R.string.sort_by)) }
        DropdownMenu(open, { open = false }) {
            SortField.entries.forEach { field ->
                val active = settings.sort.field == field
                DropdownMenuItem(
                    text = { Text(stringResource(field.label)) },
                    onClick = {
                        open = false
                        val ascending = if (active) !settings.sort.ascending else field == SortField.NAME || field == SortField.TYPE
                        scope.launch { repository.setSort(SortOrder(field, ascending)) }
                    },
                    trailingIcon = {
                        if (active) {
                            Icon(
                                if (settings.sort.ascending) Icons.Rounded.ArrowUpward else Icons.Rounded.ArrowDownward,
                                stringResource(if (settings.sort.ascending) R.string.ascending else R.string.descending),
                            )
                        }
                    },
                )
            }
        }
    }
}

private val SortField.label: Int
    get() = when (this) {
        SortField.NAME -> R.string.sort_name
        SortField.DATE -> R.string.sort_date
        SortField.SIZE -> R.string.sort_size
        SortField.TYPE -> R.string.sort_type
    }
