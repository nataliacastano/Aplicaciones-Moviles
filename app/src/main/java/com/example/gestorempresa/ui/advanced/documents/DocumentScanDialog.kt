package com.example.gestorempresa.ui.advanced.documents

import android.content.pm.PackageManager
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.gestorempresa.data.local.HomeAttachment
import com.example.gestorempresa.data.media.AttachmentStorage
import com.example.gestorempresa.data.media.safeDocumentName
import com.example.gestorempresa.data.media.moveDocumentPage
import com.example.gestorempresa.data.media.writeScannedPdf
import com.example.gestorempresa.ui.advanced.forms.DateField
import com.example.gestorempresa.ui.advanced.forms.dateError
import com.example.gestorempresa.ui.advanced.media.LocalImage
import com.example.gestorempresa.ui.advanced.media.PhotoAdjustmentStore
import com.example.gestorempresa.ui.advanced.media.PhotoSourceDialog
import com.example.gestorempresa.ui.advanced.media.PhotoSource
import com.example.gestorempresa.ui.advanced.media.rememberPhotoPicker
import com.example.gestorempresa.ui.home.ChoiceField
import com.example.gestorempresa.ui.home.HomeWorkspaceViewModel
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class PendingScannedDocument(
    val path: String,
    val name: String,
    val category: String,
    val description: String,
    val expiresAt: String?
)

/** Saveable draft list: paths are private-cache files and survive rotation/process recreation. */
@Composable
fun rememberPendingScannedDocuments() = rememberSaveable(saver = listSaver(
    save = { state -> state.value.flatMap { listOf(it.path, it.name, it.category, it.description, it.expiresAt.orEmpty()) } },
    restore = { flat -> mutableStateOf(flat.chunked(5).map { PendingScannedDocument(it[0], it[1], it[2], it[3], it[4].ifBlank { null }) }) }
)) { mutableStateOf(emptyList<PendingScannedDocument>()) }

private const val MAX_SCANNED_PAGES = 30

