package com.filemanager.app.data

import android.content.Context
import android.media.MediaScannerConnection
import android.provider.MediaStore
import com.filemanager.app.domain.CategoryStats
import com.filemanager.app.domain.FileCategory
import com.filemanager.app.domain.FileItem
import com.filemanager.app.domain.FileTypes
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Device-wide file lists, read from Android's media database so that no full scan is needed. */
class MediaIndex(private val context: Context) {

    /** Totals per category, for one volume or for all of them. */
    suspend fun stats(root: String? = null): Map<FileCategory, CategoryStats> = withContext(Dispatchers.IO) {
        val result = mutableMapOf<FileCategory, CategoryStats>()
        query { path, size, _ ->
            if (root != null && !path.startsWith("$root/")) return@query
            val category = FileTypes.categoryOf(path.substringAfterLast('.', ""))
            val current = result[category] ?: CategoryStats(0, 0)
            result[category] = CategoryStats(current.count + 1, current.bytes + size)
        }
        result
    }

    suspend fun byCategory(category: FileCategory): List<FileItem> =
        collect { path, _ -> FileTypes.categoryOf(path.substringAfterLast('.', "")) == category }

    suspend fun largerThan(bytes: Long): List<FileItem> = collect { _, size -> size >= bytes }

    suspend fun largest(root: String, limit: Int): List<FileItem> = withContext(Dispatchers.IO) {
        val candidates = mutableListOf<Pair<String, Long>>()
        query { path, size, _ -> if (path.startsWith("$root/")) candidates += path to size }
        candidates.sortedByDescending { it.second }.asSequence()
            .map { File(it.first) }.filter(File::isFile).take(limit).map { FileItem.from(it) }.toList()
    }

    suspend fun recent(limit: Int): List<FileItem> = withContext(Dispatchers.IO) {
        val candidates = mutableListOf<Pair<String, Long>>()
        query { path, _, modified ->
            if (FileTypes.categoryOf(path.substringAfterLast('.', "")) != FileCategory.OTHER) candidates += path to modified
        }
        candidates.sortedByDescending { it.second }.asSequence()
            .map { File(it.first) }.filter(File::isFile).take(limit).map { FileItem.from(it) }.toList()
    }

    private suspend fun collect(matches: (String, Long) -> Boolean): List<FileItem> = withContext(Dispatchers.IO) {
        val paths = mutableListOf<String>()
        query { path, size, _ -> if (matches(path, size)) paths += path }
        // The index can briefly lag behind the file system, so confirm that each file still exists.
        paths.map(::File).filter(File::isFile).map { FileItem.from(it) }
    }

    private inline fun query(onFile: (path: String, size: Long, modified: Long) -> Unit) {
        val columns = arrayOf(
            MediaStore.Files.FileColumns.DATA,
            MediaStore.Files.FileColumns.SIZE,
            MediaStore.Files.FileColumns.DATE_MODIFIED,
        )
        context.contentResolver.query(MediaStore.Files.getContentUri("external"), columns, null, null, null)?.use { cursor ->
            while (cursor.moveToNext()) {
                val path = cursor.getString(0) ?: continue
                if ("/." in path || cursor.isNull(1)) continue
                onFile(path, cursor.getLong(1), cursor.getLong(2))
            }
        }
    }

    /** Tells Android about files that were added, moved or removed. [onDone] runs when all are processed. */
    fun refresh(paths: List<String>, onDone: () -> Unit) {
        if (paths.isEmpty()) return
        val remaining = java.util.concurrent.atomic.AtomicInteger(paths.size)
        MediaScannerConnection.scanFile(context, paths.toTypedArray(), null) { _, _ ->
            if (remaining.decrementAndGet() == 0) onDone()
        }
    }
}
