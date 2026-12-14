package com.example.gestorempresa.domain.employee

import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Test

class EmployeeOptionalFieldsTest {
    @Test fun `correo vacio es valido`() {
        assertNull(EmployeeOptionalFields.emailError(""))
        assertNull(EmployeeOptionalFields.emailError("   "))
    }

    @Test fun `correo informado debe tener formato valido`() {
        assertNull(EmployeeOptionalFields.emailError(" persona@example.es "))
        assertNotNull(EmployeeOptionalFields.emailError("persona@"))
        assertNotNull(EmployeeOptionalFields.emailError("persona@example"))
    }

    @Test fun `seguridad social vacia es valida`() {
        assertNull(EmployeeOptionalFields.socialSecurityError(""))
        assertNull(EmployeeOptionalFields.socialSecurityError("   "))
    }

    @Test fun `seguridad social informada requiere doce digitos`() {
        assertNull(EmployeeOptionalFields.socialSecurityError("123456789012"))
        assertNull(EmployeeOptionalFields.socialSecurityError("1234 5678 9012"))
        assertNotNull(EmployeeOptionalFields.socialSecurityError("12345678901"))
        assertNotNull(EmployeeOptionalFields.socialSecurityError("1234567890123"))
        assertNotNull(EmployeeOptionalFields.socialSecurityError("1234 5678 90A2"))
        assertNotNull(EmployeeOptionalFields.socialSecurityError("١٢٣٤٥٦٧٨٩٠١٢"))
    }

    @Test fun `nombres y DNI NIE usan una validacion comun`() {
        assertNull(EmployeeOptionalFields.personNameError("José Muñoz"))
        assertNotNull(EmployeeOptionalFields.personNameError("Ana123"))
        assertNull(EmployeeOptionalFields.spanishDniError("00000000T"))
        assertNull(EmployeeOptionalFields.spanishDniError("X0000000T"))
        assertNotNull(EmployeeOptionalFields.spanishDniError(""))
        assertNotNull(EmployeeOptionalFields.spanishDniError("00000000A"))
    }
}
