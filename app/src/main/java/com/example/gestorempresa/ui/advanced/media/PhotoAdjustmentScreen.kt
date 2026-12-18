package com.example.gestorempresa.ui.advanced.media

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.gestorempresa.data.media.PhotoCrop
import com.example.gestorempresa.data.media.decodePhotoBitmap
import java.io.File
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun rotated(source: android.graphics.Bitmap, turns: Int): android.graphics.Bitmap {
    if (turns % 4 == 0) return source
    return android.graphics.Bitmap.createBitmap(source, 0, 0, source.width, source.height,
        android.graphics.Matrix().apply { postRotate((turns % 4) * 90f) }, true)
}

/** The preview and exported pixels use the same oriented bitmap and crop coordinates. */
@Composable
fun PhotoAdjustmentScreen(path: String, onConfirm: suspend (File) -> Unit, onCancel: () -> Unit,
    title: String = "Ajustar fotografía", circleGuide: Boolean = true, savedPath: String? = null) {
    val context = LocalContext.current
    val store = remember(context) { PhotoAdjustmentStore(context) }
    val source by produceState<android.graphics.Bitmap?>(null, path) {
        value = withContext(Dispatchers.IO) { decodePhotoBitmap(path, 2400) }
    }
    val savedFrame = remember(path) { runCatching { org.json.JSONArray(File((savedPath ?: path) + ".frame").readText()) }.getOrNull() }
    var turns by rememberSaveable(path) { mutableIntStateOf(savedFrame?.optInt(4) ?: 0) }
    val image by produceState<android.graphics.Bitmap?>(null, source, turns) {
        val original = source
        value = if (original == null) null else withContext(Dispatchers.Default) { rotated(original, turns) }
    }
    var edges by rememberSaveable(path) { mutableStateOf(if (savedFrame != null) List(4) { savedFrame.optDouble(it).toFloat() } else listOf(0f, 0f, 1f, 1f)) }
    var ratio by rememberSaveable(path) { mutableStateOf("Original") }
    var preview by rememberSaveable(path) { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val crop = PhotoCrop(edges[0], edges[1], edges[2], edges[3])
    val ratios = linkedMapOf("Libre" to 0f, "Original" to -1f, "1:1" to 1f, "4:3" to 4f/3, "3:4" to 3f/4, "16:9" to 16f/9, "9:16" to 9f/16)
    Dialog(onDismissRequest = { if (!saving) onCancel() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = Color(0xFF202124), contentColor = Color.White) {
            Column(Modifier.fillMaxSize().safeDrawingPadding().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                Text(if (preview) "Vista previa del resultado" else "Arrastra los bordes para recortar. Desliza dentro para mover el encuadre.",
                    style = MaterialTheme.typography.bodySmall)
                Box(Modifier.weight(1f).fillMaxWidth().background(Color(0xFF111111)), contentAlignment = Alignment.Center) {
                    val current = image
                    if (current == null) Text(if (source == null) "No se pudo cargar la imagen o sigue cargando." else "Preparando…")
                    else {
                        val picture = remember(current) { current.asImageBitmap() }
                        Canvas(Modifier.fillMaxSize().semantics { contentDescription = "Área de recorte de fotografía" }
                            .pointerInput(current, preview) {
                                if (!preview) awaitEachGesture {
                                    awaitFirstDown(requireUnconsumed = false)
                                    do {
                                        val event = awaitPointerEvent(PointerEventPass.Initial)
                                        if (event.changes.count { it.pressed } >= 2) {
                                            val z = event.calculateZoom()
                                            val pan = event.calculatePan()
                                            val scale = min(size.width.toFloat()/current.width, size.height.toFloat()/current.height)
                                            val e = edges
                                            val w = ((e[2]-e[0])/z).coerceIn(.05f, 1f)
                                            val h = ((e[3]-e[1])/z).coerceIn(.05f, 1f)
                                            val x = ((e[0]+e[2]-w)/2 - pan.x/(current.width*scale)).coerceIn(0f,1f-w)
                                            val y = ((e[1]+e[3]-h)/2 - pan.y/(current.height*scale)).coerceIn(0f,1f-h)
                                            edges = listOf(x,y,x+w,y+h)
                                            event.changes.forEach { it.consume() }
                                        }
                                    } while (event.changes.any { it.pressed })
                                }
                            }
                            .pointerInput(current, preview, ratio) {
                                if (preview) return@pointerInput
                                var handle = -1
                                detectDragGestures(onDragStart = { pos ->
                                    val scale = min(size.width.toFloat()/current.width, size.height.toFloat()/current.height)
                                    val dx = (size.width-current.width*scale)/2
                                    val dy = (size.height-current.height*scale)/2
                                    val x = (pos.x-dx)/(current.width*scale)
                                    val y = (pos.y-dy)/(current.height*scale)
                                    val tolerance = 36.dp.toPx()
                                    val distances = listOf(
                                        kotlin.math.abs(pos.x-(dx+edges[0]*current.width*scale)),
                                        kotlin.math.abs(pos.y-(dy+edges[1]*current.height*scale)),
                                        kotlin.math.abs(pos.x-(dx+edges[2]*current.width*scale)),
                                        kotlin.math.abs(pos.y-(dy+edges[3]*current.height*scale)))
                                    handle = distances.indices.minByOrNull { distances[it] } ?: -1
                                    if (distances.getOrElse(handle) { Float.MAX_VALUE } > tolerance)
                                        handle = if (x in edges[0]..edges[2] && y in edges[1]..edges[3]) 4 else -1
                                    if (handle in 0..3) {
                                        val nearX = if (kotlin.math.abs(x-edges[0]) < kotlin.math.abs(x-edges[2])) 0 else 2
                                        val nearY = if (kotlin.math.abs(y-edges[1]) < kotlin.math.abs(y-edges[3])) 1 else 3
                                        if (distances[nearX] <= tolerance && distances[nearY] <= tolerance) handle = 5 + (if (nearX == 2) 1 else 0) + (if (nearY == 3) 2 else 0)
                                    }
                                }) { change, amount ->
                                    val scale = min(size.width.toFloat()/current.width, size.height.toFloat()/current.height)
                                    val dx = amount.x/(current.width*scale)
                                    val dy = amount.y/(current.height*scale)
                                    val e = edges.toMutableList()
                                    if (handle == 4) {
                                        val mx = dx.coerceIn(-e[0], 1f-e[2]); val my = dy.coerceIn(-e[1], 1f-e[3])
                                        e[0]+=mx; e[2]+=mx; e[1]+=my; e[3]+=my
                                    } else {
                                        if (handle == 0 || handle == 5 || handle == 7) e[0]=(e[0]+dx).coerceIn(0f,e[2]-.05f)
                                        if (handle == 2 || handle == 6 || handle == 8) e[2]=(e[2]+dx).coerceIn(e[0]+.05f,1f)
                                        if (handle == 1 || handle == 5 || handle == 6) e[1]=(e[1]+dy).coerceIn(0f,e[3]-.05f)
                                        if (handle == 3 || handle == 7 || handle == 8) e[3]=(e[3]+dy).coerceIn(e[1]+.05f,1f)
                                    }
                                    var next = PhotoCrop(e[0],e[1],e[2],e[3])
                                    val r = ratios[ratio] ?: 0f
                                    if (r != 0f && handle != 4) next = next.aspect(if (r < 0) current.width.toFloat()/current.height else r, current.width, current.height)
                                    edges = listOf(next.left,next.top,next.right,next.bottom)
                                    change.consume()
                                }
                            }) {
                            val scale = min(size.width/current.width, size.height/current.height)
                            val w = current.width*scale; val h = current.height*scale
                            val dx = (size.width-w)/2; val dy = (size.height-h)/2
                            if (preview) {
                                val p = crop.pixels(current.width,current.height)
                                val sc = min(size.width/p[2],size.height/p[3])
                                drawImage(picture, srcOffset = IntOffset(p[0],p[1]), srcSize = IntSize(p[2],p[3]),
                                    dstOffset = IntOffset(((size.width-p[2]*sc)/2).roundToInt(),((size.height-p[3]*sc)/2).roundToInt()),
                                    dstSize = IntSize((p[2]*sc).roundToInt().coerceAtLeast(1),(p[3]*sc).roundToInt().coerceAtLeast(1)))
                            } else {
                                drawImage(picture, dstOffset = IntOffset(dx.roundToInt(),dy.roundToInt()), dstSize = IntSize(w.roundToInt(),h.roundToInt()))
                                val l=dx+crop.left*w; val t=dy+crop.top*h; val r=dx+crop.right*w; val b=dy+crop.bottom*h
                                val shade=Color.Black.copy(alpha=.55f)
                                drawRect(shade, Offset(dx,dy), Size(w,(t-dy).coerceAtLeast(0f)))
                                drawRect(shade, Offset(dx,b), Size(w,(dy+h-b).coerceAtLeast(0f)))
                                drawRect(shade, Offset(dx,t), Size((l-dx).coerceAtLeast(0f),(b-t).coerceAtLeast(0f)))
                                drawRect(shade, Offset(r,t), Size((dx+w-r).coerceAtLeast(0f),(b-t).coerceAtLeast(0f)))
                                drawRect(Color.White, Offset(l,t), Size(r-l,b-t), style=Stroke(2.dp.toPx()))
                                listOf(Offset(l,t),Offset(r,t),Offset(l,b),Offset(r,b)).forEach { drawCircle(Color.White, 7.dp.toPx(), it) }
                                if (circleGuide && ratio == "1:1") drawCircle(Color.White.copy(alpha=.7f), min(r-l,b-t)/2, Offset((l+r)/2,(t+b)/2), style=Stroke(1.dp.toPx()))
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ratios.forEach { (label, r) ->
                        FilterChip(selected = ratio == label, onClick = {
                            ratio = label; preview = false
                            image?.let { current ->
                                val next = if (r == 0f) PhotoCrop() else PhotoCrop().aspect(if (r < 0) current.width.toFloat()/current.height else r,current.width,current.height)
                                edges = listOf(next.left,next.top,next.right,next.bottom)
                            }
                        }, label = { Text(label) })
                    }
                }
                if (!preview) image?.let { current ->
                    val zoom = (1f / maxOf(crop.right - crop.left, crop.bottom - crop.top)).coerceIn(1f, 6f)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Ampliación", style = MaterialTheme.typography.labelMedium)
                        Slider(value = zoom, onValueChange = { z ->
                            val base = if (ratio == "Libre" || ratio == "Original") PhotoCrop() else {
                                val r = ratios[ratio] ?: 1f
                                PhotoCrop().aspect(r, current.width, current.height)
                            }
                            val w = (base.right - base.left) / z; val h = (base.bottom - base.top) / z
                            val x = ((crop.left + crop.right - w) / 2).coerceIn(0f, 1f - w)
                            val y = ((crop.top + crop.bottom - h) / 2).coerceIn(0f, 1f - h)
                            edges = listOf(x, y, x + w, y + h)
                        }, valueRange = 1f..6f, modifier = Modifier.weight(1f))
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { turns=(turns+1)%4; edges=listOf(0f,0f,1f,1f); ratio="Libre"; preview=false }) { Text("Girar") }
                    TextButton(onClick = { edges=listOf(0f,0f,1f,1f); ratio="Libre"; turns=0; preview=false }) { Text("Restablecer") }
                    TextButton(onClick = { preview = !preview }) { Text(if (preview) "Editar" else "Vista previa") }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onCancel, enabled = !saving, modifier = Modifier.weight(1f)) { Text("Cancelar") }
                    Button(enabled = image != null && !saving, modifier = Modifier.weight(1f), onClick = {
                        val current = image ?: return@Button
                        saving = true
                        scope.launch {
                            var result: File? = null
                            try {
                                result = store.cropRectangle(current, crop, path, turns)
                                onConfirm(requireNotNull(result)); result = null
                            } catch (e: CancellationException) { throw e }
                            catch (_: Exception) { error = "No se pudo guardar la imagen. Inténtalo de nuevo." }
                            finally { result?.let { store.discard(it.path) }; saving = false }
                        }
                    }) { Text(if (saving) "Guardando…" else "Confirmar") }
                }
            }
        }
    }
}

@Composable
fun PhotoSourceDialog(onCamera: () -> Unit, onGallery: () -> Unit, onDismiss: () -> Unit,
    title: String = "Fotografía de perfil", cameraAvailable: Boolean = true, onRemove: (() -> Unit)? = null) {
    AlertDialog(onDismissRequest = onDismiss, title = { Text(title) }, text = {
        Column(Modifier.fillMaxWidth()) {
            TextButton(onClick = onCamera, enabled = cameraAvailable, modifier = Modifier.fillMaxWidth()) { Text("Cámara") }
            TextButton(onClick = onGallery, modifier = Modifier.fillMaxWidth()) { Text("Galería") }
            onRemove?.let { TextButton(onClick = it) { Text("Quitar foto") } }
        }
    }, confirmButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } })
}
