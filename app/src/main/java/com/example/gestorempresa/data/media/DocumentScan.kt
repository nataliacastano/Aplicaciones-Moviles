package com.example.gestorempresa.data.media

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import java.io.File
import java.io.OutputStream
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** Four independent points, normalized to the bounds of the oriented source image. */
data class DocumentCorner(val x: Float, val y: Float)

data class DocumentQuadrilateral(
    val topLeft: DocumentCorner,
    val topRight: DocumentCorner,
    val bottomRight: DocumentCorner,
    val bottomLeft: DocumentCorner
) {
    fun points() = listOf(topLeft, topRight, bottomRight, bottomLeft)

    companion object {
        val FullFrame = DocumentQuadrilateral(
            DocumentCorner(.035f, .035f), DocumentCorner(.965f, .035f),
            DocumentCorner(.965f, .965f), DocumentCorner(.035f, .965f)
        )
    }
}

/** Reject crossed or nearly collapsed corners before applying a perspective transform. */
fun isValidDocumentQuadrilateral(quad: DocumentQuadrilateral): Boolean {
    val points = quad.points()
    if (points.any { it.x !in 0f..1f || it.y !in 0f..1f }) return false
    val crosses = points.indices.map { index ->
        val a = points[index]
        val b = points[(index + 1) % points.size]
        val c = points[(index + 2) % points.size]
        (b.x - a.x) * (c.y - b.y) - (b.y - a.y) * (c.x - b.x)
    }
    if (crosses.any { abs(it) < .0005f } || !(crosses.all { it > 0 } || crosses.all { it < 0 })) return false
    val area = abs(points.indices.sumOf { index ->
        val p = points[index]
        val next = points[(index + 1) % points.size]
        (p.x * next.y - next.x * p.y).toDouble()
    }) / 2.0
    return area >= .008 && points.indices.all { index ->
        val a = points[index]
        val b = points[(index + 1) % points.size]
        hypot((a.x - b.x).toDouble(), (a.y - b.y).toDouble()) >= .025
    }
}

/** Perspective-corrects a four-corner selection into a bounded, readable bitmap. */
fun cropDocumentPerspective(source: Bitmap, quad: DocumentQuadrilateral, maxSide: Int = 2400): Bitmap {
    require(isValidDocumentQuadrilateral(quad)) { "Ajusta las cuatro esquinas para que rodeen el documento." }
    require(maxSide >= 256)
    val points = quad.points()
    val sourcePoints = points.map { it.x * source.width.toDouble() to it.y * source.height.toDouble() }
    fun length(first: Int, second: Int): Double {
        val dx = sourcePoints[first].first - sourcePoints[second].first
        val dy = sourcePoints[first].second - sourcePoints[second].second
        return hypot(dx, dy)
    }
    val sourceWidth = max(length(0, 1), length(3, 2))
    val sourceHeight = max(length(0, 3), length(1, 2))
    val downScale = min(1.0, maxSide / max(sourceWidth, sourceHeight))
    val outputWidth = (sourceWidth * downScale).toInt().coerceIn(1, maxSide)
    val outputHeight = (sourceHeight * downScale).toInt().coerceIn(1, maxSide)
    val destinationPoints = floatArrayOf(
        0f, 0f, outputWidth.toFloat(), 0f,
        outputWidth.toFloat(), outputHeight.toFloat(), 0f, outputHeight.toFloat()
    )
    val transform = Matrix()
    val normalizedTargets = listOf(0.0 to 0.0, outputWidth.toDouble() to 0.0,
        outputWidth.toDouble() to outputHeight.toDouble(), 0.0 to outputHeight.toDouble())
    transform.setValues(perspectiveTransform(sourcePoints, normalizedTargets))
    return Bitmap.createBitmap(outputWidth, outputHeight, Bitmap.Config.ARGB_8888).also { result ->
        Canvas(result).apply {
            drawColor(Color.WHITE)
            drawBitmap(source, transform, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG))
        }
    }
}

