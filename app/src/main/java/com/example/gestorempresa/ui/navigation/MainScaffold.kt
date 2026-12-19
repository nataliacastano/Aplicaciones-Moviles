package com.example.gestorempresa.ui.navigation

import android.Manifest
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.material3.*
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.testTag
import com.example.gestorempresa.ui.profile.components.ProfileAvatar
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.gestorempresa.ui.advanced.dates.DueDateNotifications
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.gestorempresa.domain.auth.SesionUsuario
import com.example.gestorempresa.data.local.HomeCloudSync
import com.example.gestorempresa.data.local.HomeDatabase
import com.example.gestorempresa.data.local.HomeSyncConflict
import com.example.gestorempresa.data.local.HomeSyncStatus
import com.example.gestorempresa.ui.home.HomeListsContent
import com.example.gestorempresa.ui.profile.ProfileScreen
import com.example.gestorempresa.ui.profile.ProfileViewModel
import com.example.gestorempresa.ui.settings.SettingsScreen
import com.example.gestorempresa.ui.settings.SettingsViewModel
import kotlinx.coroutines.launch

/**
 * Las tres secciones de la barra de navegación inferior.
 * Cada una tiene un icono relleno (pestaña seleccionada) y otro de contorno (no seleccionada).
 */
enum class SeccionPrincipal(val titulo: String, val iconoSeleccionado: ImageVector, val icono: ImageVector) {
    INICIO("Inicio", Icons.Filled.Home, Icons.Outlined.Home),
    PERFIL("Perfil", Icons.Filled.Person, Icons.Outlined.Person),
    AGENDA("Agenda", Icons.Filled.DateRange, Icons.Outlined.DateRange),
    REGISTRAR("Registrar", Icons.Filled.Add, Icons.Filled.Add),
    AJUSTES("Ajustes", Icons.Filled.Settings, Icons.Outlined.Settings)
}

/**
 * Estructura principal de la app una vez iniciada la sesión:
 * el contenido de la sección elegida arriba y la barra de navegación abajo.
 */
