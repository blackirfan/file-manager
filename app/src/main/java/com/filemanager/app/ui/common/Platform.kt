package com.filemanager.app.ui.common

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.net.Uri
import android.provider.Settings
import android.text.format.DateUtils
import android.text.format.Formatter
import android.webkit.MimeTypeMap
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.filemanager.app.AppContainer
import com.filemanager.app.FileManagerApp
import com.filemanager.app.R
import java.io.File

val Context.container: AppContainer get() = (applicationContext as FileManagerApp).container

/** Creates a view model with access to the app's dependencies. */
@Composable
inline fun <reified VM : ViewModel> appViewModel(
    key: String? = null,
    crossinline create: (AppContainer, SavedStateHandle) -> VM,
): VM {
    val container = LocalContext.current.container
    return viewModel(key = key, factory = viewModelFactory { initializer { create(container, createSavedStateHandle()) } })
}

fun Context.formatSize(bytes: Long): String = Formatter.formatShortFileSize(this, bytes)

fun Context.formatDate(millis: Long): String =
    DateUtils.formatDateTime(this, millis, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH)

fun mimeTypeOf(path: String): String =
    MimeTypeMap.getSingleton().getMimeTypeFromExtension(path.substringAfterLast('.', "").lowercase()) ?: "application/octet-stream"

private fun Context.uriFor(path: String): Uri = FileProvider.getUriForFile(this, "$packageName.files", File(path))

fun Context.openWithOtherApp(path: String) {
    val intent = Intent(Intent.ACTION_VIEW)
        .setDataAndType(uriFor(path), mimeTypeOf(path))
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    try {
        // The installer must be started directly; a chooser would hide it.
        startActivity(if (path.endsWith(".apk", true)) intent else Intent.createChooser(intent, null))
    } catch (_: ActivityNotFoundException) {
        container.operations.show(R.string.error_no_app)
    }
}

fun Context.shareFiles(paths: List<String>) {
    if (paths.isEmpty()) return
    val uris = ArrayList(paths.map { uriFor(it) })
    val types = paths.map(::mimeTypeOf).distinct()
    val intent = Intent(if (uris.size == 1) Intent.ACTION_SEND else Intent.ACTION_SEND_MULTIPLE).apply {
        type = types.singleOrNull() ?: types.map { it.substringBefore('/') }.distinct().singleOrNull()?.let { "$it/*" } ?: "*/*"
        if (uris.size == 1) putExtra(Intent.EXTRA_STREAM, uris[0]) else putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        clipData = ClipData.newRawUri(null, uris[0]).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    startActivity(Intent.createChooser(intent, null))
}

fun Context.openUsageAccessSettings() {
    try {
        startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, "package:$packageName".toUri()))
    } catch (_: ActivityNotFoundException) {
        // Some manufacturers only support the general page without a package.
        runCatching { startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
    }
}

class ApkInfo(val label: String, val packageName: String, val version: String, val icon: Drawable?)

fun PackageManager.archiveInfo(path: String): ApkInfo? {
    val info = getPackageArchiveInfo(path, 0) ?: return null
    val app = info.applicationInfo ?: return null
    // Without these the label and icon would be looked up in an installed app instead of the file.
    app.sourceDir = path
    app.publicSourceDir = path
    return ApkInfo(app.loadLabel(this).toString(), info.packageName, info.versionName.orEmpty(), app.loadIcon(this))
}
