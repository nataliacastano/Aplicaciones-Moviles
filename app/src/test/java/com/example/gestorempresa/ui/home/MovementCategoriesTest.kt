package com.example.gestorempresa.ui.home

import com.example.gestorempresa.data.local.HomeMovement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MovementCategoriesTest {
    private fun move(id: Long, income: Boolean, category: String, projectId: Long = 1) =
        HomeMovement(id = id, projectId = projectId, concept = "M$id", amountCents = 100, income = income, date = "2026-12-0$id", category = category)

    @Test fun expenseAndIncomeOffersAreSeparated() {
        val expenses = availableMovementCategories(income = false).map { it.id }
        val incomes = availableMovementCategories(income = true).map { it.id }
        assertEquals(11, expenses.size)
        assertEquals(listOf("VENTAS", "SERVICIOS", "DEVOLUCIONES", "INGRESO"), incomes)
        assertTrue(expenses.intersect(incomes.toSet()).isEmpty())
    }

    @Test fun legacyCodesKeepTheirMeaning() {
        // Códigos guardados por versiones anteriores.
        assertEquals("Materiales y productos", movementCategoryLabel("MATERIALES", false))
        assertEquals("Otros gastos", movementCategoryLabel("OTRO", false))
        assertEquals("Otros ingresos", movementCategoryLabel("INGRESO", true))
        assertFalse(movementCategoryOf("PERSONAL", false).custom)
    }

    @Test fun customCategoriesAreNotDuplicatedByCaseAccentsOrSpaces() {
        val saved = listOf("Seguros", "  seguros ", "Ségúros")
        val offered = availableMovementCategories(false, listOf(move(1, false, "SEGUROS")), saved).filter { it.custom }
        assertEquals(listOf("Seguros"), offered.map { it.label })
        assertEquals("Seguros", resolveMovementCategory("  SEGUROS  ", false, availableMovementCategories(false, saved = saved)))
    }

    @Test fun typedNameOfFixedCategoryReusesItsCode() {
        val available = availableMovementCategories(false)
        assertEquals("TRANSPORTE", resolveMovementCategory("transporte", false, available))
        assertEquals("MATERIALES", resolveMovementCategory("materiales y productos", false, available))
        assertEquals(null, resolveMovementCategory("   ", false, available))
    }

    @Test fun customCategoryOnlyAppearsForItsType() {
        val movements = listOf(move(1, false, "Seguros"), move(2, true, "Subvenciones"))
        assertTrue(availableMovementCategories(false, movements).any { it.id == "Seguros" })
        assertFalse(availableMovementCategories(true, movements).any { it.id == "Seguros" })
        assertTrue(availableMovementCategories(true, movements).any { it.id == "Subvenciones" })
    }

    @Test fun filtersCombineAndIncludeIncomeCategoriesAndGeneralMovements() {
        val rows = listOf(move(1, false, "MATERIALES"), move(2, true, "VENTAS"),
            move(3, true, "VENTAS", projectId = GENERAL_MOVEMENT_PROJECT_ID), move(4, false, "Seguros", projectId = GENERAL_MOVEMENT_PROJECT_ID))
        assertEquals(listOf(3L, 2L), MovementFilterState(category = "VENTAS").apply(rows).map { it.id })
        assertEquals(listOf(4L, 3L), MovementFilterState(projectId = GENERAL_MOVEMENT_PROJECT_ID).apply(rows).map { it.id })
        assertEquals(listOf(4L), MovementFilterState(kind = "Gastos", projectId = GENERAL_MOVEMENT_PROJECT_ID).apply(rows).map { it.id })
        assertEquals(2, MovementFilterState(kind = "Gastos", projectId = 0).activeCount)
        assertTrue(MovementFilterState(fromDate = "2026-12-09", toDate = "2026-12-01").datesInvalid)
    }
}
