package com.example.gestorempresa.ui.home

import android.net.Uri
import android.widget.Toast
import com.example.gestorempresa.BuildConfig
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import com.example.gestorempresa.ui.quickregistration.ComputerOutlineIcon
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.gestorempresa.data.local.HomeMovement
import com.example.gestorempresa.data.local.HomeAttachment
import com.example.gestorempresa.data.media.AttachmentStorage
import com.example.gestorempresa.data.local.entities.*
import com.example.gestorempresa.domain.employee.EmployeeOptionalFields
import com.example.gestorempresa.domain.phone.InternationalPhones
import com.example.gestorempresa.ui.advanced.forms.DateField
import com.example.gestorempresa.ui.advanced.forms.SeparatorTransformation
import com.example.gestorempresa.ui.advanced.forms.digitOnlyFieldValue
import com.example.gestorempresa.ui.advanced.forms.parseDate
import com.example.gestorempresa.ui.advanced.map.AddressAutocompleteField
import com.example.gestorempresa.ui.advanced.documents.DocumentScanDialog
import com.example.gestorempresa.ui.advanced.documents.PendingPdfDocumentsEditor
import com.example.gestorempresa.ui.advanced.documents.rememberPendingPdfs
import com.example.gestorempresa.ui.advanced.documents.rememberPendingScannedDocuments
import com.example.gestorempresa.ui.advanced.documents.releasePendingPdfs
import com.example.gestorempresa.ui.advanced.documents.categoriesFor
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale
import kotlinx.coroutines.launch

internal fun positiveNumber(text: String): Double? = text.trim().replace(',', '.').toDoubleOrNull()
    ?.takeIf { it.isFinite() && it > 0 && it <= 1_000_000_000 }
internal fun moneyCents(text: String): Long? = try {
    require(Regex("[0-9]+([.,][0-9]{1,2})?").matches(text.trim()))
    BigDecimal(text.trim().replace(',', '.')).setScale(2, RoundingMode.UNNECESSARY)
        .movePointRight(2).longValueExact().takeIf { it > 0 && it <= 100_000_000_000L }
} catch (_: Exception) { null }
internal fun validDate(value: String): Boolean = parseDate(value) != null

@Composable
internal fun BudgetEntryField(value: String, onChange: (String) -> Unit, enabled: Boolean, showError: Boolean = false) {
    val invalid = value.isNotBlank() && moneyCents(value) == null
    OutlinedTextField(value, onChange, label = { Text("Presupuesto acordado (€)") }, enabled = enabled,
        singleLine = true, modifier = Modifier.fillMaxWidth(), isError = showError && invalid,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        supportingText = { Text(if (showError && invalid) "Introduce un importe positivo con hasta dos decimales."
            else "Opcional. No se contabiliza como cobro.") })
}

internal fun formatMovementAmount(amountCents: Long, income: Boolean): String {
    val currency = NumberFormat.getCurrencyInstance(Locale.forLanguageTag("es-ES")).apply {
        minimumFractionDigits = 2
        maximumFractionDigits = 2
    }
    val value = BigDecimal.valueOf(kotlin.math.abs(amountCents)).movePointLeft(2)
    return (if (income) "+" else "−") + currency.format(value)
}

// El registro, la lista y el detalle de movimientos están en MovementForm.kt y MovementsScreen.kt.

internal fun spanishDniError(value: String): String? = EmployeeOptionalFields.spanishDniError(value)

internal fun validSpanishDni(value: String): Boolean = spanishDniError(value) == null

