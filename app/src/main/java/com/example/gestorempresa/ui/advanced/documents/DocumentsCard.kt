package com.example.gestorempresa.ui.advanced.documents

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.gestorempresa.data.local.HomeAttachment
import com.example.gestorempresa.data.media.AttachmentStorage
import com.example.gestorempresa.data.media.attachmentAvailability
import com.example.gestorempresa.data.media.attachmentAvailabilityLabel
import com.example.gestorempresa.data.media.AttachmentAvailability
import com.example.gestorempresa.data.media.PdfCheck
import com.example.gestorempresa.data.media.checkDocument
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch
import com.example.gestorempresa.ui.home.ChoiceField
import com.example.gestorempresa.ui.home.HomeWorkspaceState
import com.example.gestorempresa.ui.home.HomeWorkspaceViewModel
import com.example.gestorempresa.ui.advanced.forms.DateField
import com.example.gestorempresa.ui.advanced.forms.dateError
import java.time.LocalDate

/** Tipos de documento que se pueden adjuntar y su nombre visible. */
val documentCategories = linkedMapOf(
    "CONTRATO" to "Contrato",
    "CERTIFICADO" to "Certificado",
    "CURSO" to "Curso / formación",
    "MEDICO" to "Reconocimiento médico",
    "LABORAL" to "Documentación laboral",
    "PRESUPUESTO" to "Presupuesto",
    "FACTURA" to "Factura / justificante de gasto",
    "INFORME" to "Informe",
    "OTRO" to "Otro"
)

fun categoryLabel(code: String): String = documentCategories[code] ?: code

/** Los documentos que tienen sentido para cada tipo de ficha. */
fun categoriesFor(ownerKind: String): List<String> = when (ownerKind) {
    "EMPLEADO", "SUBCONTRATADO" -> listOf("CONTRATO", "CERTIFICADO", "CURSO", "MEDICO", "LABORAL", "OTRO")
    "PROYECTO" -> listOf("PRESUPUESTO", "FACTURA", "CONTRATO", "CERTIFICADO", "INFORME", "OTRO")
    "PROVEEDOR" -> listOf("FACTURA", "PRESUPUESTO", "CONTRATO", "OTRO")
    "MOVIMIENTO" -> listOf("FACTURA", "OTRO")
    else -> listOf("CERTIFICADO", "FACTURA", "OTRO")
}

/**
 * Tarjeta de documentación de una ficha: lista los documentos adjuntos y permite consultarlos,
 * sustituirlos, borrarlos y adjuntar nuevos con su fecha de caducidad.
 * El selector ofrece PDF/Word/Excel y valida el contenido real antes de copiarlo; las imágenes se rechazan.
 */