@Composable
fun MainScaffold(
    sesion: SesionUsuario,
    onCerrarSesion: () -> Unit,
    profileViewModel: ProfileViewModel,
    settingsViewModel: SettingsViewModel
) {
    var seccion by rememberSaveable { mutableStateOf(SeccionPrincipal.INICIO) }
    var homeResetSignal by rememberSaveable { mutableIntStateOf(0) }
    var routeRequest by rememberSaveable { mutableStateOf("") }
    var requestCount by rememberSaveable { mutableIntStateOf(0) }
    var registerPanel by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    var tutorialVisible by rememberSaveable(sesion.usuario.id) { mutableStateOf(false) }
    LaunchedEffect(sesion.usuario.id) {
        val prefs = context.getSharedPreferences("guia_inicial", android.content.Context.MODE_PRIVATE)
        tutorialVisible = !prefs.getBoolean("completado_${sesion.usuario.id}", false)
    }
    fun cerrarTutorial() {
        context.getSharedPreferences("guia_inicial", android.content.Context.MODE_PRIVATE).edit()
            .putBoolean("completado_${sesion.usuario.id}", true).apply()
        tutorialVisible = false
    }
    val ajustes by settingsViewModel.ui.collectAsStateWithLifecycle()
    val profileState by profileViewModel.ui.collectAsStateWithLifecycle()
    val perfil = profileState.perfil?.takeIf { it.usuarioId == sesion.usuario.id }
    var settingsSection by rememberSaveable(sesion.usuario.id) { mutableStateOf<String?>(null) }
    var confirmarCierre by rememberSaveable(sesion.usuario.id) { mutableStateOf(false) }
    var abrirEdicion by rememberSaveable(sesion.usuario.id) { mutableStateOf(false) }
    LaunchedEffect(seccion, perfil?.usuarioId, abrirEdicion) {
        if (seccion == SeccionPrincipal.PERFIL && perfil != null && abrirEdicion) {
            profileViewModel.empezarEdicion()
            abrirEdicion = false
        }
    }
    val preferencias = ajustes.ajustes
    val empresaId = sesion.empresa.id
    val syncUid = sesion.empresa.remoteId?.takeIf { it == sesion.usuario.firebaseUid }
    val homeDatabase = remember(context, empresaId) { HomeDatabase.forCompany(context, empresaId) }
    val cloudSync = remember(context, empresaId, syncUid) { syncUid?.let { HomeCloudSync(context, empresaId, it) } }
    val syncStatus by cloudSync?.status?.collectAsStateWithLifecycle()
        ?: remember { mutableStateOf(HomeSyncStatus.SYNCED) }
    val syncConflicts by cloudSync?.pendingConflicts?.collectAsStateWithLifecycle()
        ?: remember { mutableStateOf<List<HomeSyncConflict>>(emptyList()) }
    val scope = rememberCoroutineScope()
    // Mantiene la sincronización activa durante toda la sesión autenticada, también en Perfil y Ajustes.
    LaunchedEffect(empresaId, syncUid) {
        cloudSync?.run(homeDatabase)
    }
    DisposableEffect(sesion.usuario.id) { onDispose { DueDateNotifications.cancel(context) } }

    // Avisos de vencimientos (funciones avanzadas): se reprograman cada vez que cambian los Ajustes.
    LaunchedEffect(empresaId, ajustes.cargando, ajustes.usuarioId, preferencias.avisosVencimientos, preferencias.avisosTareas, preferencias.diasAntelacion) {
        if (ajustes.cargando || ajustes.usuarioId != sesion.usuario.id) return@LaunchedEffect
        DueDateNotifications.schedule(context, empresaId, preferencias.diasAntelacion, preferencias.avisosVencimientos, preferencias.avisosTareas)
    }
    // Android 13 o superior pide permiso para mostrar notificaciones; se pregunta una vez por sesión.
    var permisoPedido by rememberSaveable { mutableStateOf(false) }
    val pedirPermiso = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(ajustes.cargando, ajustes.usuarioId, preferencias.avisosVencimientos, preferencias.avisosTareas) {
        if (ajustes.cargando || ajustes.usuarioId != sesion.usuario.id) return@LaunchedEffect
        if (!permisoPedido && Build.VERSION.SDK_INT >= 33 && (preferencias.avisosVencimientos || preferencias.avisosTareas) &&
            !DueDateNotifications.canNotify(context)) {
            permisoPedido = true
            pedirPermiso.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    val cerrarSesion = { DueDateNotifications.cancel(context); onCerrarSesion() }

    // Guarda el estado de cada sección (por ejemplo, el listado abierto en Inicio)
    // para que no se pierda al cambiar de pestaña y volver.
    val estadoSecciones = rememberSaveableStateHolder()

    // Desde Perfil o Ajustes, el botón Atrás vuelve a Inicio en lugar de cerrar la app.
    BackHandler(enabled = seccion != SeccionPrincipal.INICIO) { seccion = SeccionPrincipal.INICIO }

    Scaffold { padding ->

        // imePadding: deja hueco para el teclado al escribir en los formularios.
        Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()) {
            estadoSecciones.SaveableStateProvider(seccion.name) {
                when (seccion) {
                    SeccionPrincipal.INICIO -> HomeListsContent(session = sesion, warnDays = preferencias.diasAntelacion, notifyExpiries = preferencias.avisosVencimientos, notifyTasks = preferencias.avisosTareas, resetHomeSignal = homeResetSignal, routeRequest = routeRequest, requestCount = requestCount,
                        syncStatus = syncStatus, syncUid = syncUid, syncConflicts = syncConflicts,
                        onRestoreConflict = { conflictId ->
                            cloudSync?.let { sync ->
                                scope.launch {
                                    runCatching { sync.restoreConflict(conflictId) }
                                        .onFailure { error ->
                                            Toast.makeText(context, error.message ?: "No se pudo restaurar el cambio", Toast.LENGTH_LONG).show()
                                        }
                                }
                            }
                        },
                        perfil = perfil,
                        menuUsuario = listOf(
                            OpcionMenu("user:profile", "Perfil", Icons.Filled.Person, separadorAntes = true),
                            OpcionMenu("user:edit", "Editar datos", Icons.Filled.Edit),
                            OpcionMenu("user:settings", "Ajustes", Icons.Filled.Settings),
                            OpcionMenu("user:security", "Seguridad", Icons.Filled.Lock),
                            OpcionMenu("user:notifications", "Notificaciones", Icons.Filled.Notifications),
                            OpcionMenu("user:logout", "Cerrar sesión", Icons.Filled.ExitToApp)),
                        onUserNavigation = { route -> when (route) {
                            "user:profile" -> seccion = SeccionPrincipal.PERFIL
                            "user:edit" -> { abrirEdicion = true; seccion = SeccionPrincipal.PERFIL }
                            "user:settings", "user:security", "user:notifications" -> {
                                settingsSection = when (route) { "user:security" -> "security"; "user:notifications" -> "notifications"; else -> null }
                                seccion = SeccionPrincipal.AJUSTES
                            }
                            "user:logout" -> confirmarCierre = true
                        } },
                        onNotifyNow = {
                            DueDateNotifications.runNow(context, empresaId, preferencias.diasAntelacion, preferencias.avisosVencimientos, preferencias.avisosTareas)
                            val mensaje = if (DueDateNotifications.canNotify(context)) "Revisando vencimientos…" else "Activa las notificaciones de la app para recibir avisos"
                            Toast.makeText(context, mensaje, Toast.LENGTH_SHORT).show()
                        })
                    SeccionPrincipal.AGENDA, SeccionPrincipal.REGISTRAR -> Unit
                    SeccionPrincipal.PERFIL -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                        ProfileScreen(profileViewModel, Modifier.widthIn(max = 760.dp).fillMaxSize())
                    }
                    SeccionPrincipal.AJUSTES -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) { SettingsScreen(
                        viewModel = settingsViewModel,
                        onAbrirPerfil = { abrirEdicion = true; seccion = SeccionPrincipal.PERFIL },
                        onCerrarSesion = cerrarSesion,
                        modifier = Modifier.widthIn(max = 760.dp).fillMaxSize(),
                        onQuickRegistration = { routeRequest = "quick-registration"; requestCount++; seccion = SeccionPrincipal.INICIO },
                        onTutorial = { tutorialVisible = true },
                        seccionInicial = settingsSection
                    ) }
                }
            }
        }
        if (WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current) == 0) {
            Column(
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Surface(
                    modifier = Modifier.widthIn(max = 600.dp).fillMaxWidth(),
                    shape = RoundedCornerShape(30.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = .95f),
                    tonalElevation = 3.dp,
                    shadowElevation = 9.dp,
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f)
                    )
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().height(72.dp).padding(horizontal = 6.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        listOf(SeccionPrincipal.INICIO, SeccionPrincipal.AGENDA, SeccionPrincipal.REGISTRAR, SeccionPrincipal.AJUSTES).forEach { opcion ->
                            val seleccionada = seccion == opcion
                            Surface(
                                modifier = Modifier.weight(1f).fillMaxHeight()
                                    .testTag("main-${opcion.name}")
                                    .semantics { selected = seleccionada }
                                    .clip(RoundedCornerShape(24.dp))
                                    .clickable(role = Role.Tab) {
                                        if (opcion == SeccionPrincipal.INICIO) {
                                            homeResetSignal++
                                            seccion = SeccionPrincipal.INICIO
                                        } else if (opcion == SeccionPrincipal.REGISTRAR) {
                                            registerPanel = true
                                        } else if (opcion == SeccionPrincipal.AGENDA) {
                                            routeRequest = "calendar"
                                            requestCount++; seccion = SeccionPrincipal.INICIO
                                        } else { settingsSection = null; seccion = opcion }
                                    },
                                shape = RoundedCornerShape(24.dp),
                                color = if (seleccionada) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxSize(),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                            if (seleccionada) opcion.iconoSeleccionado else opcion.icono,
                                            contentDescription = null,
                                            modifier = Modifier.size(22.dp),
                                            tint = if (seleccionada) MaterialTheme.colorScheme.onPrimaryContainer
                                                else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(Modifier.height(3.dp))
                                    Text(
                                        opcion.titulo,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (seleccionada) MaterialTheme.colorScheme.onPrimaryContainer
                                            else MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        }
    }
    if (registerPanel) NewRecordSheet(onDismiss = { registerPanel = false }, onSelect = { route ->
        registerPanel = false
        routeRequest = route
        requestCount++
        seccion = SeccionPrincipal.INICIO
    })
    if (confirmarCierre) AlertDialog(onDismissRequest = { confirmarCierre = false }, title = { Text("¿Cerrar sesión?") },
        text = { Text("Se cerrará la sesión de este dispositivo.") },
        confirmButton = { Button(onClick = { confirmarCierre = false; cerrarSesion() }) { Text("Cerrar sesión") } },
        dismissButton = { TextButton(onClick = { confirmarCierre = false }) { Text("Cancelar") } })
    if (tutorialVisible) TutorialInicialDialog(onFinish = ::cerrarTutorial)
}

@Composable
private fun TutorialInicialDialog(onFinish: () -> Unit) {
    var paso by rememberSaveable { mutableIntStateOf(0) }
    val pasos = listOf(
        "Inicio" to "Consulta primero los avisos pendientes y próximos vencimientos. Debajo tienes la agenda, el resumen del mes y accesos rápidos.",
        "Empleados y servicios" to "Da de alta empleados y servicios o proyectos desde sus listados. Abre una ficha para editar datos, documentos, fotos y asignaciones.",
        "Planificación" to "Los horarios planificados se consultan en el calendario laboral. Desde allí puedes registrar las horas realmente trabajadas.",
        "Economía" to "Registra cobros y gastos en cada servicio. El presupuesto acordado no es dinero cobrado; materiales y partes alimentan los costes de gestión.",
        "Comunicaciones y ajustes" to "Mensajería prepara textos para empleados o proveedores. Desde Ajustes puedes configurar avisos, tema y consultar la guía de uso."
    )
    val (titulo, texto) = pasos[paso]
    AlertDialog(onDismissRequest = onFinish,
        title = { Text("Bienvenida · $titulo") },
        text = { Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)) {
            LinearProgressIndicator(progress = { (paso + 1).toFloat() / pasos.size }, modifier = Modifier.fillMaxWidth())
            Text("Paso ${paso + 1} de ${pasos.size}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            Icon(listOf(Icons.Filled.Home, Icons.Filled.Person, Icons.Filled.DateRange, Icons.Filled.AccountBalance, Icons.Filled.Settings)[paso], contentDescription = null, modifier = Modifier.size(36.dp), tint = MaterialTheme.colorScheme.primary)
            Text(texto)
        } },
        confirmButton = { Button(onClick = { if (paso == pasos.lastIndex) onFinish() else paso++ }) {
            Text(if (paso == pasos.lastIndex) "Empezar" else "Continuar")
        } },
        dismissButton = { Row {
            if (paso > 0) TextButton(onClick = { paso-- }) { Text("Atrás") }
            TextButton(onClick = onFinish) { Text("Omitir") }
        } })
}
