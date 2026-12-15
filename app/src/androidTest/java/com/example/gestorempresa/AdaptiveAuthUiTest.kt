package com.example.gestorempresa

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.gestorempresa.ui.auth.AuthUiState
import com.example.gestorempresa.ui.auth.ForgotPasswordScreen
import com.example.gestorempresa.ui.auth.LoginScreen
import com.example.gestorempresa.ui.auth.RegisterScreen
import org.junit.Rule
import org.junit.Test

class AdaptiveAuthUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun loginPasswordVisibilityAndNavigationActions() {
        var register = false
        var recovery = false
        compose.setContent {
            MaterialTheme {
                LoginScreen(AuthUiState(), {}, {}, {}, { register = true }, onRecovery = { recovery = true })
            }
        }
        compose.onNodeWithText("Mostrar").performClick()
        compose.onNodeWithText("Ocultar").assertExists().performClick()
        compose.onNodeWithText("He olvidado mi contraseña").performScrollTo().performClick()
        compose.runOnIdle { check(recovery) }
        compose.onNodeWithText("¿Primera vez? Crea tu cuenta").performScrollTo().performClick()
        compose.runOnIdle { check(register) }
    }

    @Test fun registrationAndRecoveryKeepActionsReachable() {
        var register by androidx.compose.runtime.mutableStateOf(true)
        compose.setContent {
            MaterialTheme {
                if (register) RegisterScreen(AuthUiState(), {}, {}, { register = false })
                else ForgotPasswordScreen(AuthUiState(), {}, {}, { register = true })
            }
        }
        compose.onNodeWithText("Crear cuenta y empresa").performScrollTo().assertIsEnabled()
        compose.onNodeWithText("Ya tengo cuenta. Iniciar sesión").performScrollTo().performClick()
        compose.onNodeWithText("Recupera tu contraseña").assertExists()
    }
}
