package com.example.gestorempresa.ui.home

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.gestorempresa.data.local.HomeAttachment
import com.example.gestorempresa.data.local.HomeMovement
import com.example.gestorempresa.data.local.withCollection
import com.example.gestorempresa.data.media.AttachmentStorage
import com.example.gestorempresa.ui.advanced.documents.DocumentScanDialog
import com.example.gestorempresa.ui.advanced.forms.DateField
import com.example.gestorempresa.ui.advanced.forms.parseDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val spanish = Locale.forLanguageTag("es-ES")
private val shortDate = DateTimeFormatter.ofPattern("d MMM yyyy", spanish)

/** Fecha legible para listados: «10 dic 2026». Si el texto no es una fecha válida se muestra tal cual. */
internal fun displayDate(iso: String): String = parseDate(iso)?.let { displayDate(it) } ?: iso
internal fun displayDate(date: LocalDate): String = date.format(shortDate).replace(".", "")

private enum class ExportKind(val mime: String, val extension: String) {
    EXCEL("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "xlsx"),
    ZIP("application/zip", "zip")
}

private fun HomeWorkspaceState.exportRows(rows: List<HomeMovement>) = rows.map { MovementExportRow(it, movementProjectName(it.projectId)) }

private fun HomeWorkspaceState.exportBytes(kind: ExportKind, rows: List<HomeMovement>): ByteArray = when (kind) {
    ExportKind.EXCEL -> movementWorkbook(exportRows(rows))
    ExportKind.ZIP -> movementReceiptsArchive(exportRows(rows), attachments)
}

/** Escribe la exportación en la caché y abre el menú «Compartir» de Android (correo, Drive, WhatsApp…). */
private suspend fun shareExport(context: Context, fileName: String, mime: String, bytes: ByteArray) {
    val file = withContext(Dispatchers.IO) {
        val folder = File(context.cacheDir, "exportaciones").apply { mkdirs() }
        folder.listFiles()?.forEach { it.delete() } // solo se conserva la última exportación
        File(folder, fileName).apply { writeBytes(bytes) }
    }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val send = Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, "Compartir $fileName"))
}

// ---------------------------------------------------------------------------------------------
// Lista de movimientos
// ---------------------------------------------------------------------------------------------

/**
 * Pantalla Movimientos: filtros combinables, lista compacta (del más reciente al más antiguo) y exportación.
 * Los filtros viven en el ViewModel, así que siguen aplicados al volver del detalle de un movimiento.
 */
