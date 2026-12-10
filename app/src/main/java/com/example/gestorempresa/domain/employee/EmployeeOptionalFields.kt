package com.example.gestorempresa.domain.employee

/** Validaciones compartidas para los datos opcionales del empleado. */
object EmployeeOptionalFields {
    private val personNamePattern = Regex("^[\\p{L}\\p{M}][\\p{L}\\p{M} .'-]{0,99}$")
    private val emailPattern = Regex(
        "^[A-Za-z0-9.!#%&'*+/=?^_`{|}~-]+@[A-Za-z0-9](?:[A-Za-z0-9-]*[A-Za-z0-9])?(?:\\.[A-Za-z0-9](?:[A-Za-z0-9-]*[A-Za-z0-9])?)+$"
    )

    fun personNameError(value: String): String? = if (personNamePattern.matches(value.trim())) null
    else "El nombre y los apellidos solo pueden contener letras, espacios, guiones o apóstrofos."

    fun spanishDniError(value: String): String? {
        val normalized = value.trim().uppercase().replace(" ", "")
        if (normalized.isEmpty()) return "Introduce el DNI/NIE."
        val match = Regex("^([0-9XYZ])([0-9]{7})([A-Z])$").matchEntire(normalized)
            ?: return "DNI: 8 números y una letra. NIE: X, Y o Z, 7 números y una letra."
        val prefix = when (match.groupValues[1]) { "X" -> "0"; "Y" -> "1"; "Z" -> "2"; else -> match.groupValues[1] }
        val number = (prefix + match.groupValues[2]).toInt()
        return if ("TRWAGMYFPDXBNJZSQVHLCKE"[number % 23] == match.groupValues[3][0]) null
        else "El formato es correcto, pero la letra de control no coincide. Revisa los números y la letra del documento."
    }

    /** Un campo vacío es válido; si se rellena, debe contener un correo completo. */
    fun emailError(value: String): String? {
        val email = value.trim()
        return if (email.isEmpty() || (email.length <= 254 && emailPattern.matches(email))) null
        else "Introduce un correo electrónico válido o deja el campo vacío."
    }

    /** Se aceptan exactamente doce dígitos, con o sin espacios de presentación. */
    fun socialSecurityError(value: String): String? {
        val number = value.filterNot(Char::isWhitespace)
        if (number.isEmpty()) return null
        return if (number.matches(Regex("^[0-9]{12}$"))) null
        else "El número de Seguridad Social debe tener 12 dígitos o dejarse vacío."
    }
}
