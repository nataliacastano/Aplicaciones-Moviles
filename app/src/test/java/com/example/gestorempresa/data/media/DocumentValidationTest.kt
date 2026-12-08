package com.example.gestorempresa.data.media

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class DocumentValidationTest {
    @Test fun checksRealPdfAndLegacyOfficeSignatures() {
        assertTrue(isValidDocumentContent("pdf", "%PDF-1.7".toByteArray()))
        assertTrue(isValidDocumentContent("doc", ole("WordDocument")))
        assertTrue(isValidDocumentContent("xls", ole("Workbook")))
        assertFalse(isValidDocumentContent("pdf", "not really a pdf".toByteArray()))
        assertFalse(isValidDocumentContent("doc", "text.doc".toByteArray()))
    }

    @Test fun verifiesWordAndExcelPackagesAndRejectsRenamedImages() {
        assertTrue(isValidDocumentContent("docx", officeZip("word/document.xml")))
        assertTrue(isValidDocumentContent("xlsx", officeZip("xl/workbook.xml")))
        assertFalse(isValidDocumentContent("docx", officeZip("xl/workbook.xml")))
        assertFalse(isValidDocumentContent("xlsx", byteArrayOf(0x89.toByte(), 0x50, 0x4e, 0x47)))
    }

    private fun officeZip(content: String): ByteArray = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { zip ->
            listOf("[Content_Types].xml", content).forEach { path ->
                zip.putNextEntry(ZipEntry(path)); zip.write("ok".toByteArray()); zip.closeEntry()
            }
        }
    }.toByteArray()

    private fun ole(streamName: String) = hex("D0 CF 11 E0 A1 B1 1A E1") + streamName.flatMap { listOf(it.code.toByte(), 0.toByte()) }.toByteArray()

    private fun hex(value: String) = value.split(' ').map { it.toInt(16).toByte() }.toByteArray()
}
