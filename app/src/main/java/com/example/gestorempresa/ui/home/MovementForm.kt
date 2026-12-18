package com.example.gestorempresa.ui.home

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.gestorempresa.data.local.HomeAttachment
import com.example.gestorempresa.data.local.HomeMovement
import com.example.gestorempresa.data.local.withCollection
import com.example.gestorempresa.data.media.AttachmentStorage
import com.example.gestorempresa.data.media.PdfCheck
import com.example.gestorempresa.data.media.checkDocument
import com.example.gestorempresa.ui.advanced.forms.DateField
import com.example.gestorempresa.ui.advanced.documents.DocumentScanDialog
import com.example.gestorempresa.ui.advanced.media.PhotoSource
import com.example.gestorempresa.ui.advanced.media.rememberPhotoPicker
import com.example.gestorempresa.ui.theme.LocalTemaOscuro
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.io.File
import java.math.BigDecimal
import java.text.NumberFormat
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale

// ---------------------------------------------------------------------------------------------
// Elementos visuales compartidos por Inicio y las pantallas de movimientos.
// ---------------------------------------------------------------------------------------------

/** Verde de ingresos y rojo de gastos, con versiones legibles en el tema oscuro. */
@Composable
internal fun movementAmountColor(income: Boolean): Color = when {
    LocalTemaOscuro.current -> if (income) Color(0xFF8FD6B0) else Color(0xFFF2B8B5)
    else -> if (income) Color(0xFF1E7A4F) else Color(0xFFB3261E)
}

/** Importe en euros con signo explícito: «+45,00 €», «−45,00 €» o «0,00 €». */
internal fun formatSignedEuros(cents: Long): String {
    val currency = NumberFormat.getCurrencyInstance(Locale.forLanguageTag("es-ES")).apply {
        minimumFractionDigits = 2; maximumFractionDigits = 2
    }
    val text = currency.format(BigDecimal.valueOf(kotlin.math.abs(cents)).movePointLeft(2))
    return when { cents > 0 -> "+$text"; cents < 0 -> "−$text"; else -> text }
}

/** Importe sin signo: «45,00 €». */
internal fun formatEuros(cents: Long): String = formatSignedEuros(kotlin.math.abs(cents)).removePrefix("+")

/** Cabecera común: botón atrás, título y acciones a la derecha. */
@Composable
internal fun ScreenHeader(title: String, onBack: (() -> Unit)?, enabled: Boolean = true, actions: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 8.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) IconButton(onClick = onBack, enabled = enabled) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver")
        } else Spacer(Modifier.width(12.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).semantics { heading() })
        actions()
    }
}

/** Nombre de un servicio o proyecto para listados; los movimientos generales no tienen. */
internal fun HomeWorkspaceState.movementProjectName(projectId: Long): String =
    if (projectId == GENERAL_MOVEMENT_PROJECT_ID) "" else projects.firstOrNull { it.id == projectId }?.titulo.orEmpty()

// ---------------------------------------------------------------------------------------------
// Periodos de cobro (ya existían en el formulario anterior y se conservan como opción avanzada).
// ---------------------------------------------------------------------------------------------

internal fun movementPeriodLabel(type: String): String = when (type) {
    "DIARIO" -> "Día"; "SEMANAL" -> "Semana"; "MENSUAL" -> "Mes"; "PERSONALIZADO" -> "Periodo personalizado"; else -> "Una operación"
}

internal fun movementPeriodRange(type: String, start: String, customEnd: String): Pair<String, String>? = try {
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

/** Evita registrar dos veces el cobro de un mismo periodo de un servicio. */
internal fun overlapsRegisteredIncome(movements: List<HomeMovement>, projectId: Long, type: String,
    start: String, end: String, editingId: Long?): Boolean {
    if (projectId == GENERAL_MOVEMENT_PROJECT_ID) return false
    val isSummary = type != "OPERACION"
    return movements.asSequence().filter { it.income && it.projectId == projectId && it.id != editingId }.any { existing ->
        val existingSummary = existing.periodType != "OPERACION"
        (isSummary || existingSummary) && start <= (existing.periodEnd ?: existing.date) && (existing.periodStart ?: existing.date) <= end
    }
}

// ---------------------------------------------------------------------------------------------
// Formulario para registrar o editar un movimiento.
// ---------------------------------------------------------------------------------------------

/** Justificante elegido que todavía no se ha guardado. source: CAMARA (archivo temporal) o URI. */
private data class PendingReceipt(val source: String, val value: String, val name: String, val mime: String) {
    fun toList() = listOf(source, value, name, mime)
    val isImage get() = mime.startsWith("image/")
    companion object { fun from(list: List<String>) = PendingReceipt(list[0], list[1], list[2], list[3]) }
}

private fun displayName(context: Context, uri: Uri, fallback: String): String = runCatching {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0) else null
    }
}.getOrNull()?.substringBeforeLast('.')?.takeIf(String::isNotBlank) ?: fallback

