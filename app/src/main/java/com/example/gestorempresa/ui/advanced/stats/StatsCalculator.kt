package com.example.gestorempresa.ui.advanced.stats

import com.example.gestorempresa.ui.home.HomeWorkspaceState
import com.example.gestorempresa.ui.home.expenseGroup
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.max
import com.example.gestorempresa.data.local.HomeMovement
import java.math.BigDecimal
import java.math.RoundingMode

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
    val collectionPercent: Double? get() = budget?.takeIf { it > 0 }?.let { income / it * 100 }
    val excessIncome: Double? get() = budget?.let { max(0.0, income - it) }
}

data class FinanceEntry(val category: String, val reference: String, val amount: Double)

/** Only explicit, matching links can remove a second representation of the same cost.
 * Historical unlinked movements remain in totals.
 */
internal fun unmatchedExpenses(state: HomeWorkspaceState, expenses: List<HomeMovement>): List<HomeMovement> {
    val consumed = mutableSetOf<Pair<String, Long>>()
    fun cents(value: Double) = BigDecimal.valueOf(value).movePointRight(2).setScale(0, RoundingMode.HALF_UP).toLong()
    return expenses.sortedBy { it.id }.filterNot { move ->
        if (move.income) return@filterNot false
        val link = when (expenseGroup(move.category)) {
            "PERSONAL" -> move.workHoursId?.let { id ->
                state.hours.firstOrNull { it.id == id && id > 0 && it.unidadTrabajoId == move.projectId &&
                    cents(it.horasTrabajadas * it.costeHoraAplicado) == move.amountCents }?.let { "PERSONAL" to id }
            }
            "MATERIALES" -> move.materialUseId?.let { id ->
                state.materialUses.firstOrNull { it.id == id && id > 0 && it.unidadTrabajoId == move.projectId &&
                    cents(it.cantidad * it.precioUnitarioAplicado) == move.amountCents }?.let { "MATERIALES" to id }
            }
            else -> null
        }
        link != null && consumed.add(link)
    }
}

/** The same unmatched movements used by projectCosts, grouped without losing historical categories. */
fun projectExpenseGroups(state: HomeWorkspaceState, projectId: Long): Map<String, List<HomeMovement>> =
    unmatchedExpenses(state, state.movements.filter { it.projectId == projectId && !it.income })
        .groupBy { expenseGroup(it.category) }

/** Possible historical matches are advisory and never change totals. */
internal fun possibleCostMatches(state: HomeWorkspaceState): List<HomeMovement> {
    fun cents(value: Double) = BigDecimal.valueOf(value).movePointRight(2).setScale(0, RoundingMode.HALF_UP).toLong()
    return state.movements.filter { m ->
        !m.income && when (m.category) {
            "PERSONAL" -> m.workHoursId == null && state.hours.any {
                it.unidadTrabajoId == m.projectId && it.fecha.take(7) == (m.periodEnd ?: m.date).take(7) &&
                    cents(it.horasTrabajadas * it.costeHoraAplicado) == m.amountCents }
            "MATERIALES" -> m.materialUseId == null && state.materialUses.any {
                it.unidadTrabajoId == m.projectId && it.fecha == m.date &&
                    cents(it.cantidad * it.precioUnitarioAplicado) == m.amountCents }
            else -> false
        }
    }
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
    val personnelCost = hoursOf.sumOf { it.horasTrabajadas * it.costeHoraAplicado }
    val materialsCost = materialsOf.sumOf { it.cantidad * it.precioUnitarioAplicado }
    val otherCost = unmatchedExpenses(this, expenses).sumOf { it.amountCents } / 100.0
    return ProjectCosts(
        projectId = projectId,
        title = projects.firstOrNull { it.id == projectId }?.titulo ?: "Servicio",
        personnel = personnelCost,
        materials = materialsCost,
        otherExpenses = otherCost,
        income = moves.sumOf { it.collectedCents } / 100.0,
        hours = hoursOf.sumOf { it.horasTrabajadas },
        registeredExpenses = personnelCost + materialsCost + otherCost,
        budget = projectBudgets.firstOrNull { it.projectId == projectId }?.amountCents?.div(100.0)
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
        val personnelCost = h.sumOf { it.horasTrabajadas * it.costeHoraAplicado }
        val materialCost = materialEntries.sumOf { it.cantidad * it.precioUnitarioAplicado }
        val otherCashExpenses = unmatchedExpenses(this, m.filter { !it.income }).sumOf { it.amountCents } / 100.0
        MonthValues(
            month = month,
            hours = h.sumOf { it.horasTrabajadas },
            personnel = personnelCost,
            materials = materialCost,
            expenses = personnelCost + materialCost + otherCashExpenses,
            income = movements.filter { it.income }.sumOf { move ->
                if (move.collections.isEmpty()) {
                    if (monthOf(move.periodEnd ?: move.date) == month) move.collectedCents else 0L
                } else move.collections.filter { monthOf(it.date) == month }.sumOf { it.amountCents }
            } / 100.0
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
    projects.map { p -> p.titulo to movements.filter { it.projectId == p.id }.sumOf { it.collectedCents } / 100.0 }
        .filter { it.second > 0 }.sortedByDescending { it.second }

/** Horas trabajadas por cada trabajador en total, de más a menos. */
fun HomeWorkspaceState.hoursByWorker(): List<Pair<String, Double>> =
    hours.groupBy { if (it.empleadoId != null) "EMPLEADO" to it.empleadoId else "SUBCONTRATADO" to (it.subcontratadoId ?: 0) }
        .map { (key, list) -> workerName(key.first, key.second) to list.sumOf { it.horasTrabajadas } }
        .sortedByDescending { it.second }

private val monthNames = listOf("ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sep", "oct", "nov", "dic")

/** Nombre corto del mes, por ejemplo «nov». */
fun YearMonth.shortLabel(): String = monthNames[monthValue - 1]
