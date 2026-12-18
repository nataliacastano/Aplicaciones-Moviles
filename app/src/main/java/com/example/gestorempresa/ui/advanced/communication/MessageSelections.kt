package com.example.gestorempresa.ui.advanced.communication

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import com.example.gestorempresa.ui.home.HomeWorkspaceState
import java.text.Normalizer
import java.util.Locale

/** Una línea del borrador; los materiales manuales nunca se escriben en el catálogo. */
data class MaterialMessageLine(val id: Long?, val name: String, val quantity: String = "", val unit: String = "")

val materialLinesSaver: Saver<List<MaterialMessageLine>, Any> = listSaver(
    save = { lines -> lines.flatMap { listOf(it.id?.toString().orEmpty(), it.name, it.quantity, it.unit) } },
    restore = { fields -> fields.chunked(4).filter { it.size == 4 }.map {
        MaterialMessageLine(it[0].toLongOrNull(), it[1], it[2], it[3])
    } }
)

private fun searchKey(value: String) = Normalizer.normalize(value.trim(), Normalizer.Form.NFD)
    .replace(Regex("\\p{Mn}+"), "").lowercase(Locale.ROOT)

fun materialMatches(name: String, query: String) = searchKey(name).contains(searchKey(query))

fun toggleMaterial(lines: List<MaterialMessageLine>, id: Long, name: String, unit: String): List<MaterialMessageLine> =
    if (lines.any { it.id == id }) lines.filterNot { it.id == id }
    else lines + MaterialMessageLine(id, name, unit = unit)

fun validMessageQuantity(value: String): Boolean = value.isBlank() ||
    value.trim().replace(',', '.').toDoubleOrNull()?.let { it.isFinite() && it > 0 } == true

fun formatMaterialLines(lines: List<MaterialMessageLine>): String = lines.joinToString("\n") { line ->
    val amount = listOf(line.quantity.trim(), line.unit.trim()).filter { it.isNotBlank() }.joinToString(" ")
    "• ${line.name.trim()}" + if (amount.isBlank()) "" else " · $amount"
}

fun availableMessageServices(state: HomeWorkspaceState, projectId: Long?): List<Pair<Long, String>> {
    // Un proyecto no tiene servicios hijos en el modelo actual. Permite elegir del catálogo
    // al redactar un mensaje sin crear ninguna relación entre registros.
    val contextService = state.projects.firstOrNull { it.id == projectId && it.tipo == "SERVICIO" }
    return state.projects.filter { it.tipo == "SERVICIO" && (contextService == null || it.id == contextService.id) }
        .map { it.id to it.titulo }.distinctBy { it.first }
}

