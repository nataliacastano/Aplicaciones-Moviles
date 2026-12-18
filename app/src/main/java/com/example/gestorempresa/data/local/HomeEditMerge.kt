package com.example.gestorempresa.data.local

import com.example.gestorempresa.data.local.entities.*

/** A field changed in both the open form and the latest Room copy since the form was opened. */
internal data class EditMerge<T>(val value: T, val conflicts: List<String>)

internal data class FieldMerge<T>(val value: T, val conflict: Boolean)

/** Three-way merge: keep remote-only edits, apply local-only edits, and flag incompatible edits. */
internal fun <T> mergeEditedField(base: T, edited: T, latest: T, overwriteConflict: Boolean = false): FieldMerge<T> = when {
    edited == base -> FieldMerge(latest, false)
    latest == base || edited == latest -> FieldMerge(edited, false)
    overwriteConflict -> FieldMerge(edited, true)
    else -> FieldMerge(latest, true)
}

internal fun mergeEmployeeEdit(base: EmpleadoEntity, edited: EmpleadoEntity, latest: EmpleadoEntity, overwrite: Boolean = false): EditMerge<EmpleadoEntity> {
    val conflicts = mutableListOf<String>()
    fun <T> field(label: String, old: T, input: T, current: T): T = mergeEditedField(old, input, current, overwrite).also {
        if (it.conflict) conflicts += label
    }.value
    val value = latest.copy(
        nombre = field("nombre", base.nombre, edited.nombre, latest.nombre),
        apellidos = field("apellidos", base.apellidos, edited.apellidos, latest.apellidos),
        dni = field("DNI", base.dni, edited.dni, latest.dni),
        telefono = field("teléfono", base.telefono, edited.telefono, latest.telefono),
        email = field("correo", base.email, edited.email, latest.email),
        oficio = field("oficio", base.oficio, edited.oficio, latest.oficio),
        tipoEmpleado = field("tipo de jornada", base.tipoEmpleado, edited.tipoEmpleado, latest.tipoEmpleado),
        salarioBase = field("salario base", base.salarioBase, edited.salarioBase, latest.salarioBase),
        lugarResidencia = field("lugar de residencia", base.lugarResidencia, edited.lugarResidencia, latest.lugarResidencia),
        direccionPersonal = field("dirección personal", base.direccionPersonal, edited.direccionPersonal, latest.direccionPersonal),
        numeroSeguridadSocial = field("número de Seguridad Social", base.numeroSeguridadSocial, edited.numeroSeguridadSocial, latest.numeroSeguridadSocial)
    )
    return EditMerge(value, conflicts)
}

internal fun mergeProjectEdit(base: UnidadTrabajoEntity, edited: UnidadTrabajoEntity, latest: UnidadTrabajoEntity, overwrite: Boolean = false): EditMerge<UnidadTrabajoEntity> {
    val conflicts = mutableListOf<String>()
    fun <T> field(label: String, old: T, input: T, current: T): T = mergeEditedField(old, input, current, overwrite).also {
        if (it.conflict) conflicts += label
    }.value
    val value = latest.copy(
        titulo = field("nombre", base.titulo, edited.titulo, latest.titulo),
        tipo = field("tipo", base.tipo, edited.tipo, latest.tipo),
        clienteNombre = field("cliente", base.clienteNombre, edited.clienteNombre, latest.clienteNombre),
        direccionUbicacion = field("ubicación", base.direccionUbicacion, edited.direccionUbicacion, latest.direccionUbicacion),
        latitud = field("latitud", base.latitud, edited.latitud, latest.latitud),
        longitud = field("longitud", base.longitud, edited.longitud, latest.longitud),
        fechaInicio = field("fecha de inicio", base.fechaInicio, edited.fechaInicio, latest.fechaInicio),
        fechaFin = field("fecha de fin", base.fechaFin, edited.fechaFin, latest.fechaFin)
    )
    return EditMerge(value, conflicts)
}

internal fun mergeSubcontractorEdit(base: SubcontratadoEntity, edited: SubcontratadoEntity, latest: SubcontratadoEntity, overwrite: Boolean = false): EditMerge<SubcontratadoEntity> {
    val conflicts = mutableListOf<String>()
    fun <T> field(label: String, old: T, input: T, current: T): T = mergeEditedField(old, input, current, overwrite).also {
        if (it.conflict) conflicts += label
    }.value
    val value = latest.copy(
        nombreComercial = field("nombre", base.nombreComercial, edited.nombreComercial, latest.nombreComercial),
        personaContacto = field("persona de contacto", base.personaContacto, edited.personaContacto, latest.personaContacto),
        cifDni = field("CIF/DNI", base.cifDni, edited.cifDni, latest.cifDni),
        telefono = field("teléfono", base.telefono, edited.telefono, latest.telefono),
        email = field("correo", base.email, edited.email, latest.email),
        oficio = field("oficio", base.oficio, edited.oficio, latest.oficio),
        tarifaHoraPorDefecto = field("tarifa", base.tarifaHoraPorDefecto, edited.tarifaHoraPorDefecto, latest.tarifaHoraPorDefecto)
    )
    return EditMerge(value, conflicts)
}

