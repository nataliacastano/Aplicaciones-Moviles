package com.example.gestorempresa.ui.advanced.documents

import android.graphics.Bitmap
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.gestorempresa.data.media.DocumentCorner
import com.example.gestorempresa.data.media.DocumentQuadrilateral
import com.example.gestorempresa.data.media.decodeDocumentCropPreview
import com.example.gestorempresa.data.media.isValidDocumentQuadrilateral
import com.example.gestorempresa.ui.advanced.media.PhotoAdjustmentStore
import java.io.File
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Optional rectangular crop; the result remains temporary until the PDF is saved. */
@Composable
fun DocumentPageCropDialog(path: String, onConfirm: (File) -> Unit, onCancel: () -> Unit, initialPage: String? = null) {
    val context = LocalContext.current
    val store = remember(context) { PhotoAdjustmentStore(context) }
    val bitmap by produceState<Bitmap?>(null, path) {
        value = withContext(Dispatchers.IO) { decodeDocumentCropPreview(path) }
    }
    val initial = remember(path, initialPage) {
        runCatching {
            val values = org.json.JSONArray(File(initialPage + ".corners").readText())
            val points = List(8) { values.getDouble(it).toFloat() }
            val l = minOf(points[0], points[6]); val r = maxOf(points[2], points[4])
            val t = minOf(points[1], points[3]); val b = maxOf(points[5], points[7])
            listOf(l,t,r,t,r,b,l,b)
        }.getOrNull() ?: listOf(0f,0f,1f,0f,1f,1f,0f,1f)
    }
    var leftX by rememberSaveable(path) { mutableFloatStateOf(initial[0]) }
    var topY by rememberSaveable(path) { mutableFloatStateOf(initial[1]) }
    var rightX by rememberSaveable(path) { mutableFloatStateOf(initial[2]) }
    var rightY by rememberSaveable(path) { mutableFloatStateOf(initial[3]) }
    var bottomRightX by rememberSaveable(path) { mutableFloatStateOf(initial[4]) }
    var bottomRightY by rememberSaveable(path) { mutableFloatStateOf(initial[5]) }
    var bottomLeftX by rememberSaveable(path) { mutableFloatStateOf(initial[6]) }
    var bottomLeftY by rememberSaveable(path) { mutableFloatStateOf(initial[7]) }
    val corners = DocumentQuadrilateral(
        DocumentCorner(leftX, topY), DocumentCorner(rightX, rightY),
        DocumentCorner(bottomRightX, bottomRightY), DocumentCorner(bottomLeftX, bottomLeftY)
    )
    val effects = remember(initialPage) { runCatching { org.json.JSONArray(File(initialPage + ".effects").readText()) }.getOrNull() }
    var turns by rememberSaveable(path) { mutableIntStateOf(effects?.optInt(0) ?: 0) }
    var filter by rememberSaveable(path) { mutableStateOf(effects?.optString(1, "Original") ?: "Original") }
    var preview by rememberSaveable(path) { mutableStateOf(initialPage != null) }
    val previewImage by produceState<Bitmap?>(null, bitmap, corners, turns, filter, preview) {
        val source = bitmap
        value = if (!preview || source == null || !isValidDocumentQuadrilateral(corners)) null else withContext(Dispatchers.Default) {
            runCatching {
                val cut = com.example.gestorempresa.data.media.cropDocumentPerspective(source, corners, 1200)
                val result = com.example.gestorempresa.data.media.applyDocumentEffects(cut, turns, filter)
                if (result !== cut) cut.recycle()
                result
            }.getOrNull()
        }
    }
    var working by remember { mutableStateOf(false) }
    var activeCorner by remember { mutableIntStateOf(-1) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val latestCorners by rememberUpdatedState(corners)
    val latestMove = rememberUpdatedState<(Int, DocumentCorner) -> Unit> { index, point ->
        val x = point.x
        val y = point.y
        if (index == 0 || index == 3) {
            leftX = x.coerceAtMost(rightX - .05f); bottomLeftX = leftX
        } else {
            rightX = x.coerceAtLeast(leftX + .05f); bottomRightX = rightX
        }
        if (index == 0 || index == 1) {
            topY = y.coerceAtMost(bottomLeftY - .05f); rightY = topY
        } else {
            bottomLeftY = y.coerceAtLeast(topY + .05f); bottomRightY = bottomLeftY
        }
        error = null
    }
    val valid = isValidDocumentQuadrilateral(corners)
    var cropping by rememberSaveable(path) { mutableStateOf(initialPage != null) }

    Dialog(onDismissRequest = { if (!working) onCancel() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxWidth(.96f).widthIn(max = 920.dp).fillMaxHeight(.96f),
            shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Vista previa de página", style = MaterialTheme.typography.titleLarge)
                Text("Acepta la página completa o ajusta el recorte rectangular.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (preview) Box(Modifier.weight(1f).fillMaxWidth().background(Color(0xFF202124)), contentAlignment = Alignment.Center) {
                    previewImage?.let { androidx.compose.foundation.Image(it.asImageBitmap(), "Resultado de la página", Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Fit) }
                        ?: CircularProgressIndicator()
                } else if (!cropping) Box(Modifier.weight(1f).fillMaxWidth().background(Color(0xFF202124)), contentAlignment = Alignment.Center) {
                    bitmap?.let { androidx.compose.foundation.Image(it.asImageBitmap(), "Página completa", Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Fit) } ?: CircularProgressIndicator()
                } else BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().background(Color(0xFF202124), RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center) {
                    val image = bitmap
                    if (image == null) {
                        Text("No se pudo abrir la fotografía. Cancela y elige otra.", color = Color.White)
                    } else {
                        val display = remember(image) { image.asImageBitmap() }
                        val touchRadius = with(androidx.compose.ui.platform.LocalDensity.current) { 56.dp.toPx() }
                        Canvas(Modifier.fillMaxSize().pointerInput(image.width, image.height) {
                            detectDragGestures(onDragStart = { position ->
                                val current = latestCorners.points()
                                val sx = min(size.width / image.width, size.height / image.height)
                                val dx = (size.width - image.width * sx) / 2f
                                val dy = (size.height - image.height * sx) / 2f
                                val nearest = current.indices.minByOrNull { index ->
                                    val x = dx + current[index].x * image.width * sx
                                    val y = dy + current[index].y * image.height * sx
                                    hypot((position.x - x).toDouble(), (position.y - y).toDouble())
                                } ?: -1
                                val x = if (nearest >= 0) dx + current[nearest].x * image.width * sx else 0f
                                val y = if (nearest >= 0) dy + current[nearest].y * image.height * sx else 0f
                                activeCorner = if (nearest >= 0 && hypot((position.x - x).toDouble(), (position.y - y).toDouble()) <= touchRadius) nearest else -1
                            }, onDragEnd = { activeCorner = -1 }, onDragCancel = { activeCorner = -1 }) { change, _ ->
                                val selected = activeCorner
                                if (selected >= 0) {
                                    val sx = min(size.width / image.width, size.height / image.height)
                                    val dx = (size.width - image.width * sx) / 2f
                                    val dy = (size.height - image.height * sx) / 2f
                                    latestMove.value(selected, DocumentCorner(
                                        ((change.position.x - dx) / (image.width * sx)).coerceIn(0f, 1f),
                                        ((change.position.y - dy) / (image.height * sx)).coerceIn(0f, 1f)
                                    ))
                                    change.consume()
                                }
                            }
                        }) {
                            val scale = min(size.width / image.width, size.height / image.height)
                            val drawnWidth = (image.width * scale).roundToInt().coerceAtLeast(1)
                            val drawnHeight = (image.height * scale).roundToInt().coerceAtLeast(1)
                            val dx = ((size.width - drawnWidth) / 2f).roundToInt()
                            val dy = ((size.height - drawnHeight) / 2f).roundToInt()
                            drawImage(display, dstOffset = IntOffset(dx, dy), dstSize = IntSize(drawnWidth, drawnHeight))
                            val points = corners.points().map { Offset(dx + it.x * drawnWidth, dy + it.y * drawnHeight) }
                            val polygon = Path().apply {
                                moveTo(points[0].x, points[0].y)
                                points.drop(1).forEach { lineTo(it.x, it.y) }
                                close()
                            }
                            drawPath(polygon, Color(0x332DCE9A))
                            drawPath(polygon, if (valid) Color(0xFF64E2B0) else Color(0xFFFF6B6B), style = Stroke(width = 3.dp.toPx()))
                            points.forEachIndexed { index, point ->
                                drawCircle(Color.Black.copy(alpha = .55f), radius = 30.dp.toPx(), center = point)
                                drawCircle(if (valid) Color(0xFF85F0C3) else Color(0xFFFF8B80), radius = 23.dp.toPx(), center = point)
                                drawCircle(Color.White, radius = 9.dp.toPx(), center = point)

                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf("Original", "Blanco y negro", "Escala de grises", "Contraste").forEach { label ->
                        FilterChip(selected = filter == label, onClick = { filter = label; preview = true }, label = { Text(label) })
                    }
                }
                Row { TextButton(onClick = { cropping = !cropping; preview = false; if (!cropping) { leftX = 0f; topY = 0f; rightX = 1f; rightY = 0f; bottomRightX = 1f; bottomRightY = 1f; bottomLeftX = 0f; bottomLeftY = 1f } }) { Text(if (cropping) "Página completa" else "Recortar") }
                    TextButton(onClick = { turns = (turns + 1) % 4; preview = true }) { Text("Girar") }
                    TextButton(onClick = { preview = !preview }, enabled = valid) { Text(if (preview) "Volver al ajuste" else "Vista previa") } }
                if (!valid) Text("El recorte debe tener un ancho y alto suficientes.",
                    color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(enabled = !working, onClick = {
                        leftX = 0f; topY = 0f; rightX = 1f; rightY = 0f
                        bottomRightX = 1f; bottomRightY = 1f; bottomLeftX = 0f; bottomLeftY = 1f; cropping = false
                        error = null; turns = 0; filter = "Original"; preview = false
                    }) { Text("Restablecer") }
                    Spacer(Modifier.weight(1f))
                    OutlinedButton(enabled = !working, onClick = onCancel) { Text("Volver") }
                    Button(enabled = bitmap != null && valid && !working, onClick = {
                        val source = bitmap ?: return@Button
                        working = true
                        scope.launch {
                            var result: File? = null
                            try {
                                result = withContext(Dispatchers.IO) { store.documentPage(source, latestCorners, turns, filter, path) }
                                onConfirm(requireNotNull(result))
                                result = null
                            } catch (cancelled: CancellationException) { throw cancelled }
                            catch (_: Exception) { error = "No se pudo ajustar la página. Revisa el recorte e inténtalo otra vez." }
                            finally { result?.let { store.discard(it.absolutePath) }; working = false }
                        }
                    }) { Text(if (working) "Guardando…" else "Aceptar página") }
                }
            }
        }
    }
}
