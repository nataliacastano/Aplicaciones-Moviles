package com.example.gestorempresa.ui.home

import com.example.gestorempresa.data.local.HomeAttachment
import com.example.gestorempresa.data.local.HomeMovement
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class MovementExportRow(val movement: HomeMovement, val projectName: String)

/** Small standards-compliant XLSX built with inline strings; avoids paid services and runtime libraries. */
fun movementWorkbook(rows: List<MovementExportRow>): ByteArray {
    val headers = listOf("Fecha", "Tipo", "Concepto", "Categoría", "Importe (€)", "Servicio / proyecto", "Inicio", "Fin", "Notas")
    val output = ByteArrayOutputStream()
    ZipOutputStream(output).use { zip ->
        zip.text("[Content_Types].xml", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/><Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/></Types>""")
        zip.text("_rels/.rels", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/></Relationships>""")
        zip.text("xl/workbook.xml", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets><sheet name="Movimientos" sheetId="1" r:id="rId1"/></sheets></workbook>""")
        zip.text("xl/_rels/workbook.xml.rels", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/></Relationships>""")
        val allRows = sequenceOf(headers) + rows.asSequence().map { row ->
            val m = row.movement
            listOf(m.date, if (m.income) "Ingreso" else "Gasto", m.concept,
                if (m.income) "" else m.category, "%.2f".format(java.util.Locale.ROOT, m.amountCents / 100.0),
                row.projectName, m.periodStart.orEmpty(), m.periodEnd.orEmpty(), m.notes)
        }
        val sheet = buildString {
            append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><sheetData>")
            allRows.forEachIndexed { index, cells ->
                val rowNumber = index + 1
                append("<row r=\"").append(rowNumber).append("\">")
                cells.forEachIndexed { column, value ->
                    append("<c r=\"").append(columnName(column + 1)).append(rowNumber).append("\" t=\"inlineStr\"><is><t xml:space=\"preserve\">")
                    append(xmlEscape(value)).append("</t></is></c>")
                }
                append("</row>")
            }
            append("</sheetData></worksheet>")
        }
        zip.text("xl/worksheets/sheet1.xml", sheet)
    }
    return output.toByteArray()
}

/** ZIP contains the selected XLSX and only movement-owned receipts linked to exported movement IDs. */
fun movementArchive(rows: List<MovementExportRow>, attachments: List<HomeAttachment>): ByteArray {
    val output = ByteArrayOutputStream()
    ZipOutputStream(output).use { zip ->
        zip.putNextEntry(ZipEntry("movimientos.xlsx"))
        zip.write(movementWorkbook(rows))
        zip.closeEntry()
        val movementIds = rows.mapTo(mutableSetOf()) { it.movement.id }
        attachments.asSequence()
            .filter { it.ownerKind == "MOVIMIENTO" && it.ownerId in movementIds && it.type == "DOCUMENTO" }
            .filter { File(it.path).isFile }
            .distinctBy { it.id }
            .forEach { attachment ->
                val safeName = attachment.name.substringAfterLast('/').substringAfterLast('\\')
                    .replace(Regex("[^\\p{L}\\p{N}._ -]"), "_").take(100).ifBlank { "justificante" }
                zip.putNextEntry(ZipEntry("justificantes/${attachment.id}_$safeName"))
                File(attachment.path).inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
    }
    return output.toByteArray()
}

private fun ZipOutputStream.text(path: String, contents: String) {
    putNextEntry(ZipEntry(path))
    write(contents.toByteArray(Charsets.UTF_8))
    closeEntry()
}

private fun xmlEscape(value: String): String = value.replace("&", "&amp;").replace("<", "&lt;")
    .replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&apos;")

private fun columnName(number: Int): String {
    var n = number
    val result = StringBuilder()
    while (n > 0) {
        val rem = (n - 1) % 26
        result.append(('A'.code + rem).toChar())
        n = (n - 1) / 26
    }
    return result.reverse().toString()
}
