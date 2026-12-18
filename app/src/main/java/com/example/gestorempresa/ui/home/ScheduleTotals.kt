package com.example.gestorempresa.ui.home

import com.example.gestorempresa.data.local.HomeShift
import java.time.LocalDate
import java.time.YearMonth

data class PlannedTotal(val minutes: Int, val workingDays: Int)

/** Counts actual calendar dates in the month, respecting bounds and days off. */
fun plannedMonth(shifts: List<HomeShift>, month: YearMonth): PlannedTotal {
    val relevant = shifts.filter { it.exceptionKind != "PLANTILLA" }
    var minutes = 0
    var days = 0
    for (number in 1..month.lengthOfMonth()) {
        val date: LocalDate = month.atDay(number)
        val active = relevant.filter { it.occursOn(date) }
        val off = active.filter { it.exceptionKind.isNotBlank() }.map { it.workerKind to it.workerId }.toSet()
        val work = active.filter {
            it.exceptionKind == "Cambio puntual" ||
                (it.exceptionKind.isBlank() && (it.workerKind to it.workerId) !in off)
        }
        if (work.isNotEmpty()) days++
        work.forEach { shift ->
            val a = runCatching { java.time.LocalTime.parse(shift.startTime) }.getOrNull()
            val b = runCatching { java.time.LocalTime.parse(shift.endTime) }.getOrNull()
            if (a != null && b != null && a != b) {
                val diff = (b.toSecondOfDay() - a.toSecondOfDay()) / 60
                minutes += if (diff < 0) diff + 1440 else diff
            }
        }
    }
    return PlannedTotal(minutes, days)
}
