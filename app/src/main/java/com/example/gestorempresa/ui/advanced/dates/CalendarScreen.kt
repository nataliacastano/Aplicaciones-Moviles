package com.example.gestorempresa.ui.advanced.dates

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.gestorempresa.ui.home.CatalogSelection
import com.example.gestorempresa.ui.home.HomeWorkspaceState
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth

private val monthNames = listOf("Enero", "Febrero", "Marzo", "Abril", "Mayo", "Junio", "Julio", "Agosto", "Septiembre", "Octubre", "Noviembre", "Diciembre")

@Composable
fun statusColor(status: DueStatus): Color = when (status) {
    DueStatus.VENCIDO -> MaterialTheme.colorScheme.error
    DueStatus.PROXIMO -> Color(0xFFF59E0B)
    DueStatus.VIGENTE -> Color(0xFF10B981)
    DueStatus.PROGRAMADO -> MaterialTheme.colorScheme.primary
    DueStatus.HECHO -> MaterialTheme.colorScheme.outline
}

/**
 * Calendario de fechas y vencimientos: reconocimientos médicos, cursos, contratos, documentación,
 * fechas de servicios y proyectos y tareas. Muestra el mes con un punto por día y la lista de fechas.
 */
@Composable
fun CalendarScreen(state: HomeWorkspaceState, warnDays: Int, onOpen: (CatalogSelection) -> Unit, onNotifyNow: () -> Unit,
    templates: com.example.gestorempresa.ui.advanced.communication.MessageTemplateStore, includeExpiries: Boolean = true, includeTasks: Boolean = true,
    modifier: Modifier = Modifier, today: LocalDate = LocalDate.now(), onAddEvent: () -> Unit = {}, onOpenEvent: (Long) -> Unit = {}) {
    var reviewingNotice by remember { mutableStateOf(false) }
    if (reviewingNotice) NotifyNowDialog(state, today, warnDays, includeExpiries, includeTasks, templates,
        onConfirm = { reviewingNotice = false; onNotifyNow() }, onDismiss = { reviewingNotice = false })
    var monthText by rememberSaveable { mutableStateOf(YearMonth.from(today).toString()) }
    val month = YearMonth.parse(monthText)
    val all = remember(state, month) { state.dueItems() + state.scheduleItems(month) }
    var selectedDay by rememberSaveable { mutableStateOf<String?>(null) }
    var filter by rememberSaveable { mutableStateOf("MES") }
    var kindFilter by rememberSaveable { mutableStateOf("TODOS") }
    var workerFilter by rememberSaveable { mutableStateOf(false) }
    var selectedWorker by rememberSaveable { mutableStateOf("") }
    var workerMenu by remember { mutableStateOf(false) }
    val workers = remember(state) {
        state.employees.map { "EMPLEADO:${it.id}" to "${it.nombre} ${it.apellidos}" } +
            state.subcontractors.map { "SUBCONTRATADO:${it.id}" to it.nombreComercial }
    }
    // Mismo cálculo que la campana de Inicio y las notificaciones (dueOverview).
    val overview = remember(state, warnDays, today) { state.dueOverview(today, warnDays) }
    val planning = all.filter { !it.kind.isExpiry && it.status(today, warnDays) != DueStatus.HECHO }
    val unfiltered = when (filter) {
        "VENCIDOS" -> overview.expired
        "PROXIMOS" -> overview.upcoming
        "VIGENTES" -> overview.valid
        "PLANIFICACION" -> planning
        else -> selectedDay?.let { day -> all.filter { it.date.toString() == day } } ?: all.filter { YearMonth.from(it.date) == month }
    }
    fun matches(item: DueItem): Boolean {
        val kindMatches = when (kindFilter) {
            "HORARIOS" -> item.kind == DueKind.HORARIO
            "EXCEPCIONES" -> item.kind == DueKind.EXCEPCION
            "PLANIFICACION" -> item.kind in listOf(DueKind.INICIO, DueKind.FIN, DueKind.TAREA, DueKind.EVENTO)
            "VENCIMIENTOS" -> item.kind.isExpiry
            else -> true
        }
        val workerMatches = !workerFilter || selectedWorker.isEmpty() ||
            (item.workerId != null && item.target != null &&
                selectedWorker == (if (item.target.kind == com.example.gestorempresa.ui.home.CatalogKind.EMPLOYEES) "EMPLEADO" else "SUBCONTRATADO") + ":${item.workerId}")
        return kindMatches && workerMatches
    }
    val shown = unfiltered.filter(::matches).distinctBy { it.sourceId.ifEmpty { it.toString() } }

    LazyColumn(modifier.fillMaxSize().testTag("calendar-screen"), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 104.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Fechas y vencimientos", style = MaterialTheme.typography.headlineMedium)
                Button(onClick = onAddEvent) { Text("Añadir evento") }
                Text("Vencimientos de reconocimientos, cursos, contratos y documentos. «Próximo» es lo que vence en los próximos $warnDays días " +
                    "(se cambia en Ajustes); lo que vence hoy aún es válido hoy." +
                    (if (overview.pendingWithoutDate > 0) " Documentos pendientes sin fecha: ${overview.pendingWithoutDate}." else ""),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CounterTile("Vencidos", overview.expired.size, MaterialTheme.colorScheme.error, Modifier.weight(1f)) { filter = "VENCIDOS" }
                CounterTile("Próximos", overview.upcoming.size, Color(0xFFF59E0B), Modifier.weight(1f)) { filter = "PROXIMOS" }
                CounterTile("Vigentes", overview.valid.size, Color(0xFF10B981), Modifier.weight(1f)) { filter = "VIGENTES" }
            }
        }
        item {
            Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { monthText = month.minusMonths(1).toString(); selectedDay = null; filter = "MES" }) { Text("‹") }
                        Text("${monthNames[month.monthValue - 1]} ${month.year}", Modifier.weight(1f), textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.titleMedium)
                        TextButton(onClick = { monthText = month.plusMonths(1).toString(); selectedDay = null; filter = "MES" }) { Text("›") }
                    }
                    MonthGrid(month, today, all.filter(::matches), warnDays, selectedDay) { day ->
                        filter = "MES"
                        selectedDay = if (selectedDay == day.toString()) null else day.toString()
                    }
                }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf("TODOS" to "Todos los tipos", "HORARIOS" to "Horarios", "EXCEPCIONES" to "Excepciones",
                        "PLANIFICACION" to "Planificación", "VENCIMIENTOS" to "Vencimientos")) { (code, label) ->
                        FilterChip(selected = kindFilter == code, onClick = { kindFilter = code }, label = { Text(label) })
                    }
                }
                Box {
                    TextButton(onClick = { workerMenu = true }) {
                        Text(workers.firstOrNull { it.first == selectedWorker }?.second ?: "Todos los trabajadores")
                    }
                    DropdownMenu(expanded = workerMenu, onDismissRequest = { workerMenu = false }) {
                        DropdownMenuItem(text = { Text("Todos los trabajadores") }, onClick = { selectedWorker = ""; workerFilter = false; workerMenu = false })
                        workers.forEach { (key, name) ->
                            DropdownMenuItem(text = { Text(name) }, onClick = { selectedWorker = key; workerFilter = true; workerMenu = false })
                        }
                    }
                }
            }
        }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(listOf("MES" to (selectedDay?.let { "Día $it" } ?: "Este mes"), "VENCIDOS" to "Vencidos", "PROXIMOS" to "Próximos",
                    "VIGENTES" to "Vigentes", "PLANIFICACION" to "Tareas y proyectos")) { (code, label) ->
                    FilterChip(selected = filter == code, onClick = { filter = code }, label = { Text(label) })
                }
            }
        }
        if (shown.isEmpty()) item { Text("No hay fechas para mostrar.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(shown.size) { index ->
            val item = shown[index]
            DueRow(item, item.status(today, warnDays)) { if (item.eventId != null) onOpenEvent(item.eventId) else item.target?.let(onOpen) }
        }
        item {
            OutlinedButton(onClick = { reviewingNotice = true }, modifier = Modifier.fillMaxWidth()) { Text("🔔 Revisar el aviso de vencimientos") }
        }
    }
}

