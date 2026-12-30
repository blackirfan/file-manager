package com.filemanager.app.ui.viewer

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.filemanager.app.R
import com.filemanager.app.data.document.UnreadableDocumentException
import com.filemanager.app.domain.FileItem
import com.filemanager.app.ui.common.FileThumbnail
import com.filemanager.app.ui.common.archiveInfo
import com.filemanager.app.ui.common.container
import com.filemanager.app.ui.common.formatSize
import com.filemanager.app.ui.common.openWithOtherApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Lists the contents of a ZIP file and extracts it. */
@Composable
internal fun ArchiveViewer(item: FileItem, onBack: () -> Unit) {
    val context = LocalContext.current
    val container = context.container
    ViewerScaffold(item.name, item, onBack) {
        LoadContent(item, { container.archives.list(item.path) }) { entries ->
            Column {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    val files = entries.count { !it.isDirectory }
                    Text(
                        pluralStringResource(R.plurals.items, files, files) + "  ·  " + context.formatSize(entries.sumOf { it.size }),
                        Modifier.weight(1f), style = MaterialTheme.typography.titleSmall,
                    )
                    Button({ container.operations.extract(item.path) }) { Text(stringResource(R.string.extract)) }
                }
                LazyColumn(contentPadding = PaddingValues(bottom = 16.dp)) {
                    items(entries) { entry ->
                        val name = entry.path.trimEnd('/').substringAfterLast('/')
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            // The path does not exist on disk, so this always shows the type icon.
                            FileThumbnail(FileItem("", name, entry.isDirectory, entry.size, 0), Modifier.size(44.dp))
                            Column(Modifier.padding(start = 14.dp)) {
                                Text(name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                                val folder = entry.path.trimEnd('/').substringBeforeLast('/', "")
                                val size = if (entry.isDirectory) "" else context.formatSize(entry.size)
                                Text(
                                    listOf(size, folder).filter(String::isNotEmpty).joinToString("  ·  "),
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1, overflow = TextOverflow.StartEllipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Shows which app an APK contains before it is installed. */
@Composable
internal fun ApkViewer(item: FileItem, onBack: () -> Unit) {
    val context = LocalContext.current
    ViewerScaffold(item.name, item, onBack) {
        LoadContent(
            item,
            { withContext(Dispatchers.IO) { context.packageManager.archiveInfo(item.path) } ?: throw UnreadableDocumentException() },
        ) { apk ->
            Column(
                Modifier.fillMaxSize().padding(32.dp),
                verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                apk.icon?.let { icon ->
                    Image(remember(icon) { icon.toBitmap(256, 256).asImageBitmap() }, null, Modifier.size(104.dp))
                }
                Spacer(Modifier.height(20.dp))
                Text(apk.label, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
                Text(stringResource(R.string.apk_version, apk.version), style = MaterialTheme.typography.bodyLarge)
                Text(apk.packageName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(28.dp))
                Button({ context.openWithOtherApp(item.path) }) { Text(stringResource(R.string.install)) }
            }
        }
    }
}