@Composable
fun MovementsScreen(vm: HomeWorkspaceViewModel, state: HomeWorkspaceState, categoryStore: MovementCategoryStore,
    listState: androidx.compose.foundation.lazy.LazyListState = androidx.compose.foundation.lazy.rememberLazyListState(),
    onNew: () -> Unit, onOpen: (Long) -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val filters by vm.movementFilters.collectAsStateWithLifecycle()
    val savedExpense by categoryStore.categories(false).collectAsStateWithLifecycle()
    val savedIncome by categoryStore.categories(true).collectAsStateWithLifecycle()
    var showFilters by rememberSaveable { mutableStateOf(false) }
    var exporting by remember { mutableStateOf(false) }
    var exportBusy by remember { mutableStateOf(false) }
    var pendingExport by remember { mutableStateOf<Pair<ExportKind, List<HomeMovement>>?>(null) }
    fun update(transform: (MovementFilterState) -> MovementFilterState) { vm.movementFilters.value = transform(vm.movementFilters.value) }

    val visible = remember(state.movements, filters) { filters.apply(state.movements) }
    val categoryOptions = remember(filters.kind, state.movements, savedExpense, savedIncome) {
        when (filters.kind) {
            "Ingresos" -> availableMovementCategories(true, state.movements, savedIncome)
            "Gastos" -> availableMovementCategories(false, state.movements, savedExpense)
            else -> availableMovementCategories(false, state.movements, savedExpense) + availableMovementCategories(true, state.movements, savedIncome)
        }
    }
    fun writeExport(uri: android.net.Uri?) {
        val job = pendingExport
        pendingExport = null
        if (uri != null && job != null) scope.launch {
            exportBusy = true
            try {
                withContext(Dispatchers.IO) {
                    val bytes = state.exportBytes(job.first, job.second)
                    context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) } ?: error("destino")
                }
                Toast.makeText(context, "Archivo guardado", Toast.LENGTH_SHORT).show()
            } catch (e: CancellationException) { throw e } catch (_: Exception) {
                Toast.makeText(context, "No se ha podido guardar el archivo. Inténtalo de nuevo.", Toast.LENGTH_LONG).show()
            } finally { exportBusy = false }
        }
    }
    val excelLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(ExportKind.EXCEL.mime)) { writeExport(it) }
    val zipLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(ExportKind.ZIP.mime)) { writeExport(it) }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Movimientos", onBack = onBack)
        LazyColumn(Modifier.weight(1f), state = listState, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 104.dp)) {
            item {
                Button(onClick = onNew, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Icon(Icons.Filled.Add, contentDescription = null); Spacer(Modifier.width(8.dp)); Text("Nuevo movimiento")
                }
                Spacer(Modifier.height(12.dp))
            }
            // Filtros: tipo siempre visible; el resto en un panel desplegable.
            item {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    listOf("Todos", "Ingresos", "Gastos").forEachIndexed { index, option ->
                        SegmentedButton(selected = filters.kind == option, shape = SegmentedButtonDefaults.itemShape(index, 3), onClick = {
                            update { current ->
                                // Si la categoría elegida no existe en el nuevo tipo, se quita para no ocultar todo.
                                val keepCategory = current.category == "Todas" || option == "Todos" ||
                                    availableMovementCategories(option == "Ingresos", state.movements,
                                        if (option == "Ingresos") savedIncome else savedExpense).any { movementCategoryKey(it.id) == movementCategoryKey(current.category) }
                                current.copy(kind = option, category = if (keepCategory) current.category else "Todas")
                            }
                        }) { Text(option, maxLines = 1) }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    val extra = filters.activeCount - (if (filters.kind != "Todos") 1 else 0)
                    TextButton(onClick = { showFilters = !showFilters }) {
                        Icon(if (showFilters) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, contentDescription = null)
                        Text(if (extra > 0) "Más filtros ($extra)" else "Más filtros")
                    }
                    Spacer(Modifier.weight(1f))
                    if (filters.activeCount > 0) TextButton(onClick = { vm.movementFilters.value = MovementFilterState() }) { Text("Restablecer") }
                }
            }
            if (showFilters) item {
                Column {
                    var minText by remember { mutableStateOf(filters.minCents?.let { (it / 100.0).toString() }.orEmpty()) }
                    var maxText by remember { mutableStateOf(filters.maxCents?.let { (it / 100.0).toString() }.orEmpty()) }
                    FilterPanel(filters, state, categoryOptions, ::update)
                    ChoiceField("Cobros", filters.collection, listOf("Todos", "Cobrados", "Pendientes", "Parciales"), true) { value ->
                        update { it.copy(collection = value) }
                    }
                    OutlinedTextField(minText, {
                        minText = it; update { f -> f.copy(minCents = moneyCents(it)) }
                    }, label = { Text("Importe mínimo (€)") }, singleLine = true)
                    OutlinedTextField(maxText, {
                        maxText = it; update { f -> f.copy(maxCents = moneyCents(it)) }
                    }, label = { Text("Importe máximo (€)") }, singleLine = true)
                }
            }
            else if (filters.activeCount > 0) item { ActiveFilterChips(filters, state, ::update) }
            item {
                if (filters.datesInvalid) Text("Revisa el intervalo de fechas: «Desde» no puede ser posterior a «Hasta».",
                    color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                if (visible.isNotEmpty()) TotalsLine(visible)
                Spacer(Modifier.height(4.dp))
            }
            when {
                state.loading -> item { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
                state.error != null -> item {
                    Text(state.error, color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = vm::retry) { Text("Reintentar") }
                }
                state.movements.isEmpty() -> item {
                    EmptyMessage("Todavía no hay movimientos registrados.", "Registrar movimiento", onNew)
                }
                visible.isEmpty() -> item {
                    EmptyMessage("Ningún movimiento coincide con los filtros.", "Restablecer filtros") { vm.movementFilters.value = MovementFilterState() }
                }
                else -> {
                    items(visible, key = { it.id }) { movement ->
                        MovementRow(movement, state.movementProjectName(movement.projectId),
                            state.attachments.count { it.ownerKind == "MOVIMIENTO" && it.ownerId == movement.id }) { onOpen(movement.id) }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                    item {
                        OutlinedButton(onClick = { exporting = true }, enabled = !exportBusy,
                            modifier = Modifier.fillMaxWidth().padding(top = 16.dp).heightIn(min = 48.dp)) {
                            Text(if (exportBusy) "Preparando archivo…" else "Exportar")
                        }
                        Text("Se exportan los ${visible.size} movimientos que se ven con los filtros actuales.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }
        }
    }

    if (exporting) ExportDialog(
        receiptCount = remember(visible, state.attachments) {
            val ids = visible.mapTo(mutableSetOf()) { it.id }
            state.attachments.count { it.ownerKind == "MOVIMIENTO" && it.ownerId in ids }
        },
        onDismiss = { exporting = false },
        onChoose = { kind, share ->
            exporting = false
            val rows = visible.toList()
            val name = (if (kind == ExportKind.EXCEL) "movimientos_" else "movimientos_y_justificantes_") + "${LocalDate.now()}.${kind.extension}"
            if (share) scope.launch {
                exportBusy = true
                try { shareExport(context, name, kind.mime, withContext(Dispatchers.IO) { state.exportBytes(kind, rows) }) }
                catch (e: CancellationException) { throw e } catch (_: Exception) {
                    Toast.makeText(context, "No se ha podido preparar el archivo para compartir.", Toast.LENGTH_LONG).show()
                } finally { exportBusy = false }
            } else {
                pendingExport = kind to rows
                if (kind == ExportKind.EXCEL) excelLauncher.launch(name) else zipLauncher.launch(name)
            }
        })
}

@Composable
private fun EmptyMessage(text: String, action: String, onAction: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 32.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        OutlinedButton(onClick = onAction) { Text(action) }
    }
}

@Composable
private fun TotalsLine(rows: List<HomeMovement>) {
    val incomes = rows.sumOf { it.collectedCents }
    val expenses = rows.filter { !it.income }.sumOf { it.amountCents }
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("${rows.size} movimiento${if (rows.size == 1) "" else "s"}", style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(formatSignedEuros(incomes), style = MaterialTheme.typography.labelMedium, color = movementAmountColor(true))
        Text(formatSignedEuros(-expenses), style = MaterialTheme.typography.labelMedium, color = movementAmountColor(false))
    }
}

/** Fila compacta: concepto destacado, fecha y categoría discretas, importe con signo y color. */
@Composable
internal fun MovementRow(movement: HomeMovement, projectName: String, receipts: Int, onClick: () -> Unit) {
    val category = movementCategoryOf(movement.category, movement.income)
    val amount = formatSignedEuros(if (movement.income) movement.collectedCents else -movement.amountCents)
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(role = Role.Button, onClick = onClick)
        .semantics(mergeDescendants = true) {
            contentDescription = "${if (movement.income) "Ingreso" else "Gasto"} ${movement.concept}, $amount, ${displayDate(movement.date)}, ${category.label}"
        }.padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(movement.concept, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(listOfNotNull(displayDate(movement.date), "${category.emoji} ${category.label}", projectName.takeIf(String::isNotBlank),
                if (receipts > 0) "📎 $receipts" else null).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Text(amount, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = movementAmountColor(movement.income))
    }
}

@Composable
private fun FilterPanel(filters: MovementFilterState, state: HomeWorkspaceState, categories: List<MovementCategory>,
    update: ((MovementFilterState) -> MovementFilterState) -> Unit) {
    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(filters.query, { text -> update { it.copy(query = text) } }, label = { Text("Buscar concepto o nota") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DateField("Desde", filters.fromDate, { value -> update { it.copy(fromDate = value) } }, Modifier.weight(1f))
                DateField("Hasta", filters.toDate, { value -> update { it.copy(toDate = value) } }, Modifier.weight(1f))
            }
            val categoryLabels = listOf("Todas") + categories.map { it.display }
            val currentCategory = categories.firstOrNull { movementCategoryKey(it.id) == movementCategoryKey(filters.category) }?.display ?: "Todas"
            ChoiceField("Categoría", currentCategory, categoryLabels.distinct(), true) { label ->
                update { it.copy(category = categories.firstOrNull { c -> c.display == label }?.id ?: "Todas") }
            }
            val projectOptions = listOf<Pair<Long?, String>>(null to "Todos", GENERAL_MOVEMENT_PROJECT_ID to "Sin servicio ni proyecto") +
                state.projects.sortedWith(compareBy({ it.estado != "ACTIVO" }, { it.titulo.normalizedSearch() })).map { it.id to it.titulo }
            ChoiceField("Servicio o proyecto", projectOptions.firstOrNull { it.first == filters.projectId }?.second ?: "Todos",
                projectOptions.map { it.second }, true) { label ->
                update { it.copy(projectId = projectOptions.firstOrNull { option -> option.second == label }?.first) }
            }
        }
    }
}

/** Con el panel plegado se ve igualmente qué filtros están aplicados y se pueden quitar uno a uno. */
@Composable
private fun ActiveFilterChips(filters: MovementFilterState, state: HomeWorkspaceState, update: ((MovementFilterState) -> MovementFilterState) -> Unit) {
    val chips = mutableListOf<Pair<String, (MovementFilterState) -> MovementFilterState>>()
    if (filters.query.isNotBlank()) chips.add("«${filters.query}»" to { f: MovementFilterState -> f.copy(query = "") })
    if (filters.fromDate.isNotBlank()) chips.add("Desde ${displayDate(filters.fromDate)}" to { f: MovementFilterState -> f.copy(fromDate = "") })
    if (filters.toDate.isNotBlank()) chips.add("Hasta ${displayDate(filters.toDate)}" to { f: MovementFilterState -> f.copy(toDate = "") })
    if (filters.category != "Todas") chips.add(movementCategoryOf(filters.category, filters.kind == "Ingresos").label to { f: MovementFilterState -> f.copy(category = "Todas") })
    if (filters.costGroup != null) chips.add(filters.costGroup to { f: MovementFilterState -> f.copy(costGroup = null) })
    filters.projectId?.let { id ->
        chips.add((if (id == GENERAL_MOVEMENT_PROJECT_ID) "Sin servicio ni proyecto" else state.movementProjectName(id).ifBlank { "Servicio" }) to
            { f: MovementFilterState -> f.copy(projectId = null) })
    }
    if (chips.isNotEmpty()) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        chips.forEach { (label, clear) ->
            InputChip(selected = true, onClick = { update(clear) }, label = { Text(label, maxLines = 1) },
                trailingIcon = { Icon(Icons.Filled.Close, contentDescription = "Quitar filtro $label", Modifier.size(18.dp)) })
        }
    }
}

@Composable
private fun ExportDialog(receiptCount: Int, onDismiss: () -> Unit, onChoose: (ExportKind, Boolean) -> Unit) {
    var kind by remember { mutableStateOf<ExportKind?>(null) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(if (kind == null) "Exportar" else "¿Qué quieres hacer con el archivo?") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (kind == null) {
                ExportOption("Exportar listado en Excel", "Fecha, tipo, concepto, categoría, importe y servicio o proyecto.") { kind = ExportKind.EXCEL }
                ExportOption("Exportar justificantes en ZIP", "El Excel y $receiptCount justificante${if (receiptCount == 1) "" else "s"} (fotos y PDF), en una carpeta por movimiento.") { kind = ExportKind.ZIP }
            } else {
                ExportOption("Guardar en el dispositivo o en Drive", "Elige la carpeta donde guardarlo.") { onChoose(kind!!, false) }
                ExportOption("Compartir", "Enviar por correo, WhatsApp u otra app.") { onChoose(kind!!, true) }
            }
        }
    }, confirmButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
        dismissButton = { if (kind != null) TextButton(onClick = { kind = null }) { Text("Atrás") } })
}

@Composable
private fun ExportOption(title: String, detail: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(role = Role.Button, onClick = onClick).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
    }
}

