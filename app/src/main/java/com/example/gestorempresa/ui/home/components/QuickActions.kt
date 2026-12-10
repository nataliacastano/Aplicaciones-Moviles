package com.example.gestorempresa.ui.home.components

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddCircle
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.gestorempresa.ui.quickregistration.ComputerOutlineIcon

/**
 * Las cuatro acciones más habituales en una cuadrícula de 2 × 2. Los textos pueden ocupar dos líneas
 * (no se cortan con fuentes grandes) y cada botón mide al menos 64 dp de alto, cómodo de pulsar.
 * «Registro rápido desde ordenador» abre la función que ya existe, con el mismo estilo que las demás.
 */
@Composable
fun QuickActions(
    onNuevoServicio: () -> Unit,
    onAnadirTrabajador: () -> Unit,
    onRegistrarMovimiento: () -> Unit,
    onRegistroRapido: () -> Unit,
    modifier: Modifier = Modifier,
    registroRapidoDisponible: Boolean = true
) {
    val tint = MaterialTheme.colorScheme.primary
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QuickActionTile("Nuevo servicio", Modifier.weight(1f), onNuevoServicio) {
                Icon(Icons.Outlined.AddCircle, contentDescription = null, tint = tint)
            }
            QuickActionTile("Añadir trabajador", Modifier.weight(1f), onAnadirTrabajador) {
                Icon(Icons.Outlined.Person, contentDescription = null, tint = tint)
            }
        }
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QuickActionTile("Registrar movimiento", Modifier.weight(1f), onRegistrarMovimiento) {
                Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                    Text("€", color = tint, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
            }
            if (registroRapidoDisponible) QuickActionTile("Registro rápido desde ordenador", Modifier.weight(1f).testTag("quick-registration-entry"), onRegistroRapido) {
                ComputerOutlineIcon(tint = tint)
            } else Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun QuickActionTile(text: String, modifier: Modifier, onClick: () -> Unit, icon: @Composable () -> Unit) {
    OutlinedCard(onClick = onClick, modifier = modifier.fillMaxHeight().heightIn(min = 64.dp)) {
        Row(Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            icon()
            Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}
