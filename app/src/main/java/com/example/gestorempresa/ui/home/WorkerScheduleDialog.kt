package com.example.gestorempresa.ui.home

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.gestorempresa.data.local.HomeShift
import com.example.gestorempresa.ui.advanced.forms.DateField
import com.example.gestorempresa.ui.advanced.forms.TimeField
import com.example.gestorempresa.ui.advanced.forms.parseTime
import java.time.LocalDate

private val scheduleDays = listOf("Lunes", "Martes", "Miércoles", "Jueves", "Viernes", "Sábado", "Domingo")
private data class DayPlan(val active: Boolean = false, val start: String = "08:00", val end: String = "15:00",
    val split: Boolean = false, val start2: String = "16:00", val end2: String = "19:00")

internal fun plannedMinutes(start: String, end: String): Int? {
    val a = parseTime(start) ?: return null
    val b = parseTime(end) ?: return null
    return if (b > a) (b.toSecondOfDay() - a.toSecondOfDay()) / 60 else null
}

/** Weekly plans are stored as bounded recurrences, never as one row per calendar day. */
@Composable
fun WorkerScheduleDialog(state: HomeWorkspaceState, vm: HomeWorkspaceViewModel, initialWorker: Pair<String, Long>,
    onDismiss: () -> Unit, onCalendar: () -> Unit) {
    val workers = state.employees.filter { it.activo }.map { ("EMPLEADO" to it.id) to "${it.nombre} ${it.apellidos}" } +
        state.subcontractors.filter { it.activo }.map { ("SUBCONTRATADO" to it.id) to it.nombreComercial }
    var selected by remember { mutableStateOf(setOf(initialWorker)) }
    var project by rememberSaveable { mutableStateOf(0L) }
    var start by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    var end by rememberSaveable { mutableStateOf(LocalDate.now().plusMonths(1).toString()) }
    var indefinite by rememberSaveable { mutableStateOf(true) }
    var plans by remember { mutableStateOf(List(7) { DayPlan(active = it < 5) }) }
    var expanded by rememberSaveable { mutableStateOf(0) }
    var copyDay by rememberSaveable { mutableStateOf(false) }
    var copyTargets by remember { mutableStateOf(setOf<Int>()) }
    var templateName by rememberSaveable { mutableStateOf("") }
    var templatePick by rememberSaveable { mutableStateOf(false) }
    var replaceTemplate by rememberSaveable { mutableStateOf(false) }
    var exception by rememberSaveable { mutableStateOf(false) }
    var exceptionDate by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    var exceptionKind by rememberSaveable { mutableStateOf("Vacaciones") }
    var exceptionStart by rememberSaveable { mutableStateOf("08:00") }
    var exceptionEnd by rememberSaveable { mutableStateOf("15:00") }
    var editingExceptionId by rememberSaveable { mutableStateOf<Long?>(null) }
    var deletingExceptionId by rememberSaveable { mutableStateOf<Long?>(null) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    val saving by vm.saving.collectAsState()
    fun change(index: Int, plan: DayPlan) { plans = plans.toMutableList().also { it[index] = plan } }
    val minutes = plans.filter { it.active }.map { p ->
        val first = plannedMinutes(p.start, p.end)
        val second = if (p.split) plannedMinutes(p.start2, p.end2) else 0
        if (first == null || second == null || (p.split && p.end > p.start2)) null else first + second
    }
    AlertDialog(onDismissRequest = { if (!saving) onDismiss() }, title = { Text("Horario semanal") }, text = {
        Column(Modifier.heightIn(max = 540.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Trabajadores")
            workers.forEach { (worker, name) ->
                Row { Checkbox(worker in selected, { selected = if (it) selected + worker else selected - worker }); Text(name) }
            }
            SelectionField("Ámbito", project, listOf(0L to "Toda la empresa") + state.projects.map { it.id to it.titulo }, !saving) { project = it }
            DateField("Desde", start, { start = it }, required = true, enabled = !saving)
            Row { Checkbox(indefinite, { indefinite = it }); Text("Indefinido") }
            if (!indefinite) DateField("Hasta", end, { end = it }, required = true, enabled = !saving)
            val templates = state.shifts.filter { it.templateName.isNotBlank() && it.exceptionKind == "PLANTILLA" }
                .groupBy { it.templateName }
            if (templates.isNotEmpty()) TextButton(onClick = { templatePick = !templatePick }) { Text("Usar plantilla") }
            if (templatePick) templates.forEach { (name, shifts) ->
                TextButton(onClick = {
                    plans = List(7) { i ->
                        val day = shifts.filter { it.weekdays == (i + 1).toString() }.sortedBy { it.startTime }
                        if (day.isEmpty()) DayPlan() else DayPlan(true, day[0].startTime, day[0].endTime,
                            day.size > 1, day.getOrNull(1)?.startTime ?: "16:00", day.getOrNull(1)?.endTime ?: "19:00")
                    }
                    templatePick = false
                }) { Text(name) }
            }
            OutlinedTextField(templateName, { templateName = it.take(60) }, label = { Text("Nombre de plantilla (opcional)") }, singleLine = true)
            if (templateName.isNotBlank()) TextButton(enabled = !saving && minutesPlaceholder(plans), onClick = {
                if (templates.containsKey(templateName.trim()) && !replaceTemplate) replaceTemplate = true
                else {
                    val rows = plans.flatMapIndexed { i, p -> if (!p.active) emptyList() else
                        (listOf(p.start to p.end) + if (p.split) listOf(p.start2 to p.end2) else emptyList()).map { (s,e) ->
                            HomeShift(workerKind = "PLANTILLA", workerId = 0, projectId = 0, startDate = "2000-01-01",
                                endDate = "2000-01-01", weekdays = (i + 1).toString(), startTime = s, endTime = e,
                                templateName = templateName.trim(), exceptionKind = "PLANTILLA")
                        } }
                    vm.save({ replaceShiftTemplate(templateName.trim(), rows) }) { templateName = ""; error = null; replaceTemplate = false }
                }
            }) { Text("Guardar plantilla") }
            TextButton(onClick = { exception = !exception }) { Text(if (exception) "Ocultar excepción" else "Añadir excepción de un día") }
            if (exception) {
                DateField("Día de excepción", exceptionDate, { exceptionDate = it }, required = true, enabled = !saving)
                ChoiceField("Motivo", exceptionKind, listOf("Vacaciones", "Festivo", "Permiso", "Día libre", "Cambio puntual"), !saving) { exceptionKind = it }
                if (exceptionKind == "Cambio puntual") {
                    TimeField("Entrada puntual", exceptionStart, { exceptionStart = it }, required = true)
                    TimeField("Salida puntual", exceptionEnd, { exceptionEnd = it }, required = true)
                }
                TextButton(enabled = !saving, onClick = {
                    if (runCatching { LocalDate.parse(exceptionDate) }.isFailure || selected.isEmpty() ||
                        (exceptionKind == "Cambio puntual" && plannedMinutes(exceptionStart, exceptionEnd) == null)) error = "Selecciona un día, trabajadores y horas válidas."
                    else if (editingExceptionId != null) {
                        val old = state.shifts.firstOrNull { it.id == editingExceptionId }
                        if (old == null) error = "La excepción ya no existe."
                        else {
                            val changed = old.copy(startDate = exceptionDate, endDate = exceptionDate, exceptionKind = exceptionKind,
                                startTime = if (exceptionKind == "Cambio puntual") exceptionStart else "00:00",
                                endTime = if (exceptionKind == "Cambio puntual") exceptionEnd else "00:00")
                            vm.save({ updateShiftException(old, changed) }) { editingExceptionId = null; exception = false; error = null }
                        }
                    } else {
                        val rows = selected.map { (kind, id) -> HomeShift(workerKind = kind, workerId = id, projectId = project,
                            startDate = exceptionDate, endDate = exceptionDate,
                            startTime = if (exceptionKind == "Cambio puntual") exceptionStart else "00:00",
                            endTime = if (exceptionKind == "Cambio puntual") exceptionEnd else "00:00",
                            exceptionKind = exceptionKind) }
                        if (rows.any { row -> state.shifts.any { it.exceptionKind.isNotBlank() && it.exceptionKind != "PLANTILLA" &&
                                it.workerKind == row.workerKind && it.workerId == row.workerId && it.startDate == row.startDate } })
                            error = "Ya existe una excepción para ese trabajador y día. Edítala desde el calendario."
                        else vm.save({ saveShiftExceptions(rows) }) { exception = false; error = null }
                    }
                }) { Text(if (editingExceptionId == null) "Guardar excepción" else "Guardar cambios") }
                if (editingExceptionId != null) TextButton(onClick = { editingExceptionId = null }) { Text("Cancelar edición") }
                state.shifts.filter { it.exceptionKind.isNotBlank() && it.exceptionKind != "PLANTILLA" &&
                    (it.workerKind to it.workerId) in selected }.sortedBy { it.startDate }.forEach { item ->
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Text("${item.startDate} · ${item.exceptionKind}", Modifier.weight(1f))
                        TextButton(onClick = { exceptionDate = item.startDate; exceptionKind = item.exceptionKind
                            if (item.exceptionKind == "Cambio puntual") { exceptionStart = item.startTime; exceptionEnd = item.endTime }
                            editingExceptionId = item.id }, enabled = !saving) { Text("Editar") }
                        TextButton(onClick = { deletingExceptionId = item.id }, enabled = !saving) { Text("Eliminar") }
                    }
                }
            }
            plans.forEachIndexed { index, plan ->
                Row { Checkbox(plan.active, { change(index, plan.copy(active = it)) })
                    TextButton(onClick = { expanded = if (expanded == index) -1 else index }) { Text(scheduleDays[index]) } }
                if (expanded == index && plan.active) {
                    TimeField("Entrada", plan.start, { change(index, plan.copy(start = it)) }, required = true)
                    TimeField("Salida", plan.end, { change(index, plan.copy(end = it)) }, required = true)
                    Row { Checkbox(plan.split, { change(index, plan.copy(split = it)) }); Text("Segundo tramo") }
                    if (plan.split) {
                        TimeField("Segunda entrada", plan.start2, { change(index, plan.copy(start2 = it)) }, required = true)
                        TimeField("Segunda salida", plan.end2, { change(index, plan.copy(end2 = it)) }, required = true)
                    }
                    TextButton(onClick = { copyTargets = emptySet(); copyDay = true }) { Text("Copiar a otros días") }
                }
            }
            Text("Total semanal: ${minutes.filterNotNull().sum() / 60.0} h")
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }, confirmButton = {
        Button(enabled = !saving, onClick = {
            val a = runCatching { LocalDate.parse(start) }.getOrNull()
            val b = if (indefinite) LocalDate.of(9999, 12, 31) else runCatching { LocalDate.parse(end) }.getOrNull()
            val rows = if (a != null && b != null && b >= a) selected.flatMap { (kind, id) ->
                plans.flatMapIndexed { index, p ->
                    if (!p.active) emptyList() else (listOf(p.start to p.end) + if (p.split) listOf(p.start2 to p.end2) else emptyList()).map { (s,e) ->
                    HomeShift(workerKind = kind, workerId = id, projectId = project, startDate = start,
                            endDate = b.toString(), weekdays = (index + 1).toString(), startTime = s, endTime = e)
                    }
                }
            } else emptyList()
            error = when {
                selected.isEmpty() -> "Selecciona trabajadores."
                a == null || b == null || b < a -> "Revisa las fechas de vigencia."
                minutes.isEmpty() || minutes.any { it == null } || rows.isEmpty() -> "Revisa los días y los tramos."
                rows.any { findShiftConflicts(it, state.shifts).isNotEmpty() } -> "Hay horarios que se solapan. Revisa las asignaciones existentes."
                else -> null
            }
            if (error == null) vm.save({ saveShiftBatch(rows) }, onDismiss)
        }) { Text("Guardar horario") }
    }, dismissButton = { TextButton(enabled = !saving, onClick = onDismiss) { Text("Cancelar") } })
    deletingExceptionId?.let { id ->
        AlertDialog(onDismissRequest = { deletingExceptionId = null }, title = { Text("¿Eliminar excepción?") },
            text = { Text("El horario habitual se conservará.") }, confirmButton = {
                TextButton(enabled = !saving, onClick = { vm.save({ deleteShift(id) }) { deletingExceptionId = null } }) { Text("Eliminar") }
            }, dismissButton = { TextButton(onClick = { deletingExceptionId = null }) { Text("Cancelar") } })
    }
    if (replaceTemplate) AlertDialog(onDismissRequest = { replaceTemplate = false }, title = { Text("¿Actualizar plantilla?") },
        text = { Text("Se sustituirá la plantilla guardada. Los horarios asignados se conservarán.") },
        confirmButton = { TextButton(onClick = {
            val name = templateName.trim()
            val rows = plans.flatMapIndexed { i, p -> if (!p.active) emptyList() else
                (listOf(p.start to p.end) + if (p.split) listOf(p.start2 to p.end2) else emptyList()).map { (s,e) ->
                    HomeShift(workerKind = "PLANTILLA", workerId = 0, projectId = 0, startDate = "2000-01-01",
                        endDate = "2000-01-01", weekdays = (i + 1).toString(), startTime = s, endTime = e,
                        templateName = name, exceptionKind = "PLANTILLA")
                } }
            vm.save({ replaceShiftTemplate(name, rows) }) { templateName = ""; replaceTemplate = false; error = null }
        }) { Text("Actualizar") } }, dismissButton = { TextButton(onClick = { replaceTemplate = false }) { Text("Cancelar") } })
    if (copyDay && expanded in plans.indices) AlertDialog(onDismissRequest = { copyDay = false }, title = { Text("Copiar horario") },
        text = { Column { scheduleDays.forEachIndexed { index, day ->
            if (index != expanded) Row { Checkbox(index in copyTargets, { copyTargets = if (it) copyTargets + index else copyTargets - index }); Text(day) }
        } } }, confirmButton = {
            TextButton(enabled = copyTargets.isNotEmpty(), onClick = { val p = plans[expanded]; plans = plans.mapIndexed { i, old -> if (i in copyTargets) p else old }; copyDay = false }) { Text("Copiar") }
        }, dismissButton = { TextButton(onClick = { copyDay = false }) { Text("Cancelar") } })
}

private fun minutesPlaceholder(plans: List<DayPlan>): Boolean = plans.any { it.active } && plans.filter { it.active }.all {
    plannedMinutes(it.start, it.end) != null && (!it.split || plannedMinutes(it.start2, it.end2) != null && it.end <= it.start2)
}
