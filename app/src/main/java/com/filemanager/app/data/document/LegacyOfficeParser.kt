package com.filemanager.app.data.document

import java.io.File
import org.apache.poi.hssf.usermodel.HSSFWorkbook
import org.apache.poi.hwpf.HWPFDocument
import org.apache.poi.hwpf.usermodel.Paragraph
import org.apache.poi.hwpf.usermodel.Range
import org.apache.poi.poifs.filesystem.POIFSFileSystem
import org.apache.poi.ss.usermodel.CellType
import org.apache.poi.ss.usermodel.DataFormatter

/** Binary formats of Office 97-2003 (.doc, .xls, .ppt). */
internal object LegacyOfficeParser {

    fun parseDoc(file: File): RichDocument = POIFSFileSystem(file, true).use { fs ->
        val document = HWPFDocument(fs.root)
        val range = document.range
        val blocks = mutableListOf<DocBlock>()
        var index = 0
        while (index < range.numParagraphs()) {
            val paragraph = range.getParagraph(index)
            if (paragraph.isInTable) {
                val table = runCatching { range.getTable(paragraph) }.getOrNull()
                if (table != null && table.numParagraphs() > 0) {
                    blocks += DocBlock.Table(
                        (0 until table.numRows()).map { r ->
                            val row = table.getRow(r)
                            (0 until row.numCells()).map { c -> clean(row.getCell(c).text()).trim() }
                        },
                    )
                    index += table.numParagraphs()
                    continue
                }
            }
            blocks += convert(paragraph, document)
            index++
        }
        document.picturesTable.allPictures
            .filter { it.content.size <= 12 * 1024 * 1024 }
            .forEach { blocks += DocBlock.Image(it.content) }
        RichDocument(blocks)
    }

    private fun convert(paragraph: Paragraph, document: HWPFDocument): DocBlock.Paragraph {
        val style = document.styleSheet.getStyleDescription(paragraph.styleIndex.toInt())?.name?.lowercase().orEmpty()
        val heading = when {
            style == "title" -> 1
            style.startsWith("heading ") -> style.removePrefix("heading ").trim().toIntOrNull()?.coerceIn(1, 6) ?: 0
            else -> 0
        }
        return DocBlock.Paragraph(
            runs = runs(paragraph),
            headingLevel = heading,
            alignment = when (paragraph.justification) {
                1 -> TextAlignment.CENTER
                2 -> TextAlignment.END
                3 -> TextAlignment.JUSTIFY
                else -> TextAlignment.START
            },
            listMarker = if (paragraph.isInList) "•" else null,
            indentLevel = if (paragraph.isInList) paragraph.ilvl.coerceIn(0, 8) else 0,
        )
    }

    private fun runs(range: Range): List<TextRun> {
        var fieldDepth = 0
        var inInstruction = false
        return (0 until range.numCharacterRuns()).mapNotNull { i ->
            val run = range.getCharacterRun(i)
            val text = StringBuilder()
            // Fields are stored as 0x13 instruction 0x14 result 0x15; only the result is visible text.
            for (c in run.text()) {
                when (c) {
                    '\u0013' -> { fieldDepth++; inInstruction = true }
                    '\u0014' -> inInstruction = false
                    '\u0015' -> { fieldDepth--; inInstruction = false }
                    else -> if (!(fieldDepth > 0 && inInstruction)) text.append(c)
                }
            }
            val visible = clean(text.toString())
            if (visible.isEmpty() || run.isVanished) return@mapNotNull null
            TextRun(
                text = visible,
                bold = run.isBold,
                italic = run.isItalic,
                underline = run.underlineCode != 0,
                strike = run.isStrikeThrough,
                color = run.ico24.takeIf { it >= 0 }?.let(::bgrToRgb),
                sizePt = (run.fontSize / 2f).takeIf { it > 0 },
            )
        }
    }

    private fun bgrToRgb(color: Int) = ((color and 0xFF) shl 16) or (color and 0xFF00) or ((color shr 16) and 0xFF)

    private fun clean(text: String) = text.replace('\u000B', '\n').filter { it == '\n' || it == '\t' || !it.isISOControl() }

    fun parseXls(file: File): Workbook = POIFSFileSystem(file, true).use { fs ->
        val workbook = HSSFWorkbook(fs.root, false)
        val formatter = DataFormatter().apply { setUseCachedValuesForFormulaCells(true) }
        Workbook(
            (0 until workbook.numberOfSheets).map { s ->
                val sheet = workbook.getSheetAt(s)
                val lastRow = if (sheet.physicalNumberOfRows == 0) -1 else sheet.lastRowNum
                val rows = (0..minOf(lastRow, MAX_ROWS - 1)).map { r ->
                    val row = sheet.getRow(r) ?: return@map emptyList()
                    (0 until minOf(row.lastCellNum.toInt(), MAX_COLUMNS)).map { c ->
                        val cell = row.getCell(c)
                        if (cell == null || cell.cellType == CellType.BLANK) "" else formatter.formatCellValue(cell)
                    }
                }
                Sheet(sheet.sheetName, rows, truncated = lastRow >= MAX_ROWS)
            },
        )
    }

