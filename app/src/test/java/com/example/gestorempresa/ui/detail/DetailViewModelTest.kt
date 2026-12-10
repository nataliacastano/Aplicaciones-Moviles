package com.example.gestorempresa.ui.detail

import com.example.gestorempresa.data.local.entities.UnidadTrabajoEntity
import com.example.gestorempresa.ui.home.CatalogKind
import com.example.gestorempresa.ui.home.CatalogSelection
import com.example.gestorempresa.ui.home.HomeWorkspaceState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DetailViewModelTest {
    @Test fun projectDetailHidesRawCoordinatesButKeepsThemForMapNavigation() {
        val project = UnidadTrabajoEntity(
            id = 31,
            titulo = "Reforma del local",
            tipo = "PROYECTO",
            clienteNombre = "Cliente",
            direccionUbicacion = "Murcia centro",
            latitud = 37.99,
            longitud = -1.13,
            fechaInicio = "2026-12-01"
        )

        val content = DetailViewModel(
            CatalogSelection(CatalogKind.PROJECTS, project.id),
            HomeWorkspaceState(projects = listOf(project))
        ).content

        val fields = content.sections.flatMap { it.fields }
        assertEquals("Reforma del local", content.title)
        assertTrue(content.subtitle.contains("ACTIVO"))
        assertEquals("Datos del proyecto", content.sections.first().title)
        assertFalse(fields.any { it.label.contains("Coordenadas", ignoreCase = true) })
        val location = fields.single { it.label == "Ubicación" }
        val mapAddress = requireNotNull(location.address)
        assertEquals(37.99, mapAddress.latitude!!, 0.0001)
        assertEquals(-1.13, mapAddress.longitude!!, 0.0001)
    }
}
