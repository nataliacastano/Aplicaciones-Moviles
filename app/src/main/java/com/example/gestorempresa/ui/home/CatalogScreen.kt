package com.example.gestorempresa.ui.home

import com.example.gestorempresa.BuildConfig
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.gestorempresa.ui.advanced.media.LocalImage
import com.example.gestorempresa.ui.advanced.media.PersonPlaceholder
import com.example.gestorempresa.ui.advanced.stats.projectCosts

@Composable
fun CatalogScreen(kind: CatalogKind, state: HomeWorkspaceState, vm: HomeWorkspaceViewModel,
    onBack: () -> Unit, onNavigate: (String) -> Unit, onSelect: (CatalogSelection) -> Unit,
    onEditEmployee: (Long) -> Unit, onQuickRegistration: () -> Unit = {},
    onEditProject: (Long) -> Unit = {}, onDeleteProject: (Long) -> Unit = {}) {
    val allFilters by vm.catalogFilters.collectAsStateWithLifecycle()
    val filter = allFilters[kind] ?: CatalogFilters()
    val rows = state.catalog(kind)
    val visible = filterCatalog(rows, filter)
    val saving by vm.saving.collectAsStateWithLifecycle()
    val saveError by vm.saveError.collectAsStateWithLifecycle()
    val worker = kind == CatalogKind.EMPLOYEES || kind == CatalogKind.SUBCONTRACTORS
    var showFilters by rememberSaveable(kind) { mutableStateOf(false) }
    var showSearch by rememberSaveable(kind) { mutableStateOf(false) }
    val activeFilterCount = listOf(filter.trade, filter.type, filter.status, filter.zone, filter.fromDate, filter.toDate)
        .count { it.isNotBlank() } + (if (filter.projectId != null) 1 else 0) + (if (filter.supplierId != null) 1 else 0)
    val datesInvalid = (filter.fromDate.isNotEmpty() && !validDate(filter.fromDate)) ||
        (filter.toDate.isNotEmpty() && !validDate(filter.toDate)) ||
        (filter.fromDate.isNotEmpty() && filter.toDate.isNotEmpty() && filter.fromDate > filter.toDate)
    fun update(value: CatalogFilters) = vm.filter(kind, value)
    BoxWithConstraints(Modifier.fillMaxSize()) {
    LazyColumn(modifier = Modifier.widthIn(max = 1040.dp).fillMaxWidth().align(Alignment.TopCenter).testTag("catalog-list"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 104.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { TextButton(onClick = onBack) { Text("Volver") } }
        item { Text(kind.title, style = MaterialTheme.typography.headlineMedium) }
        item { Button(onClick = { onNavigate(kind.newRoute) }) { Text("+ Añadir") } }
        if (BuildConfig.DEBUG || BuildConfig.QUICK_REGISTRATION_ENABLED) item {
            OutlinedButton(onClick = onQuickRegistration, modifier = Modifier.fillMaxWidth().testTag("quick-registration-entry")) {
                com.example.gestorempresa.ui.quickregistration.ComputerOutlineIcon(tint = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.width(8.dp))
                Text("Registro rápido desde ordenador")
            }
        }
        if (worker) item { OutlinedButton(onClick = { onNavigate("assignment") }) { Text("Zonas laborales") } }
        item {
            Row(Modifier.fillMaxWidth().horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { showSearch = if (filter.query.isNotBlank()) true else !showSearch }) {
                    Text(if (filter.query.isNotBlank()) "Búsqueda activa" else if (showSearch) "Ocultar búsqueda" else "Buscar")
                }
                OutlinedButton(onClick = { showFilters = !showFilters }) {
                    Text(if (showFilters) "Ocultar filtros" else "Filtros${if (activeFilterCount > 0) " · $activeFilterCount" else ""}")
                }
                if (filter != CatalogFilters()) TextButton(onClick = { update(CatalogFilters()); showSearch = false; showFilters = false }) { Text("Limpiar") }
            }
        }
        if (showSearch || filter.query.isNotBlank()) item {
            OutlinedTextField(filter.query, { update(filter.copy(query = it)) }, label = { Text("Buscar en ${kind.title.lowercase()}") },
                singleLine = true, modifier = Modifier.fillMaxWidth())
        }
        if (filter != CatalogFilters()) item {
            Row(Modifier.fillMaxWidth().horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (filter.query.isNotBlank()) ActiveFilter("Buscar: ${filter.query}") { update(filter.copy(query = "")) }
                if (filter.trade.isNotBlank()) ActiveFilter("Oficio: ${filter.trade}") { update(filter.copy(trade = "")) }
                if (filter.type.isNotBlank()) ActiveFilter("Tipo: ${filter.type}") { update(filter.copy(type = "")) }
                if (filter.status.isNotBlank()) ActiveFilter("Estado: ${filter.status}") { update(filter.copy(status = "")) }
                if (filter.zone.isNotBlank()) ActiveFilter("Zona: ${filter.zone}") { update(filter.copy(zone = "")) }
                filter.projectId?.let { id -> ActiveFilter("Proyecto: ${state.projects.firstOrNull { it.id == id }?.titulo.orEmpty()}") { update(filter.copy(projectId = null)) } }
                filter.supplierId?.let { id -> ActiveFilter("Proveedor: ${state.suppliers.firstOrNull { it.id == id }?.nombreEmpresa.orEmpty()}") { update(filter.copy(supplierId = null)) } }
                if (filter.fromDate.isNotBlank()) ActiveFilter("Desde: ${filter.fromDate}") { update(filter.copy(fromDate = "")) }
                if (filter.toDate.isNotBlank()) ActiveFilter("Hasta: ${filter.toDate}") { update(filter.copy(toDate = "")) }
            }
        }
        if (showFilters) {
            if (worker) item { FilterChoice("Oficio", filter.trade, rows.map { it.trade }) { update(filter.copy(trade = it)) } }
            if (kind != CatalogKind.SUPPLIERS && kind != CatalogKind.SUBCONTRACTORS) item {
                FilterChoice(if (kind == CatalogKind.MATERIALS) "Unidad" else "Tipo", filter.type, rows.map { it.type }) { update(filter.copy(type = it)) }
            }
            if (worker || kind == CatalogKind.PROJECTS) {
                item { FilterChoice("Estado", filter.status, if (worker) listOf("ACTIVO", "INACTIVO") else listOf("ACTIVO", "PAUSADO", "FINALIZADO", "PENDIENTE")) { update(filter.copy(status = it)) } }
                item { FilterChoice(if (worker) "Zona laboral" else "Ubicación", filter.zone, rows.map { it.zone }) { update(filter.copy(zone = it)) } }
            }
            if (worker) item { IdFilter("Servicio / proyecto", filter.projectId, state.projects.map { it.id to it.titulo }) { update(filter.copy(projectId = it)) } }
            if (kind == CatalogKind.MATERIALS) item { IdFilter("Proveedor", filter.supplierId, state.suppliers.map { it.id to it.nombreEmpresa }) { update(filter.copy(supplierId = it)) } }
            if (kind == CatalogKind.PROJECTS) {
                item { DateEntryField("Inicio desde (AAAA-MM-DD)", filter.fromDate, { update(filter.copy(fromDate = it)) }, true, datesInvalid) }
                item { DateEntryField("Inicio hasta (AAAA-MM-DD)", filter.toDate, { update(filter.copy(toDate = it)) }, true, datesInvalid) }
                if (datesInvalid) item { Text("Revisa las fechas y el orden del intervalo.", color = MaterialTheme.colorScheme.error) }
            }
        }
        item { Text("${visible.size} de ${rows.size} resultados", style = MaterialTheme.typography.labelLarge) }
        saveError?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
        when {
            state.loading -> item { CircularProgressIndicator() }
            state.error != null -> item { Text(state.error, color = MaterialTheme.colorScheme.error); Button(onClick = vm::retry) { Text("Reintentar") } }
            rows.isEmpty() -> item { EmptyCatalog("Todavía no hay registros. Pulsa + Añadir para crear el primero.") }
            visible.isEmpty() -> item { EmptyCatalog("No hay coincidencias. Prueba a limpiar la búsqueda y los filtros.") }
            else -> items(visible, key = { it.id }) { row ->
                if (kind == CatalogKind.PROJECTS) ProjectCatalogRow(row, saving,
                    result = state.projectCosts(row.id).result,
                    onOpen = { onSelect(CatalogSelection(kind, row.id)) },
                    onEdit = { onEditProject(row.id) }, onDelete = { onDeleteProject(row.id) },
                    onStatus = { status -> vm.save({ setProjectStatus(row.id, status) }, {}) })
                else Card(onClick = { onSelect(CatalogSelection(kind, row.id)) }, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            if (kind == CatalogKind.EMPLOYEES || kind == CatalogKind.SUBCONTRACTORS || kind == CatalogKind.PROJECTS) CatalogPicture(row, kind == CatalogKind.PROJECTS)
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(row.title, style = MaterialTheme.typography.titleMedium)
                                Text(row.subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if (row.status.isNotBlank()) Text(row.status, color = if (row.status == "ACTIVO") MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        if (worker) {
                            Text("Zona laboral: ${row.zone.ifBlank { "Sin indicar" }}")
                            Text("Asignado: ${state.projects.filter { it.id in row.projectIds }.joinToString { it.titulo }.ifBlank { "Sin asignación" }}")
                            TextButton(enabled = !saving, onClick = {
                                vm.save({ if (kind == CatalogKind.EMPLOYEES) setEmployeeActive(row.id, row.status != "ACTIVO") else setSubcontractorActive(row.id, row.status != "ACTIVO") }, {})
                            }) { Text(if (row.status == "ACTIVO") "Dar de baja" else "Reactivar") }
                        }
                        if (kind == CatalogKind.EMPLOYEES) TextButton(onClick = { onEditEmployee(row.id) }) { Text("Editar empleado") }
                        TextButton(onClick = { onSelect(CatalogSelection(kind, row.id)) }) { Text("Abrir ficha") }
                    }
                }
            }
        }
    }
    }
}

@Composable
private fun ProjectCatalogRow(row: CatalogRow, saving: Boolean, result: Double, onOpen: () -> Unit,
    onEdit: () -> Unit, onDelete: () -> Unit, onStatus: (String) -> Unit) {
    var menuOpen by rememberSaveable(row.id) { mutableStateOf(false) }
    Surface(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(10.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 2.dp, top = 5.dp, bottom = 5.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).clickable(onClickLabel = "Abrir ${row.title}", onClick = onOpen).padding(vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CatalogPicture(row, project = true)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(row.title, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                    Text(row.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    Text(if (row.type == "SERVICIO" && row.startDate.isNotBlank()) "${row.status} · ${row.startDate}" else row.status,
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    Text("Resultado ${if (result < 0) "−" else "+"}${"%.2f".format(kotlin.math.abs(result))} €",
                        style = MaterialTheme.typography.labelSmall)
                }
            }
            Box {
                IconButton(onClick = { menuOpen = true }, enabled = !saving,
                    modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "Acciones de ${row.title}")
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(text = { Text("Abrir ficha") }, onClick = { menuOpen = false; onOpen() })
                    DropdownMenuItem(leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                        text = { Text("Editar") }, onClick = { menuOpen = false; onEdit() })
                    Text("Cambiar estado", Modifier.padding(start = 16.dp, top = 6.dp), style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    listOf("ACTIVO", "PAUSADO", "FINALIZADO").filter { it != row.status }.forEach { status ->
                        DropdownMenuItem(text = { Text(status.lowercase().replaceFirstChar(Char::uppercase)) },
                            onClick = { menuOpen = false; onStatus(status) })
                    }
                    HorizontalDivider()
                    DropdownMenuItem(leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) },
                        text = { Text("Eliminar", color = MaterialTheme.colorScheme.error) },
                        onClick = { menuOpen = false; onDelete() })
                }
            }
        }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
}

@Composable
private fun ActiveFilter(label: String, onRemove: () -> Unit) {
    FilterChip(selected = true, onClick = onRemove, label = { Text("$label  ×") })
}

@Composable
private fun CatalogPicture(row: CatalogRow, project: Boolean) {
    Surface(shape = if (project) RoundedCornerShape(12.dp) else CircleShape,
        color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.size(if (project) 52.dp else 60.dp)) {
        LocalImage(row.photoPath, row.title, Modifier.fillMaxSize(), contentScale = if (project) ContentScale.Fit else ContentScale.Crop, maxSide = 256,
            placeholder = if (project) ({ Box(contentAlignment = Alignment.Center) { Text("🏢", style = MaterialTheme.typography.titleLarge) } })
                else ({ PersonPlaceholder(row.title.split(" ").take(2).mapNotNull { it.firstOrNull() }.joinToString("").uppercase()) }))
    }
}

@Composable internal fun EmptyCatalog(message: String) {
    Card(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Text(message, Modifier.padding(20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
@Composable private fun FilterChoice(label: String, value: String, options: List<String>, onChange: (String) -> Unit) {
    ChoiceField(label, value.ifBlank { "Todos" }, listOf("Todos") + options.filter { it.isNotBlank() }.distinct().sorted(), true) {
        onChange(if (it == "Todos") "" else it)
    }
}
@Composable private fun IdFilter(label: String, selected: Long?, options: List<Pair<Long, String>>, onChange: (Long?) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) { Text("$label: ${options.firstOrNull { it.first == selected }?.second ?: "Todos"}") }
        DropdownMenu(expanded, { expanded = false }) {
            DropdownMenuItem(text = { Text("Todos") }, onClick = { onChange(null); expanded = false })
            options.forEach { (id, title) -> DropdownMenuItem(text = { Text(title) }, onClick = { onChange(id); expanded = false }) }
        }
    }
}
