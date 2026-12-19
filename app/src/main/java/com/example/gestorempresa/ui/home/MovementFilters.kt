package com.example.gestorempresa.ui.home

import com.example.gestorempresa.data.local.HomeMovement
import java.text.Normalizer
import java.util.Locale

private val defaultExpenseCategories = listOf("MATERIALES", "PERSONAL", "TRANSPORTE", "SUMINISTROS", "OTRO")

/** Fixed choices first, followed by company values already used on earlier expenses. */
fun movementCategories(movements: List<HomeMovement>): List<String> =
    (defaultExpenseCategories + movements.asSequence().filterNot { it.income }
        .map { it.category.trim() }.filter { it.isNotBlank() && it != "INGRESO" }
        .distinctBy(String::movementKey).sortedBy(String::movementKey).toList())
        .distinctBy(String::movementKey)

/** Returns matching movement rows without changing the source list; invalid date bounds match none. */
fun filterMovements(
    movements: List<HomeMovement>,
    query: String = "",
    kind: String = "Todos",
    category: String = "Todas",
    fromDate: String = "",
    toDate: String = "",
    projectId: Long? = null
): List<HomeMovement> {
    if ((fromDate.isNotBlank() && !isIsoDate(fromDate)) || (toDate.isNotBlank() && !isIsoDate(toDate)) ||
        (fromDate.isNotBlank() && toDate.isNotBlank() && fromDate > toDate)) return emptyList()
    val words = query.movementKey().split(Regex("\\s+")).filter(String::isNotBlank)
    return movements.asSequence().filter { movement ->
        (kind == "Todos" || (kind == "Ingresos") == movement.income) &&
            (category == "Todas" || movement.category.movementKey() == category.movementKey()) &&
            (projectId == null || movement.projectId == projectId) &&
            (fromDate.isBlank() || movement.date >= fromDate) && (toDate.isBlank() || movement.date <= toDate) &&
            words.all { it in "${movement.concept} ${movement.notes} ${movement.category} ${movement.date}".movementKey() }
    }.sortedWith(compareByDescending<HomeMovement> { it.date }.thenByDescending { it.id }).toList()
}

/**
 * Filtros de la pantalla Movimientos. Se guardan en el ViewModel para que sigan aplicados al volver
 * del detalle de un movimiento. [projectId] = [GENERAL_MOVEMENT_PROJECT_ID] muestra solo los generales.
 */
data class MovementFilterState(
    val query: String = "",
    val kind: String = "Todos",
    val category: String = "Todas",
    val fromDate: String = "",
    val toDate: String = "",
    val projectId: Long? = null,
    val minCents: Long? = null,
    val maxCents: Long? = null,
    val collection: String = "Todos",
    val costGroup: String? = null
) {
    val activeCount: Int get() = listOf(query.isNotBlank(), kind != "Todos", category != "Todas",
        fromDate.isNotBlank(), toDate.isNotBlank(), projectId != null, minCents != null, maxCents != null, collection != "Todos", costGroup != null).count { it }
    val datesInvalid: Boolean get() = (fromDate.isNotBlank() && !isIsoDate(fromDate)) || (toDate.isNotBlank() && !isIsoDate(toDate)) ||
        (fromDate.isNotBlank() && toDate.isNotBlank() && fromDate > toDate)

    fun apply(movements: List<HomeMovement>): List<HomeMovement> =
        filterMovements(movements, query, kind, category, fromDate, toDate, projectId).filter {
            (costGroup == null || expenseGroup(it.category) == costGroup) &&
                (minCents == null || it.amountCents >= minCents) && (maxCents == null || it.amountCents <= maxCents) &&
                when (collection) {
                    "Cobrados" -> it.income && it.collectedCents > 0
                    "Pendientes" -> it.income && it.collectionStatus in setOf("PENDIENTE", "PARCIAL")
                    "Parciales" -> it.income && it.collectionStatus == "PARCIAL"
                    else -> true
                }
        }
}

internal fun String.movementKey(): String = Normalizer.normalize(trim(), Normalizer.Form.NFD)
    .replace(Regex("\\p{M}+"), "").lowercase(Locale.ROOT)

/** Keeps historical and user-defined categories visible without changing stored movements. */
fun expenseGroup(category: String): String = when (category.movementKey()) {
    "material", "materiales" -> "MATERIALES"
    "personal", "mano de obra" -> "PERSONAL"
    "subcontratacion", "subcontrataciones", "subcontratistas" -> "SUBCONTRATACIONES"
    "" -> "OTRO"
    else -> category.trim().uppercase(Locale.ROOT)
}

private fun isIsoDate(value: String): Boolean = try {
    java.time.LocalDate.parse(value).toString() == value
} catch (_: Exception) { false }
