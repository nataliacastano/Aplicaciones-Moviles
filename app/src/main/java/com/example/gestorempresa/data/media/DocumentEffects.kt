package com.example.gestorempresa.data.media

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint

/** Always derive the output from the unfiltered page. */
fun applyDocumentEffects(source: Bitmap, turns: Int, filter: String): Bitmap {
    val rotated = if (turns % 4 == 0) source else Bitmap.createBitmap(source, 0, 0, source.width, source.height,
        Matrix().apply { postRotate((turns % 4) * 90f) }, true)
    if (filter == "Original") return rotated
    val matrix = ColorMatrix().apply {
        setSaturation(0f)
        if (filter == "Blanco y negro" || filter == "Contraste") {
            val scale = if (filter == "Blanco y negro") 3f else 1.5f
            val offset = 128f * (1f - scale)
            postConcat(ColorMatrix(floatArrayOf(scale,0f,0f,0f,offset, 0f,scale,0f,0f,offset,
                0f,0f,scale,0f,offset, 0f,0f,0f,1f,0f)))
        }
    }
    val result = Bitmap.createBitmap(rotated.width, rotated.height, Bitmap.Config.ARGB_8888)
    Canvas(result).drawBitmap(rotated, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG).apply { colorFilter = ColorMatrixColorFilter(matrix) })
    if (rotated !== source) rotated.recycle()
    return result
}
