package com.example.gestorempresa

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.gestorempresa.data.local.entities.MaterialEntity
import com.example.gestorempresa.ui.advanced.communication.*
import com.example.gestorempresa.ui.home.HomeWorkspaceState
import org.junit.Rule
import org.junit.Test

class MessageSelectionUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun selectCatalogAndAddManualMaterial() {
        compose.setContent {
            var lines by remember { mutableStateOf(emptyList<MaterialMessageLine>()) }
            MaterialTheme {
                MaterialMessageEditor(lines, { lines = it }, HomeWorkspaceState(
                    materials = listOf(MaterialEntity(1, 2, "Arena", "kg", 0.0), MaterialEntity(2, 2, "Cal", "saco", 0.0))))
            }
        }
        compose.onNodeWithText("Del catálogo").performClick()
        compose.onNodeWithText("Buscar material").performTextInput("Arena")
        compose.onNodeWithText("Arena · kg").performClick()
        compose.onNodeWithText("Listo").performClick()
        compose.onNodeWithText("Añadir manual").performClick()
        compose.onNodeWithText("Nombre o descripción").performTextInput("Cable")
        compose.onNodeWithText("Añadir").performClick()
        compose.onNodeWithText("Cable").assertExists()
        compose.onNodeWithText("Arena").assertExists()
    }
}