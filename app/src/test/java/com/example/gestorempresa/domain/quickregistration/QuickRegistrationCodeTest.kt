package com.example.gestorempresa.domain.quickregistration

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickRegistrationCodeTest {
    @Test fun `genera 26 caracteres Base32 a partir de 128 bits aleatorios`() {
        val code = generateQuickRegistrationCode()
        assertEquals(26, code.length)
        assertTrue(code.all { it in "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567" })
    }

    @Test fun `cada invitacion usa un codigo distinto`() {
        val codes = List(100) { generateQuickRegistrationCode() }
        assertEquals(codes.size, codes.toSet().size)
    }
}
