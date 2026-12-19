package com.example.gestorempresa.ui.advanced.documents

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.example.gestorempresa.data.local.HomeAttachment
import com.example.gestorempresa.data.media.AttachmentStorage
import com.example.gestorempresa.data.media.AttachmentAvailability
import com.example.gestorempresa.data.media.attachmentAvailability
import com.example.gestorempresa.data.media.attachmentAvailabilityLabel
import com.example.gestorempresa.ui.advanced.media.LocalImage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Visor de adjuntos dentro de la app: muestra los PDF página a página (PdfRenderer de Android)
 * y las imágenes a pantalla completa. También permite abrirlos con otra app o compartirlos.
 */
@Composable
fun AttachmentViewerScreen(file: HomeAttachment, ownerName: String, storage: AttachmentStorage, onBack: () -> Unit,
    photoFiles: List<HomeAttachment> = listOf(file), onEditPhoto: ((HomeAttachment) -> Unit)? = null, onDelete: ((HomeAttachment) -> Unit)? = null) {
    val context = LocalContext.current
    var confirmDelete by remember { mutableStateOf(false) }
    val photos = remember(photoFiles, file.id) { photoFiles.ifEmpty { listOf(file) } }
    val initialPhoto = photos.indexOfFirst { it.id == file.id }.coerceAtLeast(0)
    val pagerState = rememberPagerState(initialPage = initialPhoto, pageCount = { photos.size })
    val scope = rememberCoroutineScope()
    val activeFile = if (file.type == "FOTO") photos.getOrNull(pagerState.currentPage) ?: file else file
    val availability = attachmentAvailability(activeFile.path, storage.folder)
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = onBack) { Text("Volver") }
            Text(activeFile.name, style = MaterialTheme.typography.titleLarge)
            if (activeFile.description.isNotBlank()) Text(activeFile.description, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("$ownerName · ${categoryLabel(activeFile.category)}${activeFile.expiresAt?.let { " · Caduca: $it" }.orEmpty()}",
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (activeFile.type == "FOTO" && photos.size > 1) Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(enabled = pagerState.currentPage > 0, onClick = { scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) } }) { Text("‹ Anterior") }
                Text("${pagerState.currentPage + 1} de ${photos.size}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(enabled = pagerState.currentPage < photos.lastIndex, onClick = { scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) } }) { Text("Siguiente ›") }
            }
            if (availability != AttachmentAvailability.LOCAL) Text(attachmentAvailabilityLabel(availability) + ". Selecciona una copia desde la ficha.", color = MaterialTheme.colorScheme.error)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(enabled = availability == AttachmentAvailability.LOCAL, onClick = { openExternally(context, storage, activeFile, share = false) }) { Text("Abrir con…") }
                OutlinedButton(enabled = availability == AttachmentAvailability.LOCAL, onClick = { openExternally(context, storage, activeFile, share = true) }) { Text("Compartir") }
                if (activeFile.type == "FOTO" && availability == AttachmentAvailability.LOCAL && onEditPhoto != null) TextButton(onClick = { onEditPhoto(activeFile) }) { Text("Editar") }
                if (onDelete != null) TextButton(onClick = { confirmDelete = true }) { Text("Borrar") }
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                availability != AttachmentAvailability.LOCAL -> Text(attachmentAvailabilityLabel(availability), Modifier.padding(16.dp))
                activeFile.type == "FOTO" -> HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
                    ZoomablePhoto(photos[page].path, photos[page].name)
                }
                !File(activeFile.path).isFile -> Text("El archivo ya no está disponible en este dispositivo.", Modifier.padding(16.dp))
                activeFile.mimeType == "application/pdf" -> PdfPages(activeFile.path)
                activeFile.mimeType.startsWith("image/") -> LocalImage(activeFile.path, activeFile.name, Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit, maxSide = 2048)
                else -> Text("Vista previa no disponible. Usa «Abrir con…».", Modifier.padding(16.dp))
            }
        }
    }
    if (confirmDelete && onDelete != null) AlertDialog(onDismissRequest = { confirmDelete = false },
        title = { Text("¿Borrar ${activeFile.name}?") }, text = { Text("Se eliminará de este dispositivo. Esta acción no se puede deshacer.") },
        confirmButton = { Button(onClick = { confirmDelete = false; onDelete(activeFile) }) { Text("Borrar") } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancelar") } })
}

@Composable
fun ZoomablePhoto(path: String, name: String) {
    var scale by remember(path) { mutableFloatStateOf(1f) }
    var offsetX by remember(path) { mutableFloatStateOf(0f) }
    var offsetY by remember(path) { mutableFloatStateOf(0f) }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        if (File(path).isFile) {
            var decoded by remember(path) { mutableStateOf(false) }
            val bitmap by produceState<Bitmap?>(null, path) {
                value = withContext(Dispatchers.IO) { com.example.gestorempresa.data.media.decodePhotoBitmap(path, 2560) }
                decoded = true
            }
            bitmap?.let { image -> Image(image.asImageBitmap(), name,
                Modifier.fillMaxSize().pointerInput(path) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        do {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.count { it.pressed }
                            if (pressed > 1 || scale > 1f) {
                                val pan = event.calculatePan()
                                scale = (scale * event.calculateZoom()).coerceIn(1f, 6f)
                                val maxX = size.width * (scale - 1f) / 2f
                                val maxY = size.height * (scale - 1f) / 2f
                                offsetX = (offsetX + pan.x).coerceIn(-maxX, maxX)
                                offsetY = (offsetY + pan.y).coerceIn(-maxY, maxY)
                                event.changes.forEach { it.consume() }
                            }
                        } while (event.changes.any { it.pressed })
                    }
                }.pointerInput(path) { detectTapGestures(onDoubleTap = { scale = 1f; offsetX = 0f; offsetY = 0f }) }.graphicsLayer(scaleX = scale, scaleY = scale, translationX = offsetX, translationY = offsetY),
                contentScale = ContentScale.Fit) }
            if (decoded && bitmap == null) Text("No se puede abrir esta fotografía. Selecciona otra copia.", Modifier.padding(16.dp))
        } else Text("La fotografía ya no está disponible en este dispositivo.", Modifier.padding(16.dp))
    }
}

