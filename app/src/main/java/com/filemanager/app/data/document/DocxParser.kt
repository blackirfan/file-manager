package com.filemanager.app.data.document

import java.io.File
import org.w3c.dom.Element

/** Converts .docx into display blocks: headings, styled text, lists, tables and images. */
internal object DocxParser {
    private const val MAIN = "word/document.xml"

    fun parse(file: File): RichDocument = OoxmlPackage(file).use { pkg ->
        val body = pkg.xml(MAIN)?.element("body") ?: throw UnreadableDocumentException()
        Reader(pkg).read(body)
    }

    private class Reader(private val pkg: OoxmlPackage) {
        private val relations = pkg.relationships(MAIN)
        private val headingStyles = readHeadingStyles()
        private val numbering = Numbering(pkg.xml("word/numbering.xml"))
        private val blocks = mutableListOf<DocBlock>()

        fun read(body: Element): RichDocument {
            readContainer(body)
            return RichDocument(blocks)
        }

        private fun readContainer(container: Element) {
            for (child in container.elements()) {
                when (child.local) {
                    "p" -> readParagraph(child)
                    "tbl" -> readTable(child)
                    "sdt" -> child.element("sdtContent")?.let(::readContainer)
                    "ins", "customXml", "smartTag" -> readContainer(child)
                }
            }
        }

        private fun readParagraph(element: Element) {
            val properties = element.element("pPr")
            val styleId = properties?.element("pStyle")?.attr("val")
            val heading = properties?.element("outlineLvl")?.attr("val")?.toIntOrNull()?.plus(1)?.takeIf { it in 1..6 }
                ?: headingStyles[styleId] ?: 0
            val number = properties?.element("numPr")
            val level = number?.element("ilvl")?.attr("val")?.toIntOrNull() ?: 0
            val marker = number?.element("numId")?.attr("val")?.let { numbering.next(it, level) }

            val runs = mutableListOf<TextRun>()
            val attachments = mutableListOf<DocBlock>()
            readInline(element, runs, attachments)
            blocks += DocBlock.Paragraph(
                runs = runs,
                headingLevel = heading,
                alignment = when (properties?.element("jc")?.attr("val")) {
                    "center" -> TextAlignment.CENTER
                    "right", "end" -> TextAlignment.END
                    "both" -> TextAlignment.JUSTIFY
                    else -> TextAlignment.START
                },
                listMarker = marker,
                indentLevel = if (marker != null) level else 0,
            )
            blocks += attachments
        }

        private fun readInline(parent: Element, runs: MutableList<TextRun>, attachments: MutableList<DocBlock>) {
            for (child in parent.elements()) {
                when (child.local) {
                    "r" -> readRun(child, runs, attachments)
                    // "del" is intentionally absent: tracked deletions are not part of the text.
                    "hyperlink", "ins", "smartTag", "fldSimple", "customXml" -> readInline(child, runs, attachments)
                    "sdt" -> child.element("sdtContent")?.let { readInline(it, runs, attachments) }
                }
            }
        }

        private fun readRun(run: Element, runs: MutableList<TextRun>, attachments: MutableList<DocBlock>) {
            val properties = run.element("rPr")
            val text = StringBuilder()
            fun visit(parent: Element) {
                for (child in parent.elements()) {
                    when (child.local) {
                        "t" -> text.append(child.textContent)
                        "tab" -> text.append('\t')
                        "br", "cr" -> text.append('\n')
                        "noBreakHyphen" -> text.append('-')
                        "drawing", "pict" -> readDrawing(child, attachments)
                        "AlternateContent" -> (child.element("Choice") ?: child.element("Fallback"))?.let(::visit)
                    }
                }
            }
            visit(run)
            if (text.isEmpty() || properties.isOn("vanish")) return
            runs += TextRun(
                text = text.toString(),
                bold = properties.isOn("b"),
                italic = properties.isOn("i"),
                underline = properties?.element("u")?.attr("val").let { it != null && it != "none" },
                strike = properties.isOn("strike"),
                color = properties?.element("color")?.attr("val")?.toIntOrNull(16),
                sizePt = properties?.element("sz")?.attr("val")?.toFloatOrNull()?.div(2),
            )
        }