@Composable
fun MaterialMessageEditor(lines: List<MaterialMessageLine>, onChange: (List<MaterialMessageLine>) -> Unit, state: HomeWorkspaceState, supplierId: Long? = null) {
    var choosing by remember { mutableStateOf(false) }
    var manual by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Materiales del mensaje", style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = { choosing = true }) { Text("Del catálogo") }
            TextButton(onClick = { manual = true }) { Text("Añadir manual") }
        }
        lines.forEachIndexed { index, line ->
            key(line.id?.let { "catalog:$it" } ?: "manual:$index") {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        if (line.id == null) OutlinedTextField(line.name, { name -> onChange(lines.mapIndexed { i, l -> if (i == index) l.copy(name = name) else l }) }, Modifier.weight(1f), label = { Text("Material") }, singleLine = true)
                        else Text(line.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        TextButton(onClick = { onChange(lines.filterIndexed { i, _ -> i != index }) }) { Text("Quitar") }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(line.quantity, { q -> onChange(lines.mapIndexed { i, l -> if (i == index) l.copy(quantity = q) else l }) },
                            Modifier.weight(1f), label = { Text("Cantidad") }, singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            isError = !validMessageQuantity(line.quantity))
                        OutlinedTextField(line.unit, { u -> onChange(lines.mapIndexed { i, l -> if (i == index) l.copy(unit = u) else l }) },
                            Modifier.weight(1f), label = { Text("Unidad") }, singleLine = true)
                    }
                }
            }
        }
    }
    if (choosing) {
        var query by remember { mutableStateOf("") }
        AlertDialog(onDismissRequest = { choosing = false }, title = { Text("Materiales del catálogo") }, text = {
            Column {
                OutlinedTextField(query, { query = it }, label = { Text("Buscar material") }, singleLine = true)
                val matches = state.materials.filter { materialMatches(it.nombreMaterial, query) }.sortedBy { if (it.proveedorId == supplierId) 0 else 1 }
                if (matches.isEmpty()) Text("No hay materiales que coincidan.")
                LazyColumn(Modifier.heightIn(max = 280.dp)) {
                    items(matches, key = { it.id }) { material ->
                        val selected = lines.any { it.id == material.id }
                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Checkbox(selected, { onChange(toggleMaterial(lines, material.id, material.nombreMaterial, material.unidadMedida)) })
                            TextButton(onClick = { onChange(toggleMaterial(lines, material.id, material.nombreMaterial, material.unidadMedida)) }) {
                                Text(listOf(material.nombreMaterial, material.unidadMedida, if (material.proveedorId == supplierId) "Vinculado" else "").filter { it.isNotBlank() }.joinToString(" · "))
                            }
                        }
                    }
                }
            }
        }, confirmButton = { TextButton(onClick = { choosing = false }) { Text("Listo") } })
    }
    if (manual) {
        var name by remember { mutableStateOf("") }
        var quantity by remember { mutableStateOf("") }
        var unit by remember { mutableStateOf("") }
        AlertDialog(onDismissRequest = { manual = false }, title = { Text("Material manual") }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Nombre o descripción") }, singleLine = true)
                OutlinedTextField(quantity, { quantity = it }, label = { Text("Cantidad (opcional)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), isError = !validMessageQuantity(quantity))
                OutlinedTextField(unit, { unit = it }, label = { Text("Unidad (opcional)") }, singleLine = true)
                Text("Solo se añadirá a este mensaje.", style = MaterialTheme.typography.bodySmall)
            }
        }, confirmButton = { TextButton(enabled = name.isNotBlank() && validMessageQuantity(quantity), onClick = {
            onChange(lines + MaterialMessageLine(null, name.trim(), quantity.trim(), unit.trim())); manual = false
        }) { Text("Añadir") } }, dismissButton = { TextButton(onClick = { manual = false }) { Text("Cancelar") } })
    }
}

@Composable
fun ServiceMessageEditor(selected: List<Long>, onChange: (List<Long>) -> Unit, state: HomeWorkspaceState, projectId: Long?, onCreateService: (() -> Unit)? = null) {
    var query by remember { mutableStateOf("") }
    val services = availableMessageServices(state, projectId)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Servicios del catálogo", style = MaterialTheme.typography.titleSmall)
        if (services.isEmpty()) Text("No hay servicios disponibles aquí. Puedes crearlos desde Servicios y proyectos.",
            style = MaterialTheme.typography.bodySmall)
        if (services.isEmpty() && onCreateService != null) TextButton(onClick = onCreateService) { Text("Crear servicio") }
        if (services.isNotEmpty()) {
            OutlinedTextField(query, { query = it }, label = { Text("Buscar servicio") }, singleLine = true)
            val matches = services.filter { materialMatches(it.second, query) }
            if (matches.isEmpty()) Text("No hay coincidencias.")
            LazyColumn(Modifier.heightIn(max = 180.dp)) {
                items(matches, key = { it.first }) { service ->
                    val checked = service.first in selected
                    val toggle = { onChange(if (checked) selected - service.first else selected + service.first) }
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Checkbox(checked, { toggle() })
                        TextButton(onClick = toggle) { Text(service.second) }
                    }
                }
            }
        }
        selected.forEach { id ->
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text(services.firstOrNull { it.first == id }?.second ?: "Servicio no disponible", Modifier.weight(1f))
                TextButton(onClick = { onChange(selected - id) }) { Text("Quitar") }
            }
        }
    }
}
