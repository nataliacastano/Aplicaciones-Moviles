package com.example.gestorempresa.ui.advanced.dates

import com.example.gestorempresa.ui.home.HomeWorkspaceState
import com.example.gestorempresa.ui.home.CatalogKind
import com.example.gestorempresa.ui.home.CatalogSelection
import java.time.YearMonth

/** Expand only the displayed month. Recurrences remain a single stored rule per interval. */
fun HomeWorkspaceState.scheduleItems(month: YearMonth): List<DueItem> = (1..month.lengthOfMonth()).flatMap { day ->
    val date = month.atDay(day)
    val exceptions = shifts.filter { it.exceptionKind.isNotBlank() && it.exceptionKind != "PLANTILLA" && it.occursOn(date) }
    shifts.filter { it.exceptionKind != "PLANTILLA" && it.occursOn(date) &&
        (it.exceptionKind.isNotBlank() || exceptions.none { e -> e.workerKind == it.workerKind && e.workerId == it.workerId }) }.map { shift ->
        val name = if (shift.workerKind == "PLANTILLA") "" else workerName(shift.workerKind, shift.workerId)
        DueItem(date, if (shift.exceptionKind.isNotBlank()) DueKind.EXCEPCION else DueKind.HORARIO, if (shift.exceptionKind.isNotBlank()) "${shift.exceptionKind} · $name" else "Horario · $name",
            "${shift.startTime}–${shift.endTime} · " + (projects.firstOrNull { it.id == shift.projectId }?.titulo ?: "Empresa"),
            target = CatalogSelection(if (shift.workerKind == "EMPLEADO") CatalogKind.EMPLOYEES else CatalogKind.SUBCONTRACTORS, shift.workerId),
            sourceId = "shift:${shift.id}:$date", workerId = shift.workerId)
    } + weeklyTimes.filter { rule -> rule.dayOfWeek == date.dayOfWeek.value &&
        (rule.scheduleKind != "HABITUAL" || exceptions.none { it.workerKind == rule.workerKind && it.workerId == rule.workerId })
    }.map { rule ->
        val name = if (rule.scheduleKind == "APERTURA") projects.firstOrNull { it.id == rule.projectId }?.titulo ?: "Empresa"
            else workerName(rule.workerKind, rule.workerId)
        val target = when {
            rule.scheduleKind == "APERTURA" && rule.projectId != 0L -> CatalogSelection(CatalogKind.PROJECTS, rule.projectId)
            rule.scheduleKind == "HABITUAL" -> CatalogSelection(if (rule.workerKind == "EMPLEADO") CatalogKind.EMPLOYEES else CatalogKind.SUBCONTRACTORS, rule.workerId)
            else -> null
        }
        DueItem(date, DueKind.HORARIO, "Horario · $name", "${rule.startTime}–${rule.endTime}", target = target,
            sourceId = "weekly:${rule.id}:$date", workerId = rule.workerId.takeIf { it != 0L })
    }
}
