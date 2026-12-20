package com.example.gestorempresa.ui.advanced.media

import android.net.Uri
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.example.gestorempresa.data.local.HomeAttachment
import com.example.gestorempresa.data.local.HomeDao
import com.example.gestorempresa.data.media.AttachmentStorage
import com.example.gestorempresa.data.media.attachmentAvailability
import com.example.gestorempresa.data.media.attachmentAvailabilityLabel
import com.example.gestorempresa.data.media.AttachmentAvailability
import com.example.gestorempresa.ui.home.HomeWorkspaceViewModel
import java.time.LocalDate

/**
 * Foto de un empleado o subcontratado. Al tocarla (o «Cambiar foto») se abre el flujo reutilizable
 * Cámara/Galería → ajuste → confirmar. La ruta se guarda en el campo fotoUrl que ya tenían las fichas.
 */
@Composable
fun WorkerPhotoHeader(workerKind: String, workerId: Long, photoPath: String?, initials: String,
    storage: AttachmentStorage, workspace: HomeWorkspaceViewModel) {
    val saving by workspace.saving.collectAsState()
    suspend fun HomeDao.setPhoto(path: String?) =
        if (workerKind == "EMPLEADO") setEmployeePhoto(workerId, path) else setSubcontractorPhoto(workerId, path)
    var viewingPhoto by rememberSaveable(photoPath) { mutableStateOf(false) }
    var adjustingExisting by rememberSaveable(photoPath) { mutableStateOf(false) }
    var removeConfirmed by remember { mutableStateOf(false) }
    val flow = rememberImageCaptureFlow(storage, title = "Fotografía", circleGuide = true,
        onConfirmed = { cropped ->
            // Se copia antes de devolver el control: el archivo recortado es temporal.
            val stored = storage.importCameraPhoto(cropped, "foto_${workerKind.lowercase()}_$workerId")
            workspace.save({
                try { setPhoto(stored.path) } catch (e: Exception) { storage.delete(stored.path); throw e }
                // Se conserva la copia anterior al sustituir la foto.
            }) {}
        },
        onRemove = photoPath?.let { { removeConfirmed = true } })
    if (removeConfirmed) androidx.compose.material3.AlertDialog(onDismissRequest = { removeConfirmed = false }, title = { Text("Quitar fotografía") },
        confirmButton = { androidx.compose.material3.TextButton(onClick = { workspace.save({ setPhoto(null) }) { removeConfirmed = false } }) { Text("Quitar") } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = { removeConfirmed = false }) { Text("Cancelar") } })
    if (adjustingExisting && photoPath != null) PhotoAdjustmentScreen(java.io.File(photoPath + ".source").takeIf { it.isFile }?.path ?: photoPath, savedPath = photoPath, title = "Editar fotografía guardada", onCancel = { adjustingExisting = false }, onConfirm = { cropped ->
        val stored = storage.importCameraPhoto(cropped, "foto_${workerKind.lowercase()}_$workerId")
        workspace.save({ try { setPhoto(stored.path) } catch (e: Exception) { storage.delete(stored.path); throw e } }) { adjustingExisting = false }
    })
    if (viewingPhoto && photoPath != null) androidx.compose.ui.window.Dialog(onDismissRequest = { viewingPhoto = false }, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().padding(12.dp)) {
                TextButton(onClick = { viewingPhoto = false }) { Text("Cerrar") }
                Box(Modifier.weight(1f).fillMaxWidth()) { com.example.gestorempresa.ui.advanced.documents.ZoomablePhoto(photoPath, "Fotografía completa") }
                TextButton(onClick = { viewingPhoto = false; adjustingExisting = true }) { Text("Editar encuadre") }
            }
        }
    }
    val availability = photoPath?.let { attachmentAvailability(it, storage.folder) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Box(Modifier.size(96.dp).clip(CircleShape), contentAlignment = Alignment.Center) {
            LocalImage(photoPath.takeIf { availability == AttachmentAvailability.LOCAL }, "Foto", Modifier.fillMaxSize(), maxSide = 384,
                onClick = if (availability == AttachmentAvailability.LOCAL) ({ viewingPhoto = true }) else null,
                placeholder = { PersonPlaceholder(initials) })
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            FilledTonalButton(enabled = !saving && !flow.busy, onClick = flow.start) {
                Text(if (flow.busy) "Preparando…" else if (photoPath == null) "📷 Añadir foto" else "📷 Cambiar foto")
            }
            if (availability != null && availability != AttachmentAvailability.LOCAL) Text(attachmentAvailabilityLabel(availability), style = MaterialTheme.typography.bodySmall)
            if (photoPath != null) TextButton(enabled = !saving, onClick = { removeConfirmed = true }) { Text("Quitar foto") }
            if (photoPath != null && availability == AttachmentAvailability.LOCAL) androidx.compose.material3.TextButton(onClick = { adjustingExisting = true }) { Text("Editar encuadre") }
            Text("Cámara o galería, con ajuste del encuadre.", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Imagen predeterminada de una persona sin foto: sus iniciales sobre un círculo de color. */
@Composable
fun PersonPlaceholder(initials: String) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.primaryContainer) {
        Box(contentAlignment = Alignment.Center) {
            Text(initials.ifBlank { "?" }, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
        }
    }
}

/**
 * Galería de fotos de un servicio, proyecto o material (trabajos realizados, estado de la obra…).
 * Cada foto pasa por el mismo flujo de cámara/galería y ajuste antes de guardarse.
 */
@Composable
fun PhotosCard(ownerKind: String, ownerId: Long, attachments: List<HomeAttachment>, storage: AttachmentStorage,
    workspace: HomeWorkspaceViewModel, onOpen: (HomeAttachment) -> Unit, title: String = "📷 Fotografías") {
    val photos = attachments.filter { it.ownerKind == ownerKind && it.ownerId == ownerId && it.type == "FOTO" }
    val saving by workspace.saving.collectAsState()
    var captureAsCover by rememberSaveable(ownerKind, ownerId) { mutableStateOf(false) }
    var editingPhoto by remember { mutableStateOf<HomeAttachment?>(null) }
    var adjustingPhoto by remember { mutableStateOf<HomeAttachment?>(null) }
    var deletingPhoto by remember { mutableStateOf<HomeAttachment?>(null) }
    var viewingPhoto by remember { mutableStateOf<Long?>(null) }
    viewingPhoto?.let { id ->
        com.example.gestorempresa.ui.advanced.documents.FullscreenPhotos(photos, id) { viewingPhoto = null }
    }
    val context = LocalContext.current
    var replacingPhotoId by rememberSaveable { mutableStateOf<Long?>(null) }
    var selectedImage by rememberSaveable { mutableStateOf<String?>(null) }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) replacingPhotoId = null
        else {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            selectedImage = uri.toString()
        }
    }
    val flow = rememberImageCaptureFlow(storage, title = "Añadir imagen", circleGuide = false, onConfirmed = { cropped ->
        val stored = storage.importCameraPhoto(cropped, "foto_${ownerKind.lowercase()}_$ownerId")
        workspace.save({
            try {
                val value = HomeAttachment(ownerKind = ownerKind, ownerId = ownerId, type = "FOTO", category = "FOTO",
                    name = stored.displayName, path = stored.path, mimeType = "image/jpeg", createdAt = LocalDate.now().toString())
                if (ownerKind == "PROYECTO") addProjectPhoto(value, captureAsCover) else addAttachment(value)
            } catch (e: Exception) { storage.delete(stored.path); throw e }
        }) {}
    })
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (photos.isEmpty()) Text("Todavía no hay fotos.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            else LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(photos, key = { it.id }) { photo ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        val availability = attachmentAvailability(photo.path, storage.folder)
                        LocalImage(photo.path.takeIf { availability == AttachmentAvailability.LOCAL }, photo.name, Modifier.size(112.dp).clip(RoundedCornerShape(12.dp)), maxSide = 320, onClick = { viewingPhoto = photo.id })
                        if (availability != AttachmentAvailability.LOCAL) Text(attachmentAvailabilityLabel(availability), style = MaterialTheme.typography.labelSmall)
                        Text(if (photo.category == "PORTADA") "Portada · ${photo.createdAt}" else photo.createdAt,
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row {
                            if (ownerKind == "PROYECTO" && photo.category != "PORTADA") TextButton(enabled = !saving,
                                onClick = { workspace.save({ setProjectCover(ownerId, photo.id) }) {} }) { Text("Establecer portada") }
                            if (availability != AttachmentAvailability.LOCAL) TextButton(enabled = !saving, onClick = {
                                replacingPhotoId = photo.id; imagePicker.launch(arrayOf("image/*"))
                            }) { Text("Seleccionar copia") }
                            if (availability == AttachmentAvailability.LOCAL) TextButton(enabled = !saving, onClick = { adjustingPhoto = photo }) { Text("Editar encuadre") }
                            TextButton(enabled = !saving, onClick = { editingPhoto = photo }) { Text("Detalles") }
                            TextButton(enabled = !saving, onClick = { deletingPhoto = photo }) { Text("Eliminar") }
                        }
                    }
                }
            }
            if (ownerKind == "PROYECTO") Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(enabled = !saving && !flow.busy, onClick = { captureAsCover = true; flow.start() }, modifier = Modifier.weight(1f)) {
                    Text(if (flow.busy) "Preparando…" else "Añadir portada")
                }
                OutlinedButton(enabled = !saving && !flow.busy, onClick = { captureAsCover = false; flow.start() }, modifier = Modifier.weight(1f)) {
                    Text(if (flow.busy) "Preparando…" else "Añadir a galería")
                }
            } else FilledTonalButton(enabled = !saving && !flow.busy, onClick = { captureAsCover = false; flow.start() }) {
                Text(if (flow.busy) "Preparando…" else "📷 Añadir foto")
            }
        }
    }
    adjustingPhoto?.let { photo ->
        PhotoAdjustmentScreen(java.io.File(photo.path + ".source").takeIf { it.isFile }?.path ?: photo.path, savedPath = photo.path, title = "Editar fotografía guardada", circleGuide = false, onCancel = { adjustingPhoto = null }, onConfirm = { cropped ->
            val stored = storage.importCameraPhoto(cropped, "foto_${ownerKind.lowercase()}_$ownerId")
            workspace.save({
                try { updateAttachmentFile(photo.id, stored.path, stored.mimeType, photo.name) }
                catch (e: Exception) { storage.delete(stored.path); throw e }
            }) { adjustingPhoto = null }
        })
    }
    var replacementPath by rememberSaveable { mutableStateOf<String?>(null) }
    val adjustmentStore = remember(context) { PhotoAdjustmentStore(context) }
    LaunchedEffect(selectedImage) {
        val uri = selectedImage ?: return@LaunchedEffect
        try { replacementPath = adjustmentStore.prepare(PhotoSource.Gallery(Uri.parse(uri))).path }
        catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: Exception) { android.widget.Toast.makeText(context, "No se pudo abrir la fotografía", android.widget.Toast.LENGTH_LONG).show(); replacingPhotoId = null }
        finally { runCatching { context.contentResolver.releasePersistableUriPermission(Uri.parse(uri), Intent.FLAG_GRANT_READ_URI_PERMISSION) }; selectedImage = null }
    }
    replacementPath?.let { path ->
        val target = photos.firstOrNull { it.id == replacingPhotoId }
        fun close() { adjustmentStore.discard(path); replacementPath = null; replacingPhotoId = null }
        if (target == null) LaunchedEffect(path) { close() } else PhotoAdjustmentScreen(path, title = "Ajustar copia", circleGuide = false, onCancel = { close() }, onConfirm = { cropped ->
            val stored = storage.importCameraPhoto(cropped, "foto_" + ownerKind.lowercase() + "_" + ownerId)
            workspace.save({ try { updateAttachmentFile(target.id, stored.path, stored.mimeType, target.name) } catch (e: Exception) { storage.delete(stored.path); throw e } }) { close() }
        })
    }
    editingPhoto?.let { photo ->
        var name by remember(photo.id) { mutableStateOf(photo.name) }
        var description by remember(photo.id) { mutableStateOf(photo.description) }
        var category by remember(photo.id) { mutableStateOf(if (photo.category == "PORTADA") "" else photo.category.takeUnless { it == "FOTO" }.orEmpty()) }
        AlertDialog(onDismissRequest = { editingPhoto = null }, title = { Text("Detalles de la fotografía") }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                androidx.compose.material3.OutlinedTextField(name, { name = it }, label = { Text("Título") }, singleLine = true)
                androidx.compose.material3.OutlinedTextField(description, { description = it }, label = { Text("Descripción (opcional)") }, minLines = 2)
                androidx.compose.material3.OutlinedTextField(category, { category = it }, label = { Text("Categoría (opcional)") }, singleLine = true)
            }
        }, confirmButton = { Button(enabled = !saving, onClick = {
            val storedCategory = if (photo.category == "PORTADA") "PORTADA" else category.trim().ifBlank { "FOTO" }
            workspace.save({
                if (ownerKind == "PROYECTO") updateProjectPhotoDetails(ownerId, photo.id, name.trim().ifBlank { photo.name }, description.trim(), storedCategory)
                else updateAttachmentDetails(photo.id, name.trim().ifBlank { photo.name }, description.trim(), storedCategory)
            }) { editingPhoto = null }
        }) { Text("Guardar") } }, dismissButton = { TextButton(onClick = { editingPhoto = null }) { Text("Cancelar") } })
    }
    deletingPhoto?.let { photo ->
        AlertDialog(onDismissRequest = { deletingPhoto = null }, title = { Text("Eliminar fotografía") },
            text = { Text(if (photo.category == "PORTADA") "Se quitará esta foto. Otra foto de la galería pasará a ser portada si existe." else "Se quitará esta foto de la galería.") },
            confirmButton = { Button(enabled = !saving, onClick = {
                workspace.save({ if (ownerKind == "PROYECTO") deleteProjectPhoto(ownerId, photo.id) else deleteAttachment(photo.id); if (attachmentsUsingPath(photo.path) == 0) storage.delete(photo.path) }) { deletingPhoto = null }
            }) { Text("Eliminar") } }, dismissButton = { TextButton(onClick = { deletingPhoto = null }) { Text("Cancelar") } })
    }
}
