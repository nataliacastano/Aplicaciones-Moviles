package com.example.gestorempresa.ui.advanced

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.input.KeyboardType
import com.example.gestorempresa.data.local.HomeAttachment
import com.example.gestorempresa.data.local.entities.ConsumoMaterialEntity
import com.example.gestorempresa.data.media.AttachmentStorage
import com.example.gestorempresa.ui.advanced.communication.ContactCard
import com.example.gestorempresa.ui.advanced.communication.ContactInfo
import com.example.gestorempresa.ui.advanced.communication.MessageTemplateStore
import com.example.gestorempresa.ui.advanced.documents.DocumentsCard
import com.example.gestorempresa.ui.advanced.forms.DateField
import com.example.gestorempresa.ui.advanced.forms.dateError
import com.example.gestorempresa.ui.advanced.documents.writeProjectReport
import com.example.gestorempresa.ui.advanced.map.ProjectMapCard
import com.example.gestorempresa.ui.advanced.map.WorkZonesCard
import com.example.gestorempresa.ui.advanced.media.PhotosCard
import com.example.gestorempresa.ui.advanced.media.WorkerPhotoHeader
import com.example.gestorempresa.ui.advanced.media.LocalImage
import com.example.gestorempresa.ui.advanced.stats.projectCosts
import com.example.gestorempresa.ui.home.*
import java.time.LocalDate

/** Tipo de propietario con el que se guardan los adjuntos de cada ficha. */
fun CatalogKind.ownerKind(): String = when (this) {
    CatalogKind.EMPLOYEES -> "EMPLEADO"
    CatalogKind.SUBCONTRACTORS -> "SUBCONTRATADO"
    CatalogKind.PROJECTS -> "PROYECTO"
    CatalogKind.SUPPLIERS -> "PROVEEDOR"
    CatalogKind.MATERIALS -> "MATERIAL"
}

/** Archivos que hay que borrar del móvil al eliminar un registro (fotos y documentos). */
fun HomeWorkspaceState.filesOwnedBy(selection: CatalogSelection): List<String> {
    val owner = selection.kind.ownerKind()
    val own = attachments.filter { it.ownerKind == owner && it.ownerId == selection.id }.map { it.path }
    val photo = when (selection.kind) {
        CatalogKind.EMPLOYEES -> employees.firstOrNull { it.id == selection.id }?.fotoUrl
        CatalogKind.SUBCONTRACTORS -> subcontractors.firstOrNull { it.id == selection.id }?.fotoUrl
        else -> null
    }
    val supplierMaterials = if (selection.kind == CatalogKind.SUPPLIERS) {
        val ids = materials.filter { it.proveedorId == selection.id }.map { it.id }.toSet()
        attachments.filter { it.ownerKind == "MATERIAL" && it.ownerId in ids }.map { it.path }
    } else emptyList()
    return own + listOfNotNull(photo) + supplierMaterials
}

