package com.example.gestorempresa.ui.home

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.gestorempresa.data.local.*
import com.example.gestorempresa.data.local.entities.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode
import org.json.JSONObject

// Exported Room schemas store indexes separately from CREATE TABLE. Recreate both
// when building an old database, just as a database originally created by Room does.
private fun createSchemaTable(db: android.database.sqlite.SQLiteDatabase, table: JSONObject) {
    val name = table.getString("tableName")
    fun expand(sql: String) = sql.replace("${'$'}{TABLE_NAME}", name)
    db.execSQL(expand(table.getString("createSql")))
    val indices = table.optJSONArray("indices") ?: return
    for (i in 0 until indices.length()) db.execSQL(expand(indices.getJSONObject(i).getString("createSql")))
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class HomeDatabaseTest {
    @Test fun eventTitleIsRequiredForCreateAndEditWithoutChangingExistingRows() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dao = HomeDatabase.forCompany(context, 900131L).homeDao()
        assertEquals("Introduce el título del evento", eventTitleError(""))
        assertEquals("Introduce el título del evento", eventTitleError("   "))
        for (title in listOf("", "   ")) {
            try { dao.saveEvent(HomeEvent(title = title, date = "2027-01-12")); fail("Se aceptó un título vacío") }
            catch (_: IllegalArgumentException) { }
        }
        dao.saveEvent(HomeEvent(title = "Reunión con cliente TEST", date = "2027-01-12"))
        val saved = dao.events().first().single()
        try { dao.saveEvent(saved.copy(title = " ")); fail("Se aceptó una edición vacía") }
        catch (_: IllegalArgumentException) { }
        assertEquals("Reunión con cliente TEST", dao.events().first().single().title)
    }
    @Test fun migratesSeventeenToEighteenPreservingExistingRecordsAndEvents() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "home_empresa_900130.db"
        val schema = javaClass.classLoader!!.getResourceAsStream("com.example.gestorempresa.data.local.HomeDatabase/17.json")!!
            .bufferedReader().use { JSONObject(it.readText()).getJSONObject("database") }
        context.getDatabasePath(name).parentFile?.mkdirs()
        context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { db ->
            val tables = schema.getJSONArray("entities")
            for (i in 0 until tables.length()) createSchemaTable(db, tables.getJSONObject(i))
            val setup = schema.getJSONArray("setupQueries")
            for (i in 0 until setup.length()) db.execSQL(setup.getString(i))
            db.execSQL("INSERT INTO movimientos (id,projectId,concept,amountCents,income,date) VALUES (10,20,'Histórico',12345,0,'2026-12-01')")
            db.version = 17
        }
        val dao = HomeDatabase.forCompany(context, 900130L).homeDao()
        assertEquals(12345L, dao.movements().first().single().amountCents)
        assertTrue(dao.events().first().isEmpty())
        dao.saveEvent(HomeEvent(title = "Reunión", date = "2027-01-12"))
        assertEquals("Reunión", dao.events().first().single().title)
    }
    @Test fun migratesSixteenToSeventeenWithoutInventingCollections() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "home_empresa_900129.db"
        val schema = javaClass.classLoader!!.getResourceAsStream("com.example.gestorempresa.data.local.HomeDatabase/16.json")!!
            .bufferedReader().use { JSONObject(it.readText()).getJSONObject("database") }
        context.getDatabasePath(name).parentFile?.mkdirs()
        context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { db ->
            val tables = schema.getJSONArray("entities")
            for (i in 0 until tables.length()) createSchemaTable(db, tables.getJSONObject(i))
            val setup = schema.getJSONArray("setupQueries")
            for (i in 0 until setup.length()) db.execSQL(setup.getString(i))
            db.execSQL("INSERT INTO movimientos (id,projectId,concept,amountCents,income,date) VALUES (10,20,'Histórico',12345,1,'2026-12-01')")
            db.execSQL("INSERT INTO home_shifts (id,workerKind,workerId,projectId,startDate,endDate,weekdays,startTime,endTime) VALUES (11,'EMPLEADO',1,20,'2026-12-01','2026-12-31','1','08:00','15:00')")
            db.version = 16
        }
        val dao = HomeDatabase.forCompany(context, 900129L).homeDao()
        val movement = dao.movements().first().single()
        assertEquals(12345L, movement.amountCents)
        assertEquals("SIN_INDICAR", movement.paymentStatus)
        assertEquals(0L, movement.collectedCents)
        assertEquals("", dao.shifts().first().single().templateName)
    }
    @Test fun migratesFifteenToSixteenPreservingMovements() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "home_empresa_900127.db"
        val schema = javaClass.classLoader!!.getResourceAsStream("com.example.gestorempresa.data.local.HomeDatabase/15.json")!!
            .bufferedReader().use { JSONObject(it.readText()).getJSONObject("database") }
        context.getDatabasePath(name).parentFile?.mkdirs()
        context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { db ->
            val tables = schema.getJSONArray("entities")
            for (i in 0 until tables.length()) {
                val table = tables.getJSONObject(i)
                createSchemaTable(db, table)
            }
            val setup = schema.getJSONArray("setupQueries")
            for (i in 0 until setup.length()) db.execSQL(setup.getString(i))
            db.execSQL("INSERT INTO movimientos (id,projectId,concept,amountCents,income,date) VALUES (10,20,'Pintura',15000,0,'2026-12-01')")
            db.version = 15
        }
        val movement = HomeDatabase.forCompany(context, 900127L).homeDao().movements().first().single()
        assertEquals(15000L, movement.amountCents)
        assertEquals("Pintura", movement.concept)
        assertNull(movement.materialUseId)
        assertNull(movement.workHoursId)
    }

    @Test fun migratesFourteenToFifteenPreservingMovements() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val schema = javaClass.classLoader!!.getResourceAsStream("com.example.gestorempresa.data.local.HomeDatabase/14.json")!!
            .bufferedReader().use { JSONObject(it.readText()).getJSONObject("database") }
        val name = "home_empresa_900126.db"
        context.getDatabasePath(name).parentFile?.mkdirs()
        context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { db ->
            val tables = schema.getJSONArray("entities")
            for (i in 0 until tables.length()) {
                val table = tables.getJSONObject(i)
                createSchemaTable(db, table)
            }
            val setup = schema.getJSONArray("setupQueries")
            for (i in 0 until setup.length()) db.execSQL(setup.getString(i))
            db.execSQL("INSERT INTO movimientos (id,projectId,concept,amountCents,income,date,category,periodType,notes) VALUES (10,20,'Gasto anterior',60000,0,'2026-12-01','MATERIALES','OPERACION','original')")
            db.version = 14
        }
        val dao = HomeDatabase.forCompany(context, 900126L).homeDao()
        val movement = dao.movements().first().single()
        assertEquals(60000L, movement.amountCents)
        assertEquals("original", movement.notes)
        assertEquals("SIN_INDICAR", movement.paymentStatus)
        assertNull(movement.supplierId)
        assertNull(movement.subcontractorId)
    }
    @Test fun projectBudgetAndClientPersistAndEditTogether() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dao = HomeDatabase.forCompany(context, 900128L).homeDao()
        val draft = UnidadTrabajoEntity(titulo = "Servicio de prueba", tipo = "SERVICIO",
            clienteNombre = "Cliente inicial", direccionUbicacion = "Murcia", fechaInicio = "2026-12-01")
        val id = dao.addProjectWithBudget(draft, 1_000_000)
        val original = dao.projectOnce(id)!!
        val budget = dao.projectBudgetOnce(id)!!
        assertEquals(1_000_000L, budget.amountCents)
        dao.updateProjectWithBudget(original, original.copy(clienteNombre = "Cliente editado"),
            budget, budget.copy(amountCents = 1_200_050))
        assertEquals("Cliente editado", dao.projectOnce(id)!!.clienteNombre)
        assertEquals(1_200_050L, dao.projectBudgetOnce(id)!!.amountCents)
        assertTrue(dao.movements().first().isEmpty())
    }
    @Test fun migratesSchemaThirteenToFourteenWithoutLosingExistingBusinessRecords() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val companyId = 900024L
        val databaseName = "home_empresa_$companyId.db"
        val schema = javaClass.classLoader!!.getResourceAsStream("com.example.gestorempresa.data.local.HomeDatabase/13.json")!!
            .bufferedReader().use { JSONObject(it.readText()).getJSONObject("database") }
        context.getDatabasePath(databaseName).parentFile?.mkdirs()
        context.openOrCreateDatabase(databaseName, Context.MODE_PRIVATE, null).use { old ->
            val tables = schema.getJSONArray("entities")
            for (i in 0 until tables.length()) {
                val table = tables.getJSONObject(i)
                createSchemaTable(old, table)
            }
            val setup = schema.getJSONArray("setupQueries")
            for (i in 0 until setup.length()) old.execSQL(setup.getString(i))
            old.execSQL("INSERT INTO empleados (id,nombre,apellidos,dni,telefono,email,oficio,tipoEmpleado,salarioBase,lugarResidencia,direccionPersonal,fotoUrl,activo,numeroSeguridadSocial) VALUES (710,'Migrado','Empleado','','','','Pintora','COMPLETO',18.5,'Murcia','Calle prueba',NULL,1,'')")
            old.execSQL("INSERT INTO unidades_trabajo (id,titulo,tipo,clienteNombre,direccionUbicacion,latitud,longitud,estado,fechaInicio,fechaFin) VALUES (720,'Migrado proyecto','PROYECTO','','Murcia',NULL,NULL,'ACTIVO','2026-12-01',NULL)")
            old.execSQL("INSERT INTO movimientos (id,projectId,concept,amountCents,income,date,category,periodType,periodStart,periodEnd,notes) VALUES (730,720,'Ingreso de prueba',25000,1,'2026-12-02','VENTAS','OPERACION',NULL,NULL,'conservar')")
            old.execSQL("INSERT INTO registros_horas (id,unidadTrabajoId,empleadoId,subcontratadoId,fecha,horasTrabajadas,costeHoraAplicado) VALUES (740,720,710,NULL,'2026-12-02',7.5,18.5)")
            old.execSQL("INSERT INTO proveedores (id,nombreEmpresa,cif,telefono,email,personaContacto) VALUES (750,'Proveedor migrado','','','','')")
            old.execSQL("INSERT INTO materiales (id,proveedorId,nombreMaterial,unidadMedida,precioUnitario) VALUES (760,750,'Material migrado','kg',3.25)")
            old.execSQL("INSERT INTO home_project_budgets (projectId,amountCents,notes) VALUES (720,88000,'presupuesto')")
            old.execSQL("INSERT INTO quick_registration_imports (submissionId,category,localRecordId,importedAtMillis) VALUES ('submission-migration-test','SERVICES',720,1000)")
            old.version = 13
        }

        val dao = HomeDatabase.forCompany(context, companyId).homeDao()
        assertEquals("Migrado Empleado", dao.employees().first().single().let { "${it.nombre} ${it.apellidos}" })
        assertEquals("Migrado proyecto", dao.projects().first().single().titulo)
        assertEquals("Ingreso de prueba", dao.movements().first().single().concept)
        assertEquals(25000L, dao.movements().first().single().amountCents)
        assertEquals(7.5, dao.hours().first().single().horasTrabajadas, 0.001)
        assertEquals("Proveedor migrado", dao.suppliers().first().single().nombreEmpresa)
        assertEquals("Material migrado", dao.materials().first().single().nombreMaterial)
        assertEquals(88000L, dao.projectBudgets().first().single().amountCents)
        assertEquals("submission-migration-test", dao.quickImport("submission-migration-test")?.submissionId)
        assertTrue(dao.pendingSyncDeletions().isEmpty())
    }

    @Test fun migratesSchemaFourteenWithHistoricalBusinessRecords() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val companyId = 900125L
        val databaseName = "home_empresa_$companyId.db"
        val schema = javaClass.classLoader!!.getResourceAsStream("com.example.gestorempresa.data.local.HomeDatabase/14.json")!!
            .bufferedReader().use { JSONObject(it.readText()).getJSONObject("database") }
        context.getDatabasePath(databaseName).parentFile?.mkdirs()
        context.openOrCreateDatabase(databaseName, Context.MODE_PRIVATE, null).use { old ->
            val tables = schema.getJSONArray("entities")
            for (i in 0 until tables.length()) {
                val table = tables.getJSONObject(i)
                createSchemaTable(old, table)
            }
            val setup = schema.getJSONArray("setupQueries")
            for (i in 0 until setup.length()) old.execSQL(setup.getString(i))
            old.execSQL("INSERT INTO empleados (id,nombre,apellidos,dni,telefono,email,oficio,tipoEmpleado,salarioBase,lugarResidencia,direccionPersonal,fotoUrl,activo,numeroSeguridadSocial) VALUES (710,'Migrado','Empleado','','','','Pintora','COMPLETO',18.5,'Murcia','Calle prueba',NULL,1,'')")
            old.execSQL("INSERT INTO unidades_trabajo (id,titulo,tipo,clienteNombre,direccionUbicacion,latitud,longitud,estado,fechaInicio,fechaFin) VALUES (720,'Migrado proyecto','PROYECTO','','Murcia',NULL,NULL,'ACTIVO','2026-12-01',NULL)")
            old.execSQL("INSERT INTO movimientos (id,projectId,concept,amountCents,income,date,category,periodType,periodStart,periodEnd,notes) VALUES (730,720,'Ingreso de prueba',25000,1,'2026-12-02','VENTAS','OPERACION',NULL,NULL,'conservar')")
            old.execSQL("INSERT INTO registros_horas (id,unidadTrabajoId,empleadoId,subcontratadoId,fecha,horasTrabajadas,costeHoraAplicado) VALUES (740,720,710,NULL,'2026-12-02',7.5,18.5)")
            old.execSQL("INSERT INTO proveedores (id,nombreEmpresa,cif,telefono,email,personaContacto) VALUES (750,'Proveedor migrado','','','','')")
            old.execSQL("INSERT INTO materiales (id,proveedorId,nombreMaterial,unidadMedida,precioUnitario) VALUES (760,750,'Material migrado','kg',3.25)")
            old.execSQL("INSERT INTO home_project_budgets (projectId,amountCents,notes) VALUES (720,88000,'presupuesto')")
            old.execSQL("INSERT INTO quick_registration_imports (submissionId,category,localRecordId,importedAtMillis) VALUES ('submission-migration-test','SERVICES',720,1000)")
            old.execSQL("INSERT INTO movimientos (id,projectId,concept,amountCents,income,date,category) VALUES (731,720,'Gasto histórico',15000,0,'2026-12-02','MATERIALES')")
            old.execSQL("INSERT INTO subcontratados (id,nombreComercial,personaContacto,cifDni,telefono,email,oficio,tarifaHoraPorDefecto,activo) VALUES (770,'Equipo prueba','','','','','Oficio',20,1)")
            old.execSQL("INSERT INTO home_shifts (id,workerKind,workerId,projectId,startDate,endDate,weekdays,startTime,endTime) VALUES (780,'EMPLEADO',710,720,'2026-12-02','2026-12-02','','08:00','15:00')")
            old.execSQL("INSERT INTO home_attachments (id,ownerKind,ownerId,type,category,name,path,mimeType,createdAt) VALUES (790,'PROYECTO',720,'DOCUMENTO','OTRO','prueba.pdf','/test/prueba.pdf','application/pdf','2026-12-02')")
            old.version = 14
        }

        val dao = HomeDatabase.forCompany(context, companyId).homeDao()
        assertEquals("Migrado Empleado", dao.employees().first().single().let { "${it.nombre} ${it.apellidos}" })
        assertEquals("Migrado proyecto", dao.projects().first().single().titulo)
        assertEquals("Ingreso de prueba", dao.movements().first().first { it.id == 730L }.concept)
        assertEquals(25000L, dao.movements().first().first { it.id == 730L }.amountCents)
        assertEquals(7.5, dao.hours().first().single().horasTrabajadas, 0.001)
        assertEquals("Proveedor migrado", dao.suppliers().first().single().nombreEmpresa)
        assertEquals("Material migrado", dao.materials().first().single().nombreMaterial)
        assertEquals(88000L, dao.projectBudgets().first().single().amountCents)
        assertEquals("submission-migration-test", dao.quickImport("submission-migration-test")?.submissionId)
        assertEquals(15000L, dao.movements().first().first { it.id == 731L }.amountCents)
        assertEquals("SIN_INDICAR", dao.movements().first().first { it.id == 731L }.paymentStatus)
        assertEquals("Equipo prueba", dao.subcontractors().first().single().nombreComercial)
        assertEquals(780L, dao.shifts().first().single().id)
        assertEquals("/test/prueba.pdf", dao.attachments().first().single().path)
        assertTrue(dao.pendingSyncDeletions().isEmpty())
    }

    @Test fun migratesVersionOneWithoutLosingEmployees() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val schema = javaClass.classLoader!!.getResourceAsStream("com.example.gestorempresa.data.local.HomeDatabase/1.json")!!.bufferedReader().use { JSONObject(it.readText()).getJSONObject("database") }
        context.getDatabasePath("home_empresa_900003.db").parentFile?.mkdirs()
        context.openOrCreateDatabase("home_empresa_900003.db", Context.MODE_PRIVATE, null).use { old ->
            val tables = schema.getJSONArray("entities")
            for (i in 0 until tables.length()) {
                val table = tables.getJSONObject(i)
                createSchemaTable(old, table)
            }
            val queries = schema.getJSONArray("setupQueries")
            for (i in 0 until queries.length()) old.execSQL(queries.getString(i))
            old.execSQL("INSERT INTO empleados (id,nombre,apellidos,dni,telefono,email,oficio,tipoEmpleado,salarioBase,lugarResidencia,direccionPersonal,fotoUrl,activo) VALUES (41,'Conservado','Pérez','','','','Pintor','FIJO',0,'','',NULL,1)")
            old.execSQL("INSERT INTO unidades_trabajo (id,titulo,tipo,clienteNombre,direccionUbicacion,latitud,longitud,estado,fechaInicio,fechaFin) VALUES (42,'Proyecto conservado','SERVICIO','Cliente','Murcia',NULL,NULL,'ACTIVO','2026-10-24',NULL)")
            old.execSQL("INSERT INTO movimientos (id,projectId,concept,amountCents,income,date) VALUES (7,42,'Cobro conservado',10000,1,'2026-10-24')")
            old.execSQL("INSERT INTO registros_horas (id,unidadTrabajoId,empleadoId,subcontratadoId,fecha,horasTrabajadas,costeHoraAplicado) VALUES (8,42,41,NULL,'2026-10-24',8,10)")
            old.version = 1
        }
        val dao = HomeDatabase.forCompany(context, 900003).homeDao()
        assertEquals("Conservado", dao.employees().first().single().nombre)
        assertEquals("Proyecto conservado", dao.projects().first().single().titulo)
        assertEquals(10000L, dao.movements().first().single().amountCents)
        assertEquals(8.0, dao.hours().first().single().horasTrabajadas, 0.001)
        dao.addSubcontractor(SubcontratadoEntity(nombreComercial = "Externo", personaContacto = "Ana", cifDni = "", telefono = "", email = "", oficio = "Limpieza", tarifaHoraPorDefecto = 10.0))
        assertEquals("Externo", dao.subcontractors().first().single().nombreComercial)
    }
    @Test fun savesAllHomeRecordsAndSeparatesCompanies() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val first = HomeDatabase.forCompany(context, 900001).homeDao()
        val second = HomeDatabase.forCompany(context, 900002).homeDao()
        first.addEmployee(EmpleadoEntity(nombre = "Ana", apellidos = "Pérez", dni = "", telefono = "", email = "",
            oficio = "Limpieza", tipoEmpleado = "FIJO", salarioBase = 0.0, lugarResidencia = "", direccionPersonal = ""))
        first.addProject(UnidadTrabajoEntity(titulo = "Oficina", tipo = "SERVICIO", clienteNombre = "Cliente", direccionUbicacion = "Murcia", fechaInicio = "2026-10-24"))
        val employeeId = first.employees().first().single().id
        val projectId = first.projects().first().single().id
        first.addMovement(HomeMovement(projectId = projectId, concept = "Cobro", amountCents = 12000, income = true, date = "2026-10-24"))
        first.addHours(RegistroHorasEntity(unidadTrabajoId = projectId, empleadoId = employeeId, fecha = "2026-10-24", horasTrabajadas = 8.0, costeHoraAplicado = 10.0))
        assertEquals(12000L, first.movements().first().single().amountCents)
        assertEquals(employeeId, first.hours().first().single().empleadoId)
        assertTrue(second.employees().first().isEmpty())
        assertTrue(second.projects().first().isEmpty())
        assertTrue(second.movements().first().isEmpty())
        assertTrue(second.hours().first().isEmpty())
        first.addSupplier(ProveedorEntity(nombreEmpresa = "Proveedor", cif = "", telefono = "", email = "", personaContacto = ""))
        val supplierId = first.suppliers().first().single().id
        first.addMaterial(MaterialEntity(proveedorId = supplierId, nombreMaterial = "Cemento", unidadMedida = "saco", precioUnitario = 6.0))
        first.setWorkerMeta(HomeWorkerMeta("EMPLEADO", employeeId, "Palencia"))
        first.assign(HomeAssignment("EMPLEADO", employeeId, projectId))
        first.assign(HomeAssignment("EMPLEADO", employeeId, projectId))
        assertEquals(1, first.assignments().first().size)
        assertEquals("Palencia", first.workerMeta().first().single().workZone)
        first.setEmployeeActive(employeeId, false)
        assertFalse(first.employees().first().single().activo)
        first.addTask(HomeTask(title = "Pendiente", projectId = projectId, dueDate = "2026-10-24"))
        val taskId = first.tasks().first().single().id
        first.setTaskCompleted(taskId, true)
        assertTrue(first.tasks().first().single().completed)
        first.addObligation(HomeObligation(kind = "CURSO", title = "PRL", workerKind = "EMPLEADO", workerId = employeeId, dueDate = "2026-12-01"))
        val obligationId = first.obligations().first().single().id
        first.setObligationResolved(obligationId, true)
        assertTrue(first.obligations().first().single().resolved)
        assertTrue(second.materials().first().isEmpty())
        assertTrue(second.obligations().first().isEmpty())
        assertTrue(second.assignments().first().isEmpty())
        first.unassign("EMPLEADO", employeeId, projectId)
        assertTrue(first.assignments().first().isEmpty())
    }

    @Test fun employeeEditConflictDoesNotInsertPendingDocumentRows() = runBlocking {
        val dao = HomeDatabase.forCompany(ApplicationProvider.getApplicationContext(), 900027).homeDao()
        val id = dao.addEmployee(EmpleadoEntity(nombre = "Ana", apellidos = "Base", dni = "", telefono = "", email = "",
            oficio = "Limpieza", tipoEmpleado = "COMPLETO", salarioBase = 0.0, lugarResidencia = "", direccionPersonal = ""))
        val base = requireNotNull(dao.employeeOnce(id))
        dao.updateEmployee(base.copy(nombre = "Cambio en otro dispositivo"))

        try {
            dao.updateEmployeeWithAttachments(base, base.copy(nombre = "Edición antigua"), overwrite = false,
                attachments = listOf(HomeAttachment(ownerKind = "EMPLEADO", ownerId = id, type = "DOCUMENTO", category = "CONTRATO",
                    name = "contrato.pdf", path = "/private/contrato.pdf", mimeType = "application/pdf", createdAt = "2026-12-14")))
            fail("Se esperaba conflicto de edición")
        } catch (_: ConcurrentRecordEditException) { }

        assertEquals("Cambio en otro dispositivo", dao.employeeOnce(id)?.nombre)
        assertTrue(dao.attachments().first().isEmpty())
    }

    @Test fun editingWeeklyScheduleForSeveralDaysPreservesEverySelectedDay() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dao = HomeDatabase.forCompany(context, 900025).homeDao()
        val id = dao.addWeeklyTime(HomeWeeklyTime(
            scheduleKind = "HABITUAL", workerKind = "EMPLEADO", workerId = 25,
            dayOfWeek = 1, startTime = "09:00", endTime = "17:00"
        ))
        val original = requireNotNull(dao.weeklyTimeOnce(id))

        dao.saveWeeklyTimeDays(id, original, listOf(1, 2))

        val saved = dao.weeklyTimes().first()
        assertEquals(setOf(1, 2), saved.map { it.dayOfWeek }.toSet())
        assertEquals(2, saved.size)
        assertEquals(2, saved.map { it.id }.distinct().size)
    }

    @Test fun savesCompanyWideOpeningHoursWithoutAServiceOrProject() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dao = HomeDatabase.forCompany(context, 900026).homeDao()
        val template = HomeWeeklyTime(scheduleKind = "APERTURA", dayOfWeek = 1,
            startTime = "08:00", endTime = "20:00")

        dao.saveWeeklyTimeDays(null, template, listOf(1, 2))

        val saved = dao.weeklyTimes().first()
        assertEquals(setOf(1, 2), saved.map { it.dayOfWeek }.toSet())
        assertTrue(saved.all { it.scheduleKind == "APERTURA" && it.projectId == 0L })
    }

    @Test fun explicitLocalDeleteIsQueuedDurablyButCloudAppliedRemovalIsNotQueuedAgain() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val userDeleteDao = HomeDatabase.forCompany(context, 900021).homeDao()
        val id = userDeleteDao.addEmployee(EmpleadoEntity(
            nombre = "Baja", apellidos = "Intencional", dni = "", telefono = "", email = "",
            oficio = "Limpieza", tipoEmpleado = "COMPLETO", salarioBase = 0.0,
            lugarResidencia = "", direccionPersonal = "", fotoUrl = "/local/private-photo.jpg"
        ))

        userDeleteDao.deleteEmployeeAndHistory(id)
        userDeleteDao.deleteEmployeeAndHistory(id)

        val deletion = userDeleteDao.pendingSyncDeletions().single()
        assertEquals("employee", deletion.kind)
        assertEquals(id.toString(), deletion.identity)
        assertTrue(deletion.payload.contains("Intencional"))
        assertFalse(deletion.payload.contains("private-photo.jpg"))
        assertTrue(userDeleteDao.employees().first().none { it.id == id })

        val cloudAppliedDao = HomeDatabase.forCompany(context, 900022).homeDao()
        val cloudId = cloudAppliedDao.addEmployee(EmpleadoEntity(
            nombre = "Eliminado", apellidos = "En nube", dni = "", telefono = "", email = "",
            oficio = "Limpieza", tipoEmpleado = "COMPLETO", salarioBase = 0.0,
            lugarResidencia = "", direccionPersonal = ""
        ))
        cloudAppliedDao.removeSyncedEmployee(cloudId)
        assertTrue(cloudAppliedDao.pendingSyncDeletions().isEmpty())
    }

    @Test fun createsGloballyDistinctIdsForRecordsAddedOnDifferentDevices() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dao = HomeDatabase.forCompany(context, 900020).homeDao()
        val first = dao.addEmployee(EmpleadoEntity(nombre = "Ana", apellidos = "Pérez", dni = "", telefono = "", email = "",
            oficio = "Limpieza", tipoEmpleado = "COMPLETO", salarioBase = 0.0, lugarResidencia = "", direccionPersonal = ""))
        val second = dao.addEmployee(EmpleadoEntity(nombre = "Luis", apellidos = "García", dni = "", telefono = "", email = "",
            oficio = "Cocina", tipoEmpleado = "PARCIAL", salarioBase = 0.0, lugarResidencia = "", direccionPersonal = ""))

        assertTrue(first > 0)
        assertTrue(second > 0)
        assertNotEquals(first, second)
        assertEquals(setOf(first, second), dao.employees().first().map { it.id }.toSet())
    }

    @Test fun savesAttachmentsAndMaterialUsesAndDeletesThemWithTheirOwner() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dao = HomeDatabase.forCompany(context, 900010).homeDao()
        dao.addProject(UnidadTrabajoEntity(titulo = "Obra", tipo = "PROYECTO", clienteNombre = "", direccionUbicacion = "Murcia", fechaInicio = "2026-11-01"))
        dao.addSupplier(ProveedorEntity(nombreEmpresa = "Áridos", cif = "", telefono = "", email = "", personaContacto = ""))
        val projectId = dao.projects().first().single().id
        val supplierId = dao.suppliers().first().single().id
        dao.addMaterial(MaterialEntity(proveedorId = supplierId, nombreMaterial = "Arena", unidadMedida = "saco", precioUnitario = 3.0))
        val materialId = dao.materials().first().single().id
        dao.addMaterialUse(ConsumoMaterialEntity(unidadTrabajoId = projectId, materialId = materialId, cantidad = 2.0, precioUnitarioAplicado = 3.0, fecha = "2026-11-02"))
        dao.addAttachment(HomeAttachment(ownerKind = "PROYECTO", ownerId = projectId, type = "FOTO", category = "FOTO", name = "Fachada",
            path = "/f.jpg", mimeType = "image/jpeg", createdAt = "2026-11-02"))
        dao.addAttachment(HomeAttachment(ownerKind = "MATERIAL", ownerId = materialId, type = "DOCUMENTO", category = "CERTIFICADO", name = "Ficha",
            path = "/m.pdf", mimeType = "application/pdf", createdAt = "2026-11-02", expiresAt = "2027-01-01"))
        dao.setProjectLocation(projectId, 37.98, -1.13)
        assertEquals(37.98, dao.projects().first().single().latitud!!, 0.0001)
        assertEquals(2, dao.attachments().first().size)
        assertEquals(1, dao.materialUses().first().size)

        dao.deleteProjectAndHistory(projectId)
        assertTrue(dao.materialUses().first().isEmpty())
        assertEquals(listOf("Ficha"), dao.attachments().first().map { it.name })
        dao.deleteSupplierAndMaterials(supplierId)
        assertTrue(dao.attachments().first().isEmpty())
        assertTrue(dao.materials().first().isEmpty())
    }
}
