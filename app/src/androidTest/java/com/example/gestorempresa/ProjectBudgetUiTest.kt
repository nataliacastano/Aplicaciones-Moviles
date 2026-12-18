package com.example.gestorempresa

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.gestorempresa.ui.home.BudgetEntryField
import com.example.gestorempresa.ui.home.WorkClientField
import androidx.compose.runtime.*
import org.junit.Rule
import org.junit.Test

class ProjectBudgetUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun clientAndBudgetAcceptAndKeepTypedValues() {
        compose.setContent {
            var client by remember { mutableStateOf("") }
            var budget by remember { mutableStateOf("") }
            MaterialTheme {
                androidx.compose.foundation.layout.Column {
                    WorkClientField(client, { client = it }, true, emptyList())
                    BudgetEntryField(budget, { budget = it }, true)
                }
            }
        }
        compose.onNode(hasSetTextAction() and hasText("Cliente (opcional)")).performTextInput("Cliente libre")
        compose.onNode(hasSetTextAction() and hasText("Presupuesto acordado (€)")).performTextInput("10000,50")
        compose.onNodeWithText("Cliente libre").assertExists()
        compose.onNodeWithText("10000,50").assertExists()
    }
}