private fun releaseReceipts(context: Context, receipts: List<PendingReceipt>, deleteCameraFiles: Boolean) = receipts.forEach { item ->
    if (item.source == "GENERADO" || item.source == "CAMARA") { if (deleteCameraFiles) File(item.value).delete() }
    else runCatching { context.contentResolver.releasePersistableUriPermission(Uri.parse(item.value), Intent.FLAG_GRANT_READ_URI_PERMISSION) }
}

/**
 * Formulario de Movimientos: tipo, importe, concepto, fecha, servicio/proyecto (opcional), categoría y
 * justificantes. Se usa tanto para crear como para editar ([editing] con los datos cargados).
 * El guardado es una sola transacción y el botón se bloquea mientras dura, así que no se duplican registros.
 */
@Composable
fun MovementFormScreen(
    vm: HomeWorkspaceViewModel,
    state: HomeWorkspaceState,
    storage: AttachmentStorage,
    categoryStore: MovementCategoryStore,
    editing: HomeMovement?,
    initialProjectId: Long? = null,
    initialIncome: Boolean? = null,
    onOpenAttachment: (HomeAttachment) -> Unit,
    onSaved: (Long) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val saving by vm.saving.collectAsStateWithLifecycle()
    val saveError by vm.saveError.collectAsStateWithLifecycle()
    val saveConflict by vm.saveConflict.collectAsStateWithLifecycle()
    val savedExpenseCategories by categoryStore.categories(false).collectAsStateWithLifecycle()
    val savedIncomeCategories by categoryStore.categories(true).collectAsStateWithLifecycle()
    val formKey = editing?.id ?: -1L
    val movementEditBase = remember(formKey) { editing }

    var income by rememberSaveable(formKey) { mutableStateOf(editing?.income ?: initialIncome ?: false) }
    var paymentStatus by rememberSaveable(formKey) { mutableStateOf(editing?.paymentStatus ?: "SIN_INDICAR") }
    var initialCollection by rememberSaveable(formKey) { mutableStateOf("") }
    var collectionChoice by rememberSaveable(formKey) { mutableStateOf(if (editing == null) "PENDIENTE" else editing.collectionStatus) }
    var materialUseId by rememberSaveable(formKey) { mutableStateOf(editing?.materialUseId) }
    var workHoursId by rememberSaveable(formKey) { mutableStateOf(editing?.workHoursId) }
    var choosingCostLink by remember { mutableStateOf(false) }
    var supplierId by rememberSaveable(formKey) { mutableStateOf(editing?.supplierId) }
    var subcontractorId by rememberSaveable(formKey) { mutableStateOf(editing?.subcontractorId) }
    var amount by rememberSaveable(formKey) { mutableStateOf(editing?.amountCents?.let { BigDecimal.valueOf(it).movePointLeft(2).toPlainString().replace('.', ',') }.orEmpty()) }
    var concept by rememberSaveable(formKey) { mutableStateOf(editing?.concept.orEmpty()) }
    var date by rememberSaveable(formKey) { mutableStateOf(editing?.periodStart ?: editing?.date ?: LocalDate.now().toString()) }
    var projectId by rememberSaveable(formKey) { mutableStateOf(editing?.projectId?.takeIf { it != GENERAL_MOVEMENT_PROJECT_ID } ?: initialProjectId) }
    // Se recuerda la categoría de cada tipo: cambiar de Gasto a Ingreso y volver no la pierde.
    var expenseCategory by rememberSaveable(formKey) { mutableStateOf(editing?.takeIf { !it.income }?.category) }
    var incomeCategory by rememberSaveable(formKey) { mutableStateOf(editing?.takeIf { it.income }?.category) }
    var periodType by rememberSaveable(formKey) { mutableStateOf(editing?.periodType ?: "OPERACION") }
    var periodEnd by rememberSaveable(formKey) { mutableStateOf(editing?.periodEnd.orEmpty()) }
    var notes by rememberSaveable(formKey) { mutableStateOf(editing?.notes.orEmpty()) }
    var showMore by rememberSaveable(formKey) { mutableStateOf(editing?.let { it.notes.isNotBlank() || it.periodType != "OPERACION" } ?: false) }
    var pendingRaw by rememberSaveable(formKey) { mutableStateOf(emptyList<List<String>>()) }
    var removedReceiptIds by rememberSaveable(formKey) { mutableStateOf(emptyList<Long>()) }
    var attempted by rememberSaveable(formKey) { mutableStateOf(false) }
    var formError by rememberSaveable(formKey) { mutableStateOf<String?>(null) }
    var choosingReceipt by remember { mutableStateOf(false) }
    var scanningReceipt by rememberSaveable(formKey) { mutableStateOf(false) }
    var receiptSource by rememberSaveable(formKey) { mutableStateOf("CAMARA") }
    var receiptPreview by rememberSaveable(formKey) { mutableStateOf<String?>(null) }
    var choosingProject by remember { mutableStateOf(false) }
    var choosingCategory by remember { mutableStateOf(false) }
    val pending = pendingRaw.map(PendingReceipt::from)
    LaunchedEffect(formKey) { vm.saveError.value = null; vm.clearSaveConflict() }

    val categories = remember(income, state.movements, savedExpenseCategories, savedIncomeCategories) {
        availableMovementCategories(income, state.movements, if (income) savedIncomeCategories else savedExpenseCategories)
    }
    val selectedCategoryId = if (income) incomeCategory else expenseCategory
    val selectedCategory = selectedCategoryId?.takeIf { categoryFitsType(it, income, categories) }?.let { movementCategoryOf(it, income) }
    val existingReceipts = remember(state.attachments, editing?.id, removedReceiptIds) {
        if (editing == null) emptyList() else state.attachments.filter { it.ownerKind == "MOVIMIENTO" && it.ownerId == editing.id && it.id !in removedReceiptIds }
    }

    fun addPending(item: PendingReceipt) {
        if (pending.any { it.value == item.value }) { formError = "Ese justificante ya está en la lista."; return }
        pendingRaw = pendingRaw + listOf(item.toList()); formError = null
    }
    val photoPicker = rememberPhotoPicker(storage, multiple = true) { sources ->
        sources.forEachIndexed { index, source ->
            when (source) {
                is PhotoSource.Camera -> addPending(PendingReceipt("CAMARA", source.file.absolutePath,
                    "Foto del justificante ${pending.size + index + 1}", "image/jpeg"))
                is PhotoSource.Gallery -> {
                    runCatching { context.contentResolver.takePersistableUriPermission(source.uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                    addPending(PendingReceipt("URI", source.uri.toString(),
                        displayName(context, source.uri, "Imagen ${pending.size + index + 1}"),
                        context.contentResolver.getType(source.uri) ?: "image/jpeg"))
                }
            }
        }
    }
    val pdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            when (val check = checkDocument(context, uri, setOf("pdf"))) {
                is PdfCheck.Invalid -> formError = check.reason
                is PdfCheck.Valid -> {
                    runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                    addPending(PendingReceipt("URI", uri.toString(), check.fileName.substringBeforeLast('.').ifBlank { check.fileName }, "application/pdf"))
                }
            }
        }
    }

    fun leave() {
        if (saving) return
        releaseReceipts(context, pending, deleteCameraFiles = true)
        pendingRaw = emptyList()
        vm.saveError.value = null
        onBack()
    }
    BackHandler { leave() }

    val cents = moneyCents(amount)
    val amountError = when {
        amount.isBlank() -> "Indica el importe."
        cents == null -> "Escribe una cantidad mayor que 0, con un máximo de dos decimales (por ejemplo, 45,50)."
        else -> null
    }
    val conceptError = if (concept.isBlank()) "Describe brevemente el movimiento." else null
    val dateValid = validDate(date)
    val categoryError = if (selectedCategory == null) "Elige una categoría." else null

    fun submit(overwriteConflicts: Boolean = false) {
        attempted = true
        formError = null
        vm.saveError.value = null
        if (amountError != null || conceptError != null || !dateValid || categoryError != null) {
            formError = "Revisa los campos marcados."
            return
        }
        if (income && editing?.income == true && cents!! < editing.collectedCents) {
            formError = "El total no puede ser inferior al importe ya cobrado."
            return
        }
        val range = if (income) movementPeriodRange(periodType, date, periodEnd) else date to date
        if (range == null || !validDate(range.second) || range.second < range.first) { formError = "Revisa las fechas del periodo del cobro."; return }
        val project = projectId ?: GENERAL_MOVEMENT_PROJECT_ID
        val withPeriod = income && periodType != "OPERACION"
        // Independent movements may share dates and amounts. Additional collections
        // belong to the selected movement and are validated against its balance.
        var movement = HomeMovement(id = editing?.id ?: 0, projectId = project, concept = concept.trim(), amountCents = cents!!,
            income = income, date = if (withPeriod) range.second else date, category = selectedCategory!!.id,
            periodType = if (withPeriod) periodType else "OPERACION", periodStart = if (withPeriod) range.first else null,
            periodEnd = if (withPeriod) range.second else null, notes = notes.trim(),
            paymentStatus = if (income) editing?.takeIf { it.income }?.paymentStatus ?: "PENDIENTE" else paymentStatus,
            supplierId = if (income) null else supplierId, subcontractorId = if (income) null else subcontractorId,
            materialUseId = materialUseId?.takeIf { !income && selectedCategory.id == "MATERIALES" && state.materialUses.any { u -> u.id == it && u.unidadTrabajoId == project && kotlin.math.round(u.cantidad * u.precioUnitarioAplicado * 100).toLong() == cents } },
            workHoursId = workHoursId?.takeIf { !income && selectedCategory.id == "PERSONAL" && state.hours.any { u -> u.id == it && u.unidadTrabajoId == project && kotlin.math.round(u.horasTrabajadas * u.costeHoraAplicado * 100).toLong() == cents } },
            collectionsJson = editing?.takeIf { it.income && income }?.collectionsJson ?: "[]")
        if (income && editing?.income != true) {
            val paid = when (collectionChoice) {
                "COBRADO" -> cents
                "PARCIAL" -> moneyCents(initialCollection)?.takeIf { it < cents }
                else -> 0L
            }
            if (paid == null) { formError = "El cobro parcial debe ser positivo y menor que el importe total."; return }
            if (paid > 0) movement = movement.withCollection(paid, date)
        }
        // Entrar a editar y guardar sin cambios no es un error: simplemente se vuelve.
        if (editing != null && movement == editing && pending.isEmpty() && removedReceiptIds.isEmpty()) {
            Toast.makeText(context, "No había cambios que guardar", Toast.LENGTH_SHORT).show()
            onSaved(editing.id)
            return
        }
        val toImport = pending
        val removed = removedReceiptIds.toSet()
        vm.saveResult({
            val imported = mutableListOf<HomeAttachment>()
            try {
                toImport.forEach { item ->
                    val path = try {
                        if (item.source == "GENERADO") storage.importPendingFile(item.value, "justificante_movimiento", "application/pdf").path
                        else if (item.source == "CAMARA") storage.saveGenerated("justificante_movimiento", "jpg") { out ->
                            File(item.value).inputStream().use { it.copyTo(out) }
                        } else storage.importUri(Uri.parse(item.value), "justificante_movimiento").path
                    } catch (e: CancellationException) { throw e } catch (_: Exception) {
                        throw HomeSaveException("No se ha podido copiar el justificante «${item.name}». Quítalo y vuelve a adjuntarlo.")
                    }
                    imported += HomeAttachment(ownerKind = "MOVIMIENTO", ownerId = 0, type = if (item.isImage) "FOTO" else "DOCUMENTO",
                        category = "FACTURA", name = item.name, path = path, mimeType = item.mime, createdAt = LocalDate.now().toString())
                }
                val (id, unusedFiles) = saveMovementWithReceipts(movement, imported, removed,
                    base = movementEditBase, overwriteConflicts = overwriteConflicts)
                unusedFiles.forEach { storage.delete(it) }
                id
            } catch (e: Exception) {
                imported.forEach { storage.delete(it.path) }
                throw e
            }
        }) { id ->
            releaseReceipts(context, toImport, deleteCameraFiles = true)
            pendingRaw = emptyList()
            removedReceiptIds = emptyList()
            Toast.makeText(context, "Movimiento guardado", Toast.LENGTH_SHORT).show()
            onSaved(id)
        }
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(if (editing == null) "Nuevo movimiento" else "Editar movimiento", onBack = ::leave, enabled = !saving)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (state.loading) LinearProgressIndicator(Modifier.fillMaxWidth())

            // 1. Tipo
            FieldLabel("Tipo de movimiento *")
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf(true to "Ingreso", false to "Gasto").forEachIndexed { index, (value, label) ->
                    SegmentedButton(selected = income == value, enabled = !saving,
                        onClick = { income = value },
                        shape = SegmentedButtonDefaults.itemShape(index, 2)) { Text(label) }
                }
            }

            // 2. Importe
            OutlinedTextField(amount, { input -> amount = input.filter { it.isDigit() || it == ',' || it == '.' }.take(14) },
                label = { Text("Importe (€) *") }, singleLine = true, enabled = !saving, suffix = { Text("€") },
                isError = attempted && amountError != null,
                supportingText = { Text(if (attempted && amountError != null) amountError else "Siempre en positivo; el tipo indica si suma o resta.") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth())
            if (income && editing?.income != true) {
                ChoiceField("Estado del ingreso", when (collectionChoice) { "COBRADO" -> "Cobrado"; "PARCIAL" -> "Parcialmente cobrado"; else -> "Pendiente" },
                    listOf("Pendiente", "Parcialmente cobrado", "Cobrado"), !saving) {
                    collectionChoice = when (it) { "Cobrado" -> "COBRADO"; "Parcialmente cobrado" -> "PARCIAL"; else -> "PENDIENTE" }
                }
                if (collectionChoice == "PARCIAL") OutlinedTextField(initialCollection, { initialCollection = it.filter { c -> c.isDigit() || c == ',' || c == '.' }.take(14) },
                    label = { Text("Importe cobrado (€)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            } else if (income && editing != null) {
                Text("Cobrado: ${formatEuros(editing.collectedCents)} · Pendiente: ${formatEuros(editing.outstandingCents)}")
                if (cents != null && cents < editing.collectedCents) Text("El total no puede ser inferior a lo ya cobrado.", color = MaterialTheme.colorScheme.error)
            }

            // 3. Concepto
            OutlinedTextField(concept, { concept = it.take(120) }, label = { Text("Concepto *") }, singleLine = true, enabled = !saving,
                placeholder = { Text(if (income) "Ej.: Cobro de servicio" else "Ej.: Compra de pintura") },
                isError = attempted && conceptError != null,
                supportingText = { Text(if (attempted && conceptError != null) conceptError else "Descripción breve: qué se ha comprado, cobrado o pagado.") },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                modifier = Modifier.fillMaxWidth())

            // 4. Fecha (por defecto, hoy; el icono abre el calendario)
            DateField("Fecha", date, { date = it }, Modifier.fillMaxWidth(), required = true, enabled = !saving, showErrors = attempted)

            // 5. Servicio o proyecto (opcional)
            SelectorField(label = "Servicio o proyecto", value = projectId?.let { id -> state.projects.firstOrNull { it.id == id }?.titulo }
                ?: "Ninguno (movimiento general)", enabled = !saving) { choosingProject = true }

            // 6. Categoría
            SelectorField(label = "Categoría *", value = selectedCategory?.display ?: "Elegir categoría", enabled = !saving,
                error = if (attempted) categoryError else null) { choosingCategory = true }
            if (!income) {
                ChoiceField("Proveedor (opcional)", state.suppliers.firstOrNull { it.id == supplierId }?.nombreEmpresa ?: "Sin proveedor",
                    listOf("Sin proveedor") + state.suppliers.map { it.nombreEmpresa }, !saving) { name ->
                    supplierId = state.suppliers.firstOrNull { it.nombreEmpresa == name }?.id
                    if (supplierId != null) subcontractorId = null
                }
                ChoiceField("Subcontratista (opcional)", state.subcontractors.firstOrNull { it.id == subcontractorId }?.nombreComercial ?: "Sin subcontratista",
                    listOf("Sin subcontratista") + state.subcontractors.map { it.nombreComercial }, !saving) { name ->
                    subcontractorId = state.subcontractors.firstOrNull { it.nombreComercial == name }?.id
                    if (subcontractorId != null) supplierId = null
                }
            }

            // Opciones menos habituales, plegadas para no recargar el formulario.
            TextButton(onClick = { showMore = !showMore }) {
                Icon(if (showMore) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text(if (income) "Más opciones (notas y periodo del cobro)" else "Más opciones (notas)")
            }
            if (showMore) {
                if (income) {
                    ChoiceField("Periodo del cobro", movementPeriodLabel(periodType), listOf("Una operación", "Día", "Semana", "Mes", "Periodo personalizado"), !saving) {
                        periodType = when (it) { "Día" -> "DIARIO"; "Semana" -> "SEMANAL"; "Mes" -> "MENSUAL"; "Periodo personalizado" -> "PERSONALIZADO"; else -> "OPERACION" }
                        periodEnd = ""
                    }
                    if (periodType != "OPERACION") Text("La fecha indicada arriba es el inicio del periodo. Cada cobro se registra una sola vez.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (periodType == "PERSONALIZADO") DateField("Fin del periodo", periodEnd, { periodEnd = it }, Modifier.fillMaxWidth(),
                        required = true, enabled = !saving, showErrors = attempted)
                }
                OutlinedTextField(notes, { notes = it.take(500) }, label = { Text("Notas (opcional)") }, minLines = 2, enabled = !saving,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences), modifier = Modifier.fillMaxWidth())
            }

            // 7. Justificantes
            FieldLabel("Justificantes")
            existingReceipts.forEach { file ->
                ReceiptRow(name = file.name, kind = if (file.type == "FOTO" || file.mimeType.startsWith("image/")) "Foto" else "PDF / documento",
                    enabled = !saving, onOpen = { onOpenAttachment(file) }, onRemove = { removedReceiptIds = removedReceiptIds + file.id })
            }
            if (!income && projectId != null && selectedCategory?.id in setOf("MATERIALES", "PERSONAL")) {
                val linked = if (selectedCategory?.id == "MATERIALES") materialUseId else workHoursId
                OutlinedButton(onClick = { choosingCostLink = true }, enabled = !saving) {
                    Text(if (linked == null) "Vincular coste existente (opcional)" else "Coste vinculado · cambiar")
                }
                if (linked != null) TextButton(onClick = { materialUseId = null; workHoursId = null }) { Text("Quitar vínculo") }
            }
            pending.forEach { item ->
                ReceiptRow(name = item.name, kind = if (item.isImage) "Foto · pendiente de guardar" else "PDF · pendiente de guardar",
                    enabled = !saving, onOpen = if (item.source == "URI" && !item.isImage) { { receiptPreview = item.value } } else null, onRemove = {
                        releaseReceipts(context, listOf(item), deleteCameraFiles = true)
                        pendingRaw = pendingRaw.filterNot { it[1] == item.value }
                    })
            }
            if (removedReceiptIds.isNotEmpty()) Text("${removedReceiptIds.size} justificante(s) se quitarán al guardar.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedButton(onClick = { choosingReceipt = true }, enabled = !saving, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text("Adjuntar justificante")
            }

            if (saveConflict != null) {
                Text("Hay cambios simultáneos en: ${saveConflict!!.joinToString()}. Si eliges sobrescribir, se guardarán los demás cambios remotos y solo se reemplazarán estos campos.",
                    color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                TextButton(enabled = !saving, onClick = { submit(overwriteConflicts = true) }) { Text("Sobrescribir esos campos") }
                TextButton(enabled = !saving, onClick = ::leave) { Text("Cancelar y volver") }
            } else (formError ?: saveError)?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }
            Button(onClick = ::submit, enabled = !saving && !state.loading, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                if (saving) { CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp); Spacer(Modifier.width(8.dp)); Text("Guardando…") }
                else Text("Guardar movimiento")
            }
        }
    }

    if (choosingCostLink) {
        val material = selectedCategory?.id == "MATERIALES"
        val candidates = if (material) state.materialUses.filter { it.unidadTrabajoId == projectId && it.id > 0 &&
            kotlin.math.round(it.cantidad * it.precioUnitarioAplicado * 100).toLong() == cents &&
            state.movements.none { m -> m.id != editing?.id && m.materialUseId == it.id } }
            .map { it.id to (it.fecha + " · " + it.cantidad + " × " + it.precioUnitarioAplicado + " €") }
        else state.hours.filter { it.unidadTrabajoId == projectId && it.id > 0 &&
            kotlin.math.round(it.horasTrabajadas * it.costeHoraAplicado * 100).toLong() == cents &&
            state.movements.none { m -> m.id != editing?.id && m.workHoursId == it.id } }
            .map { it.id to (it.fecha + " · " + it.horasTrabajadas + " h · " + it.costeHoraAplicado + " €/h") }
        AlertDialog(onDismissRequest = { choosingCostLink = false }, title = { Text("Vincular coste existente") },
            text = { Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                Text("Selecciona solo si representa la misma operación. Deben coincidir proyecto e importe.")
                if (candidates.isEmpty()) Text("No hay costes disponibles que coincidan.")
                candidates.forEach { (id, label) -> TextButton(onClick = {
                    if (material) { materialUseId = id; workHoursId = null } else { workHoursId = id; materialUseId = null }
                    choosingCostLink = false
                }) { Text(label) } }
            } }, confirmButton = { TextButton(onClick = { choosingCostLink = false }) { Text("Cerrar") } })
    }

    receiptPreview?.let { uri -> com.example.gestorempresa.ui.advanced.documents.DocumentUriPreview(uri, storage) { receiptPreview = null } }
    if (scanningReceipt) DocumentScanDialog("MOVIMIENTO", editing?.id ?: 0L, storage, vm,
        onDocumentCaptured = { doc ->
            pendingRaw = pendingRaw + listOf(PendingReceipt("GENERADO", doc.path, doc.name, "application/pdf").toList())
            formError = null
        }, initialGallery = receiptSource == "GALERIA", initialCamera = receiptSource == "CAMARA", onDismiss = { scanningReceipt = false })

    if (choosingReceipt) {
        val cameraAvailable = remember(context) { context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) }
        AlertDialog(onDismissRequest = { choosingReceipt = false }, title = { Text("Adjuntar justificante") }, text = {
            Column {
                if (cameraAvailable) OptionRow("📷", "Escanear con cámara") { choosingReceipt = false; receiptSource = "CAMARA"; scanningReceipt = true }
                OptionRow("🖼️", "Seleccionar fotografías de la galería") { choosingReceipt = false; receiptSource = "GALERIA"; scanningReceipt = true }
                OptionRow("📄", "Seleccionar PDF") { choosingReceipt = false; pdfPicker.launch(arrayOf("application/pdf")) }

            }
        }, confirmButton = { TextButton(onClick = { choosingReceipt = false }) { Text("Cancelar") } })
    }

    if (choosingProject) ProjectPickerDialog(state, projectId, onPick = { projectId = it; choosingProject = false }, onDismiss = { choosingProject = false })

    if (choosingCategory) CategoryPickerDialog(categories, selectedCategory?.id, income,
        onPick = { id -> if (income) incomeCategory = id else expenseCategory = id; choosingCategory = false },
        onCreate = { name ->
            val resolved = resolveMovementCategory(name, income, categories) ?: return@CategoryPickerDialog
            if (categories.none { movementCategoryKey(it.id) == movementCategoryKey(resolved) }) categoryStore.add(income, resolved)
            if (income) incomeCategory = resolved else expenseCategory = resolved
            choosingCategory = false
        },
        onDismiss = { choosingCategory = false })
}

