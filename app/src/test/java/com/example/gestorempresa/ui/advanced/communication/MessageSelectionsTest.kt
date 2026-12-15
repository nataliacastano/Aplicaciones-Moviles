package com.example.gestorempresa.ui.advanced.communication

import com.example.gestorempresa.data.local.entities.MaterialEntity
import com.example.gestorempresa.data.local.entities.UnidadTrabajoEntity
import com.example.gestorempresa.ui.home.HomeWorkspaceState
import org.junit.Assert.*
import org.junit.Test

class MessageSelectionsTest {
    @Test fun catalogAndManualLinesStayIndependentAndDoNotDuplicate() {
        val catalog = listOf(MaterialEntity(1, 5, "Arena", "kg", 12.0), MaterialEntity(2, 5, "Cal", "saco", 20.0))
        var lines = toggleMaterial(emptyList(), 1, catalog[0].nombreMaterial, catalog[0].unidadMedida)
        lines = toggleMaterial(lines, 2, catalog[1].nombreMaterial, catalog[1].unidadMedida)
        lines = lines.map { if (it.id == 1L) it.copy(quantity = "2,5") else it } + MaterialMessageLine(null, "Cable", "3", "m")
        assertEquals("• Arena · 2,5 kg\n• Cal · saco\n• Cable · 3 m", formatMaterialLines(lines))
        lines = toggleMaterial(lines, 1, "Arena", "kg")
        assertEquals(listOf(2L, null), lines.map { it.id })
        assertEquals(2, catalog.size)
    }

    @Test fun validatesQuantitiesAndSearch() {
        assertTrue(validMessageQuantity(""))
        assertTrue(validMessageQuantity("2,5"))
        assertFalse(validMessageQuantity("0"))
        assertFalse(validMessageQuantity("NaN"))
        assertFalse(validMessageQuantity("-2"))
        assertTrue(materialMatches("Hormigón", "gon"))
    }

    @Test fun filtersServicesByContextAndSeparatesRecipientTemplates() {
        val state = HomeWorkspaceState(projects = listOf(
            UnidadTrabajoEntity(1, "Limpieza", "SERVICIO", "", "", fechaInicio = "2026-01-01"),
            UnidadTrabajoEntity(2, "Reforma", "PROYECTO", "", "", fechaInicio = "2026-01-01"),
            UnidadTrabajoEntity(3, "Pintura", "SERVICIO", "", "", fechaInicio = "2026-01-01")))
        assertEquals(listOf(1L, 3L), availableMessageServices(state, null).map { it.first })
        assertEquals(listOf(1L, 3L), availableMessageServices(state, 2).map { it.first })
        assertEquals(listOf(1L), availableMessageServices(state, 1).map { it.first })
        val titles = templatesForRecipient("SUBCONTRATADO").map { it.title }
        assertFalse("Reconocimiento médico" in titles)
        assertFalse("Curso próximo a caducar" in titles)
        assertTrue("Documentación pendiente" in titles)
    }
}