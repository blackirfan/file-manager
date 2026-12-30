package com.filemanager.app.ui.trash

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.RestoreFromTrash
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.filemanager.app.AppContainer
import com.filemanager.app.R
import com.filemanager.app.data.TrashRepository
import com.filemanager.app.domain.TrashEntry
import com.filemanager.app.ui.common.ConfirmDialog
import com.filemanager.app.ui.common.EmptyState
import com.filemanager.app.ui.common.FileRow
import com.filemanager.app.ui.common.LoadingBox
import com.filemanager.app.ui.common.appViewModel
import com.filemanager.app.ui.common.formatSize
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class TrashViewModel(private val container: AppContainer) : ViewModel() {
    private val _entries = MutableStateFlow<List<TrashEntry>?>(null)
    val entries = _entries.asStateFlow()
    private val _selection = MutableStateFlow<Set<String>>(emptySet())
    val selection = _selection.asStateFlow()

    init {
        viewModelScope.launch {
            container.operations.changes.onStart { emit(Unit) }.collectLatest { _entries.value = container.trash.list() }
        }
    }

    fun toggle(entry: TrashEntry) = _selection.update { if (entry.id in it) it - entry.id else it + entry.id }
    fun selectAll() { _selection.value = _entries.value.orEmpty().mapTo(mutableSetOf(), TrashEntry::id) }
    fun clearSelection() { _selection.value = emptySet() }

    fun restore(entries: List<TrashEntry>) = remove(entries).also { container.operations.restore(entries) }
    fun deleteForever(entries: List<TrashEntry>) = remove(entries).also { container.operations.deleteForever(entries) }

    private fun remove(entries: List<TrashEntry>) {
        _entries.update { it?.minus(entries.toSet()) }
        clearSelection()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrashScreen() {
    val viewModel = appViewModel { container, _ -> TrashViewModel(container) }
    val entries by viewModel.entries.collectAsStateWithLifecycle()
    val selection by viewModel.selection.collectAsStateWithLifecycle()
    val selected = remember(entries, selection) { entries.orEmpty().filter { it.id in selection } }
    var confirming by remember { mutableStateOf<List<TrashEntry>>(emptyList()) }
    BackHandler(selected.isNotEmpty()) { viewModel.clearSelection() }

    Scaffold(
        topBar = {
            if (selected.isNotEmpty()) {
                TopAppBar(
                    title = { Text(pluralStringResource(R.plurals.selected, selected.size, selected.size)) },
                    navigationIcon = { IconButton(viewModel::clearSelection) { Icon(Icons.Rounded.Close, stringResource(R.string.close)) } },
                    actions = {
                        IconButton(viewModel::selectAll) { Icon(Icons.Rounded.SelectAll, stringResource(R.string.select_all)) }
                        IconButton({ viewModel.restore(selected) }) { Icon(Icons.Rounded.RestoreFromTrash, stringResource(R.string.restore)) }
                        IconButton({ confirming = selected }) {
                            Icon(Icons.Rounded.DeleteForever, stringResource(R.string.delete_permanently))
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(MaterialTheme.colorScheme.primaryContainer),
                )
            } else {
                TopAppBar(
                    title = { Text(stringResource(R.string.nav_trash)) },
                    actions = {
                        if (!entries.isNullOrEmpty()) {
                            TextButton({ confirming = entries.orEmpty() }) { Text(stringResource(R.string.empty_trash_action)) }
                        }
                    },
                )
            }
        },
    ) { padding ->
        val list = entries
        when {
            list == null -> LoadingBox(Modifier.padding(padding))
            list.isEmpty() -> EmptyState(
                Icons.Rounded.DeleteOutline, stringResource(R.string.empty_trash), Modifier.padding(padding),
                stringResource(R.string.empty_trash_body, TrashRepository.RETENTION_DAYS),
            )
            else -> LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(bottom = 16.dp)) {
                items(list, key = { it.id }) { entry ->
                    FileRow(
                        entry.item, entry.id in selection,
                        onClick = { viewModel.toggle(entry) },
                        onLongClick = { viewModel.toggle(entry) },
                        modifier = Modifier.animateItem(),
                        subtitle = subtitle(entry),
                    ) {
                        if (selected.isEmpty()) {
                            IconButton({ viewModel.restore(listOf(entry)) }) {
                                Icon(Icons.Rounded.RestoreFromTrash, stringResource(R.string.restore), tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirming.isNotEmpty()) {
        ConfirmDialog(
            pluralStringResource(R.plurals.confirm_delete_title, confirming.size, confirming.size),
            stringResource(R.string.confirm_delete_body), stringResource(R.string.delete),
            onDismiss = { confirming = emptyList() },
        ) { viewModel.deleteForever(confirming) }
    }
}

@Composable
private fun subtitle(entry: TrashEntry): String {
    val age = (System.currentTimeMillis() - entry.deletedAt) / TrashRepository.DAY_MILLIS
    val left = (TrashRepository.RETENTION_DAYS - age).toInt().coerceAtLeast(0)
    val size = if (entry.item.isDirectory) stringResource(R.string.detail_folder) else LocalContext.current.formatSize(entry.item.size)
    return "$size  ·  ${pluralStringResource(R.plurals.days_left, left, left)}"
}
