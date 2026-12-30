package com.filemanager.app.ui.search

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.filemanager.app.AppContainer
import com.filemanager.app.R
import com.filemanager.app.domain.FileItem
import com.filemanager.app.ui.common.BackButton
import com.filemanager.app.ui.common.EmptyState
import com.filemanager.app.ui.common.FileActionDialogs
import com.filemanager.app.ui.common.FileCollection
import com.filemanager.app.ui.common.FileListViewModel
import com.filemanager.app.ui.common.SelectionTopBar
import com.filemanager.app.ui.common.appViewModel
import com.filemanager.app.ui.common.rememberFileActions
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SearchState(val results: List<FileItem> = emptyList(), val searching: Boolean = false)

class SearchViewModel(container: AppContainer, handle: SavedStateHandle) : FileListViewModel(container) {
    val query = handle.getMutableStateFlow("query", "")
    private val _state = MutableStateFlow(SearchState())
    val state = _state.asStateFlow()

    init {
        viewModelScope.launch {
            combine(query, container.operations.changes.onStart { emit(Unit) }) { query, _ -> query.trim() }.collectLatest { text ->
                if (text.isEmpty()) {
                    _state.value = SearchState()
                    return@collectLatest
                }
                _state.update { it.copy(searching = true) }
                delay(250)
                val showHidden = container.settings.settings.first().showHidden
                container.files.search(container.storage.roots(), text, showHidden).collect { _state.value = SearchState(it, true) }
                _state.update { it.copy(searching = false) }
            }
        }
    }

    override fun removeFromList(paths: Set<String>) =
        _state.update { state -> state.copy(results = state.results.filterNot { it.path in paths }) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(onOpen: (FileItem, List<FileItem>) -> Unit, onBack: () -> Unit) {
    val viewModel = appViewModel { container, handle -> SearchViewModel(container, handle) }
    val query by viewModel.query.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val selection by viewModel.selection.collectAsStateWithLifecycle()
    val selected = remember(state.results, selection) { state.results.filter { it.path in selection } }
    val actions = rememberFileActions()
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    var focused by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        // Do not reopen the keyboard when returning from a viewer.
        if (!focused) focus.requestFocus()
        focused = true
    }
    BackHandler(selected.isNotEmpty()) { viewModel.clearSelection() }

    Scaffold(
        topBar = {
            if (selected.isNotEmpty()) {
                SelectionTopBar(selected, viewModel::clearSelection, { viewModel.select(state.results) }, viewModel::trash, actions::showMenu)
            } else {
                TopAppBar(
                    navigationIcon = { BackButton(onBack) },
                    title = {
                        TextField(
                            query, { viewModel.query.value = it },
                            Modifier.fillMaxWidth().focusRequester(focus),
                            placeholder = { Text(stringResource(R.string.search)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            trailingIcon = {
                                if (query.isNotEmpty()) {
                                    IconButton({ viewModel.query.value = "" }) { Icon(Icons.Rounded.Close, stringResource(R.string.close)) }
                                }
                            },
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent,
                            ),
                        )
                    },
                )
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding)) {
            if (state.searching) LinearProgressIndicator(Modifier.fillMaxWidth())
            when {
                query.isBlank() -> EmptyState(Icons.Rounded.Search, stringResource(R.string.search_prompt))
                state.results.isEmpty() ->
                    if (!state.searching) EmptyState(Icons.Rounded.SearchOff, stringResource(R.string.search_empty, query))
                else -> FileCollection(
                    state.results, grid = false, selection,
                    onOpen = { focusManager.clearFocus(); onOpen(it, state.results) },
                    onToggle = { focusManager.clearFocus(); viewModel.toggle(it) },
                    onMore = { focusManager.clearFocus(); actions.showMenu(listOf(it)) },
                    onDelete = { viewModel.trash(listOf(it)) },
                    contentPadding = PaddingValues(bottom = 16.dp),
                )
            }
        }
    }
    FileActionDialogs(actions, viewModel::trash, viewModel::clearSelection)
}
