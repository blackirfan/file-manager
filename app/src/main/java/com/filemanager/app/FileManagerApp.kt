package com.filemanager.app

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.gif.AnimatedImageDecoder
import coil3.gif.GifDecoder
import coil3.request.crossfade
import coil3.svg.SvgDecoder
import coil3.video.VideoFrameDecoder
import com.filemanager.app.data.ArchiveRepository
import com.filemanager.app.data.FileOperationManager
import com.filemanager.app.data.FileRepository
import com.filemanager.app.data.JunkScanner
import com.filemanager.app.data.MediaIndex
import com.filemanager.app.data.SettingsRepository
import com.filemanager.app.data.StorageRepository
import com.filemanager.app.data.TrashRepository
import com.filemanager.app.data.document.DocumentRepository
import com.filemanager.app.ui.common.PreviewFetcher
import com.filemanager.app.ui.common.PreviewKeyer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Creates and wires the app's long-lived objects. */
class AppContainer(app: Application) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val storage = StorageRepository(app)
    val settings = SettingsRepository(app)
    val files = FileRepository()
    val trash = TrashRepository(storage::roots)
    val archives = ArchiveRepository()
    val index = MediaIndex(app)
    val junk = JunkScanner()
    val documents = DocumentRepository()
    val operations = FileOperationManager(scope, files, trash, archives, index, storage::isProtected)

    /** Images of the list the user opened a picture from, so the viewer can swipe through them. */
    var imagePlaylist: List<String> = emptyList()
}

class FileManagerApp : Application(), SingletonImageLoader.Factory {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader = ImageLoader.Builder(context)
        .components {
            if (android.os.Build.VERSION.SDK_INT >= 28) add(AnimatedImageDecoder.Factory()) else add(GifDecoder.Factory())
            add(SvgDecoder.Factory())
            add(VideoFrameDecoder.Factory())
            add(PreviewKeyer())
            add(PreviewFetcher.Factory())
        }
        .crossfade(true)
        .build()
}
