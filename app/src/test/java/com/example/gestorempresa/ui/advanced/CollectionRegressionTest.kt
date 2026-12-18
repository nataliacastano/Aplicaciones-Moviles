package com.example.gestorempresa.ui.advanced

import com.example.gestorempresa.data.local.*
import com.example.gestorempresa.ui.advanced.stats.projectCosts
import com.example.gestorempresa.ui.home.HomeWorkspaceState
import com.example.gestorempresa.ui.home.MovementFilterState
import org.junit.Assert.*
import org.junit.Test

class CollectionRegressionTest {
    private val date = "2026-12-01"
    private fun movement(amount: Long, income: Boolean) = HomeMovement(projectId = 1, concept = "Prueba",
        amountCents = amount, income = income, date = date, paymentStatus = "PENDIENTE")
    @Test fun collectionsAndBudgetRemainSeparate() {
        val income = movement(100_000, true).withCollection(40_000, date, "a").withCollection(20_000, date, "b")
        assertEquals(60_000L, income.collectedCents)
        assertEquals(40_000L, income.outstandingCents)
        assertEquals("PARCIAL", income.collectionStatus)
        assertEquals("COBRADO", income.withCollection(40_000, date, "c").collectionStatus)
        assertTrue(runCatching { income.withCollection(40_001, date) }.isFailure)
        assertTrue(runCatching { income.withCollection(-1, date) }.isFailure)
        val state = HomeWorkspaceState(projectBudgets = listOf(HomeProjectBudget(1, 1_000_000), HomeProjectBudget(2, 500_000)),
            movements = listOf(movement(400_000, true).withCollection(400_000, date, "d"),
                movement(60_000, false), movement(90_000, false), movement(90_000, false).copy(projectId = 2)))
        val costs = state.projectCosts(1)
        assertEquals(1500.0, costs.registeredExpenses, 0.001)
        assertEquals(6000.0, costs.pendingIncome!!, 0.001)
        assertEquals(2500.0, costs.result, 0.001)
        assertEquals(40.0, costs.collectionPercent!!, 0.001)
        assertEquals(listOf(income), MovementFilterState(collection = "Pendientes").apply(listOf(income)))
    }
    @Test fun legacyUnknownIsNeverAssumedCollectedAndPayloadRoundTrips() {
        val legacy = movement(1000, true).copy(paymentStatus = "SIN_INDICAR")
        assertEquals(0L, legacy.collectedCents)
        val partial = legacy.withCollection(400, date, "one")
        val json = kotlinx.serialization.json.Json { encodeDefaults = true; ignoreUnknownKeys = true }
        assertEquals(partial, json.decodeFromString<HomeMovement>(json.encodeToString(HomeMovement.serializer(), partial)))
    }
}
