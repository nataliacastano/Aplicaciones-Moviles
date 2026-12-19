package com.example.gestorempresa.ui.navigation

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewRecordSheet(onDismiss: () -> Unit, onSelect: (String) -> Unit) {
    val groups = listOf(
        "Economía" to listOf(Triple("Ingreso", "new-income", Icons.Outlined.AddCircle), Triple("Gasto", "new-expense", Icons.Outlined.Receipt)),
        "Trabajo" to listOf(Triple("Proyecto o servicio", "project-new", Icons.Outlined.Build),
            Triple("Trabajador", "employee-new", Icons.Outlined.Person), Triple("Horario laboral", "labor-calendar", Icons.Outlined.Schedule),
            Triple("Evento", "event-new", Icons.Outlined.Event)),
        "Recursos" to listOf(Triple("Material", "material-new", Icons.Outlined.Inventory),
            Triple("Proveedor", "supplier-new", Icons.Outlined.ShoppingCart), Triple("Subcontratista", "subcontractor-new", Icons.Outlined.AccountBox))
    )
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().testTag("new-record-sheet").verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Nuevo registro", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                TextButton(onClick = onDismiss) { Text("Cerrar") }
            }
            groups.forEach { (label, entries) ->
                Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                entries.chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEach { (name, route, icon) ->
                            OutlinedButton(onClick = { onSelect(route) }, modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp)) {
                                Icon(icon, null, Modifier.size(20.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(name, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}
