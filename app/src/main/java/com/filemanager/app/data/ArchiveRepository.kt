package com.filemanager.app.data

import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

data class ArchiveEntry(val path: String, val isDirectory: Boolean, val size: Long)

class ArchiveRepository(private val io: CoroutineDispatcher = Dispatchers.IO) {

    suspend fun list(archive: String): List<ArchiveEntry> = withContext(io) {
        ZipFile(archive).use { zip ->
            zip.entries().asSequence()
                .map { ArchiveEntry(it.name, it.isDirectory, it.size.coerceAtLeast(0)) }
                .sortedBy { it.path.lowercase() }
                .toList()
        }
    }

    /** Extracts into a new folder next to the archive and returns that folder. */
    suspend fun extract(archive: String, onProgress: ProgressListener): File = withContext(io) {
        val source = File(archive)
        val output = FileNames.unique(source.parentFile!!, source.nameWithoutExtension)
        try {
            ZipFile(source).use { zip ->
                val entries = zip.entries().toList()
                val total = entries.sumOf { it.size.coerceAtLeast(0) }
                if (total > source.parentFile!!.usableSpace) throw FileOperationException(FileError.NO_SPACE)
                val progress = CopyProgress(total, onProgress)
                if (!output.mkdirs()) throw IOException("Cannot create ${output.path}")
                for (entry in entries) {
                    val target = File(output, entry.name)
                    // Reject "../" entries that would write outside the output folder.
                    if (!target.isInside(output)) throw IOException("Unsafe entry ${entry.name}")
                    if (entry.isDirectory) {
                        target.mkdirs()
                        continue
                    }
                    target.parentFile?.mkdirs()
                    zip.getInputStream(entry).use { input ->
                        target.outputStream().use { out ->
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                coroutineContext.ensureActive()
                                val read = input.read(buffer)
                                if (read < 0) break
                                out.write(buffer, 0, read)
                                progress.add(read)
                            }
                        }
                    }
                }
            }
            output
        } catch (e: Exception) {
            output.deleteRecursively()
            throw e
        }
    }

    suspend fun compress(sources: List<String>, onProgress: ProgressListener): File = withContext(io) {
        val files = sources.map(::File)
        val parent = files.first().parentFile!!
        val baseName = if (files.size == 1) files.first().nameWithoutExtension.ifEmpty { "Archive" } else "Archive"
        val output = FileNames.unique(parent, "$baseName.zip")
        val progress = CopyProgress(files.sumOf { f -> f.walkTopDown().filter(File::isFile).sumOf(File::length) }, onProgress)
        try {
            val usedNames = mutableSetOf<String>()
            ZipOutputStream(output.outputStream().buffered()).use { zip ->
                for (root in files) {
                    // Files picked from different folders may share a name.
                    var rootName = root.name
                    var index = 1
                    while (!usedNames.add(rootName)) rootName = "${index++}_${root.name}"
                    for (file in root.walkTopDown()) {
                        coroutineContext.ensureActive()
                        val relative = file.relativeTo(root).invariantSeparatorsPath
                        val name = if (relative.isEmpty()) rootName else "$rootName/$relative"
                        zip.putNextEntry(ZipEntry(if (file.isDirectory) "$name/" else name))
                        if (file.isFile) {
                            file.inputStream().use { input ->
                                val buffer = ByteArray(64 * 1024)
                                while (true) {
                                    coroutineContext.ensureActive()
                                    val read = input.read(buffer)
                                    if (read < 0) break
                                    zip.write(buffer, 0, read)
                                    progress.add(read)
                                }
                            }
                        }
                        zip.closeEntry()
                    }
                }
            }
            output
        } catch (e: Exception) {
            output.delete()
            throw e
        }
    }
}
