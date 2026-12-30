package com.filemanager.app.data.document

import java.io.IOException

data class TextRun(
    val text: String,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val strike: Boolean = false,
    /** RGB without alpha, or null for the default text colour. */
    val color: Int? = null,
    val sizePt: Float? = null,
)

enum class TextAlignment { START, CENTER, END, JUSTIFY }

sealed interface DocBlock {
    data class Paragraph(
        val runs: List<TextRun>,
        /** 0 = body text, 1..6 = heading level. */
        val headingLevel: Int = 0,
        val alignment: TextAlignment = TextAlignment.START,
        val listMarker: String? = null,
        val indentLevel: Int = 0,
    ) : DocBlock {
        val text: String get() = runs.joinToString("") { it.text }
    }

    data class Table(val rows: List<List<String>>) : DocBlock

    class Image(val bytes: ByteArray) : DocBlock
}

data class RichDocument(val blocks: List<DocBlock>)

data class Sheet(val name: String, val rows: List<List<String>>, val truncated: Boolean = false)

data class Workbook(val sheets: List<Sheet>)

data class Slide(val title: String?, val blocks: List<DocBlock>)

data class SlideDeck(val slides: List<Slide>)

/** The file is damaged, encrypted or not really the format its extension claims. */
class UnreadableDocumentException(cause: Throwable? = null) : IOException("Unreadable document", cause)