// ---------------------------------------------------------------------------------------------
// Detalle de un movimiento
// ---------------------------------------------------------------------------------------------

/**
 * Detalle con toda la información del movimiento, sus justificantes (se abren en el visor de la app:
 * fotos ampliables y PDF página a página) y las acciones Editar y Eliminar (con confirmación).
 */
@Composable
fun MovementDetailScreen(movementId: Long, state: HomeWorkspaceState, vm: HomeWorkspaceViewModel, storage: AttachmentStorage,
    onEdit: (Long) -> Unit, onDeleted: () -> Unit, onOpenAttachment: (HomeAttachment) -> Unit,
    onOpenProject: (Long) -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val saving by vm.saving.collectAsStateWithLifecycle()
    val saveError by vm.saveError.collectAsStateWithLifecycle()
    var confirmDelete by remember { mutableStateOf(false) }
    var scanning by remember { mutableStateOf(false) }
    var collecting by remember { mutableStateOf(false) }
    var collectionAmount by remember { mutableStateOf("") }
    var collectionError by remember { mutableStateOf<String?>(null) }
    val movement = state.movements.firstOrNull { it.id == movementId }
    LaunchedEffect(movementId) { vm.saveError.value = null }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Detalle del movimiento", onBack = onBack, enabled = !saving)
        if (movement == null) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (state.loading) CircularProgressIndicator() else Text("Este movimiento ya no existe. Puede que se haya eliminado en otro dispositivo.")
                OutlinedButton(onClick = onBack) { Text("Volver a Movimientos") }
            }
            return@Column
        }
        val category = movementCategoryOf(movement.category, movement.income)
        val projectName = state.movementProjectName(movement.projectId)
        val receipts = state.attachments.filter { it.ownerKind == "MOVIMIENTO" && it.ownerId == movement.id }
            .sortedWith(compareBy({ it.createdAt }, { it.id }))
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // Importe destacado: color y además texto (Ingreso/Gasto) y signo, para no depender solo del color.
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(if (movement.income) "↑ Ingreso" else "↓ Gasto", style = MaterialTheme.typography.labelLarge, color = movementAmountColor(movement.income))
                Text(formatSignedEuros(if (movement.income) movement.amountCents else -movement.amountCents),
                    style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = movementAmountColor(movement.income))
                Text(movement.concept, style = MaterialTheme.typography.titleMedium)
            }
            HorizontalDivider()
            DetailLine("Tipo", if (movement.income) "Ingreso" else "Gasto")
            DetailLine("Importe", formatEuros(movement.amountCents))
            DetailLine("Fecha", displayDate(movement.date))
            if (movement.periodType != "OPERACION" && movement.periodStart != null)
                DetailLine("Periodo del cobro", "${movementPeriodLabel(movement.periodType)}: ${displayDate(movement.periodStart)} – ${displayDate(movement.periodEnd ?: movement.date)}")
            DetailLine("Categoría", category.display)
            if (movement.income) {
                DetailLine("Estado", when (movement.collectionStatus) { "COBRADO" -> "Cobrado"; "PARCIAL" -> "Parcialmente cobrado"; "PENDIENTE" -> "Pendiente"; else -> "Sin indicar" })
                DetailLine("Cobrado", formatEuros(movement.collectedCents))
                DetailLine("Pendiente del movimiento", formatEuros(movement.outstandingCents))
                movement.collections.forEach { DetailLine("Cobro · ${it.date}", formatEuros(it.amountCents)) }
                if (movement.outstandingCents > 0) TextButton(onClick = { collectionAmount = ""; collectionError = null; collecting = true }) { Text("Registrar cobro") }
            }
            if (projectName.isBlank()) DetailLine("Servicio o proyecto", if (movement.projectId == GENERAL_MOVEMENT_PROJECT_ID) "Ninguno (movimiento general)" else "No disponible")
            else Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { onOpenProject(movement.projectId) }.padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Servicio o proyecto", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(projectName, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary)
                }
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Abrir $projectName")
            }
            if (movement.notes.isNotBlank()) DetailLine("Notas", movement.notes)
            movement.supplierId?.let { id -> DetailLine("Proveedor", state.suppliers.firstOrNull { it.id == id }?.nombreEmpresa ?: "No disponible") }
            movement.subcontractorId?.let { id -> DetailLine("Subcontratista", state.subcontractors.firstOrNull { it.id == id }?.nombreComercial ?: "No disponible") }
            HorizontalDivider()
            Text("Justificantes", style = MaterialTheme.typography.titleSmall)
            if (receipts.isEmpty()) Text("Sin justificantes adjuntos.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            receipts.forEach { file ->
                ReceiptRow(file.name, if (file.type == "FOTO" || file.mimeType.startsWith("image/")) "Foto" else "PDF / documento",
                    enabled = true, onOpen = { onOpenAttachment(file) }, onRemove = null)
            }
            TextButton(onClick = { scanning = true }, enabled = !saving) { Text("Escanear documento de varias páginas") }
            TextButton(onClick = { onEdit(movement.id) }, enabled = !saving) { Text("Añadir o sustituir justificantes en edición") }
            saveError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Button(onClick = { onEdit(movement.id) }, enabled = !saving, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Editar movimiento") }
            OutlinedButton(onClick = { confirmDelete = true }, enabled = !saving, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("Eliminar movimiento") }
        }
    }

    if (confirmDelete && movement != null) AlertDialog(
        onDismissRequest = { if (!saving) confirmDelete = false },
        title = { Text("¿Seguro que quieres eliminar este movimiento?") },
        text = { Text("Se eliminarán «${movement.concept}» y sus justificantes. Esta acción no se puede deshacer.") },
        confirmButton = {
            Button(enabled = !saving, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error,
                contentColor = MaterialTheme.colorScheme.onError), onClick = {
                vm.save({ deleteMovementKeepingSharedFiles(movement.id).forEach { storage.delete(it) } }) {
                    confirmDelete = false
                    Toast.makeText(context, "Movimiento eliminado", Toast.LENGTH_SHORT).show()
                    onDeleted()
                }
            }) { Text("Eliminar") }
        },
        dismissButton = { TextButton(enabled = !saving, onClick = { confirmDelete = false }) { Text("Cancelar") } })

    if (scanning && movement != null) DocumentScanDialog("MOVIMIENTO", movement.id, storage, vm) { scanning = false }
    if (collecting && movement != null) AlertDialog(onDismissRequest = { if (!saving) collecting = false },
        title = { Text("Registrar cobro") }, text = {
            Column {
                Text("Pendiente: ${formatEuros(movement.outstandingCents)}")
                OutlinedTextField(collectionAmount, { collectionAmount = it }, label = { Text("Importe cobrado (€)") }, singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal))
                collectionError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        }, confirmButton = {
            Button(enabled = !saving, onClick = {
                val value = moneyCents(collectionAmount)
                if (value == null || value > movement.outstandingCents) collectionError = "Indica un importe positivo que no supere el pendiente."
                else {
                    val updated = movement.withCollection(value, java.time.LocalDate.now().toString())
                    vm.save({ saveMovementWithReceipts(updated, emptyList(), base = movement) }) { collecting = false }
                }
            }) { Text("Guardar cobro") }
        }, dismissButton = { TextButton(enabled = !saving, onClick = { collecting = false }) { Text("Cancelar") } })
}

@Composable
private fun DetailLine(label: String, value: String) {
    Column(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyLarge)
    }
}
