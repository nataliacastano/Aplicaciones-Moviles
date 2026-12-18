package com.example.gestorempresa.ui.home

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBox
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.material.icons.outlined.Create
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp
import com.example.gestorempresa.ui.navigation.OpcionMenu

/**
 * Opciones del menú lateral de Inicio.
 * Las rutas son las mismas que ya usaba HomeListsContent para cambiar de sección.
 */
fun homeMenuOptions(avisos: Int = 0, avisosUrgentes: Boolean = false): List<OpcionMenu> = listOf(
    OpcionMenu("home", "Inicio", Icons.Outlined.Home),
    // Gestión de la empresa
    OpcionMenu(CatalogKind.EMPLOYEES.name, CatalogKind.EMPLOYEES.title, Icons.Outlined.Person, separadorAntes = true),
    OpcionMenu(CatalogKind.SUBCONTRACTORS.name, CatalogKind.SUBCONTRACTORS.title, Icons.Outlined.AccountBox),
    OpcionMenu(CatalogKind.PROJECTS.name, CatalogKind.PROJECTS.title, Icons.Outlined.Build),
    OpcionMenu(CatalogKind.SUPPLIERS.name, CatalogKind.SUPPLIERS.title, Icons.Outlined.ShoppingCart),
    OpcionMenu(CatalogKind.MATERIALS.name, CatalogKind.MATERIALS.title, Icons.AutoMirrored.Outlined.List),
    // Economía y actividad diaria
    OpcionMenu("web-registration", "Registro rápido web", Icons.Outlined.Email),
    OpcionMenu("movements", "Movimientos", ReceiptIcon, separadorAntes = true),
    OpcionMenu("daily", "Parte diario", Icons.Outlined.Create),
    // Seguimiento y comunicación
    OpcionMenu("obligations", "Avisos", Icons.Outlined.Notifications, contador = avisos, urgente = avisosUrgentes, separadorAntes = true),
    OpcionMenu("tasks", "Tareas", Icons.Outlined.CheckCircle),
    OpcionMenu("assignments", "Zonas laborales", Icons.Outlined.LocationOn),
    OpcionMenu("messaging", "Mensajería", Icons.Outlined.Email),
    // Funciones avanzadas
    OpcionMenu("map", "Mapa", Icons.Outlined.Place, separadorAntes = true),
    OpcionMenu("stats", "Estadísticas", BarChartIcon),
    OpcionMenu("calendar", "Calendario", Icons.Outlined.DateRange),
    OpcionMenu("labor-calendar", "Calendario laboral", Icons.Outlined.DateRange)
)

/** Icono de gráfico de barras (no está en el paquete básico de iconos de Material). */
val BarChartIcon: ImageVector by lazy {
    ImageVector.Builder("BarChart", 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(5f, 9.2f); horizontalLineToRelative(3f); verticalLineTo(19f); horizontalLineTo(5f); close()
            moveTo(10.6f, 5f); horizontalLineToRelative(2.8f); verticalLineToRelative(14f); horizontalLineToRelative(-2.8f); close()
            moveTo(16.2f, 13f); horizontalLineTo(19f); verticalLineToRelative(6f); horizontalLineToRelative(-2.8f); close()
        }
    }.build()
}

/** Icono de justificante (ticket con líneas) para Movimientos. */
val ReceiptIcon: ImageVector by lazy {
    ImageVector.Builder("Receipt", 24.dp, 24.dp, 24f, 24f).apply {
        path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.8f, strokeLineJoin = StrokeJoin.Round) {
            moveTo(6f, 3f); lineTo(18f, 3f); lineTo(18f, 21f); lineTo(16f, 19.5f); lineTo(14f, 21f); lineTo(12f, 19.5f)
            lineTo(10f, 21f); lineTo(8f, 19.5f); lineTo(6f, 21f); close()
        }
        path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round) {
            moveTo(9f, 8f); lineTo(15f, 8f); moveTo(9f, 11.5f); lineTo(15f, 11.5f); moveTo(9f, 15f); lineTo(13f, 15f)
        }
    }.build()
}

/** Título que se muestra en la barra superior para la sección actual. */
fun homeMenuTitle(destination: String): String =
    homeMenuOptions().firstOrNull { it.ruta == destination }?.titulo ?: "Inicio"
