package com.example.gestorempresa.data.media

import androidx.room.Room
import com.example.gestorempresa.data.local.HomeAttachment
import com.example.gestorempresa.data.local.HomeDatabase
import kotlinx.coroutines.flow.first
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class AttachmentStorageTest {
    @Test fun replacingCopyKeepsTheOriginalRecordAndAssociation() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, HomeDatabase::class.java).build()
        try {
            val dao = db.homeDao()
            val id = dao.addAttachment(HomeAttachment(ownerKind = "EMPLEADO", ownerId = 42, type = "DOCUMENTO",
                category = "CONTRATO", name = "Contrato", path = "/missing/contrato.pdf", mimeType = "application/pdf", createdAt = "2026-12-01"))
            dao.updateAttachmentFile(id, "/local/copia.pdf", "application/pdf", "Contrato")
            val record = dao.attachments().first().single()
            assertEquals(id, record.id)
            assertEquals(42L, record.ownerId)
            assertEquals("EMPLEADO", record.ownerKind)
            assertEquals("/local/copia.pdf", record.path)
        } finally { db.close() }
    }
    @Test fun sameNameDoesNotOverwriteAndInvalidImageLeavesNoFile() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val storage = AttachmentStorage(context, -987654321)
        val scratch = File(context.cacheDir, "attachment-storage-test").apply { mkdirs() }
        try {
            val first = storage.saveGenerated("same", "pdf") { it.write("%PDF-first".toByteArray()) }
            val second = storage.saveGenerated("same", "pdf") { it.write("%PDF-second".toByteArray()) }
            assertNotEquals(first, second)
            assertEquals("%PDF-first", File(first).readText())
            assertEquals("%PDF-second", File(second).readText())
            val before = storage.folder.listFiles()!!.map { it.name }.toSet()
            val invalid = File(scratch, "broken.jpg").apply { writeText("not an image") }
            assertTrue(runCatching { storage.importImageCopy(Uri.fromFile(invalid)) }.isFailure)
            assertEquals(before, storage.folder.listFiles()!!.map { it.name }.toSet())
            val bitmap = Bitmap.createBitmap(20, 20, Bitmap.Config.ARGB_8888)
            val image = File(scratch, "photo.png")
            try { image.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) } }
            finally { bitmap.recycle() }
            val copy = storage.importImageCopy(Uri.fromFile(image))
            assertTrue(File(copy.path).isFile)
            assertTrue(image.isFile)
            assertEquals(AttachmentAvailability.LOCAL, attachmentAvailability(copy.path, storage.folder))
            assertEquals(AttachmentAvailability.NOT_ON_DEVICE, attachmentAvailability(copy.path, AttachmentStorage(context, -987654322).folder))
        } finally {
            // Solo se eliminan los archivos sintéticos creados por esta prueba.
            storage.folder.deleteRecursively()
            scratch.deleteRecursively()
        }
    }
}
