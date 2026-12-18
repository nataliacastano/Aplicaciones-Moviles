package com.example.gestorempresa.ui.advanced

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.input.KeyboardType
import com.example.gestorempresa.data.local.HomeAttachment
import com.example.gestorempresa.data.local.entities.ConsumoMaterialEntity
import com.example.gestorempresa.data.media.AttachmentStorage
import com.example.gestorempresa.ui.advanced.communication.ContactCard
import com.example.gestorempresa.ui.advanced.communication.ContactInfo
import com.example.gestorempresa.ui.advanced.communication.ProjectCommunication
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
                state.projects.firstOrNull { it.id == selection.id }?.let { project ->
                    val photos = state.attachments.filter { it.ownerKind == "PROYECTO" && it.ownerId == selection.id && it.type == "FOTO" }
                    val photo = photos.firstOrNull { it.category == "PORTADA" } ?: photos.firstOrNull()
                    ProjectCover(project.titulo, project.tipo, photo?.path, photo?.name)
                }
            }
            else -> Unit
        }
    }
}

@Composable
private fun ProjectCover(title: String, kind: String, photoPath: String?, photoName: String?) {
    if (photoPath != null) {
        LocalImage(photoPath, photoName ?: title,
            Modifier.fillMaxWidth().heightIn(max = 220.dp).clip(RoundedCornerShape(14.dp)),
            contentScale = ContentScale.Crop, maxSide = 1100,
            placeholder = { ProjectCoverPlaceholder(kind) })
    } else ProjectCoverPlaceholder(kind)
}

@Composable
private fun ProjectCoverPlaceholder(kind: String) {
    Surface(Modifier.fillMaxWidth().heightIn(min = 68.dp, max = 96.dp),
        shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Box(contentAlignment = Alignment.CenterStart) {
            Text(if (kind == "PROYECTO") "  🏗️  Proyecto" else "  🧰  Servicio",
                style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun ProjectPrimaryAccesses(projectId: Long, onWorkers: (Long) -> Unit, onExpenses: (Long) -> Unit,
    onMaterials: (Long) -> Unit, onDocuments: (Long) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Accesos principales", style = MaterialTheme.typography.titleSmall)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ProjectAccessTile("Trabajadores", Icons.Outlined.Groups, Modifier.weight(1f)) { onWorkers(projectId) }
            ProjectAccessTile("Resumen económico", Icons.Outlined.Payments, Modifier.weight(1f)) { onExpenses(projectId) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ProjectAccessTile("Materiales", Icons.Outlined.Inventory2, Modifier.weight(1f)) { onMaterials(projectId) }
            ProjectAccessTile("Documentos", Icons.Outlined.Description, Modifier.weight(1f)) { onDocuments(projectId) }
        }
    }
}

@Composable
private fun ProjectAccessTile(title: String, icon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier = Modifier, onClick: () -> Unit) {
    OutlinedCard(onClick = onClick, modifier = modifier.heightIn(min = 58.dp),
        shape = RoundedCornerShape(12.dp)) {
        Row(Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            Text(title, style = MaterialTheme.typography.labelLarge, maxLines = 2)
        }
    }
}

@Composable
fun ProjectMaterialsAccessContent(projectId: Long, state: HomeWorkspaceState, workspace: HomeWorkspaceViewModel,
    onRegisterMaterial: (Long) -> Unit, onBack: () -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = onBack) { Text("Volver al proyecto") }
        Text("Materiales del proyecto", style = MaterialTheme.typography.headlineSmall)
        MaterialUsageCard(projectId, state, workspace, onRegisterMaterial, autoSelectMaterialId = null, onFlowFinished = {})
    }
}

@Composable
fun ProjectWorkersAccessContent(projectId: Long, state: HomeWorkspaceState, onManage: (Long) -> Unit, onBack: () -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = onBack) { Text("Volver al proyecto") }
        ProjectWorkersCard(projectId, state, onManage)
    }
}