@Composable
fun HomeEntryForm(kind: String, vm: HomeWorkspaceViewModel, state: HomeWorkspaceState, onBack: () -> Unit,
    onQuickRegistration: () -> Unit = {},
    editingEmployee: EmpleadoEntity? = null, storage: AttachmentStorage? = null, onOpenAttachment: (HomeAttachment) -> Unit = {}) {
    key(kind, editingEmployee?.id) {
        val employeeEditBase = remember(editingEmployee?.id) { editingEmployee }
        var pendingEmployeeEdit by remember { mutableStateOf<EmpleadoEntity?>(null) }
        var title by rememberSaveable { mutableStateOf(editingEmployee?.nombre.orEmpty()) }
        var surname by rememberSaveable { mutableStateOf(editingEmployee?.apellidos.orEmpty()) }
        var trade by rememberSaveable { mutableStateOf(editingEmployee?.oficio.orEmpty()) }
        var type by rememberSaveable { mutableStateOf(editingEmployee?.tipoEmpleado?.let { if (it == "FIJO") "COMPLETO" else it } ?: if (kind == "project-new") "SERVICIO" else "COMPLETO") }
        var dni by rememberSaveable { mutableStateOf(editingEmployee?.dni.orEmpty()) }
        val dniError = spanishDniError(dni)
        var socialSecurity by rememberSaveable { mutableStateOf(editingEmployee?.numeroSeguridadSocial.orEmpty().filter { it.isDigit() }.take(12)) }
        var ssnField by remember(editingEmployee?.id) { mutableStateOf(TextFieldValue(socialSecurity)) }
        LaunchedEffect(socialSecurity) {
            if (ssnField.text != socialSecurity) ssnField = TextFieldValue(socialSecurity, TextRange(socialSecurity.length))
        }
        var residence by rememberSaveable { mutableStateOf(editingEmployee?.lugarResidencia.orEmpty()) }
        var address by rememberSaveable { mutableStateOf(editingEmployee?.direccionPersonal.orEmpty()) }
        var salary by rememberSaveable { mutableStateOf(editingEmployee?.salarioBase?.takeIf { it > 0 }?.toString().orEmpty()) }
        val initialPhone = remember { InternationalPhones.restore(editingEmployee?.telefono.orEmpty()) }
        var phoneRegion by rememberSaveable { mutableStateOf(initialPhone.region) }
        var phone by rememberSaveable { mutableStateOf(initialPhone.number) }
        var email by rememberSaveable { mutableStateOf(editingEmployee?.email.orEmpty()) }
        var client by rememberSaveable { mutableStateOf("") }
        var location by rememberSaveable { mutableStateOf("") }
        var locationLatitude by rememberSaveable { mutableStateOf<Double?>(null) }
        var locationLongitude by rememberSaveable { mutableStateOf<Double?>(null) }
        var date by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
        var endDate by rememberSaveable { mutableStateOf("") }
        var budgetAmount by rememberSaveable { mutableStateOf("") }
        var amount by rememberSaveable { mutableStateOf("") }
        var rate by rememberSaveable { mutableStateOf("0") }
        var projectId by rememberSaveable { mutableStateOf<Long?>(null) }
        var employeeId by rememberSaveable { mutableStateOf<Long?>(null) }
        var error by rememberSaveable { mutableStateOf<String?>(null) }
        var attemptedSave by rememberSaveable { mutableStateOf(false) }
        val dniFocus = remember { FocusRequester() }
        val dniBringIntoView = remember { BringIntoViewRequester() }
        val phoneFocus = remember { FocusRequester() }
        val phoneBringIntoView = remember { BringIntoViewRequester() }
        val coroutineScope = rememberCoroutineScope()
        val context = LocalContext.current
        val pendingPdfsState = rememberPendingPdfs()
        var pendingPdfs by pendingPdfsState
        val pendingScansState = rememberPendingScannedDocuments()
        var pendingScans by pendingScansState
        var scanningLaborDocument by rememberSaveable(editingEmployee?.id) { mutableStateOf(false) }
        var laborScanSource by rememberSaveable(editingEmployee?.id) { mutableStateOf("ELEGIR") }
        var choosingLaborSource by remember { mutableStateOf(false) }
        val scrollState = rememberScrollState()
        val saving by vm.saving.collectAsStateWithLifecycle()
        val saveError by vm.saveError.collectAsStateWithLifecycle()
        val saveConflict by vm.saveConflict.collectAsStateWithLifecycle()
        LaunchedEffect(kind) { vm.saveError.value = null; vm.clearSaveConflict() }
        val titleText = when (kind) {
            "employee-new" -> "Alta de empleado"
            "employee-edit" -> "Editar empleado"
            "project-new" -> if (type == "SERVICIO") "Nuevo servicio" else "Nuevo proyecto"
            else -> "Parte diario"
        }
        fun resetEntryDraft() {
            releasePendingPdfs(context, pendingPdfs)
            pendingPdfs = emptyList()
            pendingScans.forEach { storage?.deletePendingFile(it.path) }
            pendingScans = emptyList()
            title = ""; surname = ""; trade = ""; type = if (kind == "project-new") "SERVICIO" else "COMPLETO"
            dni = ""; socialSecurity = ""; ssnField = TextFieldValue("")
            residence = ""; address = ""; salary = ""; email = ""
            phoneRegion = InternationalPhones.restore("").region; phone = ""
            client = ""; location = ""; locationLatitude = null; locationLongitude = null
            date = LocalDate.now().toString(); endDate = ""; amount = ""; rate = "0"; budgetAmount = ""
            projectId = null
            employeeId = null; error = null; attemptedSave = false; vm.saveError.value = null
        }
        fun leaveForm() {
            releasePendingPdfs(context, pendingPdfs)
            pendingPdfs = emptyList()
            pendingScans.forEach { storage?.deletePendingFile(it.path) }
            pendingScans = emptyList()
            if (editingEmployee != null) {
                onBack()
                return
            }
            resetEntryDraft()
            onBack()
        }
        fun finishBasicEntry() {
            if (editingEmployee == null) resetEntryDraft()
            onBack()
        }
        fun saveEmployeeEdit(value: EmpleadoEntity, overwrite: Boolean) {
            pendingEmployeeEdit = value
            vm.save({
                val copiedPaths = mutableListOf<String>()
                try {
                    val prepared = buildList {
                        pendingPdfs.forEach { doc ->
                            val stored = requireNotNull(storage).importUri(Uri.parse(doc.uri), "empleado")
                            copiedPaths += stored.path
                            add(HomeAttachment(ownerKind = "EMPLEADO", ownerId = 0, type = "DOCUMENTO", category = doc.category,
                                name = doc.fileName, description = doc.title, path = stored.path, mimeType = doc.mimeType,
                                createdAt = LocalDate.now().toString(), expiresAt = doc.expiresAt))
                        }
                        pendingScans.forEach { doc ->
                            val stored = requireNotNull(storage).importPendingFile(doc.path, "empleado", "application/pdf", doc.name)
                            copiedPaths += stored.path
                            add(HomeAttachment(ownerKind = "EMPLEADO", ownerId = 0, type = "DOCUMENTO", category = doc.category,
                                name = doc.name, description = doc.description, path = stored.path, mimeType = "application/pdf",
                                createdAt = LocalDate.now().toString(), expiresAt = doc.expiresAt))
                        }
                    }
                    if (employeeEditBase == null) addEmployeeWithAttachments(value, prepared)
                    else updateEmployeeWithAttachments(employeeEditBase, value, overwrite, prepared)
                } catch (e: Exception) {
                    copiedPaths.forEach { path -> runCatching { requireNotNull(storage).delete(path) } }
                    throw e
                }
            }) {
                releasePendingPdfs(context, pendingPdfs)
                pendingPdfs = emptyList()
                pendingScans.forEach { storage?.deletePendingFile(it.path) }
                pendingScans = emptyList()
                finishBasicEntry()
            }
        }
        BackHandler { if (!saving) leaveForm() }
        Box(Modifier.fillMaxSize(), contentAlignment = androidx.compose.ui.Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 760.dp).fillMaxWidth().imePadding().verticalScroll(scrollState).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                TextButton(onClick = { if (!saving) leaveForm() }, enabled = !saving) { Text("Volver") }
                if (BuildConfig.DEBUG || BuildConfig.QUICK_REGISTRATION_ENABLED) IconButton(onClick = onQuickRegistration, enabled = !saving) {
                    ComputerOutlineIcon(tint = MaterialTheme.colorScheme.onSurface, description = "Registro rápido desde ordenador")
                }
            }
            Text(titleText, style = MaterialTheme.typography.headlineMedium)
            if (state.loading) CircularProgressIndicator()
            state.error?.let { Text(it, color = MaterialTheme.colorScheme.error); Button(onClick = vm::retry) { Text("Reintentar") } }
            if (kind == "employee-new" || kind == "employee-edit") {
                Text("Datos personales", style = MaterialTheme.typography.titleMedium)
                EntryField("Nombre *", title, { title = it }, !saving)
                EntryField("Apellidos *", surname, { surname = it }, !saving)
                OutlinedTextField(dni, {
                    dni = it.uppercase().filter { c -> c.isLetterOrDigit() }.take(9)
                    if (error == dniError) error = null
                },
                    label = { Text("DNI / NIE *") }, singleLine = true, enabled = !saving,
                    isError = attemptedSave && dniError != null,
                    supportingText = { if (attemptedSave && dniError != null) Text(dniError) },
                    modifier = Modifier.fillMaxWidth().focusRequester(dniFocus).bringIntoViewRequester(dniBringIntoView))
                Text("Datos laborales", style = MaterialTheme.typography.titleMedium)
                SavedCatalogTextField(
                    label = "Oficio *", value = trade, onChange = { trade = it }, enabled = !saving,
                    classification = "Clasificación · oficio",
                    options = state.employees.map { it.oficio } + state.subcontractors.map { it.oficio }
                )
                ChoiceField("Jornada", if (type == "FIJO") "COMPLETO" else type, listOf("COMPLETO", "PARCIAL"), !saving) { type = it }
                Text(if (type == "PARCIAL") "Jornada parcial: horario reducido. Registra las horas realizadas desde Parte diario." else "Jornada completa. Registra las horas realizadas desde Parte diario.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Contacto", style = MaterialTheme.typography.titleMedium)
                InternationalPhoneField(phoneRegion, phone, { phoneRegion = it.region; phone = it.number }, !saving, attemptedSave,
                    Modifier.focusRequester(phoneFocus).bringIntoViewRequester(phoneBringIntoView))
                EntryField("Correo electrónico (opcional)", email, { email = it }, !saving)
                Text("Residencia y documentación", style = MaterialTheme.typography.titleMedium)
                EntryField("Salario base mensual (€) *", salary, { salary = it }, !saving)
                OutlinedTextField(value = ssnField, onValueChange = { next ->
                    ssnField = digitOnlyFieldValue(next, 12)
                    socialSecurity = ssnField.text
                },
                    label = { Text("Nº de Seguridad Social (opcional)") }, placeholder = { Text("0000 0000 0000") }, singleLine = true,
                    enabled = !saving, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    visualTransformation = SeparatorTransformation(setOf(4, 8), ' '),
                    isError = attemptedSave && EmployeeOptionalFields.socialSecurityError(socialSecurity) != null,
                    supportingText = {
                        if (attemptedSave) EmployeeOptionalFields.socialSecurityError(socialSecurity)?.let { Text(it) }
                    },
                    modifier = Modifier.fillMaxWidth())
                EntryField("Lugar de residencia *", residence, { residence = it }, !saving)
                AddressAutocompleteField(address, { address = it }, { suggestion -> address = suggestion.fullAddress },
                    label = "Dirección personal *", enabled = !saving)
                Text("Documentación laboral", style = MaterialTheme.typography.titleMedium)
                Text("Añade contratos, certificados u otros documentos con cámara, galería o PDF. Se guardarán en este dispositivo y asociados al empleado.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedButton(enabled = !saving && storage != null, onClick = { choosingLaborSource = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("Añadir documentación con cámara o galería")
                }
                if (choosingLaborSource) androidx.compose.material3.AlertDialog(onDismissRequest = { choosingLaborSource = false }, title = { Text("Añadir documentación") }, text = {
                    Column {
                        androidx.compose.material3.TextButton(onClick = { choosingLaborSource = false; laborScanSource = "CAMARA"; scanningLaborDocument = true }) { Text("Escanear con cámara") }
                        androidx.compose.material3.TextButton(onClick = { choosingLaborSource = false; laborScanSource = "GALERIA"; scanningLaborDocument = true }) { Text("Seleccionar fotografías") }
                    }
                }, confirmButton = { androidx.compose.material3.TextButton(onClick = { choosingLaborSource = false }) { Text("Cancelar") } })
                PendingPdfDocumentsEditor(pendingPdfs, { pendingPdfs = it }, enabled = !saving && storage != null, categories = categoriesFor("EMPLEADO"), storage = storage)
                pendingScans.forEachIndexed { index, doc ->
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(doc.name, style = MaterialTheme.typography.bodyMedium)
                            Text("${com.example.gestorempresa.ui.advanced.documents.categoryLabel(doc.category)} · PDF${doc.expiresAt?.let { " · Caduca: $it" }.orEmpty()}",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        TextButton(enabled = !saving, onClick = {
                            storage?.deletePendingFile(doc.path)
                            pendingScans = pendingScans.filterIndexed { i, _ -> i != index }
                        }) { Text("Quitar") }
                    }
                }
                if (storage == null) Text("No se pudo preparar el almacenamiento privado de documentos.", color = MaterialTheme.colorScheme.error)
            } else if (kind == "project-new") {
                ClassificationSurface("Clasificación · tipo") {
                    ChoiceField("Tipo", type, listOf("SERVICIO", "PROYECTO"), !saving) { type = it }
                }
                Text(if (type == "SERVICIO") "Servicio: actividad o trabajo concreto que realiza la empresa, como limpiar una peluquería cada semana." else "Proyecto: conjunto de trabajos relacionados que se desarrollan durante un periodo, como la reforma integral de un local.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                EntryField(if (type == "SERVICIO") "Nombre del servicio o local *" else "Nombre del proyecto *", title, { title = it }, !saving)
                WorkClientField(client, { client = it }, !saving, state.projects.map { it.clienteNombre })
                BudgetEntryField(budgetAmount, { budgetAmount = it }, !saving, attemptedSave)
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
                DateEntryField(if (type == "SERVICIO") "Fecha de inicio (AAAA-MM-DD) *" else "Fecha de inicio (AAAA-MM-DD) *", date, { date = it }, !saving, attemptedSave)
                if (type == "PROYECTO") DateEntryField("Fecha de fin prevista (opcional)", endDate, { endDate = it }, !saving, attemptedSave && endDate.isNotBlank())
            } else {
                val available = state.projects.filter { it.estado == "ACTIVO" }
                SelectionField("Servicio / proyecto", projectId, available.map { it.id to it.titulo }, !saving) { projectId = it }
                if (available.isEmpty()) Text("Primero crea un servicio o proyecto desde Inicio.", color = MaterialTheme.colorScheme.secondary)
                    DateEntryField("Fecha (AAAA-MM-DD) *", date, { date = it }, !saving, attemptedSave)
                    SelectionField("Empleado", employeeId, state.employees.filter { it.activo }.map { it.id to "${it.nombre} ${it.apellidos}" }, !saving) { employeeId = it }
                    if (state.employees.isEmpty()) Text("Primero da de alta un empleado desde Inicio.", color = MaterialTheme.colorScheme.secondary)
                    EntryField("Horas trabajadas *", amount, { amount = it }, !saving)
                    EntryField("Coste por hora en euros (0 si no se conoce)", rate, { rate = it }, !saving)
            }
            if (saveConflict != null) {
                Text("Hay cambios simultáneos en: ${saveConflict!!.joinToString()}. Si eliges sobrescribir, se guardarán los demás cambios remotos y solo se reemplazarán estos campos.",
                    color = MaterialTheme.colorScheme.error)
                TextButton(enabled = !saving && pendingEmployeeEdit != null, onClick = {
                    pendingEmployeeEdit?.let { saveEmployeeEdit(it, overwrite = true) }
                }) { Text("Sobrescribir esos campos") }
                TextButton(enabled = !saving, onClick = { vm.clearSaveConflict(); onBack() }) { Text("Cancelar y volver") }
            } else (error ?: saveError)?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Button(enabled = !saving && !state.loading && state.error == null,
                onClick = {
                    error = null
                    attemptedSave = true
                    when (kind) {
                        "employee-new", "employee-edit" -> {
                            if (!validPersonName(title) || !validPersonName(surname)) error = "El nombre y los apellidos solo pueden contener letras, espacios, guiones o apóstrofos."
                    else if (dniError != null) {
                        error = dniError
                        attemptedSave = true
                        coroutineScope.launch { runCatching { dniFocus.requestFocus(); dniBringIntoView.bringIntoView() } }
                    }
                            else if (trade.isBlank()) error = "Indica el oficio del empleado."
                            else if (InternationalPhones.toE164(phone, phoneRegion) == null) {
                                error = "Revisa el teléfono y el prefijo del país seleccionado."
                                coroutineScope.launch { phoneFocus.requestFocus(); phoneBringIntoView.bringIntoView() }
                            }
                            else if (EmployeeOptionalFields.emailError(email) != null) error = EmployeeOptionalFields.emailError(email)
                            else if (salary.isBlank() || (salary.replace(',', '.').toDoubleOrNull()?.let { !it.isFinite() || it < 0 } != false)) error = "Introduce un salario base válido."
                            else if (residence.isBlank() || address.isBlank()) error = "Completa el lugar de residencia y la dirección personal."
                    else if (EmployeeOptionalFields.socialSecurityError(socialSecurity) != null) error = EmployeeOptionalFields.socialSecurityError(socialSecurity)
                            else {
                                val salaryValue = salary.replace(',', '.').toDouble()
                                val value = EmpleadoEntity(id = editingEmployee?.id ?: 0, nombre = title.trim(), apellidos = surname.trim(), dni = dni.trim(),
                                    telefono = requireNotNull(InternationalPhones.toE164(phone, phoneRegion)), email = email.trim(), oficio = trade.trim(), tipoEmpleado = type, salarioBase = salaryValue,
                                    lugarResidencia = residence.trim(), direccionPersonal = address.trim(), fotoUrl = editingEmployee?.fotoUrl,
                                    activo = editingEmployee?.activo ?: true, numeroSeguridadSocial = socialSecurity)
                                if (editingEmployee != null && value == editingEmployee && pendingPdfs.isEmpty() && pendingScans.isEmpty()) onBack()
                                else saveEmployeeEdit(value, overwrite = false)
                            }
                        }
                        "project-new" -> {
                            if (title.isBlank() || location.isBlank()) error = "Completa el nombre y la ubicación."
                            else if (budgetAmount.isNotBlank() && moneyCents(budgetAmount) == null) error = "Revisa el presupuesto acordado."
                            else if (!validDate(date) || (endDate.isNotBlank() && (!validDate(endDate) || endDate < date))) error = "Revisa las fechas; el fin no puede ser anterior al inicio."
                            else vm.save({ addProjectWithBudget(UnidadTrabajoEntity(titulo = title.trim(), tipo = type,
                                clienteNombre = client.trim(), direccionUbicacion = location.trim(), fechaInicio = date,
                                fechaFin = if (type == "PROYECTO") endDate.ifBlank { null } else null,
                                latitud = locationLatitude, longitud = locationLongitude), moneyCents(budgetAmount)) }, ::finishBasicEntry)
                        }
                        else -> {
                            val p = projectId
                            val e = employeeId
                            val numeric = positiveNumber(amount)
                            val hourly = rate.replace(',', '.').toDoubleOrNull()
                            if (p == null || state.projects.none { it.id == p && it.estado == "ACTIVO" }) error = "Selecciona un servicio o proyecto activo."
                            else if (!validDate(date)) error = "Introduce una fecha válida con formato AAAA-MM-DD."
                            else if (e == null || state.employees.none { it.id == e && it.activo }) error = "Selecciona un empleado activo."
                            else if (numeric == null || numeric > 24 || hourly == null || !hourly.isFinite() || hourly < 0 || hourly > 1_000_000) error = "Las horas deben estar entre 0 y 24 y el coste por hora no puede ser negativo."
                            else if (date > LocalDate.now().toString()) error = "No se pueden registrar horas trabajadas en una fecha futura."
                            else if (state.hours.filter { it.empleadoId == e && it.fecha == date }.sumOf { it.horasTrabajadas } + numeric > 24) error = "Este empleado superaría las 24 horas registradas en el día."
                            else vm.save({ addHours(RegistroHorasEntity(unidadTrabajoId = p, empleadoId = e, fecha = date, horasTrabajadas = numeric, costeHoraAplicado = hourly)) }, ::finishBasicEntry)
                        }
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text(if (saving) "Guardando…" else "Guardar") }
            if (kind == "daily") {
                Text("Últimos partes", style = MaterialTheme.typography.titleMedium)
                state.hours.take(20).forEach { hours ->
                    val employee = state.employees.firstOrNull { it.id == hours.empleadoId }
                    val project = state.projects.firstOrNull { it.id == hours.unidadTrabajoId }
                    Text("${hours.fecha} · ${employee?.nombre.orEmpty()} · ${project?.titulo.orEmpty()} · ${hours.horasTrabajadas} h")
                }
            }
        }
        }
        if (scanningLaborDocument && storage != null) DocumentScanDialog(
            ownerKind = "EMPLEADO", ownerId = editingEmployee?.id ?: 0L, storage = storage, workspace = vm,
            onDocumentCaptured = { captured -> pendingScans = pendingScans + captured },
            initialGallery = laborScanSource == "GALERIA", initialCamera = laborScanSource == "CAMARA",
            onDismiss = { scanningLaborDocument = false }
        )
    }
}

