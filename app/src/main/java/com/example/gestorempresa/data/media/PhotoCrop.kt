package com.example.gestorempresa.data.media

import kotlin.math.roundToInt

/** Coordinates refer to the oriented image, independently of screen size. */
data class PhotoCrop(val left: Float = 0f, val top: Float = 0f, val right: Float = 1f, val bottom: Float = 1f) {
    fun pixels(width: Int, height: Int): IntArray {
        require(width > 0 && height > 0)
        val x = (left.coerceIn(0f, 1f) * width).roundToInt().coerceIn(0, width - 1)
        val y = (top.coerceIn(0f, 1f) * height).roundToInt().coerceIn(0, height - 1)
        return intArrayOf(x, y, (right.coerceIn(0f, 1f) * width).roundToInt().coerceIn(x + 1, width) - x,
            (bottom.coerceIn(0f, 1f) * height).roundToInt().coerceIn(y + 1, height) - y)
    }

    fun aspect(ratio: Float, width: Int, height: Int): PhotoCrop {
        require(ratio > 0 && width > 0 && height > 0)
        val w = right - left
        val h = bottom - top
        val normalized = ratio * height / width
        val nw = minOf(w, h * normalized)
        val nh = minOf(h, w / normalized)
        val x = ((left + right - nw) / 2).coerceIn(0f, 1f - nw)
        val y = ((top + bottom - nh) / 2).coerceIn(0f, 1f - nh)
        return PhotoCrop(x, y, x + nw, y + nh)
    }
}
