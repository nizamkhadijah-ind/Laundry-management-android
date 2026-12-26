package com.nizamkhadijah.laundrymanagement.data.repository

import com.nizamkhadijah.laundrymanagement.domain.model.ReportExportFormat
import java.io.BufferedWriter
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Streams paginated tabular export rows into CSV, XLSX (OOXML ZIP), or PDF 1.4
 * without loading entire datasets into memory.
 */
internal object ExportFileFormatter {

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

    private fun escapeCsv(value: String): String {
        val needsQuotes = value.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
        return if (!needsQuotes) {
            value
        } else {
            "\"${value.replace("\"", "\"\"")}\""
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

    private fun writePdf(
        outputStream: OutputStream,
        title: String,
        headers: List<String>,
        rowPages: Sequence<List<List<String>>>
    ) {
        val allLines = mutableListOf<String>()
        allLines += title
        allLines += headers.joinToString(" | ")
        allLines += "-".repeat(72)
        for (page in rowPages) {
            for (row in page) {
                allLines += row.joinToString(" | ")
            }
        }

        val linesPerPage = 44
        val pages = allLines.chunked(linesPerPage).ifEmpty { listOf(listOf(title)) }

        val pdfBytes = buildPdf14Bytes(pages)
        outputStream.write(pdfBytes)
        outputStream.flush()
    }

    private fun buildPdf14Bytes(pages: List<List<String>>): ByteArray {
        val out = ByteArrayOutputStream()
        val offsets = mutableListOf<Int>()

        fun writeAscii(text: String) {
            out.write(text.toByteArray(StandardCharsets.ISO_8859_1))
        }

        fun addObject(id: Int, body: String) {
            offsets += out.size()
            writeAscii("$id 0 obj\n$body\nendobj\n")
        }

        writeAscii("%PDF-1.4\n")

        val fontObjId = 3
        val firstPageObjId = 4
        val pageCount = pages.size
        val pageObjIds = (0 until pageCount).map { firstPageObjId + it * 2 }

        // 1: Catalog
        addObject(1, "<< /Type /Catalog /Pages 2 0 R >>")
        // 2: Pages
        val kids = pageObjIds.joinToString(" ") { "$it 0 R" }
        addObject(2, "<< /Type /Pages /Kids [$kids] /Count $pageCount >>")
        // 3: Font
        addObject(fontObjId, "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>")

        pages.forEachIndexed { idx, lines ->
            val pageObjId = firstPageObjId + idx * 2
            val contentObjId = pageObjId + 1

            val streamBuilder = StringBuilder()
            streamBuilder.append("BT\n/F1 10 Tf\n40 800 Td\n16 TL\n")
            lines.forEachIndexed { lineIdx, rawLine ->
                val sanitized = sanitizePdfAscii(rawLine).take(110)
                if (lineIdx == 0) {
                    streamBuilder.append("(${escapePdfString(sanitized)}) Tj\n")
                } else {
                    streamBuilder.append("T* (${escapePdfString(sanitized)}) Tj\n")
                }
            }
            streamBuilder.append("ET\n")
            val streamText = streamBuilder.toString()

            addObject(
                pageObjId,
                "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Resources << /Font << /F1 $fontObjId 0 R >> >> /Contents $contentObjId 0 R >>"
            )
            addObject(
                contentObjId,
                "<< /Length ${streamText.length} >>\nstream\n${streamText}endstream"
            )
        }

        val xrefOffset = out.size()
        val totalObjects = offsets.size + 1
        writeAscii("xref\n0 $totalObjects\n0000000000 65535 f \n")
        for (offset in offsets) {
            writeAscii(String.format("%010d 00000 n \n", offset))
        }
        writeAscii("trailer\n<< /Size $totalObjects /Root 1 0 R >>\nstartxref\n$xrefOffset\n%%EOF\n")
        return out.toByteArray()
    }

    private fun sanitizePdfAscii(value: String): String = buildString(value.length) {
        for (ch in value) {
            append(if (ch.code in 32..126) ch else ' ')
        }
    }

    private fun escapePdfString(value: String): String =
        value.replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)")
}
