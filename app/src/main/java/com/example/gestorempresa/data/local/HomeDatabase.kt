package com.example.gestorempresa.data.local

import android.content.Context
import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.gestorempresa.data.local.entities.*
import java.util.UUID
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json

@Entity(tableName = "movimientos")
@Serializable
data class HomeMovement(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val projectId: Long,
    val concept: String,
    val amountCents: Long,
    val income: Boolean,
    val date: String,
    @ColumnInfo(defaultValue = "'OTRO'") val category: String = "OTRO",
    @ColumnInfo(defaultValue = "'OPERACION'") val periodType: String = "OPERACION",
    val periodStart: String? = null,
    val periodEnd: String? = null,
    @ColumnInfo(defaultValue = "''") val notes: String = "",
    @ColumnInfo(defaultValue = "'SIN_INDICAR'") val paymentStatus: String = "SIN_INDICAR",
    val supplierId: Long? = null,
    val subcontractorId: Long? = null,
    val materialUseId: Long? = null,
    val workHoursId: Long? = null,
    @ColumnInfo(defaultValue = "'[]'") val collectionsJson: String = "[]"
) {
    val collections: List<IncomeCollection> get() = runCatching {
        Json.decodeFromString<List<IncomeCollection>>(collectionsJson)
    }.getOrDefault(emptyList())
    val collectedCents: Long get() = if (!income) 0 else if (collections.isNotEmpty())
        collections.sumOf { it.amountCents } else if (paymentStatus == "COBRADO") amountCents else 0
    val outstandingCents: Long get() = (amountCents - collectedCents).coerceAtLeast(0)
    val collectionStatus: String get() = when {
        collectedCents >= amountCents && amountCents > 0 -> "COBRADO"
        collectedCents > 0 -> "PARCIAL"
        paymentStatus == "SIN_INDICAR" -> "SIN_INDICAR"
        else -> "PENDIENTE"
    }
}

@Serializable
data class IncomeCollection(val id: String, val date: String, val amountCents: Long)

fun HomeMovement.withCollection(amount: Long, date: String, id: String = UUID.randomUUID().toString()): HomeMovement {
    require(income && amount > 0 && amount <= outstandingCents) { "El cobro debe ser positivo y no superar el pendiente." }
    java.time.LocalDate.parse(date)
    require(collections.none { it.id == id })
    val previous = if (collections.isEmpty() && collectedCents > 0)
        listOf(IncomeCollection("historico", this.date, collectedCents)) else collections
    val updated = previous + IncomeCollection(id, date, amount)
    return copy(collectionsJson = Json.encodeToString(updated),
        paymentStatus = if (updated.sumOf { it.amountCents } == amountCents) "COBRADO" else "PARCIAL")
}

@Entity(tableName = "home_project_budgets")
@Serializable
data class HomeProjectBudget(@PrimaryKey val projectId: Long, val amountCents: Long, val notes: String = "")

/** Durable intent and a private snapshot so offline deletes are reconciled without inferring from absence. */
@Entity(tableName = "home_sync_deletions")
@Serializable
data class HomeSyncDeletionEntity(
    @PrimaryKey val documentId: String,
    val kind: String,
    val identity: String,
    val payload: String,
    val hash: String,
    val createdAtMillis: Long = System.currentTimeMillis()
)

