package com.filemanager.app.ui.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.filemanager.app.AppContainer
import com.filemanager.app.domain.FileItem
import com.filemanager.app.domain.StorageBreakdown
import com.filemanager.app.domain.StorageShare
import com.filemanager.app.domain.StorageVolumeInfo
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class DashboardState(
    val volumes: List<StorageVolumeInfo> = emptyList(),
    val volume: StorageVolumeInfo? = null,
    /** In chart order. */
    val shares: List<StorageShare> = emptyList(),
    val largest: List<FileItem> = emptyList(),
    /** False when usage access is missing, so apps are counted together with the system. */
    val appsKnown: Boolean = false,
) {
    val ranked: List<StorageShare> get() = StorageBreakdown.ranked(shares)
}

class DashboardViewModel(private val container: AppContainer) : ViewModel() {
    private val _state = MutableStateFlow(DashboardState())
    val state = _state.asStateFlow()
    private var selectedRoot = container.storage.primaryRoot
    private var job: Job? = null

    init {
        viewModelScope.launch { container.operations.changes.collect { refresh() } }
    }

    fun select(root: String) {
        selectedRoot = root
        refresh()
    }

    fun refresh() {
        job?.cancel()
        job = viewModelScope.launch {
            val volumes = container.storage.volumes()
            // The selected SD card may have been removed.
            val volume = volumes.firstOrNull { it.root == selectedRoot } ?: volumes.firstOrNull() ?: return@launch
            val apps = if (volume.isPrimary) container.storage.installedAppBytes() else null
            _state.value = DashboardState(
                volumes = volumes,
                volume = volume,
                shares = StorageBreakdown.of(volume.usedBytes, container.index.stats(volume.root), apps),
                largest = container.index.largest(volume.root, 5),
                // SD cards hold no app data worth asking for.
                appsKnown = apps != null || !volume.isPrimary,
            )
        }
    }
}
