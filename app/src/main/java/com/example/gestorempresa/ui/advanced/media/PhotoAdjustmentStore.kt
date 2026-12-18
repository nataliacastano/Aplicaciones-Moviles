package com.example.gestorempresa.ui.advanced.media

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.example.gestorempresa.data.media.CropFrame
import com.example.gestorempresa.data.media.DocumentQuadrilateral
import com.example.gestorempresa.data.media.cropDocumentPerspective
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Solo archivos temporales. La foto definitiva la guarda el repositorio del perfil. */
class PhotoAdjustmentStore(private val context: Context) {
    private val folder get() = File(context.cacheDir, "ajuste_fotos").apply { mkdirs() }
    suspend fun prepare(source: PhotoSource): File = withContext(Dispatchers.IO) {
        when (source) {
            is PhotoSource.Camera -> source.file.also {
                require(it.isFile && it.length() > 0) { "La cámara no ha guardado la fotografía." }
                require(it.length() <= MAX_SOURCE_IMAGE_BYTES) { "La fotografía supera el tamaño admitido. Haz otra foto con menor resolución." }
            }
            is PhotoSource.Gallery -> {
                val destination = File(folder, "origen_${UUID.randomUUID()}")
                try {
                    val input = requireNotNull(context.contentResolver.openInputStream(source.uri))
                    input.use { from -> destination.outputStream().use { to ->
                        val buffer = ByteArray(8192)
                        var total = 0L
                        while (true) {
                            val count = from.read(buffer)
                            if (count < 0) break
                            total += count
                            require(total <= MAX_SOURCE_IMAGE_BYTES) { "Imagen demasiado grande" }
                            to.write(buffer, 0, count)
                        }
                    } }
                    destination
                } catch (e: Exception) { destination.delete(); throw e }
            }
        }
    }
    suspend fun crop(bitmap: Bitmap, frame: CropFrame): File = withContext(Dispatchers.IO) {
        val bounds = frame.bounds(bitmap.width, bitmap.height)
        val cut = Bitmap.createBitmap(bitmap, bounds.left, bounds.top, bounds.side, bounds.side)
        val resized = Bitmap.createScaledBitmap(cut, 768, 768, true)
        val output = File(folder, "recorte_${UUID.randomUUID()}.jpg")
        try {
            output.outputStream().use { check(resized.compress(Bitmap.CompressFormat.JPEG, 92, it)) }
            output
        } catch (e: Exception) { output.delete(); throw e }
    }
    suspend fun cropRectangle(bitmap: Bitmap, frame: com.example.gestorempresa.data.media.PhotoCrop, sourcePath: String, turns: Int): File = withContext(Dispatchers.IO) {
        val p = frame.pixels(bitmap.width, bitmap.height)
        val cut = Bitmap.createBitmap(bitmap, p[0], p[1], p[2], p[3])
        val output = File(folder, "foto_${UUID.randomUUID()}.jpg")
        try {
            output.outputStream().use { check(cut.compress(Bitmap.CompressFormat.JPEG, 92, it)) }
            File(sourcePath).copyTo(File(output.path + ".source"), overwrite = false)
            File(output.path + ".frame").writeText(org.json.JSONArray(listOf(frame.left, frame.top, frame.right, frame.bottom, turns)).toString())
            output
        } catch (e: Exception) { output.delete(); File(output.path + ".source").delete(); File(output.path + ".frame").delete(); throw e }
        finally { if (cut !== bitmap) cut.recycle() }
    }
    suspend fun documentPage(bitmap: Bitmap, corners: DocumentQuadrilateral, turns: Int, filter: String, sourcePath: String): File = withContext(Dispatchers.IO) {
        val corrected = cropDocumentPerspective(bitmap, corners)
        val result = com.example.gestorempresa.data.media.applyDocumentEffects(corrected, turns, filter)
        val output = File(folder, "pagina_${UUID.randomUUID()}.jpg")
        try {
            output.outputStream().use { check(result.compress(Bitmap.CompressFormat.JPEG, 92, it)) }
            File(sourcePath).copyTo(File(output.path + ".source"), overwrite = false)
            val metadata = org.json.JSONArray(corners.points().flatMap { listOf(it.x.toDouble(), it.y.toDouble()) })
            File(output.path + ".corners").writeText(metadata.toString())
            File(output.path + ".effects").writeText(org.json.JSONArray(listOf(turns, filter)).toString())
            output
        } catch (e: Exception) { output.delete(); File(output.path + ".source").delete(); File(output.path + ".corners").delete(); File(output.path + ".effects").delete(); throw e }
        finally { if (result !== corrected) result.recycle(); corrected.recycle() }
    }
    /** Free four-corner crop with perspective correction for a document page. */
    suspend fun cropDocument(bitmap: Bitmap, corners: DocumentQuadrilateral): File = withContext(Dispatchers.IO) {
        val corrected = cropDocumentPerspective(bitmap, corners)
        val output = File(folder, "pagina_${UUID.randomUUID()}.jpg")
        try {
            output.outputStream().use { check(corrected.compress(Bitmap.CompressFormat.JPEG, 90, it)) }
            output
        } catch (e: Exception) { output.delete(); throw e }
        finally { corrected.recycle() }
    }
    /** Keeps the whole decoded image and its aspect ratio for project/material photographs. */
    suspend fun preserve(bitmap: Bitmap): File = withContext(Dispatchers.IO) {
        val output = File(folder, "imagen_completa_${UUID.randomUUID()}.jpg")
        try {
            output.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG, 92, it)) }
            output
        } catch (e: Exception) { output.delete(); throw e }
    }
    fun discard(path: String?) {
        val file = path?.let(::File) ?: return
        val parent = file.canonicalFile.parentFile
        if (parent == folder.canonicalFile || parent == File(context.cacheDir, "camara").canonicalFile) {
            File(file.path + ".source").delete(); File(file.path + ".corners").delete(); File(file.path + ".effects").delete(); File(file.path + ".frame").delete(); file.delete()
        }
    }
    fun uri(file: File): Uri = Uri.fromFile(file)

    private companion object {
        const val MAX_SOURCE_IMAGE_BYTES = 30L * 1024 * 1024
    }
}
