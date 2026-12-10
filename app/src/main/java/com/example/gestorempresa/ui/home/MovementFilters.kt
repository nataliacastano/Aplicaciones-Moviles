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
            (category == "Todas" || (!movement.income && movement.category.movementKey() == category.movementKey())) &&
            (projectId == null || movement.projectId == projectId) &&
            (fromDate.isBlank() || movement.date >= fromDate) && (toDate.isBlank() || movement.date <= toDate) &&
            words.all { it in "${movement.concept} ${movement.notes} ${movement.category} ${movement.date}".movementKey() }
    }.sortedWith(compareByDescending<HomeMovement> { it.date }.thenByDescending { it.id }).toList()
}

private fun String.movementKey(): String = Normalizer.normalize(trim(), Normalizer.Form.NFD)
    .replace(Regex("\\p{M}+"), "").lowercase(Locale.ROOT)

private fun isIsoDate(value: String): Boolean = try {
    java.time.LocalDate.parse(value).toString() == value
} catch (_: Exception) { false }
