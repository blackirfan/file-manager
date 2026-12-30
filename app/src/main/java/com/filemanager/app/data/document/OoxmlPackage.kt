package com.filemanager.app.data.document

import java.io.ByteArrayInputStream
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipFile
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource

/** Reads parts of an Office Open XML file (.docx, .xlsx, .pptx), which is a zip of XML documents. */
internal class OoxmlPackage(file: File) : Closeable {
    private val zip = ZipFile(file)

    fun xml(part: String): Element? {
        val bytes = bytes(part, MAX_XML_BYTES) ?: return null
        val builder = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder()
        // Never load external entities from an untrusted document.
        builder.setEntityResolver { _, _ -> InputSource(ByteArrayInputStream(ByteArray(0))) }
        return builder.parse(ByteArrayInputStream(bytes)).documentElement
    }

    fun stream(part: String): InputStream? = zip.getEntry(part)?.let(zip::getInputStream)

    fun bytes(part: String, limit: Int = MAX_IMAGE_BYTES): ByteArray? {
        val input = stream(part) ?: return null
        return input.use {
            val output = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            while (true) {
                val read = it.read(buffer)
                if (read < 0) break
                if (output.size() + read > limit) throw IOException("Part $part is too large")
                output.write(buffer, 0, read)
            }
            output.toByteArray()
        }
    }

    fun imageBytes(part: String?): ByteArray? = part?.let { runCatching { bytes(it) }.getOrNull() }

    /** Relationship id -> absolute part name. */
    fun relationships(part: String): Map<String, String> {
        val folder = part.substringBeforeLast('/', "")
        val root = xml("$folder/_rels/${part.substringAfterLast('/')}.rels".trimStart('/')) ?: return emptyMap()
        return root.elements("Relationship")
            .filter { it.getAttribute("TargetMode") != "External" }
            .associate { it.getAttribute("Id") to resolve(folder, it.getAttribute("Target")) }
    }

    private fun resolve(folder: String, target: String): String {
        if (target.startsWith('/')) return target.drop(1)
        val parts = ArrayDeque(folder.split('/').filter(String::isNotEmpty))
        for (segment in target.split('/')) {
            when (segment) {
                ".." -> parts.removeLastOrNull()
                ".", "" -> Unit
                else -> parts += segment
            }
        }
        return parts.joinToString("/")
    }

    override fun close() = zip.close()

    private companion object {
        const val MAX_XML_BYTES = 40 * 1024 * 1024
        const val MAX_IMAGE_BYTES = 12 * 1024 * 1024
    }
}

internal val Node.local: String get() = localName ?: nodeName.substringAfter(':')

internal fun Element.elements(): List<Element> = buildList {
    var node = firstChild
    while (node != null) {
        if (node is Element) add(node)
        node = node.nextSibling
    }
}

internal fun Element.elements(name: String): List<Element> = elements().filter { it.local == name }

internal fun Element.element(name: String): Element? = elements().firstOrNull { it.local == name }

/** Depth-first descendants with the given local name, not descending into matches. */
internal fun Element.descendants(name: String): List<Element> =
    elements().flatMap { if (it.local == name) listOf(it) else it.descendants(name) }

/** Attribute lookup by local name, ignoring the namespace prefix. */
internal fun Element.attr(name: String): String? {
    for (i in 0 until attributes.length) {
        val attribute = attributes.item(i)
        if (attribute.local == name) return attribute.nodeValue
    }
    return null
}

/** Attribute in the relationships namespace, e.g. `r:id` or `r:embed`. */
internal fun Element.relationAttr(name: String): String? {
    for (i in 0 until attributes.length) {
        val attribute = attributes.item(i)
        if (attribute.local == name && attribute.namespaceURI?.endsWith("/relationships") == true) return attribute.nodeValue
    }
    return null
}
