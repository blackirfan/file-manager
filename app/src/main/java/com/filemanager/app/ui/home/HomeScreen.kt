package com.filemanager.app.ui.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.DataUsage
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.SdCard
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.filemanager.app.AppContainer
import com.filemanager.app.R
import com.filemanager.app.domain.CategoryStats
import com.filemanager.app.domain.FileCategory
import com.filemanager.app.domain.FileItem
import com.filemanager.app.domain.StorageBreakdown
import com.filemanager.app.domain.StorageShare
import com.filemanager.app.domain.StorageType
import com.filemanager.app.domain.StorageVolumeInfo
import com.filemanager.app.ui.browser.rootLabel
import com.filemanager.app.ui.collection.CollectionKind
import com.filemanager.app.ui.common.FileThumbnail
import com.filemanager.app.ui.common.appViewModel
import com.filemanager.app.ui.common.color
import com.filemanager.app.ui.common.formatSize
import com.filemanager.app.ui.common.icon
import com.filemanager.app.ui.common.label
import com.filemanager.app.ui.theme.color
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class HomeState(
    val volumes: List<StorageVolumeInfo> = emptyList(),
    val stats: Map<FileCategory, CategoryStats> = emptyMap(),
    /** What fills the internal storage, without SD cards. */
    val shares: List<StorageShare> = emptyList(),
    val recent: List<FileItem> = emptyList(),
    val downloads: String = "",
)

class HomeViewModel(private val container: AppContainer) : ViewModel() {
    private val _state = MutableStateFlow(HomeState(downloads = container.storage.primaryRoot + "/Download"))
    val state = _state.asStateFlow()
    private var job: Job? = null

    init {
        viewModelScope.launch { container.operations.changes.collect { refresh() } }
    }

    fun refresh() {
        job?.cancel()
        job = viewModelScope.launch {
            val volumes = container.storage.volumes()
            _state.value = _state.value.copy(volumes = volumes)
            val shares = volumes.firstOrNull()?.let { StorageBreakdown.of(it.usedBytes, container.index.stats(it.root), null) }.orEmpty()
            _state.value = _state.value.copy(stats = container.index.stats(), shares = shares, recent = container.index.recent(12))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onOpen: (FileItem, List<FileItem>) -> Unit,
    onBrowse: (String) -> Unit,
    onCollection: (CollectionKind) -> Unit,
    onSearch: () -> Unit,
    onSettings: () -> Unit,
    onClean: () -> Unit,
    onDashboard: () -> Unit,
) {
    val viewModel = appViewModel { container, _ -> HomeViewModel(container) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(Unit) {
        viewModel.refresh()
        onPauseOrDispose {}
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name)) },
                actions = {
                    IconButton(onSearch) { Icon(Icons.Rounded.Search, stringResource(R.string.search)) }
                    IconButton(onSettings) { Icon(Icons.Rounded.Settings, stringResource(R.string.settings)) }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            state.volumes.firstOrNull()?.let { volume ->
                item { StorageOverview(volume, state.shares, Modifier.padding(horizontal = 16.dp), onDashboard) }
            }
            item { CategoryGrid(state, onBrowse, onCollection) }
            if (state.recent.isNotEmpty()) {
                item { RecentFiles(state.recent, { onOpen(it, state.recent) }) { onCollection(CollectionKind.RECENT) } }
            }
            item {
                ActionCard(
                    Icons.Rounded.CleaningServices, stringResource(R.string.clean_card_title), stringResource(R.string.clean_card_body), onClean,
                )
            }
            items(state.volumes, key = { it.root }) { volume -> VolumeCard(volume) { onBrowse(volume.root) } }
        }
    }
}

