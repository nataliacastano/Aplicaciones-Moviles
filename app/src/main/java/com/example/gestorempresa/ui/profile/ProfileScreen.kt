package com.example.gestorempresa.ui.profile

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.key
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import android.net.Uri
import com.example.gestorempresa.data.media.AttachmentStorage
import com.example.gestorempresa.ui.advanced.media.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.gestorempresa.domain.auth.Empresa
import com.example.gestorempresa.domain.profile.DatosPerfil
import com.example.gestorempresa.domain.profile.PerfilAdministrador
import com.example.gestorempresa.ui.profile.components.ProfileAvatar
import com.example.gestorempresa.ui.profile.components.ProfileEditForm
import com.example.gestorempresa.ui.profile.components.ProfileInfoRow
import com.example.gestorempresa.ui.profile.components.ProfileInfoSection

/**
 * Pantalla de Perfil conectada a su ViewModel.
 * Se encarga de lo que depende de Android (selector de imágenes y botón Atrás)
 * y delega el dibujo en [ProfileContent].
 */
@Composable
fun ProfileScreen(viewModel: ProfileViewModel, modifier: Modifier = Modifier) {
    val state by viewModel.ui.collectAsStateWithLifecycle()

    val owner = state.perfil?.usuarioId
    key(owner) {
        val context = LocalContext.current
        val store = remember(context) { PhotoAdjustmentStore(context) }
        val storage = remember(state.perfil?.empresa?.id) { AttachmentStorage(context, state.perfil?.empresa?.id ?: 0) }
        val currentProfile by rememberUpdatedState(state.perfil)
        val scope = rememberCoroutineScope()
        var sources by remember { mutableStateOf(false) }
        var preparing by remember { mutableStateOf(false) }
        var pendingPath by rememberSaveable(owner) { mutableStateOf<String?>(null) }
        val picker = rememberPhotoPicker(storage) { images ->
            val id = owner
            if (id != null && !preparing) scope.launch {
                preparing = true
                var prepared: java.io.File? = null
                try {
                    prepared = store.prepare(images.first())
                    if (currentProfile?.usuarioId == id) { pendingPath = prepared.path; prepared = null }
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { viewModel.mostrarErrorFoto() }
                finally { prepared?.let { store.discard(it.path) }; preparing = false }
            }
        }
        BackHandler(enabled = state.editando) { if (!state.guardando) viewModel.cancelarEdicion() }
        var editingPhoto by rememberSaveable(owner) { mutableStateOf(false) }
        ProfileContent(state = state.copy(guardando = state.guardando || preparing),
            onElegirFoto = { if (!preparing && !state.guardando) sources = true },
            onQuitarFoto = viewModel::eliminarFoto, onEditar = viewModel::empezarEdicion,
            onCambio = viewModel::editar, onGuardar = viewModel::guardar, onCancelar = viewModel::cancelarEdicion,
            onMensajeMostrado = viewModel::mensajeMostrado, modifier = modifier, onEditarFoto = { editingPhoto = true })
        if (sources) PhotoSourceDialog(
            onCamera = { sources = false; picker.takePhoto() },
            onGallery = { sources = false; picker.pickFromGallery() },
            onDismiss = { sources = false })
        if (editingPhoto) state.perfil?.fotoRuta?.let { saved ->
            val source = java.io.File(saved + ".source").takeIf { it.isFile }?.path ?: saved
            PhotoAdjustmentScreen(source, savedPath = saved, title = "Editar fotografía guardada", onCancel = { editingPhoto = false }, onConfirm = { cropped ->
                viewModel.cambiarFoto(Uri.fromFile(cropped).toString(), owner) { store.discard(cropped.path); editingPhoto = false }
            })
        }
        pendingPath?.let { path ->
            PhotoAdjustmentScreen(path,
                onConfirm = { cropped ->
                    pendingPath = null
                    store.discard(path)
                    viewModel.cambiarFoto(Uri.fromFile(cropped).toString(), owner) { store.discard(cropped.path) }
                },
                onCancel = { pendingPath = null; store.discard(path) })
        }
    }
}

/** Dibuja la pantalla a partir del estado. No conoce el ViewModel, por eso se puede previsualizar. */
@Composable
fun ProfileContent(
    state: ProfileUiState,
    onElegirFoto: () -> Unit,
    onQuitarFoto: () -> Unit,
    onEditar: () -> Unit,
    onCambio: (DatosPerfil) -> Unit,
    onGuardar: () -> Unit,
    onCancelar: () -> Unit,
    onMensajeMostrado: () -> Unit,
    modifier: Modifier = Modifier,
    onEditarFoto: () -> Unit = {}
) {
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(state.mensaje) {
        state.mensaje?.let {
            snackbar.showSnackbar(it)
            onMensajeMostrado()
        }
    }

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbar) },
        contentWindowInsets = WindowInsets(0) // los márgenes del sistema los pone la navegación principal
    ) { padding ->
        val perfil = state.perfil
        when {
            state.cargando -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            perfil == null -> Box(Modifier.fillMaxSize().padding(padding).padding(24.dp), contentAlignment = Alignment.Center) {
                Text("No se ha encontrado el perfil del usuario.")
            }
            else -> Column(
                Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text("Mi perfil", style = MaterialTheme.typography.headlineMedium)
                CabeceraPerfil(perfil, state.guardando, onElegirFoto, onQuitarFoto, onEditarFoto)

                if (state.editando) {
                    ProfileEditForm(
                        datos = state.formulario, errores = state.errores, email = perfil.email,
                        guardando = state.guardando, intentoValidacion = state.intentoValidacion, onCambio = onCambio, onGuardar = onGuardar, onCancelar = onCancelar
                    )
                } else {
                    DatosPerfilSecciones(perfil)
                    Button(onClick = onEditar, modifier = Modifier.fillMaxWidth()) { Text("Editar datos") }
                }
            }
        }
    }
}

