package com.filemanager.app.ui.common

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.filemanager.app.R
import com.filemanager.app.domain.FileItem

/** The file list used by every screen: list or grid, multi-select, and swipe left to delete. */
@Composable
fun FileCollection(
    items: List<FileItem>,
    grid: Boolean,
    selection: Set<String>,
    onOpen: (FileItem) -> Unit,
    onToggle: (FileItem) -> Unit,
    onMore: (FileItem) -> Unit,
    onDelete: (FileItem) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    listState: LazyListState = rememberLazyListState(),
    gridState: LazyGridState = rememberLazyGridState(),
) {
    val haptics = LocalHapticFeedback.current
    val selecting = selection.isNotEmpty()
    val onClick: (FileItem) -> Unit = { if (selecting) onToggle(it) else onOpen(it) }
    val onLongClick: (FileItem) -> Unit = {
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        onToggle(it)
    }
    if (grid) {
        LazyVerticalGrid(
            GridCells.Adaptive(108.dp), modifier.fillMaxSize(), gridState,
            contentPadding = PaddingValues(12.dp, contentPadding.calculateTopPadding() + 4.dp, 12.dp, contentPadding.calculateBottomPadding() + 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(items, key = { it.path }) { item ->
                FileGridCell(item, item.path in selection, { onClick(item) }, { onLongClick(item) }, Modifier.animateItem())
            }
        }
    } else {
        LazyColumn(modifier.fillMaxSize(), listState, contentPadding) {
            items(items, key = { it.path }) { item ->
                SwipeToDelete(enabled = !selecting, onDelete = { onDelete(item) }, Modifier.animateItem()) {
                    FileRow(item, item.path in selection, { onClick(item) }, { onLongClick(item) }) {
                        if (!selecting) {
                            IconButton({ onMore(item) }) {
                                Icon(Icons.Rounded.MoreVert, stringResource(R.string.more), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SwipeToDelete(enabled: Boolean, onDelete: () -> Unit, modifier: Modifier, content: @Composable () -> Unit) {
    val currentOnDelete by rememberUpdatedState(onDelete)
    val haptics = LocalHapticFeedback.current
    // Returning false keeps the row's own state unswiped, so it reappears correctly after Undo.
    @Suppress("DEPRECATION")
    val state = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            if (value == SwipeToDismissBoxValue.EndToStart) {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                currentOnDelete()
            }
            false
        },
        positionalThreshold = { it * 0.45f },
    )
    SwipeToDismissBox(
        state = state,
        modifier = modifier,
        enableDismissFromStartToEnd = false,
        gesturesEnabled = enabled,
        backgroundContent = {
            val color by animateColorAsState(
                if (state.targetValue == SwipeToDismissBoxValue.EndToStart) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.errorContainer,
                label = "swipe",
            )
            if (state.dismissDirection == SwipeToDismissBoxValue.EndToStart) {
                Box(Modifier.fillMaxSize().background(color).padding(horizontal = 28.dp), Alignment.CenterEnd) {
                    val armed = state.targetValue == SwipeToDismissBoxValue.EndToStart
                    Icon(
                        Icons.Rounded.Delete, null,
                        tint = if (armed) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
            }
        },
    ) { content() }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FileRow(
    item: FileItem,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String = item.summary(),
    trailing: @Composable () -> Unit = {},
) {
    val background by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface, label = "row",
    )
    Row(
        modifier.fillMaxWidth().background(background)
            .combinedClickable(onLongClick = onLongClick, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            FileThumbnail(item, Modifier.size(48.dp))
            SelectionBadge(selected, Modifier.align(Alignment.BottomEnd))
        }
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(item.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
            Text(
                subtitle, style = MaterialTheme.typography.bodySmall, maxLines = 1,
                overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        trailing()
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileGridCell(item: FileItem, selected: Boolean, onClick: () -> Unit, onLongClick: () -> Unit, modifier: Modifier) {
    val background by animateColorAsState(if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent, label = "cell")
    Column(
        modifier.clip(MaterialTheme.shapes.medium).background(background)
            .combinedClickable(onLongClick = onLongClick, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box {
            FileThumbnail(item, Modifier.fillMaxWidth().aspectRatio(1f), large = true)
            SelectionBadge(selected, Modifier.align(Alignment.TopEnd).padding(4.dp))
        }
        Text(
            item.name, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall,
            maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun SelectionBadge(visible: Boolean, modifier: Modifier) {
    AnimatedVisibility(visible, modifier, enter = scaleIn(), exit = scaleOut()) {
        Icon(
            Icons.Rounded.CheckCircle, null,
            Modifier.background(MaterialTheme.colorScheme.surface, CircleShape).size(22.dp),
            MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
fun FileItem.summary(): String {
    val context = LocalContext.current
    val first = when {
        !isDirectory -> context.formatSize(size)
        childCount != null -> pluralStringResource(R.plurals.items, childCount, childCount)
        else -> stringResource(R.string.detail_folder)
    }
    return "$first  ·  ${context.formatDate(lastModified)}"
}
