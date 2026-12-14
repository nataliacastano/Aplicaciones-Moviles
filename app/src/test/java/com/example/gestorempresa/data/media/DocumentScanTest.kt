package com.example.gestorempresa.data.media

import android.graphics.Bitmap
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class DocumentScanTest {
    @Test fun acceptsFreeFormPortraitAndLandscapeQuadrilaterals() {
        assertTrue(isValidDocumentQuadrilateral(DocumentQuadrilateral(
            DocumentCorner(.12f, .08f), DocumentCorner(.86f, .12f),
            DocumentCorner(.91f, .90f), DocumentCorner(.07f, .87f)
        )))
        assertTrue(isValidDocumentQuadrilateral(DocumentQuadrilateral(
            DocumentCorner(.08f, .20f), DocumentCorner(.91f, .08f),
            DocumentCorner(.90f, .78f), DocumentCorner(.11f, .89f)
        )))
    }

    @Test fun rejectsCrossedOrNearlyCollapsedCorners() {
        assertFalse(isValidDocumentQuadrilateral(DocumentQuadrilateral(
            DocumentCorner(.1f, .1f), DocumentCorner(.9f, .9f),
            DocumentCorner(.9f, .1f), DocumentCorner(.1f, .9f)
        )))
        assertFalse(isValidDocumentQuadrilateral(DocumentQuadrilateral(
            DocumentCorner(.5f, .5f), DocumentCorner(.501f, .5f),
            DocumentCorner(.501f, .501f), DocumentCorner(.5f, .501f)
        )))
    }

    @Test fun perspectiveCropProducesBoundedBitmapInPageOrientation() {
        val source = Bitmap.createBitmap(800, 1200, Bitmap.Config.ARGB_8888)
        try {
            val crop = cropDocumentPerspective(source, DocumentQuadrilateral(
                DocumentCorner(.2f, .1f), DocumentCorner(.8f, .13f),
                DocumentCorner(.77f, .88f), DocumentCorner(.23f, .91f)
            ), maxSide = 700)
            try {
                assertTrue(crop.width <= 700)
                assertTrue(crop.height <= 700)
                assertTrue(crop.height > crop.width)
                assertEquals(595 to 842, scannedPdfPageSize(crop.width, crop.height))
            } finally { crop.recycle() }
        } finally { source.recycle() }
    }

    @Test fun pageOrderCanBeChangedAndRemovedWithoutMutatingOriginal() {
        val original = listOf("one", "two", "three")
        val reordered = moveDocumentPage(original, 2, 0)
        assertEquals(listOf("three", "one", "two"), reordered)
        assertEquals(listOf("one", "two", "three"), original)
        assertEquals(listOf("three", "two"), reordered.filterIndexed { index, _ -> index != 1 })
    }

    @Test fun refusesToCreatePdfWithoutPages() {
        assertThrows(IllegalArgumentException::class.java) {
            writeScannedPdf(emptyList(), java.io.ByteArrayOutputStream())
        }
    }
}
