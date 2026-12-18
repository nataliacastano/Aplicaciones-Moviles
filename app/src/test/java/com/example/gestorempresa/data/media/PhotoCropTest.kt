package com.example.gestorempresa.data.media

import org.junit.Assert.*
import org.junit.Test

class PhotoCropTest {
    @Test fun freeCropDoesNotForceSquare() {
        assertArrayEquals(intArrayOf(100, 50, 600, 300), PhotoCrop(.1f, .1f, .7f, .7f).pixels(1000, 500))
    }
    @Test fun ratiosUseActualImageDimensions() {
        for (ratio in listOf(1f, 4f/3, 3f/4, 16f/9, 9f/16)) {
            val p = PhotoCrop().aspect(ratio, 1600, 900).pixels(1600, 900)
            assertEquals(ratio.toDouble(), p[2].toDouble()/p[3], .005)
        }
    }
    @Test fun originalKeepsEveryPixel() {
        assertArrayEquals(intArrayOf(0, 0, 4000, 3000), PhotoCrop().pixels(4000, 3000))
    }
}
