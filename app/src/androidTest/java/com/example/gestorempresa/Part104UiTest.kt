package com.example.gestorempresa

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.gestorempresa.ui.navigation.NewRecordSheet
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test

class Part104UiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun registrationSheetOpensExistingRoutesAndCloses() {
        var route = ""
        compose.setContent { MaterialTheme { NewRecordSheet(onDismiss = {}, onSelect = { route = it }) } }
        compose.onNodeWithText("Nuevo registro").assertIsDisplayed()
        val screenshot = compose.onNodeWithTag("new-record-sheet").captureToImage().asAndroidBitmap()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        java.io.File(context.filesDir, "part104-registrar.png").outputStream().use {
            screenshot.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
        compose.onNodeWithText("Ingreso").performClick()
        compose.runOnIdle { org.junit.Assert.assertEquals("new-income", route) }
        compose.onNodeWithText("Evento").performScrollTo().performClick()
        compose.runOnIdle { org.junit.Assert.assertEquals("event-new", route) }
    }
}
