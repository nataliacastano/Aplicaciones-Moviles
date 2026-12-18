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

/** Bounded weekly recurrence stored as a shift per worker and time interval. */
@Composable
fun WorkerScheduleDialog(state: HomeWorkspaceState, vm: HomeWorkspaceViewModel, initialWorker: Pair<String, Long>,
    onDismiss: () -> Unit, onCalendar: () -> Unit) {
    val workers = state.employees.filter { it.activo }.map { ("EMPLEADO" to it.id) to "${it.nombre} ${it.apellidos}" } +
        state.subcontractors.filter { it.activo }.map { ("SUBCONTRATADO" to it.id) to it.nombreComercial }
    var selected by rememberSaveable { mutableStateOf(listOf("${initialWorker.first}:${initialWorker.second}")) }
    var project by rememberSaveable { mutableStateOf(0L) }
    var start by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    var end by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    var weekly by rememberSaveable { mutableStateOf(false) }
    var days by rememberSaveable { mutableStateOf(listOf(LocalDate.now().dayOfWeek.value)) }
    var firstStart by rememberSaveable { mutableStateOf("08:00") }
    var firstEnd by rememberSaveable { mutableStateOf("15:00") }
    var split by rememberSaveable { mutableStateOf(false) }
    var secondStart by rememberSaveable { mutableStateOf("16:00") }
    var secondEnd by rememberSaveable { mutableStateOf("19:00") }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var complete by rememberSaveable { mutableStateOf(false) }
    val saving by vm.saving.collectAsState()
    val saveError by vm.saveError.collectAsState()
    val names = listOf("Lunes", "Martes", "Miércoles", "Jueves", "Viernes", "Sábado", "Domingo")
    val intervals = if (split) listOf(firstStart to firstEnd, secondStart to secondEnd) else listOf(firstStart to firstEnd)
    val a = runCatching { LocalDate.parse(start) }.getOrNull()
    val b = if (weekly) runCatching { LocalDate.parse(end) }.getOrNull() else a
    val validTimes = intervals.all { (s,e) -> parseTime(s) != null && parseTime(e) != null && s < e } &&
        (!split || firstEnd <= secondStart)
    val validRange = a != null && b != null && !b.isBefore(a) && b.toEpochDay() - a.toEpochDay() <= 366
    val candidates = if (validRange && validTimes && (!weekly || days.isNotEmpty())) selected.mapNotNull { key ->
        workers.firstOrNull { "${it.first.first}:${it.first.second}" == key }?.first
    }.flatMap { (kind,id) -> intervals.map { (s,e) ->
        HomeShift(workerKind = kind, workerId = id, projectId = project, startDate = start,
            endDate = b.toString(), weekdays = if (weekly) days.sorted().joinToString(",") else "", startTime = s, endTime = e)
    } } else emptyList()
    val conflicts = candidates.flatMap { findShiftConflicts(it, state.shifts) }.distinctBy { it.id }
    AlertDialog(onDismissRequest = { if (!saving) onDismiss() }, title = { Text(if (complete) "Horario guardado" else "Asignar horario laboral") },
        text = {
            if (complete) Text("Las asignaciones se han guardado en el calendario.")
            else Column(Modifier.heightIn(max = 540.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Trabajadores")
                workers.forEach { (worker, name) ->
                    val key = "${worker.first}:${worker.second}"
                    Row { Checkbox(key in selected, { checked -> selected = if (checked) selected + key else selected - key }); Text(name) }
                }
                SelectionField("Ámbito", project, listOf(0L to "Toda la empresa") + state.projects.map { it.id to it.titulo }, !saving) { project = it }
                DateField("Fecha inicial", start, { start = it }, required = true, enabled = !saving)
                Row { Checkbox(weekly, { weekly = it }); Text("Repetir semanalmente") }
                if (weekly) {
                    DateField("Fecha final", end, { end = it }, required = true, enabled = !saving)
                    names.forEachIndexed { index, name ->
                        Row { Checkbox(index + 1 in days, { checked -> days = if (checked) days + (index + 1) else days - (index + 1) }); Text(name) }
                    }
                }
                TimeField("Inicio del primer tramo", firstStart, { firstStart = it }, required = true)
                TimeField("Fin del primer tramo", firstEnd, { firstEnd = it }, required = true)
                Row { Checkbox(split, { split = it }); Text("Añadir segundo tramo") }
                if (split) {
                    TimeField("Inicio del segundo tramo", secondStart, { secondStart = it }, required = true)
                    TimeField("Fin del segundo tramo", secondEnd, { secondEnd = it }, required = true)
                }
                Text("Resumen · ${selected.size} trabajador(es) · ${if (weekly) "$start a $end" else start} · " +
                    intervals.joinToString { "${it.first}–${it.second}" })
                if (conflicts.isNotEmpty()) Text("Solapamientos: " + conflicts.joinToString { state.workerName(it.workerKind, it.workerId) }.let { it }, color = MaterialTheme.colorScheme.error)
                (error ?: saveError)?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        }, confirmButton = {
            Button(enabled = !saving, onClick = {
                if (complete) onDismiss()
                else {
                    error = when {
                        selected.isEmpty() || candidates.isEmpty() && validRange && validTimes && (!weekly || days.isNotEmpty()) -> "Selecciona trabajadores activos."
                        !validRange -> "Revisa las fechas. El intervalo máximo es de un año."
                        weekly && days.isEmpty() -> "Selecciona días de repetición."
                        !validTimes -> "Revisa las horas. Los tramos deben ser válidos y no solaparse."
                        conflicts.isNotEmpty() -> "Resuelve los solapamientos antes de guardar."
                        else -> null
                    }
                    if (error == null) vm.save({ saveShiftBatch(candidates) }) { complete = true }
                }
            }) { Text(if (complete) "Volver a la ficha" else "Guardar horario") }
        }, dismissButton = {
            TextButton(enabled = !saving, onClick = if (complete) onCalendar else onDismiss) { Text(if (complete) "Ver calendario" else "Cancelar") }
        })
}
