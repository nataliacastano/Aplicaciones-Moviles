package com.example.gestorempresa.ui.home

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.gestorempresa.data.local.HomeShift
import com.example.gestorempresa.data.local.HomeWeeklyTime
import com.example.gestorempresa.ui.advanced.dates.dueItems
import com.example.gestorempresa.ui.advanced.forms.DateField
import com.example.gestorempresa.ui.advanced.forms.TimeField
import com.example.gestorempresa.ui.advanced.forms.dateError
import com.example.gestorempresa.ui.advanced.forms.parseTime
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.TemporalAdjusters

private val weekdays = listOf(
    DayOfWeek.MONDAY to "Lunes", DayOfWeek.TUESDAY to "Martes", DayOfWeek.WEDNESDAY to "Miércoles",
    DayOfWeek.THURSDAY to "Jueves", DayOfWeek.FRIDAY to "Viernes", DayOfWeek.SATURDAY to "Sábado", DayOfWeek.SUNDAY to "Domingo"
)

/** Agenda laboral: turnos planificados y fechas reales ya registradas en el calendario compartido. */
@Composable
fun LaborCalendarScreen(state: HomeWorkspaceState, vm: HomeWorkspaceViewModel, initialWorker: Pair<String, Long>? = null,
    initialProject: Long? = null, openInitialEditor: Boolean = true, onBack: () -> Unit = {}, onRegisterHours: () -> Unit = {}, onOpenRecord: (CatalogSelection) -> Unit = {}) {
    val today = LocalDate.now()
    var selectedDateText by rememberSaveable { mutableStateOf(today.toString()) }
    var view by rememberSaveable { mutableStateOf("DÍA") }
    var workerFilter by rememberSaveable { mutableStateOf<Long?>(initialWorker?.second) }
    var workerKindFilter by rememberSaveable { mutableStateOf(initialWorker?.first ?: "EMPLEADO") }
    var projectFilter by rememberSaveable { mutableStateOf(initialProject) }
    var showEditor by rememberSaveable { mutableStateOf(initialProject != null) }
    var showWeeklyEditor by rememberSaveable { mutableStateOf(openInitialEditor && initialWorker != null && initialProject == null) }
    var editingShift by remember { mutableStateOf<HomeShift?>(null) }
    var editingWeekly by remember { mutableStateOf<HomeWeeklyTime?>(null) }
    val saving by vm.saving.collectAsState()
    val saveError by vm.saveError.collectAsState()
    LaunchedEffect(initialWorker, initialProject, openInitialEditor) {
        if (openInitialEditor && initialWorker != null && initialProject == null) { showWeeklyEditor = true; showEditor = false }
        if (initialProject != null) { showEditor = true; showWeeklyEditor = false }
    }
    val selectedDate = runCatching { LocalDate.parse(selectedDateText) }.getOrDefault(today)
    val range = when (view) {
        "SEMANA" -> selectedDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)) to selectedDate.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY))
        "MES" -> selectedDate.withDayOfMonth(1) to selectedDate.withDayOfMonth(selectedDate.lengthOfMonth())
        else -> selectedDate to selectedDate
    }
    val workers = if (workerKindFilter == "EMPLEADO") state.employees.filter { it.activo }.map { it.id to "${it.nombre} ${it.apellidos}" }
        else state.subcontractors.filter { it.activo }.map { it.id to it.nombreComercial }
    val shifts = state.shifts.filter { shift ->
        shift.workerKind == workerKindFilter && (workerFilter == null || shift.workerId == workerFilter) &&
            (projectFilter == null || shift.projectId == projectFilter) &&
            shift.startDate <= range.second.toString() && shift.endDate >= range.first.toString() &&
            generateSequence(range.first) { if (it < range.second) it.plusDays(1) else null }.any(shift::occursOn)
    }
    val agendaItems = state.dueItems().filter { it.date >= range.first && it.date <= range.second }

    if (showEditor) key(editingShift?.id ?: "new-shift") { ShiftEditorDialog(state, vm, editingShift, initialWorker, initialProject, onDismiss = { showEditor = false; editingShift = null }) }
    if (showWeeklyEditor) key(editingWeekly?.id ?: "new-weekly") { WeeklyTimeDialog(state, vm, editingWeekly, initialWorker, initialProject, onDismiss = { showWeeklyEditor = false; editingWeekly = null }) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (saveError != null && !showEditor && !showWeeklyEditor) item {
            TextButton(onClick = { vm.saveError.value = null }) { Text("No se pudo guardar el cambio. Cerrar aviso", color = MaterialTheme.colorScheme.error) }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onBack) { Text("Volver") }
                Text("Calendario laboral", style = MaterialTheme.typography.headlineMedium)
                Text("Turnos planificados separados de las horas reales. Las tareas y vencimientos aparecen desde sus registros existentes.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item { Button(enabled = !state.loading, onClick = { showEditor = true }, modifier = Modifier.fillMaxWidth()) { Text("+ Asignar trabajador y horario") } }
        item { OutlinedButton(enabled = !state.loading, onClick = { showWeeklyEditor = true }, modifier = Modifier.fillMaxWidth()) { Text("Configurar horario habitual o de apertura") } }
        item { TextButton(onClick = onRegisterHours, modifier = Modifier.fillMaxWidth()) { Text("Registrar horas realmente trabajadas") } }
        item { DateField("Fecha de referencia", selectedDateText, { selectedDateText = it }, required = true) }
        item {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf("DÍA", "SEMANA", "MES").forEachIndexed { index, option ->
                    SegmentedButton(selected = view == option, onClick = { view = option }, shape = SegmentedButtonDefaults.itemShape(index, 3)) {
                        Text(option.lowercase().replaceFirstChar(Char::uppercase))
                    }
                }
            }
        }
        item { ChoiceField("Tipo de trabajador", workerKindFilter, listOf("EMPLEADO", "SUBCONTRATADO"), !saving) {
            workerKindFilter = it; workerFilter = null
        } }
        item { SelectionField("Filtrar trabajador", workerFilter ?: 0L, listOf(0L to "Todos") + workers, !saving) { workerFilter = it.takeIf { id -> id != 0L } } }
        item { SelectionField("Filtrar servicio/proyecto", projectFilter ?: 0L, listOf(0L to "Todos") + state.projects.map { it.id to it.titulo }, !saving) { projectFilter = it.takeIf { id -> id != 0L } } }
        item { Text("Turnos · ${range.first} — ${range.second}", style = MaterialTheme.typography.titleMedium) }
        item {
            val total = plannedMonth(state.shifts.filter { it.exceptionKind != "PLANTILLA" &&
                it.workerKind == workerKindFilter && (workerFilter == null || it.workerId == workerFilter) &&
                (projectFilter == null || it.projectId == projectFilter) }, java.time.YearMonth.from(selectedDate))
            Text("Mes · ${total.minutes / 60.0} h planificadas · ${total.workingDays} días laborables",
                style = MaterialTheme.typography.bodyMedium)
        }
        if (shifts.isEmpty()) item { Text("No hay turnos planificados en este periodo.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(shifts.distinctBy { it.id }, key = { "shift-${it.id}" }) { shift ->
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(state.workerName(shift.workerKind, shift.workerId), style = MaterialTheme.typography.titleSmall)
                    Text(if (shift.projectId == 0L) "Toda la empresa" else state.projects.firstOrNull { it.id == shift.projectId }?.titulo ?: "Servicio eliminado")
                    Text("${shift.startTime}–${shift.endTime} · ${if (shift.weekdays.isBlank()) shift.startDate else "Recurrente hasta ${shift.endDate}"}",
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (shift.weekdays.isNotBlank()) Text(shift.weekdays.split(',').mapNotNull { it.toIntOrNull() }.mapNotNull { n -> weekdays.firstOrNull { it.first.value == n }?.second }.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (shift.projectId != 0L) TextButton(onClick = { onOpenRecord(CatalogSelection(CatalogKind.PROJECTS, shift.projectId)) }) { Text("Abrir servicio") }
                        TextButton(enabled = !saving, onClick = { editingShift = shift; showEditor = true }) { Text("Editar") }
                        TextButton(enabled = !saving, onClick = { vm.save({ deleteShift(shift.id) }) {} }) { Text("Eliminar turno") }
                    }
                }
            }
        }
        val weekly = state.weeklyTimes.filter { entry ->
            if (entry.scheduleKind == "HABITUAL") entry.workerKind == workerKindFilter && (workerFilter == null || entry.workerId == workerFilter)
            else projectFilter == null || entry.projectId == 0L || entry.projectId == projectFilter
        }
        val weeklyInstances = generateSequence(range.first) { if (it < range.second) it.plusDays(1) else null }
            .flatMap { day -> weekly.filter { it.dayOfWeek == day.dayOfWeek.value }.map { day to it }.asSequence() }.toList()
        item { Text("Horarios semanales · ${range.first} — ${range.second}", style = MaterialTheme.typography.titleMedium) }
        if (weeklyInstances.isEmpty()) item { Text("No hay horario habitual o de apertura configurado en este periodo.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(weeklyInstances, key = { (day, entry) -> "weekly-${entry.id}-$day" }) { (day, entry) ->
            val isOpening = entry.scheduleKind == "APERTURA"
            val heading = if (isOpening) {
                if (entry.projectId == 0L) "Toda la empresa" else state.projects.firstOrNull { it.id == entry.projectId }?.titulo ?: "Establecimiento no disponible"
            } else state.workerName(entry.workerKind, entry.workerId)
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text("${day.dayOfMonth}/${day.monthValue} · $heading", style = MaterialTheme.typography.titleSmall); Text("${entry.startTime}–${entry.endTime} · ${if (isOpening) "Apertura" else "Horario habitual"}") }
                    TextButton(enabled = !saving, onClick = { editingWeekly = entry; showWeeklyEditor = true }) { Text("Editar") }
                    TextButton(enabled = !saving, onClick = { vm.save({ deleteWeeklyTime(entry.id) }) {} }) { Text("Quitar") }
                }
            }
        }
        item { Text("Tareas y fechas registradas · ${agendaItems.size}", style = MaterialTheme.typography.titleMedium) }
        if (agendaItems.isEmpty()) item { Text("No hay tareas ni vencimientos en este periodo.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(agendaItems, key = { "date-${it.kind}-${it.date}-${it.title}" }) { item ->
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(Modifier.padding(12.dp)) {
                    Text("${item.date} · ${item.kind.label}", style = MaterialTheme.typography.labelLarge)
                    Text(item.title)
                    Text(item.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    item.target?.let { target -> TextButton(onClick = { onOpenRecord(target) }) { Text("Abrir registro") } }
                }
            }
        }
    }
}