internal fun mergeSupplierEdit(base: ProveedorEntity, edited: ProveedorEntity, latest: ProveedorEntity, overwrite: Boolean = false): EditMerge<ProveedorEntity> {
    val conflicts = mutableListOf<String>()
    fun <T> field(label: String, old: T, input: T, current: T): T = mergeEditedField(old, input, current, overwrite).also {
        if (it.conflict) conflicts += label
    }.value
    val value = latest.copy(
        nombreEmpresa = field("nombre", base.nombreEmpresa, edited.nombreEmpresa, latest.nombreEmpresa),
        cif = field("CIF", base.cif, edited.cif, latest.cif),
        telefono = field("teléfono", base.telefono, edited.telefono, latest.telefono),
        email = field("correo", base.email, edited.email, latest.email),
        personaContacto = field("persona de contacto", base.personaContacto, edited.personaContacto, latest.personaContacto)
    )
    return EditMerge(value, conflicts)
}

internal fun mergeMaterialEdit(base: MaterialEntity, edited: MaterialEntity, latest: MaterialEntity, overwrite: Boolean = false): EditMerge<MaterialEntity> {
    val conflicts = mutableListOf<String>()
    fun <T> field(label: String, old: T, input: T, current: T): T = mergeEditedField(old, input, current, overwrite).also {
        if (it.conflict) conflicts += label
    }.value
    val value = latest.copy(
        proveedorId = field("proveedor", base.proveedorId, edited.proveedorId, latest.proveedorId),
        nombreMaterial = field("nombre", base.nombreMaterial, edited.nombreMaterial, latest.nombreMaterial),
        unidadMedida = field("unidad", base.unidadMedida, edited.unidadMedida, latest.unidadMedida),
        precioUnitario = field("precio", base.precioUnitario, edited.precioUnitario, latest.precioUnitario)
    )
    return EditMerge(value, conflicts)
}

internal fun mergeMovementEdit(base: HomeMovement, edited: HomeMovement, latest: HomeMovement, overwrite: Boolean = false): EditMerge<HomeMovement> {
    val conflicts = mutableListOf<String>()
    fun <T> field(label: String, old: T, input: T, current: T): T = mergeEditedField(old, input, current, overwrite).also {
        if (it.conflict) conflicts += label
    }.value
    val value = latest.copy(
        projectId = field("servicio o proyecto", base.projectId, edited.projectId, latest.projectId),
        concept = field("concepto", base.concept, edited.concept, latest.concept),
        amountCents = field("importe", base.amountCents, edited.amountCents, latest.amountCents),
        income = field("tipo de movimiento", base.income, edited.income, latest.income),
        date = field("fecha", base.date, edited.date, latest.date),
        category = field("categoría", base.category, edited.category, latest.category),
        periodType = field("periodo", base.periodType, edited.periodType, latest.periodType),
        periodStart = field("inicio del periodo", base.periodStart, edited.periodStart, latest.periodStart),
        periodEnd = field("fin del periodo", base.periodEnd, edited.periodEnd, latest.periodEnd),
        notes = field("notas", base.notes, edited.notes, latest.notes),
        paymentStatus = field("estado de pago", base.paymentStatus, edited.paymentStatus, latest.paymentStatus),
        collectionsJson = field("cobros", base.collectionsJson, edited.collectionsJson, latest.collectionsJson),
        supplierId = field("proveedor", base.supplierId, edited.supplierId, latest.supplierId),
        subcontractorId = field("subcontratista", base.subcontractorId, edited.subcontractorId, latest.subcontractorId),
        materialUseId = field("consumo de material", base.materialUseId, edited.materialUseId, latest.materialUseId),
        workHoursId = field("registro de horas", base.workHoursId, edited.workHoursId, latest.workHoursId)
    )
    return EditMerge(value, conflicts)
}

class ConcurrentRecordEditException(val fields: List<String>) : Exception(
    "Otro dispositivo cambió ${fields.joinToString()}. Elige si mantienes esta edición o vuelves a la versión guardada."
)
