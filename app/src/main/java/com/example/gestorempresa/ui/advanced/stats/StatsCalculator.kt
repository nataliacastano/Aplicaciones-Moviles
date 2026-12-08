package com.example.gestorempresa.ui.advanced.stats

import com.example.gestorempresa.ui.home.HomeWorkspaceState
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.max

/** Categorías de gasto que ya se calculan a partir de horas y materiales usados. */
val costCategoriesFromRecords = setOf("PERSONAL", "MATERIALES")

/**
 * Economía de un servicio o proyecto. Hay dos lecturas distintas que NO se mezclan:
 * - Resultado de gestión: cobros − costes laborales, materiales y otros gastos.
 * - Horas y materiales son costes operativos directos; movimientos de esas mismas categorías se
 *   omiten si ya existen registros operativos del proyecto para no duplicarlos.
 */
data class ProjectCosts(
    val projectId: Long,
    val title: String,
    /** Coste de las horas registradas (horas × tarifa). */
    val personnel: Double,
    /** Coste de los materiales usados (cantidad × precio de ese día). */
    val materials: Double,
    /** Gastos registrados que no son de personal ni de materiales (transporte, suministros…). */
    val otherExpenses: Double,
    val income: Double,
    val hours: Double,
    /** Todos los gastos registrados, de cualquier categoría. */
    val registeredExpenses: Double = otherExpenses,
    /** Presupuesto acordado: no se suma a ingresos hasta registrar cobros. */
    val budget: Double? = null
) {
    /** Coste estimado del servicio. */
    val total: Double get() = personnel + materials + otherExpenses
    /** Resultado de gestión (no es un resultado fiscal): cobros − costes registrados/operativos. */
    val result: Double get() = income - registeredExpenses
    /** Margen estimado: ingresos − coste estimado. */
    val estimatedMargin: Double get() = income - total
    val pendingIncome: Double? get() = budget?.let { max(0.0, it - income) }
}

/** Valores de un mes para los gráficos de evolución. */
data class MonthValues(
    val month: YearMonth,
    val hours: Double = 0.0,
    val personnel: Double = 0.0,
    val materials: Double = 0.0,
    /** Gastos registrados (todas las categorías). */
    val expenses: Double = 0.0,
    val income: Double = 0.0
) {
    /** Resultado de gestión mensual, igual que el balance de Inicio. */
    val result: Double get() = income - expenses
}

/** Coste de personal (horas × tarifa), materiales consumidos, gastos registrados e ingresos del proyecto. */
fun HomeWorkspaceState.projectCosts(projectId: Long): ProjectCosts {
    val hoursOf = hours.filter { it.unidadTrabajoId == projectId }
    val materialsOf = materialUses.filter { it.unidadTrabajoId == projectId }
    val moves = movements.filter { it.projectId == projectId }
    val expenses = moves.filter { !it.income }
    fun monthOf(date: String): YearMonth? = try { YearMonth.parse(date.take(7)) } catch (_: Exception) { null }
    val monthsWithHours = hoursOf.mapNotNull { monthOf(it.fecha) }.toSet()
    val monthsWithMaterials = materialsOf.mapNotNull { monthOf(it.fecha) }.toSet()
    val personnelCost = hoursOf.sumOf { it.horasTrabajadas * it.costeHoraAplicado }
    val materialsCost = materialsOf.sumOf { it.cantidad * it.precioUnitarioAplicado }
    val otherCost = expenses.filterNot { move ->
        val month = monthOf(move.periodEnd ?: move.date)
        move.category == "PERSONAL" && month in monthsWithHours ||
            move.category == "MATERIALES" && month in monthsWithMaterials
    }.sumOf { it.amountCents } / 100.0
    return ProjectCosts(
        projectId = projectId,
        title = projects.firstOrNull { it.id == projectId }?.titulo ?: "Servicio",
        personnel = personnelCost,
        materials = materialsCost,
        otherExpenses = otherCost,
        income = moves.filter { it.income }.sumOf { it.amountCents } / 100.0,
        hours = hoursOf.sumOf { it.horasTrabajadas },
        registeredExpenses = personnelCost + materialsCost + otherCost,
        budget = state.projectBudgets.firstOrNull { it.projectId == projectId }?.amountCents?.div(100.0)
    )
}

