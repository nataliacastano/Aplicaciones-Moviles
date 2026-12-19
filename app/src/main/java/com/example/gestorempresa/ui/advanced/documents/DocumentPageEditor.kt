package com.example.gestorempresa.ui.advanced.documents

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.gestorempresa.data.media.applyDocumentEffects
import com.example.gestorempresa.data.media.decodeDocumentCropPreview
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Edits the whole document page. The source is never cropped. */
@Composable
fun DocumentPageEditor(path: String, initialPage: String? = null, onConfirm: (File) -> Unit, onCancel: () -> Unit) {
    val effects = remember(initialPage) {
        runCatching { org.json.JSONArray(File(initialPage + ".effects").readText()) }.getOrNull()
    }
    var turns by rememberSaveable(path) { mutableIntStateOf(effects?.optInt(0) ?: 0) }
    var filter by rememberSaveable(path) { mutableStateOf(effects?.optString(1, "Original") ?: "Original") }
    val source by produceState<Bitmap?>(null, path) {
        value = withContext(Dispatchers.IO) { decodeDocumentCropPreview(path) }
    }
    val image by produceState<Bitmap?>(null, source, turns, filter) {
        val original = source
        value = if (original == null) null else withContext(Dispatchers.Default) { applyDocumentEffects(original, turns, filter) }
    }
    var working by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    Dialog(onDismissRequest = { if (!working) onCancel() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxWidth(.96f).widthIn(max = 920.dp).fillMaxHeight(.96f), shape = RoundedCornerShape(24.dp)) {
            Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Vista previa de página", style = MaterialTheme.typography.titleLarge)
                Box(Modifier.weight(1f).fillMaxWidth().background(Color(0xFF202124)), contentAlignment = Alignment.Center) {
                    val current = image
                    if (current != null) Image(current.asImageBitmap(), "Página completa", Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                    else Text("Preparando vista previa…", color = Color.White)
                }
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf("Original", "Blanco y negro", "Escala de grises", "Contraste").forEach { label ->
                        FilterChip(selected = filter == label, onClick = { filter = label }, label = { Text(label) })
                    }
                }
                TextButton(onClick = { turns = (turns + 1) % 4 }) { Text("Girar") }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(enabled = !working, onClick = onCancel) { Text("Volver") }
                    Button(enabled = source != null && !working, onClick = {
                        val original = source ?: return@Button
                        working = true
                        scope.launch {
                            try {
                                val result = withContext(Dispatchers.IO) {
                                    val input = File(path)
                                    val target = File(input.parentFile, "pagina_${UUID.randomUUID()}.jpg")
                                    val rendered = applyDocumentEffects(original, turns, filter)
                                    try {
                                        target.outputStream().use { check(rendered.compress(Bitmap.CompressFormat.JPEG, 95, it)) }
                                        input.copyTo(File(target.absolutePath + ".source"), overwrite = false)
                                        File(target.absolutePath + ".effects").writeText(org.json.JSONArray().put(turns).put(filter).toString())
                                        target
                                    } catch (e: Exception) {
                                        target.delete(); File(target.absolutePath + ".source").delete(); File(target.absolutePath + ".effects").delete()
                                        throw e
                                    } finally { if (rendered !== original) rendered.recycle() }
                                }
                                onConfirm(result)
                            } catch (e: CancellationException) { throw e }
                            catch (_: Exception) { error = "No se pudo guardar la página. Inténtalo de nuevo." }
                            finally { working = false }
                        }
                    }) { Text(if (working) "Guardando…" else "Aceptar página") }
                }
            }
        }
    }
}
