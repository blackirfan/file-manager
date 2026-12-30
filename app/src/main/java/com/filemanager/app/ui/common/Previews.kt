package com.filemanager.app.ui.common

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.toBitmap
import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DataSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.key.Keyer
import coil3.request.Options
import com.filemanager.app.domain.FileItem
import java.io.File

/** Image request for files Coil cannot decode itself: the first page of a PDF or the icon of an APK. */
data class FilePreview(val path: String, val lastModified: Long)

class PreviewKeyer : Keyer<FilePreview> {
    override fun key(data: FilePreview, options: Options) = "preview:${data.path}:${data.lastModified}"
}

class PreviewFetcher(private val context: Context, private val data: FilePreview) : Fetcher {
    override suspend fun fetch(): FetchResult? {
        val bitmap = if (data.path.endsWith(".apk", ignoreCase = true)) apkIcon() else pdfPage()
        return bitmap?.let { ImageFetchResult(it.asImage(), isSampled = true, dataSource = DataSource.DISK) }
    }

    private fun pdfPage(): Bitmap? =
        ParcelFileDescriptor.open(File(data.path), ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
            PdfRenderer(descriptor).use { renderer ->
                if (renderer.pageCount == 0) return null
                renderer.openPage(0).use { page ->
                    val height = (WIDTH.toFloat() * page.height / page.width).toInt().coerceIn(1, WIDTH * 3)
                    createBitmap(WIDTH, height).also {
                        it.eraseColor(Color.WHITE)
                        page.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    }
                }
            }
        }

    private fun apkIcon(): Bitmap? = context.packageManager.archiveInfo(data.path)?.icon?.toBitmap(192, 192)

    class Factory : Fetcher.Factory<FilePreview> {
        override fun create(data: FilePreview, options: Options, imageLoader: ImageLoader) =
            PreviewFetcher(options.context, data)
    }

    private companion object {
        const val WIDTH = 320
    }
}

/** What Coil should load as the thumbnail, or null if the file only has a type icon. */
fun FileItem.thumbnailModel(): Any? = when {
    isDirectory -> null
    category == com.filemanager.app.domain.FileCategory.IMAGE || category == com.filemanager.app.domain.FileCategory.VIDEO -> File(path)
    extension == "pdf" || extension == "apk" -> FilePreview(path, lastModified)
    else -> null
}
