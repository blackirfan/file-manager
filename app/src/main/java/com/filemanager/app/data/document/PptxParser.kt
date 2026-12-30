package com.filemanager.app.data.document

import java.io.File
import org.w3c.dom.Element

/** Extracts the text, tables and pictures of each slide, in reading order. Exact slide layout is not reproduced. */
internal object PptxParser {
    private const val MAIN = "ppt/presentation.xml"

    fun parse(file: File): SlideDeck = OoxmlPackage(file).use { pkg ->
        val presentation = pkg.xml(MAIN) ?: throw UnreadableDocumentException()
        val relations = pkg.relationships(MAIN)
        val slides = presentation.element("sldIdLst")?.elements("sldId").orEmpty().mapNotNull { id ->
            relations[id.relationAttr("id")]?.let { readSlide(pkg, it) }
        }
        SlideDeck(slides)
    }

    private fun readSlide(pkg: OoxmlPackage, part: String): Slide? {
        val tree = pkg.xml(part)?.element("cSld")?.element("spTree") ?: return null
        val relations = pkg.relationships(part)
        var title: String? = null
        val blocks = mutableListOf<DocBlock>()

        fun visit(container: Element) {
            for (shape in container.elements()) {
                when (shape.local) {
                    "grpSp" -> visit(shape)
                    "AlternateContent" -> (shape.element("Choice") ?: shape.element("Fallback"))?.let(::visit)
                    "pic" -> shape.descendants("blip").firstOrNull()?.relationAttr("embed")
                        ?.let { pkg.imageBytes(relations[it]) }?.let { blocks += DocBlock.Image(it) }
                    "graphicFrame" -> shape.descendants("tbl").forEach { blocks += readTable(it) }
                    "sp" -> {
                        val placeholder = shape.element("nvSpPr")?.element("nvPr")?.element("ph")
                        val type = placeholder?.attr("type")
                        if (type in ignoredPlaceholders) continue
                        val body = shape.element("txBody") ?: continue
                        if (title == null && (type == "title" || type == "ctrTitle")) {
                            title = body.elements("p").joinToString(" ", transform = ::plainText).trim().ifEmpty { null }
                        } else {
                            // Content placeholders are bulleted by default; free text boxes are not.
                            val bulleted = placeholder != null && type != "subTitle"
                            body.elements("p").mapNotNullTo(blocks) { readParagraph(it, bulleted) }
                        }
                    }
                }
            }
        }
        visit(tree)
        return Slide(title, blocks)
    }

    private fun readParagraph(paragraph: Element, bulleted: Boolean): DocBlock.Paragraph? {
        val properties = paragraph.element("pPr")
        val runs = paragraph.elements().mapNotNull { child ->
            when (child.local) {
                "br" -> TextRun("\n")
                "r", "fld" -> {
                    val style = child.element("rPr")
                    TextRun(
                        text = child.element("t")?.textContent.orEmpty(),
                        bold = style?.attr("b") == "1",
                        italic = style?.attr("i") == "1",
                        underline = style?.attr("u").let { it != null && it != "none" },
                    )
                }
                else -> null
            }
        }
        if (runs.all { it.text.isBlank() }) return null
        val hasBullet = properties?.element("buNone") == null &&
            (bulleted || properties?.element("buChar") != null || properties?.element("buAutoNum") != null)
        return DocBlock.Paragraph(
            runs = runs,
            listMarker = if (hasBullet) "•" else null,
            indentLevel = properties?.attr("lvl")?.toIntOrNull()?.coerceIn(0, 8) ?: 0,
        )
    }

    private fun readTable(table: Element) = DocBlock.Table(
        table.elements("tr").map { row ->
            row.elements("tc").map { cell -> cell.descendants("p").joinToString("\n", transform = ::plainText) }
        },
    )

    private fun plainText(paragraph: Element) = paragraph.descendants("t").joinToString("") { it.textContent }

    private val ignoredPlaceholders = setOf("sldNum", "dt", "ftr")
}
