package com.filemanager.app.data

import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import com.filemanager.app.R
import com.filemanager.app.domain.BatchResult
import com.filemanager.app.domain.TrashEntry
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

data class Clipboard(val paths: List<String>, val isMove: Boolean)

/** [fraction] is null while the total size is still unknown. */
data class RunningOperation(@param:StringRes val title: Int, val fraction: Float?)

sealed interface UserMessage {
    data class Text(@param:StringRes val text: Int) : UserMessage
    data class Count(
        @param:PluralsRes val text: Int,
        val count: Int,
        val failed: Int = 0,
        val undo: List<TrashEntry> = emptyList(),
    ) : UserMessage
}

/**
 * Runs every operation that changes files. It lives as long as the process, so work continues when the
 * user leaves a screen, and it is the one place that reports progress, results and undo.
 */
class FileOperationManager(
    private val scope: CoroutineScope,
    private val files: FileRepository,
    private val trash: TrashRepository,
    private val archives: ArchiveRepository,
    private val index: MediaIndex,
    private val isProtected: (String) -> Boolean,
) {
    private val _running = MutableStateFlow<RunningOperation?>(null)
    val running = _running.asStateFlow()

    private val _clipboard = MutableStateFlow<Clipboard?>(null)
    val clipboard = _clipboard.asStateFlow()

    private val _messages = Channel<UserMessage>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    private val _changes = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    /** Emits after files changed; screens reload in response. */
    val changes = _changes.asSharedFlow()

    private var longJob: Job? = null

    fun setClipboard(paths: Collection<String>, isMove: Boolean) {
        if (isMove && paths.any(isProtected)) return show(R.string.error_protected)
        _clipboard.value = Clipboard(paths.toList(), isMove)
    }

    fun clearClipboard() {
        _clipboard.value = null
    }

    fun paste(destination: String) {
        val clip = _clipboard.value ?: return
        val started = runLong(if (clip.isMove) R.string.progress_moving else R.string.progress_copying) { progress ->
            val result = if (clip.isMove) files.move(clip.paths, destination, progress) else files.copy(clip.paths, destination, progress)
            report(result, if (clip.isMove) R.plurals.moved else R.plurals.copied)
            changed(if (clip.isMove) clip.paths + result.succeeded else result.succeeded)
        }
        if (started) clearClipboard()
    }

    fun moveToTrash(paths: Collection<String>) {
        if (paths.any(isProtected)) {
            show(R.string.error_protected)
            _changes.tryEmit(Unit)
            return
        }
        scope.launch {
            val result = trash.moveToTrash(paths.toList())
            report(result, R.plurals.moved_to_trash, undo = result.succeeded)
            changed(paths.toList())
        }
    }

    fun restore(entries: List<TrashEntry>) {
        scope.launch {
            val result = trash.restore(entries)
            report(result, R.plurals.restored)
            changed(result.succeeded)
        }
    }

    fun deleteForever(entries: List<TrashEntry>) {
        scope.launch {
            report(trash.deleteForever(entries), R.plurals.deleted)
            _changes.tryEmit(Unit)
        }
    }

    fun deletePermanently(paths: Collection<String>) {
        if (paths.any(isProtected)) return show(R.string.error_protected)
        runLong(R.string.progress_deleting) {
            report(files.deletePermanently(paths.toList()), R.plurals.deleted)
            changed(paths.toList())
        }
    }

    fun rename(path: String, newName: String) {
        if (isProtected(path)) return show(R.string.error_protected)
        scope.launch { guarded { changed(listOf(path, files.rename(path, newName).path)) } }
    }

    fun createFolder(parent: String, name: String) {
        scope.launch { guarded { changed(listOf(files.createFolder(parent, name).path)) } }
    }

    fun compress(paths: Collection<String>) {
        runLong(R.string.progress_compressing) { progress ->
            val zip = archives.compress(paths.toList(), progress)
            show(R.string.message_compressed)
            changed(listOf(zip.path))
        }
    }

    fun extract(archive: String) {
        runLong(R.string.progress_extracting) { progress ->
            val folder = archives.extract(archive, progress)
            show(R.string.message_extracted)
            changed(folder.walkTopDown().map { it.path }.toList())
        }
    }

    fun cancel() {
        longJob?.cancel()
    }

    fun show(@StringRes text: Int) {
        _messages.trySend(UserMessage.Text(text))
    }

    private fun runLong(@StringRes title: Int, block: suspend (ProgressListener) -> Unit): Boolean {
        if (longJob?.isActive == true) {
            show(R.string.error_busy)
            return false
        }
        _running.value = RunningOperation(title, null)
        longJob = scope.launch {
            try {
                guarded {
                    block { done, total ->
                        _running.value = RunningOperation(title, if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else null)
                    }
                }
            } finally {
                _running.value = null
                _changes.tryEmit(Unit)
            }
        }
        return true
    }

    private suspend fun guarded(block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            show(R.string.message_cancelled)
            throw e
        } catch (e: FileOperationException) {
            show(
                when (e.error) {
                    FileError.NOT_READABLE -> R.string.error_not_readable
                    FileError.INVALID_NAME -> R.string.error_invalid_name
                    FileError.ALREADY_EXISTS -> R.string.error_already_exists
                    FileError.NO_SPACE -> R.string.error_no_space
                    FileError.INTO_ITSELF -> R.string.error_into_itself
                    FileError.FAILED -> R.string.error_failed
                },
            )
        } catch (_: IOException) {
            show(R.string.error_failed)
        } catch (_: SecurityException) {
            show(R.string.error_failed)
        } catch (_: IllegalArgumentException) {
            // java.util.zip reports unsupported name encodings this way.
            show(R.string.error_failed)
        }
    }

    private suspend fun report(result: BatchResult<*>, @PluralsRes success: Int, undo: List<TrashEntry> = emptyList()) {
        _messages.send(UserMessage.Count(success, result.succeeded.size, result.failed.size, undo))
    }

    private fun changed(paths: List<String>) {
        _changes.tryEmit(Unit)
        index.refresh(paths) { _changes.tryEmit(Unit) }
    }
}
