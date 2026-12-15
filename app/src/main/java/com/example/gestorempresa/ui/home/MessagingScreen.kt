package com.example.gestorempresa.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.example.gestorempresa.ui.advanced.communication.*
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

@Composable
fun MessagingScreen(state: HomeWorkspaceState, templateStore: MessageTemplateStore, onCreateService: () -> Unit = {}, onBack: () -> Unit) {
    // Las plantillas se eligen en el redactor después de conocer el tipo de destinatario.
    var contactKey by rememberSaveable { mutableStateOf("") }
    var selectedChannel by rememberSaveable { mutableStateOf(Channel.WHATSAPP) }
    val people = state.employees.map {
        Contact("EMPLEADO", it.id, "${it.nombre} ${it.apellidos}", "Empleado · ${it.oficio}", it.telefono, it.email)
    } + state.subcontractors.map {
        Contact("SUBCONTRATADO", it.id, it.nombreComercial, "Subcontratado · ${it.personaContacto}", it.telefono, it.email)
    } + state.suppliers.map {
        Contact("PROVEEDOR", it.id, it.nombreEmpresa, "Proveedor · ${it.personaContacto}", it.telefono, it.email)
    }
    val composingFor = people.firstOrNull { "${it.kind}:${it.id}" == contactKey }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxSize()) {
        item { Text("Mensajería", style = MaterialTheme.typography.headlineMedium) }
        item { Text("Contacta con empleados, subcontratados y proveedores. Al elegir un destinatario verás plantillas adecuadas para su tipo y podrás editar el mensaje antes de abrir WhatsApp o el correo.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        if (people.isEmpty()) item { EmptyCatalog("Aún no hay empleados ni subcontratados para contactar.") }
        items(people, key = { "${it.kind}:${it.id}" }) { person ->
            Card(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(person.name, style = MaterialTheme.typography.titleMedium)
                    Text(person.description, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (person.phone.isNotBlank()) Text(person.phone)
                    if (person.email.isNotBlank()) Text(person.email)
                    androidx.compose.foundation.layout.Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(enabled = whatsappNumber(person.phone) != null, onClick = {
                            contactKey = "${person.kind}:${person.id}"; selectedChannel = Channel.WHATSAPP
                        }) { Text("WhatsApp…") }
                        Button(enabled = person.email.isNotBlank(), onClick = {
                            contactKey = "${person.kind}:${person.id}"; selectedChannel = Channel.EMAIL
                        }) { Text("Correo…") }
                    }
                    androidx.compose.foundation.layout.Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(enabled = whatsappNumber(person.phone) != null && person.email.isNotBlank(), onClick = {
                            // Se abre el redactor, que envía por los dos canales paso a paso.
                            contactKey = "${person.kind}:${person.id}"; selectedChannel = Channel.BOTH
                        }) { Text("WhatsApp + Email…") }
                    }
                }
            }
        }
        item { androidx.compose.material3.TextButton(onClick = onBack) { Text("Volver a Inicio") } }
    }
    composingFor?.let { person ->
        // El redactor filtra las plantillas según person.kind.
        MessageComposerDialog(ContactInfo(person.kind, person.id, person.name,
            person.phone, person.email), state, templateStore, initialChannel = selectedChannel, onCreateService = onCreateService) { contactKey = "" }
    }
}

private data class Contact(val kind: String, val id: Long, val name: String, val description: String, val phone: String, val email: String)
