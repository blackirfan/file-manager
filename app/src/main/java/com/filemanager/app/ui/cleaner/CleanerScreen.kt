package com.filemanager.app.ui.cleaner

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Build
import android.os.storage.StorageManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.HourglassEmpty
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.filemanager.app.R
import com.filemanager.app.domain.JunkGroup
import com.filemanager.app.domain.JunkType
import com.filemanager.app.ui.common.ConfirmDialog
import com.filemanager.app.ui.common.appViewModel
import com.filemanager.app.ui.common.container
import com.filemanager.app.ui.common.formatSize
import com.filemanager.app.ui.common.openUsageAccessSettings

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CleanerScreen(onReviewLarge: () -> Unit) {
    val viewModel = appViewModel { container, _ -> CleanerViewModel(container) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var confirming by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        viewModel.scan()
        onPauseOrDispose {}
    }

    Scaffold(topBar = { TopAppBar({ Text(stringResource(R.string.cleaner_title)) }) }) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { AppCacheCard(state.appCacheBytes) }
            item {
                Text(stringResource(R.string.leftovers), Modifier.padding(start = 4.dp, top = 12.dp), style = MaterialTheme.typography.titleMedium)
                AnimatedVisibility(state.scanning || state.cleaning) {
                    LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
                }
                state.freedBytes?.takeIf { it > 0 }?.let {
                    Row(Modifier.padding(start = 4.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                        Text(
                            stringResource(R.string.clean_done, context.formatSize(it)), Modifier.padding(start = 8.dp),
                            color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall,
                        )
                    }
                }
            }
            if (state.groups.isEmpty() && !state.scanning) {
                item {
                    Column(Modifier.padding(horizontal = 4.dp)) {
                        Text(stringResource(R.string.junk_none), style = MaterialTheme.typography.bodyLarge)
                        Text(
                            stringResource(R.string.junk_none_body), style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            items(state.groups, key = { it.type }) { group ->
                JunkRow(group, group.type in state.selected, Modifier.animateItem()) { viewModel.toggle(group.type) }
            }
            if (state.groups.isNotEmpty()) {
                item {
                    val bytes = state.selectedGroups.sumOf(JunkGroup::bytes)
                    Button(
                        { confirming = true }, Modifier.fillMaxWidth().height(52.dp),
                        enabled = state.selectedGroups.isNotEmpty() && !state.cleaning && !state.scanning,
                    ) {
                        Text(
                            if (bytes > 0) stringResource(R.string.clean_selected, context.formatSize(bytes))
                            else stringResource(R.string.clean_selected_empty),
                        )
                    }
                }
            }
            item { OutlinedButton(onReviewLarge, Modifier.fillMaxWidth().height(52.dp)) { Text(stringResource(R.string.review_large)) } }
        }
    }
    if (confirming) {
        ConfirmDialog(
            stringResource(R.string.clean_confirm_title), stringResource(R.string.confirm_delete_body),
            stringResource(R.string.clean_selected_empty), { confirming = false }, viewModel::clean,
        )
    }
}

/**
 * Android does not let an app silently clear another app's cache. Since Android 11 a file manager may ask
 * the system to do it, which shows a confirmation; on older versions the user has to use Settings.
 */
@Composable
private fun AppCacheCard(cacheBytes: Long?) {
    val context = LocalContext.current
    val operations = context.container.operations
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) operations.show(R.string.app_cache_cleared)
    }
    Card(
        Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer),
    ) {
        Column(Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.CleaningServices, null, Modifier.size(32.dp))
                Column(Modifier.weight(1f).padding(start = 16.dp)) {
                    Text(stringResource(R.string.app_cache_title), style = MaterialTheme.typography.titleMedium)
                    if (cacheBytes != null) Text(context.formatSize(cacheBytes), style = MaterialTheme.typography.headlineMedium)
                }
                if (cacheBytes == null) {
                    TextButton({ context.openUsageAccessSettings() }) { Text(stringResource(R.string.app_cache_grant)) }
                }
            }
            Text(stringResource(R.string.app_cache_body), Modifier.padding(vertical = 12.dp), style = MaterialTheme.typography.bodyMedium)
            Button(
                {
                    try {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            launcher.launch(Intent(StorageManager.ACTION_CLEAR_APP_CACHE))
                        } else {
                            context.startActivity(Intent(Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS))
                            android.widget.Toast.makeText(context, R.string.app_cache_unsupported, android.widget.Toast.LENGTH_LONG).show()
                        }
                    } catch (_: ActivityNotFoundException) {
                        operations.show(R.string.error_failed)
                    }
                },
                Modifier.fillMaxWidth().height(48.dp),
            ) { Text(stringResource(R.string.app_cache_button)) }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Text(stringResource(R.string.app_cache_system_note), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun JunkRow(group: JunkGroup, checked: Boolean, modifier: Modifier, onToggle: () -> Unit) {
    Card(
        modifier.fillMaxWidth(), colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainerLow),
        elevation = CardDefaults.cardElevation(1.dp),
    ) {
        Row(
            Modifier.toggleable(checked, role = Role.Checkbox) { onToggle() }.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(group.type.icon, null, tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                Text(stringResource(group.type.label), style = MaterialTheme.typography.bodyLarge)
                val size = LocalContext.current.formatSize(group.bytes)
                val count = group.paths.size
                Text(
                    if (count > 0) "$size  ·  ${pluralStringResource(R.plurals.items, count, count)}" else size,
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Checkbox(checked, null)
        }
    }
}

private val JunkType.label: Int
    get() = when (this) {
        JunkType.APP_CACHE -> R.string.junk_cache
        JunkType.THUMBNAILS -> R.string.junk_thumbnails
        JunkType.TEMP_FILES -> R.string.junk_temp
        JunkType.EMPTY_FOLDERS -> R.string.junk_empty
        JunkType.APK_FILES -> R.string.junk_apk
        JunkType.TRASH -> R.string.junk_trash
    }

private val JunkType.icon: ImageVector
    get() = when (this) {
        JunkType.APP_CACHE -> Icons.Rounded.Memory
        JunkType.THUMBNAILS -> Icons.Rounded.PhotoLibrary
        JunkType.TEMP_FILES -> Icons.Rounded.HourglassEmpty
        JunkType.EMPTY_FOLDERS -> Icons.Rounded.FolderOff
        JunkType.APK_FILES -> Icons.Rounded.Android
        JunkType.TRASH -> Icons.Rounded.Delete
    }
