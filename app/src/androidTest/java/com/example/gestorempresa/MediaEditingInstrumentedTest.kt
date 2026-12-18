package com.example.gestorempresa

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.gestorempresa.data.media.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class MediaEditingInstrumentedTest {
    @Test fun perspectiveFiltersAndPdfUseEditedPagesInOrder() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val source = Bitmap.createBitmap(200, 300, Bitmap.Config.ARGB_8888)
        source.eraseColor(Color.RED)
        for (y in 50 until 250) for (x in 40 until 160) source.setPixel(x, y, Color.BLUE)
        val quad = DocumentQuadrilateral(DocumentCorner(.2f,.1667f), DocumentCorner(.8f,.1667f),
            DocumentCorner(.8f,.8333f), DocumentCorner(.2f,.8333f))
        val cut = cropDocumentPerspective(source, quad)
        val rotated = applyDocumentEffects(cut, 1, "Escala de grises")
        assertTrue(rotated.width > rotated.height)
        val pixel = rotated.getPixel(rotated.width / 2, rotated.height / 2)
        assertTrue(kotlin.math.abs(Color.red(pixel) - Color.blue(pixel)) <= 2)
        val pages = listOf(File(context.cacheDir, "edit-test-a.jpg"), File(context.cacheDir, "edit-test-b.jpg"),
            File(context.cacheDir, "edit-test-c.jpg"))
        val pdf = File(context.cacheDir, "edit-test.pdf")
        try {
            pages.forEachIndexed { index, file ->
                val bitmap = if (index == 1) rotated else cut
                file.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it)) }
            }
            pdf.outputStream().use { writeScannedPdf(pages.map { it.path }, it) }
            PdfRenderer(ParcelFileDescriptor.open(pdf, ParcelFileDescriptor.MODE_READ_ONLY)).use { renderer ->
                assertEquals(3, renderer.pageCount)
                renderer.openPage(0).use { assertTrue(it.height > it.width) }
                renderer.openPage(1).use { assertTrue(it.width > it.height) }
            }
        } finally {
            pages.forEach { it.delete() }; pdf.delete()
            if (rotated !== cut) rotated.recycle()
            cut.recycle(); source.recycle()
        }
    }
}