/** Comparación de costes de todos los proyectos, de mayor a menor coste total. */
fun HomeWorkspaceState.allProjectCosts(): List<ProjectCosts> =
    projects.map { projectCosts(it.id) }.sortedByDescending { it.total }

/** Totales por mes de los últimos [months] meses (el último es el mes de [today]). */
fun HomeWorkspaceState.monthlyValues(months: Int, today: LocalDate = LocalDate.now()): List<MonthValues> {
    val last = YearMonth.from(today)
    val range = (months - 1 downTo 0).map { last.minusMonths(it.toLong()) }
    fun monthOf(date: String): YearMonth? = try { YearMonth.parse(date.take(7)) } catch (_: Exception) { null }
    return range.map { month ->
        val h = hours.filter { monthOf(it.fecha) == month }
        val materialEntries = materialUses.filter { monthOf(it.fecha) == month }
        val m = movements.filter { monthOf(it.periodEnd ?: it.date) == month }
        val hoursByProject = h.groupBy { it.unidadTrabajoId }
        val materialsByProject = materialEntries.groupBy { it.unidadTrabajoId }
        val personnelCost = h.sumOf { it.horasTrabajadas * it.costeHoraAplicado }
        val materialCost = materialEntries.sumOf { it.cantidad * it.precioUnitarioAplicado }
        val otherCashExpenses = m.filter { !it.income }.filterNot { move ->
            move.category == "PERSONAL" && hoursByProject[move.projectId].orEmpty().isNotEmpty() ||
                move.category == "MATERIALES" && materialsByProject[move.projectId].orEmpty().isNotEmpty()
        }.sumOf { it.amountCents } / 100.0
        MonthValues(
            month = month,
            hours = h.sumOf { it.horasTrabajadas },
            personnel = personnelCost,
            materials = materialCost,
            expenses = personnelCost + materialCost + otherCashExpenses,
            income = m.filter { it.income }.sumOf { it.amountCents } / 100.0
        )
    }
}

/** Número de trabajadores activos (empleados y subcontratados) por oficio, de más a menos. */
fun HomeWorkspaceState.workersByTrade(): List<Pair<String, Int>> =
    (employees.filter { it.activo }.map { it.oficio } + subcontractors.filter { it.activo }.map { it.oficio })
        .map { it.trim().ifBlank { "Sin oficio" }.replaceFirstChar(Char::uppercase) }
        .groupingBy { it }.eachCount()
        .toList().sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first })

/** Ingresos de cada servicio o proyecto, solo los que tienen ingresos. */
fun HomeWorkspaceState.incomeByProject(): List<Pair<String, Double>> =
    projects.map { p -> p.titulo to movements.filter { it.projectId == p.id && it.income }.sumOf { it.amountCents } / 100.0 }
        .filter { it.second > 0 }.sortedByDescending { it.second }

/** Horas trabajadas por cada trabajador en total, de más a menos. */
fun HomeWorkspaceState.hoursByWorker(): List<Pair<String, Double>> =
    hours.groupBy { if (it.empleadoId != null) "EMPLEADO" to it.empleadoId else "SUBCONTRATADO" to (it.subcontratadoId ?: 0) }
        .map { (key, list) -> workerName(key.first, key.second) to list.sumOf { it.horasTrabajadas } }
        .sortedByDescending { it.second }

private val monthNames = listOf("ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sep", "oct", "nov", "dic")

/** Nombre corto del mes, por ejemplo «nov». */
fun YearMonth.shortLabel(): String = monthNames[monthValue - 1]