@Dao
interface HomeDao {
    @Query("SELECT * FROM home_events ORDER BY date, startTime, id") fun events(): Flow<List<HomeEvent>>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putSyncedEvent(value: HomeEvent)
    suspend fun saveEvent(value: HomeEvent) {
        require(eventTitleError(value.title) == null) { "Introduce el título del evento" }
        putSyncedEvent(value.copy(title = value.title.trim()).withCloudId())
    }
    @Query("SELECT * FROM home_events WHERE id = :id") suspend fun eventOnce(id: Long): HomeEvent?
    @Query("DELETE FROM home_events WHERE id = :id") suspend fun removeSyncedEvent(id: Long)
    @Transaction suspend fun deleteEvent(id: Long) {
        eventOnce(id)?.let { queueLocalDeletion("event", id.toString(), it) }
        removeSyncedEvent(id)
    }
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun enqueueSyncDeletion(value: HomeSyncDeletionEntity)
    @Query("SELECT * FROM home_sync_deletions ORDER BY createdAtMillis") suspend fun pendingSyncDeletions(): List<HomeSyncDeletionEntity>
    @Query("DELETE FROM home_sync_deletions WHERE documentId = :documentId") suspend fun acknowledgeSyncDeletion(documentId: String)
    @Query("SELECT * FROM empleados ORDER BY nombre, apellidos")
    fun employees(): Flow<List<EmpleadoEntity>>
    @Query("SELECT * FROM unidades_trabajo ORDER BY titulo")
    fun projects(): Flow<List<UnidadTrabajoEntity>>
    @Query("SELECT * FROM registros_horas ORDER BY fecha DESC, id DESC")
    fun hours(): Flow<List<RegistroHorasEntity>>
    @Query("SELECT * FROM movimientos ORDER BY date DESC, id DESC")
    fun movements(): Flow<List<HomeMovement>>
    @Query("SELECT * FROM home_project_budgets")
    fun projectBudgets(): Flow<List<HomeProjectBudget>>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun saveProjectBudget(value: HomeProjectBudget)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putSyncedProjectBudget(value: HomeProjectBudget)
    @Query("SELECT * FROM home_project_budgets WHERE projectId = :id") suspend fun projectBudgetOnce(id: Long): HomeProjectBudget?
    @Query("DELETE FROM home_project_budgets WHERE projectId = :id") suspend fun deleteProjectBudgetRow(id: Long)
    @Transaction suspend fun deleteProjectBudget(id: Long) {
        projectBudgetOnce(id)?.let { queueLocalDeletion("projectBudget", id.toString(), it) }
        deleteProjectBudgetRow(id)
    }
    @Query("DELETE FROM home_project_budgets WHERE projectId = :id") suspend fun removeSyncedProjectBudget(id: Long)
    @Insert suspend fun insertEmployee(value: EmpleadoEntity): Long
    suspend fun addEmployee(value: EmpleadoEntity): Long = insertEmployee(value.withCloudId())
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putSyncedEmployee(value: EmpleadoEntity)
    @Query("DELETE FROM empleados WHERE id = :id") suspend fun removeSyncedEmployee(id: Long)
    @Update suspend fun updateEmployee(value: EmpleadoEntity)
    @Transaction suspend fun updateEmployeeFromEdit(base: EmpleadoEntity, edited: EmpleadoEntity, overwrite: Boolean = false) {
        val latest = employeeOnce(base.id) ?: throw IllegalStateException("El empleado ya no existe")
        val merged = mergeEmployeeEdit(base, edited, latest, overwrite)
        if (merged.conflicts.isNotEmpty() && !overwrite) throw ConcurrentRecordEditException(merged.conflicts)
        updateEmployee(merged.value)
    }
    @Transaction suspend fun addEmployeeWithAttachments(value: EmpleadoEntity, attachments: List<HomeAttachment>): Long {
        val employeeId = addEmployee(value)
        attachments.forEach { attachment -> addAttachment(attachment.copy(id = 0, ownerKind = "EMPLEADO", ownerId = employeeId)) }
        return employeeId
    }
    @Transaction suspend fun updateEmployeeWithAttachments(base: EmpleadoEntity, edited: EmpleadoEntity,
        overwrite: Boolean, attachments: List<HomeAttachment>) {
        updateEmployeeFromEdit(base, edited, overwrite)
        attachments.forEach { attachment -> addAttachment(attachment.copy(id = 0, ownerKind = "EMPLEADO", ownerId = base.id)) }
    }
    @Insert suspend fun insertProject(value: UnidadTrabajoEntity): Long
    suspend fun addProject(value: UnidadTrabajoEntity): Long = insertProject(value.withCloudId())
    @Transaction suspend fun addProjectWithBudget(value: UnidadTrabajoEntity, amount: Long?): Long {
        val id = addProject(value)
        if (amount != null) saveProjectBudget(HomeProjectBudget(id, amount))
        return id
    }
    @Transaction suspend fun updateProjectWithBudget(base: UnidadTrabajoEntity, edited: UnidadTrabajoEntity,
        oldBudget: HomeProjectBudget?, newBudget: HomeProjectBudget?, overwrite: Boolean = false) {
        if (!overwrite && oldBudget != newBudget && projectBudgetOnce(base.id) != oldBudget)
            throw ConcurrentRecordEditException(listOf("presupuesto"))
        updateProjectFromEdit(base, edited, overwrite)
        if (oldBudget != newBudget) {
            if (newBudget == null) deleteProjectBudget(base.id) else saveProjectBudget(newBudget)
        }
    }
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putSyncedProject(value: UnidadTrabajoEntity)
    @Query("DELETE FROM unidades_trabajo WHERE id = :id") suspend fun removeSyncedProject(id: Long)
    @Update suspend fun updateProject(value: UnidadTrabajoEntity)
    @Transaction suspend fun updateProjectFromEdit(base: UnidadTrabajoEntity, edited: UnidadTrabajoEntity, overwrite: Boolean = false) {
        val latest = projectOnce(base.id) ?: throw IllegalStateException("El servicio o proyecto ya no existe")
        val merged = mergeProjectEdit(base, edited, latest, overwrite)
        if (merged.conflicts.isNotEmpty() && !overwrite) throw ConcurrentRecordEditException(merged.conflicts)
        updateProject(merged.value)
    }
    @Insert suspend fun insertHours(value: RegistroHorasEntity): Long
    suspend fun addHours(value: RegistroHorasEntity): Long = insertHours(value.withCloudId())
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putSyncedHours(value: RegistroHorasEntity)
    @Query("DELETE FROM registros_horas WHERE id = :id") suspend fun removeSyncedHours(id: Long)
    @Insert suspend fun insertMovement(value: HomeMovement): Long
    suspend fun addMovement(value: HomeMovement): Long = insertMovement(value.withCloudId())
    @Transaction suspend fun addMovementWithReceipts(value: HomeMovement, receipts: List<HomeAttachment>): Long {
        val movementId = addMovement(value)
        receipts.forEach { addAttachment(it.copy(ownerKind = "MOVIMIENTO", ownerId = movementId)) }
        return movementId
    }
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putSyncedMovement(value: HomeMovement)
    @Update suspend fun updateMovement(value: HomeMovement)
    @Transaction suspend fun updateMovementWithReceipts(value: HomeMovement, receipts: List<HomeAttachment>) {
        updateMovement(value)
        receipts.forEach { addAttachment(it.copy(ownerKind = "MOVIMIENTO", ownerId = value.id)) }
    }
    @Query("DELETE FROM movimientos WHERE id = :id") suspend fun deleteMovementRow(id: Long)
    @Transaction suspend fun deleteMovement(id: Long) {
        movementOnce(id)?.let { queueLocalDeletion("movement", id.toString(), it) }
        deleteMovementRow(id)
    }
    @Transaction suspend fun deleteMovementAndReceipts(id: Long) {
        deleteAttachmentsOf("MOVIMIENTO", id)
        deleteMovement(id)
    }
    @Query("DELETE FROM movimientos WHERE id = :id") suspend fun removeSyncedMovement(id: Long)
    @Query("SELECT * FROM home_attachments WHERE ownerKind = 'MOVIMIENTO' AND ownerId = :id")
    suspend fun movementReceipts(id: Long): List<HomeAttachment>
    /** Cuántos adjuntos (de cualquier ficha) apuntan a un mismo archivo del móvil. */
    @Query("SELECT COUNT(*) FROM home_attachments WHERE path = :path") suspend fun attachmentsUsingPath(path: String): Int

    /**
     * Crea o actualiza un movimiento con sus justificantes en una sola transacción: si algo falla no queda
     * un movimiento a medias. [removedReceiptIds] solo puede quitar justificantes de este movimiento.
     * Devuelve el id del movimiento y las rutas de archivo que ya no usa ninguna ficha (se pueden borrar).
     */
    @Transaction suspend fun saveMovementWithReceipts(value: HomeMovement, newReceipts: List<HomeAttachment>,
        removedReceiptIds: Set<Long> = emptySet(), base: HomeMovement? = null, overwriteConflicts: Boolean = false): Pair<Long, List<String>> {
        val movementId = if (value.id > 0) {
            val latest = movementOnce(value.id) ?: throw IllegalStateException("El movimiento ya no existe")
            val opened = base ?: throw ConcurrentRecordEditException(listOf("registro"))
            val merged = mergeMovementEdit(opened, value, latest, overwriteConflicts)
            if (merged.conflicts.isNotEmpty() && !overwriteConflicts) throw ConcurrentRecordEditException(merged.conflicts)
            updateMovement(merged.value)
            value.id
        } else addMovement(value)
        val removed = if (removedReceiptIds.isEmpty()) emptyList() else movementReceipts(movementId).filter { it.id in removedReceiptIds }
        removed.forEach { deleteAttachment(it.id) }
        newReceipts.forEach { addAttachment(it.copy(id = 0, ownerKind = "MOVIMIENTO", ownerId = movementId)) }
        return movementId to removed.map { it.path }.distinct().filter { attachmentsUsingPath(it) == 0 }
    }

