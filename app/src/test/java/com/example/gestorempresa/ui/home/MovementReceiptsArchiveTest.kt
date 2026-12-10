package com.example.gestorempresa.ui.home

import com.example.gestorempresa.data.local.HomeAttachment
import com.example.gestorempresa.data.local.HomeMovement
import java.io.ByteArrayInputStream
import java.io.File
import java.util.zip.ZipInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MovementReceiptsArchiveTest {
    @Test fun receiptsAreGroupedByMovementAndPhotosAreIncluded() {
        val folder = createTempDir(prefix = "receipts-")
        try {
            val pdf = File(folder, "justificante_1.pdf").apply { writeText("PDF") }
            val photo = File(folder, "foto_2.jpg").apply { writeText("JPG") }
            val other = File(folder, "otro.pdf").apply { writeText("OTRO") }
            val paint = HomeMovement(id = 1, projectId = 5, concept = "Compra de pintura", amountCents = 4500, income = false,
                date = "2026-12-01", category = "MATERIALES")
            val rows = listOf(MovementExportRow(paint, "Local centro"))
            val files = listOf(
                attachment(10, 1, "DOCUMENTO", "Factura pintura", pdf, "application/pdf"),
                attachment(11, 1, "FOTO", "Foto ticket", photo, "image/jpeg"),
                attachment(12, 2, "DOCUMENTO", "No exportar", other, "application/pdf"),
                attachment(13, 1, "DOCUMENTO", "Perdido", File(folder, "no-existe.pdf"), "application/pdf")
            )
            val zip = unzip(movementReceiptsArchive(rows, files))
            val base = "justificantes/001_2026-12-01_Gasto_Compra de pintura"
            assertEquals("PDF", zip.getValue("$base/01_Factura pintura.pdf"))
            assertEquals("JPG", zip.getValue("$base/02_Foto ticket.jpg"))
            assertFalse(zip.keys.any { it.contains("No exportar") || it.contains("Perdido") })
            val sheet = unzip(zip.getValue("movimientos.xlsx").toByteArray(Charsets.ISO_8859_1)).getValue("xl/worksheets/sheet1.xml")
            assertTrue(sheet.contains("001_2026-12-01_Gasto_Compra de pintura"))
            assertTrue(sheet.contains("Materiales y productos"))
            assertTrue(sheet.contains("<v>45.00</v>"))
        } finally { folder.deleteRecursively() }
    }

    @Test fun generalMovementsAreLabelledInTheWorkbook() {
        val general = HomeMovement(id = 3, projectId = GENERAL_MOVEMENT_PROJECT_ID, concept = "Seguro anual", amountCents = 12000,
            income = false, date = "2026-12-02", category = "Seguros")
        val sheet = unzip(movementWorkbook(listOf(MovementExportRow(general, "")))).getValue("xl/worksheets/sheet1.xml")
        assertTrue(sheet.contains("General (sin servicio ni proyecto)"))
        assertTrue(sheet.contains("Seguros"))
        assertTrue(sheet.contains("<v>120.00</v>"))
    }

    private fun attachment(id: Long, owner: Long, type: String, name: String, file: File, mime: String) = HomeAttachment(id = id,
        ownerKind = "MOVIMIENTO", ownerId = owner, type = type, category = "FACTURA", name = name, path = file.path,
        mimeType = mime, createdAt = "2026-12-01")

    private fun unzip(bytes: ByteArray): Map<String, String> = buildMap {
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                // ISO-8859-1 conserva los bytes para poder descomprimir el Excel que va dentro del ZIP.
                put(entry.name, zip.readBytes().toString(if (entry.name.endsWith(".xlsx")) Charsets.ISO_8859_1 else Charsets.UTF_8))
            }
        }
    }
}