/** Foto, nombre y cargo del administrador, con los botones para cambiar la foto. */
@Composable
private fun CabeceraPerfil(perfil: PerfilAdministrador, guardando: Boolean, onElegirFoto: () -> Unit, onQuitarFoto: () -> Unit, onEditarFoto: () -> Unit) {
    var viewing by androidx.compose.runtime.remember(perfil.fotoRuta) { androidx.compose.runtime.mutableStateOf(false) }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.clickable(enabled = perfil.fotoRuta != null) { viewing = true }) { ProfileAvatar(perfil.fotoRuta, perfil.iniciales) }
        if (perfil.fotoRuta != null) androidx.compose.material3.TextButton(onClick = { viewing = true }) { Text("Ver fotografía") }
        androidx.compose.material3.TextButton(onClick = onElegirFoto, enabled = !guardando) { Text(if (perfil.fotoRuta == null) "Añadir foto" else "Cambiar foto") }
        Text(perfil.nombreCompleto, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 8.dp))
        Text(
            listOf(perfil.cargo, perfil.empresa.nombre).filter { it.isNotBlank() }.joinToString(" · "),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {

            if (perfil.fotoRuta != null) {
                TextButton(onClick = onEditarFoto, enabled = !guardando) { Text("Editar encuadre") }
                TextButton(onClick = onQuitarFoto, enabled = !guardando) { Text("Quitar foto") }
            }
        }
    }
    if (viewing && perfil.fotoRuta != null) {
        val photo = com.example.gestorempresa.data.local.HomeAttachment(id = 1, ownerKind = "PERFIL", ownerId = 0,
            type = "FOTO", category = "FOTO", name = "Foto de perfil", path = perfil.fotoRuta!!, mimeType = "image/jpeg", createdAt = "")
        com.example.gestorempresa.ui.advanced.documents.FullscreenPhotos(listOf(photo), 1) { viewing = false }
    }
}

/** Las tres tarjetas de información: datos personales, empresa y cuenta. */
@Composable
private fun DatosPerfilSecciones(perfil: PerfilAdministrador) {
    ProfileInfoSection("Datos personales") {
        ProfileInfoRow("Nombre", perfil.nombre)
        ProfileInfoRow("Apellidos", perfil.apellidos)
        ProfileInfoRow("Teléfono", perfil.telefono)
        ProfileInfoRow("Dirección", perfil.direccion)
        ProfileInfoRow("DNI / NIE", perfil.dni)
        ProfileInfoRow("Cargo", perfil.cargo, mostrarSeparador = false)
    }
    ProfileInfoSection("Empresa") {
        ProfileInfoRow("Nombre", perfil.empresa.nombre)
        ProfileInfoRow("Sector", perfil.empresa.sector, mostrarSeparador = false)
    }
    ProfileInfoSection("Cuenta") {
        ProfileInfoRow("Correo electrónico", perfil.email)
        ProfileInfoRow("Rol", if (perfil.rol == "ADMIN") "Administrador" else perfil.rol, mostrarSeparador = false)
    }
}

// --- Vista previa en Android Studio (pestaña "Split" o "Design") ---

private val perfilEjemplo = PerfilAdministrador(
    usuarioId = 1, nombre = "Juan", apellidos = "Pérez López", email = "juan@construccionesmurcia.es",
    rol = "ADMIN", telefono = "600 123 456", dni = "", cargo = "Gerente", fotoRuta = null,
    empresa = Empresa(1, "Construcciones Murcia", "Construcción")
)

@Preview(name = "Perfil", showBackground = true, widthDp = 393, heightDp = 852)
@Composable
private fun ProfilePreview() {
    MaterialTheme {
        ProfileContent(ProfileUiState(cargando = false, perfil = perfilEjemplo), {}, {}, {}, {}, {}, {}, {})
    }
}

@Preview(name = "Perfil · editando", showBackground = true, widthDp = 393, heightDp = 852)
@Composable
private fun ProfileEditPreview() {
    MaterialTheme {
        ProfileContent(
            ProfileUiState(cargando = false, perfil = perfilEjemplo, editando = true, formulario = DatosPerfil("Juan", "Pérez López", "600 123 456", "", "Gerente", "Construcciones Murcia", "Construcción")),
            {}, {}, {}, {}, {}, {}, {}
        )
    }
}