    /** Elimina un movimiento y sus justificantes. Devuelve solo los archivos que no comparte otra ficha. */
    @Transaction suspend fun deleteMovementKeepingSharedFiles(id: Long): List<String> {
        val receipts = movementReceipts(id)
        deleteAttachmentsOf("MOVIMIENTO", id)
        deleteMovement(id)
        return receipts.map { it.path }.distinct().filter { attachmentsUsingPath(it) == 0 }
    }
    @Query("SELECT EXISTS(SELECT 1 FROM movimientos WHERE id = :id)") suspend fun movementExists(id: Long): Boolean
    @Query("SELECT * FROM movimientos WHERE id = :id") suspend fun movementOnce(id: Long): HomeMovement?
    @Query("SELECT * FROM subcontratados ORDER BY nombreComercial")
    fun subcontractors(): Flow<List<SubcontratadoEntity>>
    @Query("SELECT * FROM proveedores ORDER BY nombreEmpresa")
    fun suppliers(): Flow<List<ProveedorEntity>>
    @Query("SELECT * FROM materiales ORDER BY nombreMaterial")
    fun materials(): Flow<List<MaterialEntity>>
    @Query("SELECT * FROM home_worker_meta")
    fun workerMeta(): Flow<List<HomeWorkerMeta>>
    @Query("SELECT * FROM home_assignments")
    fun assignments(): Flow<List<HomeAssignment>>
    @Query("SELECT * FROM home_obligations ORDER BY dueDate, id")
    fun obligations(): Flow<List<HomeObligation>>
    @Query("SELECT * FROM home_tasks ORDER BY dueDate, id")
    fun tasks(): Flow<List<HomeTask>>
    @Query("SELECT * FROM home_shifts ORDER BY startDate, startTime, id")
    fun shifts(): Flow<List<HomeShift>>
    @Query("SELECT * FROM home_weekly_times ORDER BY scheduleKind, dayOfWeek, startTime, id")
    fun weeklyTimes(): Flow<List<HomeWeeklyTime>>
    @Insert suspend fun insertSubcontractor(value: SubcontratadoEntity): Long
    suspend fun addSubcontractor(value: SubcontratadoEntity): Long = insertSubcontractor(value.withCloudId())
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putSyncedSubcontractor(value: SubcontratadoEntity)
    @Query("DELETE FROM subcontratados WHERE id = :id") suspend fun removeSyncedSubcontractor(id: Long)
    @Update suspend fun updateSubcontractor(value: SubcontratadoEntity)
    @Transaction suspend fun updateSubcontractorFromEdit(base: SubcontratadoEntity, edited: SubcontratadoEntity, overwrite: Boolean = false) {
        val latest = subcontractorOnce(base.id) ?: throw IllegalStateException("El subcontratado ya no existe")
        val merged = mergeSubcontractorEdit(base, edited, latest, overwrite)
        if (merged.conflicts.isNotEmpty() && !overwrite) throw ConcurrentRecordEditException(merged.conflicts)
        updateSubcontractor(merged.value)
    }
    @Insert suspend fun insertSupplier(value: ProveedorEntity): Long
    suspend fun addSupplier(value: ProveedorEntity): Long = insertSupplier(value.withCloudId())
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putSyncedSupplier(value: ProveedorEntity)
    @Query("DELETE FROM proveedores WHERE id = :id") suspend fun removeSyncedSupplier(id: Long)
    @Update suspend fun updateSupplier(value: ProveedorEntity)
    @Transaction suspend fun updateSupplierFromEdit(base: ProveedorEntity, edited: ProveedorEntity, overwrite: Boolean = false) {
        val latest = supplierOnce(base.id) ?: throw IllegalStateException("El proveedor ya no existe")
        val merged = mergeSupplierEdit(base, edited, latest, overwrite)
        if (merged.conflicts.isNotEmpty() && !overwrite) throw ConcurrentRecordEditException(merged.conflicts)
        updateSupplier(merged.value)
    }
    @Insert suspend fun insertMaterial(value: MaterialEntity): Long
    suspend fun addMaterial(value: MaterialEntity): Long = insertMaterial(value.withCloudId())
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putSyncedMaterial(value: MaterialEntity)
    @Query("DELETE FROM materiales WHERE id = :id") suspend fun removeSyncedMaterial(id: Long)
    @Update suspend fun updateMaterial(value: MaterialEntity)
    @Transaction suspend fun updateMaterialFromEdit(base: MaterialEntity, edited: MaterialEntity, overwrite: Boolean = false) {
        val latest = materialOnce(base.id) ?: throw IllegalStateException("El material ya no existe")
        val merged = mergeMaterialEdit(base, edited, latest, overwrite)
        if (merged.conflicts.isNotEmpty() && !overwrite) throw ConcurrentRecordEditException(merged.conflicts)
        updateMaterial(merged.value)
    }
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun setWorkerMeta(value: HomeWorkerMeta)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putSyncedWorkerMeta(value: HomeWorkerMeta)
    @Query("SELECT * FROM home_worker_meta WHERE workerKind = :kind AND workerId = :workerId")
    suspend fun workerZonesOnce(kind: String, workerId: Long): List<HomeWorkerMeta>
    @Transaction suspend fun addWorkerZone(meta: HomeWorkerMeta): HomeWorkerMeta {
        val name = meta.workZone.trim().replace(Regex("\\s+"), " ")
        require(name.isNotEmpty()) { "Indica el nombre de la zona laboral." }
        val normalized = meta.copy(workZone = name)
        val existing = workerZonesOnce(meta.workerKind, meta.workerId)
            .firstOrNull { canonicalWorkZoneName(it.workZone) == canonicalWorkZoneName(name) }
        if (existing != null) return existing
        setWorkerMeta(normalized)
        return normalized
    }
    @Query("SELECT * FROM home_worker_meta WHERE workerKind = :kind AND workerId = :workerId AND workZone = :zone")
    suspend fun workerZoneOnce(kind: String, workerId: Long, zone: String): HomeWorkerMeta?
    @Query("DELETE FROM home_worker_meta WHERE workerKind = :kind AND workerId = :workerId AND workZone = :zone")
    suspend fun deleteWorkerZoneRow(kind: String, workerId: Long, zone: String)
    @Query("DELETE FROM home_worker_meta WHERE workerKind = :kind AND workerId = :workerId AND workZone = :zone")
    suspend fun removeSyncedWorkerZone(kind: String, workerId: Long, zone: String)
    @Transaction suspend fun deleteWorkerZone(kind: String, workerId: Long, zone: String) {
        workerZoneOnce(kind, workerId, zone)?.let { queueLocalDeletion("workerMeta", homeSyncIdentity(kind, workerId.toString(), zone), it) }
        deleteWorkerZoneRow(kind, workerId, zone)
    }
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun assign(value: HomeAssignment)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putSyncedAssignment(value: HomeAssignment)
    @Query("SELECT * FROM home_assignments WHERE workerKind = :kind AND workerId = :workerId AND projectId = :projectId")
    suspend fun assignmentOnce(kind: String, workerId: Long, projectId: Long): HomeAssignment?
    @Query("DELETE FROM home_assignments WHERE workerKind = :kind AND workerId = :workerId AND projectId = :projectId")
    suspend fun deleteAssignmentRow(kind: String, workerId: Long, projectId: Long)
    @Query("DELETE FROM home_assignments WHERE workerKind = :kind AND workerId = :workerId AND projectId = :projectId")
    suspend fun removeSyncedAssignment(kind: String, workerId: Long, projectId: Long)
    @Transaction suspend fun unassign(kind: String, workerId: Long, projectId: Long) {
        assignmentOnce(kind, workerId, projectId)?.let { queueLocalDeletion("assignment", homeSyncIdentity(kind, workerId.toString(), projectId.toString()), it) }
        deleteAssignmentRow(kind, workerId, projectId)
    }
    @Insert suspend fun insertObligation(value: HomeObligation): Long
    suspend fun addObligation(value: HomeObligation): Long = insertObligation(value.withCloudId())
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putSyncedObligation(value: HomeObligation)
    @Query("DELETE FROM home_obligations WHERE id = :id") suspend fun removeSyncedObligation(id: Long)
    @Insert suspend fun insertTask(value: HomeTask): Long
    suspend fun addTask(value: HomeTask): Long = insertTask(value.withCloudId())
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putSyncedTask(value: HomeTask)
    @Query("DELETE FROM home_tasks WHERE id = :id") suspend fun removeSyncedTask(id: Long)
    @Insert suspend fun insertShift(value: HomeShift): Long
    suspend fun addShift(value: HomeShift): Long = insertShift(value.withCloudId())
    @Transaction suspend fun saveShiftBatch(values: List<HomeShift>) {
        require(values.isNotEmpty())
        val existing = shifts().first()
        require(values.none { com.example.gestorempresa.ui.home.findShiftConflicts(it, existing).isNotEmpty() }) {
            "Hay horarios que se solapan. Revisa las asignaciones antes de guardar."
        }
        values.forEach { addShift(it) }
    }
    @Transaction suspend fun saveShiftExceptions(values: List<HomeShift>) {
        require(values.isNotEmpty())
        val existing = shifts().first()
        require(values.none { value -> existing.any { it.exceptionKind.isNotBlank() && it.exceptionKind != "PLANTILLA" &&
            it.workerKind == value.workerKind && it.workerId == value.workerId && it.startDate == value.startDate } })
        values.forEach { addShift(it) }
    }
    @Transaction suspend fun updateShiftException(base: HomeShift, value: HomeShift) {
        val current = shiftOnce(base.id) ?: throw ConcurrentRecordEditException(listOf("excepción eliminada"))
        if (current != base) throw ConcurrentRecordEditException(listOf("excepción"))
        require(shifts().first().none { it.id != value.id && it.exceptionKind.isNotBlank() && it.exceptionKind != "PLANTILLA" &&
            it.workerKind == value.workerKind && it.workerId == value.workerId && it.startDate == value.startDate })
        updateShift(value)
    }
    @Transaction suspend fun replaceShiftTemplate(name: String, values: List<HomeShift>) {
        require(name.isNotBlank() && values.isNotEmpty())
        shifts().first().filter { it.exceptionKind == "PLANTILLA" && it.templateName == name }
            .forEach { deleteShift(it.id) }
        values.forEach { addShift(it) }
    }
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putSyncedShift(value: HomeShift)
    @Update suspend fun updateShift(value: HomeShift)
    @Transaction suspend fun updateShiftChecked(base: HomeShift, value: HomeShift) {
        val current = shiftOnce(base.id) ?: throw ConcurrentRecordEditException(listOf("turno eliminado"))
        if (current != base) throw ConcurrentRecordEditException(listOf("turno"))
        require(com.example.gestorempresa.ui.home.findShiftConflicts(value, shifts().first()).isEmpty()) {
            "El turno se solapa con otro horario del trabajador."
        }
        updateShift(value)
    }
    @Query("SELECT * FROM home_shifts WHERE id = :id") suspend fun shiftOnce(id: Long): HomeShift?
    @Query("DELETE FROM home_shifts WHERE id = :id") suspend fun deleteShiftRow(id: Long)
    @Transaction suspend fun deleteShift(id: Long) {
        shiftOnce(id)?.let { queueLocalDeletion("shift", id.toString(), it) }
        deleteShiftRow(id)
    }
    @Query("DELETE FROM home_shifts WHERE id = :id") suspend fun removeSyncedShift(id: Long)
    @Insert suspend fun insertWeeklyTime(value: HomeWeeklyTime): Long
    suspend fun addWeeklyTime(value: HomeWeeklyTime): Long = insertWeeklyTime(value.withCloudId())
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putSyncedWeeklyTime(value: HomeWeeklyTime)
    @Update suspend fun updateWeeklyTime(value: HomeWeeklyTime)
    @Query("SELECT * FROM home_weekly_times WHERE id = :id") suspend fun weeklyTimeOnce(id: Long): HomeWeeklyTime?
    @Transaction suspend fun saveWeeklyTimeDays(existingId: Long?, template: HomeWeeklyTime, dayOfWeeks: List<Int>) {
        val days = dayOfWeeks.distinct().sorted()
        require(days.isNotEmpty() && days.all { it in 1..7 }) { "Selecciona al menos un día válido." }
        val existing = existingId?.let { weeklyTimeOnce(it) ?: throw IllegalStateException("El horario ya no está disponible.") }
        val other = weeklyTimes().first()
        require(days.none { day -> other.any { it.id != existingId && it.scheduleKind == template.scheduleKind &&
            it.workerKind == template.workerKind && it.workerId == template.workerId && it.projectId == template.projectId &&
            it.dayOfWeek == day && it.startTime == template.startTime && it.endTime == template.endTime } }) {
            "Ya existe ese tramo semanal."
        }
        if (existing == null) {
            days.forEach { day -> addWeeklyTime(template.copy(id = 0, dayOfWeek = day)) }
        } else {
            // Una edición conserva el ID original para un día y crea IDs únicos para los demás.
            updateWeeklyTime(template.copy(id = existing.id, dayOfWeek = days.first()))
            days.drop(1).forEach { day -> addWeeklyTime(template.copy(id = 0, dayOfWeek = day)) }
        }
    }
    @Query("DELETE FROM home_weekly_times WHERE id = :id") suspend fun deleteWeeklyTimeRow(id: Long)
    @Transaction suspend fun deleteWeeklyTime(id: Long) {
        weeklyTimeOnce(id)?.let { queueLocalDeletion("weeklyTime", id.toString(), it) }
        deleteWeeklyTimeRow(id)
    }
    @Query("DELETE FROM home_weekly_times WHERE id = :id") suspend fun removeSyncedWeeklyTime(id: Long)
    @Query("DELETE FROM home_weekly_times WHERE scheduleKind = 'HABITUAL' AND workerKind = :kind AND workerId = :id") suspend fun deleteWorkerWeeklyTimes(kind: String, id: Long)
    @Query("DELETE FROM home_weekly_times WHERE scheduleKind = 'APERTURA' AND projectId = :id") suspend fun deleteProjectWeeklyTimes(id: Long)
    @Query("SELECT * FROM empleados WHERE id = :id") fun employee(id: Long): Flow<EmpleadoEntity?>
    @Query("SELECT * FROM empleados WHERE id = :id") suspend fun employeeOnce(id: Long): EmpleadoEntity?
    @Query("SELECT * FROM subcontratados WHERE id = :id") fun subcontractor(id: Long): Flow<SubcontratadoEntity?>
    @Query("SELECT * FROM subcontratados WHERE id = :id") suspend fun subcontractorOnce(id: Long): SubcontratadoEntity?
    @Query("SELECT * FROM unidades_trabajo WHERE id = :id") fun project(id: Long): Flow<UnidadTrabajoEntity?>
    @Query("SELECT * FROM unidades_trabajo WHERE id = :id") suspend fun projectOnce(id: Long): UnidadTrabajoEntity?
    @Query("SELECT * FROM proveedores WHERE id = :id") fun supplier(id: Long): Flow<ProveedorEntity?>
    @Query("SELECT * FROM proveedores WHERE id = :id") suspend fun supplierOnce(id: Long): ProveedorEntity?
    @Query("SELECT * FROM quick_registration_imports WHERE submissionId = :submissionId LIMIT 1")
    suspend fun quickImport(submissionId: String): QuickRegistrationImportEntity?
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertQuickImport(value: QuickRegistrationImportEntity)
    @Query("SELECT * FROM materiales WHERE id = :id") fun material(id: Long): Flow<MaterialEntity?>
    @Query("SELECT * FROM materiales WHERE id = :id") suspend fun materialOnce(id: Long): MaterialEntity?
    @Query("UPDATE empleados SET activo = :active WHERE id = :id")
    suspend fun setEmployeeActive(id: Long, active: Boolean)
    @Query("UPDATE subcontratados SET activo = :active WHERE id = :id")
    suspend fun setSubcontractorActive(id: Long, active: Boolean)
    @Query("UPDATE unidades_trabajo SET estado = :status WHERE id = :id")
    suspend fun setProjectStatus(id: Long, status: String)
    @Query("UPDATE home_tasks SET completed = :completed WHERE id = :id")
    suspend fun setTaskCompleted(id: Long, completed: Boolean)
    @Query("UPDATE home_obligations SET resolved = :resolved WHERE id = :id")
    suspend fun setObligationResolved(id: Long, resolved: Boolean)