@Composable
internal fun ShiftEditorDialog(state: HomeWorkspaceState, vm: HomeWorkspaceViewModel, existing: HomeShift?, initialWorker: Pair<String, Long>?, initialProject: Long?, onDismiss: () -> Unit) {
    var workerKind by rememberSaveable { mutableStateOf(existing?.workerKind ?: initialWorker?.first ?: "EMPLEADO") }
    var workerId by rememberSaveable { mutableStateOf(existing?.workerId ?: initialWorker?.second) }
    var projectId by rememberSaveable { mutableStateOf(existing?.projectId ?: initialProject) }
    var startDate by rememberSaveable { mutableStateOf(existing?.startDate ?: LocalDate.now().toString()) }
    var endDate by rememberSaveable { mutableStateOf(existing?.endDate ?: LocalDate.now().toString()) }
    var selectedDays by rememberSaveable { mutableStateOf(existing?.weekdays?.split(',')?.mapNotNull(String::toIntOrNull)?.toSet() ?: emptySet()) }
    var startTime by rememberSaveable { mutableStateOf(existing?.startTime ?: "08:00") }
    var endTime by rememberSaveable { mutableStateOf(existing?.endTime ?: "16:00") }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var attempted by rememberSaveable { mutableStateOf(false) }
    val saving by vm.saving.collectAsState()
    val saveError by vm.saveError.collectAsState()
    val workers = if (workerKind == "EMPLEADO") state.employees.filter { it.activo }.map { it.id to "${it.nombre} ${it.apellidos}" }
        else state.subcontractors.filter { it.activo }.map { it.id to it.nombreComercial }
    val availableProjects = state.projects.filter { it.estado != "FINALIZADO" }
    val projectOptions = (availableProjects + state.projects.firstOrNull { it.id == projectId && it.estado == "FINALIZADO" }
        .let { listOfNotNull(it) }).distinctBy { it.id }.map { project ->
        project.id to (if (project.estado == "FINALIZADO") "${project.titulo} · finalizado" else project.titulo)
    }
    val sameDay = startDate == endDate
    val repeatDays = if (sameDay) emptySet() else selectedDays
    val candidate = if (workerId != null && projectId != null && startDate <= endDate) HomeShift(id = existing?.id ?: 0, workerKind = workerKind, workerId = workerId!!,
        projectId = projectId!!, startDate = startDate, endDate = endDate, weekdays = repeatDays.sorted().joinToString(","), startTime = startTime, endTime = endTime,
        templateName = existing?.templateName.orEmpty(), exceptionKind = existing?.exceptionKind.orEmpty()) else null
    val conflicts = candidate?.let { findShiftConflicts(it, state.shifts) }.orEmpty()
    val timeRangeError = when {
        parseTime(startTime) == null || parseTime(endTime) == null -> "Indica horas válidas en formato HH:mm."
        parseTime(startTime) == parseTime(endTime) -> "El inicio y el fin del turno no pueden coincidir."
        else -> null // Fin anterior al inicio significa que el turno termina al día siguiente.
    }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(if (existing == null) "Asignar trabajador y horario" else "Editar turno") },
        text = {
            Column(Modifier.heightIn(max = 600.dp).fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (state.loading) CircularProgressIndicator()
                else if (workers.isEmpty()) Text("No hay trabajadores activos de este tipo. Da de alta uno antes de planificar el turno.", color = MaterialTheme.colorScheme.error)
                ChoiceField("Tipo de trabajador", workerKind, listOf("EMPLEADO", "SUBCONTRATADO"), !saving) { workerKind = it; workerId = null }
                SelectionField("Trabajador *", workerId, workers, !saving) { workerId = it }
                SelectionField("Servicio/proyecto *", projectId, projectOptions, !saving) { projectId = it }
                if (projectOptions.isEmpty()) Text(
                    "Este turno concreto necesita estar vinculado a un servicio o proyecto. Para guardar el horario habitual de una persona sin proyecto, usa «Configurar horario habitual o de apertura».",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                else if (projectId != null && state.projects.none { it.id == projectId }) Text(
                    "El servicio o proyecto vinculado ya no está disponible. Selecciona otro antes de guardar.",
                    color = MaterialTheme.colorScheme.error
                )
                DateField("Desde", startDate, { startDate = it; if (endDate < it) endDate = it }, required = true, enabled = !saving, showErrors = attempted)
                DateField("Hasta (igual a Desde para una fecha puntual)", endDate, { endDate = it }, required = true, enabled = !saving, showErrors = attempted)
                if (!sameDay) {
                    Text("Días de repetición semanal *", style = MaterialTheme.typography.labelLarge)
                    weekdays.forEach { (day, label) ->
                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Checkbox(checked = day.value in selectedDays, enabled = !saving, onCheckedChange = { checked ->
                                selectedDays = if (checked) selectedDays + day.value else selectedDays - day.value
                            })
                            Text(label)
                        }
                    }
                    if (selectedDays.isEmpty()) Text("Selecciona al menos un día para el turno recurrente.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TimeField("Hora de inicio", startTime, { startTime = it }, required = true, enabled = !saving, showErrors = attempted)
                TimeField("Hora de fin", endTime, { endTime = it }, required = true, enabled = !saving, showErrors = attempted, extraError = timeRangeError)
                if (timeRangeError != null) Text("$timeRangeError Si la hora de fin es anterior, se interpreta como turno nocturno.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (conflicts.isNotEmpty()) Text("Aviso: este trabajador ya tiene un turno que se solapa: ${conflicts.take(2).joinToString { state.projects.firstOrNull { p -> p.id == it.projectId }?.titulo ?: "otro servicio" }}. Puedes guardar si es intencionado.",
                    color = MaterialTheme.colorScheme.error)
                (error ?: saveError)?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            Button(enabled = !saving && !state.loading && state.error == null, onClick = {
                attempted = true
                error = when {
                    workerId == null || workers.none { it.first == workerId } -> "Selecciona un trabajador activo."
                    projectId == null && projectOptions.isEmpty() -> "No hay servicios o proyectos disponibles. Configura un horario habitual sin vincularlo a un proyecto."
                    projectId == null || projectOptions.none { it.first == projectId } -> "Selecciona un servicio o proyecto disponible."
                    dateError(startDate, true) != null || dateError(endDate, true) != null || endDate < startDate -> "Revisa el periodo del turno."
                    !sameDay && selectedDays.isEmpty() -> "Selecciona al menos un día recurrente."
                    timeRangeError != null -> timeRangeError
                    else -> null
                }
                if (error == null && candidate != null) vm.save({ if (existing == null) addShift(candidate) else updateShiftChecked(existing, candidate) }, onDismiss)
            }) { Text(if (saving) "Guardando…" else if (existing == null) "Guardar turno" else "Guardar cambios") }
        }, dismissButton = { TextButton(enabled = !saving, onClick = onDismiss) { Text("Cancelar") } })
}

@Composable
internal fun WeeklyTimeDialog(state: HomeWorkspaceState, vm: HomeWorkspaceViewModel, existing: HomeWeeklyTime?, initialWorker: Pair<String, Long>?, initialProject: Long?, onDismiss: () -> Unit) {
    var scheduleKind by rememberSaveable { mutableStateOf(existing?.scheduleKind ?: if (initialProject != null && initialWorker == null) "APERTURA" else "HABITUAL") }
    var workerKind by rememberSaveable { mutableStateOf(existing?.workerKind?.takeIf { it.isNotBlank() } ?: initialWorker?.first ?: "EMPLEADO") }
    var workerId by rememberSaveable { mutableStateOf(existing?.workerId?.takeIf { it > 0 } ?: initialWorker?.second) }
    var projectId by rememberSaveable { mutableStateOf(existing?.projectId?.takeIf { it > 0 } ?: initialProject) }
    var selectedDays by rememberSaveable { mutableStateOf(setOfNotNull(existing?.dayOfWeek ?: LocalDate.now().dayOfWeek.value)) }
    var startTime by rememberSaveable { mutableStateOf(existing?.startTime ?: "08:00") }
    var endTime by rememberSaveable { mutableStateOf(existing?.endTime ?: "16:00") }
    var attempted by rememberSaveable { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    val saving by vm.saving.collectAsState()
    val saveError by vm.saveError.collectAsState()
    val workers = if (workerKind == "EMPLEADO") state.employees.filter { it.activo }.map { it.id to "${it.nombre} ${it.apellidos}" }
        else state.subcontractors.filter { it.activo }.map { it.id to it.nombreComercial }
    val availableProjects = state.projects.filter { it.estado != "FINALIZADO" }
    val projectOptions = listOf(0L to "Toda la empresa") +
        (availableProjects + state.projects.firstOrNull { it.id == projectId && it.estado == "FINALIZADO" }.let { listOfNotNull(it) })
            .distinctBy { it.id }.map { project ->
                project.id to (if (project.estado == "FINALIZADO") "${project.titulo} · finalizado" else project.titulo)
            }
    val start = parseTime(startTime)
    val end = parseTime(endTime)
    val timeError = when {
        start == null || end == null -> "Indica horas válidas en formato HH:mm."
        start == end -> "El inicio y el fin no pueden coincidir."
        else -> null
    }
    val conflicts = state.weeklyTimes.filter { entry ->
        entry.id != existing?.id && entry.scheduleKind == scheduleKind &&
            (if (scheduleKind == "HABITUAL") entry.workerKind == workerKind && entry.workerId == workerId else entry.projectId == (projectId ?: 0L))
    }.filter { entry -> selectedDays.any { day ->
        val previousDay = if (day == 1) 7 else day - 1
        val nextDay = if (day == 7) 1 else day + 1
        val offset = when (entry.dayOfWeek) {
            day -> 0
            previousDay -> -1
            nextDay -> 1
            else -> null
        }
        offset != null && scheduleIntervalsOverlap(startTime, endTime, entry.startTime, entry.endTime, offset)
    } }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(if (scheduleKind == "APERTURA") "Horario de apertura" else "Horario habitual") }, text = {
        Column(Modifier.heightIn(max = 600.dp).fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ChoiceField("Tipo de horario", if (scheduleKind == "HABITUAL") "Horario habitual" else "Horario de apertura",
                listOf("Horario habitual", "Horario de apertura"), !saving) { scheduleKind = if (it == "Horario habitual") "HABITUAL" else "APERTURA" }
            if (scheduleKind == "HABITUAL") {
                ChoiceField("Tipo de trabajador", workerKind, listOf("EMPLEADO", "SUBCONTRATADO"), !saving) { workerKind = it; workerId = null }
                SelectionField("Trabajador *", workerId, workers, !saving) { workerId = it }
                Text("Horario habitual: días y horas previstos para trabajar. No necesita asociarse a un servicio o proyecto.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                SelectionField("Ámbito del horario", projectId ?: 0L, projectOptions, !saving) { projectId = it.takeIf { selected -> selected != 0L } }
                Text("Horario de apertura: cuándo está abierta la empresa o el establecimiento. Puedes aplicarlo a toda la empresa o elegir un servicio/local.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (projectId != null && projectOptions.none { it.first == projectId }) Text(
                    "El servicio o establecimiento vinculado ya no está disponible. Elige otro o selecciona «Toda la empresa».",
                    color = MaterialTheme.colorScheme.error
                )
            }
            Text("Puedes marcar varios días; añade otro tramo para dividir la jornada o registrar descansos.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            weekdays.forEach { (day, label) ->
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Checkbox(checked = day.value in selectedDays, enabled = !saving, onCheckedChange = { checked ->
                        selectedDays = if (checked) selectedDays + day.value else selectedDays - day.value
                    })
                    Text(label)
                }
            }
            TimeField("Desde", startTime, { startTime = it }, required = true, enabled = !saving, showErrors = attempted)
            TimeField("Hasta", endTime, { endTime = it }, required = true, enabled = !saving, showErrors = attempted, extraError = timeError)
            if (start != null && end != null && end < start) Text("Se interpreta como un horario nocturno que termina al día siguiente.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (conflicts.isNotEmpty()) Text("Aviso: ya hay un tramo que se solapa en uno o más días seleccionados. Puedes guardarlo si corresponde a una pausa o excepción.", color = MaterialTheme.colorScheme.error)
            (error ?: saveError)?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }, confirmButton = {
        Button(enabled = !saving && !state.loading, onClick = {
            attempted = true
            error = when {
                selectedDays.isEmpty() -> "Selecciona al menos un día."
                timeError != null -> timeError
                scheduleKind == "HABITUAL" && (workerId == null || workers.none { it.first == workerId }) -> "Selecciona un trabajador activo."
                scheduleKind == "APERTURA" && projectId != null && projectOptions.none { it.first == projectId } -> "Elige un ámbito de apertura disponible."
                else -> null
            }
            if (error == null) {
                val value = HomeWeeklyTime(id = existing?.id ?: 0, scheduleKind = scheduleKind,
                    workerKind = if (scheduleKind == "HABITUAL") workerKind else "",
                    workerId = if (scheduleKind == "HABITUAL") workerId!! else 0L,
                    projectId = if (scheduleKind == "APERTURA") projectId ?: 0L else 0L,
                    dayOfWeek = selectedDays.minOrNull() ?: 1, startTime = startTime, endTime = endTime)
                vm.save({ saveWeeklyTimeDays(existing?.id, value, selectedDays.toList()) }, onDismiss)
            }
        }) { Text(if (saving) "Guardando…" else if (existing == null) "Guardar horario" else "Guardar cambios") }
    }, dismissButton = { TextButton(enabled = !saving, onClick = onDismiss) { Text("Cancelar") } })
}

internal fun findShiftConflicts(candidate: HomeShift, existing: List<HomeShift>): List<HomeShift> = existing.filter { other ->
    if (candidate.exceptionKind == "PLANTILLA" || other.exceptionKind == "PLANTILLA") return@filter false
    // A day off conflicts with every shift on that date, regardless of its hours.
    if (candidate.exceptionKind.isNotBlank() || other.exceptionKind.isNotBlank()) {
        if (other.workerKind != candidate.workerKind || other.workerId != candidate.workerId ||
            (candidate.id != 0L && candidate.id == other.id)) return@filter false
        val special = if (candidate.exceptionKind.isNotBlank()) candidate else other
        val regular = if (special === candidate) other else candidate
        val day = runCatching { LocalDate.parse(special.startDate) }.getOrNull() ?: return@filter false
        return@filter regular.occursOn(day)
    }
    if ((other.id == candidate.id && candidate.id != 0L) || other.workerKind != candidate.workerKind || other.workerId != candidate.workerId) return@filter false
    val candidateStart = runCatching { LocalDate.parse(candidate.startDate) }.getOrNull() ?: return@filter false
    val candidateEnd = runCatching { LocalDate.parse(candidate.endDate) }.getOrNull() ?: return@filter false
    val otherStart = runCatching { LocalDate.parse(other.startDate) }.getOrNull() ?: return@filter false
    val otherEnd = runCatching { LocalDate.parse(other.endDate) }.getOrNull() ?: return@filter false
    val first = maxOf(candidateStart, otherStart.minusDays(1))
    val last = minOf(candidateEnd, otherEnd.plusDays(1))
    if (first > last) return@filter false
    var day = first
    // Both recurrences repeat every seven days. One full week covers every
    // weekday pairing, including shifts crossing midnight.
    val end = minOf(last, first.plusDays(7))
    var overlap = false
    while (!day.isAfter(end) && !overlap) {
        if (candidate.occursOn(day)) {
            val cStart = day.atTime(LocalTime.parse(candidate.startTime))
            val cEnd = shiftEnd(day, candidate.startTime, candidate.endTime)
            listOf(day.minusDays(1), day, day.plusDays(1)).forEach { otherDay ->
                if (!overlap && other.occursOn(otherDay)) {
                    val oStart = otherDay.atTime(LocalTime.parse(other.startTime))
                    val oEnd = shiftEnd(otherDay, other.startTime, other.endTime)
                    overlap = cStart < oEnd && oStart < cEnd
                }
            }
        }
        day = day.plusDays(1)
    }
    overlap
}

private fun shiftEnd(day: LocalDate, start: String, end: String): LocalDateTime {
    val time = LocalTime.parse(end)
    val date = if (time <= LocalTime.parse(start)) day.plusDays(1) else day
    return date.atTime(time)
}

private fun scheduleIntervalsOverlap(start: String, end: String, otherStart: String, otherEnd: String, otherDayOffset: Int): Boolean {
    val startMinutes = parseTime(start)?.toSecondOfDay()?.div(60) ?: return false
    val endValue = parseTime(end) ?: return false
    val otherStartValue = parseTime(otherStart) ?: return false
    val otherEndValue = parseTime(otherEnd) ?: return false
    val otherStartMinutes = otherStartValue.toSecondOfDay() / 60 + otherDayOffset * 1440
    val newEnd = endValue.toSecondOfDay() / 60 + if (endValue.toSecondOfDay() / 60 <= startMinutes) 1440 else 0
    val otherEndMinutes = otherEndValue.toSecondOfDay() / 60 + otherDayOffset * 1440 +
        if (otherEndValue.toSecondOfDay() / 60 <= otherStartValue.toSecondOfDay() / 60) 1440 else 0
    return startMinutes < otherEndMinutes && otherStartMinutes < newEnd
}
