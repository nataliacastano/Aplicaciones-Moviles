package com.example.gestorempresa.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.gestorempresa.data.local.entities.MaterialEntity
import com.example.gestorempresa.data.local.entities.ProveedorEntity
import com.example.gestorempresa.data.local.entities.SubcontratadoEntity
import com.example.gestorempresa.data.local.entities.UnidadTrabajoEntity
import com.example.gestorempresa.domain.phone.InternationalPhones
import com.example.gestorempresa.domain.employee.EmployeeOptionalFields
import com.example.gestorempresa.ui.advanced.map.AddressAutocompleteField
import kotlinx.coroutines.launch

@Composable
fun EditCatalogItemScreen(selection: CatalogSelection, state: HomeWorkspaceState, vm: HomeWorkspaceViewModel, onBack: () -> Unit) {
    val project = state.projects.firstOrNull { selection.kind == CatalogKind.PROJECTS && it.id == selection.id }
    val subcontractor = state.subcontractors.firstOrNull { selection.kind == CatalogKind.SUBCONTRACTORS && it.id == selection.id }
    val supplier = state.suppliers.firstOrNull { selection.kind == CatalogKind.SUPPLIERS && it.id == selection.id }
    val material = state.materials.firstOrNull { selection.kind == CatalogKind.MATERIALS && it.id == selection.id }
    val projectEditBase = remember(selection) { project }
    val budgetBase = remember(selection) { state.projectBudgets.firstOrNull { it.projectId == selection.id && selection.kind == CatalogKind.PROJECTS } }
    var budgetAmount by rememberSaveable(selection.kind, selection.id) { mutableStateOf(budgetBase?.amountCents?.let { java.math.BigDecimal.valueOf(it, 2).toPlainString() }.orEmpty()) }
    var confirmBudgetRemoval by rememberSaveable(selection.kind, selection.id) { mutableStateOf(false) }
    val subcontractorEditBase = remember(selection) { subcontractor }
    val supplierEditBase = remember(selection) { supplier }
    val materialEditBase = remember(selection) { material }
    var pendingConflictRetry by remember(selection) { mutableStateOf<(() -> Unit)?>(null) }
    var title by rememberSaveable(selection.kind, selection.id) { mutableStateOf(project?.titulo ?: subcontractor?.nombreComercial ?: supplier?.nombreEmpresa ?: material?.nombreMaterial.orEmpty()) }
    var client by rememberSaveable(selection.kind, selection.id) { mutableStateOf(project?.clienteNombre.orEmpty()) }
    var location by rememberSaveable(selection.kind, selection.id) { mutableStateOf(project?.direccionUbicacion.orEmpty()) }
    var locationLatitude by rememberSaveable(selection.kind, selection.id) { mutableStateOf(project?.latitud) }
    var locationLongitude by rememberSaveable(selection.kind, selection.id) { mutableStateOf(project?.longitud) }
    var startDate by rememberSaveable(selection.kind, selection.id) { mutableStateOf(project?.fechaInicio.orEmpty()) }
    var endDate by rememberSaveable(selection.kind, selection.id) { mutableStateOf(project?.fechaFin.orEmpty()) }
    var type by rememberSaveable(selection.kind, selection.id) { mutableStateOf(project?.tipo ?: "SERVICIO") }
    var contact by rememberSaveable(selection.kind, selection.id) { mutableStateOf(subcontractor?.personaContacto ?: supplier?.personaContacto.orEmpty()) }
    var tax by rememberSaveable(selection.kind, selection.id) { mutableStateOf(subcontractor?.cifDni ?: supplier?.cif.orEmpty()) }
    val initialPhone = remember(selection) { InternationalPhones.restore(subcontractor?.telefono ?: supplier?.telefono.orEmpty()) }
    var phone by rememberSaveable(selection.kind, selection.id) { mutableStateOf(initialPhone.number) }
    var phoneRegion by rememberSaveable(selection.kind, selection.id) { mutableStateOf(initialPhone.region) }
    var attemptedPhoneSave by rememberSaveable(selection.kind, selection.id) { mutableStateOf(false) }
    val phoneFocus = remember { FocusRequester() }
    val phoneBring = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()
    var email by rememberSaveable(selection.kind, selection.id) { mutableStateOf(subcontractor?.email ?: supplier?.email.orEmpty()) }
    var trade by rememberSaveable(selection.kind, selection.id) { mutableStateOf(subcontractor?.oficio.orEmpty()) }
    var amount by rememberSaveable(selection.kind, selection.id) { mutableStateOf((subcontractor?.tarifaHoraPorDefecto ?: material?.precioUnitario)?.toString().orEmpty()) }
    var unit by rememberSaveable(selection.kind, selection.id) { mutableStateOf(material?.unidadMedida.orEmpty()) }
    var supplierId by rememberSaveable(selection.kind, selection.id) { mutableStateOf<Long?>(material?.proveedorId) }
    var error by rememberSaveable(selection.kind, selection.id) { mutableStateOf<String?>(null) }
    val saving by vm.saving.collectAsStateWithLifecycle()
    val saveError by vm.saveError.collectAsStateWithLifecycle()
    val saveConflict by vm.saveConflict.collectAsStateWithLifecycle()
    androidx.compose.runtime.LaunchedEffect(selection) { vm.saveError.value = null; vm.clearSaveConflict() }
    val kind = selection.kind
    val recordExists = when (kind) {
        CatalogKind.PROJECTS -> project != null
        CatalogKind.SUBCONTRACTORS -> subcontractor != null
        CatalogKind.SUPPLIERS -> supplier != null
        CatalogKind.MATERIALS -> material != null
        CatalogKind.EMPLOYEES -> false
    }
    val screenTitle = when (kind) {
        CatalogKind.PROJECTS -> "Editar servicio o proyecto"
        CatalogKind.SUBCONTRACTORS -> "Editar subcontratado"
        CatalogKind.SUPPLIERS -> "Editar proveedor"
        CatalogKind.MATERIALS -> "Editar material"
        CatalogKind.EMPLOYEES -> "Editar registro"
    }
    fun saveProjectEdit(updated: UnidadTrabajoEntity) {
        val base = projectEditBase ?: return
        val newBudget = if (budgetBase != null && budgetAmount == java.math.BigDecimal.valueOf(budgetBase.amountCents, 2).toPlainString()) budgetBase
            else moneyCents(budgetAmount)?.let { com.example.gestorempresa.data.local.HomeProjectBudget(base.id, it, budgetBase?.notes.orEmpty()) }
        pendingConflictRetry = { vm.save({ updateProjectWithBudget(base, updated, budgetBase, newBudget, overwrite = true) }, onBack) }
        vm.save({ updateProjectWithBudget(base, updated, budgetBase, newBudget) }, onBack)
    }
    fun saveSubcontractorEdit(updated: SubcontratadoEntity) {
        val base = subcontractorEditBase ?: return
        pendingConflictRetry = { vm.save({ updateSubcontractorFromEdit(base, updated, overwrite = true) }, onBack) }
        vm.save({ updateSubcontractorFromEdit(base, updated) }, onBack)
    }
    fun saveSupplierEdit(updated: ProveedorEntity) {
        val base = supplierEditBase ?: return
        pendingConflictRetry = { vm.save({ updateSupplierFromEdit(base, updated, overwrite = true) }, onBack) }
        vm.save({ updateSupplierFromEdit(base, updated) }, onBack)
    }
    fun saveMaterialEdit(updated: MaterialEntity) {
        val base = materialEditBase ?: return
        pendingConflictRetry = { vm.save({ updateMaterialFromEdit(base, updated, overwrite = true) }, onBack) }
        vm.save({ updateMaterialFromEdit(base, updated) }, onBack)
    }
    Box(Modifier.fillMaxSize(), contentAlignment = androidx.compose.ui.Alignment.TopCenter) {
    Column(Modifier.widthIn(max = 760.dp).fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TextButton(onClick = onBack, enabled = !saving) { Text("Volver sin guardar") }
        Text(screenTitle, style = MaterialTheme.typography.headlineMedium)
        if (!recordExists) Text("No se encuentra este registro.", color = MaterialTheme.colorScheme.error)
        when (kind) {
            CatalogKind.PROJECTS -> {
                ClassificationSurface("Clasificación · tipo") {
                    ChoiceField("Tipo", type, listOf("SERVICIO", "PROYECTO"), !saving) { type = it }
                }
                EntryField(if (type == "SERVICIO") "Nombre del servicio o local *" else "Nombre del proyecto *", title, { title = it }, !saving)
                WorkClientField(client, { client = it }, !saving, state.projects.map { it.clienteNombre })
                BudgetEntryField(budgetAmount, { budgetAmount = it }, !saving, true)
                AddressAutocompleteField(location, { typed ->
                    location = typed
                    locationLatitude = null
                    locationLongitude = null
                }, { suggestion ->
                    location = suggestion.fullAddress
                    locationLatitude = suggestion.latitude
                    locationLongitude = suggestion.longitude
                }, label = "Ubicación o dirección *", enabled = !saving,
                    verified = locationLatitude != null && locationLongitude != null, enableMapSelection = true,
                    selectedPoint = if (locationLatitude != null && locationLongitude != null) locationLatitude!! to locationLongitude!! else null,
                    onLocationConfirmed = { chosen ->
                        location = chosen.address
                        locationLatitude = chosen.latitude
                        locationLongitude = chosen.longitude
                    })
                DateEntryField(if (type == "SERVICIO") "Fecha de apertura (AAAA-MM-DD) *" else "Fecha de inicio (AAAA-MM-DD) *", startDate, { startDate = it }, !saving, true)
                if (type == "PROYECTO" || endDate.isNotBlank()) DateEntryField("Fecha de fin prevista (opcional)", endDate, { endDate = it }, !saving, endDate.isNotBlank())
            }
            CatalogKind.SUBCONTRACTORS -> {
                EntryField("Nombre comercial *", title, { title = it }, !saving)
                EntryField("Persona de contacto", contact, { contact = it }, !saving)
                EntryField("CIF / DNI", tax, { tax = it }, !saving)
                InternationalPhoneField(phoneRegion, phone, {
                    phoneRegion = it.region; phone = it.number
                    if (error == "Revisa el teléfono y el prefijo internacional seleccionado.") error = null
                },
                    !saving, attemptedPhoneSave, Modifier.focusRequester(phoneFocus).bringIntoViewRequester(phoneBring),
                    required = false, tagPrefix = "subcontractor-phone")
                EntryField("Correo electrónico (opcional)", email, { email = it }, !saving)
                SavedCatalogTextField(
                    label = "Oficio *", value = trade, onChange = { trade = it }, enabled = !saving,
                    classification = "Clasificación · oficio",
                    options = state.employees.map { it.oficio } + state.subcontractors.map { it.oficio }
                )
                EntryField("Tarifa por hora (€)", amount, { amount = it }, !saving)
            }
            CatalogKind.SUPPLIERS -> {
                EntryField("Nombre de empresa *", title, { title = it }, !saving)
                EntryField("Persona de contacto", contact, { contact = it }, !saving)
                EntryField("CIF", tax, { tax = it }, !saving)
                InternationalPhoneField(phoneRegion, phone, {
                    phoneRegion = it.region; phone = it.number
                    if (error == "Revisa el teléfono y el prefijo internacional seleccionado.") error = null
                },
                    !saving, attemptedPhoneSave, Modifier.focusRequester(phoneFocus).bringIntoViewRequester(phoneBring),
                    required = false, tagPrefix = "supplier-phone")
                EntryField("Correo electrónico (opcional)", email, { email = it }, !saving)
            }
            CatalogKind.MATERIALS -> {
                EntryField("Nombre del material *", title, { title = it }, !saving)
                SelectionField("Proveedor *", supplierId, state.suppliers.map { it.id to it.nombreEmpresa }, !saving) { supplierId = it }
                SavedCatalogTextField(
                    label = "Unidad de medida *", value = unit, onChange = { unit = it }, enabled = !saving,
                    classification = "Clasificación · unidad de medida",
                    options = state.materials.map { it.unidadMedida }
                )
                EntryField("Precio unitario (€) *", amount, { amount = it }, !saving)
            }
            CatalogKind.EMPLOYEES -> Unit
        }
        if (saveConflict != null) {
            Text("Hay cambios simultáneos en: ${saveConflict!!.joinToString()}. Si eliges sobrescribir, se guardarán los demás cambios remotos y solo se reemplazarán estos campos.",
                color = MaterialTheme.colorScheme.error)
            TextButton(enabled = !saving && pendingConflictRetry != null, onClick = { pendingConflictRetry?.invoke() }) {
                Text("Sobrescribir esos campos")
            }
            TextButton(enabled = !saving, onClick = { vm.clearSaveConflict(); onBack() }) { Text("Cancelar y volver") }
        } else (error ?: saveError)?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Button(enabled = recordExists && !saving, modifier = Modifier.fillMaxWidth(), onClick = {
            error = null
            val number = amount.replace(',', '.').toDoubleOrNull()
            val subcontractorRate = if (amount.isBlank()) 0.0 else number
            val savedPhone = if (phone.isBlank()) "" else InternationalPhones.toE164(phone, phoneRegion)
            when (kind) {
                CatalogKind.PROJECTS -> {
                    if (budgetAmount.isNotBlank() && moneyCents(budgetAmount) == null &&
                        !(budgetBase?.amountCents == 0L && budgetAmount == "0.00")) error = "Revisa el presupuesto acordado."
                    else if (title.isBlank() || location.isBlank() || !validDate(startDate) || (endDate.isNotBlank() && (!validDate(endDate) || endDate < startDate))) error = "Revisa el nombre, la ubicación y las fechas."
                    else if (budgetBase != null && budgetAmount.isBlank() && !confirmBudgetRemoval) confirmBudgetRemoval = true
                    else {
                        val updated = project!!.copy(titulo = title.trim(), tipo = type, clienteNombre = client.trim(),
                            direccionUbicacion = location.trim(), fechaInicio = startDate, fechaFin = endDate.ifBlank { null },
                            latitud = locationLatitude, longitud = locationLongitude)
                        if (updated == project && moneyCents(budgetAmount) == budgetBase?.amountCents) onBack() else saveProjectEdit(updated)
                    }
                }
                CatalogKind.SUBCONTRACTORS -> {
                    attemptedPhoneSave = true
                    if (title.isBlank() || trade.isBlank() || subcontractorRate == null || !subcontractorRate.isFinite() || subcontractorRate < 0) error = "Revisa el nombre, el oficio y la tarifa."
                    else if (EmployeeOptionalFields.emailError(email) != null) error = EmployeeOptionalFields.emailError(email)
                    else if (savedPhone == null) {
                        error = "Revisa el teléfono y el prefijo internacional seleccionado."
                        scope.launch { phoneFocus.requestFocus(); phoneBring.bringIntoView() }
                    }
                    else {
                        val updated = subcontractor!!.copy(nombreComercial = title.trim(), personaContacto = contact.trim(), cifDni = tax.trim(),
                            telefono = savedPhone, email = email.trim(), oficio = trade.trim(), tarifaHoraPorDefecto = subcontractorRate)
                        if (updated == subcontractor) onBack() else saveSubcontractorEdit(updated)
                    }
                }
                CatalogKind.SUPPLIERS -> {
                    attemptedPhoneSave = true
                    if (title.isBlank()) error = "Indica el nombre de la empresa."
                    else if (EmployeeOptionalFields.emailError(email) != null) error = EmployeeOptionalFields.emailError(email)
                    else if (savedPhone == null) {
                        error = "Revisa el teléfono y el prefijo internacional seleccionado."
                        scope.launch { phoneFocus.requestFocus(); phoneBring.bringIntoView() }
                    }
                    else {
                        val updated = supplier!!.copy(nombreEmpresa = title.trim(), personaContacto = contact.trim(), cif = tax.trim(), telefono = savedPhone, email = email.trim())
                        if (updated == supplier) onBack() else saveSupplierEdit(updated)
                    }
                }
                CatalogKind.MATERIALS -> {
                    if (title.isBlank() || unit.isBlank() || supplierId == null || number == null || !number.isFinite() || number < 0) error = "Completa nombre, proveedor, unidad y precio válido."
                    else {
                        val updated = material!!.copy(nombreMaterial = title.trim(), proveedorId = supplierId!!, unidadMedida = unit.trim(), precioUnitario = number)
                        if (updated == material) onBack() else saveMaterialEdit(updated)
                    }
                }
                CatalogKind.EMPLOYEES -> Unit
            }
        }) { Text(if (saving) "Guardando…" else "Guardar cambios") }
    }
    }
    if (confirmBudgetRemoval) AlertDialog(onDismissRequest = { confirmBudgetRemoval = false },
        title = { Text("¿Quitar el presupuesto?") },
        text = { Text("Se conservarán todos los ingresos y gastos asociados.") },
        confirmButton = { TextButton(onClick = { confirmBudgetRemoval = false; project?.let { saveProjectEdit(it.copy(
            titulo = title.trim(), tipo = type, clienteNombre = client.trim(), direccionUbicacion = location.trim(),
            fechaInicio = startDate, fechaFin = endDate.ifBlank { null }, latitud = locationLatitude, longitud = locationLongitude)) } }) { Text("Quitar presupuesto y guardar") } },
        dismissButton = { TextButton(onClick = { confirmBudgetRemoval = false }) { Text("Cancelar") } })
}