    @Query("DELETE FROM empleados WHERE id = :id") suspend fun deleteEmployee(id: Long)
    @Query("DELETE FROM registros_horas WHERE empleadoId = :id") suspend fun deleteEmployeeHours(id: Long)
    @Query("DELETE FROM home_worker_meta WHERE workerKind = 'EMPLEADO' AND workerId = :id") suspend fun deleteEmployeeMeta(id: Long)
    @Query("DELETE FROM home_assignments WHERE workerKind = 'EMPLEADO' AND workerId = :id") suspend fun deleteEmployeeAssignments(id: Long)
    @Query("DELETE FROM home_obligations WHERE workerKind = 'EMPLEADO' AND workerId = :id") suspend fun deleteEmployeeObligations(id: Long)
    @Transaction suspend fun deleteEmployeeAndHistory(id: Long) {
        employeeOnce(id)?.let { queueLocalDeletion("employee", id.toString(), it) }
        hours().first().filter { it.empleadoId == id }.forEach { queueLocalDeletion("hours", it.id.toString(), it) }
        workerMeta().first().filter { it.workerKind == "EMPLEADO" && it.workerId == id }.forEach { queueLocalDeletion("workerMeta", homeSyncIdentity(it.workerKind, it.workerId.toString(), it.workZone), it) }
        assignments().first().filter { it.workerKind == "EMPLEADO" && it.workerId == id }.forEach { queueLocalDeletion("assignment", homeSyncIdentity(it.workerKind, it.workerId.toString(), it.projectId.toString()), it) }
        obligations().first().filter { it.workerKind == "EMPLEADO" && it.workerId == id }.forEach { queueLocalDeletion("obligation", it.id.toString(), it) }
        shifts().first().filter { it.workerKind == "EMPLEADO" && it.workerId == id }.forEach { queueLocalDeletion("shift", it.id.toString(), it) }
        weeklyTimes().first().filter { it.workerKind == "EMPLEADO" && it.workerId == id }.forEach { queueLocalDeletion("weeklyTime", it.id.toString(), it) }
        zoneLocations().first().filter { it.workerKind == "EMPLEADO" && it.workerId == id }.forEach { queueLocalDeletion("zoneLocation", homeSyncIdentity(it.workerKind, it.workerId.toString(), it.workZone), it) }
        deleteEmployeeHours(id); deleteEmployeeMeta(id); deleteEmployeeAssignments(id); deleteEmployeeObligations(id); deleteWorkerShifts("EMPLEADO", id); deleteWorkerWeeklyTimes("EMPLEADO", id)
        deleteAttachmentsOf("EMPLEADO", id); deleteZoneLocationsOf("EMPLEADO", id); deleteEmployee(id)
    }

