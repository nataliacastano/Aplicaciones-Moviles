package com.example.gestorempresa

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.example.gestorempresa.data.local.HomeDatabase
import com.example.gestorempresa.ui.home.EventEditor
import com.example.gestorempresa.ui.home.HomeWorkspaceState
import com.example.gestorempresa.ui.home.HomeWorkspaceViewModel
import org.junit.Rule
import org.junit.Test

class EventValidationUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun titleErrorAppearsUnderFieldAndKeepsNotes() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, HomeDatabase::class.java).build()
        try {
            val vm = HomeWorkspaceViewModel(db.homeDao())
            compose.setContent { MaterialTheme { EventEditor(HomeWorkspaceState(), vm, null) {} } }
            compose.onNodeWithText("Notas opcionales").performScrollTo().performTextInput("Conservar nota")
            compose.onNodeWithText("Guardar evento").performScrollTo().performClick()
            compose.onNodeWithText("Introduce el título del evento").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Conservar nota").assertExists()
        } finally { db.close() }
    }
}