@Composable
fun ProjectDocumentsAccessContent(projectId: Long, state: HomeWorkspaceState, storage: AttachmentStorage,
    workspace: HomeWorkspaceViewModel, companyName: String, onOpenAttachment: (HomeAttachment) -> Unit, onBack: () -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = onBack) { Text("Volver al proyecto") }
        Text("Documentos del proyecto", style = MaterialTheme.typography.headlineSmall)
        DocumentsCard("PROYECTO", projectId, state, storage, workspace, onOpenAttachment, extraActions = {
            val saving by workspace.saving.collectAsState()
            OutlinedButton(enabled = !saving, onClick = {
                val snapshot = state
                workspace.save({
                    val path = storage.saveGenerated("informe_proyecto_$projectId", "pdf") { out ->
                        writeProjectReport(snapshot, projectId, companyName, out)
                    }
                    val title = snapshot.projects.firstOrNull { it.id == projectId }?.titulo ?: "Proyecto"
                    addAttachment(HomeAttachment(ownerKind = "PROYECTO", ownerId = projectId, type = "DOCUMENTO", category = "INFORME",
                        name = "Informe de costes · $title · ${LocalDate.now()}", path = path, mimeType = "application/pdf",
                        createdAt = LocalDate.now().toString()))
                }) {}
            }) { Text("Generar informe PDF") }
        })
    }
}