    @Query("DELETE FROM subcontratados WHERE id = :id") suspend fun deleteSubcontractor(id: Long)
    @Query("DELETE FROM registros_horas WHERE subcontratadoId = :id") suspend fun deleteSubcontractorHours(id: Long)
    @Query("DELETE FROM home_worker_meta WHERE workerKind = 'SUBCONTRATADO' AND workerId = :id") suspend fun deleteSubcontractorMeta(id: Long)
    @Query("DELETE FROM home_assignments WHERE workerKind = 'SUBCONTRATADO' AND workerId = :id") suspend fun deleteSubcontractorAssignments(id: Long)
    @Query("DELETE FROM home_obligations WHERE workerKind = 'SUBCONTRATADO' AND workerId = :id") suspend fun deleteSubcontractorObligations(id: Long)
    @Transaction suspend fun deleteSubcontractorAndHistory(id: Long) {
        subcontractorOnce(id)?.let { queueLocalDeletion("subcontractor", id.toString(), it) }
        hours().first().filter { it.subcontratadoId == id }.forEach { queueLocalDeletion("hours", it.id.toString(), it) }
        workerMeta().first().filter { it.workerKind == "SUBCONTRATADO" && it.workerId == id }.forEach { queueLocalDeletion("workerMeta", homeSyncIdentity(it.workerKind, it.workerId.toString(), it.workZone), it) }
        assignments().first().filter { it.workerKind == "SUBCONTRATADO" && it.workerId == id }.forEach { queueLocalDeletion("assignment", homeSyncIdentity(it.workerKind, it.workerId.toString(), it.projectId.toString()), it) }
        obligations().first().filter { it.workerKind == "SUBCONTRATADO" && it.workerId == id }.forEach { queueLocalDeletion("obligation", it.id.toString(), it) }
        shifts().first().filter { it.workerKind == "SUBCONTRATADO" && it.workerId == id }.forEach { queueLocalDeletion("shift", it.id.toString(), it) }
        weeklyTimes().first().filter { it.workerKind == "SUBCONTRATADO" && it.workerId == id }.forEach { queueLocalDeletion("weeklyTime", it.id.toString(), it) }
        zoneLocations().first().filter { it.workerKind == "SUBCONTRATADO" && it.workerId == id }.forEach { queueLocalDeletion("zoneLocation", homeSyncIdentity(it.workerKind, it.workerId.toString(), it.workZone), it) }
        deleteSubcontractorHours(id); deleteSubcontractorMeta(id); deleteSubcontractorAssignments(id); deleteSubcontractorObligations(id); deleteWorkerShifts("SUBCONTRATADO", id); deleteWorkerWeeklyTimes("SUBCONTRATADO", id)
        deleteAttachmentsOf("SUBCONTRATADO", id); deleteZoneLocationsOf("SUBCONTRATADO", id); deleteSubcontractor(id)
    }

