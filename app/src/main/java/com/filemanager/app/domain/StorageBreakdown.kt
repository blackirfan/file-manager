package com.filemanager.app.domain

/** What occupies a storage volume. File categories, plus space that is not made of visible files. */
sealed interface StorageType {
    data class Files(val category: FileCategory) : StorageType

    /** Installed apps and their data. Only known when usage access was granted. */
    data object InstalledApps : StorageType

    /** Used space that nothing else accounts for: the system, hidden files and, without usage access, apps. */
    data object Rest : StorageType
}

/** @property count number of files, or null when the type is not made of countable files. */
data class StorageShare(val type: StorageType, val bytes: Long, val count: Int?)

data class CategoryStats(val count: Int, val bytes: Long)

object StorageBreakdown {
    /** Fixed chart order: neighbouring colours in this order are distinguishable with colour blindness. */
    val chartOrder: List<FileCategory> = listOf(
        FileCategory.DOCUMENT, FileCategory.VIDEO, FileCategory.IMAGE, FileCategory.ARCHIVE, FileCategory.AUDIO, FileCategory.APP,
    )

    /** Splits the used space into shares, in chart order. Empty shares are left out. */
    fun of(usedBytes: Long, stats: Map<FileCategory, CategoryStats>, installedAppBytes: Long?): List<StorageShare> {
        val files = (chartOrder + FileCategory.OTHER).mapNotNull { category ->
            stats[category]?.let { StorageShare(StorageType.Files(category), it.bytes, it.count) }
        }
        val afterFiles = (usedBytes - files.sumOf(StorageShare::bytes)).coerceAtLeast(0)
        // The two figures come from different system services, so never let them exceed the used space.
        val apps = installedAppBytes?.coerceIn(0, afterFiles) ?: 0
        val named = files.filterNot { it.type == StorageType.Files(FileCategory.OTHER) } +
            StorageShare(StorageType.InstalledApps, apps, null) +
            files.filter { it.type == StorageType.Files(FileCategory.OTHER) } +
            StorageShare(StorageType.Rest, afterFiles - apps, null)
        return named.filter { it.bytes > 0 }
    }

    /** Largest first. The unexplained rest always comes last because there is nothing to act on. */
    fun ranked(shares: List<StorageShare>): List<StorageShare> =
        shares.sortedWith(compareBy<StorageShare> { it.type == StorageType.Rest }.thenByDescending(StorageShare::bytes))
}
