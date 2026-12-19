package com.example.gestorempresa

import com.example.gestorempresa.data.local.HomeEvent
import com.example.gestorempresa.data.local.HomeMovement
import com.example.gestorempresa.data.media.safeDocumentName
import com.example.gestorempresa.ui.advanced.dates.DueKind
import com.example.gestorempresa.ui.advanced.dates.dueItems
import com.example.gestorempresa.ui.advanced.stats.projectCosts
import com.example.gestorempresa.ui.advanced.stats.projectExpenseGroups
import com.example.gestorempresa.ui.home.HomeWorkspaceState
import com.example.gestorempresa.ui.home.MovementFilterState
import org.junit.Assert.*
import org.junit.Test

class Part104RegressionTest {
    @Test fun materialMovementsAreIncludedInBothTotalAndBreakdown() {
        val moves = listOf(
            HomeMovement(1, 7, "Compra de pintura", 60000, false, "2026-01-02", "Materiales"),
            HomeMovement(2, 7, "Material eléctrico", 90000, false, "2026-01-03", "MATERIALES", supplierId = 4),
            HomeMovement(3, 8, "Otro proyecto", 10000, false, "2026-01-02", "MATERIALES")
        )
        val state = HomeWorkspaceState(movements = moves)
        assertEquals(1500.0, state.projectCosts(7).registeredExpenses, 0.001)
        assertEquals(150000L, projectExpenseGroups(state, 7).getValue("MATERIALES").sumOf { it.amountCents })
        assertEquals(2, MovementFilterState(kind = "Gastos", projectId = 7, costGroup = "MATERIALES").apply(moves).size)
    }

    @Test fun eventsAppearInAgendaAndHomeDates() {
        val state = HomeWorkspaceState(events = listOf(HomeEvent(id = 9, title = "Reunión", date = "2027-01-12")))
        val event = state.dueItems().single { it.kind == DueKind.EVENTO }
        assertEquals(9L, event.eventId)
        assertEquals("Reunión", event.title)
    }

    @Test fun documentNamesAreSafeAndDoNotDuplicateExtensions() {
        assertEquals("Contrato_Carlos_TEST", safeDocumentName("Contrato_Carlos_TEST.pdf.pdf"))
        assertNull(safeDocumentName("   "))
        assertEquals("_archivo", safeDocumentName("/archivo"))
        assertFalse(safeDocumentName("../a/b")!!.contains('/'))
    }
}
