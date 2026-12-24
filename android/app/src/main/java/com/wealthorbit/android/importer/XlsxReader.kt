package com.wealthorbit.android.importer

import java.io.InputStream
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import org.w3c.dom.Node

data class XlsxSheet(
    val name: String,
    val rows: List<List<String>>,
)

object XlsxReader {
    fun read(input: InputStream): List<XlsxSheet> {
        val entries = unzip(input)
        val shared = parseSharedStrings(entries["xl/sharedStrings.xml"])
        val workbook = entries["xl/workbook.xml"] ?: error("This file is not a valid Excel workbook")
        val rels = parseRels(entries["xl/_rels/workbook.xml.rels"])
        val sheets = mutableListOf<XlsxSheet>()
        val workbookDoc = parseXml(workbook)
        val sheetNodes = workbookDoc.getElementsByTagNameNS("*", "sheet")
        for (i in 0 until sheetNodes.length) {
            val sheet = sheetNodes.item(i) as Element
            val name = sheet.getAttribute("name").ifBlank { "Sheet${i + 1}" }
            val relId = sheet.getAttribute("r:id").ifBlank { sheet.getAttributeNS("http://schemas.openxmlformats.org/officeDocument/2006/relationships", "id") }
            val target = rels[relId] ?: continue
            val path = if (target.startsWith("/")) target.removePrefix("/") else "xl/${target.removePrefix("/")}"
            val xml = entries[path] ?: entries[target] ?: continue
            sheets += XlsxSheet(name, parseSheet(xml, shared))
        }
        if (sheets.isEmpty()) error("The Excel file has no readable sheets")
        return sheets
    }

    private fun unzip(input: InputStream): Map<String, ByteArray> {
        val files = mutableMapOf<String, ByteArray>()
        var total = 0
        ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (!entry.isDirectory) {
                    val bytes = zip.readBytes()
                    total += bytes.size
                    require(total <= MAX_UNCOMPRESSED_BYTES) { "Excel file is too large to import" }
                    files[entry.name.removePrefix("/")] = bytes
                }
                zip.closeEntry()
            }
        }
        if (files.keys.none { it.startsWith("xl/") }) error("This file is not an .xlsx workbook")
        return files
    }

    private const val MAX_UNCOMPRESSED_BYTES = 8 * 1024 * 1024

    private fun parseSharedStrings(xml: ByteArray?): List<String> {
        if (xml == null) return emptyList()
        val doc = parseXml(xml)
        val items = doc.getElementsByTagNameNS("*", "si")
        return (0 until items.length).map { index -> textContent(items.item(index)) }
    }

    private fun parseRels(xml: ByteArray?): Map<String, String> {
        if (xml == null) return emptyMap()
        val doc = parseXml(xml)
        val nodes = doc.getElementsByTagNameNS("*", "Relationship")
        return (0 until nodes.length).associate { index ->
            val node = nodes.item(index) as Element
            node.getAttribute("Id") to node.getAttribute("Target")
        }
    }

    private fun parseSheet(xml: ByteArray, shared: List<String>): List<List<String>> {
        val doc = parseXml(xml)
        val rows = doc.getElementsByTagNameNS("*", "row")
        val table = mutableListOf<List<String>>()
        for (i in 0 until rows.length) {
            val row = rows.item(i) as Element
            val cells = row.getElementsByTagNameNS("*", "c")
            val values = mutableMapOf<Int, String>()
            var maxCol = -1
            for (j in 0 until cells.length) {
                val cell = cells.item(j) as Element
                val col = columnIndex(cell.getAttribute("r"))
                values[col] = cellValue(cell, shared)
                if (col > maxCol) maxCol = col
            }
            table += if (maxCol < 0) emptyList() else (0..maxCol).map { values[it].orEmpty() }
        }
        return table
    }

    private fun cellValue(cell: Element, shared: List<String>): String {
        val type = cell.getAttribute("t")
        if (type == "inlineStr") return textContent(cell)
        val raw = childText(cell, "v")
        return when (type) {
            "s" -> raw.toIntOrNull()?.let { shared.getOrNull(it) }.orEmpty()
            "b" -> if (raw == "1") "TRUE" else "FALSE"
            else -> raw
        }.trim()
    }

    private fun childText(element: Element, tag: String): String {
        val nodes = element.getElementsByTagNameNS("*", tag)
        return if (nodes.length == 0) "" else nodes.item(0).textContent.orEmpty()
    }

    private fun textContent(node: Node): String {
        val texts = (node as? Element)?.getElementsByTagNameNS("*", "t") ?: return node.textContent.orEmpty().trim()
        if (texts.length == 0) return node.textContent.orEmpty().trim()
        return (0 until texts.length).joinToString("") { texts.item(it).textContent.orEmpty() }.trim()
    }

    private fun columnIndex(ref: String): Int {
        val letters = ref.takeWhile { it.isLetter() }.uppercase()
        if (letters.isEmpty()) return 0
        return letters.fold(0) { acc, ch -> acc * 26 + (ch - 'A' + 1) } - 1
    }

    private fun parseXml(bytes: ByteArray) =
        DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        }.newDocumentBuilder().parse(bytes.inputStream())
}