    /**
     * Reads slide text directly from the record stream. POI's own .ppt support depends on java.awt,
     * which does not exist on Android.
     */
    fun parsePpt(file: File): SlideDeck = POIFSFileSystem(file, true).use { fs ->
        PptReader(fs.createDocumentInputStream("PowerPoint Document").use { it.readBytes() }).read()
    }

    private class PptReader(private val data: ByteArray) {
        private class SlideRef(val persistId: Int, val outline: MutableList<String> = mutableListOf())

        private val slides = mutableListOf<SlideRef>()
        private val offsets = mutableMapOf<Int, Int>()

        fun read(): SlideDeck {
            records(0, data.size) { type, _, body, length ->
                when (type) {
                    DOCUMENT -> {
                        // Files saved incrementally contain several versions; the last one is current.
                        slides.clear()
                        records(body, body + length) { child, childInstance, childBody, childLength ->
                            // Instance 0 lists the slides; 1 and 2 list masters and notes.
                            if (child == SLIDE_LIST_WITH_TEXT && childInstance == 0) readSlideList(childBody, childLength)
                        }
                    }
                    PERSIST_DIRECTORY -> readPersistDirectory(body, body + length)
                }
            }
            return SlideDeck(slides.map(::toSlide))
        }

        private fun readSlideList(start: Int, size: Int) = records(start, start + size) { type, _, body, length ->
            if (type == SLIDE_PERSIST_ATOM) slides += SlideRef(i32(body)) else text(type, body, length)?.let { slides.lastOrNull()?.outline?.add(it) }
        }

        /** Maps object ids to stream positions; later entries replace earlier ones. */
        private fun readPersistDirectory(start: Int, end: Int) {
            var at = start
            while (at + 4 <= end) {
                val header = i32(at)
                val firstId = header and 0xFFFFF
                val count = header ushr 20
                at += 4
                for (k in 0 until count) {
                    if (at + 4 > end) return
                    offsets[firstId + k] = i32(at)
                    at += 4
                }
            }
        }

        private fun toSlide(ref: SlideRef): Slide {
            val texts = mutableListOf<String>()
            offsets[ref.persistId]?.takeIf { it >= 0 && it + 8 <= data.size }?.let { at ->
                val end = at + 8L + i32(at + 4)
                if (u16(at + 2) == SLIDE && end in at + 8L..data.size.toLong()) collectText(at + 8, end.toInt(), ref.outline, texts)
            }
            val parts = texts.ifEmpty { ref.outline }.map { clean(it.replace('\r', '\n')).trim() }.filter(String::isNotEmpty)
            return Slide(
                title = parts.firstOrNull(),
                blocks = parts.drop(1).flatMap(String::lines).filter(String::isNotBlank).map { DocBlock.Paragraph(listOf(TextRun(it))) },
            )
        }

        /** Text sits either in the shape itself or, for placeholders, in the outline of the slide list. */
        private fun collectText(start: Int, end: Int, outline: List<String>, result: MutableList<String>) {
            var at = start
            while (at + 8 <= end) {
                val isContainer = u16(at) and 0xF == 0xF
                val type = u16(at + 2)
                val length = i32(at + 4)
                val body = at + 8
                if (length < 0 || body + length.toLong() > end) return
                when {
                    isContainer || type == ESCHER_TEXTBOX -> collectText(body, body + length, outline, result)
                    type == OUTLINE_REF_ATOM && length >= 4 -> outline.getOrNull(i32(body))?.let(result::add)
                    else -> text(type, body, length)?.let(result::add)
                }
                at = body + length
            }
        }

        private inline fun records(start: Int, end: Int, onRecord: (type: Int, instance: Int, body: Int, length: Int) -> Unit) {
            var at = start
            while (at + 8 <= end) {
                val length = i32(at + 4)
                if (length < 0 || at + 8L + length > end) return
                onRecord(u16(at + 2), u16(at) shr 4, at + 8, length)
                at += 8 + length
            }
        }

        private fun text(type: Int, body: Int, length: Int): String? = when (type) {
            TEXT_CHARS_ATOM -> String(data, body, length, Charsets.UTF_16LE)
            TEXT_BYTES_ATOM -> String(data, body, length, Charsets.ISO_8859_1)
            else -> null
        }

        private fun u16(at: Int) = (data[at].toInt() and 0xFF) or ((data[at + 1].toInt() and 0xFF) shl 8)
        private fun i32(at: Int) = u16(at) or (u16(at + 2) shl 16)
    }

    private const val DOCUMENT = 1000
    private const val SLIDE = 1006
    private const val SLIDE_PERSIST_ATOM = 1011
    private const val OUTLINE_REF_ATOM = 3998
    private const val TEXT_CHARS_ATOM = 4000
    private const val TEXT_BYTES_ATOM = 4008
    private const val SLIDE_LIST_WITH_TEXT = 4080
    private const val PERSIST_DIRECTORY = 6002
    private const val ESCHER_TEXTBOX = 0xF00D
}