@Composable
private fun StorageOverview(
    volume: StorageVolumeInfo,
    shares: List<StorageShare>,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val parts = shares.map { it.bytes to it.type.color() }
    Card(
        onClick, modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainerLow),
        elevation = CardDefaults.cardElevation(1.dp),
    ) {
        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(contentAlignment = Alignment.Center) {
                StorageRing(volume.totalBytes, parts, Modifier.size(132.dp))
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    val percent = if (volume.totalBytes > 0) volume.usedBytes * 100 / volume.totalBytes else 0
                    Text("$percent%", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        stringResource(R.string.storage_used), style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.width(20.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    stringResource(R.string.storage_free, context.formatSize(volume.freeBytes), context.formatSize(volume.totalBytes)),
                    style = MaterialTheme.typography.titleSmall,
                )
                Spacer(Modifier.height(2.dp))
                StorageBreakdown.ranked(shares).filter { it.type != StorageType.Rest }.take(4).forEach {
                    LegendRow(it.type.color(), it.type.label(appsKnown = false), context.formatSize(it.bytes))
                }
                Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.see_whats_full), style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(18.dp), MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

@Composable
private fun LegendRow(color: Color, label: String, value: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).background(color, CircleShape))
        Text(label, Modifier.padding(start = 8.dp).weight(1f), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(value, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun StorageRing(total: Long, parts: List<Pair<Long, Color>>, modifier: Modifier) {
    val reveal = remember { Animatable(0f) }
    LaunchedEffect(Unit) { reveal.animateTo(1f, tween(900)) }
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    Canvas(modifier) {
        val width = 14.dp.toPx()
        val area = Size(size.width - width, size.height - width)
        val origin = Offset(width / 2, width / 2)
        drawArc(track, 0f, 360f, false, origin, area, style = Stroke(width))
        var start = -90f
        parts.forEach { (bytes, color) ->
            val sweep = if (total > 0) 360f * bytes / total * reveal.value else 0f
            // A small gap separates neighbours; slivers would only look like noise.
            if (sweep >= 3f) drawArc(color, start, sweep - 2f, false, origin, area, style = Stroke(width, cap = StrokeCap.Butt))
            start += sweep
        }
    }
}

@Composable
private fun CategoryGrid(state: HomeState, onBrowse: (String) -> Unit, onCollection: (CollectionKind) -> Unit) {
    val categories = CollectionKind.entries.filter { it.category != null }.map { kind ->
        val category = kind.category!!
        Tile(category.icon, stringResource(category.label), state.stats[category]?.count, category.color()) { onCollection(kind) }
    }
    val shortcuts = listOf(
        Tile(Icons.Rounded.Download, stringResource(R.string.downloads), null, MaterialTheme.colorScheme.primary) { onBrowse(state.downloads) },
        Tile(Icons.Rounded.DataUsage, stringResource(R.string.large_files), null, MaterialTheme.colorScheme.tertiary) {
            onCollection(CollectionKind.LARGE)
        },
    )
    Column(Modifier.padding(horizontal = 12.dp)) {
        SectionTitle(stringResource(R.string.categories))
        (categories + shortcuts).chunked(4).forEach { row -> Row { row.forEach { CategoryTile(it, Modifier.weight(1f)) } } }
    }
}

private class Tile(val icon: ImageVector, val label: String, val count: Int?, val tint: Color, val onClick: () -> Unit)

@Composable
private fun CategoryTile(tile: Tile, modifier: Modifier) {
    Column(
        modifier.clip(MaterialTheme.shapes.medium).clickable(onClick = tile.onClick).padding(vertical = 10.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(56.dp).background(tile.tint.copy(alpha = 0.14f), RoundedCornerShape(18.dp)), Alignment.Center) {
            Icon(tile.icon, null, Modifier.size(28.dp), tile.tint)
        }
        Text(tile.label, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        tile.count?.let {
            Text(it.toString(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.padding(horizontal = 6.dp, vertical = 8.dp), style = MaterialTheme.typography.titleMedium)
}

@Composable
private fun RecentFiles(files: List<FileItem>, onOpen: (FileItem) -> Unit, onSeeAll: () -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            SectionTitle(stringResource(R.string.recent_files), Modifier.weight(1f))
            TextButton(onSeeAll) { Text(stringResource(R.string.see_all)) }
        }
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(files, key = { it.path }) { file ->
                Column(Modifier.width(96.dp).clip(MaterialTheme.shapes.small).clickable { onOpen(file) }.animateItem()) {
                    FileThumbnail(file, Modifier.size(96.dp), large = true)
                    Text(
                        file.name, Modifier.padding(4.dp), style = MaterialTheme.typography.labelSmall,
                        maxLines = 1, overflow = TextOverflow.MiddleEllipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun ActionCard(icon: ImageVector, title: String, body: String, onClick: () -> Unit) {
    Card(
        onClick, Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        colors = CardDefaults.cardColors(MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.onTertiaryContainer),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, Modifier.size(28.dp))
            Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(body, style = MaterialTheme.typography.bodySmall)
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null)
        }
    }
}

@Composable
private fun VolumeCard(volume: StorageVolumeInfo, onClick: () -> Unit) {
    val context = LocalContext.current
    Card(
        onClick, Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainerLow),
        elevation = CardDefaults.cardElevation(1.dp),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                if (volume.isPrimary) Icons.Rounded.PhoneAndroid else Icons.Rounded.SdCard, null,
                Modifier.size(28.dp), MaterialTheme.colorScheme.primary,
            )
            Column(Modifier.padding(start = 16.dp)) {
                Text(rootLabel(volume.root), style = MaterialTheme.typography.titleMedium)
                val used = if (volume.totalBytes > 0) volume.usedBytes.toFloat() / volume.totalBytes else 0f
                LinearProgressIndicator({ used }, Modifier.fillMaxWidth().padding(vertical = 8.dp))
                Text(
                    stringResource(R.string.storage_free, context.formatSize(volume.freeBytes), context.formatSize(volume.totalBytes)),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
