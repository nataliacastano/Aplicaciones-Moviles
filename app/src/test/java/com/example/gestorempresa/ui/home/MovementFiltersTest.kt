package com.example.gestorempresa.ui.home

import com.example.gestorempresa.data.local.HomeMovement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MovementFiltersTest {
    private val rows = listOf(
        HomeMovement(id = 1, projectId = 10, concept = "Compra áridos", amountCents = 2500, income = false,
            date = "2026-12-01", category = "MATERIALES", notes = "Arena"),
        HomeMovement(id = 2, projectId = 10, concept = "Cobro mensual", amountCents = 12000, income = true,
            date = "2026-12-05", category = "INGRESO"),
        HomeMovement(id = 3, projectId = 11, concept = "Taxi", amountCents = 900, income = false,
            date = "2026-12-08", category = "MOVILIDAD")
    )

    @Test fun categoriesReusePreviousCompanyValuesWithoutDuplicatingDefaults() {
        assertEquals(listOf("MATERIALES", "PERSONAL", "TRANSPORTE", "SUMINISTROS", "OTRO", "MOVILIDAD"), movementCategories(rows))
    }

    @Test fun filtersByTypeCategoryDatesAndAccentInsensitiveQuery() {
        assertEquals(listOf(1L), filterMovements(rows, query = "aridos", kind = "Gastos", category = "MATERIALES",
            fromDate = "2026-12-01", toDate = "2026-12-05").map { it.id })
        assertEquals(listOf(2L), filterMovements(rows, kind = "Ingresos").map { it.id })
    }

    @Test fun invalidOrReversedDateBoundsReturnNoRows() {
        assertEquals(emptyList<Long>(), filterMovements(rows, fromDate = "2026-02-30").map { it.id })
        assertEquals(emptyList<Long>(), filterMovements(rows, fromDate = "2026-12-09", toDate = "2026-12-01").map { it.id })
    }

    @Test fun matchingRowsAreSortedNewestFirst() {
        assertEquals(listOf(3L, 2L, 1L), filterMovements(rows).map { it.id })
    }

    @Test fun filtersByCurrentProjectAndDoesNotTreatIncomeAsAnExpenseCategory() {
        assertEquals(listOf(1L), filterMovements(rows, category = "MATERIALES", projectId = 10).map { it.id })
        assertEquals(emptyList<Long>(), filterMovements(rows, category = "MATERIALES", kind = "Ingresos").map { it.id })
        assertEquals(listOf(3L), filterMovements(rows, projectId = 11).map { it.id })
    }

    @Test fun amountLabelsIncludeSignAndSpanishEuroFormatting() {
        val income = formatMovementAmount(1234, income = true)
        val expense = formatMovementAmount(1234, income = false)
        assertTrue(income.startsWith("+"))
        assertTrue(expense.startsWith("−"))
        assertTrue(income.contains("12,34") && income.endsWith("€"))
        assertTrue(expense.contains("12,34") && expense.endsWith("€"))
    }
}