/** Parte superior de la ficha: foto (cámara/galería) y botones de comunicación (WhatsApp/Email/llamar). */
@Composable
fun AdvancedDetailHeader(selection: CatalogSelection, state: HomeWorkspaceState, workspace: HomeWorkspaceViewModel, storage: AttachmentStorage,
    templates: MessageTemplateStore) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        when (selection.kind) {
            CatalogKind.EMPLOYEES -> state.employees.firstOrNull { it.id == selection.id }?.let { e ->
                WorkerPhotoHeader("EMPLEADO", e.id, e.fotoUrl, "${e.nombre.take(1)}${e.apellidos.take(1)}".uppercase(), storage, workspace)
                ContactCard(ContactInfo("EMPLEADO", e.id, "${e.nombre} ${e.apellidos}", e.telefono, e.email), state, templates)
            }
            CatalogKind.SUBCONTRACTORS -> state.subcontractors.firstOrNull { it.id == selection.id }?.let { s ->
                WorkerPhotoHeader("SUBCONTRATADO", s.id, s.fotoUrl, s.nombreComercial.take(2).uppercase(), storage, workspace)
                ContactCard(ContactInfo("SUBCONTRATADO", s.id, s.personaContacto.ifBlank { s.nombreComercial }, s.telefono, s.email), state, templates)
            }
            CatalogKind.SUPPLIERS -> state.suppliers.firstOrNull { it.id == selection.id }?.let { p ->
                ContactCard(ContactInfo("PROVEEDOR", p.id, p.personaContacto.ifBlank { p.nombreEmpresa }, p.telefono, p.email), state, templates)
            }
            CatalogKind.PROJECTS -> {
                val cover = state.attachments.firstOrNull { it.ownerKind == "PROYECTO" && it.ownerId == selection.id && it.type == "FOTO" && it.category == "PORTADA" }
                if (cover != null) LocalImage(cover.path, cover.name, Modifier.fillMaxWidth().height(180.dp).clip(RoundedCornerShape(16.dp)), maxSide = 1280)
                else Card(Modifier.fillMaxWidth().height(130.dp), shape = RoundedCornerShape(16.dp)) {
                    Box(contentAlignment = Alignment.Center) { Text("📷 Añade una portada en Fotografías", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
            else -> Unit
        }
    }
}

/** Parte inferior de la ficha: mapa, fotos, materiales usados y documentos (PDF). */
@Composable
fun AdvancedDetailFooter(selection: CatalogSelection, state: HomeWorkspaceState, workspace: HomeWorkspaceViewModel, storage: AttachmentStorage,
    companyName: String, onOpenAttachment: (HomeAttachment) -> Unit, onOpenMap: () -> Unit, onPickLocation: (Long) -> Unit,
    onRegisterMaterial: (Long) -> Unit = {}, materialToStartUse: Long? = null, onMaterialUseFlowFinished: () -> Unit = {},
    onAddProjectMovement: (Long, Boolean) -> Unit = { _, _ -> }) {
    val owner = selection.kind.ownerKind()
    val saveError by workspace.saveError.collectAsState()
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        saveError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (selection.kind == CatalogKind.PROJECTS) {
            state.projects.firstOrNull { it.id == selection.id }?.let { project ->
                ProjectMapCard(project, onOpenMap) { onPickLocation(project.id) }
                ProjectFinanceCard(project.id, state, workspace, onAddProjectMovement)
                MaterialUsageCard(project.id, state, workspace, onRegisterMaterial,
                    materialToStartUse.takeIf { project.id == selection.id }, onMaterialUseFlowFinished)
                PhotosCard(owner, project.id, state.attachments, storage, workspace, onOpenAttachment, "📷 Fotos del servicio y trabajos realizados")
            }
        }
        if (selection.kind == CatalogKind.EMPLOYEES || selection.kind == CatalogKind.SUBCONTRACTORS)
            WorkZonesCard(owner, selection.id, state, workspace)
        if (selection.kind == CatalogKind.MATERIALS) PhotosCard(owner, selection.id, state.attachments, storage, workspace, onOpenAttachment)
        DocumentsCard(owner, selection.id, state, storage, workspace, onOpenAttachment, extraActions = {
            if (selection.kind == CatalogKind.PROJECTS) {
                val saving by workspace.saving.collectAsState()
                OutlinedButton(enabled = !saving, onClick = {
                    val snapshot = state
                    workspace.save({
                        val path = storage.saveGenerated("informe_proyecto_${selection.id}", "pdf") { out ->
                            writeProjectReport(snapshot, selection.id, companyName, out)
                        }
                        val title = snapshot.projects.firstOrNull { it.id == selection.id }?.titulo ?: "Proyecto"
                        addAttachment(HomeAttachment(ownerKind = owner, ownerId = selection.id, type = "DOCUMENTO", category = "INFORME",
                            name = "Informe de costes · $title · ${LocalDate.now()}", path = path, mimeType = "application/pdf",
                            createdAt = LocalDate.now().toString()))
                    }) {}
                }) { Text("Generar informe PDF") }
            }
        })
    }
}

@Composable
private fun ProjectFinanceCard(projectId: Long, state: HomeWorkspaceState, workspace: HomeWorkspaceViewModel,
    onAddMovement: (Long, Boolean) -> Unit) {
    val project = state.projects.firstOrNull { it.id == projectId } ?: return
    val costs = state.projectCosts(projectId)
    val budget = state.projectBudgets.firstOrNull { it.projectId == projectId }
    val saving by workspace.saving.collectAsState()
    var editing by rememberSaveable(projectId) { mutableStateOf(false) }
    var amount by rememberSaveable(projectId, budget?.amountCents) { mutableStateOf(budget?.amountCents?.let { "%.2f".format(it / 100.0) }.orEmpty()) }
    var notes by rememberSaveable(projectId, budget?.notes) { mutableStateOf(budget?.notes.orEmpty()) }
    var error by rememberSaveable(projectId) { mutableStateOf<String?>(null) }
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Resumen económico", style = MaterialTheme.typography.titleMedium)
            FinanceLine("Presupuesto acordado", budget?.let { "${"%.2f".format(it.amountCents / 100.0)} €" } ?: "Sin presupuesto")
            FinanceLine("Cobrado", "${"%.2f".format(costs.income)} €")
            costs.pendingIncome?.let { FinanceLine("Pendiente de cobro", "${"%.2f".format(it)} €") }
            HorizontalDivider()
            FinanceLine("Personal (partes registrados)", "${"%.2f".format(costs.personnel)} €")
            FinanceLine("Materiales utilizados", "${"%.2f".format(costs.materials)} €")
            FinanceLine("Otros gastos", "${"%.2f".format(costs.otherExpenses)} €")
            FinanceLine("Costes registrados", "${"%.2f".format(costs.registeredExpenses)} €")
            FinanceLine("Resultado de gestión", "${"%+.2f".format(costs.result)} €", emphasized = true)
            if (costs.income > 0) Text("El presupuesto no se suma a lo cobrado. Los cobros se registran por separado y reducen el pendiente.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = !saving, onClick = { onAddMovement(projectId, true) }, modifier = Modifier.weight(1f)) { Text("Añadir ingreso") }
                OutlinedButton(enabled = !saving, onClick = { onAddMovement(projectId, false) }, modifier = Modifier.weight(1f)) { Text("Añadir gasto") }
            }
            OutlinedButton(enabled = !saving, onClick = {
                amount = budget?.amountCents?.let { "%.2f".format(it / 100.0) }.orEmpty()
                notes = budget?.notes.orEmpty(); error = null; editing = true
            }, modifier = Modifier.fillMaxWidth()) { Text(if (budget == null) "Registrar presupuesto" else "Editar presupuesto") }
        }
    }
    if (editing) AlertDialog(onDismissRequest = { if (!saving) editing = false }, title = { Text("Presupuesto acordado") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Es una previsión acordada; no se contabiliza como dinero cobrado.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(amount, { amount = it.filter { c -> c.isDigit() || c == ',' || c == '.' } },
                label = { Text("Importe total (€)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
            OutlinedTextField(notes, { notes = it }, label = { Text("Notas (opcional)") }, minLines = 2)
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }, confirmButton = {
        Button(enabled = !saving, onClick = {
            val cents = moneyCents(amount)
            if (cents == null) error = "Indica un presupuesto mayor que 0, con hasta dos decimales."
            else workspace.save({ saveProjectBudget(com.example.gestorempresa.data.local.HomeProjectBudget(projectId, cents, notes.trim())) }) { editing = false }
        }) { Text(if (saving) "Guardando…" else "Guardar presupuesto") }
    }, dismissButton = {
        Row {
            if (budget != null) TextButton(enabled = !saving, onClick = {
                workspace.save({ deleteProjectBudget(projectId) }) { editing = false }
            }) { Text("Quitar") }
            TextButton(enabled = !saving, onClick = { editing = false }) { Text("Cancelar") }
        }
    })
}

@Composable
private fun FinanceLine(label: String, value: String, emphasized: Boolean = false) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = if (emphasized) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium)
        Text(value, style = if (emphasized) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
            color = if (emphasized) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
    }
}