    @Query("DELETE FROM materiales WHERE proveedorId = :id") suspend fun deleteSupplierMaterials(id: Long)
    @Query("DELETE FROM proveedores WHERE id = :id") suspend fun deleteSupplier(id: Long)
    @Query("DELETE FROM consumos_materiales WHERE materialId IN (SELECT id FROM materiales WHERE proveedorId = :id)")
    suspend fun deleteSupplierMaterialUses(id: Long)
    @Query("DELETE FROM home_attachments WHERE ownerKind = 'MATERIAL' AND ownerId IN (SELECT id FROM materiales WHERE proveedorId = :id)")
    suspend fun deleteSupplierMaterialAttachments(id: Long)
    @Transaction suspend fun deleteSupplierAndMaterials(id: Long) {
        supplierOnce(id)?.let { queueLocalDeletion("supplier", id.toString(), it) }
        val removedMaterials = materials().first().filter { it.proveedorId == id }
        removedMaterials.forEach { queueLocalDeletion("material", it.id.toString(), it) }
        val removedMaterialIds = removedMaterials.map { it.id }.toSet()
        materialUses().first().filter { it.materialId in removedMaterialIds }.forEach { queueLocalDeletion("materialUse", it.id.toString(), it) }
        deleteSupplierMaterialUses(id); deleteSupplierMaterialAttachments(id); deleteSupplierMaterials(id)
        deleteAttachmentsOf("PROVEEDOR", id); deleteSupplier(id)
    }
    @Query("DELETE FROM materiales WHERE id = :id") suspend fun deleteMaterialOnly(id: Long)
    @Query("DELETE FROM consumos_materiales WHERE materialId = :id") suspend fun deleteMaterialUsesOf(id: Long)
    @Transaction suspend fun deleteMaterial(id: Long) {
        materialOnce(id)?.let { queueLocalDeletion("material", id.toString(), it) }
        materialUses().first().filter { it.materialId == id }.forEach { queueLocalDeletion("materialUse", it.id.toString(), it) }
        deleteMaterialUsesOf(id); deleteAttachmentsOf("MATERIAL", id); deleteMaterialOnly(id)
    }

    @Query("DELETE FROM registros_horas WHERE unidadTrabajoId = :id") suspend fun deleteProjectHours(id: Long)
    @Query("DELETE FROM movimientos WHERE projectId = :id") suspend fun deleteProjectMovements(id: Long)
    @Query("DELETE FROM home_assignments WHERE projectId = :id") suspend fun deleteProjectAssignments(id: Long)
    @Query("DELETE FROM home_tasks WHERE projectId = :id") suspend fun deleteProjectTasks(id: Long)
    @Query("DELETE FROM home_shifts WHERE projectId = :id") suspend fun deleteProjectShifts(id: Long)
    @Query("DELETE FROM home_shifts WHERE workerKind = :kind AND workerId = :id") suspend fun deleteWorkerShifts(kind: String, id: Long)
    @Query("DELETE FROM consumos_materiales WHERE unidadTrabajoId = :id") suspend fun deleteProjectMaterialUses(id: Long)
    @Query("DELETE FROM unidades_trabajo WHERE id = :id") suspend fun deleteProject(id: Long)
    @Transaction suspend fun deleteProjectAndHistory(id: Long) {
        projectOnce(id)?.let { queueLocalDeletion("project", id.toString(), it) }
        hours().first().filter { it.unidadTrabajoId == id }.forEach { queueLocalDeletion("hours", it.id.toString(), it) }
        movements().first().filter { it.projectId == id }.forEach { queueLocalDeletion("movement", it.id.toString(), it) }
        projectBudgetOnce(id)?.let { queueLocalDeletion("projectBudget", id.toString(), it) }
        assignments().first().filter { it.projectId == id }.forEach { queueLocalDeletion("assignment", homeSyncIdentity(it.workerKind, it.workerId.toString(), it.projectId.toString()), it) }
        tasks().first().filter { it.projectId == id }.forEach { queueLocalDeletion("task", it.id.toString(), it) }
        shifts().first().filter { it.projectId == id }.forEach { queueLocalDeletion("shift", it.id.toString(), it) }
        weeklyTimes().first().filter { it.scheduleKind == "APERTURA" && it.projectId == id }.forEach { queueLocalDeletion("weeklyTime", it.id.toString(), it) }
        materialUses().first().filter { it.unidadTrabajoId == id }.forEach { queueLocalDeletion("materialUse", it.id.toString(), it) }
        deleteProjectHours(id); deleteProjectMovements(id); deleteProjectBudget(id); deleteProjectAssignments(id); deleteProjectTasks(id); deleteProjectShifts(id); deleteProjectWeeklyTimes(id)
        deleteProjectMaterialUses(id); deleteAttachmentsOf("PROYECTO", id); deleteProject(id)
    }

