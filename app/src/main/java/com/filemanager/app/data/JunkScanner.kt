package com.filemanager.app.data

import com.filemanager.app.domain.JunkGroup
import com.filemanager.app.domain.JunkType
import java.io.File
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Finds removable files. Deliberately conservative: it never reports photos, documents or other user data. */
class JunkScanner(
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val now: () -> Long = System::currentTimeMillis,
) {
    suspend fun scan(roots: List<String>): List<JunkGroup> = withContext(io) {
        val found = mutableMapOf<JunkType, MutableList<File>>()
        for (root in roots.map(::File)) {
            val walk = root.walkTopDown().onEnter { dir ->
                dir.name != TrashRepository.DIRECTORY && !(dir.name == "Android" && dir.parentFile == root)
            }
            for (file in walk) {
                coroutineContext.ensureActive()
                classify(file, root)?.let { found.getOrPut(it) { mutableListOf() } += file }
            }
        }
        found.map { (type, files) -> JunkGroup(type, files.map(File::getPath), files.sumOf { if (it.isFile) it.length() else 0 }) }
    }

    private fun classify(file: File, root: File): JunkType? {
        if (file.isDirectory) {
            // Top-level folders such as Download or Music are kept even when empty.
            val nested = file != root && file.parentFile != root
            return JunkType.EMPTY_FOLDERS.takeIf { nested && file.list()?.isEmpty() == true }
        }
        return when {
            // Dot files here are markers that Android itself maintains.
            file.parentFile?.name == ".thumbnails" && !file.name.startsWith('.') -> JunkType.THUMBNAILS
            // Recent temp files may still be in use by another app.
            file.extension.lowercase() in tempExtensions && now() - file.lastModified() > TrashRepository.DAY_MILLIS ->
                JunkType.TEMP_FILES
            file.extension.equals("apk", ignoreCase = true) -> JunkType.APK_FILES
            else -> null
        }
    }

    private companion object {
        val tempExtensions = setOf("tmp", "temp", "log")
    }
}