/** Parte inferior de la ficha: mapa, fotos, materiales usados y documentos (PDF). */
@Composable
fun AdvancedDetailFooter(selection: CatalogSelection, state: HomeWorkspaceState, workspace: HomeWorkspaceViewModel, storage: AttachmentStorage,
    companyName: String, templates: MessageTemplateStore, onOpenAttachment: (HomeAttachment) -> Unit, onOpenMap: () -> Unit, onPickLocation: (Long) -> Unit,
    onRegisterMaterial: (Long) -> Unit = {}, materialToStartUse: Long? = null, onMaterialUseFlowFinished: () -> Unit = {},
    onAddProjectMovement: (Long, Boolean) -> Unit = { _, _ -> }, onManageProjectWorkers: (Long) -> Unit = {}) {
    val owner = selection.kind.ownerKind()
    val saveError by workspace.saveError.collectAsState()
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        saveError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (selection.kind == CatalogKind.PROJECTS) {
            state.projects.firstOrNull { it.id == selection.id }?.let { project ->
                var expanded by rememberSaveable(project.id) { mutableStateOf(false) }
                LaunchedEffect(materialToStartUse) { if (materialToStartUse != null) expanded = true }
                Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        TextButton(onClick = { expanded = !expanded }, modifier = Modifier.fillMaxWidth()) {
                            Text(if (expanded) "Otras funciones · Ocultar" else "Otras funciones · Mapa, fotos y resumen económico")
                        }
                        ProjectCommunication(project.id, state, templates)
                        if (expanded) {
                            ProjectMapCard(project, onOpenMap) { onPickLocation(project.id) }
                            if (project.tipo != "PROYECTO" || materialToStartUse != null) {
                                MaterialUsageCard(project.id, state, workspace, onRegisterMaterial,
                                    materialToStartUse, onMaterialUseFlowFinished)
                            }
                            PhotosCard(owner, project.id, state.attachments, storage, workspace, onOpenAttachment,
                                "📷 Fotos del servicio y trabajos realizados")
                        }
                    }
                }
            }
        }
        if (selection.kind == CatalogKind.EMPLOYEES || selection.kind == CatalogKind.SUBCONTRACTORS)
            WorkZonesCard(owner, selection.id, state, workspace)
        if (selection.kind == CatalogKind.MATERIALS) PhotosCard(owner, selection.id, state.attachments, storage, workspace, onOpenAttachment)
        if (selection.kind != CatalogKind.PROJECTS ||
            state.projects.firstOrNull { it.id == selection.id }?.tipo != "PROYECTO")
            DocumentsCard(owner, selection.id, state, storage, workspace, onOpenAttachment, extraActions = {
                if (selection.kind == CatalogKind.PROJECTS) {
                    val saving by workspace.saving.collectAsState()
                    OutlinedButton(enabled = !saving, onClick = {
                        workspace.save({
                            val path = storage.saveGenerated("informe_proyecto_${selection.id}", "pdf") { out ->
                                writeProjectReport(state, selection.id, companyName, out)
                            }
                            val title = state.projects.firstOrNull { it.id == selection.id }?.titulo ?: "Servicio"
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
private fun ProjectWorkersCard(projectId: Long, state: HomeWorkspaceState, onManage: (Long) -> Unit) {
    val workers = state.assignments.filter { it.projectId == projectId }.distinctBy { it.workerKind to it.workerId }
        .map { state.workerName(it.workerKind, it.workerId) }.filter(String::isNotBlank)
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Trabajadores", style = MaterialTheme.typography.titleMedium)
            Text(workers.joinToString().ifBlank { "No hay trabajadores asignados." }, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedButton(onClick = { onManage(projectId) }, modifier = Modifier.fillMaxWidth()) { Text("Gestionar trabajadores") }
        }
    }
}

@Composable
fun ProjectFinanceCard(projectId: Long, state: HomeWorkspaceState, workspace: HomeWorkspaceViewModel,
    onAddMovement: (Long, Boolean) -> Unit) {
    val project = state.projects.firstOrNull { it.id == projectId } ?: return
    val costs = state.projectCosts(projectId)
    val budget = state.projectBudgets.firstOrNull { it.projectId == projectId }
    val saving by workspace.saving.collectAsState()
    var editing by rememberSaveable(projectId) { mutableStateOf(false) }
    var removing by rememberSaveable(projectId) { mutableStateOf(false) }
    var amount by rememberSaveable(projectId, budget?.amountCents) { mutableStateOf(budget?.amountCents?.let { "%.2f".format(it / 100.0) }.orEmpty()) }
    var notes by rememberSaveable(projectId, budget?.notes) { mutableStateOf(budget?.notes.orEmpty()) }
    var error by rememberSaveable(projectId) { mutableStateOf<String?>(null) }
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Resumen económico", style = MaterialTheme.typography.titleMedium)
            FinanceLine("Presupuesto acordado", budget?.let { "${"%.2f".format(it.amountCents / 100.0)} €" } ?: "Sin presupuesto")
            FinanceLine("Cobrado", "${"%.2f".format(costs.income)} €")
            costs.pendingIncome?.let { FinanceLine("Pendiente de cobro", "${"%.2f".format(it)} €") }
            costs.collectionPercent?.let { percent ->
                FinanceLine("Progreso de cobro", "${"%.1f".format(percent)} %")
                LinearProgressIndicator(progress = { (percent / 100).coerceIn(0.0, 1.0).toFloat() }, modifier = Modifier.fillMaxWidth())
            }
            costs.excessIncome?.takeIf { it > 0 }?.let { FinanceLine("Exceso cobrado", "${"%.2f".format(it)} €") }
            HorizontalDivider()
            FinanceLine("Personal (partes registrados)", if (state.hours.none { it.unidadTrabajoId == projectId }) "Sin partes" else "${"%.2f".format(costs.personnel)} €")
            FinanceLine("Materiales utilizados", if (state.materialUses.none { it.unidadTrabajoId == projectId }) "Sin consumos" else "${"%.2f".format(costs.materials)} €")
            val expenses = state.movements.filter { it.projectId == projectId && !it.income }
            val possible = com.example.gestorempresa.ui.advanced.stats.possibleCostMatches(state).count { it.projectId == projectId }
            if (possible > 0) Text("$possible posible(s) coincidencia(s) sin vincular. Los importes se incluyen hasta que los revises.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            val independent = com.example.gestorempresa.ui.advanced.stats.unmatchedExpenses(state, expenses)
            val supplierCosts = independent.filter { it.supplierId != null }.sumOf { it.amountCents }
            val subcontractCosts = independent.filter { it.supplierId == null && (it.subcontractorId != null || it.category == "SUBCONTRATACIONES") }.sumOf { it.amountCents }
            if (supplierCosts > 0) FinanceLine("Proveedores", "${"%.2f".format(supplierCosts / 100.0)} €")
            if (subcontractCosts > 0) FinanceLine("Subcontrataciones", "${"%.2f".format(subcontractCosts / 100.0)} €")
            FinanceLine("Otros gastos", "${"%.2f".format(costs.otherExpenses - (supplierCosts + subcontractCosts) / 100.0)} €")
            listOf("PAGADO" to "Gastos pagados", "PENDIENTE" to "Gastos pendientes", "SIN_INDICAR" to "Gastos sin estado").forEach { (status, label) ->
                val matches = expenses.filter { it.paymentStatus == status }
                if (matches.isNotEmpty()) FinanceLine(label, "${"%.2f".format(matches.sumOf { it.amountCents } / 100.0)} €")
            }
            FinanceLine("Costes registrados", "${"%.2f".format(costs.registeredExpenses)} €")
            FinanceLine("Resultado de gestión", "${"%+.2f".format(costs.result)} €", emphasized = true)
            var breakdown by rememberSaveable(projectId) { mutableStateOf<String?>(null) }
            listOf("Ingresos", "Personal", "Materiales", "Proveedores", "Subcontrataciones", "Otros gastos").forEach { category ->
                TextButton(onClick = { breakdown = if (breakdown == category) null else category }) { Text("Ver $category") }
                if (breakdown == category) {
                    val lines = when (category) {
                        "Personal" -> state.hours.filter { it.unidadTrabajoId == projectId }.map {
                            "${it.fecha} · ${state.workerName(if (it.empleadoId != null) "EMPLEADO" else "SUBCONTRATADO", it.empleadoId ?: it.subcontratadoId ?: 0)} · ${it.horasTrabajadas} h · ${"%.2f".format(it.horasTrabajadas * it.costeHoraAplicado)} €"
                        }
                        "Materiales" -> state.materialUses.filter { it.unidadTrabajoId == projectId }.map { use ->
                            val name = state.materials.firstOrNull { it.id == use.materialId }?.nombreMaterial ?: "Material"
                            "${use.fecha} · $name · ${"%.2f".format(use.cantidad * use.precioUnitarioAplicado)} €"
                        }
                        else -> (if (category == "Ingresos") state.movements.filter { it.projectId == projectId && it.income }
                            else com.example.gestorempresa.ui.advanced.stats.unmatchedExpenses(state,
                                state.movements.filter { it.projectId == projectId && !it.income }).filter {
                                when (category) {
                                    "Proveedores" -> it.supplierId != null
                                    "Subcontrataciones" -> it.subcontractorId != null || (it.supplierId == null && it.category == "SUBCONTRATACIONES")
                                    else -> it.supplierId == null && it.subcontractorId == null && it.category != "SUBCONTRATACIONES"
                                }
                            }).map {
                            val partner = it.supplierId?.let { id -> state.suppliers.firstOrNull { s -> s.id == id }?.nombreEmpresa }
                                ?: it.subcontractorId?.let { id -> state.subcontractors.firstOrNull { s -> s.id == id }?.nombreComercial }
                            "${it.date} · ${it.concept}${partner?.let { name -> " · $name" }.orEmpty()} · ${"%.2f".format(it.amountCents / 100.0)} €"
                        }
                    }
                    lines.ifEmpty { listOf("Sin registros") }.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                }
            }
            Text("El presupuesto acordado es la referencia de cobro. El pendiente resta los cobros; los costes se calculan por separado.",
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
            if (budget != null) TextButton(enabled = !saving, onClick = { removing = true }) { Text("Quitar") }
            TextButton(enabled = !saving, onClick = { editing = false }) { Text("Cancelar") }
        }
    })
    if (removing) AlertDialog(onDismissRequest = { removing = false }, title = { Text("¿Quitar presupuesto?") },
        text = { Text("Los ingresos y gastos asociados se conservarán.") },
        confirmButton = { TextButton(enabled = !saving, onClick = {
            workspace.save({ deleteProjectBudget(projectId) }) { removing = false; editing = false }
        }) { Text("Quitar presupuesto") } },
        dismissButton = { TextButton(onClick = { removing = false }) { Text("Cancelar") } })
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
