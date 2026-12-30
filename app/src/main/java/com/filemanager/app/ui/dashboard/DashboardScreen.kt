package com.filemanager.app.ui.dashboard

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.filemanager.app.R
import com.filemanager.app.domain.FileItem
import com.filemanager.app.domain.StorageShare
import com.filemanager.app.domain.StorageType
import com.filemanager.app.domain.StorageVolumeInfo
import com.filemanager.app.ui.browser.rootLabel
import com.filemanager.app.ui.collection.CollectionKind
import com.filemanager.app.ui.common.BackButton
import com.filemanager.app.ui.common.FileRow
import com.filemanager.app.ui.common.LoadingBox
import com.filemanager.app.ui.common.StorageBar
import com.filemanager.app.ui.common.appViewModel
import com.filemanager.app.ui.common.color
import com.filemanager.app.ui.common.formatSize
import com.filemanager.app.ui.common.icon
import com.filemanager.app.ui.common.label
import com.filemanager.app.ui.common.openUsageAccessSettings

private const val NEARLY_FULL = 0.9f

/** Answers "what is filling my storage?": the biggest type, every type ranked, and the largest files. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    onOpen: (FileItem, List<FileItem>) -> Unit,
    onCollection: (CollectionKind) -> Unit,
    onClean: () -> Unit,
    onBack: () -> Unit,
) {
    val viewModel = appViewModel { container, _ -> DashboardViewModel(container) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LifecycleResumeEffect(Unit) {
        viewModel.refresh()
        onPauseOrDispose {}
    }

    Scaffold(topBar = { TopAppBar({ Text(stringResource(R.string.dashboard)) }, navigationIcon = { BackButton(onBack) }) }) { padding ->
        val volume = state.volume ?: return@Scaffold LoadingBox(Modifier.padding(padding))
        val ranked = state.ranked
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(bottom = 24.dp)) {
            if (state.volumes.size > 1) {
                item {
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(state.volumes, key = { it.root }) {
                            FilterChip(it.root == volume.root, { viewModel.select(it.root) }, { Text(rootLabel(it.root)) })
                        }
                    }
                }
            }
            item { SummaryCard(volume, state.shares, ranked.firstOrNull(), state.appsKnown, onClean) }
            item { SectionHeader(stringResource(R.string.by_type)) }
            val largestShare = ranked.maxOfOrNull(StorageShare::bytes) ?: 1L
            items(ranked, key = { it.type.toString() }) { share ->
                val kind = CollectionKind.entries.firstOrNull { it.category != null && StorageType.Files(it.category) == share.type }
                ShareRow(share, volume.usedBytes, largestShare, state.appsKnown, Modifier.animateItem(), kind?.let { { onCollection(it) } })
            }
            if (!state.appsKnown) {
                item {
                    TextButton({ context.openUsageAccessSettings() }, Modifier.padding(horizontal = 8.dp)) {
                        Text(stringResource(R.string.show_app_size))
                    }
                }
            }
            if (state.largest.isNotEmpty()) {
                item {
                    SectionHeader(stringResource(R.string.largest_files)) {
                        TextButton({ onCollection(CollectionKind.LARGE) }) { Text(stringResource(R.string.over_50_mb)) }
                    }
                }
                items(state.largest, key = { it.path }) { file ->
                    val open = { onOpen(file, state.largest) }
                    FileRow(file, selected = false, onClick = open, onLongClick = open, modifier = Modifier.animateItem())
                }
            }
        }
    }
}

@Composable
private fun SummaryCard(
    volume: StorageVolumeInfo,
    shares: List<StorageShare>,
    top: StorageShare?,
    appsKnown: Boolean,
    onClean: () -> Unit,
) {
    val context = LocalContext.current
    val usedFraction = if (volume.totalBytes > 0) volume.usedBytes.toFloat() / volume.totalBytes else 0f
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainerLow),
        elevation = CardDefaults.cardElevation(1.dp),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (top != null && top.type != StorageType.Rest) {
                // Do not claim first place when apps and the system together use more.
                val isLargest = shares.none { it.bytes > top.bytes }
                Text(
                    stringResource(if (isLargest) R.string.takes_most_space else R.string.largest_file_type), style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TypeIcon(top.type)
                    Column(Modifier.padding(start = 14.dp)) {
                        Text(top.type.label(appsKnown), style = MaterialTheme.typography.headlineMedium)
                        Text(
                            stringResource(R.string.share_of_used, context.formatSize(top.bytes), percent(top.bytes, volume.usedBytes)),
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            StorageBar(shares, volume.totalBytes, Modifier.padding(top = 14.dp, bottom = 4.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    stringResource(R.string.used_amount, context.formatSize(volume.usedBytes), percent(volume.usedBytes, volume.totalBytes)),
                    style = MaterialTheme.typography.labelLarge,
                )
                Text(
                    stringResource(R.string.free_amount, context.formatSize(volume.freeBytes)), style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (usedFraction >= NEARLY_FULL) {
                Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Warning, null, tint = MaterialTheme.colorScheme.error)
                    Text(
                        stringResource(R.string.storage_nearly_full), Modifier.weight(1f).padding(horizontal = 10.dp),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Button(onClean) { Text(stringResource(R.string.clean_card_title)) }
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(text: String, action: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f).padding(vertical = 10.dp), style = MaterialTheme.typography.titleMedium)
        action()
    }
}

private val StorageType.icon: ImageVector
    get() = when (this) {
        is StorageType.Files -> category.icon
        StorageType.InstalledApps -> Icons.Rounded.Apps
        StorageType.Rest -> Icons.Rounded.PhoneAndroid
    }

@Composable
private fun TypeIcon(type: StorageType) {
    Box(Modifier.size(44.dp).background(type.color().copy(alpha = 0.14f), RoundedCornerShape(14.dp)), Alignment.Center) {
        Icon(type.icon, null, tint = type.color())
    }
}

/** One type with its size, share and a bar. Bars are relative to the largest type, so they compare at a glance. */
@Composable
private fun ShareRow(
    share: StorageShare,
    usedBytes: Long,
    largestBytes: Long,
    appsKnown: Boolean,
    modifier: Modifier,
    onClick: (() -> Unit)?,
) {
    val context = LocalContext.current
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val length by animateFloatAsState(if (shown) share.bytes.toFloat() / largestBytes else 0f, tween(600), label = "bar")
    Row(
        modifier.fillMaxWidth().clickable(enabled = onClick != null) { onClick?.invoke() }
            .padding(start = 20.dp, end = 12.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TypeIcon(share.type)
        Column(Modifier.weight(1f).padding(start = 14.dp, end = 4.dp)) {
            Row {
                Text(share.type.label(appsKnown), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                Text(context.formatSize(share.bytes), style = MaterialTheme.typography.titleSmall)
            }
            Box(
                Modifier.padding(vertical = 5.dp).fillMaxWidth(length.coerceIn(0.01f, 1f)).height(8.dp)
                    .background(share.type.color(), RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp)),
            )
            val percent = percent(share.bytes, usedBytes)
            Text(
                share.count?.let { percent + "  ·  " + pluralStringResource(R.plurals.files, it, it) } ?: percent,
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Box(Modifier.size(24.dp)) {
            if (onClick != null) Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun percent(part: Long, whole: Long): String {
    val value = if (whole > 0) part * 100.0 / whole else 0.0
    return if (value > 0 && value < 1) "<1%" else "${Math.round(value)}%"
}
