package com.example.gestorempresa.ui.home.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.gestorempresa.ui.home.SectionTitle
import com.example.gestorempresa.ui.home.formatSignedEuros
import com.example.gestorempresa.ui.home.movementAmountColor

/**
 * «Resumen económico» de Inicio: ingresos, gastos y balance de los movimientos registrados en [periodo].
 * El balance indica con palabra y flecha si es positivo o negativo, además del color.
 * Los costes calculados (horas y materiales) no se suman aquí: siguen en Estadísticas y en cada servicio.
 */
@Composable
fun BalanceCard(
    ingresosCents: Long,
    gastosCents: Long,
    periodo: String,
    onVerMovimientos: () -> Unit,
    onIngresos: () -> Unit = onVerMovimientos,
    onGastos: () -> Unit = onVerMovimientos,
    onPendientes: () -> Unit = onVerMovimientos,
    modifier: Modifier = Modifier
) {
    val balance = ingresosCents - gastosCents
    val (balanceWord, balanceColor) = when {
        balance > 0 -> "↑ Positivo" to movementAmountColor(true)
        balance < 0 -> "↓ Negativo" to movementAmountColor(false)
        else -> "En equilibrio" to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Column(modifier.fillMaxWidth().testTag("home-balance"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle("Resumen económico")
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (periodo.isNotBlank()) Text("$periodo · movimientos registrados", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                AmountLine("Ingresos", formatSignedEuros(ingresosCents), movementAmountColor(true))
                AmountLine("Gastos", formatSignedEuros(-gastosCents), movementAmountColor(false))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {
                    contentDescription = "Balance ${formatSignedEuros(balance)}, ${balanceWord.removePrefix("↑ ").removePrefix("↓ ")}"
                }, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Balance", style = MaterialTheme.typography.titleSmall)
                        Text(balanceWord, style = MaterialTheme.typography.labelMedium, color = balanceColor)
                    }
                    Text(formatSignedEuros(balance), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = balanceColor)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = onIngresos) { Text("Ingresos") }
            TextButton(onClick = onGastos) { Text("Gastos") }
            TextButton(onClick = onPendientes) { Text("Cobros pendientes") }
        }
        TextButton(onClick = onVerMovimientos) { Text("▤  Historial económico  ›") }
    }
}

@Composable
private fun AmountLine(label: String, amount: String, color: androidx.compose.ui.graphics.Color) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Text(amount, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = color)
    }
}