/** Multi-page capture reused for already-saved fiches and for documents staged during employee entry/edit. */
@Composable
fun DocumentScanDialog(
    ownerKind: String,
    ownerId: Long,
    storage: AttachmentStorage,
    workspace: HomeWorkspaceViewModel,
    onDocumentCaptured: ((PendingScannedDocument) -> Unit)? = null,
    initialGallery: Boolean = false,
    initialCamera: Boolean = false,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val saving by workspace.saving.collectAsState()
    val saveError by workspace.saveError.collectAsState()
    val adjustmentStore = remember(context) { PhotoAdjustmentStore(context) }
    val pagesSaver = remember {
        listSaver<androidx.compose.runtime.MutableState<List<String>>, String>(
            save = { it.value }, restore = { mutableStateOf(it) }
        )
    }
    var pages by rememberSaveable(ownerKind, ownerId, saver = pagesSaver) { mutableStateOf(emptyList()) }
    val categories = remember(ownerKind) { categoriesFor(ownerKind) }
    var category by rememberSaveable(ownerKind, ownerId) { mutableStateOf(categories.first()) }
    var title by rememberSaveable(ownerKind, ownerId) { mutableStateOf("Documento_${LocalDate.now()}") }
    var expiresAt by rememberSaveable(ownerKind, ownerId) { mutableStateOf("") }
    var choosingSource by remember { mutableStateOf(false) }
    var pendingCropPath by rememberSaveable(ownerKind, ownerId) { mutableStateOf<String?>(null) }
    var previewPath by rememberSaveable(ownerKind, ownerId) { mutableStateOf<String?>(null) }
    var pdfPreview by rememberSaveable(ownerKind, ownerId) { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var queue by rememberSaveable(ownerKind, ownerId) { mutableStateOf(emptyList<String>()) }
    var replacingIndex by rememberSaveable(ownerKind, ownerId) { mutableStateOf(-1) }
    var selectedPage by rememberSaveable(ownerKind, ownerId) { mutableStateOf(0) }
    var editingPage by rememberSaveable(ownerKind, ownerId) { mutableStateOf(false) }
    var sourceLaunched by rememberSaveable(ownerKind, ownerId) { mutableStateOf(false) }
    var error by rememberSaveable(ownerKind, ownerId) { mutableStateOf<String?>(null) }
    val latestOnCaptured by rememberUpdatedState(onDocumentCaptured)
    val picker = rememberPhotoPicker(storage, multiple = true) { sources ->
        if (sources.isNotEmpty() && !busy) scope.launch {
            busy = true
            val prepared = mutableListOf<String>()
            try {
                for (source in sources.take(if (replacingIndex >= 0) 1 else MAX_SCANNED_PAGES - pages.size)) {
                    prepared += adjustmentStore.prepare(source).absolutePath
                }
                queue = queue + prepared
                error = null
            } catch (cancelled: CancellationException) {
                prepared.forEach(adjustmentStore::discard); throw cancelled
            } catch (_: Exception) {
                prepared.forEach(adjustmentStore::discard)
                error = "No se pudieron leer las fotografías seleccionadas."
            } finally { busy = false }
        }
    }
    LaunchedEffect(queue, pendingCropPath, busy) {
        if (!busy && pendingCropPath == null && queue.isNotEmpty()) {
            pendingCropPath = queue.first()
            queue = queue.drop(1)
        }
    }
    LaunchedEffect(initialGallery, initialCamera) {
        if (!sourceLaunched) {
            sourceLaunched = true
            if (initialGallery) picker.pickFromGallery() else if (initialCamera) picker.takePhoto()
        }
    }

    if (choosingSource) PhotoSourceDialog(
        title = "Añadir página al documento",
        cameraAvailable = remember(context) { context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) },
        onCamera = { choosingSource = false; picker.takePhoto() },
        onGallery = { choosingSource = false; picker.pickFromGallery() },
        onDismiss = { choosingSource = false }
    )

    pendingCropPath?.let { path ->
        if (!File(path).isFile) {
            LaunchedEffect(path) {
                pendingCropPath = null
                error = "La fotografía temporal ya no está disponible. Vuelve a hacerla o selecciónala de nuevo."
            }
        } else DocumentPageEditor(path, initialPage = if (editingPage) pages.getOrNull(replacingIndex) else null,
            onConfirm = { cropped ->
                if (replacingIndex in pages.indices) {
                    adjustmentStore.discard(pages[replacingIndex])
                    pages = pages.toMutableList().apply { set(replacingIndex, cropped.absolutePath) }
                } else pages = pages + cropped.absolutePath
                replacingIndex = -1
                adjustmentStore.discard(path)
                editingPage = false
                pendingCropPath = null
                error = null
            },
            onCancel = {
                adjustmentStore.discard(path)
                pendingCropPath = null
                editingPage = false
                replacingIndex = -1
            })
    }

    fun discardDraft() {
        pdfPreview?.let(storage::deletePendingFile)
        pdfPreview = null
        queue.forEach(adjustmentStore::discard)
        queue = emptyList()
        pages.forEach(adjustmentStore::discard)
        pages = emptyList()
        pendingCropPath?.let(adjustmentStore::discard)
        pendingCropPath = null
    }

    AlertDialog(
        onDismissRequest = { if (!busy && !saving) { discardDraft(); onDismiss() } },
        title = { Text("Escanear documento") },
        text = {
            Column(Modifier.heightIn(max = 600.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Fotografía o elige las páginas. Revisa y ordena las páginas antes de crear el PDF.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (pages.isNotEmpty()) {
                    val currentPages by rememberUpdatedState(pages)
                    val pageWidth = with(LocalDensity.current) { 96.dp.toPx() }
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pages.forEachIndexed { index, path ->
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                LocalImage(path, "Página " + (index + 1), Modifier.size(76.dp).pointerInput(path) {
                                    var distance = 0f
                                    detectDragGesturesAfterLongPress(onDragStart = { distance = 0f }) { change, amount ->
                                        distance += amount.x
                                        val from = currentPages.indexOf(path)
                                        if (from >= 0 && kotlin.math.abs(distance) >= pageWidth) {
                                            val to = (from + if (distance > 0) 1 else -1).coerceIn(currentPages.indices)
                                            pages = moveDocumentPage(currentPages, from, to)
                                            selectedPage = to
                                            distance = 0f
                                        }
                                        change.consume()
                                    }
                                }, contentScale = ContentScale.Fit, maxSide = 480,
                                    onClick = { selectedPage = index; previewPath = path })
                                Text(if (selectedPage == index) "● " + (index + 1) else (index + 1).toString(), style = MaterialTheme.typography.labelMedium)
                                TextButton(onClick = { selectedPage = index }) { Text("Seleccionar") }
                            }
                        }
                    }
                    val index = selectedPage.coerceIn(pages.indices)
                    val path = pages[index]
                    Text("Página " + (index + 1) + " de " + pages.size, style = MaterialTheme.typography.titleSmall)
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(enabled = !busy && index > 0, onClick = { pages = moveDocumentPage(pages, index, index - 1); selectedPage = index - 1 }) { Text("←") }
                        TextButton(enabled = !busy && index < pages.lastIndex, onClick = { pages = moveDocumentPage(pages, index, index + 1); selectedPage = index + 1 }) { Text("→") }
                        if (File(path + ".source").isFile) TextButton(enabled = !busy, onClick = {
                            val source = File(path + ".source")
                            scope.launch {
                                try {
                                    val copy = withContext(Dispatchers.IO) { source.copyTo(File(source.parentFile, "edicion_" + java.util.UUID.randomUUID())) }
                                    replacingIndex = index; editingPage = true; pendingCropPath = copy.absolutePath
                                } catch (e: CancellationException) { throw e }
                                catch (_: Exception) { error = "No se pudo abrir la página original." }
                            }
                        }) { Text("Editar") }
                        TextButton(enabled = !busy, onClick = { replacingIndex = index; choosingSource = true }) { Text("Repetir foto") }
                        TextButton(enabled = !busy, onClick = {
                            adjustmentStore.discard(path)
                            pages = pages.filterIndexed { pageIndex, _ -> pageIndex != index }
                            selectedPage = (index - 1).coerceAtLeast(0)
                        }) { Text("Quitar") }
                    }
                }
                OutlinedButton(enabled = !busy && pages.size < MAX_SCANNED_PAGES, onClick = { replacingIndex = -1; choosingSource = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (pages.isEmpty()) "Hacer foto o elegir primera página" else "Añadir otra página (${pages.size}/$MAX_SCANNED_PAGES)")
                }
                if (pages.isNotEmpty()) {
                    TextButton(enabled = !busy, onClick = {
                        busy = true
                        scope.launch {
                            try { pdfPreview = storage.savePendingGenerated("vista_previa", "pdf") { writeScannedPdf(pages, it) } }
                            catch (e: CancellationException) { throw e }
                            catch (_: Exception) { error = "No se pudo preparar la vista previa. Las páginas se conservan." }
                            finally { busy = false }
                        }
                    }) { Text("Previsualizar PDF") }
                    ChoiceField("Tipo de documento", categoryLabel(category), categories.map(::categoryLabel), !busy) { label ->
                        category = categories.first { categoryLabel(it) == label }
                    }
                    TextField(title, { title = it }, label = { Text("Nombre del documento") }, singleLine = true, enabled = !busy,
                        modifier = Modifier.fillMaxWidth())
                    DateField("Caduca el (opcional)", expiresAt, { expiresAt = it }, enabled = !busy)
                }
                (error ?: saveError)?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (pages.size >= MAX_SCANNED_PAGES) Text("Máximo de $MAX_SCANNED_PAGES páginas por PDF.", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            Button(enabled = pages.isNotEmpty() && title.isNotBlank() && !busy && !saving, onClick = {
                val dateProblem = dateError(expiresAt, required = false)
                if (dateProblem != null) { error = dateProblem; return@Button }
                busy = true
                error = null
                val pageSnapshot = pages.toList()
                scope.launch {
                    var storedPath: String? = null
                    val pendingMode = onDocumentCaptured != null
                    try {
                        val documentName = safeDocumentName(title)
                        if (documentName == null) { error = "Escribe un nombre válido para el documento."; return@launch }
                        storedPath = withContext(Dispatchers.IO) {
                            val writer: (java.io.OutputStream) -> Unit = { output -> writeScannedPdf(pageSnapshot, output) }
                            if (pendingMode) storage.savePendingGenerated(documentName, "pdf", writer)
                            else storage.saveNamedPdf(documentName, writer)
                        }
                        val filePath = requireNotNull(storedPath)
                        val displayName = "$documentName.pdf"
                        val attachment = HomeAttachment(ownerKind = ownerKind, ownerId = ownerId,
                            type = "DOCUMENTO", category = category, name = displayName, description = title.trim(),
                            path = filePath, mimeType = "application/pdf", createdAt = LocalDate.now().toString(),
                            expiresAt = expiresAt.ifBlank { null })
                        if (pendingMode) {
                            latestOnCaptured?.invoke(PendingScannedDocument(filePath, displayName, category, title.trim(), expiresAt.ifBlank { null }))
                            storedPath = null // draft state owns this private temporary PDF now.
                            discardDraft()
                            onDismiss()
                        } else {
                            workspace.save({
                                try { addAttachment(attachment) }
                                catch (e: Exception) { storage.delete(filePath); throw e }
                            }) {
                                discardDraft()
                                onDismiss()
                            }
                            storedPath = null // a failed Room insert is cleaned up inside the save action.
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        error = "No se pudo generar o guardar el PDF. Las páginas siguen disponibles para reintentar."
                    } finally {
                        storedPath?.let { path ->
                            if (pendingMode) storage.deletePendingFile(path) else storage.delete(path)
                        }
                        busy = false
                    }
                }
            }) { if (busy) CircularProgressIndicator() else Text(if (onDocumentCaptured == null) "Guardar PDF" else "Añadir a documentación") }
        },
        dismissButton = {
            TextButton(enabled = !busy && !saving, onClick = { discardDraft(); onDismiss() }) { Text("Cancelar") }
        }
    )

    pdfPreview?.let { path ->
        fun closePdf() { storage.deletePendingFile(path); pdfPreview = null }
        Dialog(onDismissRequest = ::closePdf, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
                Column(Modifier.fillMaxSize().padding(12.dp)) {
                    TextButton(onClick = ::closePdf) { Text("Cerrar vista previa") }
                    PdfPages(path)
                }
            }
        }
    }

    previewPath?.let { path ->
        Dialog(onDismissRequest = { previewPath = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Surface(Modifier.fillMaxWidth(.96f).fillMaxHeight(.92f), shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surface) {
                Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Vista previa de la página", style = MaterialTheme.typography.titleLarge)
                    LocalImage(path, "Página escaneada ampliada", Modifier.weight(1f).fillMaxWidth(),
                        contentScale = ContentScale.Fit, maxSide = 1800)
                    TextButton(onClick = { previewPath = null }, modifier = Modifier.align(androidx.compose.ui.Alignment.End)) { Text("Cerrar") }
                }
            }
        }
    }
}
