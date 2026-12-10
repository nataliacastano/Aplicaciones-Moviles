package com.example.gestorempresa.data.quickregistration

import androidx.room.withTransaction
import com.example.gestorempresa.data.local.HomeDatabase
import com.example.gestorempresa.data.local.QuickRegistrationImportEntity
import com.example.gestorempresa.data.local.entities.*
import com.example.gestorempresa.domain.employee.EmployeeOptionalFields
import com.example.gestorempresa.domain.phone.InternationalPhones
import com.example.gestorempresa.domain.quickregistration.QuickRegistrationKind
import com.example.gestorempresa.domain.quickregistration.QuickRegistrationSubmission
import java.time.LocalDate
import java.time.format.DateTimeParseException
import java.util.UUID
import javax.inject.Inject

/** Imports an administrator-reviewed submission into the existing company Room database. */
class QuickRegistrationRoomImporter @Inject constructor() {
    suspend fun import(database: HomeDatabase, companyUid: String, submission: QuickRegistrationSubmission, values: Map<String, String>): Long {
        require(companyUid.isNotBlank()) { "No se pudo identificar la empresa autorizada." }
        val dao = database.homeDao()
        return database.withTransaction {
            dao.quickImport(submission.id)?.let { return@withTransaction it.localRecordId }
            // Stable Room/cloud id also deduplicates the same submission imported on another device.
            val recordId = stableRecordId(companyUid, submission.id)
            val id = when (submission.kind) {
                QuickRegistrationKind.EMPLOYEE -> {
                    val firstName = values.required("nombre").also(::validatePersonName)
                    val lastName = values.required("apellidos").also(::validatePersonName)
                    val phone = normalizedPhone(values["telefono"], values["telefonoRegion"], required = true)
                    val dni = values.required("dni").uppercase().replace(" ", "")
                    EmployeeOptionalFields.spanishDniError(dni)?.let(::invalid)
                    val nss = values["numeroSeguridadSocial"].orEmpty().filterNot(Char::isWhitespace)
                    EmployeeOptionalFields.socialSecurityError(nss)?.let(::invalid)
                    val salary = values.required("salarioBase").toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0 }
                        ?: invalid("Introduce un salario base válido, igual o superior a cero.")
                    val email = values["email"].orEmpty().trim()
                    EmployeeOptionalFields.emailError(email)?.let(::invalid)
                    addEmployeeOnce(dao, EmpleadoEntity(
                        id = recordId, nombre = firstName, apellidos = lastName, dni = dni,
                    telefono = phone, email = email, oficio = values.required("oficio"),
                        tipoEmpleado = values.required("jornada").also { if (it !in setOf("COMPLETO", "PARCIAL")) invalid("Selecciona una jornada válida.") },
                        salarioBase = salary, lugarResidencia = values.required("lugarResidencia"),
                    direccionPersonal = values.required("direccionPersonal"), numeroSeguridadSocial = nss
                    ))
                }
                QuickRegistrationKind.SUBCONTRACTOR -> addSubcontractorOnce(dao, SubcontratadoEntity(
                    id = recordId, nombreComercial = values.required("nombreComercial"), personaContacto = values.optional("personaContacto"),
                    cifDni = values.optional("cifDni"), telefono = normalizedPhone(values["telefono"], values["telefonoRegion"]),
                    email = values.optional("email").also(::validateOptionalEmail), oficio = values.required("oficio"),
                    tarifaHoraPorDefecto = optionalAmount(values["tarifaHoraPorDefecto"], "tarifa por hora")
                ))
                QuickRegistrationKind.SUPPLIER -> addSupplierOnce(dao, ProveedorEntity(
                    id = recordId, nombreEmpresa = values.required("nombreEmpresa"), cif = values.optional("cif"),
                    telefono = normalizedPhone(values["telefono"], values["telefonoRegion"]), email = values.optional("email").also(::validateOptionalEmail),
                    personaContacto = values.optional("personaContacto")
                ))
                QuickRegistrationKind.MATERIAL -> {
                    val supplierId = values.required("proveedorId").toLongOrNull() ?: invalid("Selecciona un proveedor válido.")
                    if (dao.supplierOnce(supplierId) == null) invalid("El proveedor ya no existe en esta empresa. Selecciona uno vigente.")
                    val price = values.required("precioUnitario").toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0 }
                        ?: invalid("Introduce un precio válido, igual o superior a cero.")
                    addMaterialOnce(dao, MaterialEntity(id = recordId, proveedorId = supplierId, nombreMaterial = values.required("nombreMaterial"),
                        unidadMedida = values.required("unidadMedida"), precioUnitario = price))
                }
                QuickRegistrationKind.SERVICE, QuickRegistrationKind.PROJECT -> {
                    val start = validDate(values.required("fechaInicio"), "fecha de inicio")
                    val end = values["fechaFin"].orEmpty().takeIf(String::isNotBlank)?.let { validDate(it, "fecha prevista") }
                    if (end != null && end < start) invalid("La fecha prevista no puede ser anterior a la fecha de inicio.")
                    val service = submission.kind == QuickRegistrationKind.SERVICE
                    addProjectOnce(dao, UnidadTrabajoEntity(id = recordId, titulo = values.required("nombre"), tipo = if (service) "SERVICIO" else "PROYECTO",
                        clienteNombre = if (service) "" else values.optional("cliente"), direccionUbicacion = values.required("ubicacion"),
                        fechaInicio = start.toString(), fechaFin = end?.toString()))
                }
            }
            check(id > 0) { "No se pudo guardar el registro en la base de datos." }
            dao.insertQuickImport(QuickRegistrationImportEntity(submission.id, submission.kind.wireValue, id, System.currentTimeMillis()))
            id
        }
    }

    private suspend fun addEmployeeOnce(dao: com.example.gestorempresa.data.local.HomeDao, value: EmpleadoEntity) =
        if (dao.employeeOnce(value.id) != null) value.id else dao.addEmployee(value)
    private suspend fun addSubcontractorOnce(dao: com.example.gestorempresa.data.local.HomeDao, value: SubcontratadoEntity) =
        if (dao.subcontractorOnce(value.id) != null) value.id else dao.addSubcontractor(value)
    private suspend fun addSupplierOnce(dao: com.example.gestorempresa.data.local.HomeDao, value: ProveedorEntity) =
        if (dao.supplierOnce(value.id) != null) value.id else dao.addSupplier(value)
    private suspend fun addMaterialOnce(dao: com.example.gestorempresa.data.local.HomeDao, value: MaterialEntity) =
        if (dao.materialOnce(value.id) != null) value.id else dao.addMaterial(value)
    private suspend fun addProjectOnce(dao: com.example.gestorempresa.data.local.HomeDao, value: UnidadTrabajoEntity) =
        if (dao.projectOnce(value.id) != null) value.id else dao.addProject(value)

    private fun stableRecordId(companyUid: String, submissionId: String): Long =
        (UUID.nameUUIDFromBytes("$companyUid/$submissionId".toByteArray(Charsets.UTF_8)).mostSignificantBits and Long.MAX_VALUE).coerceAtLeast(1L)

    private fun Map<String, String>.required(key: String): String = this[key]?.trim()?.takeIf(String::isNotEmpty)
        ?: invalid("Completa el campo obligatorio: ${key.label()}.")

    private fun Map<String, String>.optional(key: String): String = this[key].orEmpty().trim()

    private fun String.label() = when (this) {
        "numeroSeguridadSocial" -> "número de Seguridad Social"; "salarioBase" -> "salario base"
        "nombreComercial" -> "nombre comercial"; "nombreEmpresa" -> "nombre de empresa"
        "nombreMaterial" -> "nombre del material"; "unidadMedida" -> "unidad de medida"
        "proveedorId" -> "proveedor"; "fechaInicio" -> "fecha de inicio"; "fechaFin" -> "fecha prevista"
        "lugarResidencia" -> "lugar de residencia"; "direccionPersonal" -> "dirección personal"
        else -> replaceFirstChar(Char::uppercase)
    }

    private fun validDate(value: String, label: String): LocalDate = try { LocalDate.parse(value) }
    catch (_: DateTimeParseException) { invalid("Introduce una $label válida en formato AAAA-MM-DD.") }

    private fun validateOptionalEmail(value: String) { EmployeeOptionalFields.emailError(value)?.let(::invalid) }
    private fun normalizedPhone(value: String?, region: String?, required: Boolean = false): String {
        val text = value.orEmpty().trim()
        if (text.isBlank()) {
            if (required) invalid("Introduce un teléfono válido.")
            return ""
        }
        val selectedRegion = region?.takeIf { it.length == 2 } ?: "ES"
        val normalized = if (text.startsWith('+') || text.startsWith("00"))
            InternationalPhones.internationalE164(text)
        else InternationalPhones.toE164(text, selectedRegion)
        return normalized ?: invalid("Introduce un teléfono válido para el país seleccionado.")
    }

    private fun optionalAmount(value: String?, label: String): Double {
        if (value.isNullOrBlank()) return 0.0
        return value.toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0 } ?: invalid("Introduce una $label válida o deja el campo vacío.")
    }

    private fun validatePersonName(value: String) {
        EmployeeOptionalFields.personNameError(value)?.let(::invalid)
    }

    private fun invalid(message: String): Nothing = throw IllegalArgumentException(message)

    private companion object {
    }
}
