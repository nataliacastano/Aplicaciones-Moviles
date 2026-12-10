package com.example.gestorempresa.ui.home.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.gestorempresa.ui.home.HomeAlert
import com.example.gestorempresa.ui.home.SectionTitle

/** Un aviso de «Requiere tu atención»: una alerta concreta o un grupo de alertas del mismo tipo. */
data class AttentionItem(val text: String, val detail: String?, val urgent: Boolean, val alerts: List<HomeAlert>) {
    val destination: String? get() = alerts.firstOrNull()?.destino
}

private fun plural(count: Int, one: String, many: String) = "$count ${if (count == 1) one else many}"

/**
 * Agrupa las alertas (las mismas que cuenta la campana) por tipo y urgencia: «2 documentos próximos a caducar»,
 * «1 tarea atrasada»… Primero lo vencido y, dentro de eso, los grupos más numerosos. Si un grupo tiene una sola
 * alerta se muestra su nombre, para poder abrirla directamente.
 */
fun attentionItems(alerts: List<HomeAlert>): List<AttentionItem> =
    alerts.groupBy { (it.destino ?: "general") to it.urgente }.map { (key, group) ->
        val (destination, urgent) = key
        val n = group.size
        val text = when (destination) {
            "tasks" -> if (urgent) plural(n, "tarea atrasada", "tareas atrasadas") else plural(n, "tarea próxima", "tareas próximas")
            "obligations" -> if (urgent) plural(n, "aviso del personal vencido", "avisos del personal vencidos")
                else plural(n, "aviso del personal pendiente", "avisos del personal pendientes")
            "calendar" -> if (urgent) plural(n, "documento caducado", "documentos caducados")
                else plural(n, "documento próximo a caducar", "documentos próximos a caducar")
            "PROJECTS" -> if (urgent) plural(n, "servicio con la fecha de fin superada", "servicios con la fecha de fin superada")
                else plural(n, "servicio a punto de finalizar", "servicios a punto de finalizar")
            else -> plural(n, "aviso", "avisos")
        }
        val detail = if (n == 1) "${group.single().titulo} · ${group.single().descripcion}" else null
        AttentionItem(text, detail, urgent, group)
    }.sortedWith(compareByDescending<AttentionItem> { it.urgent }.thenByDescending { it.alerts.size }.thenBy { it.text })

/**
 * «Requiere tu atención»: como máximo tres filas sencillas (icono, texto breve y flecha) que abren el
 * apartado donde se resuelve cada aviso. Quien la usa solo la muestra si hay alertas.
 */
@Composable
fun AttentionSection(alerts: List<HomeAlert>, onAlertClick: (HomeAlert) -> Unit, onOpenAll: () -> Unit,
    onOpenSection: ((String) -> Unit)? = null, modifier: Modifier = Modifier) {
    val items = remember(alerts) { attentionItems(alerts) }
    Column(modifier.fillMaxWidth().testTag("home-attention"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle("Requiere tu atención")
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)) {
            items.take(3).forEachIndexed { index, item ->
                if (index > 0) HorizontalDivider(Modifier.padding(start = 52.dp), color = MaterialTheme.colorScheme.outlineVariant)
                AttentionRow(item) {
                    val destination = item.destination
                    if (item.alerts.size == 1 || onOpenSection == null || destination == null) onAlertClick(item.alerts.first())
                    else onOpenSection(destination)
                }
            }
        }
        if (alerts.size > 3) TextButton(onClick = onOpenAll) { Text("Ver todas las alertas") }
    }
}

@Composable
private fun AttentionRow(item: AttentionItem, onClick: () -> Unit) {
    val color = if (item.urgent) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        // El icono y la palabra «Vencido» indican la urgencia sin depender solo del color.
        Icon(if (item.urgent) Icons.Outlined.Warning else Icons.Outlined.Info, contentDescription = if (item.urgent) "Vencido" else "Pendiente", tint = color)
        Column(Modifier.weight(1f)) {
            Text(item.text.replaceFirstChar(Char::uppercase), style = MaterialTheme.typography.bodyLarge)
            item.detail?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
