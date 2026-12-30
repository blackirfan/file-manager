package com.filemanager.app.data.document

import java.io.ByteArrayInputStream
import java.io.File
import java.math.BigDecimal
import java.math.MathContext
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.helpers.DefaultHandler

internal const val MAX_ROWS = 5_000
internal const val MAX_COLUMNS = 200

/** Reads cell values from .xlsx. Sheets are streamed so that large files do not exhaust memory. */
internal object XlsxParser {
    private const val MAIN = "xl/workbook.xml"

    fun parse(file: File): Workbook = OoxmlPackage(file).use { pkg ->
        val workbook = pkg.xml(MAIN) ?: throw UnreadableDocumentException()
        val relations = pkg.relationships(MAIN)
        val strings = readSharedStrings(pkg)
        val formats = readCellFormats(pkg)
        val uses1904 = workbook.element("workbookPr")?.attr("date1904") in setOf("1", "true")
        val sheets = workbook.element("sheets")?.elements("sheet").orEmpty().mapNotNull { sheet ->
            val input = relations[sheet.relationAttr("id")]?.let(pkg::stream) ?: return@mapNotNull null
            val handler = SheetHandler(strings, formats, uses1904)
            try {
                input.use { parseSax(InputSource(it), handler) }
            } catch (_: StopParsing) {
                // Row limit reached.
            }
            Sheet(sheet.attr("name").orEmpty(), handler.rows, handler.truncated)
        }
        Workbook(sheets)
    }

    private fun parseSax(source: InputSource, handler: DefaultHandler) =
        SAXParserFactory.newInstance().apply { isNamespaceAware = true }.newSAXParser().parse(source, handler)

    private fun readSharedStrings(pkg: OoxmlPackage): List<String> {
        val result = mutableListOf<String>()
        val input = pkg.stream("xl/sharedStrings.xml") ?: return result
        input.use {
            parseSax(InputSource(it), object : SafeHandler() {
                private val text = StringBuilder()
                private var inText = false
                private var inPhonetic = false

                override fun startElement(uri: String?, localName: String, qName: String?, attributes: Attributes) {
                    when (localName) {
                        "si" -> text.setLength(0)
                        "rPh" -> inPhonetic = true
                        "t" -> inText = !inPhonetic
                    }
                }

                override fun characters(ch: CharArray, start: Int, length: Int) {
                    if (inText) text.append(ch, start, length)
                }

                override fun endElement(uri: String?, localName: String, qName: String?) {
                    when (localName) {
                        "si" -> result += text.toString()
                        "rPh" -> inPhonetic = false
                        "t" -> inText = false
                    }
                }
            })
        }
        return result
    }

    private enum class CellFormat { GENERAL, DATE, DATE_TIME, TIME, PERCENT }

    private fun readCellFormats(pkg: OoxmlPackage): List<CellFormat> {
        val styles = pkg.xml("xl/styles.xml") ?: return emptyList()
        val custom = styles.element("numFmts")?.elements("numFmt").orEmpty()
            .associate { it.attr("numFmtId")?.toIntOrNull() to it.attr("formatCode").orEmpty() }
        return styles.element("cellXfs")?.elements("xf").orEmpty().map { xf ->
            when (val id = xf.attr("numFmtId")?.toIntOrNull() ?: 0) {
                9, 10 -> CellFormat.PERCENT
                in 14..17 -> CellFormat.DATE
                22 -> CellFormat.DATE_TIME
                in 18..21, in 45..47 -> CellFormat.TIME
                else -> classify(custom[id].orEmpty())
            }
        }
    }

    private fun classify(code: String): CellFormat {
        val plain = code.substringBefore(';').lowercase().replace(Regex("\"[^\"]*\"|\\[[^\\]]*]|\\\\."), "")
        val hasDate = plain.any { it == 'y' || it == 'd' }
        val hasTime = plain.any { it == 'h' || it == 's' }
        return when {
            '%' in plain -> CellFormat.PERCENT
            hasDate && hasTime -> CellFormat.DATE_TIME
            hasDate -> CellFormat.DATE
            hasTime -> CellFormat.TIME
            else -> CellFormat.GENERAL
        }
    }