@Composable
internal fun EntryField(label: String, value: String, onChange: (String) -> Unit, enabled: Boolean) {
    val isPhone = label.contains("teléfono", ignoreCase = true)
    val isSocialSecurity = label.contains("Seguridad Social", ignoreCase = true)
    val isPersonName = label == "Nombre *" || label == "Apellidos *"
    OutlinedTextField(value, { input ->
        val clean = when {
            isPhone || isSocialSecurity -> input.filter { it.isDigit() }.take(if (isPhone) 15 else 12)
            isPersonName -> input.filter { it.isLetter() || it.isWhitespace() || it == '-' || it == '\'' }
            else -> input
        }
        onChange(clean)
    }, label = { Text(label) }, enabled = enabled, singleLine = true, modifier = Modifier.fillMaxWidth(),
        keyboardOptions = KeyboardOptions(keyboardType = when {
            isPhone || isSocialSecurity -> KeyboardType.Number
            label.contains("correo", ignoreCase = true) -> KeyboardType.Email
            label.contains("salario", ignoreCase = true) || label.contains("importe", ignoreCase = true) || label.contains("euros", ignoreCase = true) -> KeyboardType.Decimal
            else -> KeyboardType.Text
        }))
}


@Composable
internal fun ClassificationSurface(title: String, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.22f),
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(Modifier.padding(9.dp), verticalArrangement = Arrangement.spacedBy(6.dp), content = content)
    }
}

