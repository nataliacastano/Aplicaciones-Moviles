package com.example.gestorempresa.ui.home

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.gestorempresa.data.local.HomeShift
import com.example.gestorempresa.data.local.HomeWeeklyTime
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun WorkerScheduleCard(state: HomeWorkspaceState, vm: HomeWorkspaceViewModel, kind: String, id: Long,
    onAssign: () -> Unit, onCalendar: () -> Unit) {
    val shifts = state.shifts.filter { it.workerKind == kind && it.workerId == id && it.exceptionKind != "PLANTILLA" }.sortedByDescending { it.startDate }
    val weekly = state.weeklyTimes.filter { it.scheduleKind == "HABITUAL" && it.workerKind == kind && it.workerId == id }.sortedBy { it.dayOfWeek }
    var editShift by remember { mutableStateOf<HomeShift?>(null) }
    var editWeekly by remember { mutableStateOf<HomeWeeklyTime?>(null) }
    var remove by rememberSaveable { mutableStateOf<String?>(null) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Horario laboral", style = MaterialTheme.typography.titleMedium)
            if (shifts.isEmpty() && weekly.isEmpty()) Text("Sin horario asignado.")
            else {
                weekly.forEach { entry ->
                    val day = DayOfWeek.of(entry.dayOfWeek).getDisplayName(TextStyle.FULL, Locale.forLanguageTag("es"))
                    Text("${day.replaceFirstChar(Char::uppercase)} · ${entry.startTime}–${entry.endTime} · Habitual")
                    Row {
                        TextButton(onClick = { editWeekly = entry }) { Text("Editar tramo") }
                        TextButton(onClick = { remove = "weekly:${entry.id}" }) { Text("Eliminar") }
                    }
                }
                shifts.forEach { shift ->
                    val project = state.projects.firstOrNull { it.id == shift.projectId }?.titulo ?: "Servicio"
                    Text("$project · ${shift.startDate} – ${shift.endDate}\n${shift.startTime}–${shift.endTime}" +
                        if (shift.exceptionKind.isNotBlank()) " · ${shift.exceptionKind}" else "")
                    Row {
                        TextButton(onClick = { editShift = shift }) { Text("Editar turno") }
                        TextButton(onClick = { remove = "shift:${shift.id}" }) { Text("Eliminar") }
                    }
                }
                OutlinedButton(onClick = onCalendar) { Text("Consultar calendario individual") }
            }
            Button(onClick = onAssign) { Text(if (shifts.isEmpty() && weekly.isEmpty()) "Asignar horario laboral" else "Añadir horario o excepción") }
            if (shifts.isEmpty() && weekly.isEmpty()) TextButton(onClick = onCalendar) { Text("Calendario individual") }
        }
    }
    editShift?.let { shift -> key(shift.id) {
        if (shift.exceptionKind.isNotBlank()) ScheduleExceptionEditor(shift, vm) { editShift = null }
        else ShiftEditorDialog(state, vm, shift, kind to id, null) { editShift = null }
    } }
    editWeekly?.let { entry -> key(entry.id) { WeeklyTimeDialog(state, vm, entry, kind to id, null) { editWeekly = null } } }
    remove?.let { target ->
        AlertDialog(onDismissRequest = { remove = null }, title = { Text("¿Eliminar horario?") },
            text = { Text("Se eliminará este tramo o turno planificado. Las horas trabajadas se conservan.") },
            confirmButton = { TextButton(onClick = {
                val parts = target.split(":")
                val recordId = parts[1].toLong()
                vm.save({ if (parts[0] == "weekly") deleteWeeklyTime(recordId) else deleteShift(recordId) }) { remove = null }
            }) { Text("Eliminar") } }, dismissButton = { TextButton(onClick = { remove = null }) { Text("Cancelar") } })
    }
}

@Composable
private fun ScheduleExceptionEditor(existing: HomeShift, vm: HomeWorkspaceViewModel, onDismiss: () -> Unit) {
    var date by rememberSaveable(existing.id) { mutableStateOf(existing.startDate) }
    var reason by rememberSaveable(existing.id) { mutableStateOf(existing.exceptionKind) }
    var start by rememberSaveable(existing.id) { mutableStateOf(existing.startTime) }
    var end by rememberSaveable(existing.id) { mutableStateOf(existing.endTime) }
    var error by remember { mutableStateOf<String?>(null) }
    val saving by vm.saving.collectAsState()
    val saveError by vm.saveError.collectAsState()
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Editar excepción de un día") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            com.example.gestorempresa.ui.advanced.forms.DateField("Fecha", date, { date = it }, required = true)
            ChoiceField("Motivo", reason, listOf("Vacaciones", "Festivo", "Permiso", "Día libre", "Cambio puntual"), !saving) { reason = it }
            if (reason == "Cambio puntual") {
                com.example.gestorempresa.ui.advanced.forms.TimeField("Entrada", start, { start = it }, required = true)
                com.example.gestorempresa.ui.advanced.forms.TimeField("Salida", end, { end = it }, required = true)
            }
            (error ?: saveError)?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }, confirmButton = {
        Button(enabled = !saving, onClick = {
            error = if (runCatching { java.time.LocalDate.parse(date) }.isFailure ||
                (reason == "Cambio puntual" && plannedMinutes(start, end) == null)) "Revisa la fecha y las horas." else null
            if (error == null) {
                val changed = existing.copy(startDate = date, endDate = date, exceptionKind = reason,
                    startTime = if (reason == "Cambio puntual") start else "00:00",
                    endTime = if (reason == "Cambio puntual") end else "00:00")
                vm.save({ updateShiftException(existing, changed) }, onDismiss)
            }
        }) { Text("Guardar cambios") }
    }, dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } })
}
