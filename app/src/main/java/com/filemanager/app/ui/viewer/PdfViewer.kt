package com.filemanager.app.ui.viewer

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.graphics.createBitmap
import com.filemanager.app.R
import com.filemanager.app.domain.FileItem
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Wraps Android's PDF renderer, which only allows one open page at a time. */
private class PdfDocument private constructor(private val renderer: PdfRenderer, val aspectRatios: List<Float>) {
    private val mutex = Mutex()
    private var closed = false

    suspend fun render(page: Int, width: Int): Bitmap? = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (closed) return@withLock null
            runCatching {
                renderer.openPage(page).use {
                    createBitmap(width, (width / aspectRatios[page]).toInt().coerceIn(1, width * 4)).also { bitmap ->
                        bitmap.eraseColor(android.graphics.Color.WHITE)
                        it.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    }
                }
            }.getOrNull()
        }
    }

    fun close() {
        // Waits for a running render; closing earlier would crash the native renderer.
        CoroutineScope(Dispatchers.IO + NonCancellable).launch {
            mutex.withLock {
                closed = true
                renderer.close()
            }
        }
    }

    companion object {
        suspend fun open(path: String): PdfDocument = withContext(Dispatchers.IO) {
            val descriptor = ParcelFileDescriptor.open(File(path), ParcelFileDescriptor.MODE_READ_ONLY)
            try {
                val renderer = PdfRenderer(descriptor)
                val ratios = (0 until renderer.pageCount).map { index ->
                    renderer.openPage(index).use { it.width.toFloat() / it.height.coerceAtLeast(1) }.coerceIn(0.25f, 10f)
                }
                PdfDocument(renderer, ratios)
            } catch (e: Exception) {
                descriptor.close()
                throw e
            }
        }
    }
}

@Composable
internal fun PdfViewer(item: FileItem, onBack: () -> Unit) {
    ViewerScaffold(item.name, item, onBack) {
        LoadContent(item, { PdfDocument.open(item.path) }) { document ->
            DisposableEffect(document) { onDispose(document::close) }
            PdfPages(document)
        }
    }
}

private const val MAX_ZOOM = 4f
private const val MAX_RENDER_WIDTH = 2400

@Composable
private fun PdfPages(document: PdfDocument) {
    var zoom by remember { mutableFloatStateOf(1f) }
    var pendingX by remember { mutableStateOf<Int?>(null) }
    val vertical = rememberLazyListState()
    val horizontal = rememberScrollState()

    BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
        val viewportWidth = constraints.maxWidth
        val pageWidth = with(LocalDensity.current) { (viewportWidth * zoom).toDp() }

        /** Changes the zoom level while keeping the point under [focus] in place. */
        fun zoomTo(target: Float, focus: Offset) {
            val newZoom = target.coerceIn(1f, MAX_ZOOM)
            val factor = newZoom / zoom
            if (factor == 1f) return
            val page = vertical.layoutInfo.visibleItemsInfo.lastOrNull { it.offset <= focus.y }
            if (page != null) {
                vertical.requestScrollToItem(page.index, ((focus.y - page.offset) * factor - focus.y).toInt())
            }
            pendingX = (((pendingX ?: horizontal.value) + focus.x) * factor - focus.x).toInt().coerceAtLeast(0)
            zoom = newZoom
        }

        // The scroll range only grows after the wider content was laid out.
        LaunchedEffect(zoom) {
            pendingX?.let { horizontal.scrollTo(it) }
            pendingX = null
        }

        Box(
            Modifier.fillMaxSize()
                .pointerInput(Unit) { detectTapGestures(onDoubleTap = { zoomTo(if (zoom > 1.05f) 1f else 2.5f, it) }) }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        do {
                            // Two fingers zoom; one finger is left to normal scrolling.
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            if (event.changes.count { it.pressed } >= 2) {
                                val focus = event.calculateCentroid(useCurrent = true)
                                if (focus != Offset.Unspecified) zoomTo(zoom * event.calculateZoom(), focus)
                                event.changes.forEach { it.consume() }
                            }
                        } while (event.changes.any { it.pressed })
                    }
                }
                .horizontalScroll(horizontal),
        ) {
            LazyColumn(
                Modifier.width(pageWidth).fillMaxHeight(), vertical,
                contentPadding = PaddingValues(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(document.aspectRatios.size) { index ->
                    val target = (viewportWidth * zoom).toInt().coerceAtMost(MAX_RENDER_WIDTH)
                    val bitmap by produceState<Bitmap?>(null, document, target) {
                        // While pinching, keep showing the stretched page and render once the zoom settles.
                        if (value != null) delay(200)
                        document.render(index, target)?.let { value = it }
                    }
                    Box(Modifier.fillMaxWidth().aspectRatio(document.aspectRatios[index]).background(Color.White)) {
                        bitmap?.let {
                            Image(
                                remember(it) { it.asImageBitmap() }, stringResource(R.string.page_of, index + 1, document.aspectRatios.size),
                                Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds,
                            )
                        }
                    }
                }
            }
        }

        val page by remember {
            derivedStateOf {
                val info = vertical.layoutInfo
                val middle = (info.viewportStartOffset + info.viewportEndOffset) / 2
                (info.visibleItemsInfo.lastOrNull { it.offset <= middle }?.index ?: 0) + 1
            }
        }
        Text(
            stringResource(R.string.page_of, page, document.aspectRatios.size),
            Modifier.align(Alignment.BottomCenter).padding(20.dp)
                .background(MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.85f), CircleShape)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            color = MaterialTheme.colorScheme.inverseOnSurface, style = MaterialTheme.typography.labelLarge,
        )
    }
}
