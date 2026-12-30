package com.filemanager.app.ui.browser

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.filemanager.app.R
import com.filemanager.app.data.Clipboard
import com.filemanager.app.data.Settings
import com.filemanager.app.domain.FileItem
import com.filemanager.app.ui.common.EmptyState
import com.filemanager.app.ui.common.FileActionDialogs
import com.filemanager.app.ui.common.FileCollection
import com.filemanager.app.ui.common.LoadingBox
import com.filemanager.app.ui.common.NameDialog
import com.filemanager.app.ui.common.SelectionTopBar
import com.filemanager.app.ui.common.ViewOptions
import com.filemanager.app.ui.common.appViewModel
import com.filemanager.app.ui.common.container
import com.filemanager.app.ui.common.rememberFileActions

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowserScreen(
    startPath: String?,
    settings: Settings,
    onOpenFile: (FileItem, List<FileItem>) -> Unit,
    onSearch: () -> Unit,
) {
    val viewModel = appViewModel { container, handle -> BrowserViewModel(container, handle, startPath) }
    val operations = LocalContext.current.container.operations
    val state by viewModel.state.collectAsStateWithLifecycle()
    val selection by viewModel.selection.collectAsStateWithLifecycle()
    val clipboard by operations.clipboard.collectAsStateWithLifecycle()
    val actions = rememberFileActions()
    var creatingFolder by rememberSaveable { mutableStateOf(false) }
    val selected = remember(state.items, selection) { state.items.orEmpty().filter { it.path in selection } }

    LifecycleResumeEffect(Unit) {
        viewModel.refresh()
        onPauseOrDispose {}
    }
    BackHandler(viewModel.canGoUp(state.path)) { viewModel.goUp() }
    BackHandler(selected.isNotEmpty()) { viewModel.clearSelection() }

    Scaffold(
        topBar = {
            if (selected.isNotEmpty()) {
                SelectionTopBar(
                    selected, viewModel::clearSelection, { viewModel.select(state.items.orEmpty()) }, viewModel::trash, actions::showMenu,
                )
            } else {
                val root = viewModel.root(state.path)
                TopAppBar(
                    title = {
                        Text(
                            if (state.path == root) rootLabel(root) else state.path.substringAfterLast('/'),
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    },
                    actions = {
                        IconButton(onSearch) { Icon(Icons.Rounded.Search, stringResource(R.string.search)) }
                        ViewOptions(settings)
                    },
                )
            }
        },
        floatingActionButton = {
            if (clipboard == null && selected.isEmpty() && !state.unreadable) {
                FloatingActionButton({ creatingFolder = true }) {
                    Icon(Icons.Rounded.CreateNewFolder, stringResource(R.string.new_folder))
                }
            }
        },
        bottomBar = {
            AnimatedVisibility(clipboard != null, enter = slideInVertically { it }, exit = slideOutVertically { it }) {
                var shown by remember { mutableStateOf(clipboard) }
                if (clipboard != null) shown = clipboard
                shown?.let { PasteBar(it, operations::clearClipboard) { operations.paste(state.path) } }
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding)) {
            Breadcrumbs(state.path, viewModel.root(state.path) ?: state.path, viewModel::open)
            val holder = rememberSaveableStateHolder()
            AnimatedContent(
                targetState = state,
                contentKey = { it.path },
                transitionSpec = {
                    val direction = if (targetState.path.length >= initialState.path.length) 1 else -1
                    (slideInHorizontally { direction * it / 6 } + fadeIn()) togetherWith fadeOut()
                },
                label = "folder",
            ) { folder ->
                // Remembers the scroll position of each folder.
                holder.SaveableStateProvider(folder.path) {
                    val items = folder.items
                    when {
                        items == null -> LoadingBox()
                        folder.unreadable -> EmptyState(Icons.Rounded.FolderOff, stringResource(R.string.error_not_readable))
                        items.isEmpty() -> EmptyState(Icons.Rounded.FolderOpen, stringResource(R.string.empty_folder))
                        else -> FileCollection(
                            items = items,
                            grid = settings.gridView,
                            selection = selection,
                            onOpen = { if (it.isDirectory) viewModel.open(it.path) else onOpenFile(it, items) },
                            onToggle = viewModel::toggle,
                            onMore = { actions.showMenu(listOf(it)) },
                            onDelete = { viewModel.trash(listOf(it)) },
                            contentPadding = PaddingValues(bottom = 88.dp),
                        )
                    }
                }
            }
        }
    }

    FileActionDialogs(actions, viewModel::trash, viewModel::clearSelection)
    if (creatingFolder) {
        NameDialog(
            stringResource(R.string.new_folder), stringResource(R.string.folder_name), "", stringResource(R.string.create),
            onDismiss = { creatingFolder = false },
        ) { operations.createFolder(state.path, it) }
    }
}

@Composable
fun rootLabel(root: String): String =
    if (root == LocalContext.current.container.storage.primaryRoot) stringResource(R.string.internal_storage)
    else stringResource(R.string.sd_card, root.substringAfterLast('/'))

@Composable
private fun Breadcrumbs(path: String, root: String, onOpen: (String) -> Unit) {
    val segments = remember(path, root) {
        path.removePrefix(root).split('/').filter(String::isNotEmpty).runningFold(root) { parent, name -> "$parent/$name" }
    }
    val listState = rememberLazyListState()
    LaunchedEffect(segments) { listState.animateScrollToItem(segments.lastIndex) }
    LazyRow(state = listState, contentPadding = PaddingValues(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        itemsIndexed(segments) { index, segment ->
            val last = index == segments.lastIndex
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (index == 0) rootLabel(root) else segment.substringAfterLast('/'),
                    Modifier.clip(MaterialTheme.shapes.small).clickable(enabled = !last) { onOpen(segment) }
                        .padding(horizontal = 6.dp, vertical = 12.dp),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (last) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!last) Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.outline)
            }
        }
    }
}

@Composable
private fun PasteBar(clipboard: Clipboard, onCancel: () -> Unit, onPaste: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.secondaryContainer) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(if (clipboard.isMove) R.string.move else R.string.copy) + "  ·  " +
                    pluralStringResource(R.plurals.items, clipboard.paths.size, clipboard.paths.size),
                Modifier.weight(1f), style = MaterialTheme.typography.titleSmall,
            )
            TextButton(onCancel) { Text(stringResource(R.string.cancel)) }
            Button(onPaste) { Text(stringResource(R.string.paste_here)) }
        }
    }
}