/** Materiales usados en un servicio o proyecto, con el precio que tenían ese día. */
@Composable
private fun MaterialUsageCard(projectId: Long, state: HomeWorkspaceState, workspace: HomeWorkspaceViewModel,
    onRegisterMaterial: (Long) -> Unit, autoSelectMaterialId: Long?, onFlowFinished: () -> Unit) {
    val uses = state.materialUses.filter { it.unidadTrabajoId == projectId }
    val saving by workspace.saving.collectAsState()
    var adding by rememberSaveable(projectId) { mutableStateOf(false) }
    var materialId by rememberSaveable(projectId) { mutableStateOf<Long?>(null) }
    var quantity by rememberSaveable(projectId) { mutableStateOf("") }
    var date by rememberSaveable(projectId) { mutableStateOf(LocalDate.now().toString()) }
    var error by rememberSaveable(projectId) { mutableStateOf<String?>(null) }
    LaunchedEffect(autoSelectMaterialId, state.materials) {
        if (autoSelectMaterialId != null && state.materials.any { it.id == autoSelectMaterialId }) {
            materialId = autoSelectMaterialId
            adding = true
        }
    }
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("🧱 Materiales utilizados", style = MaterialTheme.typography.titleMedium)
            if (uses.isEmpty()) Text("No se han registrado materiales.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            uses.forEach { use ->
                val material = state.materials.firstOrNull { it.id == use.materialId }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(material?.nombreMaterial ?: "Material eliminado", style = MaterialTheme.typography.bodyLarge)
                        Text("${use.fecha} · ${use.cantidad} ${material?.unidadMedida.orEmpty()} × ${"%.2f".format(use.precioUnitarioAplicado)} € = ${"%.2f".format(use.cantidad * use.precioUnitarioAplicado)} €",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton(enabled = !saving, onClick = { workspace.save({ deleteMaterialUse(use.id) }) {} }) { Text("Quitar") }
                }
            }
            if (uses.isNotEmpty()) Text("Coste de materiales: ${"%.2f".format(uses.sumOf { it.cantidad * it.precioUnitarioAplicado })} €",
                style = MaterialTheme.typography.titleSmall)
            Button(enabled = !saving, onClick = {
                if (state.materials.isEmpty()) onRegisterMaterial(projectId) else adding = true
            }) { Text(if (state.materials.isEmpty()) "Registrar primer material" else "Registrar material usado") }
            if (state.materials.isEmpty()) Text("Todavía no tienes materiales registrados. Registra uno y volverás a este servicio para indicar la cantidad utilizada.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (adding) {
        val selected = state.materials.firstOrNull { it.id == materialId }
        AlertDialog(onDismissRequest = { if (!saving) { adding = false; onFlowFinished() } }, title = { Text("Material usado") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SelectionField("Material", materialId, state.materials.map { it.id to "${it.nombreMaterial} (${"%.2f".format(it.precioUnitario)} €/${it.unidadMedida})" }, !saving) { materialId = it }
                    OutlinedTextField(quantity, { quantity = it.filter { c -> c.isDigit() || c == ',' || c == '.' } },
                        label = { Text("Cantidad${selected?.let { " (${it.unidadMedida})" }.orEmpty()}") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    DateField("Fecha de uso", date, { date = it }, required = true, enabled = !saving, showErrors = error != null)
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                Button(enabled = !saving, onClick = {
                    val amount = quantity.replace(',', '.').toDoubleOrNull()
                    when {
                        selected == null -> error = "Elige un material."
                        amount == null || amount <= 0 || !amount.isFinite() -> error = "Indica una cantidad mayor que 0."
                        dateError(date, required = true) != null -> error = dateError(date, required = true)
                        else -> workspace.save({
                            addMaterialUse(ConsumoMaterialEntity(unidadTrabajoId = projectId, materialId = selected.id, cantidad = amount,
                                precioUnitarioAplicado = selected.precioUnitario, fecha = date))
                        }) { adding = false; onFlowFinished() }
                    }
                }) { Text("Guardar") }
            },
            dismissButton = { TextButton(enabled = !saving, onClick = { adding = false; onFlowFinished() }) { Text("Cancelar") } })
    }
}
