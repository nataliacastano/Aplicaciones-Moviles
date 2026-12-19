package com.example.gestorempresa.data.media

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.OutputStream

/** Archivo ya copiado a la carpeta interna de la app. */
data class StoredFile(val path: String, val displayName: String, val mimeType: String)

/**
 * Guarda las fotos y documentos de una empresa en el almacenamiento interno de la app.
 *
 * La cámara, la galería y el selector de documentos devuelven enlaces temporales (content://...).
 * Copiar el archivo asegura que siga disponible aunque el usuario lo borre de su móvil,
 * y cada empresa tiene su propia carpeta, igual que su propia base de datos.
 */
class AttachmentStorage(context: Context, companyId: Long) {
    private val appContext = context.applicationContext
    private val authority = "${appContext.packageName}.fileprovider"
    val folder: File = File(appContext.filesDir, "adjuntos/empresa_$companyId")
    private val cameraFolder: File get() = File(appContext.cacheDir, "camara").apply { mkdirs() }
    private val pendingDocumentsFolder: File get() = File(appContext.cacheDir, "documentos_pendientes").apply { mkdirs() }

    /** Prepara un archivo temporal donde la app de cámara guardará la foto. */
    fun newCameraTarget(): Pair<File, Uri> {
        val file = File(cameraFolder, "foto_${System.currentTimeMillis()}.jpg")
        return file to FileProvider.getUriForFile(appContext, authority, file)
    }

    /** Mueve la foto recién hecha a la carpeta de la empresa. */
    suspend fun importCameraPhoto(file: File, prefix: String): StoredFile = withContext(Dispatchers.IO) {
        check(file.isFile && file.length() > 0) { "La cámara no ha guardado la foto" }
        val target = newFile(prefix, "jpg")
        try {
            file.copyTo(target, overwrite = true)
            val source = File(file.path + ".source")
            if (source.isFile) source.copyTo(File(target.path + ".source"), overwrite = false)
            val frame = File(file.path + ".frame")
            if (frame.isFile) frame.copyTo(File(target.path + ".frame"), overwrite = false)
        } catch (e: Exception) { target.delete(); File(target.path + ".source").delete(); File(target.path + ".frame").delete(); throw e }
        file.delete()
        File(file.path + ".source").delete()
        File(file.path + ".frame").delete()
        StoredFile(target.absolutePath, "Foto ${java.time.LocalDate.now()}", "image/jpeg")
    }

