package com.filemanager.app.ui.common

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.filemanager.app.R
import com.filemanager.app.domain.StorageShare
import com.filemanager.app.domain.StorageType
import com.filemanager.app.ui.theme.LocalDarkTheme
import com.filemanager.app.ui.theme.color

@Composable
fun StorageType.color(): Color = when (this) {
    is StorageType.Files -> category.color()
    StorageType.InstalledApps -> if (LocalDarkTheme.current) Color(0xFF9887EF) else Color(0xFF6A4CE2)
    StorageType.Rest -> MaterialTheme.colorScheme.outline
}

@Composable
fun StorageType.label(appsKnown: Boolean): String = stringResource(
    when (this) {
        is StorageType.Files -> category.label
        StorageType.InstalledApps -> R.string.installed_apps
        StorageType.Rest -> if (appsKnown) R.string.rest_system else R.string.rest_apps_system
    },
)

/** The whole volume as one bar. The empty part of the track is free space. */
@Composable
fun StorageBar(shares: List<StorageShare>, totalBytes: Long, modifier: Modifier = Modifier) {
    val colors = shares.map { it.type.color() }
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    Canvas(modifier.fillMaxWidth().height(20.dp).clip(RoundedCornerShape(6.dp))) {
        drawRect(track)
        if (totalBytes <= 0) return@Canvas
        val gap = 2.dp.toPx()
        var x = 0f
        shares.forEachIndexed { index, share ->
            val width = size.width * share.bytes / totalBytes
            // Shares narrower than the gap would be invisible; the list below still shows them.
            if (width > gap) drawRect(colors[index], Offset(x, 0f), Size(width - gap, size.height))
            x += width
        }
    }
}