    private class StopParsing : SAXException()

    private open class SafeHandler : DefaultHandler() {
        override fun resolveEntity(publicId: String?, systemId: String?) = InputSource(ByteArrayInputStream(ByteArray(0)))
    }

    private class SheetHandler(
        private val strings: List<String>,
        private val formats: List<CellFormat>,
        private val uses1904: Boolean,
    ) : SafeHandler() {
        val rows = mutableListOf<List<String>>()
        var truncated = false
            private set

        private var row = mutableListOf<String>()
        private var column = 0
        private var type = ""
        private var format = CellFormat.GENERAL
        private val value = StringBuilder()
        private var inValue = false

        override fun startElement(uri: String?, localName: String, qName: String?, attributes: Attributes) {
            when (localName) {
                "row" -> {
                    val index = attributes.getValue("r")?.toIntOrNull()?.minus(1) ?: rows.size
                    if (index >= MAX_ROWS || rows.size >= MAX_ROWS) {
                        truncated = true
                        throw StopParsing()
                    }
                    while (rows.size < index) rows += emptyList<String>()
                    row = mutableListOf()
                }
                "c" -> {
                    column = attributes.getValue("r")?.let(::columnIndex) ?: row.size
                    type = attributes.getValue("t").orEmpty()
                    format = attributes.getValue("s")?.toIntOrNull()?.let(formats::getOrNull) ?: CellFormat.GENERAL
                    value.setLength(0)
                }
                "v", "t" -> inValue = true
            }
        }

        override fun characters(ch: CharArray, start: Int, length: Int) {
            if (inValue) value.append(ch, start, length)
        }

        override fun endElement(uri: String?, localName: String, qName: String?) {
            when (localName) {
                "v", "t" -> inValue = false
                "c" -> if (value.isNotEmpty()) {
                    if (column >= MAX_COLUMNS) {
                        truncated = true
                    } else {
                        while (row.size <= column) row += ""
                        row[column] = display(value.toString())
                    }
                }
                "row" -> rows += row
            }
        }

        private fun display(raw: String): String = when (type) {
            "s" -> raw.toIntOrNull()?.let(strings::getOrNull).orEmpty()
            "b" -> if (raw == "1") "TRUE" else "FALSE"
            "str", "inlineStr", "e", "d" -> raw
            else -> number(raw)
        }

        private fun number(raw: String): String {
            val number = raw.toDoubleOrNull() ?: return raw
            return when (format) {
                CellFormat.GENERAL -> plain(number)
                CellFormat.PERCENT -> plain(number * 100) + "%"
                CellFormat.DATE -> dateTime(number).format(DATE)
                CellFormat.DATE_TIME -> dateTime(number).format(DATE_TIME)
                CellFormat.TIME -> dateTime(number).format(TIME)
            }
        }

        private fun plain(number: Double) =
            BigDecimal(number).round(MathContext(12)).stripTrailingZeros().toPlainString()

        private fun dateTime(serial: Double): LocalDateTime {
            // Excel wrongly treats 1900 as a leap year, so serials before March 1900 are shifted by one day.
            val epoch = when {
                uses1904 -> LocalDateTime.of(1904, 1, 1, 0, 0)
                serial < 60 -> LocalDateTime.of(1899, 12, 31, 0, 0)
                else -> LocalDateTime.of(1899, 12, 30, 0, 0)
            }
            return epoch.plusSeconds(Math.round(serial * 86_400))
        }
    }

    private fun columnIndex(reference: String): Int =
        reference.takeWhile(Char::isLetter).uppercase(Locale.ROOT).fold(0) { acc, c -> acc * 26 + (c - 'A' + 1) } - 1

    private val DATE = DateTimeFormatter.ISO_LOCAL_DATE
    private val TIME = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.ROOT)
    private val DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.ROOT)
}
