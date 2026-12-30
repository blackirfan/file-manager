package com.filemanager.app.ui.viewer

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.filemanager.app.R
import com.filemanager.app.domain.FileItem
import com.filemanager.app.domain.ViewerKind
import com.filemanager.app.ui.common.EmptyState
import com.filemanager.app.ui.common.FileActionDialogs
import com.filemanager.app.ui.common.FileActionsState
import com.filemanager.app.ui.common.LoadingBox
import com.filemanager.app.ui.common.container
import com.filemanager.app.ui.common.openWithOtherApp
import com.filemanager.app.ui.common.rememberFileActions
import com.filemanager.app.ui.common.shareFiles
import com.filemanager.app.ui.common.summary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.onStart

private sealed interface FileState {
    data object Loading : FileState
    data object Missing : FileState
    data class Ready(val item: FileItem) : FileState
}

/** Opens any file in the viewer that fits its type. */
@Composable
fun ViewerScreen(path: String, onBack: () -> Unit) {
    val container = LocalContext.current.container
    val state by produceState<FileState>(FileState.Loading, path) {
        container.operations.changes.onStart { emit(Unit) }.collect {
            value = container.files.find(path)?.let { FileState.Ready(it) } ?: FileState.Missing
        }
    }
    // Remember the last known file so the screen does not flash an error while closing after a delete.
    var lastItem by remember(path) { mutableStateOf<FileItem?>(null) }
    (state as? FileState.Ready)?.let { lastItem = it.item }
    val item = lastItem

    if (item == null) {
        ViewerScaffold(path.substringAfterLast('/'), null, onBack) {
            if (state is FileState.Missing) EmptyState(Icons.Rounded.BrokenImage, stringResource(R.string.viewer_missing)) else LoadingBox()
        }
        return
    }
    if (item.viewer == ViewerKind.IMAGE) {
        ImageViewer(path, onBack)
        return
    }
    // Deleted or renamed from within the viewer.
    LaunchedEffect(state is FileState.Missing) { if (state is FileState.Missing) onBack() }

    var forceText by rememberSaveable(path) { mutableStateOf(false) }
    when (if (forceText) ViewerKind.TEXT else item.viewer) {
        ViewerKind.MEDIA -> MediaViewer(item, onBack)
        ViewerKind.PDF -> PdfViewer(item, onBack)
        ViewerKind.WORD -> WordViewer(item, onBack)
        ViewerKind.SPREADSHEET -> SpreadsheetViewer(item, onBack)
        ViewerKind.PRESENTATION -> PresentationViewer(item, onBack)
        ViewerKind.TEXT -> TextViewer(item, onBack)
        ViewerKind.ARCHIVE -> ArchiveViewer(item, onBack)
        ViewerKind.APK -> ApkViewer(item, onBack)
        ViewerKind.IMAGE, ViewerKind.UNSUPPORTED -> ViewerScaffold(item.name, item, onBack) {
            CannotDisplay(item, R.string.viewer_unsupported, R.string.viewer_unsupported_body) {
                TextButton({ forceText = true }) { Text(stringResource(R.string.view_as_text)) }
            }
        }
    }
}

/** Common frame: file name, size and date, share, delete and the full action menu. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ViewerScaffold(
    title: String,
    item: FileItem?,
    onBack: () -> Unit,
    actions: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val menu = rememberFileActions()
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                        if (item != null) {
                            Text(
                                item.summary(), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
                navigationIcon = { com.filemanager.app.ui.common.BackButton(onBack) },
                actions = {
                    // Viewers with their own buttons keep Share in the menu, so the file name stays readable.
                    actions?.invoke(this)
                    if (item != null) FileButtons(item, menu, showShare = actions == null)
                },
            )
        },
    ) { padding -> Box(Modifier.fillMaxSize().padding(padding)) { content() } }
    ViewerDialogs(menu)
}

@Composable
internal fun FileButtons(item: FileItem, menu: FileActionsState, showShare: Boolean = true) {
    val context = LocalContext.current
    if (showShare) {
        IconButton({ context.shareFiles(listOf(item.path)) }) { Icon(Icons.Rounded.Share, stringResource(R.string.share)) }
    }
    IconButton({ context.container.operations.moveToTrash(listOf(item.path)) }) {
        Icon(Icons.Rounded.Delete, stringResource(R.string.move_to_trash))
    }
    IconButton({ menu.showMenu(listOf(item)) }) { Icon(Icons.Rounded.MoreVert, stringResource(R.string.more)) }
}

@Composable
internal fun ViewerDialogs(menu: FileActionsState) {
    val operations = LocalContext.current.container.operations
    FileActionDialogs(menu, onTrash = { items -> operations.moveToTrash(items.map(FileItem::path)) })
}

@Composable
internal fun CannotDisplay(item: FileItem, title: Int, body: Int, extra: @Composable () -> Unit = {}) {
    val context = LocalContext.current
    EmptyState(Icons.Rounded.VisibilityOff, stringResource(title), body = stringResource(body)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Button({ context.openWithOtherApp(item.path) }) { Text(stringResource(R.string.open_with)) }
            extra()
        }
    }
}

/** Loads content in the background and shows a spinner or an error in the meantime. */
@Composable
internal fun <T : Any> LoadContent(item: FileItem, load: suspend () -> T, content: @Composable (T) -> Unit) {
    val result by produceState<Result<T>?>(null, item.path, item.lastModified) {
        value = try {
            Result.success(load())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
    val current = result
    when {
        current == null -> LoadingBox()
        current.isSuccess -> content(current.getOrThrow())
        else -> CannotDisplay(item, R.string.viewer_failed, R.string.viewer_failed_body)
    }
}

@Composable
internal fun Notice(text: String) {
    Surface(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.tertiaryContainer) {
        Text(text, Modifier.padding(horizontal = 16.dp, vertical = 10.dp), style = MaterialTheme.typography.bodySmall)
    }
}
