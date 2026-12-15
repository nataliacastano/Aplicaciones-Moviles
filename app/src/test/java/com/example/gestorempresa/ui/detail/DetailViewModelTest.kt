package com.example.gestorempresa.ui.detail

import com.example.gestorempresa.data.local.entities.UnidadTrabajoEntity
import com.example.gestorempresa.data.local.HomeAssignment
import com.example.gestorempresa.data.local.HomeProjectBudget
import com.example.gestorempresa.ui.home.CatalogKind
import com.example.gestorempresa.ui.home.CatalogSelection
import com.example.gestorempresa.ui.home.HomeWorkspaceState
import com.example.gestorempresa.ui.home.catalog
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
            HomeWorkspaceState(projects = listOf(project), projectBudgets = listOf(HomeProjectBudget(project.id, 125000)))
        ).content

        val fields = content.sections.flatMap { it.fields }
        assertEquals("Reforma del local", content.title)
        assertTrue(content.subtitle.contains("ACTIVO"))
        assertEquals("Datos", content.sections.first().title)
        assertFalse(fields.any { it.label.contains("Coordenadas", ignoreCase = true) })
        val location = fields.single { it.label == "Ubicación" }
        val mapAddress = requireNotNull(location.address)
        assertEquals(37.99, mapAddress.latitude!!, 0.0001)
        assertEquals(-1.13, mapAddress.longitude!!, 0.0001)
        assertEquals("%.2f €".format(1250.0), fields.single { it.label == "Presupuesto acordado" }.value)
        assertTrue(content.sections.drop(1).all { it.collapsedInitially })
    }

    @Test fun serviceDetailKeepsAssignedWorkersVisibleWhileProjectPreviewOmitsThem() {
        val project = UnidadTrabajoEntity(id = 9, titulo = "Limpieza semanal", tipo = "SERVICIO",
            clienteNombre = "Peluquería", direccionUbicacion = "Archena", fechaInicio = "2026-12-01")
        val state = HomeWorkspaceState(projects = listOf(project),
            employees = listOf(com.example.gestorempresa.data.local.entities.EmpleadoEntity(
                id = 4, nombre = "Ana", apellidos = "Pérez", telefono = "600000000", email = "a@example.com",
                oficio = "Limpieza", tipoEmpleado = "COMPLETO", salarioBase = 1200.0,
                lugarResidencia = "Murcia", direccionPersonal = "Calle 1")),
            assignments = listOf(HomeAssignment("EMPLEADO", 4, project.id)))
        val detail = DetailViewModel(CatalogSelection(CatalogKind.PROJECTS, project.id), state).content
        assertEquals("Datos", detail.sections.first().title)
        assertTrue(detail.sections.first { it.title == "Equipo asignado" }.fields.any { it.label == "Ana Pérez" })
        val preview = state.catalog(CatalogKind.PROJECTS).single()
        assertEquals("Archena", preview.subtitle)
        assertFalse(preview.subtitle.contains("Ana"))
        assertFalse(preview.searchText.contains("Ana"))
    }
}