    // --- Funciones avanzadas (miembro 5): fotos, documentos, ubicación y consumo de materiales ---
    @Query("SELECT * FROM home_attachments ORDER BY createdAt DESC, id DESC") fun attachments(): Flow<List<HomeAttachment>>
    @Query("SELECT * FROM home_attachments WHERE id = :id LIMIT 1") suspend fun attachmentOnce(id: Long): HomeAttachment?
    @Insert suspend fun insertAttachment(value: HomeAttachment): Long
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putSyncedAttachment(value: HomeAttachment)
    suspend fun addAttachment(value: HomeAttachment): Long = insertAttachment(value.withCloudId())
    @Transaction suspend fun addProjectPhoto(value: HomeAttachment, cover: Boolean): Long {
        if (cover) clearProjectCover(value.ownerId)
        return addAttachment(value.copy(category = if (cover) "PORTADA" else "FOTO"))
    }
    @Query("DELETE FROM home_attachments WHERE id = :id") suspend fun deleteAttachment(id: Long)
    @Query("DELETE FROM home_attachments WHERE id = :id") suspend fun removeSyncedAttachment(id: Long)
    @Query("UPDATE home_attachments SET path = :path, mimeType = :mimeType, name = :name, remotePath = '' WHERE id = :id")
    suspend fun updateAttachmentFile(id: Long, path: String, mimeType: String, name: String)
    @Query("UPDATE home_attachments SET remotePath = :remotePath WHERE id = :id")
    suspend fun updateAttachmentRemotePath(id: Long, remotePath: String)
    @Query("UPDATE home_attachments SET name = :name, description = :description, category = :category WHERE id = :id")
    suspend fun updateAttachmentDetails(id: Long, name: String, description: String, category: String)
    @Query("UPDATE home_attachments SET category = 'FOTO' WHERE ownerKind = 'PROYECTO' AND ownerId = :projectId AND type = 'FOTO' AND category = 'PORTADA'")
    suspend fun clearProjectCover(projectId: Long)
    @Query("UPDATE home_attachments SET category = 'PORTADA' WHERE id = :photoId AND ownerKind = 'PROYECTO' AND ownerId = :projectId AND type = 'FOTO'")
    suspend fun markProjectCover(projectId: Long, photoId: Long)
    @Query("SELECT id FROM home_attachments WHERE ownerKind = 'PROYECTO' AND ownerId = :projectId AND type = 'FOTO' AND category = 'PORTADA' LIMIT 1")
    suspend fun projectCoverId(projectId: Long): Long?
    @Query("SELECT id FROM home_attachments WHERE ownerKind = 'PROYECTO' AND ownerId = :projectId AND type = 'FOTO' ORDER BY createdAt, id LIMIT 1")
    suspend fun firstProjectPhotoId(projectId: Long): Long?
    @Transaction suspend fun deleteProjectPhoto(projectId: Long, photoId: Long) {
        deleteAttachment(photoId)
        if (projectCoverId(projectId) == null) firstProjectPhotoId(projectId)?.let { markProjectCover(projectId, it) }
    }
    @Transaction suspend fun setProjectCover(projectId: Long, photoId: Long) {
        clearProjectCover(projectId)
        markProjectCover(projectId, photoId)
    }
    @Transaction suspend fun updateProjectPhotoDetails(projectId: Long, photoId: Long, name: String, description: String, category: String) {
        if (category == "PORTADA") {
            clearProjectCover(projectId)
            updateAttachmentDetails(photoId, name, description, "PORTADA")
        } else {
            updateAttachmentDetails(photoId, name, description, category)
            if (projectCoverId(projectId) == null) firstProjectPhotoId(projectId)?.let { markProjectCover(projectId, it) }
        }
    }
    @Transaction suspend fun removeProjectCover(projectId: Long) { clearProjectCover(projectId) }
    @Query("DELETE FROM home_attachments WHERE ownerKind = :kind AND ownerId = :id") suspend fun deleteAttachmentsOf(kind: String, id: Long)
    @Query("SELECT * FROM consumos_materiales ORDER BY fecha DESC, id DESC") fun materialUses(): Flow<List<ConsumoMaterialEntity>>
    @Insert suspend fun insertMaterialUse(value: ConsumoMaterialEntity): Long
    suspend fun addMaterialUse(value: ConsumoMaterialEntity): Long = insertMaterialUse(value.withCloudId())
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putSyncedMaterialUse(value: ConsumoMaterialEntity)
    @Query("SELECT * FROM consumos_materiales WHERE id = :id") suspend fun materialUseOnce(id: Long): ConsumoMaterialEntity?
    @Query("DELETE FROM consumos_materiales WHERE id = :id") suspend fun deleteMaterialUseRow(id: Long)
    @Transaction suspend fun deleteMaterialUse(id: Long) {
        materialUseOnce(id)?.let { queueLocalDeletion("materialUse", id.toString(), it) }
        deleteMaterialUseRow(id)
    }
    @Query("DELETE FROM consumos_materiales WHERE id = :id") suspend fun removeSyncedMaterialUse(id: Long)
    @Query("UPDATE empleados SET fotoUrl = :path WHERE id = :id") suspend fun setEmployeePhoto(id: Long, path: String?)
    @Query("UPDATE subcontratados SET fotoUrl = :path WHERE id = :id") suspend fun setSubcontractorPhoto(id: Long, path: String?)
    @Query("UPDATE unidades_trabajo SET latitud = :latitude, longitud = :longitude WHERE id = :id")
    suspend fun setProjectLocation(id: Long, latitude: Double?, longitude: Double?)
    @Query("SELECT * FROM home_zone_locations") fun zoneLocations(): Flow<List<HomeZoneLocation>>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun setZoneLocation(value: HomeZoneLocation)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putSyncedZoneLocation(value: HomeZoneLocation)
    @Query("SELECT * FROM home_zone_locations WHERE workerKind = :kind AND workerId = :workerId AND workZone = :zone")
    suspend fun zoneLocationOnce(kind: String, workerId: Long, zone: String): HomeZoneLocation?
    @Query("DELETE FROM home_zone_locations WHERE workerKind = :kind AND workerId = :workerId AND workZone = :zone")
    suspend fun deleteZoneLocationRow(kind: String, workerId: Long, zone: String)
    @Query("DELETE FROM home_zone_locations WHERE workerKind = :kind AND workerId = :workerId AND workZone = :zone")
    suspend fun removeSyncedZoneLocation(kind: String, workerId: Long, zone: String)
    @Transaction suspend fun deleteZoneLocation(kind: String, workerId: Long, zone: String) {
        zoneLocationOnce(kind, workerId, zone)?.let { queueLocalDeletion("zoneLocation", homeSyncIdentity(kind, workerId.toString(), zone), it) }
        deleteZoneLocationRow(kind, workerId, zone)
    }
    @Query("DELETE FROM home_zone_locations WHERE workerKind = :kind AND workerId = :workerId")
    suspend fun deleteZoneLocationsOf(kind: String, workerId: Long)
    /** Añade (o actualiza) una zona laboral con su ubicación en una sola operación. */
    @Transaction suspend fun saveWorkZone(meta: HomeWorkerMeta, location: HomeZoneLocation?) {
        val canonical = addWorkerZone(meta)
        if (location != null) setZoneLocation(location.copy(workZone = canonical.workZone))
    }
    @Transaction suspend fun removeWorkZone(kind: String, workerId: Long, zone: String) {
        deleteWorkerZone(kind, workerId, zone); deleteZoneLocation(kind, workerId, zone)
    }
    @Query("UPDATE unidades_trabajo SET direccionUbicacion = :address, latitud = :latitude, longitud = :longitude WHERE id = :id")
    suspend fun setProjectAddressAndLocation(id: Long, address: String, latitude: Double, longitude: Double)
}

private fun cloudRecordId(): Long = (UUID.randomUUID().mostSignificantBits and Long.MAX_VALUE).coerceAtLeast(1L)
private fun EmpleadoEntity.withCloudId() = if (id > 0) this else copy(id = cloudRecordId())
private fun UnidadTrabajoEntity.withCloudId() = if (id > 0) this else copy(id = cloudRecordId())
private fun RegistroHorasEntity.withCloudId() = if (id > 0) this else copy(id = cloudRecordId())
private fun HomeMovement.withCloudId() = if (id > 0) this else copy(id = cloudRecordId())
private fun SubcontratadoEntity.withCloudId() = if (id > 0) this else copy(id = cloudRecordId())
private fun ProveedorEntity.withCloudId() = if (id > 0) this else copy(id = cloudRecordId())
private fun MaterialEntity.withCloudId() = if (id > 0) this else copy(id = cloudRecordId())
private fun HomeObligation.withCloudId() = if (id > 0) this else copy(id = cloudRecordId())
private fun HomeTask.withCloudId() = if (id > 0) this else copy(id = cloudRecordId())
private fun HomeEvent.withCloudId() = if (id > 0) this else copy(id = cloudRecordId())
private fun HomeShift.withCloudId() = if (id > 0) this else copy(id = cloudRecordId())
private fun HomeWeeklyTime.withCloudId() = if (id > 0) this else copy(id = cloudRecordId())
private fun HomeAttachment.withCloudId() = if (id > 0) this else copy(id = cloudRecordId())
private fun ConsumoMaterialEntity.withCloudId() = if (id > 0) this else copy(id = cloudRecordId())

private val SYNC_DELETION_JSON = Json { encodeDefaults = true; explicitNulls = false }
private suspend inline fun <reified T> HomeDao.queueLocalDeletion(kind: String, identity: String, value: T) {
    val payload = when (value) {
        is EmpleadoEntity -> SYNC_DELETION_JSON.encodeToString(employeeForCloudSync(value))
        is SubcontratadoEntity -> SYNC_DELETION_JSON.encodeToString(subcontractorForCloudSync(value))
        else -> SYNC_DELETION_JSON.encodeToString(value)
    }
    enqueueSyncDeletion(HomeSyncDeletionEntity(
        documentId = homeSyncDocumentId(kind, identity),
        kind = kind,
        identity = identity,
        payload = payload,
        hash = homeSyncPayloadHash(payload)
    ))
}

