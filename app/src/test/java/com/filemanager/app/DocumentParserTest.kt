package com.filemanager.app

import com.filemanager.app.data.document.CsvParser
import com.filemanager.app.data.document.DocBlock
import com.filemanager.app.data.document.DocumentRepository
import com.filemanager.app.data.document.TextDecoder
import com.filemanager.app.data.document.UnreadableDocumentException
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.test.runTest
import org.apache.poi.hssf.usermodel.HSSFWorkbook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DocumentParserTest {
    @get:Rule val temp = TemporaryFolder()
    private val documents = DocumentRepository()

    private fun zip(name: String, vararg parts: Pair<String, String>): File = temp.newFile(name).also { file ->
        ZipOutputStream(file.outputStream()).use { out ->
            parts.forEach { (path, content) -> out.putNextEntry(ZipEntry(path)); out.write(content.toByteArray()) }
        }
    }

    private val w = "xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\""
    private val r = "xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\""
    private val rels = "xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\""

    @Test fun `docx headings runs lists and tables`() = runTest {
        val file = zip(
            "a.docx",
            "word/styles.xml" to """<w:styles $w><w:style w:styleId="H"><w:name w:val="heading 2"/></w:style></w:styles>""",
            "word/numbering.xml" to """<w:numbering $w><w:abstractNum w:abstractNumId="0"><w:lvl w:ilvl="0">
                <w:numFmt w:val="decimal"/></w:lvl></w:abstractNum><w:num w:numId="1"><w:abstractNumId w:val="0"/></w:num></w:numbering>""",
            "word/document.xml" to """<w:document $w><w:body>
                <w:p><w:pPr><w:pStyle w:val="H"/></w:pPr><w:r><w:t>Title</w:t></w:r></w:p>
                <w:p><w:r><w:rPr><w:b/><w:i w:val="0"/></w:rPr><w:t>Bold</w:t></w:r><w:del><w:r><w:t>gone</w:t></w:r></w:del></w:p>
                <w:p><w:pPr><w:numPr><w:ilvl w:val="0"/><w:numId w:val="1"/></w:numPr></w:pPr><w:r><w:t>one</w:t></w:r></w:p>
                <w:p><w:pPr><w:numPr><w:ilvl w:val="0"/><w:numId w:val="1"/></w:numPr></w:pPr><w:r><w:t>two</w:t></w:r></w:p>
                <w:tbl><w:tr><w:tc><w:p><w:r><w:t>x</w:t></w:r></w:p></w:tc><w:tc><w:p><w:r><w:t>y</w:t></w:r></w:p></w:tc></w:tr></w:tbl>
                </w:body></w:document>""",
        )
        val blocks = documents.word(file.path).blocks
        val paragraphs = blocks.filterIsInstance<DocBlock.Paragraph>()
        assertEquals(listOf("Title", "Bold", "one", "two"), paragraphs.map { it.text })
        assertEquals(2, paragraphs[0].headingLevel)
        assertTrue(paragraphs[1].runs.single().bold && !paragraphs[1].runs.single().italic)
        assertEquals(listOf("1.", "2."), paragraphs.drop(2).map { it.listMarker })
        assertEquals(listOf(listOf("x", "y")), (blocks.last() as DocBlock.Table).rows)
    }

    @Test fun `xlsx values gaps dates and percent`() = runTest {
        val file = zip(
            "a.xlsx",
            "xl/workbook.xml" to """<workbook $r><sheets><sheet name="Data" sheetId="1" r:id="rId1"/></sheets></workbook>""",
            "xl/_rels/workbook.xml.rels" to """<Relationships $rels><Relationship Id="rId1" Target="worksheets/sheet1.xml"/></Relationships>""",
            "xl/sharedStrings.xml" to """<sst><si><r><t>Hel</t></r><r><t>lo</t></r></si></sst>""",
            "xl/styles.xml" to """<styleSheet><cellXfs><xf numFmtId="0"/><xf numFmtId="14"/><xf numFmtId="10"/></cellXfs></styleSheet>""",
            "xl/worksheets/sheet1.xml" to """<worksheet><sheetData>
                <row r="1"><c r="A1" t="s"><v>0</v></c><c r="C1"><v>0.1</v></c></row>
                <row r="3"><c r="A3" s="1"><v>45658</v></c><c r="B3" s="2"><v>0.25</v></c><c r="C3" t="b"><v>1</v></c></row>
                </sheetData></worksheet>""",
        )
        val sheet = documents.spreadsheet(file.path).sheets.single()
        assertEquals("Data", sheet.name)
        assertEquals(listOf(listOf("Hello", "", "0.1"), emptyList(), listOf("2025-01-01", "25%", "TRUE")), sheet.rows)
    }

    @Test fun `pptx slides keep presentation order`() = runTest {
        fun slide(title: String) = """<p:sld xmlns:p="p" xmlns:a="a"><p:cSld><p:spTree>
            <p:sp><p:nvSpPr><p:nvPr><p:ph type="title"/></p:nvPr></p:nvSpPr><p:txBody><a:p><a:r><a:t>$title</a:t></a:r></a:p></p:txBody></p:sp>
            <p:sp><p:nvSpPr><p:nvPr><p:ph idx="1"/></p:nvPr></p:nvSpPr><p:txBody><a:p><a:r><a:t>Point</a:t></a:r></a:p></p:txBody></p:sp>
            </p:spTree></p:cSld></p:sld>"""
        val file = zip(
            "a.pptx",
            "ppt/presentation.xml" to """<p:presentation xmlns:p="p" $r><p:sldIdLst><p:sldId id="256" r:id="b"/><p:sldId id="257" r:id="a"/></p:sldIdLst></p:presentation>""",
            "ppt/_rels/presentation.xml.rels" to """<Relationships $rels><Relationship Id="a" Target="slides/slide1.xml"/><Relationship Id="b" Target="slides/slide2.xml"/></Relationships>""",
            "ppt/slides/slide1.xml" to slide("Second"),
            "ppt/slides/slide2.xml" to slide("First"),
        )
        val slides = documents.presentation(file.path).slides
        assertEquals(listOf("First", "Second"), slides.map { it.title })
        assertEquals("•", (slides[0].blocks.single() as DocBlock.Paragraph).listMarker)
    }

    @Test fun `legacy xls is detected by content even when named xlsx`() = runTest {
        val file = temp.newFile("old.xlsx")
        HSSFWorkbook().use { book ->
            book.createSheet("S").createRow(0).createCell(1).setCellValue("value")
            file.outputStream().use(book::write)
        }
        assertEquals(listOf(listOf("", "value")), documents.spreadsheet(file.path).sheets.single().rows)
    }

    private fun legacy(extension: String) = File(javaClass.getResource("/legacy/sample.$extension")!!.toURI()).path

    @Test fun `binary office formats`() = runTest {
        val paragraphs = documents.word(legacy("doc")).blocks.filterIsInstance<DocBlock.Paragraph>()
        assertEquals("I am a test document", paragraphs.first().text)
        assertEquals(0x548DD4, paragraphs.first { "blue" in it.text }.runs.first().color)

        val slides = documents.presentation(legacy("ppt")).slides
        assertEquals(2, slides.size)
        assertEquals("Title of the first slide", slides[0].title)
        assertTrue(slides[1].blocks.isNotEmpty())

        assertEquals("Test spreadsheet", documents.spreadsheet(legacy("xls")).sheets.first().rows[0][0])
    }

    @Test fun `damaged file gives a typed error`() = runTest {
        val file = temp.newFile("bad.docx").apply { writeText("not a zip") }
        assertTrue(runCatching { documents.word(file.path) }.exceptionOrNull() is UnreadableDocumentException)
    }

    @Test fun `csv quotes and separators`() {
        val sheet = CsvParser.parse("a;b\n\"x;\"\"y\"\"\";\"line1\nline2\"\n", "f", tabSeparated = false)
        assertEquals(listOf(listOf("a", "b"), listOf("x;\"y\"", "line1\nline2")), sheet.rows)
    }

    @Test fun `text encodings`() {
        assertEquals("বাংলা", TextDecoder.decode("বাংলা".toByteArray()))
        assertEquals("café", TextDecoder.decode("café".toByteArray(Charsets.ISO_8859_1)))
        assertEquals("hi", TextDecoder.decode(byteArrayOf(-1, -2) + "hi".toByteArray(Charsets.UTF_16LE)))
        val cut = "aবা".toByteArray().let { it.copyOf(it.size - 1) }
        assertEquals("aব", TextDecoder.decode(cut, truncated = true))
    }
}
