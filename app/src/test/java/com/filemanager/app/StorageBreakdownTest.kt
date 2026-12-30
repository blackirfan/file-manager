package com.filemanager.app

import com.filemanager.app.domain.CategoryStats
import com.filemanager.app.domain.FileCategory
import com.filemanager.app.domain.StorageBreakdown
import com.filemanager.app.domain.StorageType
import org.junit.Assert.assertEquals
import org.junit.Test

class StorageBreakdownTest {
    private val stats = mapOf(
        FileCategory.IMAGE to CategoryStats(10, 200),
        FileCategory.VIDEO to CategoryStats(2, 500),
        FileCategory.OTHER to CategoryStats(3, 50),
    )

    @Test fun `shares add up to the used space`() {
        val shares = StorageBreakdown.of(1_000, stats, installedAppBytes = 150)
        assertEquals(1_000L, shares.sumOf { it.bytes })
        assertEquals(100L, shares.single { it.type == StorageType.Rest }.bytes)
    }

    @Test fun `ranks by size with the rest last`() {
        val ranked = StorageBreakdown.ranked(StorageBreakdown.of(5_000, stats, installedAppBytes = null))
        assertEquals(
            listOf(
                StorageType.Files(FileCategory.VIDEO), StorageType.Files(FileCategory.IMAGE),
                StorageType.Files(FileCategory.OTHER), StorageType.Rest,
            ),
            ranked.map { it.type },
        )
    }

    @Test fun `app size never exceeds the space that is left`() {
        val shares = StorageBreakdown.of(800, stats, installedAppBytes = 9_999)
        assertEquals(50L, shares.single { it.type == StorageType.InstalledApps }.bytes)
        assertEquals(800L, shares.sumOf { it.bytes })
    }
}
