package com.example.gestorempresa.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.gestorempresa.BuildConfig
import com.example.gestorempresa.ui.advanced.dates.DueItem
import com.example.gestorempresa.ui.home.components.AttentionSection
import com.example.gestorempresa.ui.home.components.BalanceCard
import com.example.gestorempresa.ui.home.components.QuickActions
import com.example.gestorempresa.ui.home.components.UpcomingEventsSection
import java.time.LocalDate

/**
 * Inicio: panel de control sencillo. El título «Inicio» y la campana de alertas están en la barra superior.
 * Orden: resumen general · Requiere tu atención (solo si hay avisos) · Acciones rápidas · Próximos eventos ·
 * Resumen económico. Todos los datos salen de la base de datos de la empresa y se actualizan solos.
 *
 * Los parámetros anteriores (onParteDiario, onSectionClick…) se mantienen para no romper a quien los usa;
 * el parte diario sigue disponible desde el menú lateral y el calendario laboral.
 */
@Composable
fun HomeScreen(
    modifier: Modifier = Modifier,
    homeViewModel: HomeViewModel? = null,
    onObrasClick: () -> Unit = {},
    onEmpleadosClick: () -> Unit = {},
    onNuevaObra: () -> Unit = {},
    onAltaEmpleado: () -> Unit = {},
    onMovimiento: () -> Unit = {},
    onParteDiario: () -> Unit = {},
    onQuickRegistrationClick: () -> Unit = {},
    onAlertClick: (HomeAlert) -> Unit = {},
    stateOverride: HomeUiState? = null,
    onSectionClick: (String) -> Unit = {},
    onOpenAllAlerts: () -> Unit = {},
    calendarItems: List<DueItem> = emptyList(),
    onRetry: () -> Unit = {},
    onOpenEvent: (DueItem) -> Unit = {},
    onOpenCalendar: () -> Unit = { onSectionClick("calendar") },
    onOpenMovements: () -> Unit = { onSectionClick("movements") },
    onOpenIncome: () -> Unit = onOpenMovements,
    onOpenExpenses: () -> Unit = onOpenMovements,
    onOpenPending: () -> Unit = onOpenMovements,
    quickRegistrationAvailable: Boolean = BuildConfig.DEBUG || BuildConfig.QUICK_REGISTRATION_ENABLED,
    today: LocalDate = LocalDate.now()
) {
    val observedState = homeViewModel?.state?.collectAsStateWithLifecycle()?.value
    val uiState = stateOverride ?: observedState?.summary("", "") ?: HomeUiState()
    val events = remember(calendarItems, today, uiState.listaAlertas) {
        upcomingEvents(calendarItems.filterNot { event ->
            uiState.listaAlertas.any { alert -> alert.titulo == event.title && alert.descripcion.contains(event.date.toString()) }
        }, today)
    }

    LazyColumn(
        modifier = modifier.testTag("home-list").fillMaxSize().background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 0.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        // Resumen general, discreto, debajo del encabezado.
        item {
            Text(
                text = "${uiState.obrasActivas} ${if (uiState.obrasActivas == 1) "servicio/proyecto" else "servicios/proyectos"} · " +
                    "${uiState.trabajadoresAsignados} ${if (uiState.trabajadoresAsignados == 1) "trabajador asignado" else "trabajadores asignados"}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("home-overview")
            )
        }

        when {
            uiState.isLoading -> item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            uiState.error != null -> item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(uiState.error, color = MaterialTheme.colorScheme.error)
                    OutlinedButton(onClick = onRetry) { Text("Reintentar") }
                }
            }
            // Solo aparece cuando hay algo que resolver: sin avisos no ocupa espacio.
            uiState.listaAlertas.isNotEmpty() -> item {
                AttentionSection(uiState.listaAlertas, onAlertClick = onAlertClick, onOpenAll = onOpenAllAlerts, onOpenSection = onSectionClick)
            }
        }

        item {
            UpcomingEventsSection(events, onOpenEvent = onOpenEvent, onOpenCalendar = onOpenCalendar)
        }

        if (!uiState.isLoading && uiState.error == null) item {
            BalanceCard(
                ingresosCents = uiState.ingresosRegistradosCents,
                gastosCents = uiState.gastosRegistradosCents,
                periodo = uiState.periodoResumen,
                onVerMovimientos = onOpenMovements, onIngresos = onOpenIncome, onGastos = onOpenExpenses, onPendientes = onOpenPending
            )
        }

        item {
            SectionTitle("Acciones rápidas")
            Spacer(Modifier.height(8.dp))
            QuickActions(
                onNuevoServicio = onNuevaObra,
                onAnadirTrabajador = onAltaEmpleado,
                onRegistrarMovimiento = onMovimiento,
                onRegistroRapido = onQuickRegistrationClick,
                registroRapidoDisponible = quickRegistrationAvailable
            )
        }
    }
}

/** Título de sección de Inicio; se anuncia como encabezado para los lectores de pantalla. */
@Composable
internal fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground,
        modifier = modifier.semantics { heading() })
}

@androidx.compose.ui.tooling.preview.Preview(name = "Inicio", showBackground = true, widthDp = 393, heightDp = 852)
@Composable
private fun HomeScreenPreview() {
    MaterialTheme {
        HomeScreen(stateOverride = HomeUiState(obrasActivas = 3, trabajadoresAsignados = 5, ingresosRegistradosCents = 120_000,
            gastosRegistradosCents = 45_050, periodoResumen = "Diciembre de 2026",
            listaAlertas = listOf(HomeAlert(0, "Contrato de Ana", "Vence: 2026-12-12", AlertType.DOCUMENTACION))))
    }
}
