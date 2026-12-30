package com.filemanager.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.filemanager.app.ui.AppRoot
import com.filemanager.app.ui.common.container
import com.filemanager.app.ui.permission.PermissionScreen
import com.filemanager.app.ui.theme.FileManagerTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val settings by container.settings.settings.collectAsStateWithLifecycle(null)
            // Wait for the stored theme to avoid flashing the wrong one.
            val current = settings ?: return@setContent
            FileManagerTheme(current.theme, current.dynamicColor) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    var hasAccess by remember { mutableStateOf(container.storage.hasFileAccess()) }
                    LifecycleResumeEffect(Unit) {
                        hasAccess = container.storage.hasFileAccess()
                        onPauseOrDispose {}
                    }
                    if (hasAccess) AppRoot(current) else PermissionScreen { hasAccess = container.storage.hasFileAccess() }
                }
            }
        }
        if (savedInstanceState == null && container.storage.hasFileAccess()) {
            lifecycleScope.launch { container.trash.deleteExpired() }
        }
    }
}
