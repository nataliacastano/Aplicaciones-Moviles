package com.example.gestorempresa.ui.home

import com.example.gestorempresa.BuildConfig
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.*
import com.example.gestorempresa.ui.quickregistration.ComputerOutlineIcon
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.gestorempresa.data.local.*
import com.example.gestorempresa.data.local.entities.*
import com.example.gestorempresa.domain.phone.InternationalPhones
import com.example.gestorempresa.domain.employee.EmployeeOptionalFields
import java.time.LocalDate
import kotlinx.coroutines.launch

@Composable fun ModuleRecordForm(route: String, state: HomeWorkspaceState, vm: HomeWorkspaceViewModel, initialSupplierId: Long? = null,
    onQuickRegistration: () -> Unit = {},
    onRegisterSupplier: () -> Unit = {}, onRegisterWorker: (String) -> Unit = {},
    onSupplierCreated: ((Long) -> Unit)? = null, onMaterialCreated: ((Long) -> Unit)? = null, onBack: () -> Unit) {
    key(route) {
        var title by rememberSaveable { mutableStateOf("") }
        var contact by rememberSaveable { mutableStateOf("") }
        var phone by rememberSaveable { mutableStateOf("") }
        var phoneRegion by rememberSaveable { mutableStateOf("ES") }
        var attemptedPhoneSave by rememberSaveable { mutableStateOf(false) }
        val phoneFocus = remember { FocusRequester() }
        val phoneBring = remember { BringIntoViewRequester() }
        val scope = rememberCoroutineScope()
        var email by rememberSaveable { mutableStateOf("") }
        var tax by rememberSaveable { mutableStateOf("") }
        var trade by rememberSaveable { mutableStateOf("") }
        var amount by rememberSaveable { mutableStateOf("0") }
        var unit by rememberSaveable { mutableStateOf("unidad") }
        var zone by rememberSaveable { mutableStateOf("") }
        var workerKind by rememberSaveable { mutableStateOf("EMPLEADO") }
        var recordKind by rememberSaveable { mutableStateOf("MEDICO") }
        var workerId by rememberSaveable { mutableStateOf<Long?>(null) }
        var selectedWorkerIds by rememberSaveable { mutableStateOf(emptySet<Long>()) }
        var workerSearch by rememberSaveable { mutableStateOf("") }
        var projectId by rememberSaveable { mutableStateOf<Long?>(null) }
        var supplierId by rememberSaveable { mutableStateOf(initialSupplierId) }
        LaunchedEffect(route, initialSupplierId) {
            if (route == "material-new" && initialSupplierId != null) supplierId = initialSupplierId
        }
        var date by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
        var error by rememberSaveable { mutableStateOf<String?>(null) }
        val saving by vm.saving.collectAsStateWithLifecycle()
        val saveError by vm.saveError.collectAsStateWithLifecycle()
        fun clearNewRecordDraft() {
            title = ""; contact = ""; phone = ""; phoneRegion = "ES"; attemptedPhoneSave = false
            email = ""; tax = ""; trade = ""; amount = "0"; unit = "unidad"; zone = ""
            workerKind = "EMPLEADO"; recordKind = "MEDICO"; workerId = null; selectedWorkerIds = emptySet()
            workerSearch = ""; projectId = null; supplierId = initialSupplierId
            date = LocalDate.now().toString(); error = null; vm.saveError.value = null
        }
        fun finishNewRecord() {
            clearNewRecordDraft()
            onBack()
        }
        val workers = if (workerKind == "EMPLEADO") state.employees.filter { it.activo }.map { it.id to "${it.nombre} ${it.apellidos}" }
            else state.subcontractors.filter { it.activo }.map { it.id to it.nombreComercial }
        val titles = mapOf("subcontractor-new" to "Alta de subcontratado", "supplier-new" to "Nuevo proveedor", "material-new" to "Nuevo material",
            "assignment" to "Asignar una zona laboral", "obligation-new" to "Registrar aviso o vencimiento", "task-new" to "Nueva tarea")
        Box(Modifier.fillMaxSize(), contentAlignment = androidx.compose.ui.Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 760.dp).fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                TextButton(onClick = ::finishNewRecord, enabled = !saving) { Text("Volver") }
                if (BuildConfig.DEBUG || BuildConfig.QUICK_REGISTRATION_ENABLED) IconButton(onClick = onQuickRegistration, enabled = !saving) {
                    ComputerOutlineIcon(tint = MaterialTheme.colorScheme.onSurface, description = "Registro rápido desde ordenador")
                }
            }
            Text(titles[route].orEmpty(), style = MaterialTheme.typography.headlineMedium)
            if (state.loading) CircularProgressIndicator()
            state.error?.let { Text(it, color = MaterialTheme.colorScheme.error); Button(onClick = vm::retry) { Text("Reintentar") } }
            when (route) {
                "subcontractor-new", "supplier-new" -> {
                    Text("Datos de la empresa", style = MaterialTheme.typography.titleMedium)
                    EntryField("Nombre comercial / empresa *", title, { title = it }, !saving)
                    Text("Contacto", style = MaterialTheme.typography.titleMedium)
                    EntryField("Persona de contacto", contact, { contact = it }, !saving)
                    EntryField("CIF / DNI", tax, { tax = it }, !saving)
                    InternationalPhoneField(phoneRegion, phone, {
                        phoneRegion = it.region; phone = it.number
                        if (error == "Revisa el teléfono y el prefijo internacional seleccionado.") error = null
                    },
                        !saving, attemptedPhoneSave, Modifier.focusRequester(phoneFocus).bringIntoViewRequester(phoneBring),
                        required = false, tagPrefix = if (route == "supplier-new") "supplier-phone" else "subcontractor-phone")
                    EntryField("Correo", email, { email = it }, !saving)
                    if (route == "subcontractor-new") {
                        SavedCatalogTextField(
                            label = "Oficio *", value = trade, onChange = { trade = it }, enabled = !saving,
                            classification = "Clasificación · oficio",
                            options = state.employees.map { it.oficio } + state.subcontractors.map { it.oficio }
                        )
                        EntryField("Tarifa orientativa €/h (0 si no se conoce)", amount, { amount = it }, !saving)
                        Text("La tarifa de cada trabajo se conserva en su parte; esta es solo una referencia.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                "material-new" -> {
                    Text("Datos del material", style = MaterialTheme.typography.titleMedium)
                    EntryField("Nombre del material *", title, { title = it }, !saving)
                    if (initialSupplierId == null) SelectionField("Proveedor *", supplierId, state.suppliers.map { it.id to it.nombreEmpresa }, !saving) { supplierId = it }
                    else Text("Proveedor: ${state.suppliers.firstOrNull { it.id == initialSupplierId }?.nombreEmpresa.orEmpty()}")
                    if (state.suppliers.isEmpty()) {
                        Text("Para registrar este material necesitas asignarle un proveedor.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Button(enabled = !saving, onClick = onRegisterSupplier) { Text("Registrar proveedor") }
                        TextButton(enabled = !saving, onClick = ::finishNewRecord) { Text("Cancelar") }
                    }
                    SavedCatalogTextField(
                        label = "Unidad de medida *", value = unit, onChange = { unit = it }, enabled = !saving,
                        classification = "Clasificación · unidad de medida",
                        options = state.materials.map { it.unidadMedida }
                    )
                    EntryField("Precio unitario en euros *", amount, { amount = it }, !saving)
                }
                "assignment", "obligation-new" -> {
                    ChoiceField("Tipo de trabajador", workerKind, listOf("EMPLEADO", "SUBCONTRATADO"), !saving) {
                        workerKind = it; workerId = null; selectedWorkerIds = emptySet()
                    }
                    if (route == "assignment") {
                        EntryField("Buscar trabajadores", workerSearch, { workerSearch = it }, !saving)
                        workers.filter { workerSearch.isBlank() || it.second.normalizedSearch().contains(workerSearch.normalizedSearch()) }
                            .take(30).forEach { (id, name) ->
                                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Checkbox(checked = id in selectedWorkerIds, enabled = !saving, onCheckedChange = { checked ->
                                        selectedWorkerIds = if (checked) selectedWorkerIds + id else selectedWorkerIds - id
                                    })
                                    Text(name)
                                }
                            }
                        Text("Seleccionados: ${selectedWorkerIds.size}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else SelectionField("Trabajador *", workerId, workers, !saving) { workerId = it }
                    if (workers.isEmpty()) {
                        Text("Todavía no tienes trabajadores registrados de este tipo. Para asignar una zona laboral, primero registra uno.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (route == "assignment") Button(enabled = !saving, onClick = { onRegisterWorker(workerKind) }) {
                            Text(if (workerKind == "EMPLEADO") "Registrar empleado" else "Registrar subcontratado")
                        }
                        if (route == "assignment") TextButton(enabled = !saving, onClick = ::finishNewRecord) { Text("Cancelar") }
                    }
                    if (route == "assignment") {
                        Text("Añade zonas habituales sin sustituir las anteriores. También puedes asignar varias personas al mismo servicio.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        val existingZones = state.workerMeta.filter { it.workerId in selectedWorkerIds && it.workerKind == workerKind }.map { it.workZone }.distinct()
                        if (existingZones.isNotEmpty()) Text("Zonas ya guardadas: ${existingZones.joinToString()}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        EntryField("Añadir zonas (separadas por coma) *", zone, { zone = it }, !saving)
                        SelectionField("Proyecto (opcional)", projectId, state.projects.filter { it.estado != "FINALIZADO" }.map { it.id to it.titulo }, !saving) { projectId = it }
                    } else {
                        ChoiceField("Tipo de aviso", recordKind, listOf("MEDICO", "CURSO", "DOCUMENTO"), !saving) {
                            recordKind = it
                            date = if (it == "DOCUMENTO") "" else LocalDate.now().toString()
                        }
                        EntryField(if (recordKind == "MEDICO") "Reconocimiento o certificado *" else if (recordKind == "DOCUMENTO") "Nombre del documento *" else "Nombre del curso *", title, { title = it }, !saving)
                        DateEntryField(if (recordKind == "DOCUMENTO") "Fecha de caducidad (opcional, AAAA-MM-DD)" else "Fecha de próxima revisión / vencimiento (AAAA-MM-DD) *", date, { date = it }, !saving, recordKind != "DOCUMENTO")
                        Text(if (recordKind == "MEDICO") "Guarda aquí el reconocimiento médico y su próxima fecha de revisión. El certificado en PDF se puede adjuntar desde la ficha del trabajador, en Documentación." else if (recordKind == "DOCUMENTO") "Puedes registrar el documento aunque no conozcas su fecha de caducidad. Se avisará 30 días antes si la indicas." else "Se avisará 30 días antes de la fecha indicada.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                "task-new" -> {
                    EntryField("Descripción de la tarea *", title, { title = it }, !saving)
                    SelectionField("Servicio / proyecto *", projectId, state.projects.filter { it.estado != "FINALIZADO" }.map { it.id to it.titulo }, !saving) { projectId = it }
                    DateEntryField("Fecha prevista (AAAA-MM-DD) *", date, { date = it }, !saving, true)
                }
            }
            (error ?: saveError)?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Button(enabled = !saving && !state.loading && state.error == null, modifier = Modifier.fillMaxWidth(), onClick = {
                error = null
                val cents = if (amount.trim() == "0" || amount.trim() == "0,00" || amount.trim() == "0.00") 0L else moneyCents(amount)
                when (route) {
                    "subcontractor-new", "supplier-new" -> {
                        attemptedPhoneSave = true
                        val savedPhone = if (phone.isBlank()) "" else InternationalPhones.toE164(phone, phoneRegion)
                        if (title.isBlank() || (route == "subcontractor-new" && trade.isBlank())) error = "Completa los campos obligatorios."
                        else if (EmployeeOptionalFields.emailError(email) != null) error = EmployeeOptionalFields.emailError(email)
                        else if (savedPhone == null) {
                            error = "Revisa el teléfono y el prefijo internacional seleccionado."
                            scope.launch { phoneFocus.requestFocus(); phoneBring.bringIntoView() }
                        }
                    else if (route == "subcontractor-new" && cents == null) error = "La tarifa debe ser positiva o cero, con hasta dos decimales."
                        else if (route == "supplier-new") vm.saveResult({
                            addSupplier(ProveedorEntity(nombreEmpresa = title.trim(), cif = tax.trim(), telefono = savedPhone, email = email.trim(), personaContacto = contact.trim()))
                        }) { id ->
                            clearNewRecordDraft()
                            onSupplierCreated?.invoke(id) ?: onBack()
                        }
                        else vm.save({
                            addSubcontractor(SubcontratadoEntity(nombreComercial = title.trim(), personaContacto = contact.trim(), cifDni = tax.trim(), telefono = savedPhone, email = email.trim(), oficio = trade.trim(), tarifaHoraPorDefecto = cents!! / 100.0))
                        }, ::finishNewRecord)
                    }
                    "material-new" -> {
                        if (title.isBlank() || unit.isBlank() || cents == null || state.suppliers.none { it.id == supplierId }) error = "Indica nombre, unidad, proveedor y un precio válido."
                        else vm.saveResult({ addMaterial(MaterialEntity(proveedorId = supplierId!!, nombreMaterial = title.trim(), unidadMedida = unit.trim(), precioUnitario = cents / 100.0)) }) { id ->
                            clearNewRecordDraft()
                            onMaterialCreated?.invoke(id) ?: onBack()
                        }
                    }
                    "assignment", "obligation-new" -> {
                        val id = workerId
                        if (route == "assignment") {
                            val zones = zone.split(Regex("[,;\\n]")).map(String::trim).filter(String::isNotBlank).distinctBy { it.normalizedSearch() }
                            if (selectedWorkerIds.isEmpty() || workers.none { it.first in selectedWorkerIds }) error = "Selecciona al menos un trabajador activo."
                            else if (zones.isEmpty()) error = "Añade al menos una zona habitual."
                            else if (projectId != null && state.projects.none { it.id == projectId && it.estado != "FINALIZADO" }) error = "Selecciona un proyecto pendiente."
                            else vm.save({
                                selectedWorkerIds.forEach { worker ->
                                    zones.forEach { addWorkerZone(HomeWorkerMeta(workerKind, worker, it)) }
                                    projectId?.let { assign(HomeAssignment(workerKind, worker, it)) }
                                }
                            }, ::finishNewRecord)
                        } else if (id == null || workers.none { it.first == id }) error = "Selecciona un trabajador activo."
                        else if (title.isBlank() || (date.isBlank() && recordKind != "DOCUMENTO") || (date.isNotBlank() && !validDate(date))) error = "Revisa descripción y fecha."
                        else vm.save({ addObligation(HomeObligation(kind = recordKind, title = title.trim(), workerKind = workerKind, workerId = id, dueDate = date.ifBlank { null })) }, ::finishNewRecord)
                    }
                    "task-new" -> {
                        if (title.isBlank() || !validDate(date) || state.projects.none { it.id == projectId && it.estado != "FINALIZADO" }) error = "Completa descripción, proyecto pendiente y fecha válida."
                        else vm.save({ addTask(HomeTask(title = title.trim(), projectId = projectId!!, dueDate = date)) }, ::finishNewRecord)
                    }
                }
            }) { Text(if (saving) "Guardando…" else "Guardar") }
        }
        }
    }
}