/** Abre el archivo en otra app (visor de PDF, galería…) o lo comparte (WhatsApp, correo…). */
fun openExternally(context: android.content.Context, storage: AttachmentStorage, file: HomeAttachment, share: Boolean) {
    if (attachmentAvailability(file.path, storage.folder) != AttachmentAvailability.LOCAL) {
        Toast.makeText(context, "No hay una copia local disponible para compartir o abrir.", Toast.LENGTH_SHORT).show()
        return
    }
    // Solo se concede permiso de LECTURA y solo a la app que elija el usuario, de forma temporal.
    // El ClipData es necesario para que el permiso pase a través del selector «Compartir».
    val uri = try { storage.shareUri(file.path) } catch (_: IllegalArgumentException) {
        Toast.makeText(context, "No se puede acceder a este archivo.", Toast.LENGTH_SHORT).show(); return
    }
    val intent = if (share) {
        val send = Intent(Intent.ACTION_SEND).setType(file.mimeType)
            .putExtra(Intent.EXTRA_STREAM, uri).putExtra(Intent.EXTRA_SUBJECT, file.name)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = android.content.ClipData.newRawUri(file.name, uri)
        Intent.createChooser(send, "Compartir ${file.name}").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    } else Intent(Intent.ACTION_VIEW).setDataAndType(uri, file.mimeType).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    try { context.startActivity(intent) } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "No hay ninguna app para abrir este archivo", Toast.LENGTH_SHORT).show()
    }
}

/** Muestra cada página del PDF como imagen, renderizándolas solo cuando aparecen en pantalla. */
@Composable
internal fun PdfPages(path: String) {
    var failed by remember(path) { mutableStateOf(false) }
    val renderer by produceState<PdfRenderer?>(null, path) {
        value = withContext(Dispatchers.IO) {
            try { PdfRenderer(ParcelFileDescriptor.open(File(path), ParcelFileDescriptor.MODE_READ_ONLY)) } catch (_: Exception) { failed = true; null }
        }
    }
    val current = renderer
    // PdfRenderer solo admite una página abierta a la vez, y no se puede cerrar mientras dibuja una.
    val lock = remember(path) { Mutex() }
    DisposableEffect(current) {
        onDispose { current?.let { pdf -> CoroutineScope(Dispatchers.IO).launch { lock.withLock { pdf.close() } } } }
    }
    if (current == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { if (failed) Text("No se puede abrir este PDF. Selecciona otra copia.") else CircularProgressIndicator() }
        return
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val widthPx = with(LocalDensity.current) { (maxWidth - 32.dp).roundToPx() }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(current.pageCount) { index ->
                var rendered by remember(current, index, widthPx) { mutableStateOf(false) }
                val page by produceState<ImageBitmap?>(null, current, index, widthPx) {
                    value = withContext(Dispatchers.IO) { lock.withLock { renderPage(current, index, widthPx) } }
                    rendered = true
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    page?.let { Image(it, "Página ${index + 1}", Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)).background(androidx.compose.ui.graphics.Color.White)) }
                        ?: Box(Modifier.fillMaxWidth().height(400.dp), contentAlignment = Alignment.Center) {
                            if (rendered) Text("No se puede mostrar esta página.") else CircularProgressIndicator()
                        }
                    Text("Página ${index + 1} de ${current.pageCount}", style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

private fun renderPage(renderer: PdfRenderer, index: Int, widthPx: Int): ImageBitmap? = try {
    val page = renderer.openPage(index)
    try {
        val width = widthPx.coerceIn(320, 2000)
        val height = (width.toFloat() * page.height / page.width).toInt()
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.WHITE)
        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        bitmap.asImageBitmap()
    } finally { page.close() }
} catch (_: Exception) { null }
