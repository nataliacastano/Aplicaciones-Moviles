package com.example.gestorempresa.data.media

import org.junit.Assert.*
import org.junit.Test

class PdfValidationTest {
    @Test fun recognisesPdfByContentNotByName() {
        assertTrue(isValidDocumentContent("pdf", "%PDF-1.7\n%âãÏÓ".toByteArray(Charsets.ISO_8859_1)))
        // Cabecera precedida de bytes basura (permitido por la especificación).
        assertTrue(isValidDocumentContent("pdf", ByteArray(10) + "%PDF-1.4".toByteArray()))
        assertFalse(isValidDocumentContent("pdf", "\u0089PNG\r\n".toByteArray(Charsets.ISO_8859_1)))
        assertFalse(isValidDocumentContent("pdf", "PK\u0003\u0004 docx disfrazado de .pdf".toByteArray(Charsets.ISO_8859_1)))
        assertFalse(isValidDocumentContent("pdf", ByteArray(0)))
    }
}
