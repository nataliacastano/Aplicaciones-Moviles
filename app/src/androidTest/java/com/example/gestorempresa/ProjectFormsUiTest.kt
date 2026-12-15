package com.example.gestorempresa

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.example.gestorempresa.data.local.HomeDatabase
import com.example.gestorempresa.data.local.entities.UnidadTrabajoEntity
import com.example.gestorempresa.ui.home.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.util.concurrent.atomic.AtomicBoolean

class ProjectFormsUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun serviceCreationKeepsOptionalClient() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, HomeDatabase::class.java).build()
        val saved = AtomicBoolean(false)
        try {
            val vm = HomeWorkspaceViewModel(db.homeDao())
            compose.setContent {
                MaterialTheme {
                    HomeEntryForm("project-new", vm, HomeWorkspaceState(loading = false), onBack = { saved.set(true) })
                }
            }
            compose.onNodeWithText("Nombre del servicio o local *").performScrollTo().performTextInput("Limpieza")
            compose.onNodeWithText("Cliente (opcional)").performScrollTo().performTextInput("Local ficticio")
            compose.onNodeWithText("Ubicación o dirección *").performScrollTo().performTextInput("Murcia")
            compose.onNodeWithText("Cliente (opcional)").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Guardar").performScrollTo().performClick()
            compose.waitUntil(15000) { saved.get() }
            val record = runBlocking { db.homeDao().projects().first().single() }
            assertEquals("SERVICIO", record.tipo)
            assertEquals("Local ficticio", record.clienteNombre)
        } finally { db.close() }
    }

    @Test fun editingServicePreservesExistingClientAndEndDate() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, HomeDatabase::class.java).build()
        val saved = AtomicBoolean(false)
        try {
            val original = UnidadTrabajoEntity(id = 7, titulo = "Servicio anterior", tipo = "SERVICIO",
                clienteNombre = "Cliente anterior", direccionUbicacion = "Murcia",
                fechaInicio = "2026-01-01", fechaFin = "2026-12-31")
            runBlocking { db.homeDao().addProject(original) }
            val vm = HomeWorkspaceViewModel(db.homeDao())
            compose.setContent {
                MaterialTheme {
                    EditCatalogItemScreen(CatalogSelection(CatalogKind.PROJECTS, 7),
                        HomeWorkspaceState(loading = false, projects = listOf(original)), vm) { saved.set(true) }
                }
            }
            compose.onNodeWithText("Cliente (opcional)").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Nombre del servicio o local *").performScrollTo().performTextReplacement("Servicio editado")
            compose.onNodeWithText("Guardar cambios").performScrollTo().performClick()
            compose.waitUntil(15000) { saved.get() }
            val record = runBlocking { db.homeDao().projects().first().single() }
            assertEquals("Servicio editado", record.titulo)
            assertEquals(original.clienteNombre, record.clienteNombre)
            assertEquals(original.fechaFin, record.fechaFin)
        } finally { db.close() }
    }
}
