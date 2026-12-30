package com.filemanager.app.ui.viewer

import android.text.format.DateUtils
import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.filemanager.app.R
import com.filemanager.app.domain.FileCategory
import com.filemanager.app.domain.FileItem
import com.filemanager.app.ui.theme.color
import java.io.File
import kotlinx.coroutines.delay

/** Plays video and audio files. */
@Composable
internal fun MediaViewer(item: FileItem, onBack: () -> Unit) {
    val context = LocalContext.current
    var failed by remember(item.path) { mutableStateOf(false) }
    val player = remember(item.path) {
        ExoPlayer.Builder(context)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
            .setHandleAudioBecomingNoisy(true)
            .build().apply {
                setMediaItem(MediaItem.fromUri(android.net.Uri.fromFile(File(item.path))))
                addListener(object : Player.Listener {
                    override fun onPlayerError(error: PlaybackException) {
                        failed = true
                    }
                })
                playWhenReady = true
                prepare()
            }
    }
    DisposableEffect(player) { onDispose(player::release) }
    LifecycleStartEffect(player) { onStopOrDispose { player.pause() } }

    ViewerScaffold(item.name, item, onBack) {
        when {
            failed -> CannotDisplay(item, R.string.viewer_failed, R.string.viewer_failed_body)
            item.category == FileCategory.AUDIO -> AudioPlayer(item, player)
            else -> VideoSurface(player, Modifier.fillMaxSize().background(Color.Black))
        }
    }
}

@Composable
private fun AudioPlayer(item: FileItem, player: Player) {
    val tint = FileCategory.AUDIO.color()
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            Icons.Rounded.MusicNote, null,
            Modifier.background(tint.copy(alpha = 0.16f), RoundedCornerShape(40.dp)).padding(56.dp).size(96.dp), tint,
        )
        Text(
            item.name.substringBeforeLast('.'), Modifier.padding(vertical = 24.dp),
            style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center,
        )
        AudioControls(player)
    }
}

@Composable
private fun AudioControls(player: Player) {
    var playing by remember(player) { mutableStateOf(player.isPlaying) }
    var position by remember(player) { mutableLongStateOf(0L) }
    var duration by remember(player) { mutableLongStateOf(0L) }
    var dragging by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(player) {
        while (true) {
            playing = player.isPlaying
            position = player.currentPosition
            duration = player.duration.coerceAtLeast(0)
            delay(200)
        }
    }
    val range = 0f..duration.toFloat().coerceAtLeast(1f)
    Slider(
        value = (dragging ?: position.toFloat()).coerceIn(range),
        onValueChange = { dragging = it },
        onValueChangeFinished = {
            dragging?.let {
                player.seekTo(it.toLong())
                position = it.toLong()
            }
            dragging = null
        },
        valueRange = range,
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(formatTime(dragging?.toLong() ?: position), style = MaterialTheme.typography.labelMedium)
        Text(formatTime(duration), style = MaterialTheme.typography.labelMedium)
    }
    FilledIconButton(
        onClick = {
            when {
                player.isPlaying -> player.pause()
                else -> {
                    if (player.playbackState == Player.STATE_ENDED) player.seekTo(0)
                    player.play()
                }
            }
            playing = player.isPlaying
        },
        modifier = Modifier.padding(top = 12.dp).size(72.dp),
    ) {
        Icon(
            if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
            stringResource(if (playing) R.string.pause else R.string.play), Modifier.size(36.dp),
        )
    }
}

private fun formatTime(millis: Long): String = DateUtils.formatElapsedTime(millis / 1000)

@OptIn(UnstableApi::class)
@Composable
private fun VideoSurface(player: Player, modifier: Modifier) {
    AndroidView(
        factory = { context ->
            PlayerView(context).apply {
                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                setShowNextButton(false)
                setShowPreviousButton(false)
                keepScreenOn = true
            }
        },
        modifier = modifier,
        update = { it.player = player },
        onRelease = { it.player = null },
    )
}