    /** Copia una imagen o documento elegido desde la galería o el selector de archivos. */
    suspend fun importUri(uri: Uri, prefix: String): StoredFile = withContext(Dispatchers.IO) {
        val resolver = appContext.contentResolver
        val mime = resolver.getType(uri) ?: "application/octet-stream"
        val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        } ?: "Documento"
        val nameExtension = name.substringAfterLast('.', "").takeIf { it.isNotBlank() }
        // Algunos selectores declaran Word/Excel como octet-stream. En ese caso conserva la
        // extensión del nombre que ya fue validado por checkDocument.
        val extension = (if (mime == "application/octet-stream") nameExtension
            else MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: nameExtension) ?: "bin"
        val target = newFile(prefix, extension)
        // Si la copia falla a medias se borra el archivo parcial para no dejar restos.
        try {
            val input = resolver.openInputStream(uri) ?: error("No se ha podido abrir el archivo seleccionado")
            input.use { source -> target.outputStream().use { source.copyTo(it) } }
        } catch (e: Exception) { target.delete(); throw e }
        StoredFile(target.absolutePath, name.substringBeforeLast('.').ifBlank { name }, mime)
    }

    /** Copia una imagen seleccionada sin confiar en su nombre ni sobrescribir archivos. */
    suspend fun importImageCopy(uri: Uri): StoredFile = withContext(Dispatchers.IO) {
        val resolver = appContext.contentResolver
        val target = newFile("foto", "img")
        try {
            val input = resolver.openInputStream(uri) ?: error("No se puede abrir la imagen.")
            input.use { source -> target.outputStream().use { output ->
                val buffer = ByteArray(8192)
                var total = 0L
                while (true) {
                    val count = source.read(buffer)
                    if (count < 0) break
                    total += count
                    require(total <= MAX_PDF_BYTES) { "La imagen supera el límite de 20 MB." }
                    output.write(buffer, 0, count)
                }
            } }
            val header = target.inputStream().use { input ->
                val bytes = ByteArray(16)
                val count = input.read(bytes)
                bytes.copyOf(maxOf(count, 0))
            }
            require(hasSupportedImageHeader(header)) { "El archivo no contiene una imagen compatible." }
            val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeFile(target.path, bounds)
            require(bounds.outWidth > 0 && bounds.outHeight > 0) { "El archivo no es una imagen válida." }
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 1024) sample *= 2
            val decoded = android.graphics.BitmapFactory.decodeFile(target.path, android.graphics.BitmapFactory.Options().apply { inSampleSize = sample })
            requireNotNull(decoded) { "La imagen está dañada o no se puede abrir." }.recycle()
            val mime = bounds.outMimeType ?: "image/jpeg"
            val extension = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: "img"
            val renamed = newFile("foto", extension)
            try { target.copyTo(renamed, overwrite = true) } catch (e: Exception) { renamed.delete(); throw e }
            target.delete()
            StoredFile(renamed.absolutePath, renamed.name, mime)
        } catch (e: Exception) { target.delete(); throw e }
    }

    /** Guarda un archivo generado por la app (por ejemplo, un informe PDF). */
    suspend fun saveGenerated(prefix: String, extension: String, write: (OutputStream) -> Unit): String = withContext(Dispatchers.IO) {
        val target = newFile(prefix, extension)
        try { target.outputStream().use(write) } catch (e: Exception) { target.delete(); throw e }
        target.absolutePath
    }

    /** Preserve the chosen PDF filename while reserving a unique path without overwriting files. */
    suspend fun saveNamedPdf(name: String, write: (OutputStream) -> Unit): String = withContext(Dispatchers.IO) {
        val base = requireNotNull(safeDocumentName(name))
        folder.mkdirs()
        var index = 0
        var target: File
        do {
            target = File(folder, base + (if (index == 0) "" else "_$index") + ".pdf")
            index++
        } while (!target.createNewFile())
        try { target.outputStream().use(write) } catch (e: Exception) { target.delete(); throw e }
        target.absolutePath
    }

    /** Temporary private PDF for a form that has not been saved yet. */
    suspend fun savePendingGenerated(prefix: String, extension: String, write: (OutputStream) -> Unit): String = withContext(Dispatchers.IO) {
        val safePrefix = prefix.replace(Regex("[^A-Za-z0-9_-]"), "_")
        val target = File(pendingDocumentsFolder, "${safePrefix}_${System.currentTimeMillis()}_${(1000..9999).random()}.$extension")
        try { target.outputStream().use(write) } catch (e: Exception) { target.delete(); throw e }
        target.absolutePath
    }

    /** Copies a generated private-cache file to this company's durable attachment directory. */
    suspend fun importPendingFile(path: String, prefix: String, mimeType: String, documentName: String? = null): StoredFile = withContext(Dispatchers.IO) {
        val source = File(path).canonicalFile
        require(source.parentFile == pendingDocumentsFolder.canonicalFile && source.isFile && source.length() > 0) {
            "El documento temporal ya no está disponible."
        }
        val extension = source.extension.ifBlank { mimeType.substringAfter('/', "bin") }
        val target = if (mimeType == "application/pdf" && documentName != null) {
            val base = requireNotNull(safeDocumentName(documentName))
            folder.mkdirs()
            var index = 0
            var candidate: File
            do {
                candidate = File(folder, base + (if (index == 0) "" else "_$index") + ".pdf")
                index++
            } while (!candidate.createNewFile())
            candidate
        } else newFile(prefix, extension)
        try { source.copyTo(target, overwrite = true) }
        catch (e: Exception) { target.delete(); throw e }
        StoredFile(target.absolutePath, source.nameWithoutExtension, mimeType)
    }

    fun deletePendingFile(path: String?) {
        val file = path?.let(::File)?.let { runCatching { it.canonicalFile }.getOrNull() } ?: return
        if (file.parentFile == pendingDocumentsFolder.canonicalFile) file.delete()
    }

    /** Enlace content:// para abrir o compartir el archivo con otra app. */
    fun shareUri(path: String): Uri = FileProvider.getUriForFile(appContext, authority, File(path))

    /** Borra un archivo. Solo borra dentro de la carpeta de la empresa, nunca otros archivos. */
    suspend fun delete(path: String?) = withContext(Dispatchers.IO) {
        val file = path?.let(::File) ?: return@withContext
        if (file.canonicalPath.startsWith(folder.canonicalPath + File.separator)) {
            File(file.path + ".source").delete()
            File(file.path + ".frame").delete()
            file.delete()
        }
    }

    companion object {
        /**
         * Borra fotos temporales (cámara y ajuste) de más de un día. Quedan si Android cierra la app
         * a mitad de una captura, y pueden contener imágenes personales.
         */
        suspend fun cleanTemporaryFiles(context: Context, maxAgeMillis: Long = 24L * 60 * 60 * 1000) = withContext(Dispatchers.IO) {
            val limit = System.currentTimeMillis() - maxAgeMillis
            listOf("camara", "ajuste_fotos", "documentos_pendientes").forEach { name ->
                File(context.cacheDir, name).listFiles()?.filter { it.isFile && it.lastModified() < limit }?.forEach { it.delete() }
            }
        }
    }

    private fun newFile(prefix: String, extension: String): File {
        folder.mkdirs()
        val safePrefix = prefix.replace(Regex("[^A-Za-z0-9_-]"), "_")
        val safeExtension = extension.lowercase().filter { it.isLetterOrDigit() }.take(12).ifBlank { "bin" }
        return File.createTempFile("adj_${safePrefix.take(48)}_", ".$safeExtension", folder)
    }
}

/** Firmas de formatos de imagen admitidos por Android. La decodificación se valida después. */
internal fun hasSupportedImageHeader(bytes: ByteArray): Boolean {
    fun matches(offset: Int, signature: ByteArray): Boolean =
        bytes.size >= offset + signature.size && signature.indices.all { bytes[offset + it] == signature[it] }
    fun ascii(offset: Int, value: String) = matches(offset, value.toByteArray(Charsets.US_ASCII))
    return matches(0, byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte())) ||
        matches(0, byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)) ||
        (ascii(0, "RIFF") && ascii(8, "WEBP")) || ascii(0, "GIF87a") || ascii(0, "GIF89a") ||
        ascii(0, "BM") || (ascii(4, "ftyp") && listOf("heic", "heix", "hevc", "hevx", "mif1", "avif", "avis").any { ascii(8, it) })
}
