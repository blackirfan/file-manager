package com.filemanager.app.ui.cleaner

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.filemanager.app.AppContainer
import com.filemanager.app.domain.JunkGroup
import com.filemanager.app.domain.JunkType
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class CleanerState(
    val scanning: Boolean = true,
    val cleaning: Boolean = false,
    /** Null while usage access is missing. */
    val appCacheBytes: Long? = null,
    val groups: List<JunkGroup> = emptyList(),
    val selected: Set<JunkType> = JunkType.entries.filterTo(mutableSetOf(), JunkType::selectedByDefault),
    val freedBytes: Long? = null,
) {
    val selectedGroups: List<JunkGroup> get() = groups.filter { it.type in selected }
}

class CleanerViewModel(private val container: AppContainer) : ViewModel() {
    private val _state = MutableStateFlow(CleanerState())
    val state = _state.asStateFlow()
    private var scanJob: Job? = null

    fun scan() {
        if (_state.value.cleaning) return
        scanJob?.cancel()
        scanJob = viewModelScope.launch { load() }
    }

    fun toggle(type: JunkType) = _state.update {
        it.copy(selected = if (type in it.selected) it.selected - type else it.selected + type)
    }

    fun clean() {
        val groups = _state.value.selectedGroups
        if (groups.isEmpty() || _state.value.cleaning) return
        scanJob?.cancel()
        _state.update { it.copy(cleaning = true, freedBytes = null) }
        viewModelScope.launch {
            groups.forEach { cleanGroup(it) }
            val before = groups.sumOf(JunkGroup::bytes)
            load()
            val left = _state.value.groups.filter { group -> groups.any { it.type == group.type } }.sumOf(JunkGroup::bytes)
            _state.update { it.copy(cleaning = false, freedBytes = (before - left).coerceAtLeast(0)) }
            container.index.refresh(groups.flatMap(JunkGroup::paths)) {}
        }
    }

    private suspend fun cleanGroup(group: JunkGroup) {
        when (group.type) {
            JunkType.APP_CACHE -> container.storage.clearOwnCache()
            JunkType.TRASH -> container.trash.deleteForever(container.trash.list())
            // File.delete() refuses non-empty folders, so files added since the scan are safe.
            JunkType.EMPTY_FOLDERS -> withContext(Dispatchers.IO) { group.paths.forEach { File(it).delete() } }
            else -> container.files.deletePermanently(group.paths)
        }
    }

    private suspend fun load() {
        _state.update { it.copy(scanning = true) }
        val appCache = container.storage.totalAppCacheBytes()
        val ownCache = JunkGroup(JunkType.APP_CACHE, emptyList(), container.storage.ownCacheBytes())
        val trashPaths = container.trash.list().map { it.item.path }
        val trash = JunkGroup(JunkType.TRASH, trashPaths, trashPaths.sumOf { container.files.measure(it).first })
        val groups = (container.junk.scan(container.storage.roots()) + ownCache + trash)
            .filter { it.bytes > 0 || it.paths.isNotEmpty() }
            .sortedBy { it.type.ordinal }
        _state.update { it.copy(scanning = false, appCacheBytes = appCache, groups = groups) }
    }
}
