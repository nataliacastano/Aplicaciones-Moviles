package com.example.gestorempresa.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.ui.platform.LocalContext
import com.example.gestorempresa.ui.quickregistration.openQuickRegistrationWeb
import android.content.Intent
import android.provider.Settings
import com.example.gestorempresa.ui.advanced.dates.DueDateNotifications
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.gestorempresa.BuildConfig
import com.example.gestorempresa.domain.settings.AjustesApp
import com.example.gestorempresa.domain.settings.TemaApp
import com.example.gestorempresa.ui.settings.components.SettingsInfoRow
import com.example.gestorempresa.ui.settings.components.SettingsRadioRow
import com.example.gestorempresa.ui.settings.components.SettingsSection
import com.example.gestorempresa.ui.settings.components.SettingsSwitchRow
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Pantalla de Ajustes conectada a su ViewModel.
 * [onAbrirPerfil] y [onCerrarSesion] los proporciona la navegación principal.
 */
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onAbrirPerfil: () -> Unit,
    onCerrarSesion: () -> Unit,
    modifier: Modifier = Modifier,
    seccionInicial: String? = null
) {
    val state by viewModel.ui.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var notifications by remember { mutableStateOf(DueDateNotifications.canNotify(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { notifications = DueDateNotifications.canNotify(context) }
    SettingsContent(
        state = state,
        onAvisosVencimientos = viewModel::cambiarAvisosVencimientos,
        onDiasAntelacion = viewModel::cambiarDiasAntelacion,
        onAvisosTareas = viewModel::cambiarAvisosTareas,
        onTema = viewModel::cambiarTema,
        onCambiarPassword = viewModel::solicitarCambioPassword,
        onAbrirPerfil = onAbrirPerfil,
        onCerrarSesion = onCerrarSesion,
        onMensajeMostrado = viewModel::mensajeMostrado,
        modifier = modifier, seccionInicial = seccionInicial, notificacionesPermitidas = notifications,
        onAbrirNotificacionesSistema = {
            context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
        }
    )
}

/** Dibuja la pantalla a partir del estado. No conoce el ViewModel, por eso se puede previsualizar. */
@Composable
fun SettingsContent(
    state: SettingsUiState,
    onAvisosVencimientos: (Boolean) -> Unit,
    onDiasAntelacion: (Int) -> Unit,
    onAvisosTareas: (Boolean) -> Unit,
    onTema: (TemaApp) -> Unit,
    onCambiarPassword: () -> Unit,
    onAbrirPerfil: () -> Unit,
    onCerrarSesion: () -> Unit,
    onMensajeMostrado: () -> Unit,
    modifier: Modifier = Modifier,
    seccionInicial: String? = null,
    notificacionesPermitidas: Boolean = true,
    onAbrirNotificacionesSistema: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val securityAnchor = remember { BringIntoViewRequester() }
    val notificationsAnchor = remember { BringIntoViewRequester() }
    LaunchedEffect(seccionInicial, state.cargando) {
        if (!state.cargando) when (seccionInicial) {
            "security" -> securityAnchor.bringIntoView()
            "notifications" -> notificationsAnchor.bringIntoView()
        }
    }
    LaunchedEffect(state.mensaje) {
        state.mensaje?.let {
            snackbar.showSnackbar(it)
            onMensajeMostrado()
        }
    }

    // Diálogos de confirmación para las acciones importantes.
    var confirmarCierre by rememberSaveable { mutableStateOf(false) }
    var confirmarPassword by rememberSaveable { mutableStateOf(false) }
    var mostrarGuia by rememberSaveable { mutableStateOf(false) }
    var mostrarAyuda by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbar) },
        contentWindowInsets = WindowInsets(0) // los márgenes del sistema los pone la navegación principal
    ) { padding ->
        // Mientras se leen los ajustes guardados no se muestran las opciones, para no cambiar valores aún sin cargar.
        if (state.cargando) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            return@Scaffold
        }
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text("Ajustes", style = MaterialTheme.typography.headlineMedium)
            OutlinedButton(onClick = { openQuickRegistrationWeb(context) }, modifier = Modifier.fillMaxWidth()) { Text("Abrir Registro rápido web") }
            OutlinedButton(onClick = { mostrarGuia = true }) { Text("Guía de uso") }
            TextButton(onClick = { mostrarAyuda = true }) { Text("ⓘ Centro de ayuda") }
            Column(Modifier.bringIntoViewRequester(notificationsAnchor)) {
                SeccionNotificaciones(state.ajustes, onAvisosVencimientos, onDiasAntelacion, onAvisosTareas)
                if (!notificacionesPermitidas) Text("Las notificaciones están desactivadas en Android.")
                onAbrirNotificacionesSistema?.let { action ->
                    TextButton(onClick = action) { Text("Ajustes de notificaciones de Android") }
                }
            }
            if (state.guardando) LinearProgressIndicator(Modifier.fillMaxWidth())
            SeccionPreferencias(state.ajustes.tema, onTema)
            SeccionCuenta(state, onAbrirPerfil)
            Column(Modifier.bringIntoViewRequester(securityAnchor)) { SeccionSeguridad(
                state = state,
                onCambiarPassword = { confirmarPassword = true },
                onCerrarSesion = { confirmarCierre = true }
            ) }
            Text(
                "GestiPro · versión ${BuildConfig.VERSION_NAME}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    if (confirmarPassword) {
        AlertDialog(
            onDismissRequest = { confirmarPassword = false },
            title = { Text("Cambiar contraseña") },
            text = { Text("Te enviaremos un correo a ${state.email} con un enlace para elegir una contraseña nueva.") },
            confirmButton = { Button(onClick = { confirmarPassword = false; onCambiarPassword() }) { Text("Enviar correo") } },
            dismissButton = { TextButton(onClick = { confirmarPassword = false }) { Text("Cancelar") } }
        )
    }
    if (confirmarCierre) {
        AlertDialog(
            onDismissRequest = { confirmarCierre = false },
            title = { Text("¿Cerrar sesión?") },
            text = { Text("Tendrás que volver a introducir tu correo y contraseña para entrar.") },
            confirmButton = { Button(onClick = { confirmarCierre = false; onCerrarSesion() }) { Text("Cerrar sesión") } },
            dismissButton = { TextButton(onClick = { confirmarCierre = false }) { Text("Cancelar") } }
        )
    }
    if (mostrarAyuda) {
        val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
        val email = "gestionamostuempresa26@gmail.com"
        var aviso by remember { mutableStateOf<String?>(null) }
        AlertDialog(onDismissRequest = { mostrarAyuda = false }, title = { Text("Centro de ayuda") },
            text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("¿Necesitas ayuda con GestiPro? Si tienes algún problema, duda o sugerencia, no dudes en ponerte en contacto con nosotros. Estaremos encantados de ayudarte.")
                Text(email)
                TextButton(onClick = {
                    val intent = Intent(Intent.ACTION_SENDTO, android.net.Uri.parse("mailto:" + email))
                        .putExtra(Intent.EXTRA_SUBJECT, "Consulta sobre GestiPro")
                    runCatching { context.startActivity(intent) }.onFailure { aviso = "No hay una aplicación de correo compatible. Copia la dirección." }
                }) { Text("Contactar por correo electrónico") }
                TextButton(onClick = { clipboard.setText(androidx.compose.ui.text.AnnotatedString(email)); aviso = "Dirección copiada." }) { Text("Copiar dirección") }
                TextButton(onClick = { mostrarAyuda = false; mostrarGuia = true }) { Text("Consultar guía de uso") }
                Text("Versión ${BuildConfig.VERSION_NAME}")
                aviso?.let { Text(it) }
            } }, confirmButton = { TextButton(onClick = { mostrarAyuda = false }) { Text("Cerrar") } })
    }
    if (mostrarGuia) AlertDialog(onDismissRequest = { mostrarGuia = false },
        title = { Text("Guía de uso") },
        text = { Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            GuiaUsoItem("Primeros pasos", "Abre Inicio. Consulta los avisos y pulsa una sección del menú para ver sus registros.")
            GuiaUsoItem("Empresas y usuarios", "Inicia sesión con tu cuenta. En Perfil consulta y edita tus datos de administrador.")
            GuiaUsoItem("Proyectos y servicios", "Abre Proyectos y servicios y pulsa Añadir. Introduce el nombre y la ubicación. Guarda y abre la ficha.")
            GuiaUsoItem("Clientes", "Al crear o editar un proyecto o servicio, escribe el nombre en Cliente si lo necesitas. Guarda los cambios.")
            GuiaUsoItem("Trabajadores", "Abre Empleados o Subcontratistas. Añade una ficha y completa sus datos. Desde la ficha puedes editarla.")
            GuiaUsoItem("Horarios y calendario laboral", "Abre un empleado y pulsa Asignar horario laboral. Selecciona trabajadores, fechas y tramos. Consulta los turnos en el calendario. Registra horas reales en Parte diario.")
            GuiaUsoItem("Materiales", "Abre Materiales y añade un material con su proveedor. Desde un proyecto registra su uso.")
            GuiaUsoItem("Resumen económico", "Abre una ficha y entra en Resumen económico. Consulta el desglose y registra ingresos o gastos.")
            GuiaUsoItem("Presupuestos", "Al crear o editar un proyecto o servicio, introduce el presupuesto acordado si existe. El presupuesto no genera un ingreso cobrado.")
            GuiaUsoItem("Proveedores", "Abre Proveedores y pulsa Añadir. Consulta su ficha para editar los datos o preparar un mensaje.")
            GuiaUsoItem("Subcontratistas", "Abre Subcontratistas. Crea una ficha y consulta sus datos de contacto y documentación.")
            GuiaUsoItem("Documentos y escáner", "Abre la sección Documentos de una ficha. Elige cámara, galería o PDF. Revisa las páginas antes de confirmar.")
            GuiaUsoItem("Fotografías", "Desde la ficha elige cámara o galería. Ajusta el encuadre y confirma. Para sustituir o eliminar, utiliza las acciones de la fotografía.")
            GuiaUsoItem("Mensajería", "Abre una ficha con contacto válido. Prepara un mensaje libre o combinado y revísalo antes de abrir WhatsApp o correo.")
            GuiaUsoItem("Mapas", "Abre el mapa desde el menú. Selecciona un proyecto con ubicación para consultar su posición. La carga del mapa requiere conexión.")
            GuiaUsoItem("Registro rápido", "Abre Registro rápido desde el menú. Genera y comparte una invitación. Confirma la solicitud y revisa los registros pendientes.")
            GuiaUsoItem("Sincronización", "Con la cuenta vinculada, conecta ambos dispositivos a Internet. Revisa el estado de sincronización y los conflictos. Las fotos y documentos se conservan localmente.")
            GuiaUsoItem("Configuración", "Abre Ajustes para cambiar el tema y las preferencias de avisos.")
            GuiaUsoItem("Centro de ayuda", "Abre Ajustes y Centro de ayuda. Copia la dirección o abre el borrador de correo para escribir tu consulta.")
        } },
        confirmButton = { Button(onClick = { mostrarGuia = false }) { Text("Cerrar") } })
}

