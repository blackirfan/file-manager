package com.filemanager.app.ui.viewer

import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.core.view.WindowCompat
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.size.Precision
import com.filemanager.app.R
import com.filemanager.app.data.Settings
import com.filemanager.app.domain.FileCategory
import com.filemanager.app.domain.FileItem
import com.filemanager.app.ui.common.BackButton
import com.filemanager.app.ui.common.LoadingBox
import com.filemanager.app.ui.common.container
import com.filemanager.app.ui.common.formatSize
import com.filemanager.app.ui.common.rememberFileActions
import com.filemanager.app.ui.theme.LocalDarkTheme
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch

/** Full-screen pictures: swipe between them, pinch or double-tap to zoom, tap to hide the controls. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ImageViewer(startPath: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val container = context.container
    val images by produceState<List<FileItem>?>(null, startPath) {
        val initial = container.imagePlaylist.takeIf { startPath in it } ?: run {
            // The list is lost if Android restarted the app; fall back to the picture's folder.
            val settings: Settings = container.settings.settings.first()
            runCatching { container.files.list(File(startPath).parent!!, settings.showHidden, settings.sort) }.getOrDefault(emptyList())
                .filter { it.category == FileCategory.IMAGE }.map(FileItem::path).ifEmpty { listOf(startPath) }
        }
        container.operations.changes.onStart { emit(Unit) }.collect { value = initial.mapNotNull { container.files.find(it) } }
    }
    val list = images
    LaunchedEffect(list?.isEmpty()) { if (list?.isEmpty() == true) onBack() }
    LightSystemBarIcons()
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (list == null) {
            LoadingBox()
            return@Box
        }
        if (list.isEmpty()) return@Box

        val pager = rememberPagerState(list.indexOfFirst { it.path == startPath }.coerceAtLeast(0)) { list.size }
        val current = list[pager.currentPage.coerceIn(list.indices)]
        var showControls by remember { mutableStateOf(true) }
        var rotation by remember(current.path) { mutableFloatStateOf(0f) }
        val menu = rememberFileActions()

        HorizontalPager(pager, Modifier.fillMaxSize(), key = { list.getOrNull(it)?.path ?: it }, beyondViewportPageCount = 1) { page ->
            val item = list.getOrNull(page) ?: return@HorizontalPager
            ZoomableImage(
                item, if (item.path == current.path) rotation else 0f, active = page == pager.settledPage,
                onTap = { showControls = !showControls },
            )
        }
        AnimatedVisibility(showControls, enter = fadeIn(), exit = fadeOut()) {
            TopAppBar(
                title = {
                    Column {
                        Text(current.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                        Text(
                            stringResource(R.string.page_of, pager.currentPage + 1, list.size) + "  ·  " + context.formatSize(current.size),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                },
                navigationIcon = { BackButton(onBack) },
                actions = {
                    IconButton({ rotation += 90f }) { Icon(Icons.AutoMirrored.Rounded.RotateRight, stringResource(R.string.rotate)) }
                    FileButtons(current, menu)
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Black.copy(alpha = 0.55f),
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White,
                    actionIconContentColor = Color.White,
                ),
            )
        }
        ViewerDialogs(menu)
    }
}

/** The viewer is black in both themes, so the status bar needs white icons while it is open. */
@Composable
private fun LightSystemBarIcons() {
    val window = LocalActivity.current?.window ?: return
    val darkTheme = LocalDarkTheme.current
    DisposableEffect(window, darkTheme) {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.isAppearanceLightStatusBars = false
        controller.isAppearanceLightNavigationBars = false
        onDispose {
            controller.isAppearanceLightStatusBars = !darkTheme
            controller.isAppearanceLightNavigationBars = !darkTheme
        }
    }
}

private const val MAX_ZOOM = 8f

@Composable
private fun ZoomableImage(item: FileItem, rotation: Float, active: Boolean, onTap: () -> Unit) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var bounds by remember { mutableStateOf(IntSize.Zero) }
    var failed by remember(item.path) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(active, rotation) {
        scale = 1f
        offset = Offset.Zero
    }

    fun clamp(value: Offset, scale: Float): Offset {
        val maxX = bounds.width * (scale - 1) / 2
        val maxY = bounds.height * (scale - 1) / 2
        return Offset(value.x.coerceIn(-maxX, maxX), value.y.coerceIn(-maxY, maxY))
    }

    /** Offset that keeps the content below [focus] in place while zooming to [newScale]. */
    fun offsetFor(focus: Offset, newScale: Float): Offset {
        val center = Offset(bounds.width / 2f, bounds.height / 2f)
        val fromCenter = focus - center
        return clamp(fromCenter - (fromCenter - offset) * (newScale / scale), newScale)
    }

    if (failed) {
        // The viewer background is always black, so the message needs its own surface.
        androidx.compose.material3.Surface(Modifier.fillMaxSize()) {
            CannotDisplay(item, R.string.viewer_failed, R.string.viewer_failed_body)
        }
        return
    }

    Box(
        Modifier.fillMaxSize().onSizeChanged { bounds = it }
            .pointerInput(item.path) {
                detectTapGestures(
                    onTap = { onTap() },
                    onDoubleTap = { position ->
                        val target = if (scale > 1.05f) 1f else 3f
                        val startScale = scale
                        val startOffset = offset
                        val endOffset = if (target == 1f) Offset.Zero else offsetFor(position, target)
                        scope.launch {
                            Animatable(0f).animateTo(1f) {
                                scale = startScale + (target - startScale) * value
                                offset = startOffset + (endOffset - startOffset) * value
                            }
                        }
                    },
                )
            }
            .pointerInput(item.path) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val fingers = event.changes.count { it.pressed }
                        if (fingers >= 2 || scale > 1f) {
                            val newScale = (scale * event.calculateZoom()).coerceIn(1f, MAX_ZOOM)
                            val focus = event.calculateCentroid(useCurrent = true)
                            val zoomed = if (fingers >= 2 && focus != Offset.Unspecified) offsetFor(focus, newScale) else offset
                            val newOffset = clamp(zoomed + event.calculatePan(), newScale)
                            // At the edge of a zoomed picture the drag is left to the pager.
                            val moved = newOffset != offset || newScale != scale
                            scale = newScale
                            offset = newOffset
                            if (moved || fingers >= 2) event.changes.forEach { it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        val context = LocalContext.current
        val request = remember(item.path, item.lastModified) {
            // Larger than the screen so that details stay sharp when zooming, but bounded to limit memory use.
            ImageRequest.Builder(context).data(File(item.path)).size(3072).precision(Precision.INEXACT)
                .memoryCacheKey("full:${item.path}:${item.lastModified}").build()
        }
        AsyncImage(
            request, item.name,
            Modifier.fillMaxSize().graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = offset.x
                translationY = offset.y
                rotationZ = rotation
                if (rotation % 180f != 0f && size.width > 0 && size.height > 0) {
                    // A quarter turn swaps width and height; shrink so that the picture still fits.
                    val fit = minOf(size.width / size.height, size.height / size.width)
                    scaleX *= fit
                    scaleY *= fit
                }
            },
            onError = { failed = true },
        )
    }
}
