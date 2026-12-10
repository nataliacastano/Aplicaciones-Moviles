package com.example.gestorempresa.ui.home

import android.net.Uri
import android.widget.Toast
import com.example.gestorempresa.BuildConfig
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import com.example.gestorempresa.data.media.PdfCheck
import com.example.gestorempresa.data.media.checkDocument
import com.example.gestorempresa.data.local.entities.*
import com.example.gestorempresa.domain.employee.EmployeeOptionalFields
import com.example.gestorempresa.domain.phone.InternationalPhones
import com.example.gestorempresa.ui.advanced.forms.DateField
import com.example.gestorempresa.ui.advanced.forms.SeparatorTransformation
import com.example.gestorempresa.ui.advanced.forms.digitOnlyFieldValue
import com.example.gestorempresa.ui.advanced.forms.parseDate
import com.example.gestorempresa.ui.advanced.map.AddressAutocompleteField
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun positiveNumber(text: String): Double? = text.trim().replace(',', '.').toDoubleOrNull()
    ?.takeIf { it.isFinite() && it > 0 && it <= 1_000_000_000 }
internal fun moneyCents(text: String): Long? = try {
    BigDecimal(text.trim().replace(',', '.')).setScale(2, RoundingMode.UNNECESSARY)
        .movePointRight(2).longValueExact().takeIf { it > 0 && it <= 100_000_000_000L }
} catch (_: Exception) { null }
internal fun validDate(value: String): Boolean = parseDate(value) != null

internal fun formatMovementAmount(amountCents: Long, income: Boolean): String {
    val currency = NumberFormat.getCurrencyInstance(Locale.forLanguageTag("es-ES")).apply {
        minimumFractionDigits = 2
        maximumFractionDigits = 2
    }
    val value = BigDecimal.valueOf(kotlin.math.abs(amountCents)).movePointLeft(2)
    return (if (income) "+" else "−") + currency.format(value)
}

private fun periodLabel(type: String): String = when (type) {
    "DIARIO" -> "Día"; "SEMANAL" -> "Semana"; "MENSUAL" -> "Mes"; "PERSONALIZADO" -> "Periodo personalizado"; else -> "Una operación"
}

private fun periodRange(type: String, start: String, customEnd: String): Pair<String, String>? = try {
    val first = LocalDate.parse(start)
    val last = when (type) {
        "DIARIO" -> first
        "SEMANAL" -> first.plusDays(6)
        "MENSUAL" -> YearMonth.from(first).atEndOfMonth()
        "PERSONALIZADO" -> LocalDate.parse(customEnd)
        else -> first
    }
    first.toString() to last.toString()
} catch (_: Exception) { null }

private fun hasOverlappingIncome(movements: List<HomeMovement>, projectId: Long, income: Boolean?, type: String,
    start: String, end: String, editingId: Long?): Boolean {
    if (income != true) return false
    val isSummary = type != "OPERACION"
    return movements.asSequence().filter { it.income && it.projectId == projectId && it.id != editingId }.any { existing ->
        val existingSummary = existing.periodType != "OPERACION"
        val existingStart = existing.periodStart ?: existing.date
        val existingEnd = existing.periodEnd ?: existing.date
        (isSummary || existingSummary) && start <= existingEnd && existingStart <= end
    }
}

internal fun spanishDniError(value: String): String? = EmployeeOptionalFields.spanishDniError(value)

internal fun validSpanishDni(value: String): Boolean = spanishDniError(value) == null

