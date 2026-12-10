package com.example.gestorempresa.data.local

import com.example.gestorempresa.data.local.entities.EmpleadoEntity
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Test

class HomeCloudSyncTest {
    @Test fun quickCatalogNamesAreStableAndDeduplicatedWithoutAccentsOrCase() {
        val first = quickCatalogCanonicalName("  Electricísta   ")
        val duplicate = quickCatalogCanonicalName("electricista")

        assertEquals("electricista", first)
        assertEquals(first, duplicate)
        assertEquals(quickCatalogDocumentId(first), quickCatalogDocumentId(duplicate))
        assertNotEquals(quickCatalogDocumentId("electricista"), quickCatalogDocumentId("fontanero"))
    }

    @Test fun employeePhotoPathIsNeverUploadedAsBusinessData() {
        val employee = EmpleadoEntity(
            id = 42,
            nombre = "Ana",
            apellidos = "Pérez",
            dni = "12345678Z",
            telefono = "+34600111222",
            email = "ana@example.es",
            oficio = "Limpieza",
            tipoEmpleado = "PARCIAL",
            salarioBase = 12.5,
            lugarResidencia = "Murcia",
            direccionPersonal = "Calle 1",
            fotoUrl = "/data/user/0/app/files/ana.jpg"
        )
        val json = Json { encodeDefaults = true; explicitNulls = false }

        val payload = json.encodeToString(employee)
        val restored = json.decodeFromString<EmpleadoEntity>(payload)

        assertFalse(payload.contains("ana.jpg"))
        assertEquals(null, restored.fotoUrl)
        assertEquals(employee.dni, restored.dni)
        assertEquals(employee.salarioBase, restored.salarioBase, 0.0)
    }
}
