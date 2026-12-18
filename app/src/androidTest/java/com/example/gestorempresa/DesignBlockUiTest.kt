package com.example.gestorempresa

import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.example.gestorempresa.ui.home.HomeScreen
import com.example.gestorempresa.ui.home.HomeUiState
import com.example.gestorempresa.ui.settings.SettingsContent
import com.example.gestorempresa.ui.settings.SettingsUiState
import org.junit.Rule
import org.junit.Test
import java.io.File

class DesignBlockUiTest {
    @get:Rule val compose = createComposeRule()

    private fun capture(name: String) {
        compose.waitForIdle()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val bitmap = (if (name == "guia") compose.onNode(isDialog()) else compose.onRoot()).captureToImage().asAndroidBitmap()
        val directory = File(instrumentation.targetContext.getExternalFilesDir(null), "captures").apply { mkdirs() }
        File(directory, "$name.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }

    @Test fun homeShowsDistinctEventsAndFinancialActions() {
        compose.setContent { MaterialTheme { HomeScreen(stateOverride = HomeUiState()) } }
        compose.onNodeWithTag("home-list").performScrollToNode(hasText("Acciones rápidas"))
        compose.onNodeWithText("Acciones rápidas").assertIsDisplayed()
        capture("inicio")
    }

    @Test fun guideSearchAndHelpAreAvailable() {
        compose.setContent {
            MaterialTheme {
                SettingsContent(SettingsUiState(cargando = false), {}, {}, {}, {}, {}, {}, {}, {})
            }
        }
        compose.onNodeWithText("Guía de uso").performClick()
        compose.onNodeWithText("Buscar ayuda").performTextInput("Registro rápido")
        compose.onNode(hasText("Registro rápido") and !hasSetTextAction()).assertIsDisplayed()
        capture("guia")
        compose.onNodeWithText("Ir al Centro de ayuda").performScrollTo().performClick()
        compose.onNodeWithText("Centro de ayuda").assertIsDisplayed()
    }
}