@Composable
private fun FieldLabel(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Campo de solo lectura que abre un selector; ocupa lo mismo que un campo de texto. */
@Composable
private fun SelectorField(label: String, value: String, enabled: Boolean, error: String? = null, onClick: () -> Unit) {
    Column {
        OutlinedCard(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, if (error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outline)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(label, style = MaterialTheme.typography.bodySmall,
                        color = if (error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(value, style = MaterialTheme.typography.bodyLarge)
                }
                Icon(Icons.Filled.KeyboardArrowDown, contentDescription = null)
            }
        }
        if (error != null) Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(start = 16.dp, top = 4.dp))
    }
}

@Composable
private fun OptionRow(emoji: String, text: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 4.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(emoji, style = MaterialTheme.typography.titleMedium)
        Text(text, style = MaterialTheme.typography.bodyLarge)
    }
}

/** Fila de un justificante: nombre, tipo y acciones «Ver» (si ya está guardado) y «Quitar». */
@Composable
internal fun ReceiptRow(name: String, kind: String, enabled: Boolean, onOpen: (() -> Unit)?, onRemove: (() -> Unit)?) {
    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (kind.startsWith("Foto")) "📷" else "📄", modifier = Modifier.padding(end = 10.dp))
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(kind, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (onOpen != null) TextButton(onClick = onOpen, enabled = enabled) { Text("Ver") }
            if (onRemove != null) IconButton(onClick = onRemove, enabled = enabled) {
                Icon(Icons.Filled.Close, contentDescription = "Quitar $name")
            }
        }
    }
}