@Composable
private fun GuiaUsoItem(titulo: String, descripcion: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        var expanded by rememberSaveable { mutableStateOf(false) }
        TextButton(onClick = { expanded = !expanded }) { Text((if (expanded) "▾ " else "▸ ") + titulo) }
        if (expanded) Text(descripcion, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// --- Secciones de la pantalla ---

@Composable
private fun SeccionNotificaciones(
    ajustes: AjustesApp,
    onAvisosVencimientos: (Boolean) -> Unit,
    onDiasAntelacion: (Int) -> Unit,
    onAvisosTareas: (Boolean) -> Unit
) {
    SettingsSection("Notificaciones") {
        SettingsSwitchRow(
            titulo = "Avisos de vencimientos",
            descripcion = "Reconocimientos médicos, cursos y documentos próximos a caducar.",
            activado = ajustes.avisosVencimientos,
            onCambio = onAvisosVencimientos
        )
        // Los días de antelación solo tienen sentido si los avisos están activados.
        if (ajustes.avisosVencimientos) {
            Text("Avisar con antelación de:", style = MaterialTheme.typography.bodyMedium)
            // FlowRow pasa las opciones a otra línea si no caben en la pantalla.
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AjustesApp.opcionesAntelacion.forEach { dias ->
                    FilterChip(
                        selected = ajustes.diasAntelacion == dias,
                        onClick = { onDiasAntelacion(dias) },
                        label = { Text("$dias días") }
                    )
                }
            }
        }
        HorizontalDivider()
        SettingsSwitchRow(
            titulo = "Avisos de tareas",
            descripcion = "Tareas y trabajos pendientes o con la fecha vencida.",
            activado = ajustes.avisosTareas,
            onCambio = onAvisosTareas
        )
    }
}

@Composable
private fun SeccionPreferencias(temaActual: TemaApp, onTema: (TemaApp) -> Unit) {
    SettingsSection("Preferencias") {
        Text("Tema de la aplicación", style = MaterialTheme.typography.bodyMedium)
        TemaApp.entries.forEach { tema ->
            SettingsRadioRow(titulo = tema.titulo, seleccionado = tema == temaActual, onElegir = { onTema(tema) })
        }
    }
}

@Composable
private fun SeccionCuenta(state: SettingsUiState, onAbrirPerfil: () -> Unit) {
    SettingsSection("Cuenta") {
        SettingsInfoRow("Correo electrónico", state.email)
        SettingsInfoRow("Empresa", state.empresa)
        OutlinedButton(onClick = onAbrirPerfil, modifier = Modifier.fillMaxWidth()) { Text("Editar datos") }
    }
}

@Composable
private fun SeccionSeguridad(state: SettingsUiState, onCambiarPassword: () -> Unit, onCerrarSesion: () -> Unit) {
    SettingsSection("Seguridad") {
        state.sesionExpiraEn?.let {
            if (it == Long.MAX_VALUE) SettingsInfoRow("Sesión", "Se mantiene hasta cerrar sesión o hasta que el servicio la invalide.")
            else SettingsInfoRow("Sesión válida hasta", formatearFecha(it))
        }
        OutlinedButton(onClick = onCambiarPassword, enabled = !state.enviandoCorreo, modifier = Modifier.fillMaxWidth()) {
            Text(if (state.enviandoCorreo) "Enviando correo…" else "Cambiar contraseña")
        }
        Button(
            onClick = onCerrarSesion,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.error,
                contentColor = MaterialTheme.colorScheme.onError
            )
        ) { Text("Cerrar sesión") }
    }
}

/** Convierte milisegundos en un texto como "18/11/2026 17:30". */
private fun formatearFecha(milisegundos: Long): String =
    DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")
        .withZone(ZoneId.systemDefault())
        .format(Instant.ofEpochMilli(milisegundos))

// --- Vista previa en Android Studio (pestaña "Split" o "Design") ---

@Preview(name = "Ajustes", showBackground = true, widthDp = 393, heightDp = 1100)
@Composable
private fun SettingsPreview() {
    MaterialTheme {
        SettingsContent(
            state = SettingsUiState(
                cargando = false, email = "juan@construccionesmurcia.es",
                empresa = "Construcciones Murcia", sesionExpiraEn = 1_795_000_000_000
            ),
            onAvisosVencimientos = {}, onDiasAntelacion = {}, onAvisosTareas = {}, onTema = {},
            onCambiarPassword = {}, onAbrirPerfil = {}, onCerrarSesion = {}, onMensajeMostrado = {}
        )
    }
}
