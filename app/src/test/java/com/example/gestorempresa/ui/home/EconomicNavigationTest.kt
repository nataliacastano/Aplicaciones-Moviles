package com.example.gestorempresa.ui.home

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EconomicNavigationTest {
    @Test fun filteredProjectMovementsReturnToSummary() {
        assertTrue(returnsToProjectFinance("project-finance", 12L))
        assertFalse(returnsToProjectFinance("PROJECTS", 12L))
        assertFalse(returnsToProjectFinance("movements", 12L))
        assertFalse(returnsToProjectFinance("project-finance", null))
    }
}