/** Selector con buscador de servicios y proyectos; los activos aparecen primero. */
@Composable
private fun ProjectPickerDialog(state: HomeWorkspaceState, selected: Long?, onPick: (Long?) -> Unit, onDismiss: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val options = remember(state.projects, query) {
        state.projects.filter { query.isBlank() || "${it.titulo} ${it.clienteNombre} ${it.direccionUbicacion}".normalizedSearch().contains(query.normalizedSearch()) }
            .sortedWith(compareBy({ it.estado != "ACTIVO" }, { it.titulo.normalizedSearch() }))
    }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Servicio o proyecto") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (state.projects.size > 6) OutlinedTextField(query, { query = it }, label = { Text("Buscar") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            LazyColumn(Modifier.heightIn(max = 360.dp)) {
                item {
                    PickRow("Ninguno (movimiento general)", "Gastos o ingresos generales de la empresa", selected == null) { onPick(null) }
                }
                items(options, key = { it.id }) { project ->
                    PickRow(project.titulo, listOfNotNull(if (project.tipo == "PROYECTO") "Proyecto" else "Servicio",
                        project.estado.takeIf { it != "ACTIVO" }?.lowercase()?.replaceFirstChar(Char::uppercase)).joinToString(" · "),
                        selected == project.id) { onPick(project.id) }
                }
                if (options.isEmpty() && query.isNotBlank()) item { Text("No hay resultados.", Modifier.padding(8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
    }, confirmButton = { TextButton(onClick = onDismiss) { Text("Cerrar") } })
}

/** Lista de categorías del tipo elegido y opción para crear una nueva (como los oficios personalizables). */
@Composable
private fun CategoryPickerDialog(categories: List<MovementCategory>, selected: String?, income: Boolean,
    onPick: (String) -> Unit, onCreate: (String) -> Unit, onDismiss: () -> Unit) {
    var creating by rememberSaveable { mutableStateOf(false) }
    var newName by rememberSaveable { mutableStateOf("") }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(if (income) "Categoría del ingreso" else "Categoría del gasto") }, text = {
        LazyColumn(Modifier.heightIn(max = 420.dp)) {
            items(categories, key = { it.id }) { category ->
                PickRow("${category.emoji}  ${category.label}", null, selected != null && movementCategoryKey(selected) == movementCategoryKey(category.id)) { onPick(category.id) }
            }
            item {
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                if (!creating) TextButton(onClick = { creating = true }) { Text("+ Nueva categoría") }
                else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(newName, { newName = it.take(40) }, label = { Text("Nombre de la categoría") }, singleLine = true,
                        placeholder = { Text(if (income) "Ej.: Subvenciones" else "Ej.: Seguros") },
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences), modifier = Modifier.fillMaxWidth())
                    Button(onClick = { onCreate(newName) }, enabled = newName.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text("Guardar y usar") }
                }
            }
        }
    }, confirmButton = { TextButton(onClick = onDismiss) { Text("Cerrar") } })
}

@Composable
private fun PickRow(title: String, subtitle: String?, selected: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.RadioButton, onClick = onClick).padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
            if (!subtitle.isNullOrBlank()) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (selected) Icon(Icons.Filled.Check, contentDescription = "Seleccionado", tint = MaterialTheme.colorScheme.primary)
    }
}
