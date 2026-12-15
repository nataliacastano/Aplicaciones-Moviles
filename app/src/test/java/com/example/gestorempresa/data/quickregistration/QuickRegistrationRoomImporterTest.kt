package com.example.gestorempresa.data.quickregistration

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.gestorempresa.data.local.HomeDatabase
import com.example.gestorempresa.data.local.entities.ProveedorEntity
import com.example.gestorempresa.data.local.entities.EmpleadoEntity
import com.example.gestorempresa.domain.quickregistration.QuickRegistrationKind
import com.example.gestorempresa.domain.quickregistration.QuickRegistrationSubmission
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class QuickRegistrationRoomImporterTest {
    private lateinit var database: HomeDatabase
    private val importer = QuickRegistrationRoomImporter()

    @Before fun openInMemoryDatabase() {
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(), HomeDatabase::class.java
        ).allowMainThreadQueries().build()
    }

    @After fun closeDatabase() { if (::database.isInitialized) database.close() }

    @Test fun importsAllSixCategoriesAndKeepsOneRoomRecordOnRetry() = runBlocking {
        val dao = database.homeDao()
        val supplierId = dao.addSupplier(ProveedorEntity(
            nombreEmpresa = "Proveedor local", cif = "", telefono = "", email = "", personaContacto = ""))
        val submissions = listOf(
            submission("employee", QuickRegistrationKind.EMPLOYEE, mapOf(
                "nombre" to "Ana", "apellidos" to "Prueba", "dni" to "00000000T", "oficio" to "Técnica", "jornada" to "COMPLETO",
                "telefono" to "612345678", "email" to "ana@example.test", "salarioBase" to 1200.0,
                "numeroSeguridadSocial" to "123456789012", "lugarResidencia" to "Murcia", "direccionPersonal" to "Calle Ficticia 1")),
            submission("subcontractor", QuickRegistrationKind.SUBCONTRACTOR, mapOf(
                "nombreComercial" to "  Autónoma ficticia  ", "oficio" to " Pintura ", "personaContacto" to " Contacto Uno ",
                "cifDni" to " CIF-FICTICIO ", "telefono" to "+33612345678", "email" to "  sub@example.test  ", "tarifaHoraPorDefecto" to 24.5)),
            submission("supplier", QuickRegistrationKind.SUPPLIER, mapOf(
                "nombreEmpresa" to " Suministros ficticios ", "cif" to " CIF-FICTICIO ", "telefono" to "+34912345678",
                "email" to " supplier@example.test ", "personaContacto" to " Contacto Dos ")),
            submission("material", QuickRegistrationKind.MATERIAL, mapOf("proveedorId" to supplierId.toString(), "nombreMaterial" to "Pintura", "unidadMedida" to "litro", "precioUnitario" to 12.5)),
            submission("service", QuickRegistrationKind.SERVICE, mapOf("nombre" to "Limpieza semanal", "ubicacion" to "Murcia", "fechaInicio" to "2026-12-09", "fechaFin" to "2027-01-09", "cliente" to "Cliente servicio")),
            submission("project", QuickRegistrationKind.PROJECT, mapOf("nombre" to "Reforma ficticia", "ubicacion" to "Murcia", "fechaInicio" to "2026-12-09", "fechaFin" to "2027-02-09", "cliente" to "Cliente ficticio"))
        )

        submissions.forEach { item ->
            val fields = item.data.mapValues { it.value?.toString().orEmpty() }
            val firstId = importer.import(database, "test-company", item, fields)
            val retryId = importer.import(database, "test-company", item.copy(data = emptyMap()), fields)
            assertEquals("${item.kind} must return its recorded Room id on retry", firstId, retryId)
            assertEquals(firstId, dao.quickImport(item.id)?.localRecordId)
        }

        assertEquals(1, dao.employees().first().size)
        assertEquals("+34612345678", dao.employees().first().single().telefono)
        assertEquals(1, dao.subcontractors().first().size)
        dao.subcontractors().first().single().also {
            assertEquals("Autónoma ficticia", it.nombreComercial)
            assertEquals("Pintura", it.oficio)
            assertEquals("Contacto Uno", it.personaContacto)
            assertEquals("CIF-FICTICIO", it.cifDni)
            assertEquals("+33612345678", it.telefono)
            assertEquals("sub@example.test", it.email)
            assertEquals(24.5, it.tarifaHoraPorDefecto, 0.001)
        }
        assertEquals(2, dao.suppliers().first().size)
        dao.suppliers().first().single { it.nombreEmpresa == "Suministros ficticios" }.also {
            assertEquals("CIF-FICTICIO", it.cif)
            assertEquals("+34912345678", it.telefono)
            assertEquals("supplier@example.test", it.email)
            assertEquals("Contacto Dos", it.personaContacto)
        }
        assertEquals(1, dao.materials().first().size)
        dao.materials().first().single().also {
            assertEquals(supplierId, it.proveedorId)
            assertEquals("Pintura", it.nombreMaterial)
            assertEquals("litro", it.unidadMedida)
            assertEquals(12.5, it.precioUnitario, 0.001)
        }
        dao.projects().first().also { projects ->
            assertEquals(setOf("SERVICIO", "PROYECTO"), projects.map { it.tipo }.toSet())
            assertEquals("Limpieza semanal", projects.single { it.tipo == "SERVICIO" }.titulo)
            assertEquals("Murcia", projects.single { it.tipo == "SERVICIO" }.direccionUbicacion)
            assertEquals("2026-12-09", projects.single { it.tipo == "SERVICIO" }.fechaInicio)
            assertEquals("2027-01-09", projects.single { it.tipo == "SERVICIO" }.fechaFin)
            assertEquals("Cliente servicio", projects.single { it.tipo == "SERVICIO" }.clienteNombre)
            assertEquals("Reforma ficticia", projects.single { it.tipo == "PROYECTO" }.titulo)
            assertEquals("Murcia", projects.single { it.tipo == "PROYECTO" }.direccionUbicacion)
            assertEquals("2026-12-09", projects.single { it.tipo == "PROYECTO" }.fechaInicio)
            assertEquals("2027-02-09", projects.single { it.tipo == "PROYECTO" }.fechaFin)
            assertEquals("Cliente ficticio", projects.single { it.tipo == "PROYECTO" }.clienteNombre)
        }
        Unit
    }

    @Test fun importingReviewedEmployeePreservesEmployeesAlreadyInRoom() = runBlocking {
        val dao = database.homeDao()
        val existingId = dao.addEmployee(EmpleadoEntity(
            nombre = "Registro", apellidos = "Local existente", dni = "11111111H", telefono = "",
            email = "", oficio = "Administración", tipoEmpleado = "COMPLETO", salarioBase = 1200.0,
            lugarResidencia = "Murcia", direccionPersonal = "Calle local 1"
        ))
        val item = submission("preserve-existing-room-data", QuickRegistrationKind.EMPLOYEE,
            employeeFields("nombre" to "Nueva", "apellidos" to "Incorporada"))
        val importedId = importer.import(database, "test-company", item, item.data.mapValues { it.value.toString() })

        val employees = dao.employees().first()
        assertEquals(2, employees.size)
        assertEquals("Registro", employees.single { it.id == existingId }.nombre)
        assertEquals("Nueva", employees.single { it.id == importedId }.nombre)
    }

    @Test fun employeeCanBeImportedWithoutEmailOrSocialSecurityAndKeepsForeignPrefix() = runBlocking {
        val item = submission("employee-no-optional-fields", QuickRegistrationKind.EMPLOYEE, employeeFields(
            "telefono" to "+33612345678", "telefonoRegion" to "FR", "email" to "", "numeroSeguridadSocial" to ""))
        val id = importer.import(database, "test-company", item, item.data.mapValues { it.value.toString() })
        val employee = database.homeDao().employeeOnce(id)!!
        assertEquals("+33612345678", employee.telefono)
        assertEquals("", employee.email)
        assertEquals("", employee.numeroSeguridadSocial)
    }

    @Test fun employeeEmailAndSocialSecurityAreIndependentlyOptional() = runBlocking {
        val withoutEmail = submission("employee-no-email", QuickRegistrationKind.EMPLOYEE,
            employeeFields("email" to "", "numeroSeguridadSocial" to "123456789012"))
        val withoutNss = submission("employee-no-nss", QuickRegistrationKind.EMPLOYEE,
            employeeFields("email" to "ana@example.test", "numeroSeguridadSocial" to ""))

        listOf(withoutEmail, withoutNss).forEach { item ->
            val id = importer.import(database, "test-company", item, item.data.mapValues { it.value?.toString().orEmpty() })
            assertNotNull(database.homeDao().employeeOnce(id))
        }
        val employees = database.homeDao().employees().first()
        assertEquals("", employees.first { it.email.isEmpty() }.email)
        assertEquals("", employees.first { it.numeroSeguridadSocial.isEmpty() }.numeroSeguridadSocial)
    }

    @Test fun invalidOptionalEmailAndSocialSecurityAreRejected() = runBlocking {
        val invalidEmail = submission("employee-invalid-email", QuickRegistrationKind.EMPLOYEE,
            employeeFields("email" to "ana@", "numeroSeguridadSocial" to "123456789012"))
        val invalidNss = submission("employee-invalid-nss", QuickRegistrationKind.EMPLOYEE,
            employeeFields("email" to "ana@example.test", "numeroSeguridadSocial" to "12345678901"))
        listOf(invalidEmail, invalidNss).forEach { item ->
            val error = runCatching { importer.import(database, "test-company", item,
                item.data.mapValues { it.value?.toString().orEmpty() }) }.exceptionOrNull()
            assertTrue("${item.id} should be rejected", error is IllegalArgumentException)
            assertNull(database.homeDao().quickImport(item.id))
        }
        assertTrue(database.homeDao().employees().first().isEmpty())
    }

    @Test fun invalidPhoneIsRejectedAndDoesNotCreateImportReceipt() = runBlocking {
        val item = submission("employee-invalid-phone", QuickRegistrationKind.EMPLOYEE,
            employeeFields("telefono" to "123", "telefonoRegion" to "ES"))
        val error = runCatching { importer.import(database, "test-company", item,
            item.data.mapValues { it.value?.toString().orEmpty() }) }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
        assertTrue(database.homeDao().employees().first().isEmpty())
        assertNull(database.homeDao().quickImport(item.id))
    }

    @Test fun invalidEmployeeDoesNotLeaveARecordOrReceipt() = runBlocking {
        val item = submission("invalid-employee", QuickRegistrationKind.EMPLOYEE,
            mapOf("nombre" to "Ana", "apellidos" to "Prueba", "dni" to "12345678A"))
        val error = runCatching {
            importer.import(database, "test-company", item, item.data.mapValues { it.value.toString() })
        }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
        assertTrue(database.homeDao().employees().first().isEmpty())
        assertNull(database.homeDao().quickImport(item.id))
    }

    @Test fun nonFiniteAmountsAreRejectedWithoutWritingRowsOrReceipts() = runBlocking {
        val supplierId = database.homeDao().addSupplier(ProveedorEntity(
            nombreEmpresa = "Proveedor local", cif = "", telefono = "", email = "", personaContacto = ""))
        val employee = submission("infinite-salary", QuickRegistrationKind.EMPLOYEE, mapOf(
            "nombre" to "Ana", "apellidos" to "Prueba", "dni" to "00000000T", "oficio" to "Técnica", "jornada" to "COMPLETO",
            "telefono" to "612345678", "email" to "ana@example.test", "salarioBase" to "Infinity",
            "numeroSeguridadSocial" to "123456789012", "lugarResidencia" to "Murcia", "direccionPersonal" to "Calle Ficticia 1"))
        val material = submission("infinite-price", QuickRegistrationKind.MATERIAL, mapOf(
            "proveedorId" to supplierId.toString(), "nombreMaterial" to "Pintura", "unidadMedida" to "litro", "precioUnitario" to "Infinity"))

        listOf(employee, material).forEach { item ->
            val error = runCatching {
                importer.import(database, "test-company", item, item.data.mapValues { it.value.toString() })
            }.exceptionOrNull()
            assertTrue("${item.id} must reject a non-finite amount", error is IllegalArgumentException)
            assertNull(database.homeDao().quickImport(item.id))
        }
        assertTrue(database.homeDao().employees().first().isEmpty())
        assertTrue(database.homeDao().materials().first().isEmpty())
    }

    @Test fun materialWithSupplierOutsideRoomIsRejectedWithoutReceipt() = runBlocking {
        val item = submission("missing-supplier-material", QuickRegistrationKind.MATERIAL, mapOf(
            "proveedorId" to "987654321", "nombreMaterial" to "Material ficticio",
            "unidadMedida" to "unidad", "precioUnitario" to "2.5"))

        val error = runCatching {
            importer.import(database, "test-company", item, item.data.mapValues { it.value.toString() })
        }.exceptionOrNull()

        assertTrue(error is IllegalArgumentException)
        assertTrue(database.homeDao().materials().first().isEmpty())
        assertNull(database.homeDao().quickImport(item.id))
    }

    @Test fun invalidProjectDatesDoNotCreateProjectOrImportReceipt() = runBlocking {
        val invalidCalendarDate = submission("invalid-project-date", QuickRegistrationKind.PROJECT, mapOf(
            "nombre" to "Proyecto ficticio", "ubicacion" to "Murcia", "fechaInicio" to "2026-02-31"))
        val reversedDates = submission("reversed-project-dates", QuickRegistrationKind.SERVICE, mapOf(
            "nombre" to "Servicio ficticio", "ubicacion" to "Murcia", "fechaInicio" to "2026-12-10",
            "fechaFin" to "2026-12-09"))

        listOf(invalidCalendarDate, reversedDates).forEach { item ->
            val error = runCatching {
                importer.import(database, "test-company", item, item.data.mapValues { it.value.toString() })
            }.exceptionOrNull()
            assertTrue("${item.id} must reject invalid dates", error is IllegalArgumentException)
            assertNull(database.homeDao().quickImport(item.id))
        }

        assertTrue(database.homeDao().projects().first().isEmpty())
    }

    private fun submission(id: String, kind: QuickRegistrationKind, values: Map<String, Any?>) =
        QuickRegistrationSubmission(id, kind, values, submittedAtMillis = 1L)

    private fun employeeFields(vararg overrides: Pair<String, Any?>): Map<String, Any?> = mapOf(
        "nombre" to "Ana", "apellidos" to "Prueba", "dni" to "00000000T", "oficio" to "Técnica", "jornada" to "COMPLETO",
        "telefono" to "612345678", "email" to "ana@example.test", "salarioBase" to 1200.0,
        "numeroSeguridadSocial" to "123456789012", "lugarResidencia" to "Murcia", "direccionPersonal" to "Calle Ficticia 1"
    ) + overrides.toMap()
}
