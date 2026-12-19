package com.example.gestorempresa.ui.home

import com.example.gestorempresa.BuildConfig
import androidx.compose.foundation.verticalScroll

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.gestorempresa.data.local.HomeDatabase
import com.example.gestorempresa.data.local.HomeSyncConflict
import com.example.gestorempresa.data.local.HomeSyncStatus
import com.example.gestorempresa.data.media.AttachmentStorage
import com.example.gestorempresa.ui.advanced.AdvancedDetailFooter
import com.example.gestorempresa.ui.advanced.AdvancedDetailHeader
import com.example.gestorempresa.ui.advanced.ProjectDocumentsAccessContent
import com.example.gestorempresa.ui.advanced.ProjectMaterialsAccessContent
import com.example.gestorempresa.ui.advanced.ProjectPrimaryAccesses
import com.example.gestorempresa.ui.advanced.ProjectWorkersAccessContent
import com.example.gestorempresa.ui.advanced.dates.CalendarScreen
import com.example.gestorempresa.ui.advanced.dates.dueItems
import com.example.gestorempresa.ui.advanced.documents.AttachmentViewerScreen
import com.example.gestorempresa.ui.advanced.filesOwnedBy
import com.example.gestorempresa.ui.advanced.map.LocationPickerScreen
import com.example.gestorempresa.ui.advanced.map.ProjectsMapScreen
import com.example.gestorempresa.ui.advanced.map.openInMapsApp
import com.example.gestorempresa.ui.advanced.stats.StatsScreen
import com.example.gestorempresa.domain.auth.SesionUsuario
import com.example.gestorempresa.ui.detail.DetailScreen
import com.example.gestorempresa.ui.detail.DetailViewModel
import com.example.gestorempresa.ui.quickregistration.QuickRegistrationScreen
import com.example.gestorempresa.domain.quickregistration.QuickRegistrationKind
import com.example.gestorempresa.ui.navigation.BarraSuperior
import com.example.gestorempresa.ui.profile.components.ProfileAvatar
import com.example.gestorempresa.ui.navigation.CampanaAlertas
import com.example.gestorempresa.ui.navigation.MenuLateral
import com.example.gestorempresa.ui.navigation.OpcionMenu
import com.example.gestorempresa.domain.profile.PerfilAdministrador
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** El miembro 3 recibe tipo e id mediante onOpenDetails, sin duplicar sus pantallas. */
@Composable
fun HomeListsContent(session: SesionUsuario, modifier: Modifier = Modifier,
    onOpenDetails: ((CatalogSelection) -> Unit)? = null, warnDays: Int = 15, resetHomeSignal: Int = 0, routeRequest: String = "", requestCount: Int = 0, onNotifyNow: () -> Unit = {}, notifyExpiries: Boolean = true, notifyTasks: Boolean = true,
    perfil: PerfilAdministrador? = null, menuUsuario: List<OpcionMenu> = emptyList(), onUserNavigation: ((String) -> Unit)? = null,
    syncStatus: HomeSyncStatus = HomeSyncStatus.SYNCED, syncUid: String? = null,
    syncConflicts: List<HomeSyncConflict> = emptyList(), onRestoreConflict: (String) -> Unit = {}) {
    val context = LocalContext.current.applicationContext
    val companyId = session.empresa.id
    val owner = remember(companyId, session.usuario.id) {
        object : ViewModelStoreOwner { override val viewModelStore = ViewModelStore() }
    }
    DisposableEffect(owner) { onDispose { owner.viewModelStore.clear() } }
    val homeDatabase = remember(companyId) { HomeDatabase.forCompany(context, companyId) }
    val dao = remember(homeDatabase) { homeDatabase.homeDao() }
    // Fotos y documentos de la empresa (funciones avanzadas).
    val storage = remember(companyId) { AttachmentStorage(context, companyId) }
    LaunchedEffect(Unit) { AttachmentStorage.cleanTemporaryFiles(context) }
    // Plantillas de mensajes guardadas por la empresa.
    val templates = com.example.gestorempresa.ui.advanced.communication.rememberTemplateStore(companyId)
    val factory = remember(dao) {
        object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                require(modelClass == HomeViewModel::class.java)
                @Suppress("UNCHECKED_CAST")
                return HomeViewModel(dao) as T
            }
        }
    }
    val workspace: HomeViewModel = viewModel(viewModelStoreOwner = owner, factory = factory)
    val state by workspace.state.collectAsStateWithLifecycle()
    val formStateHolder = rememberSaveableStateHolder()
    var destination by rememberSaveable(companyId) { mutableStateOf("home") }
    var quickRegistrationSourceKind by rememberSaveable(companyId) { mutableStateOf<String?>(null) }
    val previousDestinations = rememberSaveable(companyId) { mutableStateListOf<String>() }
    var obligationKind by rememberSaveable(companyId) { mutableStateOf("Todos") }
    var editingEmployeeId by rememberSaveable(companyId) { mutableStateOf<Long?>(null) }
    var editingFromDetailId by rememberSaveable(companyId) { mutableStateOf<Long?>(null) }
    var editingCatalogItem by rememberSaveable(companyId, saver = CatalogSelectionSaver) { mutableStateOf<CatalogSelection?>(null) }
    var materialSupplierId by rememberSaveable(companyId) { mutableStateOf<Long?>(null) }
    var materialSupplierDetailReturnId by rememberSaveable(companyId) { mutableStateOf<Long?>(null) }
    var materialSupplierReturnToMaterial by rememberSaveable(companyId) { mutableStateOf(false) }
    var materialUsageReturnProjectId by rememberSaveable(companyId) { mutableStateOf<Long?>(null) }
    var materialUsageAutoSelectId by rememberSaveable(companyId) { mutableStateOf<Long?>(null) }
    var showWorkerSchedule by rememberSaveable { mutableStateOf(false) }
    var editingEventId by rememberSaveable(companyId) { mutableStateOf<Long?>(null) }
    var scheduleWorkerKind by rememberSaveable(companyId) { mutableStateOf<String?>(null) }
    var scheduleWorkerId by rememberSaveable(companyId) { mutableStateOf<Long?>(null) }
    var scheduleProjectId by rememberSaveable(companyId) { mutableStateOf<Long?>(null) }
    var scheduleReturnDetail by rememberSaveable(companyId, saver = CatalogSelectionSaver) { mutableStateOf<CatalogSelection?>(null) }
    var movementInitialProjectId by rememberSaveable(companyId) { mutableStateOf<Long?>(null) }
    var movementInitialIncome by rememberSaveable(companyId) { mutableStateOf<Boolean?>(null) }
    var movementReturnDetail by rememberSaveable(companyId, saver = CatalogSelectionSaver) { mutableStateOf<CatalogSelection?>(null) }
    // Movimientos: detalle abierto y vuelta a la ficha del proyecto desde «Movimientos del proyecto».
    var movementDetailId by rememberSaveable(companyId) { mutableStateOf<Long?>(null) }
    var movementsReturnDetail by rememberSaveable(companyId, saver = CatalogSelectionSaver) { mutableStateOf<CatalogSelection?>(null) }
    var filtersBeforeProject by remember(companyId) { mutableStateOf<MovementFilterState?>(null) }
    val categoryStore = rememberMovementCategoryStore(companyId)
    var projectSectionProjectId by rememberSaveable(companyId) { mutableStateOf<Long?>(null) }
    val projectFinanceScroll = androidx.compose.runtime.key(companyId, projectSectionProjectId) { androidx.compose.foundation.rememberScrollState() }
    val movementListScroll = androidx.compose.foundation.lazy.rememberLazyListState()
    var projectSectionReturnDetail by rememberSaveable(companyId, saver = CatalogSelectionSaver) { mutableStateOf<CatalogSelection?>(null) }
    var mapReturnDetail by rememberSaveable(companyId, saver = CatalogSelectionSaver) { mutableStateOf<CatalogSelection?>(null) }
    var editingMovementId by rememberSaveable(companyId) { mutableStateOf<Long?>(null) }
    var selectedDetail by rememberSaveable(companyId, saver = CatalogSelectionSaver) { mutableStateOf<CatalogSelection?>(null) }
    var deletingItem by remember(companyId) { mutableStateOf<CatalogSelection?>(null) }
    var notice by remember { mutableStateOf<HomeAlert?>(null) }
    var showConflicts by remember { mutableStateOf(false) }
    var conflictToRestore by remember { mutableStateOf<HomeSyncConflict?>(null) }
    var editingViewedPhoto by remember { mutableStateOf<com.example.gestorempresa.data.local.HomeAttachment?>(null) }
    var viewingAttachmentId by rememberSaveable(companyId) { mutableStateOf<Long?>(null) }
    var pickingLocationId by rememberSaveable(companyId) { mutableStateOf<Long?>(null) }
    val saving by workspace.saving.collectAsStateWithLifecycle()
    val saveError by workspace.saveError.collectAsStateWithLifecycle()
    fun navigate(route: String) {
        if (route == "event-new") {
            editingEventId = null
            navigate("event-form")
            return
        }
        if (route == "new-income" || route == "new-expense") {
            editingMovementId = null
            movementInitialProjectId = null
            movementInitialIncome = route == "new-income"
            movementReturnDetail = null
            navigate("movement")
            return
        }
        if (route == "web-registration") {
            quickRegistrationSourceKind = null
            navigate("quick-registration")
            return
        }
        if (saving) return
        workspace.saveError.value = null
        val target = when (route) {
            "MEDICO", "CURSO", "DOCUMENTO" -> { obligationKind = route; "obligations" }
            "obligations" -> { obligationKind = "Todos"; route }
            "pending-projects" -> { workspace.filter(CatalogKind.PROJECTS, CatalogFilters(status = "PENDIENTE")); "PROJECTS" }
            else -> route
        }
        if (target == "home") {
            destination = "home"
            selectedDetail = null
            previousDestinations.clear()
        } else if (target != destination) {
            previousDestinations.add(destination)
            selectedDetail = null
            destination = target
        }
    }
    if (showWorkerSchedule && scheduleWorkerKind != null && scheduleWorkerId != null) WorkerScheduleDialog(state, workspace, scheduleWorkerKind!! to scheduleWorkerId!!, onDismiss = { showWorkerSchedule = false }, onCalendar = { showWorkerSchedule = false; navigate("worker-schedule-calendar") })
    fun openQuickRegistration(sourceKind: QuickRegistrationKind? = null) {
        quickRegistrationSourceKind = sourceKind?.wireValue
        navigate("quick-registration")
    }
    fun goBack() {
        if (viewingAttachmentId != null) { viewingAttachmentId = null; return }
        if (pickingLocationId != null) { pickingLocationId = null; return }
        if (destination == "map" && selectedDetail == null && mapReturnDetail != null) {
            val detail = mapReturnDetail!!
            mapReturnDetail = null
            if (previousDestinations.lastOrNull() == detail.kind.name) previousDestinations.removeAt(previousDestinations.lastIndex)
            destination = detail.kind.name
            selectedDetail = detail
            return
        }
        if (destination == "project-finance" || destination == "project-materials" || destination == "project-documents" || destination == "project-workers") {
            val returnDetail = projectSectionReturnDetail
            projectSectionReturnDetail = null
            projectSectionProjectId = null
            if (returnDetail != null) {
                if (previousDestinations.lastOrNull() == returnDetail.kind.name) previousDestinations.removeAt(previousDestinations.lastIndex)
                destination = returnDetail.kind.name
                selectedDetail = returnDetail
                return
            }
        }
        if (destination == "movement") {
            val returnDetail = movementReturnDetail
            movementReturnDetail = null; movementInitialProjectId = null; movementInitialIncome = null; editingMovementId = null
            if (previousDestinations.lastOrNull() == "movement-detail") {
                destination = previousDestinations.removeAt(previousDestinations.lastIndex)
                return
            }
            if (returnsToProjectFinance(previousDestinations.lastOrNull(), projectSectionProjectId)) {
                destination = previousDestinations.removeAt(previousDestinations.lastIndex)
                return
            }
            if (returnDetail != null) {
                if (previousDestinations.lastOrNull() == returnDetail.kind.name) previousDestinations.removeAt(previousDestinations.lastIndex)
                destination = returnDetail.kind.name; selectedDetail = returnDetail
                return
            }
        }
        if (destination == "movement-detail" && selectedDetail == null) movementDetailId = null
        if (destination == "movements" && selectedDetail == null) {
            // Return to the economic screen first; its project context and filters remain active.
            if (returnsToProjectFinance(previousDestinations.lastOrNull(), projectSectionProjectId)) {
                destination = previousDestinations.removeAt(previousDestinations.lastIndex)
                movementsReturnDetail = null
                filtersBeforeProject?.let { workspace.movementFilters.value = it }
                filtersBeforeProject = null
                return
            }
            val returnDetail = movementsReturnDetail
            movementsReturnDetail = null
            // Al salir de los movimientos de un proyecto se recuperan los filtros que había antes.
            filtersBeforeProject?.let { workspace.movementFilters.value = it }
            filtersBeforeProject = null
            if (returnDetail != null) {
                if (previousDestinations.lastOrNull() == returnDetail.kind.name) previousDestinations.removeAt(previousDestinations.lastIndex)
                destination = returnDetail.kind.name; selectedDetail = returnDetail
                return
            }
        }
        if (destination == "worker-schedule-calendar") {
            val detail = scheduleReturnDetail
            scheduleReturnDetail = null; scheduleWorkerKind = null; scheduleWorkerId = null
            if (detail != null) {
                if (previousDestinations.lastOrNull() == detail.kind.name) previousDestinations.removeAt(previousDestinations.lastIndex)
                destination = detail.kind.name; selectedDetail = detail; return
            }
        }
        if (destination == "labor-calendar") {
            val returnDetail = scheduleReturnDetail
            scheduleReturnDetail = null
            scheduleWorkerKind = null; scheduleWorkerId = null; scheduleProjectId = null
            if (returnDetail != null) {
                if (previousDestinations.lastOrNull() == returnDetail.kind.name) previousDestinations.removeAt(previousDestinations.lastIndex)
                destination = returnDetail.kind.name
                selectedDetail = returnDetail
                return
            }
        }
        if (destination == "supplier-new" && materialSupplierReturnToMaterial) {
            materialSupplierReturnToMaterial = false
            selectedDetail = null
            destination = if (previousDestinations.isNotEmpty()) previousDestinations.removeAt(previousDestinations.lastIndex) else "home"
            return
        }
        if (destination == "material-new") {
            materialUsageReturnProjectId?.let { projectId ->
                materialUsageReturnProjectId = null
                materialUsageAutoSelectId = null
                materialSupplierId = null
                if (previousDestinations.lastOrNull() == "project-materials") previousDestinations.removeAt(previousDestinations.lastIndex)
                if (previousDestinations.lastOrNull() == CatalogKind.PROJECTS.name) previousDestinations.removeAt(previousDestinations.lastIndex)
                destination = CatalogKind.PROJECTS.name
                selectedDetail = CatalogSelection(CatalogKind.PROJECTS, projectId)
                return
            }
            materialSupplierDetailReturnId?.let { supplierId ->
                materialSupplierDetailReturnId = null
                materialSupplierId = null
                if (previousDestinations.lastOrNull() == CatalogKind.SUPPLIERS.name) previousDestinations.removeAt(previousDestinations.lastIndex)
                destination = CatalogKind.SUPPLIERS.name
                selectedDetail = CatalogSelection(CatalogKind.SUPPLIERS, supplierId)
                return
            }
            materialSupplierId = null
        }
        if (selectedDetail != null) { selectedDetail = null; return }
        if (destination == "employee-edit" && editingFromDetailId != null) {
            selectedDetail = CatalogSelection(CatalogKind.EMPLOYEES, editingFromDetailId!!)
            editingFromDetailId = null
            destination = CatalogKind.EMPLOYEES.name
            return
        }
        if (destination == "record-edit" && editingCatalogItem != null) {
            selectedDetail = editingCatalogItem
            destination = editingCatalogItem!!.kind.name
            return
        }
        selectedDetail = null
        destination = if (previousDestinations.isNotEmpty()) previousDestinations.removeAt(previousDestinations.lastIndex) else "home"
    }
    // Menú lateral (☰): se abre desde la barra superior o deslizando desde el borde izquierdo.
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    BackHandler(destination != "home" || selectedDetail != null) { goBack() }
    BackHandler(drawerState.isOpen) { scope.launch { drawerState.close() } }
    BackHandler(pickingLocationId != null) { pickingLocationId = null }
    BackHandler(viewingAttachmentId != null) { viewingAttachmentId = null }
    val kind = CatalogKind.entries.firstOrNull { it.name == destination }
    val activity = destination in listOf("obligations", "tasks", "assignments")
    // La barra y el menú solo se muestran en las secciones principales, no en formularios ni detalles.
    val overlay = viewingAttachmentId != null || pickingLocationId != null
    val showMenu = !overlay && selectedDetail == null && (destination == "home" || kind != null || activity ||
        destination in listOf("messaging", "map", "stats", "calendar", "labor-calendar"))
    LaunchedEffect(requestCount) { if (requestCount > 0) navigate(routeRequest) }
    LaunchedEffect(resetHomeSignal) {
        if (resetHomeSignal > 0) {
            destination = "home"
            selectedDetail = null
            previousDestinations.clear()
            editingFromDetailId = null
        }
    }
    // Un solo cálculo para Inicio, la campana y el menú: los contadores siempre coinciden.
    val homeSummary = remember(state, warnDays, session.usuario.nombre, session.empresa.nombre) {
        state.summary(session.usuario.nombre, session.empresa.nombre, warnDays = warnDays)
    }
    val alerts = homeSummary.listaAlertas
    /** Abre directamente lo que hay que resolver: la ficha concreta si se conoce, o su apartado. */
    fun openAlert(alert: HomeAlert) {
        val id = alert.elementoId
        when {
            alert.destino == "PROJECTS" && id != null && state.projects.any { it.id == id } -> {
                navigate("PROJECTS"); selectedDetail = CatalogSelection(CatalogKind.PROJECTS, id)
            }
            alert.destino == "calendar" && id != null -> {
                // Documento con caducidad: se abre la ficha a la que pertenece para sustituirlo o revisarlo.
                val file = state.attachments.firstOrNull { it.id == id }
                val owner = when (file?.ownerKind) {
                    "EMPLEADO" -> CatalogKind.EMPLOYEES; "SUBCONTRATADO" -> CatalogKind.SUBCONTRACTORS; "PROYECTO" -> CatalogKind.PROJECTS
                    "PROVEEDOR" -> CatalogKind.SUPPLIERS; "MATERIAL" -> CatalogKind.MATERIALS; else -> null
                }
                if (file != null && owner != null) { navigate(owner.name); selectedDetail = CatalogSelection(owner, file.ownerId) }
                else navigate("calendar")
            }
            alert.destino != null -> navigate(alert.destino)
            else -> notice = alert
        }
    }
    HomeModuleTheme {
        ModalNavigationDrawer(
            drawerState = drawerState,
            gesturesEnabled = showMenu && !saving,
            drawerContent = {
                MenuLateral(
                    titulo = session.empresa.nombre,
                    subtitulo = "${session.usuario.nombre} ${session.usuario.apellidos}",
                    opciones = homeMenuOptions(avisos = alerts.size, avisosUrgentes = alerts.any { it.urgente }) +
                        if (onUserNavigation != null) menuUsuario else emptyList(),
                    rutaSeleccionada = destination,
                    onElegir = { route ->
                        if (route.startsWith("user:") && onUserNavigation != null) {
                            scope.launch { drawerState.close(); onUserNavigation(route) }
                        } else { navigate(route); scope.launch { drawerState.close() } }
                    },
                    fotoRuta = perfil?.takeIf { it.usuarioId == session.usuario.id }?.fotoRuta,
                    iniciales = perfil?.takeIf { it.usuarioId == session.usuario.id }?.iniciales.orEmpty(),
                    rol = session.usuario.rol,
                    onProfile = onUserNavigation?.let { navigateProfile -> { scope.launch { drawerState.close(); navigateProfile("user:profile") }; Unit } }
                )
            }
        ) {
            Surface(modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                Column {
                    if (syncStatus == HomeSyncStatus.CONNECTING && syncUid != null) {
                        Text("Comprobando sincronización…", modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else if (syncStatus == HomeSyncStatus.PENDING && syncUid != null) {
                        Surface(color = MaterialTheme.colorScheme.tertiaryContainer) {
                            Text("Hay cambios guardados en este móvil pendientes de sincronizar.",
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                style = MaterialTheme.typography.bodySmall)
                        }
                    } else if (syncStatus == HomeSyncStatus.PERMISSION_DENIED && syncUid != null) {
                        Surface(color = MaterialTheme.colorScheme.errorContainer) {
                            Text("Firebase rechazó parte de la sincronización por permisos. Los cambios siguen guardados en este móvil y se reintentarán.",
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                style = MaterialTheme.typography.bodySmall)
                        }
                    } else if (syncStatus == HomeSyncStatus.ERROR && syncUid != null) {
                        Surface(color = MaterialTheme.colorScheme.errorContainer) {
                            Text("No se pudo confirmar la sincronización con Firebase. Los datos locales se conservan; se reintentará al recuperar la conexión.",
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                style = MaterialTheme.typography.bodySmall)
                        }
                    } else if (syncUid == null) {
                        Surface(color = MaterialTheme.colorScheme.surfaceVariant) {
                            Text("Esta cuenta no está vinculada a la nube. Los datos se guardan solo en este dispositivo.",
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    if (syncConflicts.isNotEmpty() && syncUid != null) {
                        Surface(color = MaterialTheme.colorScheme.errorContainer) {
                            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("${syncConflicts.size} cambio${if (syncConflicts.size == 1) "" else "s"} en conflicto",
                                    modifier = Modifier.weight(1f).alignByBaseline(),
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    style = MaterialTheme.typography.bodySmall)
                                TextButton(onClick = { showConflicts = true }) { Text("Revisar") }
                            }
                        }
                    }
                    if (showMenu) {
                        BarraSuperior(
                            titulo = homeMenuTitle(destination),
                            onAbrirMenu = { scope.launch { drawerState.open() } },
                            modifier = Modifier.testTag("module-menu"),
                            acciones = {
                                if (destination == "home") perfil?.takeIf { it.usuarioId == session.usuario.id }?.let { p ->
                                    ProfileAvatar(p.fotoRuta, p.iniciales, tamano = 36.dp, onClick = { onUserNavigation?.invoke("user:profile") })
                                }
                                // Campana de Inicio: mismo recuento que «Avisos» del menú; abre la pantalla de alertas.
                                if (destination == "home") CampanaAlertas(alerts.size, alerts.any { it.urgente }) { navigate("obligations") }
                            }
                        )
                    }
                    Box(Modifier.weight(1f)) {
                        when {
                            viewingAttachmentId != null -> {
                                val file = state.attachments.firstOrNull { it.id == viewingAttachmentId }
                                if (file == null) LaunchedEffect(Unit) { viewingAttachmentId = null }
                                else AttachmentViewerScreen(file, state.attachmentOwnerName(file), storage, onEditPhoto = { editingViewedPhoto = it },
                                    photoFiles = if (file.type == "FOTO") state.attachments.filter {
                                        it.ownerKind == file.ownerKind && it.ownerId == file.ownerId && it.type == "FOTO"
                                    } else listOf(file),
                                    onBack = { viewingAttachmentId = null },
                                    onDelete = { target -> workspace.save({
                                        if (target.ownerKind == "PROYECTO" && target.type == "FOTO") deleteProjectPhoto(target.ownerId, target.id)
                                        else deleteAttachment(target.id)
                                        // Si otra ficha usa el mismo archivo, se conserva en el móvil.
                                        if (attachmentsUsingPath(target.path) == 0) storage.delete(target.path)
                                    }) { viewingAttachmentId = null } })
                            }
                            pickingLocationId != null -> {
                                val project = state.projects.firstOrNull { it.id == pickingLocationId }
                                if (project == null) LaunchedEffect(Unit) { pickingLocationId = null }
                                else LocationPickerScreen(project, workspace) { pickingLocationId = null }
                            }
                            selectedDetail != null -> {
                                val detail = selectedDetail!!
                                formStateHolder.SaveableStateProvider("detail-${detail.kind.name}-${detail.id}") {
                            DetailScreen(
                                content = remember(detail, state) { DetailViewModel(detail, state).content },
                                onBack = { goBack() },
                                onOpenRelated = { selectedDetail = it },
                                onOpenAddress = { address -> openInMapsApp(context, address.latitude, address.longitude, address.label, address.address) },
                                header = { AdvancedDetailHeader(detail, state, workspace, storage, templates, onOpenAttachment = { viewingAttachmentId = it.id }) },
                                primaryActions = {
                                    if (detail.kind == CatalogKind.EMPLOYEES || detail.kind == CatalogKind.SUBCONTRACTORS) {
                                        val workerKind = if (detail.kind == CatalogKind.EMPLOYEES) "EMPLEADO" else "SUBCONTRATADO"
                                        fun prepareSchedule() {
                                            scheduleReturnDetail = detail; scheduleWorkerKind = workerKind; scheduleWorkerId = detail.id; scheduleProjectId = null
                                        }
                                        WorkerScheduleCard(state, workspace, workerKind, detail.id,
                                            onAssign = { prepareSchedule(); showWorkerSchedule = true },
                                            onCalendar = { prepareSchedule(); navigate("worker-schedule-calendar") })
                                    }
                                    if (detail.kind == CatalogKind.SUPPLIERS) {
                                        var more by rememberSaveable { mutableStateOf(false) }
                                        Box {
                                            OutlinedButton(onClick = { more = true }) { Text("Otras funciones") }
                                            DropdownMenu(expanded = more, onDismissRequest = { more = false }) {
                                                if (detail.kind == CatalogKind.EMPLOYEES) DropdownMenuItem(text = { Text("Asignar horario laboral") }, onClick = {
                                                    more = false; scheduleReturnDetail = detail; scheduleWorkerKind = "EMPLEADO"; scheduleWorkerId = detail.id; scheduleProjectId = null; showWorkerSchedule = true
                                                })
                                                if (detail.kind == CatalogKind.SUPPLIERS) DropdownMenuItem(text = { Text("Añadir material") }, onClick = {
                                                    more = false; materialSupplierId = detail.id; materialSupplierDetailReturnId = detail.id; selectedDetail = null; navigate("material-new")
                                                })
                                            }
                                        }
                                    }
                                    val project = state.projects.firstOrNull { it.id == detail.id }
                                    if (detail.kind == CatalogKind.PROJECTS && project != null) ProjectPrimaryAccesses(detail.id,
                                        onWorkers = { projectId ->
                                            projectSectionProjectId = projectId
                                            projectSectionReturnDetail = detail
                                            navigate("project-workers")
                                        },
                                        onExpenses = { projectId ->
                                        projectSectionProjectId = projectId
                                        projectSectionReturnDetail = detail
                                        navigate("project-finance")
                                        },
                                        onMaterials = { projectId ->
                                            projectSectionProjectId = projectId
                                            projectSectionReturnDetail = detail
                                            navigate("project-materials")
                                        },
                                        onDocuments = { projectId ->
                                            projectSectionProjectId = projectId
                                            projectSectionReturnDetail = detail
                                            navigate("project-documents")
                                        })
                                },
                                footer = {
                                AdvancedDetailFooter(detail, state, workspace, storage, session.empresa.nombre, templates,
                                        onOpenAttachment = { viewingAttachmentId = it.id },
                                        onOpenMap = { mapReturnDetail = detail; navigate("map") },
                                        onPickLocation = { pickingLocationId = it },
                                        onRegisterMaterial = { projectId ->
                                            materialUsageReturnProjectId = projectId
                                            materialUsageAutoSelectId = null
                                            materialSupplierId = null
                                            materialSupplierDetailReturnId = null
                                            navigate("material-new")
                                        },
                                        materialToStartUse = materialUsageAutoSelectId,
                                        onMaterialUseFlowFinished = {
                                            materialUsageReturnProjectId = null
                                            materialUsageAutoSelectId = null
                                        },
                                        onAddProjectMovement = { projectId, income ->
                                            movementInitialProjectId = projectId
                                            movementInitialIncome = income
                                            movementReturnDetail = detail
                                            editingMovementId = null
                                            navigate("movement")
                                        },
                                        onManageProjectWorkers = { projectId ->
                                            scheduleReturnDetail = detail
                                            scheduleWorkerKind = null
                                            scheduleWorkerId = null
                                            scheduleProjectId = projectId
                                            navigate("labor-calendar")
                                        })
                                },
                                actions = {
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        if (detail.kind == CatalogKind.EMPLOYEES) {
                                            TextButton(onClick = {
                                                editingEmployeeId = selectedDetail!!.id
                                                editingFromDetailId = selectedDetail!!.id
                                                selectedDetail = null
                                                destination = "employee-edit"
                                            }) { Text("Editar empleado") }
                                        } else {
                                            TextButton(onClick = {
                                                editingCatalogItem = detail
                                                destination = "record-edit"
                                                selectedDetail = null
                                            }) { Text("Editar") }
                                        }
                                        TextButton(onClick = { deletingItem = detail }) { Text("Eliminar") }
                                    }
                                }
                            )
                                }
                            }
                            destination == "messaging" -> formStateHolder.SaveableStateProvider("messaging-$companyId") {
                                MessagingScreen(state, templates, onCreateService = { navigate("project-new") }) { goBack() }
                            }
                            destination == "map" -> ProjectsMapScreen(state,
                                onOpenProject = { selectedDetail = CatalogSelection(CatalogKind.PROJECTS, it) },
                                onPickLocation = { pickingLocationId = it })
                            destination == "stats" -> StatsScreen(state)
                            destination == "calendar" -> CalendarScreen(state, warnDays, onOpen = { selectedDetail = it }, onNotifyNow = onNotifyNow, templates = templates, includeExpiries = notifyExpiries, includeTasks = notifyTasks,
                                onAddEvent = { navigate("event-new") }, onOpenEvent = { editingEventId = it; navigate("event-form") })
                            destination == "event-form" -> EventEditor(state, workspace, editingEventId, onBack = { editingEventId = null; goBack() })
                            destination == "worker-schedule-calendar" -> LaborCalendarScreen(state, workspace, initialWorker = scheduleWorkerKind?.let { k -> scheduleWorkerId?.let { k to it } }, openInitialEditor = false, onBack = { goBack() })
                            destination == "labor-calendar" -> LaborCalendarScreen(state, workspace,
                                initialWorker = scheduleWorkerKind?.let { kind -> scheduleWorkerId?.let { id -> kind to id } },
                                initialProject = scheduleProjectId, onBack = { goBack() }, onRegisterHours = { navigate("daily") }, onOpenRecord = {
                                    selectedDetail = it
                                    destination = it.kind.name
                                    scheduleReturnDetail = null
                                })
                            destination == "project-finance" && projectSectionProjectId != null -> Column(Modifier.verticalScroll(projectFinanceScroll)) {
                                TextButton(onClick = { goBack() }) { Text("Volver a la ficha") }
                                if (BuildConfig.QUICK_REGISTRATION_ENABLED || BuildConfig.DEBUG) TextButton(onClick = { openQuickRegistration() }) { Text("Abrir Registro rápido web") }
                                com.example.gestorempresa.ui.advanced.ProjectFinanceCard(projectSectionProjectId!!, state, workspace, onHistory = { kind, group ->
                                    filtersBeforeProject = workspace.movementFilters.value
                                    workspace.movementFilters.value = MovementFilterState(kind = kind ?: "Todos", projectId = projectSectionProjectId, costGroup = group)
                                    movementsReturnDetail = projectSectionReturnDetail
                                    navigate("movements")
                                }) { projectId, income ->
                                    movementInitialProjectId = projectId
                                    movementInitialIncome = income
                                    movementReturnDetail = projectSectionReturnDetail
                                    editingMovementId = null
                                    navigate("movement")
                                }
                            }
                            destination == "project-materials" && projectSectionProjectId != null ->
                                ProjectMaterialsAccessContent(projectSectionProjectId!!, state, workspace,
                                    onRegisterMaterial = { projectId ->
                                        materialUsageReturnProjectId = projectId
                                        materialUsageAutoSelectId = null
                                        materialSupplierId = null
                                        materialSupplierDetailReturnId = null
                                        navigate("material-new")
                                    }, onBack = { goBack() })
                            destination == "project-workers" && projectSectionProjectId != null ->
                                ProjectWorkersAccessContent(projectSectionProjectId!!, state, onManage = { projectId ->
                                    scheduleReturnDetail = projectSectionReturnDetail
                                    scheduleWorkerKind = null
                                    scheduleWorkerId = null
                                    scheduleProjectId = projectId
                                    projectSectionReturnDetail = null
                                    projectSectionProjectId = null
                                    navigate("labor-calendar")
                                    if (previousDestinations.lastOrNull() == "project-workers") previousDestinations.removeAt(previousDestinations.lastIndex)
                                }, onBack = { goBack() })
                            destination == "project-documents" && projectSectionProjectId != null ->
                                ProjectDocumentsAccessContent(projectSectionProjectId!!, state, storage, workspace, session.empresa.nombre,
                                    onOpenAttachment = { viewingAttachmentId = it.id }, onBack = { goBack() })
                            kind != null -> CatalogScreen(kind, state, workspace, { navigate("home") }, ::navigate,
                                onSelect = { selection -> if (onOpenDetails != null) onOpenDetails(selection) else selectedDetail = selection },
                                onEditEmployee = { employeeId -> editingEmployeeId = employeeId; editingFromDetailId = null; navigate("employee-edit") },
                                onEditProject = { projectId ->
                                    editingCatalogItem = CatalogSelection(CatalogKind.PROJECTS, projectId)
                                    navigate("record-edit")
                                },
                                onDeleteProject = { projectId -> deletingItem = CatalogSelection(CatalogKind.PROJECTS, projectId) },
                                onQuickRegistration = {
                                    openQuickRegistration()
                                })
                            activity -> ModuleActivityScreen(destination, state, workspace, obligationKind, { goBack() }, ::navigate, warnDays = warnDays)
                            destination == "movements" -> MovementsScreen(workspace, state, categoryStore, listState = movementListScroll,
                                onNew = {
                                    editingMovementId = null
                                    movementInitialIncome = when (workspace.movementFilters.value.kind) { "Ingresos" -> true; "Gastos" -> false; else -> null }
                                    movementInitialProjectId = workspace.movementFilters.value.projectId?.takeIf { it != GENERAL_MOVEMENT_PROJECT_ID }
                                    movementReturnDetail = null
                                    navigate("movement")
                                },
                                onOpen = { id -> movementDetailId = id; navigate("movement-detail") },
                                onBack = { goBack() })
                            destination == "movement" -> formStateHolder.SaveableStateProvider("movement-${editingMovementId ?: "nuevo"}") {
                                MovementFormScreen(workspace, state, storage, categoryStore,
                                    editing = editingMovementId?.let { id -> state.movements.firstOrNull { it.id == id } },
                                    initialProjectId = movementInitialProjectId, initialIncome = movementInitialIncome,
                                    onOpenAttachment = { viewingAttachmentId = it.id },
                                    onSaved = { _ ->
                                        when {
                                            // Editar desde el detalle o añadir desde un proyecto: se vuelve a donde se estaba.
                                            editingMovementId != null || movementReturnDetail != null -> goBack()
                                            // Nuevo movimiento: se vuelve a la lista de movimientos, sin duplicarla en el historial.
                                            previousDestinations.lastOrNull() == "movements" -> goBack()
                                            else -> { movementInitialProjectId = null; movementInitialIncome = null; destination = "movements" }
                                        }
                                    },
                                    onBack = { goBack() })
                            }
                            destination == "movement-detail" && movementDetailId != null -> MovementDetailScreen(movementDetailId!!, state, workspace, storage,
                                onEdit = { id -> editingMovementId = id; movementReturnDetail = null; navigate("movement") },
                                onDeleted = { goBack() },
                                onOpenAttachment = { viewingAttachmentId = it.id },
                                onOpenProject = { id -> selectedDetail = CatalogSelection(CatalogKind.PROJECTS, id) },
                                onBack = { goBack() })
                            destination in listOf("employee-new", "employee-edit", "project-new", "daily") ->
                                formStateHolder.SaveableStateProvider(destination) {
                                    HomeEntryForm(destination, workspace, state, onBack = {
                                        // Al salir, el borrador anterior no debe reaparecer al editar otra vez.
                                        formStateHolder.removeState(destination); goBack()
                                    },
                                        onQuickRegistration = { openQuickRegistration() },
                                        editingEmployee = if (destination == "employee-edit") state.employees.firstOrNull { it.id == editingEmployeeId } else null,
                                        storage = storage,
                                        onOpenAttachment = { viewingAttachmentId = it.id })
                                }
                            destination == "record-edit" && editingCatalogItem != null -> EditCatalogItemScreen(
                                editingCatalogItem!!, state, workspace,
                                onBack = { goBack() }
                            )
                            destination in listOf("subcontractor-new", "supplier-new", "material-new", "assignment", "obligation-new", "task-new") ->
                                formStateHolder.SaveableStateProvider(destination) {
                                    ModuleRecordForm(route = destination, state = state, vm = workspace, initialSupplierId = materialSupplierId,
                                        onQuickRegistration = { openQuickRegistration() },
                                        onRegisterSupplier = {
                                            materialSupplierReturnToMaterial = destination == "material-new"
                                            navigate("supplier-new")
                                        },
                                        onRegisterWorker = { workerKind ->
                                            navigate(if (workerKind == "EMPLEADO") "employee-new" else "subcontractor-new")
                                        },
                                        onSupplierCreated = { supplierId ->
                                            if (materialSupplierReturnToMaterial) {
                                                materialSupplierReturnToMaterial = false
                                                materialSupplierId = supplierId
                                            }
                                            goBack()
                                        },
                                        onMaterialCreated = { materialId ->
                                            val projectId = materialUsageReturnProjectId
                                            val supplierDetailId = materialSupplierDetailReturnId
                                            when {
                                                projectId != null -> {
                                                    materialUsageAutoSelectId = materialId
                                                    materialSupplierId = null
                                                    materialSupplierDetailReturnId = null
                                                    if (previousDestinations.lastOrNull() == CatalogKind.PROJECTS.name) previousDestinations.removeAt(previousDestinations.lastIndex)
                                                    destination = CatalogKind.PROJECTS.name
                                                    selectedDetail = CatalogSelection(CatalogKind.PROJECTS, projectId)
                                                }
                                                supplierDetailId != null -> {
                                                    materialSupplierId = null
                                                    materialSupplierDetailReturnId = null
                                                    if (previousDestinations.lastOrNull() == CatalogKind.SUPPLIERS.name) previousDestinations.removeAt(previousDestinations.lastIndex)
                                                    destination = CatalogKind.SUPPLIERS.name
                                                    selectedDetail = CatalogSelection(CatalogKind.SUPPLIERS, supplierDetailId)
                                                }
                                                else -> { materialSupplierId = null; goBack() }
                                            }
                                        },
                                        onBack = { goBack() })
                                }
                            destination == "register-hub" -> Column(Modifier.padding(16.dp)) {
                                Text("Registrar", style = MaterialTheme.typography.headlineMedium)
                                listOf("employee-new" to "Empleado", "project-new" to "Proyecto o servicio", "movement" to "Movimiento económico", "material-new" to "Material", "supplier-new" to "Proveedor", "subcontractor-new" to "Subcontratista").forEach { (route, label) -> OutlinedButton(onClick = { navigate(route) }) { Text(label) } }
                            }
                            destination == "quick-registration" -> QuickRegistrationScreen(onBack = { goBack() }, homeDatabase = homeDatabase,
                                companyUid = syncUid, sourceKind = QuickRegistrationKind.fromWire(quickRegistrationSourceKind.orEmpty()))
                            else -> HomeScreen(stateOverride = homeSummary,
                                onQuickRegistrationClick = { openQuickRegistration() },
                                calendarItems = remember(state) { state.dueItems() },
                                onEmpleadosClick = { navigate("EMPLOYEES") }, onObrasClick = { navigate("PROJECTS") },
                                onAltaEmpleado = { navigate("employee-new") }, onNuevaObra = { navigate("project-new") },
                                onMovimiento = {
                                    editingMovementId = null; movementInitialProjectId = null; movementInitialIncome = null; movementReturnDetail = null
                                    navigate("movement")
                                },
                                onParteDiario = { navigate("daily") },
                                onSectionClick = ::navigate, onRetry = workspace::retry, onOpenAllAlerts = { navigate("obligations") },
                                onOpenCalendar = { navigate("calendar") },
                                onOpenMovements = { workspace.movementFilters.value = MovementFilterState(); navigate("movements") },
                                onOpenIncome = { workspace.movementFilters.value = MovementFilterState(kind = "Ingresos"); navigate("movements") },
                                onOpenExpenses = { workspace.movementFilters.value = MovementFilterState(kind = "Gastos"); navigate("movements") },
                                onOpenPending = { workspace.movementFilters.value = MovementFilterState(kind = "Ingresos", collection = "Pendientes"); navigate("movements") },
                                onOpenEvent = { event -> if (event.eventId != null) { editingEventId = event.eventId; navigate("event-form") }
                                    else event.target?.let { selectedDetail = it } ?: navigate("calendar") },
                                onAlertClick = { alert -> openAlert(alert) })
                        }
                    }
                }
            }
        }
        editingViewedPhoto?.let { photo ->
            com.example.gestorempresa.ui.advanced.media.PhotoAdjustmentScreen(
                java.io.File(photo.path + ".source").takeIf { it.isFile }?.path ?: photo.path,
                savedPath = photo.path, title = "Editar fotografía", circleGuide = false, onCancel = { editingViewedPhoto = null }, onConfirm = { cropped ->
                    val stored = storage.importCameraPhoto(cropped, "foto_" + photo.ownerKind.lowercase() + "_" + photo.ownerId)
                    workspace.save({ try { updateAttachmentFile(photo.id, stored.path, stored.mimeType, photo.name) } catch (e: Exception) { storage.delete(stored.path); throw e } }) { editingViewedPhoto = null }
                })
        }
        notice?.let { alert ->
            AlertDialog(onDismissRequest = { notice = null }, title = { Text(alert.titulo) }, text = { Text(alert.descripcion) },
                confirmButton = { TextButton(onClick = { notice = null }) { Text("Cerrar") } })
        }
        deletingItem?.let { selection ->
            val itemTitle = remember(selection, state) { DetailViewModel(selection, state).content.title }
            AlertDialog(
                onDismissRequest = { if (!saving) { deletingItem = null; workspace.saveError.value = null } },
                title = { Text("¿Eliminar $itemTitle?") },
                text = { Text(saveError ?: "Se eliminará este registro y los datos que dependan de él. Esta acción no se puede deshacer.",
                    color = if (saveError != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant) },
                confirmButton = {
                    Button(enabled = !saving, onClick = {
                        // Fotos y documentos que hay que borrar del móvil cuando se elimine el registro.
                        val files = state.filesOwnedBy(selection)
                        workspace.save({
                            when (selection.kind) {
                                CatalogKind.EMPLOYEES -> deleteEmployeeAndHistory(selection.id)
                                CatalogKind.SUBCONTRACTORS -> deleteSubcontractorAndHistory(selection.id)
                                CatalogKind.PROJECTS -> deleteProjectAndHistory(selection.id)
                                CatalogKind.SUPPLIERS -> deleteSupplierAndMaterials(selection.id)
                                CatalogKind.MATERIALS -> deleteMaterial(selection.id)
                            }
                            files.forEach { storage.delete(it) }
                        }) {
                            deletingItem = null
                            selectedDetail = null
                            destination = selection.kind.name
                        }
                    }) { Text(if (saving) "Eliminando…" else "Eliminar") }
                },
                dismissButton = { TextButton(enabled = !saving, onClick = { deletingItem = null; workspace.saveError.value = null }) { Text("Cancelar") } }
            )
        }
        if (showConflicts) {
            AlertDialog(
                onDismissRequest = { showConflicts = false },
                title = { Text("Cambios en conflicto") },
                text = {
                    Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                        Text("Si dos móviles modifican el mismo registro a la vez, se conserva aquí la versión que no quedó activa.",
                            style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(12.dp))
                        syncConflicts.forEach { conflict ->
                            val name = remember(conflict) { conflict.displayName() }
                            Text(name, style = MaterialTheme.typography.titleSmall)
                            Text("Versión guardada de ${conflict.kind.displayKind()}",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall)
                            TextButton(onClick = { conflictToRestore = conflict }) { Text("Restaurar esta versión") }
                            HorizontalDivider()
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { showConflicts = false }) { Text("Cerrar") } }
            )
        }
        conflictToRestore?.let { conflict ->
            AlertDialog(
                onDismissRequest = { conflictToRestore = null },
                title = { Text("¿Restaurar esta versión?") },
                text = { Text("La versión guardada de ${conflict.displayName()} pasará a ser la versión compartida en los dispositivos.") },
                confirmButton = {
                    Button(onClick = {
                        onRestoreConflict(conflict.id)
                        conflictToRestore = null
                        showConflicts = false
                    }) { Text("Restaurar") }
                },
                dismissButton = { TextButton(onClick = { conflictToRestore = null }) { Text("Cancelar") } }
            )
        }
    }
}

private fun HomeSyncConflict.displayName(): String = runCatching {
    val fields = Json.parseToJsonElement(payload).jsonObject
    val first = listOf("nombre", "nombreEmpresa", "nombreComercial", "titulo", "concept", "title")
        .firstNotNullOfOrNull { key -> fields[key]?.jsonPrimitive?.content?.takeIf(String::isNotBlank) }
    val surname = fields["apellidos"]?.jsonPrimitive?.content?.takeIf(String::isNotBlank)
    listOfNotNull(first, surname).joinToString(" ").ifBlank { "Registro" }
}.getOrDefault("Registro")

private fun String.displayKind(): String = when (this) {
    "employee" -> "empleado"
    "project" -> "servicio o proyecto"
    "movement" -> "movimiento económico"
    "subcontractor" -> "subcontratado"
    "supplier" -> "proveedor"
    "material" -> "material"
    "hours" -> "registro de horas"
    "assignment" -> "asignación"
    "obligation" -> "aviso"
    "task" -> "tarea"
    "materialUse" -> "consumo de material"
    "workerMeta", "zoneLocation" -> "zona laboral"
    else -> "registro"
}
