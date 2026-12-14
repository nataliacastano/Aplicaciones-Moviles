package com.example.gestorempresa

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.gestorempresa.data.media.writeScannedPdf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class DocumentScanInstrumentedTest {
    @Test fun generatedThreePagePdfOpensWithAllPagesAndMixedOrientations() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val images = listOf(120 to 240, 240 to 120, 100 to 300).mapIndexed { index, (width, height) ->
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(0xFF000000.toInt() or (index * 0x303030))
            File(context.cacheDir, "document-scan-test-$index.jpg").also { file ->
                file.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.JPEG, 85, it)) }
                bitmap.recycle()
            }
        }
        val pdf = File(context.cacheDir, "document-scan-test.pdf")
        try {
            pdf.outputStream().use { writeScannedPdf(images.map(File::getAbsolutePath), it, maxImageSide = 300) }
            ParcelFileDescriptor.open(pdf, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
                PdfRenderer(descriptor).use { renderer ->
                    assertEquals(3, renderer.pageCount)
                    renderer.openPage(0).use { assertTrue(it.height > it.width) }
                    renderer.openPage(1).use { assertTrue(it.width > it.height) }
                    renderer.openPage(2).use { assertTrue(it.height > it.width) }
                }
            }
        } finally {
            images.forEach(File::delete)
            pdf.delete()
        }
    }
}
