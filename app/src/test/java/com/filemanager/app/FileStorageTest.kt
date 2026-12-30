package com.filemanager.app

import com.filemanager.app.data.ArchiveRepository
import com.filemanager.app.data.FileError
import com.filemanager.app.data.FileNames
import com.filemanager.app.data.FileOperationException
import com.filemanager.app.data.FileRepository
import com.filemanager.app.data.JunkScanner
import com.filemanager.app.data.TrashRepository
import com.filemanager.app.domain.JunkType
import com.filemanager.app.domain.SortField
import com.filemanager.app.domain.SortOrder
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FileStorageTest {
    @get:Rule val temp = TemporaryFolder()
    private lateinit var root: File
    private val files = FileRepository()
    private var clock = 1_000_000_000_000L
    private val trash by lazy { TrashRepository({ listOf(root.path) }, now = { clock }) }

    @Before fun setUp() {
        root = temp.newFolder("volume")
    }

    private fun file(path: String, content: String = "data") =
        File(root, path).apply { parentFile!!.mkdirs(); writeText(content) }

    private suspend fun expectError(error: FileError, block: suspend () -> Unit) {
        val thrown = runCatching { block() }.exceptionOrNull()
        assertEquals(error, (thrown as FileOperationException).error)
    }

    @Test fun `list puts folders first and hides dot files`() = runTest {
        file("b.txt"); file("a.txt"); file(".hidden"); file("z/inner.txt")
        assertEquals(listOf("z", "a.txt", "b.txt"), files.list(root.path, false, SortOrder()).map { it.name })
        assertEquals(4, files.list(root.path, true, SortOrder()).size)
    }

    @Test fun `sorts by size descending`() = runTest {
        file("small", "1"); file("large", "12345")
        assertEquals(listOf("large", "small"), files.list(root.path, false, SortOrder(SortField.SIZE, false)).map { it.name })
    }

    @Test fun `copy keeps both files when names clash`() = runTest {
        val source = file("a.txt")
        files.copy(listOf(source.path), root.path) { _, _ -> }
        assertTrue(File(root, "a (1).txt").exists())
        assertTrue(source.exists())
    }

    @Test fun `move relocates folder trees`() = runTest {
        file("from/deep/a.txt", "hello")
        val target = File(root, "to").apply { mkdir() }
        files.move(listOf(File(root, "from").path), target.path) { _, _ -> }
        assertEquals("hello", File(target, "from/deep/a.txt").readText())
        assertFalse(File(root, "from").exists())
    }

    @Test fun `folder cannot be moved or copied into itself`() = runTest {
        file("parent/child/a.txt")
        val parent = File(root, "parent").path
        expectError(FileError.INTO_ITSELF) { files.move(listOf(parent), "$parent/child") { _, _ -> } }
        expectError(FileError.INTO_ITSELF) { files.copy(listOf(parent), parent) { _, _ -> } }
    }

    @Test fun `rename rejects bad and taken names`() = runTest {
        val a = file("a.txt"); file("b.txt")
        expectError(FileError.INVALID_NAME) { files.rename(a.path, "../evil") }
        expectError(FileError.ALREADY_EXISTS) { files.rename(a.path, "b.txt") }
        assertTrue(files.rename(a.path, "c.txt").exists())
    }

    @Test fun `search skips the trash`() = runTest {
        file("docs/report.txt")
        val old = file("report-old.txt")
        trash.moveToTrash(listOf(old.path))
        val found = files.search(listOf(root.path), "REPORT", showHidden = true).last()
        assertEquals(listOf("report.txt"), found.map { it.name })
    }

    @Test fun `trash and restore round trip`() = runTest {
        val original = file("docs/a.txt", "keep me")
        val entry = trash.moveToTrash(listOf(original.path)).succeeded.single()
        assertFalse(original.exists())
        assertEquals(original.path, trash.list().single().originalPath)

        File(root, "docs").delete()
        assertEquals(listOf(original.path), trash.restore(listOf(entry)).succeeded)
        assertEquals("keep me", original.readText())
        assertTrue(trash.list().isEmpty())
    }

    @Test fun `restore never overwrites a newer file`() = runTest {
        val original = file("a.txt", "old")
        val entry = trash.moveToTrash(listOf(original.path)).succeeded.single()
        original.writeText("new")
        trash.restore(listOf(entry))
        assertEquals("new", original.readText())
        assertEquals("old", File(root, "a (1).txt").readText())
    }

    @Test fun `only expired trash is purged`() = runTest {
        trash.moveToTrash(listOf(file("old").path))
        clock += 31 * TrashRepository.DAY_MILLIS
        trash.moveToTrash(listOf(file("recent").path))
        trash.deleteExpired()
        assertEquals(listOf("recent"), trash.list().map { it.item.name })
    }

    @Test fun `trash reports files it could not delete`() = runTest {
        val outside = temp.newFile("outside")
        assertEquals(listOf(outside.path), trash.moveToTrash(listOf(outside.path)).failed)
        assertTrue(outside.exists())
    }

    @Test fun `junk scan leaves user files alone`() = runTest {
        file("DCIM/photo.jpg"); file("notes.txt"); file("Android/data/x.tmp")
        val old = file("stuff/old.tmp").apply { setLastModified(1_000_000_000_000L) }
        file("stuff/fresh.tmp")
        val thumb = file("DCIM/.thumbnails/1.jpg")
        file("DCIM/.thumbnails/.database_uuid")
        File(root, "Music").mkdir()
        val empty = File(root, "stuff/empty").apply { mkdir() }
        val result = JunkScanner().scan(listOf(root.path)).associate { it.type to it.paths }
        assertEquals(
            mapOf(
                JunkType.TEMP_FILES to listOf(old.path),
                JunkType.THUMBNAILS to listOf(thumb.path),
                JunkType.EMPTY_FOLDERS to listOf(empty.path),
            ),
            result,
        )
    }

    @Test fun `zip round trip`() = runTest {
        file("folder/a.txt", "hello"); file("folder/sub/b.txt", "world")
        val zip = ArchiveRepository().compress(listOf(File(root, "folder").path)) { _, _ -> }
        val output = ArchiveRepository().extract(zip.path) { _, _ -> }
        assertEquals("folder (1)", output.name)
        assertEquals("world", File(output, "folder/sub/b.txt").readText())
    }

    @Test fun `extraction rejects path traversal`() {
        val zip = File(root, "evil.zip")
        ZipOutputStream(zip.outputStream()).use { it.putNextEntry(ZipEntry("../../escaped.txt")); it.write(1) }
        assertThrows(java.io.IOException::class.java) {
            kotlinx.coroutines.runBlocking { ArchiveRepository().extract(zip.path) { _, _ -> } }
        }
        assertFalse(File(root.parentFile, "escaped.txt").exists())
        assertFalse(File(root, "evil").exists())
    }

    @Test fun `file name validation`() {
        assertTrue(FileNames.isValid("রিপোর্ট.pdf"))
        listOf("", " ", ".", "..", "a/b", "a\u0000b").forEach { assertFalse(FileNames.isValid(it)) }
    }
}