@Composable
fun HomeEntryForm(kind: String, vm: HomeWorkspaceViewModel, state: HomeWorkspaceState, onBack: () -> Unit,
    onQuickRegistration: () -> Unit = {},
    editingEmployee: EmpleadoEntity? = null, storage: AttachmentStorage? = null, onOpenAttachment: (HomeAttachment) -> Unit = {}, initialProjectId: Long? = null,
    initialIncome: Boolean? = null, editingMovement: HomeMovement? = null, onEditMovement: (Long?) -> Unit = {},
    initialMovementList: Boolean = false) {
    var showMovementList by rememberSaveable(initialMovementList) { mutableStateOf(initialMovementList) }
    key(kind, editingEmployee?.id, editingMovement?.id) {
        var title by rememberSaveable { mutableStateOf(editingMovement?.concept ?: editingEmployee?.nombre.orEmpty()) }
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
        var date by rememberSaveable(initialProjectId) { mutableStateOf(editingMovement?.periodStart ?: editingMovement?.date ?: LocalDate.now().toString()) }
        var endDate by rememberSaveable { mutableStateOf("") }
        var amount by rememberSaveable { mutableStateOf(editingMovement?.amountCents?.let { "%d.%02d".format(it / 100, it % 100) }.orEmpty()) }
        var rate by rememberSaveable { mutableStateOf("0") }
        var income by rememberSaveable(initialIncome) { mutableStateOf(editingMovement?.income ?: initialIncome ?: false) }
        var movementCategory by rememberSaveable { mutableStateOf(editingMovement?.category?.takeIf { it != "INGRESO" } ?: "OTRO") }
        var customMovementCategory by rememberSaveable { mutableStateOf("") }
        var movementQuery by rememberSaveable { mutableStateOf("") }
        var movementKindFilter by rememberSaveable { mutableStateOf("Todos") }
        var movementCategoryFilter by rememberSaveable { mutableStateOf("Todas") }
        var movementFromDate by rememberSaveable { mutableStateOf("") }
        var movementToDate by rememberSaveable { mutableStateOf("") }
        var movementProjectFilter by rememberSaveable(initialProjectId) { mutableStateOf(initialProjectId) }
        var selectedMovementId by rememberSaveable { mutableStateOf<Long?>(null) }
        var movementMenuId by rememberSaveable { mutableStateOf<Long?>(null) }
        var exportRows by remember { mutableStateOf(emptyList<MovementExportRow>()) }
        var exportAttachments by remember { mutableStateOf(emptyList<HomeAttachment>()) }
        var exportError by remember { mutableStateOf<String?>(null) }
        var projectId by rememberSaveable(initialProjectId) { mutableStateOf(editingMovement?.projectId ?: initialProjectId) }
        var periodType by rememberSaveable { mutableStateOf(editingMovement?.periodType ?: "OPERACION") }
        var periodEnd by rememberSaveable { mutableStateOf(editingMovement?.periodEnd.orEmpty()) }
        var movementNotes by rememberSaveable { mutableStateOf(editingMovement?.notes.orEmpty()) }
        var deleteMovementId by rememberSaveable { mutableStateOf<Long?>(null) }
        var employeeId by rememberSaveable { mutableStateOf<Long?>(null) }
        var error by rememberSaveable { mutableStateOf<String?>(null) }
        var attemptedSave by rememberSaveable { mutableStateOf(false) }
        val dniFocus = remember { FocusRequester() }
        val dniBringIntoView = remember { BringIntoViewRequester() }
        val phoneFocus = remember { FocusRequester() }
        val phoneBringIntoView = remember { BringIntoViewRequester() }
        val coroutineScope = rememberCoroutineScope()
        val context = LocalContext.current
        var pendingDocuments by rememberSaveable { mutableStateOf(emptyList<List<String>>()) }
        var pendingDocumentName by rememberSaveable { mutableStateOf("") }
        val xlsxLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")) { uri ->
            if (uri != null) coroutineScope.launch {
                try { withContext(kotlinx.coroutines.Dispatchers.IO) { context.contentResolver.openOutputStream(uri)?.use { it.write(movementWorkbook(exportRows)) } ?: error("No se pudo abrir el archivo de destino.") } }
                catch (_: Exception) { exportError = "No se pudo exportar el archivo XLSX." }
            }
        }
        val zipLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
            if (uri != null) coroutineScope.launch {
                try { withContext(kotlinx.coroutines.Dispatchers.IO) { context.contentResolver.openOutputStream(uri)?.use { it.write(movementArchive(exportRows, exportAttachments)) } ?: error("No se pudo abrir el archivo de destino.") } }
                catch (_: Exception) { exportError = "No se pudo crear el ZIP de movimientos y justificantes." }
            }
        }
        val documentPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                coroutineScope.launch {
                    when (val check = checkDocument(context, uri)) {
                        is PdfCheck.Invalid -> error = check.reason
                        is PdfCheck.Valid -> if (pendingDocuments.none { it[0] == uri.toString() }) {
                            try { context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) { }
                            pendingDocuments = pendingDocuments + listOf(listOf(uri.toString(), check.fileName, pendingDocumentName.trim(), check.mimeType))
                            pendingDocumentName = ""
                        } else error = "Ese archivo ya está en la lista."
                    }
                }
            }
        }
        val scrollState = rememberScrollState()
        val saving by vm.saving.collectAsStateWithLifecycle()
        val saveError by vm.saveError.collectAsStateWithLifecycle()
        LaunchedEffect(kind) { vm.saveError.value = null }
        val titleText = when (kind) {
            "employee-new" -> "Alta de empleado"
            "employee-edit" -> "Editar empleado"
            "project-new" -> if (type == "SERVICIO") "Nuevo servicio" else "Nuevo proyecto"
            "movement" -> when { showMovementList -> "Movimientos"; editingMovement != null -> "Editar movimiento"; else -> "Registrar ingreso o gasto" }
            else -> "Parte diario"
        }
        fun resetEntryDraft() {
            pendingDocuments.forEach { item ->
                runCatching { context.contentResolver.releasePersistableUriPermission(Uri.parse(item[0]), android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            }
            pendingDocuments = emptyList()
            pendingDocumentName = ""
            title = ""; surname = ""; trade = ""; type = if (kind == "project-new") "SERVICIO" else "COMPLETO"
            dni = ""; socialSecurity = ""; ssnField = TextFieldValue("")
            residence = ""; address = ""; salary = ""; email = ""
            phoneRegion = InternationalPhones.restore("").region; phone = ""
            client = ""; location = ""; locationLatitude = null; locationLongitude = null
            date = LocalDate.now().toString(); endDate = ""; amount = ""; rate = "0"
            income = initialIncome ?: false; movementCategory = "OTRO"; customMovementCategory = ""
            projectId = initialProjectId; periodType = "OPERACION"; periodEnd = ""; movementNotes = ""
            employeeId = null; error = null; attemptedSave = false; vm.saveError.value = null
        }
        fun leaveForm() {
            if (kind != "movement" && editingEmployee != null) {
                onBack()
                return
            }
            if (kind == "movement" && initialMovementList) {
                if (showMovementList) {
                    onEditMovement(null)
                    onBack()
                } else {
                    resetEntryDraft()
                    onEditMovement(null)
                    showMovementList = true
                }
                return
            }
            resetEntryDraft()
            if (kind == "movement") onEditMovement(null)
            onBack()
        }
        fun finishBasicEntry() {
            if (editingEmployee == null) resetEntryDraft()
            onBack()
        }
        BackHandler { if (!saving) leaveForm() }
        Column(Modifier.fillMaxSize().imePadding().verticalScroll(scrollState).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                TextButton(onClick = { if (!saving) leaveForm() }, enabled = !saving) { Text("Volver") }
                if (BuildConfig.DEBUG || BuildConfig.QUICK_REGISTRATION_ENABLED) IconButton(onClick = onQuickRegistration, enabled = !saving) {
                    ComputerOutlineIcon(tint = MaterialTheme.colorScheme.onSurface, description = "Registro rápido desde ordenador")
                }
            }
            Text(titleText, style = MaterialTheme.typography.headlineMedium)
            if (kind == "movement" && !showMovementList) TextButton(onClick = { showMovementList = true }) {
                Text("Ver movimientos registrados")
            }
            if (kind != "movement" || !showMovementList) {
            if (state.loading) CircularProgressIndicator()
            state.error?.let { Text(it, color = MaterialTheme.colorScheme.error); Button(onClick = vm::retry) { Text("Reintentar") } }
            if (kind == "employee-new" || kind == "employee-edit") {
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
                SavedCatalogTextField(
                    label = "Oficio *", value = trade, onChange = { trade = it }, enabled = !saving,
                    classification = "Clasificación · oficio",
                    options = state.employees.map { it.oficio } + state.subcontractors.map { it.oficio }
                )
                ChoiceField("Jornada", if (type == "FIJO") "COMPLETO" else type, listOf("COMPLETO", "PARCIAL"), !saving) { type = it }
                Text(if (type == "PARCIAL") "Jornada parcial: horario reducido. Registra las horas realizadas desde Parte diario." else "Jornada completa. Registra las horas realizadas desde Parte diario.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                InternationalPhoneField(phoneRegion, phone, { phoneRegion = it.region; phone = it.number }, !saving, attemptedSave,
                    Modifier.focusRequester(phoneFocus).bringIntoViewRequester(phoneBringIntoView))
                EntryField("Correo electrónico (opcional)", email, { email = it }, !saving)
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
                Text("Adjunta PDF, DOC, DOCX, XLS o XLSX. Las imágenes se gestionan desde Fotografías.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                EntryField("Descripción del documento (opcional)", pendingDocumentName, { pendingDocumentName = it }, !saving)
                OutlinedButton(enabled = !saving && storage != null, onClick = { documentPicker.launch(arrayOf("application/pdf", "application/msword",
                    "application/vnd.openxmlformats-officedocument.wordprocessingml.document", "application/vnd.ms-excel",
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "application/octet-stream")) }) { Text("Seleccionar documento") }
                pendingDocuments.forEach { item ->
                    val uri = item[0]
                    val name = item[1]
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Text("$name${item[2].takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()}", Modifier.weight(1f))
                        TextButton(enabled = !saving, onClick = {
                            runCatching { context.contentResolver.releasePersistableUriPermission(Uri.parse(uri), android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                            pendingDocuments = pendingDocuments.filterNot { it[0] == uri }
                        }) { Text("Quitar") }
                    }
                }
            } else if (kind == "project-new") {
                ClassificationSurface("Clasificación · tipo") {
                    ChoiceField("Tipo", type, listOf("SERVICIO", "PROYECTO"), !saving) { type = it }
                }
                Text(if (type == "SERVICIO") "Servicio: actividad o trabajo concreto que realiza la empresa, como limpiar una peluquería cada semana." else "Proyecto: conjunto de trabajos relacionados que se desarrollan durante un periodo, como la reforma integral de un local.", color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                DateEntryField(if (type == "SERVICIO") "Fecha de inicio (AAAA-MM-DD) *" else "Fecha de inicio (AAAA-MM-DD) *", date, { date = it }, !saving, attemptedSave)
                if (type == "PROYECTO") DateEntryField("Fecha de fin prevista (opcional)", endDate, { endDate = it }, !saving, attemptedSave && endDate.isNotBlank())
            } else {
                val available = state.projects.filter { it.estado == "ACTIVO" }
                SelectionField("Servicio / proyecto", projectId, available.map { it.id to it.titulo }, !saving) { projectId = it }
                if (available.isEmpty()) Text("Primero crea un servicio o proyecto desde Inicio.", color = MaterialTheme.colorScheme.secondary)
                if (kind == "movement") {
                    Text("Registra el dinero cobrado o un gasto asociado al servicio/proyecto. El presupuesto acordado se guarda aparte y no cuenta como ingreso.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    ChoiceField("Tipo de movimiento", if (income) "Ingreso" else "Gasto", listOf("Ingreso", "Gasto"), !saving) { income = it == "Ingreso" }
                    EntryField("Concepto *", title, { title = it }, !saving)
                    EntryField("Importe en euros *", amount, { amount = it }, !saving)
                    if (income == true) {
                        ChoiceField("Periodo del cobro", periodLabel(periodType), listOf("Una operación", "Día", "Semana", "Mes", "Periodo personalizado"), !saving) {
                            periodType = when (it) { "Día" -> "DIARIO"; "Semana" -> "SEMANAL"; "Mes" -> "MENSUAL"; "Periodo personalizado" -> "PERSONALIZADO"; else -> "OPERACION" }
                            periodEnd = ""
                        }
                        Text("Cada ingreso se registra una sola vez. No se generan cobros futuros automáticamente.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (periodType == "PERSONALIZADO") DateEntryField("Fin del periodo (AAAA-MM-DD) *", periodEnd, { periodEnd = it }, !saving, attemptedSave)
                    } else if (income == false) {
                        val existingCategories = remember(state.movements) { movementCategories(state.movements) }
                        ChoiceField("Categoría", movementCategory,
                            (existingCategories + "Nueva categoría…").distinct(), !saving) {
                            movementCategory = it
                            if (it != "Nueva categoría…") customMovementCategory = ""
                        }
                        if (movementCategory == "Nueva categoría…") EntryField("Nueva categoría *", customMovementCategory,
                            { customMovementCategory = it }, !saving)
                    }
                    DateEntryField(if (income == true) "Fecha del cobro / inicio del periodo (AAAA-MM-DD) *" else "Fecha (AAAA-MM-DD) *", date, { date = it }, !saving, attemptedSave)
                    OutlinedTextField(movementNotes, { movementNotes = it }, label = { Text("Notas (opcional)") }, minLines = 2, enabled = !saving, modifier = Modifier.fillMaxWidth())
                    Text(if (income == true) "Justificante del ingreso (opcional)" else "Justificante del gasto (opcional)", style = MaterialTheme.typography.labelLarge)
                    if (pendingDocuments.isNotEmpty()) pendingDocuments.forEach { item ->
                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Text(item[1], Modifier.weight(1f), maxLines = 1)
                            TextButton(enabled = !saving, onClick = {
                                runCatching { context.contentResolver.releasePersistableUriPermission(Uri.parse(item[0]), android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                                pendingDocuments = pendingDocuments.filterNot { it[0] == item[0] }
                            }) { Text("Quitar") }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(enabled = !saving && storage != null, onClick = {
                            pendingDocumentName = ""
                            documentPicker.launch(arrayOf("application/pdf", "application/msword",
                                "application/vnd.openxmlformats-officedocument.wordprocessingml.document", "application/vnd.ms-excel",
                                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "application/octet-stream"))
                        }) { Text("Adjuntar justificante") }
                    }
                } else {
                    DateEntryField("Fecha (AAAA-MM-DD) *", date, { date = it }, !saving, attemptedSave)
                    SelectionField("Empleado", employeeId, state.employees.filter { it.activo }.map { it.id to "${it.nombre} ${it.apellidos}" }, !saving) { employeeId = it }
                    if (state.employees.isEmpty()) Text("Primero da de alta un empleado desde Inicio.", color = MaterialTheme.colorScheme.secondary)
                    EntryField("Horas trabajadas *", amount, { amount = it }, !saving)
                    EntryField("Coste por hora en euros (0 si no se conoce)", rate, { rate = it }, !saving)
                }
            }
            (error ?: saveError)?.let { Text(it, color = MaterialTheme.colorScheme.error) }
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
                                if (editingEmployee != null && value == editingEmployee && pendingDocuments.isEmpty()) onBack()
                                else vm.save({
                                        val employeeId = if (editingEmployee == null) addEmployee(value) else { updateEmployee(value); editingEmployee.id.toLong() }
                                        pendingDocuments.forEach { item ->
                                            val uriText = item[0]
                                            val fileName = item[1]
                                            val uri = Uri.parse(uriText)
                                            val stored = requireNotNull(storage).importUri(uri, "empleado")
                                            addAttachment(HomeAttachment(ownerKind = "EMPLEADO", ownerId = employeeId, type = "DOCUMENTO",
                                                category = "LABORAL", name = fileName, description = item[2],
                                                path = stored.path, mimeType = item[3], createdAt = LocalDate.now().toString()))
                                            runCatching { context.contentResolver.releasePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                                        }
                                    }, ::finishBasicEntry)
                            }
                        }
                        "project-new" -> {
                            if (title.isBlank() || location.isBlank()) error = "Completa el nombre y la ubicación."
                            else if (!validDate(date) || (endDate.isNotBlank() && (!validDate(endDate) || endDate < date))) error = "Revisa las fechas; el fin no puede ser anterior al inicio."
                            else vm.save({ addProject(UnidadTrabajoEntity(titulo = title.trim(), tipo = type,
                                clienteNombre = if (type == "PROYECTO") client.trim() else "", direccionUbicacion = location.trim(), fechaInicio = date,
                                fechaFin = if (type == "PROYECTO") endDate.ifBlank { null } else null,
                                latitud = locationLatitude, longitud = locationLongitude)) }, ::finishBasicEntry)
                        }
                        else -> {
                            val p = projectId
                            val e = employeeId
                            val numeric = positiveNumber(amount)
                            val cents = moneyCents(amount)
                            val hourly = rate.replace(',', '.').toDoubleOrNull()
                            if (p == null || state.projects.none { it.id == p && it.estado == "ACTIVO" }) error = "Selecciona un servicio o proyecto activo."
                            else if (!validDate(date)) error = "Introduce una fecha válida con formato AAAA-MM-DD."
                            else if (kind == "movement") {
                                val isIncome = income == true
                                val range = if (isIncome) periodRange(periodType, date, periodEnd) else date to date
                                if (title.isBlank() || cents == null) error = "Indica el concepto y un importe positivo con un máximo de dos decimales."
                                else if (!validDate(date) || range == null || !validDate(range.second) || range.second < range.first) error = "Revisa las fechas del movimiento y del periodo."
                                else if (hasOverlappingIncome(state.movements, p, isIncome, periodType, range.first, range.second, editingMovement?.id)) error = "Este periodo se solapa con otro ingreso registrado. Revisa los movimientos del servicio para evitar duplicados."
                else if (!isIncome && (if (movementCategory == "Nueva categoría…") customMovementCategory.trim() else movementCategory).isBlank()) error = "Indica una categoría para el gasto."
                                else {
                                    val movement = HomeMovement(id = editingMovement?.id ?: 0, projectId = p, concept = title.trim(), amountCents = cents,
                                        income = isIncome, date = if (isIncome && periodType != "OPERACION") range.second else date,
                                        category = if (isIncome) "INGRESO" else if (movementCategory == "Nueva categoría…") customMovementCategory.trim() else movementCategory,
                                        periodType = if (isIncome) periodType else "OPERACION",
                                        periodStart = if (isIncome && periodType != "OPERACION") range.first else null,
                                        periodEnd = if (isIncome && periodType != "OPERACION") range.second else null, notes = movementNotes.trim())
                                    if (movement == editingMovement && pendingDocuments.isEmpty()) {
                                        onEditMovement(null)
                                        showMovementList = true
                                    }
                                    else vm.save({
                                        val attachmentStorage = storage
                                        val receipts = mutableListOf<HomeAttachment>()
                                        try {
                                            pendingDocuments.forEach { item ->
                                                val stored = requireNotNull(attachmentStorage) { "No hay almacenamiento disponible para el justificante." }
                                                    .importUri(Uri.parse(item[0]), "justificante_movimiento")
                                                receipts += HomeAttachment(ownerKind = "MOVIMIENTO", ownerId = movement.id,
                                                    type = "DOCUMENTO", category = "FACTURA", name = item[1],
                                                    description = item[2], path = stored.path, mimeType = item[3], createdAt = LocalDate.now().toString())
                                            }
                                            if (editingMovement == null) addMovementWithReceipts(movement, receipts)
                                            else updateMovementWithReceipts(movement, receipts)
                                        } catch (e: Exception) {
                                            receipts.forEach { attachmentStorage?.delete(it.path) }
                                            throw e
                                        }
                                    }) {
                                        pendingDocuments.forEach { item -> runCatching { context.contentResolver.releasePersistableUriPermission(Uri.parse(item[0]), android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) } }
                                        pendingDocuments = emptyList()
                                        resetEntryDraft()
                                        onEditMovement(null)
                                        showMovementList = true
                                        Toast.makeText(context, "Movimiento guardado", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            } else if (e == null || state.employees.none { it.id == e && it.activo }) error = "Selecciona un empleado activo."
                            else if (numeric == null || numeric > 24 || hourly == null || !hourly.isFinite() || hourly < 0 || hourly > 1_000_000) error = "Las horas deben estar entre 0 y 24 y el coste por hora no puede ser negativo."
                            else if (date > LocalDate.now().toString()) error = "No se pueden registrar horas trabajadas en una fecha futura."
                            else if (state.hours.filter { it.empleadoId == e && it.fecha == date }.sumOf { it.horasTrabajadas } + numeric > 24) error = "Este empleado superaría las 24 horas registradas en el día."
                            else vm.save({ addHours(RegistroHorasEntity(unidadTrabajoId = p, empleadoId = e, fecha = date, horasTrabajadas = numeric, costeHoraAplicado = hourly)) }, ::finishBasicEntry)
                        }
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text(if (saving) "Guardando…" else "Guardar") }
            }
            if (kind == "movement" && showMovementList) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween) {
                    Spacer(Modifier.weight(1f))
                    OutlinedButton(onClick = {
                        onEditMovement(null)
                        showMovementList = false
                        resetEntryDraft()
                    }) { Text("Nuevo movimiento") }
                }
                (error ?: saveError)?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                OutlinedTextField(movementQuery, { movementQuery = it }, label = { Text("Buscar concepto o nota") },
                    singleLine = true, modifier = Modifier.fillMaxWidth())
                Text("Filtros", style = MaterialTheme.typography.labelLarge)
                ChoiceField("Tipo", movementKindFilter, listOf("Todos", "Ingresos", "Gastos"), true) { movementKindFilter = it }
                val categoryFilters = remember(state.movements) { listOf("Todas") + movementCategories(state.movements) }
                ChoiceField("Categoría", movementCategoryFilter, categoryFilters, true) { movementCategoryFilter = it }
                DateEntryField("Desde (AAAA-MM-DD)", movementFromDate, { movementFromDate = it }, true)
                DateEntryField("Hasta (AAAA-MM-DD)", movementToDate, { movementToDate = it }, true)
                SelectionField("Servicio o proyecto", movementProjectFilter,
                    state.projects.map { it.id to "${it.titulo} · ${if (it.tipo == "PROYECTO") "Proyecto" else "Servicio"}" }, true) { movementProjectFilter = it }
                if (movementProjectFilter != null) TextButton(onClick = { movementProjectFilter = null }) { Text("Todos los servicios y proyectos") }
                val visibleMovements = remember(state.movements, movementQuery, movementKindFilter, movementCategoryFilter,
                    movementFromDate, movementToDate, movementProjectFilter) {
                    filterMovements(state.movements, movementQuery, movementKindFilter, movementCategoryFilter,
                        movementFromDate, movementToDate, movementProjectFilter)
                }
                val activeMovementFilterCount = listOf(
                    movementQuery.isNotBlank(), movementKindFilter != "Todos", movementCategoryFilter != "Todas",
                    movementFromDate.isNotBlank(), movementToDate.isNotBlank(), movementProjectFilter != null
                ).count { it }
                Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("${visibleMovements.size} movimientos${if (activeMovementFilterCount > 0) " · $activeMovementFilterCount filtros activos" else ""}",
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (activeMovementFilterCount > 0) TextButton(onClick = {
                        movementQuery = ""; movementKindFilter = "Todos"; movementCategoryFilter = "Todas"
                        movementFromDate = ""; movementToDate = ""; movementProjectFilter = null
                    }) { Text("Restablecer") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(enabled = visibleMovements.isNotEmpty(), onClick = {
                        exportError = null
                        exportRows = visibleMovements.map { movement -> MovementExportRow(movement,
                            state.projects.firstOrNull { it.id == movement.projectId }?.titulo.orEmpty()) }
                        xlsxLauncher.launch("movimientos_${LocalDate.now()}.xlsx")
                    }) { Text("Exportar XLSX") }
                    OutlinedButton(enabled = visibleMovements.isNotEmpty(), onClick = {
                        exportError = null
                        exportRows = visibleMovements.map { movement -> MovementExportRow(movement,
                            state.projects.firstOrNull { it.id == movement.projectId }?.titulo.orEmpty()) }
                        val selectedIds = visibleMovements.mapTo(mutableSetOf()) { it.id }
                        exportAttachments = state.attachments.filter { it.ownerKind == "MOVIMIENTO" && it.ownerId in selectedIds && it.type == "DOCUMENTO" }
                        zipLauncher.launch("movimientos_y_justificantes_${LocalDate.now()}.zip")
                    }) { Text("Exportar ZIP") }
                }
                exportError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (visibleMovements.isEmpty()) Text("No hay movimientos que coincidan. Ajusta o limpia los filtros.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                visibleMovements.forEach { movement ->
                    val projectTitle = state.projects.firstOrNull { it.id == movement.projectId }?.titulo.orEmpty()
                    Card(Modifier.fillMaxWidth().clickable { selectedMovementId = movement.id }) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(movement.concept, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                                Text("${movement.date} · ${if (movement.income) "Ingreso" else "Gasto · ${movement.category}"}",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                if (projectTitle.isNotBlank()) Text(projectTitle, style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                            }
                            Text(formatMovementAmount(movement.amountCents, movement.income), style = MaterialTheme.typography.titleSmall,
                                color = if (movement.income) Color(0xFF218C5B) else Color(0xFFC43D4D), maxLines = 1)
                            Box {
                                IconButton(onClick = { movementMenuId = movement.id }) {
                                    Icon(Icons.Default.MoreVert, contentDescription = "Acciones del movimiento")
                                }
                                DropdownMenu(expanded = movementMenuId == movement.id, onDismissRequest = { movementMenuId = null }) {
                                    DropdownMenuItem(text = { Text("Editar") }, onClick = {
                                        movementMenuId = null; onEditMovement(movement.id); showMovementList = false
                                    })
                                    DropdownMenuItem(text = { Text("Eliminar") }, onClick = {
                                        movementMenuId = null; deleteMovementId = movement.id
                                    })
                                }
                            }
                        }
                    }
                }
                val selectedMovement = state.movements.firstOrNull { it.id == selectedMovementId }
                if (selectedMovement != null) {
                    val selectedProject = state.projects.firstOrNull { it.id == selectedMovement.projectId }
                    val selectedReceipts = state.attachments.filter { it.ownerKind == "MOVIMIENTO" && it.ownerId == selectedMovement.id && it.type == "DOCUMENTO" }
                    AlertDialog(onDismissRequest = { selectedMovementId = null },
                        title = { Text(if (selectedMovement.income) "Detalle del ingreso" else "Detalle del gasto") },
                        text = { Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(selectedMovement.concept)
                            Text("${selectedMovement.date} · ${formatMovementAmount(selectedMovement.amountCents, selectedMovement.income)}")
                            if (!selectedMovement.income) Text("Categoría: ${selectedMovement.category}")
                            selectedProject?.let { Text("${if (it.tipo == "PROYECTO") "Proyecto" else "Servicio"}: ${it.titulo}") }
                            if (selectedMovement.notes.isNotBlank()) Text(selectedMovement.notes)
                            selectedReceipts.forEach { receipt -> TextButton(onClick = { onOpenAttachment(receipt) }) {
                                Text("Abrir justificante · ${receipt.name}")
                            } }
                        } },
                        confirmButton = { TextButton(onClick = {
                            selectedMovementId = null; onEditMovement(selectedMovement.id); showMovementList = false
                        }) { Text("Editar") } },
                        dismissButton = { Row {
                            TextButton(onClick = { selectedMovementId = null }) { Text("Cerrar") }
                            TextButton(onClick = { selectedMovementId = null; deleteMovementId = selectedMovement.id }) { Text("Eliminar") }
                        } })
                }
                if (deleteMovementId != null) AlertDialog(onDismissRequest = { deleteMovementId = null },
                    title = { Text("Eliminar movimiento") },
                    text = { Text("Esta acción quitará el movimiento y sus justificantes. No se puede deshacer.") },
                    confirmButton = { TextButton(enabled = !saving, onClick = {
                        val id = deleteMovementId ?: return@TextButton
                        val receiptPaths = state.attachments.filter { it.ownerKind == "MOVIMIENTO" && it.ownerId == id }.map { it.path }
                        vm.save({ deleteMovementAndReceipts(id) }) {
                            receiptPaths.forEach { path -> coroutineScope.launch { storage?.delete(path) } }
                            deleteMovementId = null; onEditMovement(null); showMovementList = true
                            Toast.makeText(context, "Movimiento eliminado", Toast.LENGTH_SHORT).show()
                        }
                    }) { Text("Eliminar") } },
                    dismissButton = { TextButton(onClick = { deleteMovementId = null }) { Text("Cancelar") } })
            } else if (kind == "daily") {
                Text("Últimos partes", style = MaterialTheme.typography.titleMedium)
                state.hours.take(20).forEach { hours ->
                    val employee = state.employees.firstOrNull { it.id == hours.empleadoId }
                    val project = state.projects.firstOrNull { it.id == hours.unidadTrabajoId }
                    Text("${hours.fecha} · ${employee?.nombre.orEmpty()} · ${project?.titulo.orEmpty()} · ${hours.horasTrabajadas} h")
                }
            }
        }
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

/** Editable catalog field: existing local values are searchable and new values remain allowed. */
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
