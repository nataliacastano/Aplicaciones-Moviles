package com.example.gestorempresa.ui.home.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.gestorempresa.ui.advanced.dates.DueItem
import com.example.gestorempresa.ui.home.SectionTitle
import java.time.format.DateTimeFormatter
import java.util.Locale

private val spanish = Locale.forLanguageTag("es-ES")
private val monthShort = DateTimeFormatter.ofPattern("MMM", spanish)
private val longDate = DateTimeFormatter.ofPattern("EEEE d 'de' MMMM", spanish)

/** «Próximos eventos»: hasta tres fechas reales (del calendario existente) y el enlace «Ver calendario». */
@Composable
fun UpcomingEventsSection(events: List<DueItem>, onOpenEvent: (DueItem) -> Unit, onOpenCalendar: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().testTag("home-events"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle("Próximos eventos")
        if (events.isEmpty()) {
            Text("No hay próximos eventos", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)) {
            events.forEachIndexed { index, event ->
                if (index > 0) HorizontalDivider(Modifier.padding(start = 72.dp), color = MaterialTheme.colorScheme.outlineVariant)
                EventRow(event) { onOpenEvent(event) }
            }
        }
        TextButton(onClick = onOpenCalendar) { Text("Ver calendario") }
    }
}

@Composable
private fun EventRow(event: DueItem, onClick: () -> Unit) {
    val dateText = event.date.format(longDate)
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(role = Role.Button, onClick = onClick)
        .semantics(mergeDescendants = true) { contentDescription = "$dateText. ${event.title}. ${event.kind.label}" }
        .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        // Fecha compacta tipo calendario: día grande y mes abreviado.
        Column(Modifier.widthIn(min = 44.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(event.date.dayOfMonth.toString(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary)
            Text(event.date.format(monthShort).replace(".", ""), style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Column(Modifier.weight(1f)) {
            Text(event.title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(listOf(event.kind.label, event.detail).filter(String::isNotBlank).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