@Composable
fun DocumentsCard(ownerKind: String, ownerId: Long, state: HomeWorkspaceState, storage: AttachmentStorage,
    workspace: HomeWorkspaceViewModel, onOpen: (HomeAttachment) -> Unit, extraActions: @Composable () -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val documents = state.attachments.filter { it.ownerKind == ownerKind && it.ownerId == ownerId && it.type == "DOCUMENTO" }
    val saving by workspace.saving.collectAsState()
    var pendingUri by rememberSaveable { mutableStateOf<String?>(null) }
    var previewUri by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingName by rememberSaveable { mutableStateOf("") }
    var pendingMime by rememberSaveable { mutableStateOf("") }
    var replacingId by rememberSaveable { mutableStateOf<Long?>(null) }
    var replacementUri by rememberSaveable { mutableStateOf<String?>(null) }
    var replacementId by rememberSaveable { mutableStateOf<Long?>(null) }
    var replacementName by rememberSaveable { mutableStateOf("") }
    var replacementMime by rememberSaveable { mutableStateOf("") }
    var scanning by rememberSaveable(ownerKind, ownerId) { mutableStateOf(false) }
    var scanSource by rememberSaveable(ownerKind, ownerId) { mutableStateOf("ELEGIR") }
    var choosingDocument by remember { mutableStateOf(false) }
    var pickError by remember { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf<HomeAttachment?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) { replacingId = null; return@rememberLauncherForActivityResult } // Cancelado: no es un error.
        scope.launch {
            pickError = null
            val check = checkDocument(context, uri)
            when (check) {
                is PdfCheck.Invalid -> { pickError = check.reason; replacingId = null }
                is PdfCheck.Valid -> {
                    val target = documents.firstOrNull { it.id == replacingId }
                    if (replacingId != null && target == null) {
                        replacingId = null; pickError = "El documento ya no está en esta ficha."; return@launch
                    }
                    replacingId = null
                    if (target != null) {
                        runCatching { context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                        replacementId = target.id; replacementUri = uri.toString()
                        replacementName = check.fileName; replacementMime = check.mimeType
                    } else {
                        try { context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) { }
                        pendingName = check.fileName; pendingMime = check.mimeType; pendingUri = uri.toString()
                    }
                }
            }
        }
    }
    val mimeTypes = arrayOf("application/pdf", "application/msword", "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "application/vnd.ms-excel", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "application/octet-stream")
    val today = LocalDate.now().toString()

    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("📄 Documentación", style = MaterialTheme.typography.titleMedium)
            Text("Formatos admitidos: PDF, DOC, DOCX, XLS y XLSX (máximo 20 MB). Las imágenes se añaden desde Fotografías.", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (documents.isEmpty()) Text("No hay documentos adjuntos.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            documents.forEach { doc ->
                val expired = doc.expiresAt != null && doc.expiresAt <= today
                val soon = doc.expiresAt != null && !expired && doc.expiresAt <= LocalDate.now().plusDays(30).toString()
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                            Text(doc.name.substringAfterLast('.', "DOC").uppercase(), Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        }
                        Column(Modifier.weight(1f)) {
                            Text(doc.name, style = MaterialTheme.typography.bodyLarge)
                            Text(attachmentAvailabilityLabel(attachmentAvailability(doc.path, storage.folder)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (doc.description.isNotBlank()) Text(doc.description, style = MaterialTheme.typography.bodySmall)
                            Text(categoryLabel(doc.category) + (doc.expiresAt?.let { if (expired) " · Caducado: $it" else " · Caduca: $it" } ?: ""),
                                style = MaterialTheme.typography.bodySmall,
                                color = when { expired -> MaterialTheme.colorScheme.error; soon -> MaterialTheme.colorScheme.tertiary; else -> MaterialTheme.colorScheme.onSurfaceVariant })
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = { onOpen(doc) }) { Text("Ver") }
                        TextButton(enabled = !saving, onClick = { replacingId = doc.id; picker.launch(mimeTypes) }) { Text(if (attachmentAvailability(doc.path, storage.folder) == AttachmentAvailability.LOCAL) "Sustituir" else "Seleccionar copia") }
                        TextButton(enabled = !saving, onClick = { deleting = doc }) { Text("Borrar") }
                    }
                }
            }
            pickError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = !saving, onClick = { pickError = null; choosingDocument = true }) { Text("Adjuntar documento") }
                extraActions()
            }
        }
    }

    if (choosingDocument) AlertDialog(onDismissRequest = { choosingDocument = false }, title = { Text("Adjuntar documento") }, text = {
        Column {
            TextButton(onClick = { choosingDocument = false; scanSource = "CAMARA"; scanning = true }) { Text("Escanear con cámara") }
            TextButton(onClick = { choosingDocument = false; scanSource = "GALERIA"; scanning = true }) { Text("Seleccionar fotografías de la galería") }
            TextButton(onClick = { choosingDocument = false; picker.launch(arrayOf("application/pdf")) }) { Text("Seleccionar archivo PDF") }
            TextButton(onClick = { choosingDocument = false; picker.launch(mimeTypes) }) { Text("Otros documentos compatibles") }
        }
    }, confirmButton = { TextButton(onClick = { choosingDocument = false }) { Text("Cancelar") } })
    if (scanning) DocumentScanDialog(ownerKind, ownerId, storage, workspace,
        initialGallery = scanSource == "GALERIA", initialCamera = scanSource == "CAMARA") { scanning = false }

    pendingUri?.let { uri ->
        AttachDocumentDialog(categoriesFor(ownerKind), saving, workspace.saveError.collectAsState().value, fileName = pendingName,
            onPreview = if (pendingMime == "application/pdf") { { previewUri = uri } } else null,
            onDismiss = {
                runCatching { context.contentResolver.releasePersistableUriPermission(Uri.parse(uri), android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                pendingUri = null; pendingName = ""; pendingMime = ""; workspace.saveError.value = null
            }) { description, category, expiresAt ->
            workspace.save({
                val stored = storage.importUri(Uri.parse(uri), ownerKind.lowercase()).copy(mimeType = pendingMime)
                // Si falla la base de datos no se deja el archivo copiado sin registro.
                try {
                    addAttachment(HomeAttachment(ownerKind = ownerKind, ownerId = ownerId, type = "DOCUMENTO", category = category,
                        name = pendingName, description = description, path = stored.path, mimeType = stored.mimeType,
                        createdAt = LocalDate.now().toString(), expiresAt = expiresAt))
                    runCatching { context.contentResolver.releasePersistableUriPermission(Uri.parse(uri), android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                } catch (e: Exception) { storage.delete(stored.path); throw e }
            }) { pendingUri = null; pendingName = ""; pendingMime = "" }
        }
    }
    previewUri?.let { uri -> DocumentUriPreview(uri, storage) { previewUri = null } }
    replacementUri?.let { uri ->
        val target = documents.firstOrNull { it.id == replacementId }
        fun cancelReplacement() {
            runCatching { context.contentResolver.releasePersistableUriPermission(Uri.parse(uri), android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            replacementUri = null; replacementId = null; replacementName = ""; replacementMime = ""
        }
        AlertDialog(onDismissRequest = { if (!saving) cancelReplacement() },
            title = { Text("Confirmar copia del documento") },
            text = { Text(if (target == null) "El documento original ya no está en esta ficha." else
                "Asociar «$replacementName» a «" + target.name + "» en esta ficha. Se conservará cualquier copia anterior.") },
            confirmButton = { Button(enabled = !saving && target != null, onClick = {
                if (target != null) workspace.save({
                    val checked = checkDocument(context, Uri.parse(uri))
                    require(checked is PdfCheck.Valid && checked.fileName == replacementName && checked.mimeType == replacementMime) {
                        "El archivo seleccionado ya no es válido."
                    }
                    val stored = storage.importUri(Uri.parse(uri), ownerKind.lowercase())
                    try { updateAttachmentFile(target.id, stored.path, replacementMime, replacementName) }
                    catch (e: Exception) { storage.delete(stored.path); throw e }
                }) { cancelReplacement() }
            }) { Text("Confirmar") } },
            dismissButton = { TextButton(enabled = !saving, onClick = { cancelReplacement() }) { Text("Cancelar") } })
    }

    deleting?.let { doc ->
        AlertDialog(onDismissRequest = { deleting = null }, title = { Text("¿Borrar ${doc.name}?") },
            text = { Text("El documento se eliminará de este dispositivo. Esta acción no se puede deshacer.") },
            confirmButton = { Button(onClick = {
                workspace.save({ deleteAttachment(doc.id); if (attachmentsUsingPath(doc.path) == 0) storage.delete(doc.path) }) { deleting = null }
            }) { Text("Borrar") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancelar") } })
    }
}

/** Pide el nombre, el tipo y la fecha de caducidad (opcional) del documento elegido. */
@Composable
private fun AttachDocumentDialog(categories: List<String>, saving: Boolean, saveError: String?, fileName: String = "", onPreview: (() -> Unit)? = null, onDismiss: () -> Unit,
    onConfirm: (description: String, category: String, expiresAt: String?) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf(categories.first()) }
    var expiresAt by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(onDismissRequest = { if (!saving) onDismiss() }, title = { Text("Adjuntar documento") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (fileName.isNotBlank()) Text("Archivo: $fileName", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                onPreview?.let { TextButton(onClick = it) { Text("Previsualizar PDF") } }
                OutlinedTextField(name, { name = it }, label = { Text("Descripción (opcional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                ChoiceField("Tipo", categoryLabel(category), categories.map(::categoryLabel), !saving) { label ->
                    category = categories.first { categoryLabel(it) == label }
                }
                DateField("Caduca el", expiresAt, { expiresAt = it }, enabled = !saving, showErrors = error != null)
                Text("Si indicas una fecha, aparecerá en Avisos y en el Calendario antes de que caduque.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                (error ?: saveError)?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            Button(enabled = !saving, onClick = {
                val dateProblem = dateError(expiresAt, required = false)
                if (dateProblem != null) error = dateProblem
                else onConfirm(name.trim(), category, expiresAt.ifBlank { null })
            }) { Text(if (saving) "Guardando…" else "Guardar") }
        },
        dismissButton = { TextButton(enabled = !saving, onClick = onDismiss) { Text("Cancelar") } })
}
