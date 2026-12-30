package com.filemanager.app.data

import android.Manifest
import android.app.AppOpsManager
import android.app.usage.StorageStats
import android.app.usage.StorageStatsManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.os.Process
import android.os.StatFs
import android.os.storage.StorageManager
import com.filemanager.app.domain.StorageVolumeInfo
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Storage volumes, permissions and app cache information provided by Android. */
class StorageRepository(private val context: Context) {

    val primaryRoot: String = Environment.getExternalStorageDirectory().path

    /** Internal shared storage first, followed by mounted SD cards and USB drives. */
    fun roots(): List<String> {
        val volumes = context.getExternalFilesDirs(null).filterNotNull()
            .map { it.path.substringBefore("/Android/data") }
        return (listOf(primaryRoot) + volumes).distinct()
    }

    suspend fun volumes(): List<StorageVolumeInfo> = withContext(Dispatchers.IO) {
        roots().mapNotNull { root ->
            runCatching {
                val stat = StatFs(root)
                StorageVolumeInfo(root, root == primaryRoot, stat.totalBytes, stat.availableBytes)
            }.getOrNull()
        }
    }

    /** Volume roots and the system-managed Android folder must never be deleted, moved or renamed. */
    fun isProtected(path: String): Boolean = roots().any { path == it || path == "$it/Android" }

    fun hasFileAccess(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        }

    fun hasUsageAccess(): Boolean {
        val appOps = context.getSystemService(AppOpsManager::class.java)
        @Suppress("DEPRECATION")
        val mode = appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        return mode == AppOpsManager.MODE_ALLOWED
    }

    /** Cache used by all apps, or null if usage access was not granted. */
    suspend fun totalAppCacheBytes(): Long? = appStats()?.cacheBytes

    /** Installed apps including their data and cache, or null if usage access was not granted. */
    suspend fun installedAppBytes(): Long? = appStats()?.let { it.appBytes + it.dataBytes }

    private suspend fun appStats(): StorageStats? = withContext(Dispatchers.IO) {
        if (!hasUsageAccess()) return@withContext null
        runCatching {
            context.getSystemService(StorageStatsManager::class.java)
                .queryStatsForUser(StorageManager.UUID_DEFAULT, Process.myUserHandle())
        }.getOrNull()
    }

    suspend fun ownCacheBytes(): Long = withContext(Dispatchers.IO) {
        ownCacheDirs().sumOf { dir -> dir.walkTopDown().filter(File::isFile).sumOf(File::length) }
    }

    suspend fun clearOwnCache() = withContext(Dispatchers.IO) {
        ownCacheDirs().forEach { dir -> dir.listFiles()?.forEach { it.deleteRecursively() } }
    }

    private fun ownCacheDirs() = listOf(context.cacheDir) + context.externalCacheDirs.filterNotNull()
}
