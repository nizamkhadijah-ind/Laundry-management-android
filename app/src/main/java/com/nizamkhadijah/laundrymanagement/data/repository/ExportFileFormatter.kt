package com.nizamkhadijah.laundrymanagement.data.repository

import com.nizamkhadijah.laundrymanagement.domain.model.ReportExportFormat
import java.io.BufferedWriter
import java.io.FilterOutputStream
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets
import java.text.Normalizer
import java.util.Locale
import java.util.TreeMap
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Streams paginated tabular export rows into CSV, XLSX (OOXML ZIP), or PDF 1.4
 * with bounded page memory (no full-dataset or full-document RAM buffering).
 */
internal object ExportFileFormatter {

    private const val PDF_LINES_PER_PAGE = 44
    private const val PDF_MAX_CHARS_PER_LINE = 110
    private val NUMERIC_NOMINAL_REGEX = Regex("^-?\\d+(\\.\\d+)?$")

    private val WIN_ANSI_EXTENDED: Map<Int, Int> = mapOf(
        0x20AC to 0x80, // €
        0x201A to 0x82, // ‚
        0x0192 to 0x83, // ƒ
        0x201E to 0x84, // „
        0x2026 to 0x85, // …
        0x2020 to 0x86, // †
        0x2021 to 0x87, // ‡
        0x02C6 to 0x88, // ˆ
        0x2030 to 0x89, // ‰
        0x0160 to 0x8A, // Š
        0x2039 to 0x8B, // ‹
        0x0152 to 0x8C, // Œ
        0x017D to 0x8E, // Ž
        0x2018 to 0x91, // ‘
        0x2019 to 0x92, // ’
        0x201C to 0x93, // “
        0x201D to 0x94, // ”
        0x2022 to 0x95, // •
        0x2013 to 0x96, // –
        0x2014 to 0x97, // —
        0x02DC to 0x98, // ˜
        0x2122 to 0x99, // ™
        0x0161 to 0x9A, // š
        0x203A to 0x9B, // ›
        0x0153 to 0x9C, // œ
        0x017E to 0x9E, // ž
        0x0178 to 0x9F  // Ÿ
    )

    fun writeExport(
        outputStream: OutputStream,
        format: ReportExportFormat,
        title: String,
        headers: List<String>,
        rowPages: Sequence<List<List<String>>>
    ) {
        when (format) {
            ReportExportFormat.CSV -> writeCsv(outputStream, headers, rowPages)
            ReportExportFormat.XLSX -> writeXlsx(outputStream, headers, rowPages)
            ReportExportFormat.PDF -> writePdf(outputStream, title, headers, rowPages)
        }
    }

    private fun writeCsv(
        outputStream: OutputStream,
        headers: List<String>,
        rowPages: Sequence<List<List<String>>>
    ) {
        val writer = BufferedWriter(OutputStreamWriter(outputStream, StandardCharsets.UTF_8))
        writer.append(headers.joinToString(",") { escapeCsv(it) })
        writer.append('\n')
        for (page in rowPages) {
            for (row in page) {
                writer.append(row.joinToString(",") { escapeCsv(it) })
                writer.append('\n')
            }
        }
        writer.flush()
    }

