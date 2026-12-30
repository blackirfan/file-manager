package com.filemanager.app.ui.collection

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.filemanager.app.AppContainer
import com.filemanager.app.R
import com.filemanager.app.data.Settings
import com.filemanager.app.domain.FileCategory
import com.filemanager.app.domain.FileItem
import com.filemanager.app.domain.SortField
import com.filemanager.app.domain.SortOrder
import com.filemanager.app.ui.common.BackButton
import com.filemanager.app.ui.common.EmptyState
import com.filemanager.app.ui.common.FileActionDialogs
import com.filemanager.app.ui.common.FileCollection
import com.filemanager.app.ui.common.FileListViewModel
import com.filemanager.app.ui.common.LoadingBox
import com.filemanager.app.ui.common.SelectionTopBar
import com.filemanager.app.ui.common.ViewOptions
import com.filemanager.app.ui.common.appViewModel
import com.filemanager.app.ui.common.label
import com.filemanager.app.ui.common.rememberFileActions
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

const val LARGE_FILE_BYTES = 50_000_000L

/** Device-wide lists that are not tied to one folder. */
enum class CollectionKind(val category: FileCategory? = null) {
    IMAGES(FileCategory.IMAGE),
    VIDEOS(FileCategory.VIDEO),
    AUDIO(FileCategory.AUDIO),
    DOCUMENTS(FileCategory.DOCUMENT),
    ARCHIVES(FileCategory.ARCHIVE),
    APPS(FileCategory.APP),
    LARGE,
    RECENT;

    val title: Int
        get() = when (this) {
            LARGE -> R.string.large_files
            RECENT -> R.string.recent_files
            else -> category!!.label
        }
}

class CollectionViewModel(container: AppContainer, private val kind: CollectionKind) : FileListViewModel(container) {
    private val _items = MutableStateFlow<List<FileItem>?>(null)
    val items = _items.asStateFlow()

    init {
        viewModelScope.launch {
            container.operations.changes.onStart { emit(Unit) }.collectLatest {
                _items.value = when (kind) {
                    CollectionKind.LARGE -> container.index.largerThan(LARGE_FILE_BYTES)
                    CollectionKind.RECENT -> container.index.recent(200)
                    else -> container.index.byCategory(kind.category!!)
                }
            }
        }
    }

    override fun removeFromList(paths: Set<String>) = _items.update { items -> items?.filterNot { it.path in paths } }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CollectionScreen(
    kind: CollectionKind,
    settings: Settings,
    onOpen: (FileItem, List<FileItem>) -> Unit,
    onBack: () -> Unit,
) {
    val viewModel = appViewModel { container, _ -> CollectionViewModel(container, kind) }
    val loaded by viewModel.items.collectAsStateWithLifecycle()
    val selection by viewModel.selection.collectAsStateWithLifecycle()
    val actions = rememberFileActions()
    // Large and recent files are only useful in their natural order.
    val order = when (kind) {
        CollectionKind.LARGE -> SortOrder(SortField.SIZE, ascending = false)
        CollectionKind.RECENT -> SortOrder(SortField.DATE, ascending = false)
        else -> settings.sort
    }
    val items = remember(loaded, order) { loaded?.sortedWith(order.comparator()) }
    val selected = remember(items, selection) { items.orEmpty().filter { it.path in selection } }
    BackHandler(selected.isNotEmpty()) { viewModel.clearSelection() }

    Scaffold(
        topBar = {
            if (selected.isNotEmpty()) {
                SelectionTopBar(selected, viewModel::clearSelection, { viewModel.select(items.orEmpty()) }, viewModel::trash, actions::showMenu)
            } else {
                TopAppBar(
                    title = { Text(stringResource(kind.title)) },
                    navigationIcon = { BackButton(onBack) },
                    actions = { ViewOptions(settings) },
                )
            }
        },
    ) { padding ->
        when {
            items == null -> LoadingBox(Modifier.padding(padding))
            items.isEmpty() -> EmptyState(Icons.Rounded.Inbox, stringResource(R.string.empty_collection), Modifier.padding(padding))
            else -> FileCollection(
                items, settings.gridView || kind == CollectionKind.IMAGES, selection,
                onOpen = { onOpen(it, items) },
                onToggle = viewModel::toggle,
                onMore = { actions.showMenu(listOf(it)) },
                onDelete = { viewModel.trash(listOf(it)) },
                contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + 16.dp),
            )
        }
    }
    FileActionDialogs(actions, viewModel::trash, viewModel::clearSelection)
}
