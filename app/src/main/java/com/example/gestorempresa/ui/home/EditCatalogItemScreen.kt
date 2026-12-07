package com.example.gestorempresa.ui.home

import androidx.compose.foundation.layout.Arrangement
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
import com.example.gestorempresa.ui.advanced.map.AddressAutocompleteField
import kotlinx.coroutines.launch

@Composable
fun EditCatalogItemScreen(selection: CatalogSelection, state: HomeWorkspaceState, vm: HomeWorkspaceViewModel, onBack: () -> Unit) {
    val project = state.projects.firstOrNull { selection.kind == CatalogKind.PROJECTS && it.id == selection.id }
    val subcontractor = state.subcontractors.firstOrNull { selection.kind == CatalogKind.SUBCONTRACTORS && it.id == selection.id }
    val supplier = state.suppliers.firstOrNull { selection.kind == CatalogKind.SUPPLIERS && it.id == selection.id }
    val material = state.materials.firstOrNull { selection.kind == CatalogKind.MATERIALS && it.id == selection.id }
    var title by remember(selection) { mutableStateOf(project?.titulo ?: subcontractor?.nombreComercial ?: supplier?.nombreEmpresa ?: material?.nombreMaterial.orEmpty()) }
    var client by remember(selection) { mutableStateOf(project?.clienteNombre.orEmpty()) }
    var location by remember(selection) { mutableStateOf(project?.direccionUbicacion.orEmpty()) }
    var locationLatitude by remember(selection) { mutableStateOf(project?.latitud) }
    var locationLongitude by remember(selection) { mutableStateOf(project?.longitud) }
    var startDate by remember(selection) { mutableStateOf(project?.fechaInicio.orEmpty()) }
    var endDate by remember(selection) { mutableStateOf(project?.fechaFin.orEmpty()) }
    var type by remember(selection) { mutableStateOf(project?.tipo ?: "SERVICIO") }
    var contact by remember(selection) { mutableStateOf(subcontractor?.personaContacto ?: supplier?.personaContacto.orEmpty()) }
    var tax by remember(selection) { mutableStateOf(subcontractor?.cifDni ?: supplier?.cif.orEmpty()) }
    val initialPhone = remember(selection) { InternationalPhones.restore(subcontractor?.telefono ?: supplier?.telefono.orEmpty()) }
    var phone by rememberSaveable(selection.kind, selection.id) { mutableStateOf(initialPhone.number) }
    var phoneRegion by rememberSaveable(selection.kind, selection.id) { mutableStateOf(initialPhone.region) }
    var attemptedPhoneSave by rememberSaveable(selection.kind, selection.id) { mutableStateOf(false) }
    val phoneFocus = remember { FocusRequester() }
    val phoneBring = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()
    var email by remember(selection) { mutableStateOf(subcontractor?.email ?: supplier?.email.orEmpty()) }
    var trade by remember(selection) { mutableStateOf(subcontractor?.oficio.orEmpty()) }
    var amount by remember(selection) { mutableStateOf((subcontractor?.tarifaHoraPorDefecto ?: material?.precioUnitario)?.toString().orEmpty()) }
    var unit by remember(selection) { mutableStateOf(material?.unidadMedida.orEmpty()) }
    var supplierId by remember(selection) { mutableStateOf<Long?>(material?.proveedorId) }
    var error by remember(selection) { mutableStateOf<String?>(null) }
    val saving by vm.saving.collectAsStateWithLifecycle()
    val saveError by vm.saveError.collectAsStateWithLifecycle()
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
    Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TextButton(onClick = onBack, enabled = !saving) { Text("Volver sin guardar") }
        Text(screenTitle, style = MaterialTheme.typography.headlineMedium)
        if (!recordExists) Text("No se encuentra este registro.", color = MaterialTheme.colorScheme.error)
        when (kind) {
            CatalogKind.PROJECTS -> {
                ChoiceField("Tipo", type, listOf("SERVICIO", "PROYECTO"), !saving) { type = it }
                EntryField(if (type == "SERVICIO") "Nombre del servicio o local *" else "Nombre del proyecto *", title, { title = it }, !saving)
                if (type == "PROYECTO") EntryField("Cliente (opcional)", client, { client = it }, !saving)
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
                if (type == "PROYECTO") DateEntryField("Fecha de fin prevista (opcional)", endDate, { endDate = it }, !saving, endDate.isNotBlank())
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
                EntryField("Correo electrónico", email, { email = it }, !saving)
                EntryField("Oficio *", trade, { trade = it }, !saving)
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
                EntryField("Correo electrónico", email, { email = it }, !saving)
            }
            CatalogKind.MATERIALS -> {
                EntryField("Nombre del material *", title, { title = it }, !saving)
                SelectionField("Proveedor *", supplierId, state.suppliers.map { it.id to it.nombreEmpresa }, !saving) { supplierId = it }
                EntryField("Unidad de medida *", unit, { unit = it }, !saving)
                val previousUnits = state.materials.map { it.unidadMedida.trim() }.filter(String::isNotBlank).distinctBy { it.normalizedSearch() }
                if (previousUnits.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    previousUnits.take(8).forEach { option -> AssistChip(onClick = { unit = option }, label = { Text(option) }, enabled = !saving) }
                }
                EntryField("Precio unitario (€) *", amount, { amount = it }, !saving)
            }
            CatalogKind.EMPLOYEES -> Unit
        }
        (error ?: saveError)?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Button(enabled = recordExists && !saving, modifier = Modifier.fillMaxWidth(), onClick = {
            error = null
            val number = amount.replace(',', '.').toDoubleOrNull()
            val savedPhone = if (phone.isBlank()) "" else InternationalPhones.toE164(phone, phoneRegion)
            when (kind) {
                CatalogKind.PROJECTS -> {
                    if (title.isBlank() || location.isBlank() || !validDate(startDate) || (type == "PROYECTO" && endDate.isNotBlank() && (!validDate(endDate) || endDate < startDate))) error = "Revisa el nombre, la ubicación y las fechas."
                    else vm.save({ updateProject(project!!.copy(titulo = title.trim(), tipo = type, clienteNombre = if (type == "PROYECTO") client.trim() else "",
                        direccionUbicacion = location.trim(), fechaInicio = startDate, fechaFin = if (type == "PROYECTO") endDate.ifBlank { null } else null,
                        latitud = locationLatitude, longitud = locationLongitude)) }, onBack)
                }
                CatalogKind.SUBCONTRACTORS -> {
                    attemptedPhoneSave = true
                    if (title.isBlank() || trade.isBlank() || number == null || !number.isFinite() || number < 0) error = "Revisa el nombre, el oficio y la tarifa."
                    else if (savedPhone == null) {
                        error = "Revisa el teléfono y el prefijo internacional seleccionado."
                        scope.launch { phoneFocus.requestFocus(); phoneBring.bringIntoView() }
                    }
                    else vm.save({ updateSubcontractor(subcontractor!!.copy(nombreComercial = title.trim(), personaContacto = contact.trim(), cifDni = tax.trim(),
                        telefono = savedPhone, email = email.trim(), oficio = trade.trim(), tarifaHoraPorDefecto = number)) }, onBack)
                }
                CatalogKind.SUPPLIERS -> {
                    attemptedPhoneSave = true
                    if (title.isBlank()) error = "Indica el nombre de la empresa."
                    else if (savedPhone == null) {
                        error = "Revisa el teléfono y el prefijo internacional seleccionado."
                        scope.launch { phoneFocus.requestFocus(); phoneBring.bringIntoView() }
                    }
                    else vm.save({ updateSupplier(supplier!!.copy(nombreEmpresa = title.trim(), personaContacto = contact.trim(), cif = tax.trim(), telefono = savedPhone, email = email.trim())) }, onBack)
                }
                CatalogKind.MATERIALS -> {
                    if (title.isBlank() || unit.isBlank() || supplierId == null || number == null || !number.isFinite() || number <= 0) error = "Completa nombre, proveedor, unidad y precio válido."
                    else vm.save({ updateMaterial(material!!.copy(nombreMaterial = title.trim(), proveedorId = supplierId!!, unidadMedida = unit.trim(), precioUnitario = number)) }, onBack)
                }
                CatalogKind.EMPLOYEES -> Unit
            }
        }) { Text(if (saving) "Guardando…" else "Guardar cambios") }
    }
}
