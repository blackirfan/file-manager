package com.filemanager.app.data

import com.filemanager.app.domain.BatchResult
import com.filemanager.app.domain.FileItem
import com.filemanager.app.domain.SortOrder
import java.io.File
import java.io.IOException
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext

enum class FileError { NOT_READABLE, INVALID_NAME, ALREADY_EXISTS, NO_SPACE, INTO_ITSELF, FAILED }

class FileOperationException(val error: FileError) : IOException(error.name)

/** Reports bytes copied so far and the total. */
typealias ProgressListener = (done: Long, total: Long) -> Unit

/** Direct file system access. All functions are main-safe. */
class FileRepository(private val io: CoroutineDispatcher = Dispatchers.IO) {

    suspend fun list(directory: String, showHidden: Boolean, order: SortOrder): List<FileItem> = withContext(io) {
        val children = File(directory).listFiles() ?: throw FileOperationException(FileError.NOT_READABLE)
        children.asSequence()
            .filter { showHidden || !it.name.startsWith('.') }
            .map { FileItem.from(it, countChildren = true, countHidden = showHidden) }
            .sortedWith(order.comparator())
            .toList()
    }

    suspend fun find(path: String): FileItem? = withContext(io) {
        File(path).takeIf(File::exists)?.let { FileItem.from(it, countChildren = true) }
    }

    /** Total size and file count of a file or folder tree. */
    suspend fun measure(path: String): Pair<Long, Int> = withContext(io) {
        var bytes = 0L
        var count = 0
        for (file in File(path).walkTopDown()) {
            coroutineContext.ensureActive()
            if (file.isFile) {
                bytes += file.length()
                count++
            }
        }
        bytes to count
    }

    suspend fun createFolder(parent: String, name: String): File = withContext(io) {
        val trimmed = name.trim()
        if (!FileNames.isValid(trimmed)) throw FileOperationException(FileError.INVALID_NAME)
        val target = File(parent, trimmed)
        if (target.exists()) throw FileOperationException(FileError.ALREADY_EXISTS)
        if (!target.mkdir()) throw FileOperationException(FileError.FAILED)
        target
    }

    suspend fun rename(path: String, newName: String): File = withContext(io) {
        val trimmed = newName.trim()
        if (!FileNames.isValid(trimmed)) throw FileOperationException(FileError.INVALID_NAME)
        val source = File(path)
        val target = File(source.parentFile, trimmed)
        // Shared storage is case-insensitive, so "a.txt" -> "A.txt" looks like a conflict but is not.
        val onlyCaseChanged = source.name.equals(trimmed, ignoreCase = true)
        if (target.exists() && !onlyCaseChanged) throw FileOperationException(FileError.ALREADY_EXISTS)
        if (!source.renameTo(target)) throw FileOperationException(FileError.FAILED)
        target
    }

    suspend fun copy(sources: List<String>, destination: String, onProgress: ProgressListener): BatchResult<String> =
        transfer(sources, destination, move = false, onProgress)

    suspend fun move(sources: List<String>, destination: String, onProgress: ProgressListener): BatchResult<String> =
        transfer(sources, destination, move = true, onProgress)

    private suspend fun transfer(
        sources: List<String>,
        destination: String,
        move: Boolean,
        onProgress: ProgressListener,
    ): BatchResult<String> = withContext(io) {
        val target = File(destination)
        val files = sources.map(::File)
        if (files.any { it.isDirectory && target.isInside(it) }) throw FileOperationException(FileError.INTO_ITSELF)

        val done = mutableListOf<String>()
        val failed = mutableListOf<String>()
        val toCopy = mutableListOf<File>()
        for (file in files) {
            when {
                !move -> toCopy += file
                file.parentFile?.canonicalPath == target.canonicalPath -> done += file.path
                else -> {
                    // A rename is instant on the same volume; otherwise fall back to copy + delete.
                    val moved = FileNames.unique(target, file.name)
                    if (file.renameTo(moved)) done += moved.path else toCopy += file
                }
            }
        }

        val total = toCopy.sumOf { root -> root.walkTopDown().filter(File::isFile).sumOf(File::length) }
        if (total > target.usableSpace) throw FileOperationException(FileError.NO_SPACE)
        val progress = CopyProgress(total, onProgress)
        for (file in toCopy) {
            val output = FileNames.unique(target, file.name)
            try {
                copyTree(file, output, progress)
                if (move && !file.deleteRecursively()) failed += file.path else done += output.path
            } catch (e: CancellationException) {
                output.deleteRecursively()
                throw e
            } catch (_: IOException) {
                output.deleteRecursively()
                failed += file.path
            }
        }
        BatchResult(done, failed)
    }

    suspend fun deletePermanently(paths: List<String>): BatchResult<String> = withContext(io) {
        val (done, failed) = paths.partition { path ->
            coroutineContext.ensureActive()
            val file = File(path)
            !file.exists() || file.deleteRecursively()
        }
        BatchResult(done, failed)
    }

    /** Emits growing result lists while walking [roots]. */
    fun search(roots: List<String>, query: String, showHidden: Boolean, limit: Int = 500): Flow<List<FileItem>> = flow {
        val results = mutableListOf<FileItem>()
        var lastEmit = System.currentTimeMillis()
        val matches = roots.asSequence().flatMap { root ->
            File(root).walkTopDown().onEnter { dir ->
                dir.path == root || (dir.name != TrashRepository.DIRECTORY && (showHidden || !dir.name.startsWith('.')))
            }.filter { it.path != root }
        }
        for (file in matches) {
            coroutineContext.ensureActive()
            if (!showHidden && file.name.startsWith('.')) continue
            if (file.name == TrashRepository.DIRECTORY) continue
            if (file.name.contains(query, ignoreCase = true)) {
                results += FileItem.from(file)
                if (results.size >= limit) break
            }
            if (System.currentTimeMillis() - lastEmit > 250) {
                emit(results.toList())
                lastEmit = System.currentTimeMillis()
            }
        }
        emit(results.toList())
    }.flowOn(io)
}

internal fun File.isInside(ancestor: File): Boolean {
    val root = ancestor.canonicalFile
    return generateSequence(canonicalFile) { it.parentFile }.any { it == root }
}

internal class CopyProgress(private val total: Long, private val listener: ProgressListener) {
    private var done = 0L
    private var lastReport = 0L

    fun add(bytes: Int) {
        done += bytes
        val now = System.currentTimeMillis()
        if (now - lastReport > 80 || done >= total) {
            lastReport = now
            listener(done, total)
        }
    }
}

/** Copies a file or folder tree, checking for cancellation between chunks. */
internal suspend fun copyTree(source: File, target: File, progress: CopyProgress? = null) {
    coroutineContext.ensureActive()
    if (source.isDirectory) {
        if (!target.isDirectory && !target.mkdirs()) throw IOException("Cannot create ${target.path}")
        val children = source.listFiles() ?: throw IOException("Cannot read ${source.path}")
        children.forEach { copyTree(it, File(target, it.name), progress) }
    } else {
        source.inputStream().use { input ->
            target.outputStream().use { output ->
                val buffer = ByteArray(256 * 1024)
                while (true) {
                    coroutineContext.ensureActive()
                    val read = input.read(buffer)
                    if (read < 0) break
                    output.write(buffer, 0, read)
                    progress?.add(read)
                }
            }
        }
    }
    target.setLastModified(source.lastModified())
}
