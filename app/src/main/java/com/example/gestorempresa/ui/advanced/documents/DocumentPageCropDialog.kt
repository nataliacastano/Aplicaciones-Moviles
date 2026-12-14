package com.example.gestorempresa.ui.advanced.documents

import android.graphics.Bitmap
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

/** Full-screen, free-form four-corner crop; the result remains temporary until the PDF is saved. */
@Composable
fun DocumentPageCropDialog(path: String, onConfirm: (File) -> Unit, onCancel: () -> Unit) {
    val context = LocalContext.current
    val store = remember(context) { PhotoAdjustmentStore(context) }
    val bitmap by produceState<Bitmap?>(null, path) {
        value = withContext(Dispatchers.IO) { decodeDocumentCropPreview(path) }
    }
    var leftX by rememberSaveable(path) { mutableFloatStateOf(.035f) }
    var topY by rememberSaveable(path) { mutableFloatStateOf(.035f) }
    var rightX by rememberSaveable(path) { mutableFloatStateOf(.965f) }
    var rightY by rememberSaveable(path) { mutableFloatStateOf(.035f) }
    var bottomRightX by rememberSaveable(path) { mutableFloatStateOf(.965f) }
    var bottomRightY by rememberSaveable(path) { mutableFloatStateOf(.965f) }
    var bottomLeftX by rememberSaveable(path) { mutableFloatStateOf(.035f) }
    var bottomLeftY by rememberSaveable(path) { mutableFloatStateOf(.965f) }
    val corners = DocumentQuadrilateral(
        DocumentCorner(leftX, topY), DocumentCorner(rightX, rightY),
        DocumentCorner(bottomRightX, bottomRightY), DocumentCorner(bottomLeftX, bottomLeftY)
    )
    var working by remember { mutableStateOf(false) }
    var activeCorner by remember { mutableIntStateOf(-1) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val latestCorners by rememberUpdatedState(corners)
    val latestMove = rememberUpdatedState<(Int, DocumentCorner) -> Unit> { index, point ->
        when (index) {
            0 -> { leftX = point.x; topY = point.y }
            1 -> { rightX = point.x; rightY = point.y }
            2 -> { bottomRightX = point.x; bottomRightY = point.y }
            else -> { bottomLeftX = point.x; bottomLeftY = point.y }
        }
        error = null
    }
    val valid = isValidDocumentQuadrilateral(corners)

    Dialog(onDismissRequest = { if (!working) onCancel() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxWidth(.96f).widthIn(max = 920.dp).fillMaxHeight(.96f),
            shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Ajustar esquinas del documento", style = MaterialTheme.typography.titleLarge)
                Text("Arrastra cada punto hasta una esquina de la página. El recorte corrige la perspectiva y conserva su orientación.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().background(Color(0xFF202124), RoundedCornerShape(12.dp)),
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
                                drawContext.canvas.nativeCanvas.drawText("${index + 1}", point.x + 19.dp.toPx(), point.y - 20.dp.toPx(),
                                    android.graphics.Paint().apply { color = android.graphics.Color.WHITE; textSize = 14.dp.toPx(); isFakeBoldText = true })
                            }
                        }
                    }
                }
                if (!valid) Text("Las esquinas deben rodear el documento sin cruzarse. Ajusta los puntos en orden.",
                    color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(enabled = !working, onClick = {
                        leftX = .035f; topY = .035f; rightX = .965f; rightY = .035f
                        bottomRightX = .965f; bottomRightY = .965f; bottomLeftX = .035f; bottomLeftY = .965f
                        error = null
                    }) { Text("Restablecer") }
                    Spacer(Modifier.weight(1f))
                    OutlinedButton(enabled = !working, onClick = onCancel) { Text("Volver") }
                    Button(enabled = bitmap != null && valid && !working, onClick = {
                        val source = bitmap ?: return@Button
                        working = true
                        scope.launch {
                            var result: File? = null
                            try {
                                result = withContext(Dispatchers.IO) { store.cropDocument(source, latestCorners) }
                                onConfirm(requireNotNull(result))
                                result = null
                            } catch (cancelled: CancellationException) { throw cancelled }
                            catch (_: Exception) { error = "No se pudo ajustar la página. Revisa las cuatro esquinas e inténtalo otra vez." }
                            finally { result?.let { store.discard(it.absolutePath) }; working = false }
                        }
                    }) { Text(if (working) "Recortando…" else "Usar página") }
                }
            }
        }
    }
}
