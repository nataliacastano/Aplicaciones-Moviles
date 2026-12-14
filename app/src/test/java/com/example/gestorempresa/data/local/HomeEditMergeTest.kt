package com.example.gestorempresa.data.local

import com.example.gestorempresa.data.local.entities.EmpleadoEntity
import com.example.gestorempresa.data.local.entities.MaterialEntity
import com.example.gestorempresa.data.local.entities.ProveedorEntity
import com.example.gestorempresa.data.local.entities.SubcontratadoEntity
import com.example.gestorempresa.data.local.entities.UnidadTrabajoEntity
import com.example.gestorempresa.data.local.HomeMovement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeEditMergeTest {
    private fun employee(phone: String = "+34600111222", address: String = "Calle 1") = EmpleadoEntity(
        id = 4, nombre = "Ana", apellidos = "Pérez", dni = "12345678Z", telefono = phone, email = "",
        oficio = "Limpieza", tipoEmpleado = "COMPLETO", salarioBase = 1200.0,
        lugarResidencia = "Murcia", direccionPersonal = address
    )

    @Test fun staleFormEditToAnotherFieldKeepsNewerRemotePhone() {
        val opened = employee()
        val userEdit = opened.copy(direccionPersonal = "Calle 2")
        val latestRoom = opened.copy(telefono = "+34600999888")

        val result = mergeEmployeeEdit(opened, userEdit, latestRoom)

        assertTrue(result.conflicts.isEmpty())
        assertEquals("+34600999888", result.value.telefono)
        assertEquals("Calle 2", result.value.direccionPersonal)
    }

    @Test fun overlappingFieldChangeIsNotSilentlyOverwrittenAndCanBeExplicitlyResolved() {
        val opened = employee()
        val userEdit = opened.copy(telefono = "+34600000000")
        val latestRoom = opened.copy(telefono = "+34600999888")

        val blocked = mergeEmployeeEdit(opened, userEdit, latestRoom)
        val confirmed = mergeEmployeeEdit(opened, userEdit, latestRoom, overwrite = true)

        assertEquals(listOf("teléfono"), blocked.conflicts)
        assertEquals("+34600999888", blocked.value.telefono)
        assertEquals("+34600000000", confirmed.value.telefono)
        assertEquals("Calle 1", confirmed.value.direccionPersonal)
    }

    @Test fun mergePreservesRoomOnlyPhotoAndIndependentRemoteFields() {
        val opened = employee()
        val userEdit = opened.copy(direccionPersonal = "Calle 2")
        val latestRoom = opened.copy(telefono = "+34600999888", fotoUrl = "/local/photo.jpg", activo = false)

        val result = mergeEmployeeEdit(opened, userEdit, latestRoom)

        assertEquals("+34600999888", result.value.telefono)
        assertEquals("/local/photo.jpg", result.value.fotoUrl)
        assertEquals(false, result.value.activo)
    }

    @Test fun staleMaterialEditDoesNotRevertSupplierOrPriceChangedElsewhere() {
        val opened = MaterialEntity(id = 9, proveedorId = 1, nombreMaterial = "Cemento", unidadMedida = "saco", precioUnitario = 5.0)
        val edited = opened.copy(unidadMedida = "kg")
        val latest = opened.copy(proveedorId = 2, precioUnitario = 5.5)

        val result = mergeMaterialEdit(opened, edited, latest)

        assertTrue(result.conflicts.isEmpty())
        assertEquals(2L, result.value.proveedorId)
        assertEquals(5.5, result.value.precioUnitario, 0.0)
        assertEquals("kg", result.value.unidadMedida)
    }

    @Test fun staleMovementEditPreservesIndependentRemoteAmountAndDetectsOverlappingConcept() {
        val opened = HomeMovement(id = 3, projectId = 1, concept = "Factura", amountCents = 1000, income = false, date = "2026-12-01")
        val userEdit = opened.copy(notes = "Pagado por transferencia")
        val latest = opened.copy(amountCents = 1500)
        val merged = mergeMovementEdit(opened, userEdit, latest)
        assertTrue(merged.conflicts.isEmpty())
        assertEquals(1500L, merged.value.amountCents)
        assertEquals("Pagado por transferencia", merged.value.notes)

        val sameFieldEdit = opened.copy(concept = "Factura corregida")
        val otherDevice = opened.copy(concept = "Factura rectificada")
        val conflict = mergeMovementEdit(opened, sameFieldEdit, otherDevice)
        assertEquals(listOf("concepto"), conflict.conflicts)
        assertEquals("Factura rectificada", conflict.value.concept)
    }

    @Test fun projectSupplierAndSubcontractorKeepIndependentChangesFromTheOtherDevice() {
        val project = UnidadTrabajoEntity(id = 5, titulo = "Local", tipo = "SERVICIO", clienteNombre = "", direccionUbicacion = "Murcia", fechaInicio = "2026-01-01")
        val projectResult = mergeProjectEdit(project, project.copy(direccionUbicacion = "Archena"), project.copy(fechaFin = "2026-12-01"))
        assertTrue(projectResult.conflicts.isEmpty())
        assertEquals("Archena", projectResult.value.direccionUbicacion)
        assertEquals("2026-12-01", projectResult.value.fechaFin)

        val supplier = ProveedorEntity(id = 8, nombreEmpresa = "Suministros A", cif = "", telefono = "+34600111222", email = "", personaContacto = "Ana")
        val supplierResult = mergeSupplierEdit(supplier, supplier.copy(personaContacto = "Bea"), supplier.copy(telefono = "+34600999888"))
        assertEquals("Bea", supplierResult.value.personaContacto)
        assertEquals("+34600999888", supplierResult.value.telefono)

        val contractor = SubcontratadoEntity(id = 2, nombreComercial = "Instalaciones", personaContacto = "Ana", cifDni = "", telefono = "+34600111222", email = "", oficio = "Fontanería", tarifaHoraPorDefecto = 20.0)
        val contractorResult = mergeSubcontractorEdit(contractor, contractor.copy(oficio = "Electricidad"), contractor.copy(tarifaHoraPorDefecto = 22.0))
        assertEquals("Electricidad", contractorResult.value.oficio)
        assertEquals(22.0, contractorResult.value.tarifaHoraPorDefecto, 0.0)
    }
}