/** Solves the 8 unknowns of a projective transform with partial pivoting. */
private fun perspectiveTransform(source: List<Pair<Double, Double>>, target: List<Pair<Double, Double>>): FloatArray {
    val matrix = Array(8) { DoubleArray(9) }
    source.indices.forEach { index ->
        val (x, y) = source[index]
        val (u, v) = target[index]
        val first = index * 2
        matrix[first] = doubleArrayOf(x, y, 1.0, 0.0, 0.0, 0.0, -u * x, -u * y, u)
        matrix[first + 1] = doubleArrayOf(0.0, 0.0, 0.0, x, y, 1.0, -v * x, -v * y, v)
    }
    for (column in 0 until 8) {
        val pivot = (column until 8).maxByOrNull { kotlin.math.abs(matrix[it][column]) }!!
        require(kotlin.math.abs(matrix[pivot][column]) > 1e-10) { "No se pudo corregir la perspectiva." }
        val swap = matrix[column]; matrix[column] = matrix[pivot]; matrix[pivot] = swap
        val divisor = matrix[column][column]
        for (i in column..8) matrix[column][i] /= divisor
        for (row in 0 until 8) if (row != column) {
            val factor = matrix[row][column]
            for (i in column..8) matrix[row][i] -= factor * matrix[column][i]
        }
    }
    val h = DoubleArray(8) { matrix[it][8] }
    // Android Matrix maps x'=(a*x+c*y+tx)/(g*x+h*y+1); y'=(b*x+d*y+ty)/(g*x+h*y+1).
    return floatArrayOf(h[0].toFloat(), h[1].toFloat(), h[2].toFloat(), h[3].toFloat(),
        h[4].toFloat(), h[5].toFloat(), h[6].toFloat(), h[7].toFloat(), 1f)
}

/** A4 page dimensions in points, oriented to match the scanned page. */
fun scannedPdfPageSize(imageWidth: Int, imageHeight: Int): Pair<Int, Int> =
    if (imageWidth > imageHeight) 842 to 595 else 595 to 842

/** Writes pages in their selected order, decoding only one bounded bitmap at a time. */
fun writeScannedPdf(pagePaths: List<String>, output: OutputStream, maxImageSide: Int = 1800) {
    require(pagePaths.isNotEmpty()) { "Añade al menos una página antes de guardar el PDF." }
    val pdf = PdfDocument()
    try {
        pagePaths.forEachIndexed { index, path ->
            val bitmap = requireNotNull(decodePhotoBitmap(path, maxImageSide)) { "La imagen de la página ${index + 1} no se puede abrir." }
            try {
                val (width, height) = scannedPdfPageSize(bitmap.width, bitmap.height)
                val page = pdf.startPage(PdfDocument.PageInfo.Builder(width, height, index + 1).create())
                val margin = 20f
                val scale = min((width - margin * 2) / bitmap.width, (height - margin * 2) / bitmap.height)
                val drawWidth = bitmap.width * scale
                val drawHeight = bitmap.height * scale
                val left = (width - drawWidth) / 2f
                val top = (height - drawHeight) / 2f
                page.canvas.drawColor(Color.WHITE)
                page.canvas.drawBitmap(bitmap, null, RectF(left, top, left + drawWidth, top + drawHeight),
                    Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG))
                pdf.finishPage(page)
            } finally { bitmap.recycle() }
        }
        pdf.writeTo(output)
    } finally { pdf.close() }
}

fun moveDocumentPage(paths: List<String>, from: Int, to: Int): List<String> {
    require(from in paths.indices && to in paths.indices)
    if (from == to) return paths
    return paths.toMutableList().apply { add(to, removeAt(from)) }
}

fun decodeDocumentCropPreview(path: String, maxSide: Int = 2400): Bitmap? =
    runCatching { decodePhotoBitmap(path, maxSide) }.getOrNull()
