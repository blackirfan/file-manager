package com.filemanager.app.ui.common

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.automirrored.rounded.TextSnippet
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Slideshow
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.filemanager.app.R
import com.filemanager.app.domain.FileCategory
import com.filemanager.app.domain.FileItem
import com.filemanager.app.domain.ViewerKind
import com.filemanager.app.ui.theme.color
import com.filemanager.app.ui.theme.pdfColor

@get:StringRes
val FileCategory.label: Int
    get() = when (this) {
        FileCategory.FOLDER -> R.string.detail_folder
        FileCategory.IMAGE -> R.string.category_images
        FileCategory.VIDEO -> R.string.category_videos
        FileCategory.AUDIO -> R.string.category_audio
        FileCategory.DOCUMENT -> R.string.category_documents
        FileCategory.ARCHIVE -> R.string.category_archives
        FileCategory.APP -> R.string.category_apps
        FileCategory.OTHER -> R.string.category_other
    }

val FileCategory.icon: ImageVector
    get() = when (this) {
        FileCategory.FOLDER -> Icons.Rounded.Folder
        FileCategory.IMAGE -> Icons.Rounded.Image
        FileCategory.VIDEO -> Icons.Rounded.Movie
        FileCategory.AUDIO -> Icons.Rounded.MusicNote
        FileCategory.DOCUMENT -> Icons.Rounded.Description
        FileCategory.ARCHIVE -> Icons.Rounded.FolderZip
        FileCategory.APP -> Icons.Rounded.Android
        FileCategory.OTHER -> Icons.AutoMirrored.Rounded.InsertDriveFile
    }

/** More specific than the category icon, so a spreadsheet and a PDF are told apart at a glance. */
private val FileItem.icon: ImageVector
    get() = if (isDirectory) Icons.Rounded.Folder else when (viewer) {
        ViewerKind.PDF -> Icons.Rounded.PictureAsPdf
        ViewerKind.SPREADSHEET -> Icons.Rounded.TableChart
        ViewerKind.PRESENTATION -> Icons.Rounded.Slideshow
        ViewerKind.TEXT -> Icons.AutoMirrored.Rounded.TextSnippet
        else -> category.icon
    }

@Composable
private fun FileItem.tint(): Color = when (viewer.takeUnless { isDirectory }) {
    ViewerKind.PDF -> pdfColor()
    ViewerKind.SPREADSHEET -> FileCategory.APP.color()
    ViewerKind.PRESENTATION -> FileCategory.FOLDER.color()
    else -> category.color()
}

/** Thumbnail if one can be made, otherwise a coloured icon with the file extension. Fills its container. */
@Composable
fun FileThumbnail(item: FileItem, modifier: Modifier = Modifier, large: Boolean = false) {
    val model = remember(item.path, item.lastModified) { item.thumbnailModel() }
    var loaded by remember(model) { mutableStateOf(false) }
    val tint = item.tint()
    Box(
        modifier.clip(MaterialTheme.shapes.small).background(tint.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center,
    ) {
        if (!loaded) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Icon(item.icon, null, Modifier.size(if (large) 44.dp else 24.dp), tint)
                if (!item.isDirectory && item.extension.length in 1..5) {
                    Text(
                        item.extension.uppercase(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = if (large) MaterialTheme.typography.labelLarge else MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                    )
                }
            }
        }
        if (model != null) {
            AsyncImage(
                model = model,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter.takeIf { item.extension == "pdf" } ?: Alignment.Center,
                onSuccess = { loaded = true },
            )
            if (loaded && item.category == FileCategory.VIDEO) {
                Icon(
                    Icons.Rounded.PlayArrow, null,
                    Modifier.background(Color.Black.copy(alpha = 0.55f), CircleShape).padding(2.dp).size(if (large) 28.dp else 18.dp),
                    Color.White,
                )
            }
        }
    }
}
