package com.example.gestorempresa.ui.quickregistration

import android.content.Intent
import android.content.ActivityNotFoundException
import com.example.gestorempresa.BuildConfig
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.gestorempresa.data.local.HomeDatabase
import com.example.gestorempresa.data.local.entities.ProveedorEntity
import com.example.gestorempresa.domain.phone.InternationalPhones
import com.example.gestorempresa.domain.phone.PhoneInput
import com.example.gestorempresa.domain.quickregistration.QuickRegistrationPhase
import com.example.gestorempresa.domain.quickregistration.QuickRegistrationState
import com.example.gestorempresa.domain.quickregistration.QuickRegistrationKind
import com.example.gestorempresa.domain.quickregistration.QuickRegistrationSubmission
import com.example.gestorempresa.ui.home.ClassificationSurface
import com.example.gestorempresa.ui.home.ChoiceField
import com.example.gestorempresa.ui.home.InternationalPhoneField
import com.example.gestorempresa.ui.home.SavedCatalogTextField
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

@Composable
fun QuickRegistrationScreen(onBack: () -> Unit, homeDatabase: HomeDatabase, companyUid: String?,
                            sourceKind: QuickRegistrationKind? = null, viewModel: QuickRegistrationViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbar = remember { SnackbarHostState() }
    val homeDao = remember(homeDatabase) { homeDatabase.homeDao() }
    val suppliers by remember(homeDao) { homeDao.suppliers() }.collectAsStateWithLifecycle(initialValue = emptyList())
    val employees by remember(homeDao) { homeDao.employees() }.collectAsStateWithLifecycle(initialValue = emptyList())
    val subcontractors by remember(homeDao) { homeDao.subcontractors() }.collectAsStateWithLifecycle(initialValue = emptyList())
    val materials by remember(homeDao) { homeDao.materials() }.collectAsStateWithLifecycle(initialValue = emptyList())
    val savedTrades = remember(employees, subcontractors) { employees.map { it.oficio } + subcontractors.map { it.oficio } }
    val savedUnits = remember(materials) { materials.map { it.unidadMedida } }
    var reviewItem by remember { mutableStateOf<QuickRegistrationSubmission?>(null) }
    var rejectItem by remember { mutableStateOf<QuickRegistrationSubmission?>(null) }
    DisposableEffect(viewModel, companyUid, lifecycleOwner) {
        viewModel.setAuthorizedCompanyUid(companyUid)
        val lifecycle = lifecycleOwner.lifecycle
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> viewModel.startObserving()
                Lifecycle.Event.ON_STOP -> viewModel.stopObserving()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) viewModel.startObserving()
        onDispose {
            lifecycle.removeObserver(observer)
            viewModel.stopObserving()
        }
    }
    LaunchedEffect(viewModel) { viewModel.events.collect { snackbar.showSnackbar(it) } }
    var duration by rememberSaveable { mutableIntStateOf(120) }
    var showManualInvitationCode by rememberSaveable(state.invitationId) { mutableStateOf(false) }
    var showLimits by rememberSaveable { mutableStateOf(false) }
    var expirySnackbarShownFor by rememberSaveable { mutableStateOf<String?>(null) }
    var clock by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(state.phase, state.invitationExpiresAtMillis, state.sessionExpiresAtMillis) {
        while (true) { clock = System.currentTimeMillis(); delay(1_000) }
    }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val displayPhase = when {
        state.phase == QuickRegistrationPhase.INVITATION_READY && state.invitationExpiresAtMillis?.let { it <= clock } == true -> QuickRegistrationPhase.EXPIRED
        state.phase == QuickRegistrationPhase.ACTIVE && state.sessionExpiresAtMillis?.let { it <= clock } == true -> QuickRegistrationPhase.EXPIRED
        else -> state.phase
    }
    LaunchedEffect(displayPhase, state.invitationExpiresAtMillis, state.sessionExpiresAtMillis) {
        if (displayPhase == QuickRegistrationPhase.EXPIRED) {
            val sessionExpired = state.sessionExpiresAtMillis != null
            val eventKey = "${if (sessionExpired) "session" else "invitation"}:${state.invitationId}:${if (sessionExpired) state.sessionExpiresAtMillis else state.invitationExpiresAtMillis}"
            if (expirySnackbarShownFor != eventKey) {
                expirySnackbarShownFor = eventKey
                snackbar.showSnackbar(if (sessionExpired) "La sesión ha caducado." else "La invitación ha caducado.")
            }
        }

    }
    Scaffold(snackbarHost = { SnackbarHost(snackbar) }, contentWindowInsets = WindowInsets(0)) { scaffoldPadding ->
    Column(Modifier.fillMaxSize().padding(scaffoldPadding).verticalScroll(rememberScrollState()).padding(start = 20.dp, top = 20.dp, end = 20.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        TextButton(onClick = onBack, enabled = !state.busy) { Text("Volver") }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ComputerOutlineIcon(Modifier.size(28.dp), tint = MaterialTheme.colorScheme.primary)
            Text("Registro rápido desde ordenador", style = MaterialTheme.typography.headlineSmall)
        }
        Text("Vincula un ordenador durante un tiempo limitado y registra datos básicos de tu empresa. Solo tendrás que confirmar la vinculación desde Android.",
            color = MaterialTheme.colorScheme.onSurfaceVariant)

        state.message?.let { message ->
            Text(message, color = if (state.phase == QuickRegistrationPhase.ERROR || state.phase == QuickRegistrationPhase.OFFLINE) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (!viewModel.enabled) {
            Text(if (BuildConfig.DEBUG)
                "La vinculación está desactivada en esta compilación. Para probarla, inicia Auth y Firestore Emulator Suite y ejecuta la variante debug con el host configurado."
            else "La vinculación no está habilitada en esta compilación. Genera la variante Release con la URL HTTPS de Hosting y la opción de Registro rápido activada.",
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else if (companyUid == null) {
            Text("Esta empresa no tiene una cuenta sincronizada coincidente. No se mostrarán ni se importarán registros de otra empresa.",
                color = MaterialTheme.colorScheme.error)
        } else {
            when (displayPhase) {
                QuickRegistrationPhase.EMPTY, QuickRegistrationPhase.DISABLED, QuickRegistrationPhase.ERROR, QuickRegistrationPhase.OFFLINE -> {
                    if (displayPhase == QuickRegistrationPhase.ERROR || displayPhase == QuickRegistrationPhase.OFFLINE) {
                        OutlinedButton(onClick = viewModel::retryObservation, enabled = !state.busy) { Text("Reintentar conexión") }
                    }
                    Text("Duración del acceso", style = MaterialTheme.typography.titleMedium)
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        listOf(30, 60, 120).forEachIndexed { index, minutes ->
                            SegmentedButton(selected = duration == minutes, onClick = { duration = minutes },
                                shape = SegmentedButtonDefaults.itemShape(index, 3), enabled = !state.busy) {
                                Text(if (minutes == 30) "30 min" else if (minutes == 60) "1 hora" else "2 horas")
                            }
                        }
                    }
                    Text("La invitación caduca en 5 minutos y solo se puede usar una vez. La sesión requiere confirmación aquí y permite hasta 200 registros.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Button(onClick = { viewModel.create(duration) }, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) {
                        if (state.busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        else Text("Generar acceso")
                    }
                }
                QuickRegistrationPhase.INVITATION_READY -> {
                    StatusLine("Invitación disponible", "Caduca en ${invitationRemaining(state.invitationExpiresAtMillis, clock)}")
                    state.invitationId?.let { invitationId ->
                        TextButton(onClick = { openQuickRegistrationWeb(context, invitationId) }) { Text("Abrir invitación en navegador") }
                        RegistrationInvitationActions(
                            adminEmail = viewModel.authenticatedAdminEmail,
                            onShare = {
                                runCatching {
                                    context.startActivity(Intent.createChooser(
                                        QuickRegistrationSharing.shareIntent(invitationId), "Compartir invitación"))
                                }.onFailure { error -> scope.launch { snackbar.showSnackbar(
                                    if (error is ActivityNotFoundException) "No hay aplicaciones disponibles para compartir la invitación."
                                    else "No se pudo abrir el menú para compartir.") } }
                            },
                            onCopy = {
                                val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                clipboard.setPrimaryClip(android.content.ClipData.newPlainText(
                                    "Invitación de Registro rápido", QuickRegistrationSharing.invitationUrl(invitationId)))
                                viewModel.copiedLink()
                            },
                            onEmail = {
                                val email = viewModel.authenticatedAdminEmail
                                if (email.isNullOrBlank()) {
                                    scope.launch { snackbar.showSnackbar("La cuenta administradora autenticada no tiene un correo electrónico disponible.") }
                                } else {
                                    runCatching { context.startActivity(QuickRegistrationSharing.emailIntent(email, invitationId)) }
                                        .onFailure { error -> scope.launch { snackbar.showSnackbar(
                                            if (error is ActivityNotFoundException) "No hay una aplicación de correo compatible instalada."
                                            else "No se pudo abrir el borrador de invitación.") } }
                                }
                            }
                        )
                        TextButton(onClick = { showManualInvitationCode = !showManualInvitationCode }, enabled = !state.busy) {
                            Text(if (showManualInvitationCode) "Ocultar código manual" else "Tengo un código")
                        }
                        if (showManualInvitationCode) AccessToken(invitationId, viewModel::copiedCode)
                    }
                    DestructiveButton(onClick = { viewModel.reject(state.invitationId.orEmpty()) }, enabled = !state.busy) { Text("Cancelar invitación") }
                    Text("El enlace contiene una invitación temporal de un solo uso. Solo la persona prevista debe abrirlo.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                }
                QuickRegistrationPhase.REQUEST_RECEIVED -> {
                    StatusLine("Solicitud recibida", "Duración solicitada: ${durationLabel(state.durationMinutes)} · Límite: 200 registros")
                    Text("Confirma solo si acabas de abrir el enlace en el ordenador que quieres vincular.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    state.invitationId?.takeLast(4)?.let { suffix ->
                        Text("Referencia informativa: el código termina en $suffix. No identifica por sí sola el ordenador.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text("Confirma únicamente si eres tú quien está intentando vincular un ordenador.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Button(onClick = { viewModel.confirm(state.invitationId.orEmpty()) }, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) { Text("Confirmar vinculación") }
                    DestructiveButton(onClick = { viewModel.reject(state.invitationId.orEmpty()) }, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) { Text("Rechazar") }
                }
                QuickRegistrationPhase.ACTIVE, QuickRegistrationPhase.LIMIT_REACHED -> {
                    val remainingCount = (200 - state.recordCount).coerceAtLeast(0)
                    StatusLine(if (state.phase == QuickRegistrationPhase.LIMIT_REACHED) "Límite alcanzado" else "Ordenador vinculado",
                        if (state.phase == QuickRegistrationPhase.LIMIT_REACHED) "Se han usado los 200 registros." else "Tiempo restante: ${sessionRemaining(state.sessionExpiresAtMillis, clock)}")
                    Text("${state.recordCount} de 200 registros", style = MaterialTheme.typography.titleMedium)
                    LinearProgressIndicator(progress = { state.recordCount / 200f }, modifier = Modifier.fillMaxWidth())
                    if (remainingCount > 0) Text("Quedan $remainingCount registros disponibles.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    DestructiveButton(onClick = { viewModel.finish(state.invitationId.orEmpty()) }, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) { Text("Finalizar sesión") }
                }
                QuickRegistrationPhase.EXPIRED, QuickRegistrationPhase.REJECTED, QuickRegistrationPhase.REVOKED, QuickRegistrationPhase.CLOSED -> {
                    val text = when (displayPhase) {
                        QuickRegistrationPhase.EXPIRED -> "El acceso ha caducado. Puedes generar una nueva invitación."
                        QuickRegistrationPhase.REJECTED -> "La solicitud fue rechazada. Puedes generar otra invitación."
                        QuickRegistrationPhase.CLOSED -> "El ordenador cerró la sesión. Puedes generar otro acceso."
                        else -> "La sesión fue finalizada o revocada. Puedes generar otro acceso."
                    }
                    Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Button(onClick = { viewModel.create(duration) }, enabled = !state.busy) { Text("Generar nuevo acceso") }
                }
            }
        }

        InboxSection(state, onReview = { reviewItem = it }, onReject = { rejectItem = it }, onRetry = viewModel::retryObservation)
        TextButton(onClick = { showLimits = !showLimits }) { Text(if (showLimits) "Ocultar funcionamiento y limitaciones" else "Funcionamiento y limitaciones") }
        if (showLimits) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Qué puedes hacer", style = MaterialTheme.typography.titleSmall)
                Text("Crear empleados, subcontratados, proveedores, materiales, servicios y proyectos.")
                Text("Qué no puedes hacer", style = MaterialTheme.typography.titleSmall)
                Text("Consultar libremente registros existentes, editarlos o eliminarlos, adjuntar fotos o documentos, importar hojas de cálculo, gestionar horarios o economía general, acceder a comunicaciones ni cambiar ajustes de seguridad. Al crear materiales solo se consultan los nombres de proveedores para poder seleccionarlos.")
                Text("Duración y límites", style = MaterialTheme.typography.titleSmall)
                Text("La invitación dura 5 minutos y se usa una sola vez. Las sesiones duran 30 minutos, 1 hora o 2 horas; permiten hasta 200 registros y solo puede haber una activa por empresa. Puedes finalizarla desde Android.")
                Text("Conexión y disponibilidad", style = MaterialTheme.typography.titleSmall)
                Text("Se necesita conexión. Si se agotan los recursos gratuitos disponibles, el servicio puede detenerse temporalmente.")
            }
        }
    }
    }
    reviewItem?.let { item ->
        ReviewSubmissionDialog(item, suppliers, savedTrades, savedUnits, state.busy, onDismiss = { if (!state.busy) reviewItem = null },
            onSave = { values -> viewModel.reviewAndSave(homeDatabase, item, values); reviewItem = null })
    }
    rejectItem?.let { item ->
        AlertDialog(onDismissRequest = { rejectItem = null }, title = { Text("Rechazar registro") },
            text = { Text("El registro de ${item.kind.label.lowercase()} se marcará como rechazado y no se añadirá a la empresa.") },
            confirmButton = { TextButton(onClick = { viewModel.rejectSubmission(item.id); rejectItem = null }, enabled = !state.busy) { Text("Rechazar") } },
            dismissButton = { TextButton(onClick = { rejectItem = null }) { Text("Cancelar") } })
    }
}

@Composable
private fun InboxSection(state: QuickRegistrationState, onReview: (QuickRegistrationSubmission) -> Unit,
                         onReject: (QuickRegistrationSubmission) -> Unit, onRetry: () -> Unit) {
    HorizontalDivider()
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Registros pendientes de revisión", style = MaterialTheme.typography.titleLarge)
        Text("Las altas del ordenador solo se incorporan a la empresa cuando las revisas y guardas.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        state.inboxError?.let { error ->
            Text(error, color = MaterialTheme.colorScheme.error)
            TextButton(onClick = onRetry) { Text("Volver a conectar") }
        }
        if (state.inboxLoading && state.inboxError == null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Text("Cargando registros pendientes…", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (!state.inboxLoading && state.pendingSubmissions.isEmpty() && state.inboxError == null) {
            Text("No hay registros pendientes.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        state.pendingSubmissions.forEach { item ->
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(item.kind.label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    Text(item.data.primaryValue(item.kind), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    item.data.entries.filter { it.key !in setOf("nombre", "nombreEmpresa", "nombreComercial", "nombreMaterial") }
                        .take(3).forEach { (key, value) -> Text("${fieldLabel(key)}: ${value?.toString().orEmpty()}", style = MaterialTheme.typography.bodySmall) }
                    Text("Pendiente", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.tertiary)
                    item.localError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { onReview(item) }, enabled = !state.busy) { Text("Revisar y guardar") }
                        TextButton(onClick = { onReject(item) }, enabled = !state.busy) { Text("Rechazar") }
                    }
                }
            }
        }
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun ReviewSubmissionDialog(item: QuickRegistrationSubmission, suppliers: List<ProveedorEntity>, savedTrades: List<String>, savedUnits: List<String>, busy: Boolean,
                                   onDismiss: () -> Unit, onSave: (Map<String, String>) -> Unit) {
    val values = remember(item.id) { mutableStateMapOf<String, String>().apply {
        item.data.forEach { (key, value) -> put(key, value?.toString().orEmpty()) }
        requiredKeys(item.kind).forEach { putIfAbsent(it, "") }
        optionalKeys(item.kind).forEach { putIfAbsent(it, "") }
    } }
    var supplierMenu by remember { mutableStateOf(false) }
    var attemptedSave by remember(item.id) { mutableStateOf(false) }
    AlertDialog(onDismissRequest = onDismiss,
        title = { Text("Revisar ${item.kind.label.lowercase()}") },
        text = {
            Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Comprueba los datos recibidos y completa los campos obligatorios antes de guardar.", style = MaterialTheme.typography.bodySmall)
                if (item.kind == QuickRegistrationKind.SERVICE || item.kind == QuickRegistrationKind.PROJECT) {
                    ClassificationSurface("Clasificación · tipo") {
                        Text(if (item.kind == QuickRegistrationKind.SERVICE) "Servicio" else "Proyecto", style = MaterialTheme.typography.bodyLarge)
                    }
                }
                values.keys.toList().forEach { key ->
                    if (key == "telefonoRegion") return@forEach
                    if (item.kind == QuickRegistrationKind.MATERIAL && key == "proveedorId") {
                        ExposedDropdownMenuBox(expanded = supplierMenu, onExpandedChange = { supplierMenu = it }) {
                            OutlinedTextField(value = suppliers.firstOrNull { it.id.toString() == values[key] }?.nombreEmpresa.orEmpty(),
                                onValueChange = {}, readOnly = true, label = { Text("Proveedor *") },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(supplierMenu) },
                                modifier = Modifier.menuAnchor().fillMaxWidth())
                            ExposedDropdownMenu(expanded = supplierMenu, onDismissRequest = { supplierMenu = false }) {
                                suppliers.forEach { supplier -> DropdownMenuItem(text = { Text(supplier.nombreEmpresa) }, onClick = {
                                    values[key] = supplier.id.toString(); supplierMenu = false
                                }) }
                            }
                        }
                        if (suppliers.isEmpty()) Text("Primero crea un proveedor en la aplicación para poder guardar este material.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    } else if (key == "oficio") {
                        SavedCatalogTextField(
                            label = fieldLabel(key) + if (key in requiredKeys(item.kind)) " *" else "",
                            value = values[key].orEmpty(), onChange = { values[key] = it }, enabled = !busy,
                            classification = "Clasificación · oficio", options = savedTrades
                        )
                    } else if (key == "unidadMedida") {
                        SavedCatalogTextField(
                            label = fieldLabel(key) + if (key in requiredKeys(item.kind)) " *" else "",
                            value = values[key].orEmpty(), onChange = { values[key] = it }, enabled = !busy,
                            classification = "Clasificación · unidad de medida", options = savedUnits
                        )
                    } else if (key == "jornada") {
                        ClassificationSurface("Clasificación · jornada") {
                            ChoiceField("Jornada", values[key].orEmpty(), listOf("COMPLETO", "PARCIAL"), !busy) { values[key] = it }
                        }
                    } else if (key == "telefono") {
                        val raw = values[key].orEmpty()
                        val fallbackRegion = values["telefonoRegion"]?.takeIf { it.length == 2 } ?: "ES"
                        val phone = if (raw.startsWith('+') || raw.startsWith("00"))
                            InternationalPhones.restore(raw, fallbackRegion)
                        else PhoneInput(fallbackRegion, raw)
                        InternationalPhoneField(
                            region = phone.region,
                            number = phone.number,
                            onChange = { changed ->
                                values[key] = changed.number
                                values["telefonoRegion"] = changed.region
                            },
                            enabled = !busy,
                            attemptedSave = attemptedSave,
                            required = key in requiredKeys(item.kind),
                            tagPrefix = "quick-review-phone-${item.id.take(8)}"
                        )
                    } else {
                        OutlinedTextField(value = values[key].orEmpty(), onValueChange = { values[key] = it },
                            label = { Text(fieldLabel(key) + if (key in requiredKeys(item.kind)) " *" else "") },
                            singleLine = true, modifier = Modifier.fillMaxWidth(),
                            keyboardOptions = KeyboardOptions(keyboardType = if (key in setOf("salarioBase", "tarifaHoraPorDefecto", "precioUnitario", "numeroSeguridadSocial")) KeyboardType.Number else KeyboardType.Text))
                    }
                }
                if (values.keys.none { it in requiredKeys(item.kind) && values[it].orEmpty().isBlank() }) {
                    Text("El formato y las relaciones se volverán a validar al guardar.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        confirmButton = { Button(onClick = { attemptedSave = true; onSave(values.toMap()) }, enabled = !busy && suppliersMatch(item, values, suppliers)) {
            if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Text("Guardar en la empresa")
        } },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancelar") } })
}

private fun requiredKeys(kind: QuickRegistrationKind): List<String> = when (kind) {
    QuickRegistrationKind.EMPLOYEE -> listOf("nombre", "apellidos", "dni", "oficio", "jornada", "telefono", "salarioBase", "lugarResidencia", "direccionPersonal")
    QuickRegistrationKind.SUBCONTRACTOR -> listOf("nombreComercial", "oficio")
    QuickRegistrationKind.SUPPLIER -> listOf("nombreEmpresa")
    QuickRegistrationKind.MATERIAL -> listOf("proveedorId", "nombreMaterial", "unidadMedida", "precioUnitario")
    QuickRegistrationKind.SERVICE, QuickRegistrationKind.PROJECT -> listOf("nombre", "ubicacion", "fechaInicio")
}

private fun optionalKeys(kind: QuickRegistrationKind): List<String> = when (kind) {
    QuickRegistrationKind.EMPLOYEE -> listOf("email", "numeroSeguridadSocial")
    QuickRegistrationKind.SUBCONTRACTOR -> listOf("personaContacto", "cifDni", "telefono", "email", "tarifaHoraPorDefecto")
    QuickRegistrationKind.SUPPLIER -> listOf("cif", "telefono", "email", "personaContacto")
    QuickRegistrationKind.SERVICE, QuickRegistrationKind.PROJECT -> listOf("cliente", "fechaFin")
    else -> emptyList()
}

private fun suppliersMatch(item: QuickRegistrationSubmission, values: Map<String, String>, suppliers: List<ProveedorEntity>) =
    item.kind != QuickRegistrationKind.MATERIAL || suppliers.any { it.id.toString() == values["proveedorId"] }

private fun Map<String, Any?>.primaryValue(kind: QuickRegistrationKind): String = when (kind) {
    QuickRegistrationKind.EMPLOYEE -> listOfNotNull(this["nombre"], this["apellidos"]).joinToString(" ")
    QuickRegistrationKind.SUBCONTRACTOR -> this["nombreComercial"]?.toString().orEmpty()
    QuickRegistrationKind.SUPPLIER -> this["nombreEmpresa"]?.toString().orEmpty()
    QuickRegistrationKind.MATERIAL -> this["nombreMaterial"]?.toString().orEmpty()
    QuickRegistrationKind.SERVICE, QuickRegistrationKind.PROJECT -> this["nombre"]?.toString().orEmpty()
}

private fun fieldLabel(key: String) = when (key) {
    "numeroSeguridadSocial" -> "Seguridad Social"; "salarioBase" -> "Salario base (€)"; "jornada" -> "Jornada"
    "nombreComercial" -> "Nombre comercial"; "nombreEmpresa" -> "Empresa"; "cifDni" -> "CIF / DNI"
    "nombreMaterial" -> "Material"; "unidadMedida" -> "Unidad"; "precioUnitario" -> "Precio unitario (€)"
    "proveedorId" -> "Proveedor"; "fechaInicio" -> "Fecha de inicio"; "fechaFin" -> "Fecha prevista de fin"
    "cliente" -> "Cliente"; "ubicacion" -> "Ubicación"; "telefono" -> "Teléfono"; "email" -> "Correo electrónico"
    "personaContacto" -> "Persona de contacto"; "tarifaHoraPorDefecto" -> "Tarifa por hora (€)"
    "lugarResidencia" -> "Lugar de residencia"; "direccionPersonal" -> "Dirección personal"
    else -> key.replaceFirstChar(Char::uppercase)
}

@Composable
private fun StatusLine(title: String, detail: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        Text(detail, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun AccessToken(id: String, onCopied: () -> Unit) {
    val context = LocalContext.current
    val clipboard = remember { context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager }
    val grouped = remember(id) { id.chunked(5).joinToString(" ") }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Código manual", style = MaterialTheme.typography.labelLarge)
        Text(grouped, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
        TextButton(onClick = {
            clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Código de acceso", id))
            onCopied()
        }) { Text("Copiar código") }
    }
}

@Composable
private fun RegistrationInvitationActions(adminEmail: String?, onShare: () -> Unit, onEmail: () -> Unit, onCopy: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Button(onClick = onShare, modifier = Modifier.fillMaxWidth()) { Text("Compartir invitación") }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onCopy, modifier = Modifier.weight(1f)) { Text("Copiar invitación") }
            OutlinedButton(onClick = onEmail, modifier = Modifier.weight(1f)) {
                Text("Enviar invitación a mi correo")
            }
        }
        Text("El correo se abrirá como borrador dirigido a la cuenta administradora. Solo se enviará cuando pulses Enviar.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (adminEmail.isNullOrBlank()) Text("La cuenta no tiene un correo disponible.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
    }
}

private fun durationLabel(minutes: Int) = when (minutes) { 30 -> "30 minutos"; 60 -> "1 hora"; else -> "2 horas" }
internal fun invitationRemaining(until: Long?, now: Long): String {
    val total = (((until ?: now) - now).coerceAtLeast(0L) + 999L) / 1_000L
    return "%02d:%02d".format(total / 60, total % 60)
}

internal fun sessionRemaining(until: Long?, now: Long): String {
    val total = (((until ?: now) - now).coerceAtLeast(0L) + 999L) / 1_000L
    return "%02d:%02d:%02d".format(total / 3600, (total % 3600) / 60, total % 60)
}

@Composable
private fun DestructiveButton(onClick: () -> Unit, enabled: Boolean, modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    val error = MaterialTheme.colorScheme.error
    OutlinedButton(onClick, modifier, enabled = enabled,
        colors = ButtonDefaults.outlinedButtonColors(contentColor = error),
        border = androidx.compose.foundation.BorderStroke(1.dp, error), content = content)
}



