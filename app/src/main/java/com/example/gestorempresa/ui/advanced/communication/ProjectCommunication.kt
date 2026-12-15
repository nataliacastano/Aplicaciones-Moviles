package com.example.gestorempresa.ui.advanced.communication

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.gestorempresa.ui.home.HomeWorkspaceState

/** Reutiliza el redactor de contactos desde la ficha, conservando el proyecto seleccionado. */
@Composable
fun ProjectCommunication(projectId: Long, state: HomeWorkspaceState, templates: MessageTemplateStore) {
    var choosing by rememberSaveable(projectId) { mutableStateOf(false) }
    var selectedKind by rememberSaveable(projectId) { mutableStateOf("") }
    var selectedId by rememberSaveable(projectId) { mutableLongStateOf(0L) }
    val assigned = state.assignments.filter { it.projectId == projectId && it.workerKind == "SUBCONTRATADO" }.map { it.workerId }.toSet()
    val supplierIds = state.materialUses.filter { it.unidadTrabajoId == projectId }
        .mapNotNull { use -> state.materials.firstOrNull { it.id == use.materialId }?.proveedorId }.toSet()
    val contacts = state.subcontractors.filter { it.id in assigned }.map {
        ContactInfo("SUBCONTRATADO", it.id, it.personaContacto.ifBlank { it.nombreComercial }, it.telefono, it.email)
    } + state.suppliers.filter { it.id in supplierIds }.map {
        ContactInfo("PROVEEDOR", it.id, it.personaContacto.ifBlank { it.nombreEmpresa }, it.telefono, it.email)
    }
    OutlinedButton(onClick = { choosing = true }, modifier = Modifier.fillMaxWidth()) { Text("Contactar desde este proyecto") }
    if (choosing) AlertDialog(onDismissRequest = { choosing = false }, title = { Text("Elegir destinatario") }, text = {
        Column {
            if (contacts.isEmpty()) Text("No hay subcontratistas asignados ni proveedores de materiales registrados en este proyecto.")
            contacts.forEach { contact ->
                TextButton(onClick = { selectedKind = contact.kind; selectedId = contact.id; choosing = false }) {
                    Text("${contact.name} · ${if (contact.kind == "PROVEEDOR") "Proveedor" else "Subcontratista"}")
                }
            }
        }
    }, confirmButton = { TextButton(onClick = { choosing = false }) { Text("Cerrar") } })
    contacts.firstOrNull { it.kind == selectedKind && it.id == selectedId }?.let { contact ->
        MessageComposerDialog(contact, state, templates, projectId = projectId) { selectedId = 0; selectedKind = "" }
    }
}