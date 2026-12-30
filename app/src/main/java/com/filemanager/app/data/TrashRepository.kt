package com.filemanager.app.data

import com.filemanager.app.domain.BatchResult
import com.filemanager.app.domain.FileItem
import com.filemanager.app.domain.TrashEntry
import java.io.File
import java.io.IOException
import java.util.Properties
import java.util.UUID
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * Recycle bin.
 *
 * Every volume has its own hidden trash folder, so deleting is a rename and takes no time, however large
 * the file is. Layout: `<volume>/.FileManagerTrash/<id>/info.properties` and `…/<id>/item/<original name>`.
 */
class TrashRepository(
    private val volumeRoots: () -> List<String>,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val now: () -> Long = System::currentTimeMillis,
) {
    suspend fun list(): List<TrashEntry> = withContext(io) {
        volumeRoots().flatMap { root ->
            File(root, DIRECTORY).listFiles(File::isDirectory).orEmpty().mapNotNull { readEntry(root, it) }
        }.sortedByDescending(TrashEntry::deletedAt)
    }

    // Not cancellable: stopping halfway would leave a file in neither place.
    suspend fun moveToTrash(paths: List<String>): BatchResult<TrashEntry> = withContext(io + NonCancellable) {
        val done = mutableListOf<TrashEntry>()
        val failed = mutableListOf<String>()
        for (path in paths) {
            val entry = runCatching { trashOne(File(path)) }.getOrNull()
            if (entry != null) done += entry else failed += path
        }
        BatchResult(done, failed)
    }

    private suspend fun trashOne(source: File): TrashEntry {
        val root = volumeRoots().filter { source.path.startsWith("$it/") || source.path.startsWith(it + File.separator) }
            .maxByOrNull(String::length) ?: throw IOException("No volume for ${source.path}")
        val trash = File(root, DIRECTORY)
        if (!trash.isDirectory && !trash.mkdirs()) throw IOException("Cannot create trash")
        File(trash, ".nomedia").createNewFile()

        val entryDir = File(trash, UUID.randomUUID().toString())
        val target = File(File(entryDir, ITEM), source.name)
        try {
            if (!target.parentFile!!.mkdirs()) throw IOException("Cannot create trash entry")
            val deletedAt = now()
            File(entryDir, INFO).outputStream().use { out ->
                Properties().apply {
                    setProperty(KEY_PATH, source.path)
                    setProperty(KEY_DELETED_AT, deletedAt.toString())
                }.store(out, null)
            }
            relocate(source, target)
            return TrashEntry(entryDir.name, entryDir.path, FileItem.from(target, countChildren = true), source.path, deletedAt)
        } catch (e: IOException) {
            // Only discard the entry while the original is untouched.
            if (source.exists() && !target.exists()) entryDir.deleteRecursively()
            throw e
        }
    }

    /** Puts entries back where they came from. Returns the restored paths. */
    suspend fun restore(entries: List<TrashEntry>): BatchResult<String> = withContext(io + NonCancellable) {
        val done = mutableListOf<String>()
        val failed = mutableListOf<String>()
        for (entry in entries) {
            val restored = runCatching {
                val original = File(entry.originalPath)
                val parent = original.parentFile ?: throw IOException("No parent")
                if (!parent.isDirectory && !parent.mkdirs()) throw IOException("Cannot recreate folder")
                val target = FileNames.unique(parent, original.name)
                relocate(File(entry.item.path), target)
                File(entry.entryDir).deleteRecursively()
                target.path
            }.getOrNull()
            if (restored != null) done += restored else failed += entry.item.path
        }
        BatchResult(done, failed)
    }

    suspend fun deleteForever(entries: List<TrashEntry>): BatchResult<String> = withContext(io) {
        val (done, failed) = entries.partition { File(it.entryDir).deleteRecursively() }
        BatchResult(done.map { it.item.path }, failed.map { it.item.path })
    }

    suspend fun deleteExpired() {
        val limit = now() - RETENTION_DAYS * DAY_MILLIS
        deleteForever(list().filter { it.deletedAt < limit })
    }

    private fun readEntry(root: String, entryDir: File): TrashEntry? {
        val content = File(entryDir, ITEM).listFiles()?.firstOrNull() ?: return null
        val info = Properties()
        runCatching { File(entryDir, INFO).inputStream().use(info::load) }
        return TrashEntry(
            id = entryDir.name,
            entryDir = entryDir.path,
            item = FileItem.from(content, countChildren = true),
            // If the info file is damaged the file stays visible and is restored to the volume root.
            originalPath = info.getProperty(KEY_PATH) ?: File(root, content.name).path,
            deletedAt = info.getProperty(KEY_DELETED_AT)?.toLongOrNull() ?: entryDir.lastModified(),
        )
    }

    private suspend fun relocate(source: File, target: File) {
        if (source.renameTo(target)) return
        try {
            copyTree(source, target)
        } catch (e: IOException) {
            target.deleteRecursively()
            throw e
        }
        if (!source.deleteRecursively()) throw IOException("Cannot remove ${source.path}")
    }

    companion object {
        const val DIRECTORY = ".FileManagerTrash"
        const val RETENTION_DAYS = 30
        const val DAY_MILLIS = 86_400_000L
        private const val ITEM = "item"
        private const val INFO = "info.properties"
        private const val KEY_PATH = "originalPath"
        private const val KEY_DELETED_AT = "deletedAt"
    }
}
