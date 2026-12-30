package com.filemanager.app.data.document

import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset

data class TextContent(val lines: List<String>, val truncated: Boolean)

internal object TextDecoder {
    private const val MAX_BYTES = 2 * 1024 * 1024

    fun read(file: File, maxBytes: Int = MAX_BYTES): TextContent {
        val buffer = ByteArray(minOf(file.length(), maxBytes.toLong()).toInt())
        var filled = 0
        file.inputStream().use { input ->
            while (filled < buffer.size) {
                val read = input.read(buffer, filled, buffer.size - filled)
                if (read < 0) break
                filled += read
            }
        }
        val truncated = file.length() > filled
        return TextContent(decode(buffer.copyOf(filled), truncated).lines(), truncated)
    }

    fun decode(bytes: ByteArray, truncated: Boolean = false): String {
        fun startsWith(vararg prefix: Int) =
            bytes.size >= prefix.size && prefix.indices.all { bytes[it] == prefix[it].toByte() }
        return when {
            startsWith(0xEF, 0xBB, 0xBF) -> String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
            startsWith(0xFF, 0xFE) -> String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
            startsWith(0xFE, 0xFF) -> String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
            // A truncated read may end in the middle of a character, which strict decoding would reject.
            truncated -> strictUtf8(bytes.copyOf(lastCharacterBoundary(bytes)))
            else -> strictUtf8(bytes)
        }
    }

    private fun strictUtf8(bytes: ByteArray): String = try {
        Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
    } catch (_: CharacterCodingException) {
        String(bytes, Charset.forName("windows-1252"))
    }

    private fun lastCharacterBoundary(bytes: ByteArray): Int {
        var end = bytes.size
        while (end > 0 && bytes[end - 1].toInt() and 0xC0 == 0x80) end--
        return if (end > 0 && bytes[end - 1].toInt() and 0x80 != 0) end - 1 else bytes.size
    }
}

internal object CsvParser {
    fun parse(text: String, name: String, tabSeparated: Boolean): Sheet {
        val separator = if (tabSeparated) '\t' else detectSeparator(text)
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val cell = StringBuilder()
        var quoted = false
        var i = 0
        while (i < text.length && rows.size < MAX_ROWS) {
            val c = text[i]
            when {
                quoted && c == '"' && text.getOrNull(i + 1) == '"' -> { cell.append('"'); i++ }
                c == '"' && (quoted || cell.isEmpty()) -> quoted = !quoted
                quoted -> cell.append(c)
                c == separator -> { row += cell.toString(); cell.setLength(0) }
                c == '\n' -> {
                    row += cell.toString()
                    cell.setLength(0)
                    rows += row.take(MAX_COLUMNS)
                    row = mutableListOf()
                }
                c != '\r' -> cell.append(c)
            }
            i++
        }
        val truncated = i < text.length
        if (!truncated && (cell.isNotEmpty() || row.isNotEmpty())) rows += (row + cell.toString()).take(MAX_COLUMNS)
        return Sheet(name, rows, truncated)
    }

    private fun detectSeparator(text: String): Char {
        val firstLine = text.lineSequence().firstOrNull().orEmpty()
        return listOf(',', ';', '\t', '|').maxBy { candidate -> firstLine.count { it == candidate } }
    }
}