/** Almacén del módulo 2 por empresa; no modifica las tablas de autenticación.
 * No importa registros del almacén anterior porque carecen de empresa propietaria.
 * Coordinar este contrato con los demás módulos antes de su integración de datos.
 */
    @Database(entities = [EmpleadoEntity::class, UnidadTrabajoEntity::class,
    RegistroHorasEntity::class, HomeMovement::class, SubcontratadoEntity::class, ProveedorEntity::class,
    MaterialEntity::class, HomeWorkerMeta::class, HomeAssignment::class, HomeObligation::class,
    HomeTask::class, HomeEvent::class, HomeAttachment::class, ConsumoMaterialEntity::class, HomeZoneLocation::class, HomeShift::class, HomeWeeklyTime::class, HomeProjectBudget::class, QuickRegistrationImportEntity::class, HomeSyncDeletionEntity::class], version = 18, exportSchema = true,
    // 3 → 4 solo crea las tablas de adjuntos y de consumo de materiales (funciones avanzadas).
    // 5 → 6 crea la tabla de ubicaciones de las zonas laborales.
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 3, to = 4), AutoMigration(from = 5, to = 6)])
abstract class HomeDatabase : RoomDatabase() {
    abstract fun homeDao(): HomeDao
    companion object {
        private val instances = mutableMapOf<Long, HomeDatabase>()
        @Synchronized fun forCompany(context: Context, companyId: Long): HomeDatabase {
            require(companyId > 0)
            return instances.getOrPut(companyId) {
                val databaseName = "home_empresa_$companyId.db"
                // Room/SQLite may receive a Context whose databases/ directory has not been
                // created yet (notably on a fresh install and in Robolectric). Create only the
                // parent directory; never remove or replace an existing company database.
                context.applicationContext.getDatabasePath(databaseName).parentFile?.let { directory ->
                    if (!directory.exists()) directory.mkdirs()
                }
                Room.databaseBuilder(context.applicationContext, HomeDatabase::class.java,
                    databaseName).addMigrations(HOME_MIGRATION_2_3, HOME_MIGRATION_4_5, HOME_MIGRATION_6_7, HOME_MIGRATION_7_8,
                        HOME_MIGRATION_8_9, HOME_MIGRATION_9_10, HOME_MIGRATION_10_11, HOME_MIGRATION_11_12, HOME_MIGRATION_12_13, HOME_MIGRATION_13_14, HOME_MIGRATION_14_15, HOME_MIGRATION_15_16, HOME_MIGRATION_16_17, HOME_MIGRATION_17_18).build()
            }
        }
    }
}

private val HOME_MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE empleados ADD COLUMN numeroSeguridadSocial TEXT NOT NULL DEFAULT ''")
        db.execSQL("UPDATE empleados SET tipoEmpleado = 'COMPLETO' WHERE tipoEmpleado = 'FIJO'")
    }
}

private val HOME_MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE movimientos ADD COLUMN category TEXT NOT NULL DEFAULT 'OTRO'")
        db.execSQL("CREATE TABLE IF NOT EXISTS home_worker_meta_new (workerKind TEXT NOT NULL, workerId INTEGER NOT NULL, workZone TEXT NOT NULL, PRIMARY KEY(workerKind, workerId, workZone))")
        db.execSQL("INSERT OR IGNORE INTO home_worker_meta_new(workerKind, workerId, workZone) SELECT workerKind, workerId, workZone FROM home_worker_meta")
        db.execSQL("DROP TABLE home_worker_meta")
        db.execSQL("ALTER TABLE home_worker_meta_new RENAME TO home_worker_meta")
    }
}

private val HOME_MIGRATION_6_7 = object : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS home_shifts (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, workerKind TEXT NOT NULL, workerId INTEGER NOT NULL, projectId INTEGER NOT NULL, startDate TEXT NOT NULL, endDate TEXT NOT NULL, weekdays TEXT NOT NULL, startTime TEXT NOT NULL, endTime TEXT NOT NULL)")
    }
}

private val HOME_MIGRATION_7_8 = object : Migration(7, 8) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS home_weekly_times (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, scheduleKind TEXT NOT NULL, workerKind TEXT NOT NULL, workerId INTEGER NOT NULL, projectId INTEGER NOT NULL, dayOfWeek INTEGER NOT NULL, startTime TEXT NOT NULL, endTime TEXT NOT NULL)")
    }
}

private val HOME_MIGRATION_8_9 = object : Migration(8, 9) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS home_project_budgets (projectId INTEGER NOT NULL PRIMARY KEY, amountCents INTEGER NOT NULL, notes TEXT NOT NULL)")
    }
}

private val HOME_MIGRATION_9_10 = object : Migration(9, 10) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE movimientos ADD COLUMN periodType TEXT NOT NULL DEFAULT 'OPERACION'")
        db.execSQL("ALTER TABLE movimientos ADD COLUMN periodStart TEXT")
        db.execSQL("ALTER TABLE movimientos ADD COLUMN periodEnd TEXT")
        db.execSQL("ALTER TABLE movimientos ADD COLUMN notes TEXT NOT NULL DEFAULT ''")
    }
}

private val HOME_MIGRATION_10_11 = object : Migration(10, 11) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE home_attachments ADD COLUMN description TEXT NOT NULL DEFAULT ''")
        // Conserva como portada la primera foto que las versiones anteriores ya mostraban en listados.
        db.execSQL("UPDATE home_attachments SET category = 'PORTADA' WHERE id IN (SELECT MIN(id) FROM home_attachments WHERE ownerKind = 'PROYECTO' AND type = 'FOTO' GROUP BY ownerId)")
    }
}

private val HOME_MIGRATION_11_12 = object : Migration(11, 12) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE home_attachments ADD COLUMN remotePath TEXT NOT NULL DEFAULT ''")
    }
}

private val HOME_MIGRATION_12_13 = object : Migration(12, 13) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS quick_registration_imports (submissionId TEXT NOT NULL PRIMARY KEY, category TEXT NOT NULL, localRecordId INTEGER NOT NULL, importedAtMillis INTEGER NOT NULL)")
    }
}

private val HOME_MIGRATION_13_14 = object : Migration(13, 14) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS home_sync_deletions (documentId TEXT NOT NULL PRIMARY KEY, kind TEXT NOT NULL, identity TEXT NOT NULL, payload TEXT NOT NULL, hash TEXT NOT NULL, createdAtMillis INTEGER NOT NULL)")
    }
}

private val HOME_MIGRATION_14_15 = object : Migration(14, 15) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE movimientos ADD COLUMN paymentStatus TEXT NOT NULL DEFAULT 'SIN_INDICAR'")
        db.execSQL("ALTER TABLE movimientos ADD COLUMN supplierId INTEGER")
        db.execSQL("ALTER TABLE movimientos ADD COLUMN subcontractorId INTEGER")
    }
}

private val HOME_MIGRATION_15_16 = object : Migration(15, 16) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE movimientos ADD COLUMN materialUseId INTEGER")
        db.execSQL("ALTER TABLE movimientos ADD COLUMN workHoursId INTEGER")
    }
}

private val HOME_MIGRATION_16_17 = object : Migration(16, 17) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE movimientos ADD COLUMN collectionsJson TEXT NOT NULL DEFAULT '[]'")
        db.execSQL("ALTER TABLE home_shifts ADD COLUMN templateName TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE home_shifts ADD COLUMN exceptionKind TEXT NOT NULL DEFAULT ''")
    }
}

internal val HOME_MIGRATION_17_18 = object : Migration(17, 18) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS `home_events` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `title` TEXT NOT NULL, `date` TEXT NOT NULL, `startTime` TEXT NOT NULL, `endTime` TEXT NOT NULL, `allDay` INTEGER NOT NULL, `notes` TEXT NOT NULL, `projectId` INTEGER, `workerKind` TEXT NOT NULL, `workerId` INTEGER)")
    }
}
