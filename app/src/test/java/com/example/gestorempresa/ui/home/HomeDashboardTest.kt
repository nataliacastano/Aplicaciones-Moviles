package com.example.gestorempresa.ui.home

import com.example.gestorempresa.data.local.HomeAssignment
import com.example.gestorempresa.data.local.HomeMovement
import com.example.gestorempresa.data.local.HomeShift
import com.example.gestorempresa.data.local.entities.EmpleadoEntity
import com.example.gestorempresa.data.local.entities.RegistroHorasEntity
import com.example.gestorempresa.data.local.entities.SubcontratadoEntity
import com.example.gestorempresa.data.local.entities.UnidadTrabajoEntity
import com.example.gestorempresa.ui.advanced.dates.DueItem
import com.example.gestorempresa.ui.advanced.dates.DueKind
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class HomeDashboardTest {
    private val today = LocalDate.of(2026, 12, 10)

    private fun employee(id: Long, active: Boolean = true) = EmpleadoEntity(id = id, nombre = "E$id", apellidos = "A", dni = "", telefono = "",
        email = "", oficio = "Limpieza", tipoEmpleado = "COMPLETO", salarioBase = 1000.0, lugarResidencia = "", direccionPersonal = "", activo = active)
    private fun project(id: Long, status: String = "ACTIVO") = UnidadTrabajoEntity(id = id, titulo = "P$id", tipo = "SERVICIO",
        clienteNombre = "", direccionUbicacion = "", estado = status, fechaInicio = "2026-01-01")

    @Test fun assignedWorkersAreCountedOnceAndOnlyForActiveRecords() {
        val state = HomeWorkspaceState(
            employees = listOf(employee(1), employee(2), employee(3, active = false)),
            subcontractors = listOf(SubcontratadoEntity(id = 1, nombreComercial = "S1", personaContacto = "", cifDni = "", telefono = "",
                email = "", oficio = "", tarifaHoraPorDefecto = 0.0)),
            projects = listOf(project(10), project(11), project(12, "FINALIZADO")),
            assignments = listOf(
                HomeAssignment("EMPLEADO", 1, 10), HomeAssignment("EMPLEADO", 1, 11), // misma persona en dos servicios
                HomeAssignment("EMPLEADO", 3, 10), // dado de baja
                HomeAssignment("EMPLEADO", 2, 12)), // servicio finalizado
            shifts = listOf(
                HomeShift(workerKind = "SUBCONTRATADO", workerId = 1, projectId = 10, startDate = "2026-12-01", endDate = "2026-12-31", startTime = "08:00", endTime = "14:00"),
                HomeShift(workerKind = "EMPLEADO", workerId = 2, projectId = 10, startDate = "2026-11-01", endDate = "2026-11-30", startTime = "08:00", endTime = "14:00")),
            loading = false)
        // Empleado 1 (una vez) + subcontratado 1 con turno vigente. El turno del empleado 2 ya terminó.
        assertEquals(2, state.summary("", "", today).trabajadoresAsignados)
        assertEquals(2, state.summary("", "", today).obrasActivas)
    }

    @Test fun economicSummaryUsesOnlyRegisteredMovementsOfTheMonth() {
        val state = HomeWorkspaceState(
            projects = listOf(project(1)),
            hours = listOf(RegistroHorasEntity(1, 1, 1, fecha = "2026-12-02", horasTrabajadas = 5.0, costeHoraAplicado = 10.0)),
            movements = listOf(
                HomeMovement(1, 1, "Cobro", 10_010, true, "2026-12-03", paymentStatus = "COBRADO"),
                HomeMovement(2, GENERAL_MOVEMENT_PROJECT_ID, "Seguro", 2_020, false, "2026-12-04", category = "Seguros"),
                HomeMovement(3, 1, "Anterior", 50_000, true, "2026-11-30")),
            loading = false)
        val summary = state.summary("", "", today)
        assertEquals(10_010L, summary.ingresosRegistradosCents)
        assertEquals(2_020L, summary.gastosRegistradosCents)
        assertEquals(7_990L, summary.balanceRegistradoCents)
        assertEquals("Diciembre de 2026", summary.periodoResumen)
        // El cálculo anterior (con el coste de las horas) no cambia.
        assertEquals(70.20, summary.gastos, 0.001)
    }

    @Test fun upcomingEventsAreFutureOrTodayPendingAndSorted() {
        val items = listOf(
            DueItem(today.plusDays(5), DueKind.TAREA, "Lejana", ""),
            DueItem(today.minusDays(1), DueKind.TAREA, "Pasada", ""),
            DueItem(today, DueKind.FIN, "Hoy", ""),
            DueItem(today.plusDays(1), DueKind.TAREA, "Hecha", "", done = true),
            DueItem(today.plusDays(2), DueKind.CURSO, "Curso", ""),
            DueItem(today.plusDays(9), DueKind.TAREA, "Cuarta", ""))
        assertEquals(listOf("Hoy", "Curso", "Lejana"), upcomingEvents(items, today).map { it.title })
        assertEquals(emptyList<String>(), upcomingEvents(emptyList(), today).map { it.title })
    }
}
