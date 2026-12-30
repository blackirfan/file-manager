package com.filemanager.app.ui.common

import androidx.lifecycle.ViewModel
import com.filemanager.app.AppContainer
import com.filemanager.app.domain.FileItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Selection and deletion behaviour shared by every screen that lists files. */
abstract class FileListViewModel(protected val container: AppContainer) : ViewModel() {
    private val _selection = MutableStateFlow<Set<String>>(emptySet())
    val selection = _selection.asStateFlow()

    fun toggle(item: FileItem) = _selection.update { if (item.path in it) it - item.path else it + item.path }

    fun select(items: List<FileItem>) {
        _selection.value = items.mapTo(mutableSetOf(), FileItem::path)
    }

    fun clearSelection() {
        _selection.value = emptySet()
    }

    /** Removes the rows immediately; if deletion fails they return with the next reload. */
    fun trash(items: List<FileItem>) {
        val paths = items.mapTo(mutableSetOf(), FileItem::path)
        removeFromList(paths)
        clearSelection()
        container.operations.moveToTrash(paths)
    }

    protected abstract fun removeFromList(paths: Set<String>)
}
