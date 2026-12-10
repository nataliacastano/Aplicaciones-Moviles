package com.example.gestorempresa.ui.advanced.documents

import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.example.gestorempresa.data.local.HomeAttachment
import com.example.gestorempresa.data.media.AttachmentStorage
import com.example.gestorempresa.data.media.decodePhotoBitmap
import com.example.gestorempresa.ui.advanced.forms.DateField
import com.example.gestorempresa.ui.advanced.forms.dateError
import com.example.gestorempresa.ui.advanced.media.PhotoAdjustmentStore
import com.example.gestorempresa.ui.advanced.media.PhotoSourceDialog
import com.example.gestorempresa.ui.advanced.media.LocalImage
import com.example.gestorempresa.ui.advanced.media.rememberPhotoPicker
import com.example.gestorempresa.ui.home.ChoiceField
import com.example.gestorempresa.ui.home.HomeWorkspaceViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate

/** Local, multi-page document scan. Images remain temporary until the user generates and saves the PDF. */
@Composable
fun DocumentScanDialog(
    ownerKind: String,
    ownerId: Long,
    storage: AttachmentStorage,
    workspace: HomeWorkspaceViewModel,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val saving by workspace.saving.collectAsState()
    val saveError by workspace.saveError.collectAsState()
    val adjustmentStore = remember(context) { PhotoAdjustmentStore(context) }
    var pages by rememberSaveable(ownerKind, ownerId) { mutableStateOf(emptyList<String>()) }
    val categories = remember(ownerKind) { categoriesFor(ownerKind) }
    var category by rememberSaveable(ownerKind, ownerId) { mutableStateOf(categories.first()) }
    var title by rememberSaveable(ownerKind, ownerId) { mutableStateOf("") }
    var expiresAt by rememberSaveable(ownerKind, ownerId) { mutableStateOf("") }
    var choosingSource by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val picker = rememberPhotoPicker(storage) { sources ->
        val source = sources.firstOrNull() ?: return@rememberPhotoPicker
        scope.launch {
            busy = true
            try {
                val prepared = withContext(Dispatchers.IO) { adjustmentStore.prepare(source) }
                pages = pages + prepared.absolutePath
                error = null
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                error = "No se pudo leer la página. Inténtalo con otra foto."
            } finally {
                busy = false
            }
        }
    }

    if (choosingSource) PhotoSourceDialog(
        title = "Añadir página al documento",
        cameraAvailable = remember(context) { context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) },
        onCamera = { choosingSource = false; picker.takePhoto() },
        onGallery = { choosingSource = false; picker.pickFromGallery() },
        onDismiss = { choosingSource = false }
    )

    AlertDialog(
        onDismissRequest = { if (!busy && !saving) { pages.forEach(adjustmentStore::discard); pages = emptyList(); onDismiss() } },
        title = { Text("Escanear documento") },
        text = {
            Column(Modifier.heightIn(max = 560.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Añade las páginas una a una. Revisa y ordena la lista antes de generar un único PDF.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                pages.forEachIndexed { index, path ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        LocalImage(path, "Vista previa de página ${index + 1}", Modifier.size(56.dp),
                            contentScale = ContentScale.Fit, maxSide = 256)
                        Text("Página ${index + 1}", Modifier.weight(1f).alignByBaseline())
                        TextButton(enabled = !busy && index > 0, onClick = {
                            val reordered = pages.toMutableList(); val page = reordered.removeAt(index); reordered.add(index - 1, page); pages = reordered
                        }) { Text("↑") }
                        TextButton(enabled = !busy && index < pages.lastIndex, onClick = {
                            val reordered = pages.toMutableList(); val page = reordered.removeAt(index); reordered.add(index + 1, page); pages = reordered
                        }) { Text("↓") }
                        TextButton(enabled = !busy, onClick = { adjustmentStore.discard(pages[index]); pages = pages.filterIndexed { position, _ -> position != index } }) { Text("Quitar") }
                    }
                }
                OutlinedButton(enabled = !busy, onClick = { choosingSource = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (pages.isEmpty()) "Hacer foto o elegir primera página" else "Añadir otra página")
                }
                if (pages.isNotEmpty()) {
                    ChoiceField("Tipo de documento", categoryLabel(category), categories.map(::categoryLabel), !busy) { label ->
                        category = categories.first { categoryLabel(it) == label }
                    }
                    TextField(title, { title = it }, label = { Text("Descripción (opcional)") }, singleLine = true, enabled = !busy,
                        modifier = Modifier.fillMaxWidth())
                    DateField("Caduca el (opcional)", expiresAt, { expiresAt = it }, enabled = !busy)
                }
                (error ?: saveError)?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            Button(enabled = pages.isNotEmpty() && !busy && !saving, onClick = {
                val dateProblem = dateError(expiresAt, required = false)
                if (dateProblem != null) { error = dateProblem; return@Button }
                busy = true
                error = null
                val pageSnapshot = pages.toList()
                scope.launch {
                    var storedPath: String? = null
                    try {
                        storedPath = createPdf(storage, pageSnapshot)
                        val filePath = storedPath
                        val displayName = title.trim().ifBlank { "Escaneo ${LocalDate.now()}" }
                        workspace.save({
                            try {
                                addAttachment(HomeAttachment(ownerKind = ownerKind, ownerId = ownerId,
                                    type = "DOCUMENTO", category = category, name = displayName,
                                    description = title.trim(), path = filePath, mimeType = "application/pdf",
                                    createdAt = LocalDate.now().toString(), expiresAt = expiresAt.ifBlank { null }))
                            } catch (e: Exception) { storage.delete(filePath); throw e }
                        }) {
                            pages.forEach(adjustmentStore::discard)
                            pages = emptyList()
                            onDismiss()
                        }
                        storedPath = null // workspace owns cleanup if the database write fails.
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        error = "No se pudo generar el PDF. Las páginas siguen disponibles para reintentar."
                    } finally {
                        storedPath?.let { storage.delete(it) }
                        busy = false
                    }
                }
            }) { if (busy) CircularProgressIndicator() else Text("Generar PDF y guardar") }
        },
        dismissButton = {
            TextButton(enabled = !busy && !saving, onClick = { pages.forEach(adjustmentStore::discard); pages = emptyList(); onDismiss() }) { Text("Cancelar") }
        }
    )
}

private suspend fun createPdf(storage: AttachmentStorage, pages: List<String>): String = withContext(Dispatchers.IO) {
    require(pages.isNotEmpty())
    storage.saveGenerated("documento_escaneado", "pdf") { output ->
        val pdf = PdfDocument()
        try {
            pages.forEachIndexed { index, path ->
                val bitmap = requireNotNull(decodePhotoBitmap(path, maxSide = 2048)) { "La imagen de página no se puede abrir." }
                try {
                    val width = 595
                    val height = 842
                    val page = pdf.startPage(PdfDocument.PageInfo.Builder(width, height, index + 1).create())
                    val margin = 24f
                    val scale = minOf((width - margin * 2) / bitmap.width, (height - margin * 2) / bitmap.height)
                    val drawWidth = bitmap.width * scale
                    val drawHeight = bitmap.height * scale
                    val left = (width - drawWidth) / 2f
                    val top = (height - drawHeight) / 2f
                    page.canvas.drawBitmap(bitmap, null, RectF(left, top, left + drawWidth, top + drawHeight),
                        Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
                    pdf.finishPage(page)
                } finally { bitmap.recycle() }
            }
            pdf.writeTo(output)
        } finally { pdf.close() }
    }
}