        private fun readDrawing(drawing: Element, attachments: MutableList<DocBlock>) {
            val ids = drawing.descendants("blip").mapNotNull { it.relationAttr("embed") } +
                drawing.descendants("imagedata").mapNotNull { it.relationAttr("id") }
            ids.mapNotNull { pkg.imageBytes(relations[it]) }.forEach { attachments += DocBlock.Image(it) }
            // Text boxes are shown below the paragraph they are anchored to.
            for (box in drawing.descendants("txbxContent")) {
                for (paragraph in box.descendants("p")) {
                    val runs = mutableListOf<TextRun>()
                    readInline(paragraph, runs, attachments)
                    if (runs.isNotEmpty()) attachments += DocBlock.Paragraph(runs)
                }
            }
        }

        private fun readTable(table: Element) {
            val rows = table.elements("tr").map { row ->
                row.elements("tc").flatMap { cell ->
                    val text = cell.descendants("p").joinToString("\n") { p ->
                        p.descendants("t").joinToString("") { it.textContent }
                    }
                    val span = cell.element("tcPr")?.element("gridSpan")?.attr("val")?.toIntOrNull()?.coerceIn(1, 64) ?: 1
                    listOf(text) + List(span - 1) { "" }
                }
            }
            if (rows.isNotEmpty()) blocks += DocBlock.Table(rows)
        }

        private fun readHeadingStyles(): Map<String, Int> {
            val styles = pkg.xml("word/styles.xml") ?: return emptyMap()
            return styles.elements("style").mapNotNull { style ->
                val id = style.attr("styleId") ?: return@mapNotNull null
                val name = style.element("name")?.attr("val")?.lowercase().orEmpty()
                val level = when {
                    name == "title" -> 1
                    name == "subtitle" -> 3
                    name.startsWith("heading ") -> name.removePrefix("heading ").trim().toIntOrNull()?.coerceIn(1, 6)
                    else -> null
                }
                level?.let { id to it }
            }.toMap()
        }
    }

    private fun Element?.isOn(property: String): Boolean {
        val element = this?.element(property) ?: return false
        return element.attr("val") !in setOf("0", "false", "off")
    }

    private class Numbering(root: Element?) {
        private val formats: Map<String, Map<Int, String>>
        private val counters = mutableMapOf<String, IntArray>()

        init {
            val abstract = root?.elements("abstractNum").orEmpty().associate { definition ->
                definition.attr("abstractNumId") to definition.elements("lvl").associate { level ->
                    (level.attr("ilvl")?.toIntOrNull() ?: 0) to (level.element("numFmt")?.attr("val") ?: "decimal")
                }
            }
            formats = root?.elements("num").orEmpty().mapNotNull { num ->
                val id = num.attr("numId") ?: return@mapNotNull null
                id to abstract[num.element("abstractNumId")?.attr("val")].orEmpty()
            }.toMap()
        }

        fun next(id: String, level: Int): String? {
            if (id == "0" || level !in 0..8) return null
            val counter = counters.getOrPut(id) { IntArray(9) }
            counter[level]++
            counter.fill(0, level + 1)
            val value = counter[level]
            return when (formats[id]?.get(level) ?: "bullet") {
                "bullet", "none" -> if (level % 2 == 0) "•" else "◦"
                "lowerLetter" -> "${letters(value).lowercase()}."
                "upperLetter" -> "${letters(value)}."
                "lowerRoman" -> "${roman(value).lowercase()}."
                "upperRoman" -> "${roman(value)}."
                else -> "$value."
            }
        }

        private fun letters(value: Int): String {
            var rest = value
            val result = StringBuilder()
            while (rest > 0) {
                rest--
                result.insert(0, 'A' + rest % 26)
                rest /= 26
            }
            return result.toString()
        }

        private fun roman(value: Int): String {
            var rest = value
            val result = StringBuilder()
            for ((number, symbol) in romanDigits) while (rest >= number) {
                result.append(symbol)
                rest -= number
            }
            return result.toString()
        }

        private companion object {
            val romanDigits = listOf(
                1000 to "M", 900 to "CM", 500 to "D", 400 to "CD", 100 to "C", 90 to "XC",
                50 to "L", 40 to "XL", 10 to "X", 9 to "IX", 5 to "V", 4 to "IV", 1 to "I",
            )
        }
    }
}