    /**
     * Neutralizes spreadsheet formula injection (=, +, -, @, leading tab/CR/LF or leading spaces
     * before formula prefixes) while keeping genuine numeric nominals (e.g. 50000, -5000) intact,
     * preserving Unicode, and applying valid RFC 4180 quoting/escaping.
     */
    internal fun escapeCsv(value: String): String {
        val neutralized = if (value.isNotEmpty() && !NUMERIC_NOMINAL_REGEX.matches(value)) {
            val first = value[0]
            val trimmedFirst = value.trimStart().firstOrNull()
            val isFormulaRisk = first == '=' ||
                first == '+' ||
                first == '-' ||
                first == '@' ||
                first == '\t' ||
                first == '\r' ||
                first == '\n' ||
                trimmedFirst == '=' ||
                trimmedFirst == '+' ||
                trimmedFirst == '-' ||
                trimmedFirst == '@'
            if (isFormulaRisk) "'$value" else value
        } else {
            value
        }

        val needsQuotes = neutralized.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
        return if (!needsQuotes) {
            neutralized
        } else {
            "\"${neutralized.replace("\"", "\"\"")}\""
        }
    }

    private fun writeXlsx(
        outputStream: OutputStream,
        headers: List<String>,
        rowPages: Sequence<List<List<String>>>
    ) {
        ZipOutputStream(outputStream, StandardCharsets.UTF_8).use { zip ->
            writeZipEntry(
                zip,
                "[Content_Types].xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
  <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
</Types>""".trimIndent()
            )
            writeZipEntry(
                zip,
                "_rels/.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>""".trimIndent()
            )
            writeZipEntry(
                zip,
                "xl/workbook.xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
  <sheets>
    <sheet name="Laporan" sheetId="1" r:id="rId1"/>
  </sheets>
</workbook>""".trimIndent()
            )
            writeZipEntry(
                zip,
                "xl/_rels/workbook.xml.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
</Relationships>""".trimIndent()
            )

            zip.putNextEntry(ZipEntry("xl/worksheets/sheet1.xml"))
            val sheetWriter = BufferedWriter(OutputStreamWriter(zip, StandardCharsets.UTF_8))
            sheetWriter.write("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
            sheetWriter.write("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>""")

            var rowIndex = 1
            writeXlsxRow(sheetWriter, rowIndex++, headers)
            for (page in rowPages) {
                for (row in page) {
                    writeXlsxRow(sheetWriter, rowIndex++, row)
                }
            }

            sheetWriter.write("</sheetData></worksheet>")
            sheetWriter.flush()
            zip.closeEntry()
        }
    }

    private fun writeZipEntry(zip: ZipOutputStream, name: String, content: String) {
        zip.putNextEntry(ZipEntry(name))
        zip.write(content.toByteArray(StandardCharsets.UTF_8))
        zip.closeEntry()
    }

    private fun writeXlsxRow(writer: BufferedWriter, rowIdx: Int, cells: List<String>) {
        writer.write("<row r=\"$rowIdx\">")
        cells.forEachIndexed { colIdx, value ->
            val colRef = columnLetter(colIdx) + rowIdx
            val numeric = value.toLongOrNull()
            if (numeric != null && value == numeric.toString() && value.length <= 15) {
                writer.write("<c r=\"$colRef\"><v>$numeric</v></c>")
            } else {
                writer.write("<c r=\"$colRef\" t=\"inlineStr\"><is><t>${escapeXml(value)}</t></is></c>")
            }
        }
        writer.write("</row>")
    }

    private fun columnLetter(zeroBasedIndex: Int): String {
        var idx = zeroBasedIndex
        val sb = StringBuilder()
        while (idx >= 0) {
            sb.append(('A'.code + (idx % 26)).toChar())
            idx = (idx / 26) - 1
        }
        return sb.reverse().toString()
    }

    private fun escapeXml(value: String): String = buildString(value.length) {
        for (ch in value) {
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&apos;")
                else -> if (ch.code >= 0x20 || ch == '\t' || ch == '\n' || ch == '\r') append(ch)
            }
        }
    }

    /**
     * Truly streaming PDF 1.4 writer:
     * - Streams one page at a time (max 44 lines per bounded page buffer) straight to [outputStream].
     * - Never materializes all rows or the entire PDF byte array in RAM.
     * - Writes object 2 (/Pages) after streaming pages, then builds an exact sorted xref table.
     * - Uses /WinAnsiEncoding with NFC normalization and PDF octal escapes (\ddd) for Latin/Indonesian punctuation.
     */
    private fun writePdf(
        outputStream: OutputStream,
        title: String,
        headers: List<String>,
        rowPages: Sequence<List<List<String>>>
    ) {
        val countingOut = CountingOutputStream(outputStream)
        val objectOffsets = TreeMap<Int, Long>()
        val pageObjIds = mutableListOf<Int>()
        val pageBuffer = ArrayList<String>(PDF_LINES_PER_PAGE)
        val streamBuilder = StringBuilder(4096)

        fun writeAscii(text: String) {
            countingOut.write(text.toByteArray(StandardCharsets.US_ASCII))
        }

        fun writeObject(id: Int, body: String) {
            objectOffsets[id] = countingOut.bytesWritten
            writeAscii("$id 0 obj\n$body\nendobj\n")
        }

        var nextObjId = 4

        fun flushPageBuffer() {
            if (pageBuffer.isEmpty()) return

            val pageObjId = nextObjId++
            val contentObjId = nextObjId++
            pageObjIds.add(pageObjId)

            streamBuilder.setLength(0)
            streamBuilder.append("BT\n/F1 10 Tf\n40 800 Td\n16 TL\n")
            for (idx in 0 until pageBuffer.size) {
                val escapedLine = encodePdfWinAnsiLiteral(pageBuffer[idx], PDF_MAX_CHARS_PER_LINE)
                if (idx == 0) {
                    streamBuilder.append('(').append(escapedLine).append(") Tj\n")
                } else {
                    streamBuilder.append("T* (").append(escapedLine).append(") Tj\n")
                }
            }
            streamBuilder.append("ET\n")
            val contentBytes = streamBuilder.toString().toByteArray(StandardCharsets.US_ASCII)

            writeObject(
                pageObjId,
                "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Resources << /Font << /F1 3 0 R >> >> /Contents $contentObjId 0 R >>"
            )

            objectOffsets[contentObjId] = countingOut.bytesWritten
            writeAscii("$contentObjId 0 obj\n<< /Length ${contentBytes.size} >>\nstream\n")
            countingOut.write(contentBytes)
            writeAscii("endstream\nendobj\n")

            countingOut.flush()
            pageBuffer.clear()
        }

        fun appendLine(line: String) {
            pageBuffer.add(line)
            if (pageBuffer.size >= PDF_LINES_PER_PAGE) {
                flushPageBuffer()
            }
        }

        // PDF 1.4 header + binary comment marker
        writeAscii("%PDF-1.4\n%")
        countingOut.write(byteArrayOf(0xE2.toByte(), 0xE3.toByte(), 0xCF.toByte(), 0xD3.toByte()))
        writeAscii("\n")

        // Fixed IDs 1 (/Catalog) and 3 (/Font); ID 2 (/Pages) is written after streaming all pages.
        writeObject(1, "<< /Type /Catalog /Pages 2 0 R >>")
        writeObject(3, "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>")

        appendLine(title)
        appendLine(headers.joinToString(" | "))
        appendLine("-".repeat(72))

        var hasDataRows = false
        for (page in rowPages) {
            for (row in page) {
                hasDataRows = true
                appendLine(row.joinToString(" | "))
            }
        }
        if (!hasDataRows) {
            appendLine("(Tidak ada data pada periode ini)")
        }

        flushPageBuffer()

        val kids = pageObjIds.joinToString(" ") { "$it 0 R" }
        writeObject(2, "<< /Type /Pages /Kids [$kids] /Count ${pageObjIds.size} >>")

        val xrefOffset = countingOut.bytesWritten
        val totalObjects = nextObjId
        writeAscii("xref\n0 $totalObjects\n0000000000 65535 f \n")
        for (id in 1 until totalObjects) {
            val offset = objectOffsets[id]
                ?: error("Missing PDF object offset for object $id")
            writeAscii(String.format(Locale.US, "%010d 00000 n \n", offset))
        }
        writeAscii("trailer\n<< /Size $totalObjects /Root 1 0 R >>\nstartxref\n$xrefOffset\n%%EOF\n")
        countingOut.flush()
    }

    internal fun encodePdfWinAnsiLiteral(raw: String, maxChars: Int = PDF_MAX_CHARS_PER_LINE): String {
        val normalized = Normalizer.normalize(raw, Normalizer.Form.NFC)
        val out = StringBuilder(minOf(normalized.length, maxChars) + 16)
        var emitted = 0
        var i = 0
        while (i < normalized.length && emitted < maxChars) {
            val cp = normalized.codePointAt(i)
            i += Character.charCount(cp)

            val winAnsiByte = when (cp) {
                0x00A0, 0x0009, 0x000A, 0x000D -> 0x20
                0x200B, 0x200C, 0x200D, 0xFEFF -> null // zero-width invisible chars
                in 0x20..0x7E -> cp
                in 0xA1..0xFF -> cp
                else -> WIN_ANSI_EXTENDED[cp] ?: '?'.code
            }
            if (winAnsiByte == null) continue

            when (winAnsiByte) {
                '\\'.code -> out.append("\\\\")
                '('.code -> out.append("\\(")
                ')'.code -> out.append("\\)")
                in 0x20..0x7E -> out.append(winAnsiByte.toChar())
                else -> {
                    out.append('\\')
                    out.append(((winAnsiByte ushr 6) and 7))
                    out.append(((winAnsiByte ushr 3) and 7))
                    out.append((winAnsiByte and 7))
                }
            }
            emitted++
        }
        return out.toString()
    }

    private class CountingOutputStream(delegate: OutputStream) : FilterOutputStream(delegate) {
        var bytesWritten: Long = 0L
            private set

        override fun write(b: Int) {
            out.write(b)
            bytesWritten++
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            out.write(b, off, len)
            bytesWritten += len
        }

        override fun close() {
            flush()
        }
    }
}