/** Free text, independent of any other project's client. */
@Composable
internal fun WorkClientField(value: String, onChange: (String) -> Unit, enabled: Boolean, clients: List<String>) {
    OutlinedTextField(value, onChange, label = { Text("Cliente (opcional)") },
        enabled = enabled, singleLine = true, modifier = Modifier.fillMaxWidth())
}

@Composable
internal fun SavedCatalogTextField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    enabled: Boolean,
    classification: String,
    options: List<String>
) {
    var expanded by remember { mutableStateOf(false) }
    val suggestions = remember(options, value) {
        options.map(String::trim).filter(String::isNotBlank)
            .distinctBy { it.normalizedSearch() }
            .filter { value.isBlank() || it.normalizedSearch().contains(value.normalizedSearch()) }
            .take(20)
    }
    ClassificationSurface(classification) {
        Box {
            OutlinedTextField(
                value = value,
                onValueChange = { onChange(it); expanded = true },
                label = { Text(label) },
                enabled = enabled,
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            DropdownMenu(
                expanded = expanded && suggestions.isNotEmpty(),
                onDismissRequest = { expanded = false },
                modifier = Modifier.heightIn(max = 280.dp)
            ) {
                suggestions.forEach { option ->
                    DropdownMenuItem(text = { Text(option) }, onClick = { onChange(option); expanded = false })
                }
            }
        }
        if (value.isBlank() && suggestions.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                suggestions.take(5).forEach { option ->
                    AssistChip(onClick = { onChange(option); expanded = false }, label = { Text(option) }, enabled = enabled)
                }
            }
        }
    }
}