@Composable
private fun CounterTile(label: String, count: Int, color: Color, modifier: Modifier, onClick: () -> Unit) {
    Card(modifier.clickable(onClick = onClick), shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(14.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("$count", style = MaterialTheme.typography.headlineSmall, color = color, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun MonthGrid(month: YearMonth, today: LocalDate, items: List<DueItem>, warnDays: Int, selectedDay: String?, onDay: (LocalDate) -> Unit) {
    val byDay = items.filter { YearMonth.from(it.date) == month }.groupBy { it.date }
    val offset = month.atDay(1).dayOfWeek.value - DayOfWeek.MONDAY.value
    val cells = (0 until offset).map<Int, LocalDate?> { null } + (1..month.lengthOfMonth()).map { month.atDay(it) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row { listOf("L", "M", "X", "J", "V", "S", "D").forEach {
            Text(it, Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } }
        cells.chunked(7).forEach { week ->
            Row {
                (0 until 7).forEach { i ->
                    val day = week.getOrNull(i)
                    Box(Modifier.weight(1f).aspectRatio(1f).padding(2.dp), contentAlignment = Alignment.Center) {
                        if (day != null) {
                            val dayItems = byDay[day].orEmpty()
                            val selected = selectedDay == day.toString()
                            Column(
                                Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp))
                                    .background(if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                                    .then(if (day == today) Modifier.border(1.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp)) else Modifier)
                                    .clickable { onDay(day) },
                                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
                            ) {
                                Text("${day.dayOfMonth}", style = MaterialTheme.typography.bodyMedium)
                                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                    dayItems.map { it.status(today, warnDays) }.distinct().take(3).forEach { status ->
                                        Box(Modifier.size(5.dp).clip(CircleShape).background(statusColor(status)))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DueRow(item: DueItem, status: DueStatus, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth().clickable(enabled = item.target != null || item.eventId != null, onClick = onClick), shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.width(4.dp).height(40.dp).clip(RoundedCornerShape(2.dp)).background(statusColor(status)))
            Column(Modifier.weight(1f)) {
                Text(item.title, style = MaterialTheme.typography.titleSmall)
                Text("${item.kind.label} · ${item.detail}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(item.date.toString(), style = MaterialTheme.typography.labelLarge)
                Text(status.label, style = MaterialTheme.typography.labelSmall, color = statusColor(status))
            }
        }
    }
}
