package com.example.gestorempresa.ui.advanced.documents

import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.gestorempresa.data.media.AttachmentStorage
import kotlinx.coroutines.CancellationException
import java.io.File

/** Preview a selected PDF through a private temporary copy. */
@Composable
fun DocumentUriPreview(uri: String, storage: AttachmentStorage, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var path by remember(uri) { mutableStateOf<String?>(null) }
    var error by remember(uri) { mutableStateOf(false) }
    LaunchedEffect(uri) {
        try {
            path = storage.savePendingGenerated("vista_pdf", "pdf") { output ->
                val input = requireNotNull(context.contentResolver.openInputStream(Uri.parse(uri)))
                input.use { from ->
                    val buffer = ByteArray(8192)
                    var size = 0L
                    while (true) {
                        val count = from.read(buffer)
                        if (count < 0) break
                        size += count
                        require(size <= 20L * 1024 * 1024)
                        output.write(buffer, 0, count)
                    }
                }
            }
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { error = true }
    }
    DisposableEffect(path) {
        val current = path
        onDispose { if (current != null) storage.deletePendingFile(current) }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxSize().padding(12.dp)) {
                TextButton(onClick = onDismiss) { Text("Cerrar vista previa") }
                when {
                    error -> Text("No se pudo abrir el PDF seleccionado.", color = MaterialTheme.colorScheme.error)
                    path != null -> PdfPages(path!!)
                    else -> CircularProgressIndicator()
                }
            }
        }
    }
}
