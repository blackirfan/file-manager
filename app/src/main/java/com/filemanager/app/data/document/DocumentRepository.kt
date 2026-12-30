package com.filemanager.app.data.document

import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Entry point for turning files into content the viewers can display. */
class DocumentRepository(private val io: CoroutineDispatcher = Dispatchers.IO) {

    suspend fun word(path: String): RichDocument = load(path) { file ->
        if (file.isLegacyOffice()) LegacyOfficeParser.parseDoc(file) else DocxParser.parse(file)
    }

    suspend fun spreadsheet(path: String): Workbook = load(path) { file ->
        val extension = file.extension.lowercase()
        when {
            extension == "csv" || extension == "tsv" -> {
                val content = TextDecoder.read(file)
                val sheet = CsvParser.parse(content.lines.joinToString("\n"), file.name, extension == "tsv")
                Workbook(listOf(sheet.copy(truncated = sheet.truncated || content.truncated)))
            }
            file.isLegacyOffice() -> LegacyOfficeParser.parseXls(file)
            else -> XlsxParser.parse(file)
        }
    }

    suspend fun presentation(path: String): SlideDeck = load(path) { file ->
        if (file.isLegacyOffice()) LegacyOfficeParser.parsePpt(file) else PptxParser.parse(file)
    }

    suspend fun text(path: String): TextContent = load(path) { TextDecoder.read(it) }

    /** Checks the content rather than the extension, because renamed files are common. */
    private fun File.isLegacyOffice(): Boolean {
        val signature = inputStream().use { input -> ByteArray(4).also { input.read(it) } }
        return signature.contentEquals(byteArrayOf(0xD0.toByte(), 0xCF.toByte(), 0x11, 0xE0.toByte()))
    }

    private suspend fun <T> load(path: String, parse: (File) -> T): T = withContext(io) {
        try {
            parse(File(path))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw e as? UnreadableDocumentException ?: UnreadableDocumentException(e)
        } catch (e: OutOfMemoryError) {
            throw UnreadableDocumentException(e)
        } catch (e: LinkageError) {
            throw UnreadableDocumentException(e)
        }
    }
}
