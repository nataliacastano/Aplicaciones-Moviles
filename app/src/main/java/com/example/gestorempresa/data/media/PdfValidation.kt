package com.example.gestorempresa.data.media

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

/** Resultado de validar un documento por extensión, MIME y estructura real del contenido. */
sealed interface PdfCheck {
    data class Valid(val fileName: String, val sizeBytes: Long, val mimeType: String = "application/pdf") : PdfCheck
    data class Invalid(val reason: String) : PdfCheck
}

const val MAX_PDF_BYTES = 20L * 1024 * 1024
private val documentMime = mapOf(
    "pdf" to "application/pdf",
    "doc" to "application/msword",
    "docx" to "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    "xls" to "application/vnd.ms-excel",
    "xlsx" to "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
)
private const val OLE_SIGNATURE = "D0CF11E0A1B11AE1"
private const val ZIP_SIGNATURE = "504B0304"

private fun ByteArray.hexPrefix(bytes: Int = 8): String = take(bytes).joinToString("") { "%02X".format(it) }
private fun ByteArray.containsUtf16Ascii(token: String): Boolean {
    val needle = token.flatMap { listOf(it.code.toByte(), 0.toByte()) }.toByteArray()
    return indices.any { start -> start + needle.size <= size && needle.indices.all { this[start + it] == needle[it] } }
}
private fun looksLikePdf(bytes: ByteArray): Boolean = bytes.copyOf(minOf(bytes.size, 1024))
    .toString(Charsets.ISO_8859_1).contains("%PDF-")

internal fun isValidDocumentContent(extension: String, bytes: ByteArray): Boolean = when (extension.lowercase()) {
    "pdf" -> looksLikePdf(bytes)
    "doc" -> bytes.hexPrefix() == OLE_SIGNATURE && bytes.containsUtf16Ascii("WordDocument")
    "xls" -> bytes.hexPrefix() == OLE_SIGNATURE && (bytes.containsUtf16Ascii("Workbook") || bytes.containsUtf16Ascii("Book"))
    "docx", "xlsx" -> {
        if (bytes.hexPrefix(4) != ZIP_SIGNATURE) false
        else try {
            val entries = mutableSetOf<String>()
            var inspected = 0
            var totalExpanded = 0L
            ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (++inspected > 4096) return false
                    entries += entry.name
                    val chunk = ByteArray(8192)
                    while (true) {
                        val read = zip.read(chunk)
                        if (read < 0) break
                        totalExpanded += read
                        if (totalExpanded > 50L * 1024 * 1024) return false
                    }
                }
            }
            "[Content_Types].xml" in entries && if (extension.lowercase() == "docx") "word/document.xml" in entries else "xl/workbook.xml" in entries
        } catch (_: Exception) { false }
    }
    else -> false
}

/** El PDF conserva una función específica para flujos antiguos, pero comparte la validación real. */
suspend fun checkPdf(context: Context, uri: Uri): PdfCheck = checkDocument(context, uri, setOf("pdf"))

/**
 * Admite PDF, DOC/DOCX y XLS/XLSX. La extensión y el MIME deben ser compatibles y el contenido
 * se inspecciona: firma PDF/OLE y estructura interna de los paquetes OOXML.
 */
suspend fun checkDocument(context: Context, uri: Uri, allowedExtensions: Set<String> = documentMime.keys): PdfCheck = withContext(Dispatchers.IO) {
    val resolver = context.contentResolver
    var name = "Documento"
    var declaredSize = -1L
    try {
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                cursor.getString(0)?.let { name = it }
                if (!cursor.isNull(1)) declaredSize = cursor.getLong(1)
            }
        }
    } catch (_: Exception) { return@withContext PdfCheck.Invalid("No se ha podido leer el archivo seleccionado.") }
    val extension = name.substringAfterLast('.', "").lowercase()
    val mime = documentMime[extension]
    if (extension !in allowedExtensions || mime == null)
        return@withContext PdfCheck.Invalid("Formato no admitido. Elige PDF, DOC, DOCX, XLS o XLSX.")
    val declaredMime = resolver.getType(uri)?.lowercase()
    val compatibleMimes = setOfNotNull(mime, "application/octet-stream", "application/zip", "application/x-zip-compressed")
    if (declaredMime != null && declaredMime !in compatibleMimes && declaredMime != "application/x-ole-storage")
        return@withContext PdfCheck.Invalid("El tipo declarado del archivo no coincide con .$extension.")
    if (declaredSize > MAX_PDF_BYTES) return@withContext PdfCheck.Invalid("«$name» supera el tamaño máximo de 20 MB.")
    val input = try { resolver.openInputStream(uri) } catch (_: Exception) { null }
        ?: return@withContext PdfCheck.Invalid("No se ha podido abrir «$name».")
    val bytes = try {
        input.use { stream ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            var total = 0
            while (true) {
                val count = stream.read(buffer)
                if (count < 0) break
                total += count
                if (total > MAX_PDF_BYTES) return@withContext PdfCheck.Invalid("«$name» supera el tamaño máximo de 20 MB.")
                output.write(buffer, 0, count)
            }
            output.toByteArray()
        }
    } catch (_: Exception) { return@withContext PdfCheck.Invalid("No se ha podido leer «$name».") }
    if (bytes.isEmpty()) return@withContext PdfCheck.Invalid("«$name» está vacío.")
    val valid = isValidDocumentContent(extension, bytes)
    if (!valid) return@withContext PdfCheck.Invalid("El contenido no es un archivo .$extension válido aunque el nombre o MIME lo indiquen.")
    PdfCheck.Valid(name, bytes.size.toLong(), mime)
}
