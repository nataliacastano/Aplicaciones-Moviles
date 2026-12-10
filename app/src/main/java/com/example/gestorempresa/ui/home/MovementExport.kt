package com.example.gestorempresa.ui.home

import com.example.gestorempresa.data.local.HomeAttachment
import com.example.gestorempresa.data.local.HomeMovement
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class MovementExportRow(val movement: HomeMovement, val projectName: String)

/**
 * Small standards-compliant XLSX built with inline strings; avoids paid services and runtime libraries.
 * El importe se escribe como número para que se pueda sumar en Excel. Con [receiptFolders] se añade una
 * columna con la carpeta del ZIP donde están los justificantes de cada movimiento.
 */
fun movementWorkbook(rows: List<MovementExportRow>, receiptFolders: Map<Long, String> = emptyMap()): ByteArray {
    val headers = listOf("Fecha", "Tipo", "Concepto", "Categoría", "Importe (€)", "Servicio / proyecto", "Inicio", "Fin", "Notas") +
        if (receiptFolders.isEmpty()) emptyList() else listOf("Justificantes")
    val output = ByteArrayOutputStream()
    ZipOutputStream(output).use { zip ->
        zip.text("[Content_Types].xml", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/><Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/></Types>""")
        zip.text("_rels/.rels", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/></Relationships>""")
        zip.text("xl/workbook.xml", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets><sheet name="Movimientos" sheetId="1" r:id="rId1"/></sheets></workbook>""")
        zip.text("xl/_rels/workbook.xml.rels", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/></Relationships>""")
        val allRows = sequenceOf(headers) + rows.asSequence().map { row ->
            val m = row.movement
            listOf(m.date, if (m.income) "Ingreso" else "Gasto", m.concept,
                movementCategoryLabel(m.category, m.income), AMOUNT_PREFIX + java.math.BigDecimal.valueOf(m.amountCents).movePointLeft(2).toPlainString(),
                row.projectName.ifBlank { "General (sin servicio ni proyecto)" }, m.periodStart.orEmpty(), m.periodEnd.orEmpty(), m.notes) +
                if (receiptFolders.isEmpty()) emptyList() else listOf(receiptFolders[m.id].orEmpty())
        }
        val sheet = buildString {
            append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><sheetData>")
            allRows.forEachIndexed { index, cells ->
                val rowNumber = index + 1
                append("<row r=\"").append(rowNumber).append("\">")
                cells.forEachIndexed { column, value ->
                    if (value.startsWith(AMOUNT_PREFIX)) {
                        append("<c r=\"").append(columnName(column + 1)).append(rowNumber).append("\"><v>")
                        append(value.removePrefix(AMOUNT_PREFIX)).append("</v></c>")
                    } else {
                        append("<c r=\"").append(columnName(column + 1)).append(rowNumber).append("\" t=\"inlineStr\"><is><t xml:space=\"preserve\">")
                        append(xmlEscape(value)).append("</t></is></c>")
                    }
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

/** Marca interna para escribir el importe como celda numérica; nunca aparece en el archivo. */
private const val AMOUNT_PREFIX = "\u0000importe:"

/** Nombre comprensible y seguro para archivos y carpetas dentro del ZIP. */
private fun safeFileName(value: String, fallback: String): String = value.substringAfterLast('/').substringAfterLast('\\')
    .replace(Regex("[^\\p{L}\\p{N}._ -]"), "_").replace(Regex("\\s+"), " ").trim().take(60).ifBlank { fallback }

/** Carpeta del ZIP para un movimiento: «003_2026-12-01_Gasto_Compra de pintura». */
fun movementReceiptFolder(position: Int, movement: HomeMovement): String =
    "%03d_%s_%s_%s".format(java.util.Locale.ROOT, position, movement.date, if (movement.income) "Ingreso" else "Gasto", safeFileName(movement.concept, "movimiento"))

/**
 * ZIP de exportación: el Excel de los movimientos filtrados y, en una carpeta por movimiento, todas sus
 * fotos y documentos (PDF y otros). Solo entran justificantes de los movimientos exportados; los archivos
 * que ya no existen en el móvil se omiten. La columna «Justificantes» del Excel indica la carpeta de cada uno.
 */
fun movementReceiptsArchive(rows: List<MovementExportRow>, attachments: List<HomeAttachment>): ByteArray {
    val ids = rows.mapTo(mutableSetOf()) { it.movement.id }
    val receipts = attachments.asSequence()
        .filter { it.ownerKind == "MOVIMIENTO" && it.ownerId in ids && File(it.path).isFile }
        .distinctBy { it.id }
        .groupBy { it.ownerId }
    val folders = rows.mapIndexedNotNull { index, row ->
        if (receipts[row.movement.id].isNullOrEmpty()) null else row.movement.id to movementReceiptFolder(index + 1, row.movement)
    }.toMap()
    val output = ByteArrayOutputStream()
    ZipOutputStream(output).use { zip ->
        zip.putNextEntry(ZipEntry("movimientos.xlsx"))
        zip.write(movementWorkbook(rows, folders))
        zip.closeEntry()
        rows.forEach { row ->
            val folder = folders[row.movement.id] ?: return@forEach
            receipts.getValue(row.movement.id).sortedWith(compareBy({ it.createdAt }, { it.id })).forEachIndexed { index, file ->
                val extension = file.path.substringAfterLast('.', "").takeIf { it.isNotBlank() && it.length <= 5 }
                val base = safeFileName(file.name.substringBeforeLast('.').ifBlank { file.name }, "justificante")
                zip.putNextEntry(ZipEntry("justificantes/$folder/%02d_%s%s".format(java.util.Locale.ROOT, index + 1, base, extension?.let { ".$it" }.orEmpty())))
                File(file.path).inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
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
