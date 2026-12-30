package com.filemanager.app.ui.browser

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.filemanager.app.AppContainer
import com.filemanager.app.data.FileOperationException
import com.filemanager.app.domain.FileItem
import com.filemanager.app.ui.common.FileListViewModel
import java.io.File
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class BrowserState(
    val path: String,
    /** Null until the first load has finished. */
    val items: List<FileItem>? = null,
    val unreadable: Boolean = false,
)

class BrowserViewModel(
    container: AppContainer,
    savedState: SavedStateHandle,
    startPath: String?,
) : FileListViewModel(container) {
    val roots: List<String> = container.storage.roots()
    private val start = startPath ?: container.storage.primaryRoot
    private val path = savedState.getMutableStateFlow(KEY_PATH, start)
    private val refresh = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    private val _state = MutableStateFlow(BrowserState(path.value))
    val state = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val options = container.settings.settings.map { it.showHidden to it.sort }.distinctUntilChanged()
            val reloads = merge(refresh, container.operations.changes).onStart { emit(Unit) }
            combine(path, options, reloads) { path, (hidden, sort), _ -> Triple(path, hidden, sort) }
                .collectLatest { (path, hidden, sort) ->
                    // The current folder may have been deleted or renamed; show the nearest one that exists.
                    if (!File(path).exists()) {
                        this@BrowserViewModel.path.value = generateSequence(File(path).parentFile) { it.parentFile }
                            .firstOrNull { it.exists() && root(it.path) != null }?.path ?: container.storage.primaryRoot
                        return@collectLatest
                    }
                    _state.value = try {
                        BrowserState(path, container.files.list(path, hidden, sort))
                    } catch (_: FileOperationException) {
                        BrowserState(path, emptyList(), unreadable = true)
                    }
                }
        }
    }

    fun root(path: String): String? = roots.filter { path == it || path.startsWith("$it/") }.maxByOrNull(String::length)

    fun canGoUp(path: String) = path != start && path !in roots

    fun open(target: String) {
        clearSelection()
        path.value = target
    }

    fun goUp() {
        File(path.value).parent?.let(::open)
    }

    fun refresh() {
        refresh.tryEmit(Unit)
    }

    override fun removeFromList(paths: Set<String>) =
        _state.update { state -> state.copy(items = state.items?.filterNot { it.path in paths }) }

    private companion object {
        // Must differ from the "path" navigation argument, which shares the same SavedStateHandle.
        const val KEY_PATH = "current_folder"
    }
}
