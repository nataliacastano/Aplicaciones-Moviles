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

class MovementExportTest {
    @Test fun workbookIncludesOnlyProvidedFilteredRowsAndEscapesXml() {
        val selected = row(1, "Cobro <local> & reforma")
        val entries = unzip(movementWorkbook(listOf(MovementExportRow(selected, "Peluquería"))))
        val sheet = entries.getValue("xl/worksheets/sheet1.xml")
        assertTrue(sheet.contains("Cobro &lt;local&gt; &amp; reforma"))
        assertTrue(sheet.contains("Peluquería"))
        assertFalse(sheet.contains("No exportar"))
        assertTrue(entries.containsKey("[Content_Types].xml"))
    }

    @Test fun archiveIncludesReceiptsOnlyForSelectedMovements() {
        val folder = createTempDir(prefix = "movement-export-")
        try {
            val selectedReceipt = File(folder, "factura.pdf").apply { writeText("PDF selected") }
            val unrelatedReceipt = File(folder, "other.pdf").apply { writeText("PDF unrelated") }
            val rows = listOf(MovementExportRow(row(1, "Seleccionado"), "Tienda"))
            val files = listOf(
                HomeAttachment(id = 10, ownerKind = "MOVIMIENTO", ownerId = 1, type = "DOCUMENTO", category = "FACTURA",
                    name = "factura.pdf", path = selectedReceipt.path, mimeType = "application/pdf", createdAt = "2026-12-01"),
                HomeAttachment(id = 11, ownerKind = "MOVIMIENTO", ownerId = 2, type = "DOCUMENTO", category = "FACTURA",
                    name = "otra.pdf", path = unrelatedReceipt.path, mimeType = "application/pdf", createdAt = "2026-12-01"),
                HomeAttachment(id = 12, ownerKind = "PROYECTO", ownerId = 1, type = "DOCUMENTO", category = "FACTURA",
                    name = "proyecto.pdf", path = selectedReceipt.path, mimeType = "application/pdf", createdAt = "2026-12-01")
            )
            val archive = unzip(movementArchive(rows, files))
            assertTrue(archive.containsKey("movimientos.xlsx"))
            assertEquals("PDF selected", archive.getValue("justificantes/10_factura.pdf"))
            assertFalse(archive.keys.any { it.contains("11_otra") || it.contains("12_proyecto") })
        } finally { folder.deleteRecursively() }
    }

    private fun row(id: Long, concept: String) = HomeMovement(id = id, projectId = 2, concept = concept,
        amountCents = 3400, income = true, date = "2026-12-01", category = "INGRESO")

    private fun unzip(bytes: ByteArray): Map<String, String> = buildMap {
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                put(entry.name, zip.readBytes().toString(Charsets.UTF_8))
            }
        }
    }
}