@Composable
internal fun DateEntryField(label: String, value: String, onChange: (String) -> Unit, enabled: Boolean, showError: Boolean = false) {
    val required = label.contains('*')
    val cleanLabel = label.replace("*", "").replace(Regex("\\s*\\((?:AAAA-MM-DD|opcional[^)]*)\\)"), "").trim()
    DateField(cleanLabel, value, onChange, modifier = Modifier.fillMaxWidth(), required = required,
        enabled = enabled, showErrors = showError)
}

private fun validPersonName(value: String): Boolean = EmployeeOptionalFields.personNameError(value) == null

@Composable
internal fun ChoiceField(label: String, value: String, options: List<String>, enabled: Boolean, onChange: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { expanded = true }, enabled = enabled, modifier = Modifier.fillMaxWidth()) { Text("$label: $value") }
        DropdownMenu(expanded, { expanded = false }) {
            options.forEach { option -> DropdownMenuItem(text = { Text(option) }, onClick = { onChange(option); expanded = false }) }
        }
    }
}

@Composable
internal fun SelectionField(label: String, selected: Long?, options: List<Pair<Long, String>>, enabled: Boolean, onChange: (Long) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { expanded = true }, enabled = enabled && options.isNotEmpty(), modifier = Modifier.fillMaxWidth()) {
            Text("$label: ${options.firstOrNull { it.first == selected }?.second ?: "Seleccionar"}")
        }
        DropdownMenu(expanded, { expanded = false }) {
            options.forEach { (id, name) -> DropdownMenuItem(text = { Text(name) }, onClick = { onChange(id); expanded = false }) }
        }
    }
}
