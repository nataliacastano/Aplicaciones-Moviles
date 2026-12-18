package com.example.gestorempresa.ui.advanced

import com.example.gestorempresa.data.local.HomeMovement
import com.example.gestorempresa.data.local.HomeProjectBudget
import com.example.gestorempresa.data.local.entities.ConsumoMaterialEntity
import com.example.gestorempresa.data.local.entities.RegistroHorasEntity
import com.example.gestorempresa.ui.advanced.stats.projectCosts
import com.example.gestorempresa.ui.home.HomeWorkspaceState
import org.junit.Assert.*
import org.junit.Test

class ProjectFinanceTest {
    @Test fun cloudPayloadPreservesClientAndBudget() {
        val json = kotlinx.serialization.json.Json { encodeDefaults = true; ignoreUnknownKeys = true }
        val project = com.example.gestorempresa.data.local.entities.UnidadTrabajoEntity(
            id = 1, titulo = "Local", tipo = "SERVICIO", clienteNombre = "Cliente libre",
            direccionUbicacion = "Murcia", fechaInicio = "2026-12-01")
        val budget = HomeProjectBudget(1, 1_000_050, "Notas")
        val projectPayload = json.encodeToString(com.example.gestorempresa.data.local.entities.UnidadTrabajoEntity.serializer(), project)
        val budgetPayload = json.encodeToString(HomeProjectBudget.serializer(), budget)
        assertEquals(project, json.decodeFromString(com.example.gestorempresa.data.local.entities.UnidadTrabajoEntity.serializer(), projectPayload))
        assertEquals(budget, json.decodeFromString(HomeProjectBudget.serializer(), budgetPayload))
    }
    private fun movement(cents: Long, income: Boolean = false, category: String = "OTRO") =
        HomeMovement(projectId = 1, concept = "Prueba", amountCents = cents, income = income, date = "2026-12-01", category = category, paymentStatus = if (income) "COBRADO" else "SIN_INDICAR")

    @Test fun budgetIsNotIncomeAndResultsIncludeExpenses() {
        val state = HomeWorkspaceState(projectBudgets = listOf(HomeProjectBudget(1, 1_000_000)),
            movements = listOf(movement(400_000, true), movement(60_000), movement(90_000)))
        val c = state.projectCosts(1)
        assertEquals(6000.0, c.pendingIncome!!, 0.001)
        assertEquals(1500.0, c.registeredExpenses, 0.001)
        assertEquals(2500.0, c.result, 0.001)
        assertEquals(40.0, c.collectionPercent!!, 0.001)
    }

    @Test fun absentZeroAndExcessBudgets() {
        val state = HomeWorkspaceState(movements = listOf(movement(20_000, true)))
        assertNull(state.projectCosts(1).collectionPercent)
        assertNull(state.copy(projectBudgets = listOf(HomeProjectBudget(1, 0))).projectCosts(1).collectionPercent)
        val excess = state.copy(projectBudgets = listOf(HomeProjectBudget(1, 10_000))).projectCosts(1)
        assertEquals(200.0, excess.collectionPercent!!, 0.001)
        assertEquals(100.0, excess.excessIncome!!, 0.001)
    }

    @Test fun expensesOnlyDeduplicateExplicitOperationalLinksOnce() {
        val state = HomeWorkspaceState(
            hours = listOf(RegistroHorasEntity(id = 10, unidadTrabajoId = 1, empleadoId = 2, fecha = "2026-12-01", horasTrabajadas = 2.0, costeHoraAplicado = 10.0)),
            materialUses = listOf(ConsumoMaterialEntity(id = 20, unidadTrabajoId = 1, materialId = 3, cantidad = 2.0, precioUnitarioAplicado = 15.0, fecha = "2026-12-01")),
            movements = listOf(movement(2000, category = "PERSONAL").copy(id = 1, workHoursId = 10), movement(3000, category = "MATERIALES").copy(id = 2, materialUseId = 20),
                movement(3000, category = "MATERIALES"), movement(5000, category = "SUBCONTRATACIONES"), movement(7000, category = "PROVEEDORES")))
        assertEquals(200.0, state.projectCosts(1).registeredExpenses, 0.001)
    }

    @Test fun sameDateAndAmountNeverDeduplicateUnlinkedPurchases() {
        val state = HomeWorkspaceState(
            materialUses = listOf(ConsumoMaterialEntity(id = 20, unidadTrabajoId = 1, materialId = 3, cantidad = 2.0, precioUnitarioAplicado = 75.0, fecha = "2026-12-01")),
            movements = listOf(movement(15000, category = "MATERIALES").copy(id = 1, concept = "Pintura"),
                movement(15000, category = "MATERIALES").copy(id = 2, concept = "Cableado")))
        assertEquals(450.0, state.projectCosts(1).registeredExpenses, 0.001)
        assertEquals(2, com.example.gestorempresa.ui.advanced.stats.possibleCostMatches(state).size)
    }
}
