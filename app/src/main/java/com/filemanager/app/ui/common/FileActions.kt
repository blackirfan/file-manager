package com.filemanager.app.ui.common

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.filemanager.app.R
import com.filemanager.app.domain.FileItem

/** Holds which action dialog is open. Place [FileActionDialogs] once per screen to display them. */
@Stable
class FileActionsState {
    internal var menuFor by mutableStateOf<List<FileItem>>(emptyList())
    internal var renaming by mutableStateOf<FileItem?>(null)
    internal var details by mutableStateOf<List<FileItem>>(emptyList())
    internal var deleting by mutableStateOf<List<FileItem>>(emptyList())

    fun showMenu(items: List<FileItem>) {
        menuFor = items
    }

    fun showDetails(item: FileItem) {
        details = listOf(item)
    }
}

@Composable
fun rememberFileActions() = remember { FileActionsState() }

/**
 * @param onTrash called with the items to move to the trash, so the screen can remove them at once.
 * @param onActed called after any action was chosen, for example to clear the selection.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FileActionDialogs(state: FileActionsState, onTrash: (List<FileItem>) -> Unit, onActed: () -> Unit = {}) {
    val context = LocalContext.current
    val operations = context.container.operations

    if (state.menuFor.isNotEmpty()) {
        val items = state.menuFor
        val paths = items.map(FileItem::path)
        val single = items.singleOrNull()
        fun close() { state.menuFor = emptyList() }
        ModalBottomSheet(::close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding()) {
                SheetHeader(items)
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                @Composable
                fun Action(icon: ImageVector, label: Int, tint: Color = MaterialTheme.colorScheme.onSurface, finish: Boolean = true, run: () -> Unit) =
                    SheetAction(icon, stringResource(label), tint) { close(); run(); if (finish) onActed() }

                if (single != null && !single.isDirectory) {
                    Action(Icons.AutoMirrored.Rounded.OpenInNew, R.string.open_with) { context.openWithOtherApp(single.path) }
                }
                if (items.none(FileItem::isDirectory)) Action(Icons.Rounded.Share, R.string.share) { context.shareFiles(paths) }
                Action(Icons.Rounded.ContentCopy, R.string.copy) { operations.setClipboard(paths, isMove = false) }
                Action(Icons.AutoMirrored.Rounded.DriveFileMove, R.string.move) { operations.setClipboard(paths, isMove = true) }
                if (single != null) Action(Icons.Rounded.DriveFileRenameOutline, R.string.rename) { state.renaming = single }
                Action(Icons.Rounded.FolderZip, R.string.compress) { operations.compress(paths) }
                Action(Icons.Rounded.Info, R.string.details, finish = false) { state.details = items }
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                Action(Icons.Rounded.Delete, R.string.move_to_trash) { onTrash(items) }
                Action(Icons.Rounded.DeleteForever, R.string.delete_permanently, MaterialTheme.colorScheme.error, finish = false) {
                    state.deleting = items
                }
            }
        }
    }

    state.renaming?.let { item ->
        NameDialog(
            stringResource(R.string.rename), stringResource(R.string.new_name), item.name, stringResource(R.string.rename),
            onDismiss = { state.renaming = null },
        ) { operations.rename(item.path, it) }
    }

    if (state.deleting.isNotEmpty()) {
        val items = state.deleting
        ConfirmDialog(
            pluralStringResource(R.plurals.confirm_delete_title, items.size, items.size),
            stringResource(R.string.confirm_delete_body), stringResource(R.string.delete),
            onDismiss = { state.deleting = emptyList() },
        ) {
            operations.deletePermanently(items.map(FileItem::path))
            onActed()
        }
    }

    if (state.details.isNotEmpty()) DetailsDialog(state.details) { state.details = emptyList() }
}

@Composable
private fun SheetHeader(items: List<FileItem>) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
        FileThumbnail(items.first(), Modifier.size(52.dp))
        Column(Modifier.padding(start = 16.dp)) {
            val single = items.singleOrNull()
            Text(
                single?.name ?: pluralStringResource(R.plurals.selected, items.size, items.size),
                style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            if (single != null) {
                Text(single.summary(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun SheetAction(icon: ImageVector, label: String, tint: Color, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = tint)
        Text(label, Modifier.padding(start = 20.dp), color = tint, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun DetailsDialog(items: List<FileItem>, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val files = context.container.files
    val measured by produceState<Pair<Long, Int>?>(null, items) {
        value = items.map { files.measure(it.path) }.let { all -> all.sumOf { it.first } to all.sumOf { it.second } }
    }
    val single = items.singleOrNull()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.details)) },
        text = {
            SelectionContainer {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (single != null) {
                        DetailRow(R.string.sort_name, single.name)
                        DetailRow(
                            R.string.detail_type,
                            when {
                                single.isDirectory -> stringResource(R.string.detail_folder)
                                single.extension.isEmpty() -> stringResource(R.string.detail_unknown)
                                else -> stringResource(R.string.detail_file, single.extension.uppercase())
                            },
                        )
                    }
                    DetailRow(R.string.detail_size, measured?.let { context.formatSize(it.first) } ?: "…")
                    if (single == null || single.isDirectory) {
                        DetailRow(R.string.detail_contains, measured?.let { pluralStringResource(R.plurals.items, it.second, it.second) } ?: "…")
                    }
                    if (single != null) {
                        DetailRow(R.string.detail_modified, context.formatDate(single.lastModified))
                        DetailRow(R.string.detail_location, single.path.substringBeforeLast('/'))
                    }
                }
            }
        },
        confirmButton = { TextButton(onDismiss) { Text(stringResource(R.string.close)) } },
    )
}

@Composable
private fun DetailRow(label: Int, value: String) {
    Column(Modifier.padding(vertical = 6.dp)) {
        Text(stringResource(label), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyLarge)
    }
}

/** Top bar shown while files are selected. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SelectionTopBar(
    items: List<FileItem>,
    onClose: () -> Unit,
    onSelectAll: () -> Unit,
    onTrash: (List<FileItem>) -> Unit,
    onMore: (List<FileItem>) -> Unit,
) {
    val context = LocalContext.current
    TopAppBar(
        title = { Text(pluralStringResource(R.plurals.selected, items.size, items.size)) },
        navigationIcon = { IconButton(onClose) { Icon(Icons.Rounded.Close, stringResource(R.string.close)) } },
        actions = {
            IconButton(onSelectAll) { Icon(Icons.Rounded.SelectAll, stringResource(R.string.select_all)) }
            if (items.none(FileItem::isDirectory)) {
                IconButton({ context.shareFiles(items.map(FileItem::path)); onClose() }) {
                    Icon(Icons.Rounded.Share, stringResource(R.string.share))
                }
            }
            IconButton({ onTrash(items) }) { Icon(Icons.Rounded.Delete, stringResource(R.string.move_to_trash)) }
            IconButton({ onMore(items) }) { Icon(Icons.Rounded.MoreVert, stringResource(R.string.more)) }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    )
}
