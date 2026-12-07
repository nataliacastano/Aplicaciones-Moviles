package com.example.gestorempresa.data.local

import android.content.Context
import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.gestorempresa.data.local.entities.*
import java.util.UUID
import kotlinx.serialization.Serializable
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "movimientos")
@Serializable
data class HomeMovement(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val projectId: Long,
    val concept: String,
    val amountCents: Long,
    val income: Boolean,
    val date: String,
    @ColumnInfo(defaultValue = "'OTRO'") val category: String = "OTRO"
)

@Dao
interface HomeDao {
    @Query("SELECT * FROM empleados ORDER BY nombre, apellidos")
    fun employees(): Flow<List<EmpleadoEntity>>
    @Query("SELECT * FROM unidades_trabajo ORDER BY titulo")
    fun projects(): Flow<List<UnidadTrabajoEntity>>
    @Query("SELECT * FROM registros_horas ORDER BY fecha DESC, id DESC")
    fun hours(): Flow<List<RegistroHorasEntity>>
    @Query("SELECT * FROM movimientos ORDER BY date DESC, id DESC")
    fun movements(): Flow<List<HomeMovement>>
    @Insert suspend fun insertEmployee(value: EmpleadoEntity): Long
    suspend fun addEmployee(value: EmpleadoEntity): Long = insertEmployee(value.withCloudId())
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putSyncedEmployee(value: EmpleadoEntity)
    @Query("DELETE FROM empleados WHERE id = :id") suspend fun removeSyncedEmployee(id: Long)
    @Update suspend fun updateEmployee(value: EmpleadoEntity)
    @Insert suspend fun insertProject(value: UnidadTrabajoEntity): Long
    suspend fun addProject(value: UnidadTrabajoEntity): Long = insertProject(value.withCloudId())
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putSyncedProject(value: UnidadTrabajoEntity)
    @Query("DELETE FROM unidades_trabajo WHERE id = :id") suspend fun removeSyncedProject(id: Long)
    @Update suspend fun updateProject(value: UnidadTrabajoEntity)
    @Insert suspend fun insertHours(value: RegistroHorasEntity): Long
    suspend fun addHours(value: RegistroHorasEntity): Long = insertHours(value.withCloudId())
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putSyncedHours(value: RegistroHorasEntity)
    @Query("DELETE FROM registros_horas WHERE id = :id") suspend fun removeSyncedHours(id: Long)
    @Insert suspend fun insertMovement(value: HomeMovement): Long
    suspend fun addMovement(value: HomeMovement): Long = insertMovement(value.withCloudId())
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putSyncedMovement(value: HomeMovement)
    @Query("DELETE FROM movimientos WHERE id = :id") suspend fun removeSyncedMovement(id: Long)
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
    @Insert suspend fun insertSubcontractor(value: SubcontratadoEntity): Long
    suspend fun addSubcontractor(value: SubcontratadoEntity): Long = insertSubcontractor(value.withCloudId())
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putSyncedSubcontractor(value: SubcontratadoEntity)
    @Query("DELETE FROM subcontratados WHERE id = :id") suspend fun removeSyncedSubcontractor(id: Long)
    @Update suspend fun updateSubcontractor(value: SubcontratadoEntity)
    @Insert suspend fun insertSupplier(value: ProveedorEntity): Long
    suspend fun addSupplier(value: ProveedorEntity): Long = insertSupplier(value.withCloudId())
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putSyncedSupplier(value: ProveedorEntity)
    @Query("DELETE FROM proveedores WHERE id = :id") suspend fun removeSyncedSupplier(id: Long)
    @Update suspend fun updateSupplier(value: ProveedorEntity)
    @Insert suspend fun insertMaterial(value: MaterialEntity): Long
    suspend fun addMaterial(value: MaterialEntity): Long = insertMaterial(value.withCloudId())
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putSyncedMaterial(value: MaterialEntity)
    @Query("DELETE FROM materiales WHERE id = :id") suspend fun removeSyncedMaterial(id: Long)
    @Update suspend fun updateMaterial(value: MaterialEntity)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun setWorkerMeta(value: HomeWorkerMeta)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putSyncedWorkerMeta(value: HomeWorkerMeta)
    @Query("DELETE FROM home_worker_meta WHERE workerKind = :kind AND workerId = :workerId AND workZone = :zone")
    suspend fun deleteWorkerZone(kind: String, workerId: Long, zone: String)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun assign(value: HomeAssignment)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putSyncedAssignment(value: HomeAssignment)
    @Query("DELETE FROM home_assignments WHERE workerKind = :kind AND workerId = :workerId AND projectId = :projectId")
    suspend fun unassign(kind: String, workerId: Long, projectId: Long)
    @Insert suspend fun insertObligation(value: HomeObligation): Long
    suspend fun addObligation(value: HomeObligation): Long = insertObligation(value.withCloudId())
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putSyncedObligation(value: HomeObligation)
    @Query("DELETE FROM home_obligations WHERE id = :id") suspend fun removeSyncedObligation(id: Long)
    @Insert suspend fun insertTask(value: HomeTask): Long
    suspend fun addTask(value: HomeTask): Long = insertTask(value.withCloudId())
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putSyncedTask(value: HomeTask)
    @Query("DELETE FROM home_tasks WHERE id = :id") suspend fun removeSyncedTask(id: Long)
    @Query("SELECT * FROM empleados WHERE id = :id") fun employee(id: Long): Flow<EmpleadoEntity?>
    @Query("SELECT * FROM empleados WHERE id = :id") suspend fun employeeOnce(id: Long): EmpleadoEntity?
    @Query("SELECT * FROM subcontratados WHERE id = :id") fun subcontractor(id: Long): Flow<SubcontratadoEntity?>
    @Query("SELECT * FROM subcontratados WHERE id = :id") suspend fun subcontractorOnce(id: Long): SubcontratadoEntity?
    @Query("SELECT * FROM unidades_trabajo WHERE id = :id") fun project(id: Long): Flow<UnidadTrabajoEntity?>
    @Query("SELECT * FROM proveedores WHERE id = :id") fun supplier(id: Long): Flow<ProveedorEntity?>
    @Query("SELECT * FROM materiales WHERE id = :id") fun material(id: Long): Flow<MaterialEntity?>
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
        deleteEmployeeHours(id); deleteEmployeeMeta(id); deleteEmployeeAssignments(id); deleteEmployeeObligations(id)
        deleteAttachmentsOf("EMPLEADO", id); deleteZoneLocationsOf("EMPLEADO", id); deleteEmployee(id)
    }

    @Query("DELETE FROM subcontratados WHERE id = :id") suspend fun deleteSubcontractor(id: Long)
    @Query("DELETE FROM registros_horas WHERE subcontratadoId = :id") suspend fun deleteSubcontractorHours(id: Long)
    @Query("DELETE FROM home_worker_meta WHERE workerKind = 'SUBCONTRATADO' AND workerId = :id") suspend fun deleteSubcontractorMeta(id: Long)
    @Query("DELETE FROM home_assignments WHERE workerKind = 'SUBCONTRATADO' AND workerId = :id") suspend fun deleteSubcontractorAssignments(id: Long)
    @Query("DELETE FROM home_obligations WHERE workerKind = 'SUBCONTRATADO' AND workerId = :id") suspend fun deleteSubcontractorObligations(id: Long)
    @Transaction suspend fun deleteSubcontractorAndHistory(id: Long) {
        deleteSubcontractorHours(id); deleteSubcontractorMeta(id); deleteSubcontractorAssignments(id); deleteSubcontractorObligations(id)
        deleteAttachmentsOf("SUBCONTRATADO", id); deleteZoneLocationsOf("SUBCONTRATADO", id); deleteSubcontractor(id)
    }

    @Query("DELETE FROM materiales WHERE proveedorId = :id") suspend fun deleteSupplierMaterials(id: Long)
    @Query("DELETE FROM proveedores WHERE id = :id") suspend fun deleteSupplier(id: Long)
    @Query("DELETE FROM consumos_materiales WHERE materialId IN (SELECT id FROM materiales WHERE proveedorId = :id)")
    suspend fun deleteSupplierMaterialUses(id: Long)
    @Query("DELETE FROM home_attachments WHERE ownerKind = 'MATERIAL' AND ownerId IN (SELECT id FROM materiales WHERE proveedorId = :id)")
    suspend fun deleteSupplierMaterialAttachments(id: Long)
    @Transaction suspend fun deleteSupplierAndMaterials(id: Long) {
        deleteSupplierMaterialUses(id); deleteSupplierMaterialAttachments(id); deleteSupplierMaterials(id)
        deleteAttachmentsOf("PROVEEDOR", id); deleteSupplier(id)
    }
    @Query("DELETE FROM materiales WHERE id = :id") suspend fun deleteMaterialOnly(id: Long)
    @Query("DELETE FROM consumos_materiales WHERE materialId = :id") suspend fun deleteMaterialUsesOf(id: Long)
    @Transaction suspend fun deleteMaterial(id: Long) { deleteMaterialUsesOf(id); deleteAttachmentsOf("MATERIAL", id); deleteMaterialOnly(id) }

    @Query("DELETE FROM registros_horas WHERE unidadTrabajoId = :id") suspend fun deleteProjectHours(id: Long)
    @Query("DELETE FROM movimientos WHERE projectId = :id") suspend fun deleteProjectMovements(id: Long)
    @Query("DELETE FROM home_assignments WHERE projectId = :id") suspend fun deleteProjectAssignments(id: Long)
    @Query("DELETE FROM home_tasks WHERE projectId = :id") suspend fun deleteProjectTasks(id: Long)
    @Query("DELETE FROM consumos_materiales WHERE unidadTrabajoId = :id") suspend fun deleteProjectMaterialUses(id: Long)
    @Query("DELETE FROM unidades_trabajo WHERE id = :id") suspend fun deleteProject(id: Long)
    @Transaction suspend fun deleteProjectAndHistory(id: Long) {
        deleteProjectHours(id); deleteProjectMovements(id); deleteProjectAssignments(id); deleteProjectTasks(id)
        deleteProjectMaterialUses(id); deleteAttachmentsOf("PROYECTO", id); deleteProject(id)
    }

    // --- Funciones avanzadas (miembro 5): fotos, documentos, ubicación y consumo de materiales ---
    @Query("SELECT * FROM home_attachments ORDER BY createdAt DESC, id DESC") fun attachments(): Flow<List<HomeAttachment>>
    @Insert suspend fun insertAttachment(value: HomeAttachment): Long
    suspend fun addAttachment(value: HomeAttachment): Long = insertAttachment(value.withCloudId())
    @Query("DELETE FROM home_attachments WHERE id = :id") suspend fun deleteAttachment(id: Long)
    @Query("UPDATE home_attachments SET path = :path, mimeType = :mimeType WHERE id = :id")
    suspend fun updateAttachmentFile(id: Long, path: String, mimeType: String)
    @Query("DELETE FROM home_attachments WHERE ownerKind = :kind AND ownerId = :id") suspend fun deleteAttachmentsOf(kind: String, id: Long)
    @Query("SELECT * FROM consumos_materiales ORDER BY fecha DESC, id DESC") fun materialUses(): Flow<List<ConsumoMaterialEntity>>
    @Insert suspend fun insertMaterialUse(value: ConsumoMaterialEntity): Long
    suspend fun addMaterialUse(value: ConsumoMaterialEntity): Long = insertMaterialUse(value.withCloudId())
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putSyncedMaterialUse(value: ConsumoMaterialEntity)
    @Query("DELETE FROM consumos_materiales WHERE id = :id") suspend fun deleteMaterialUse(id: Long)
    @Query("DELETE FROM consumos_materiales WHERE id = :id") suspend fun removeSyncedMaterialUse(id: Long)
    @Query("UPDATE empleados SET fotoUrl = :path WHERE id = :id") suspend fun setEmployeePhoto(id: Long, path: String?)
    @Query("UPDATE subcontratados SET fotoUrl = :path WHERE id = :id") suspend fun setSubcontractorPhoto(id: Long, path: String?)
    @Query("UPDATE unidades_trabajo SET latitud = :latitude, longitud = :longitude WHERE id = :id")
    suspend fun setProjectLocation(id: Long, latitude: Double?, longitude: Double?)
    @Query("SELECT * FROM home_zone_locations") fun zoneLocations(): Flow<List<HomeZoneLocation>>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun setZoneLocation(value: HomeZoneLocation)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putSyncedZoneLocation(value: HomeZoneLocation)
    @Query("DELETE FROM home_zone_locations WHERE workerKind = :kind AND workerId = :workerId AND workZone = :zone")
    suspend fun deleteZoneLocation(kind: String, workerId: Long, zone: String)
    @Query("DELETE FROM home_zone_locations WHERE workerKind = :kind AND workerId = :workerId")
    suspend fun deleteZoneLocationsOf(kind: String, workerId: Long)
    /** Añade (o actualiza) una zona laboral con su ubicación en una sola operación. */
    @Transaction suspend fun saveWorkZone(meta: HomeWorkerMeta, location: HomeZoneLocation?) {
        setWorkerMeta(meta)
        if (location != null) setZoneLocation(location) else deleteZoneLocation(meta.workerKind, meta.workerId, meta.workZone)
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
private fun HomeAttachment.withCloudId() = if (id > 0) this else copy(id = cloudRecordId())
private fun ConsumoMaterialEntity.withCloudId() = if (id > 0) this else copy(id = cloudRecordId())

/** Almacén del módulo 2 por empresa; no modifica las tablas de autenticación.
 * No importa registros del almacén anterior porque carecen de empresa propietaria.
 * Coordinar este contrato con los demás módulos antes de su integración de datos.
 */
@Database(entities = [EmpleadoEntity::class, UnidadTrabajoEntity::class,
    RegistroHorasEntity::class, HomeMovement::class, SubcontratadoEntity::class, ProveedorEntity::class,
    MaterialEntity::class, HomeWorkerMeta::class, HomeAssignment::class, HomeObligation::class,
    HomeTask::class, HomeAttachment::class, ConsumoMaterialEntity::class, HomeZoneLocation::class], version = 6, exportSchema = true,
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
                Room.databaseBuilder(context.applicationContext, HomeDatabase::class.java,
                    "home_empresa_$companyId.db").addMigrations(HOME_MIGRATION_2_3, HOME_MIGRATION_4_5).build()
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
