package com.filemanager.app.domain

import java.io.File

data class FileItem(
    val path: String,
    val name: String,
    val isDirectory: Boolean,
    val size: Long,
    val lastModified: Long,
    /** Number of direct children; null for files and unreadable folders. */
    val childCount: Int? = null,
) {
    val extension: String get() = if (isDirectory) "" else name.substringAfterLast('.', "").lowercase()
    val category: FileCategory get() = if (isDirectory) FileCategory.FOLDER else FileTypes.categoryOf(extension)
    val viewer: ViewerKind get() = FileTypes.viewerOf(extension)
    val isHidden: Boolean get() = name.startsWith('.')

    companion object {
        fun from(file: File, countChildren: Boolean = false, countHidden: Boolean = true): FileItem {
            val directory = file.isDirectory
            return FileItem(
                path = file.path,
                name = file.name,
                isDirectory = directory,
                size = if (directory) 0 else file.length(),
                lastModified = file.lastModified(),
                childCount = if (directory && countChildren) file.list()?.count { countHidden || !it.startsWith('.') } else null,
            )
        }
    }
}

enum class SortField { NAME, DATE, SIZE, TYPE }

data class SortOrder(val field: SortField = SortField.NAME, val ascending: Boolean = true) {
    /** Folders always come first; ties are broken by name. */
    fun comparator(): Comparator<FileItem> {
        val byName = compareBy(String.CASE_INSENSITIVE_ORDER, FileItem::name)
        val byField: Comparator<FileItem> = when (field) {
            SortField.NAME -> byName
            SortField.DATE -> compareBy(FileItem::lastModified)
            SortField.SIZE -> compareBy(FileItem::size)
            SortField.TYPE -> compareBy(FileItem::extension)
        }
        val directed = if (ascending) byField else byField.reversed()
        return compareByDescending(FileItem::isDirectory).then(directed).then(byName)
    }
}

data class StorageVolumeInfo(
    val root: String,
    val isPrimary: Boolean,
    val totalBytes: Long,
    val freeBytes: Long,
) {
    val usedBytes: Long get() = (totalBytes - freeBytes).coerceAtLeast(0)
}

data class TrashEntry(
    val id: String,
    /** Folder holding this entry inside the volume's trash directory. */
    val entryDir: String,
    val item: FileItem,
    val originalPath: String,
    val deletedAt: Long,
)

/** Outcome of a batch operation. A batch never aborts because one file failed. */
data class BatchResult<T>(val succeeded: List<T>, val failed: List<String>)

enum class JunkType(val selectedByDefault: Boolean) {
    APP_CACHE(true),
    THUMBNAILS(true),
    TEMP_FILES(true),
    EMPTY_FOLDERS(false),
    APK_FILES(false),
    TRASH(false),
}

data class JunkGroup(val type: JunkType, val paths: List<String>, val bytes: Long)
