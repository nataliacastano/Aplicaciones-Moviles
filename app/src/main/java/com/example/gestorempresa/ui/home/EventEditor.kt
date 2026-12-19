package com.example.gestorempresa.ui.home

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.gestorempresa.data.local.HomeEvent
import com.example.gestorempresa.data.local.eventTitleError
import com.example.gestorempresa.ui.advanced.forms.DateField
import com.example.gestorempresa.ui.advanced.forms.TimeField
import com.example.gestorempresa.ui.advanced.forms.dateError
import com.example.gestorempresa.ui.advanced.forms.parseTime
import java.time.LocalDate

@Composable
fun EventEditor(state: HomeWorkspaceState, vm: HomeWorkspaceViewModel, eventId: Long?, onBack: () -> Unit) {
    val existing = state.events.firstOrNull { it.id == eventId }
    val key = eventId ?: 0L
    var title by rememberSaveable(key) { mutableStateOf(existing?.title.orEmpty()) }
    var date by rememberSaveable(key) { mutableStateOf(existing?.date ?: LocalDate.now().toString()) }
    var allDay by rememberSaveable(key) { mutableStateOf(existing?.allDay ?: true) }
    var start by rememberSaveable(key) { mutableStateOf(existing?.startTime.orEmpty()) }
    var end by rememberSaveable(key) { mutableStateOf(existing?.endTime.orEmpty()) }
    var notes by rememberSaveable(key) { mutableStateOf(existing?.notes.orEmpty()) }
    var project by rememberSaveable(key) { mutableStateOf(existing?.projectId ?: 0L) }
    var worker by rememberSaveable(key) { mutableStateOf(existing?.let { e -> e.workerId?.let { "${e.workerKind}:$it" } }.orEmpty()) }
    var error by rememberSaveable(key) { mutableStateOf<String?>(null) }
    var titleChecked by rememberSaveable(key) { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    val saving by vm.saving.collectAsState()
    val saveError by vm.saveError.collectAsState()
    val workers = state.employees.map { "EMPLEADO:${it.id}" to "${it.nombre} ${it.apellidos}" } +
        state.subcontractors.map { "SUBCONTRATADO:${it.id}" to it.nombreComercial }
    var workerMenu by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TextButton(onClick = onBack) { Text("Volver") }
        Text(if (existing == null) "Añadir evento" else "Editar evento", style = MaterialTheme.typography.headlineSmall)
        val titleError = if (titleChecked) eventTitleError(title) else null
        OutlinedTextField(title, { title = it }, label = { Text("Título *") }, modifier = Modifier.fillMaxWidth(),
            singleLine = true, isError = titleError != null,
            supportingText = if (titleError != null) { { Text(titleError) } } else null)
        DateField("Fecha", date, { date = it }, required = true)
        Row { Checkbox(allDay, { allDay = it }); Text("Todo el día", Modifier.padding(12.dp)) }
        if (!allDay) {
            TimeField("Hora de inicio", start, { start = it })
            TimeField("Hora de fin", end, { end = it })
        }
        OutlinedTextField(notes, { notes = it }, label = { Text("Notas opcionales") }, modifier = Modifier.fillMaxWidth())
        SelectionField("Proyecto o servicio", project, listOf(0L to "Sin asociar") + state.projects.map { it.id to it.titulo }, !saving) { project = it }
        Box {
            OutlinedButton(onClick = { workerMenu = true }) { Text(workers.firstOrNull { it.first == worker }?.second ?: "Trabajador opcional") }
            DropdownMenu(expanded = workerMenu, onDismissRequest = { workerMenu = false }) {
                DropdownMenuItem(text = { Text("Sin asociar") }, onClick = { worker = ""; workerMenu = false })
                workers.forEach { (id, name) -> DropdownMenuItem(text = { Text(name) }, onClick = { worker = id; workerMenu = false }) }
            }
        }
        (error ?: saveError)?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Button(enabled = !saving, onClick = {
            titleChecked = true
            error = when {
                eventTitleError(title) != null -> null
                dateError(date, required = true) != null -> dateError(date, required = true)
                !allDay && (parseTime(start) == null || parseTime(end) == null || parseTime(end)!! <= parseTime(start)!!) -> "Indica horas válidas y una hora de fin posterior al inicio."
                else -> null
            }
            if (error == null && eventTitleError(title) == null) {
                val parts = worker.split(":")
                val value = HomeEvent(key, title.trim(), date, if (allDay) "" else start, if (allDay) "" else end,
                    allDay, notes.trim(), project.takeIf { it != 0L }, parts.firstOrNull().orEmpty(), parts.getOrNull(1)?.toLongOrNull())
                vm.save({ saveEvent(value) }, onBack)
            }
        }) { Text("Guardar evento") }
        if (existing != null) TextButton(onClick = { deleting = true }) { Text("Eliminar evento") }
    }
    if (deleting && existing != null) AlertDialog(onDismissRequest = { deleting = false }, title = { Text("¿Eliminar evento?") },
        confirmButton = { TextButton(onClick = { vm.save({ deleteEvent(existing.id) }) { deleting = false; onBack() } }) { Text("Eliminar") } },
        dismissButton = { TextButton(onClick = { deleting = false }) { Text("Cancelar") } })
}
