package com.example.gestorempresa.ui.home

import com.example.gestorempresa.data.local.HomeShift
import org.junit.Assert.*
import org.junit.Test

class WorkerScheduleConflictTest {
    @Test fun weeklySplitAndExceptionsAreCheckedWithoutExpandingYears() {
        assertEquals(420, plannedMinutes("08:00", "15:00"))
        assertEquals(180, plannedMinutes("16:00", "19:00"))
        assertNull(plannedMinutes("25:00", "19:00"))
        assertEquals(38 * 60, 4 * (7 * 60) + 10 * 60)
        val recurring = shift().copy(startDate = "2026-01-01", endDate = "9999-12-31", weekdays = "2")
        val vacation = recurring.copy(id = 0, startDate = "2026-12-15", endDate = "2026-12-15",
            weekdays = "", startTime = "00:00", endTime = "00:00", exceptionKind = "Vacaciones")
        assertTrue(findShiftConflicts(vacation, listOf(recurring)).isNotEmpty())
        assertTrue(findShiftConflicts(recurring, listOf(vacation)).isNotEmpty())
    }
    private fun shift(date: String = "2026-12-17", start: String = "08:00", end: String = "15:00",
        worker: Long = 1, project: Long = 0) = HomeShift(workerKind = "EMPLEADO", workerId = worker,
        projectId = project, startDate = date, endDate = date, startTime = start, endTime = end)

    @Test fun overlappingCompanyAndProjectShiftsAreConflicts() {
        val existing = shift(project = 3)
        assertEquals(listOf(existing), findShiftConflicts(shift(start = "14:00", end = "17:00"), listOf(existing)))
        assertTrue(findShiftConflicts(shift(worker = 2), listOf(existing)).isEmpty())
    }

    @Test fun adjacentAndSplitShiftsDoNotOverlap() {
        assertTrue(findShiftConflicts(shift(start = "13:00", end = "16:00"),
            listOf(shift(end = "13:00"), shift(start = "16:00", end = "19:00"))).isEmpty())
    }

    @Test fun overnightShiftsConflictAcrossDates() {
        val night = shift(start = "22:00", end = "02:00")
        assertEquals(listOf(night), findShiftConflicts(shift(date = "2026-12-18", start = "01:00", end = "04:00"), listOf(night)))
    }

    @Test fun recurrenceRespectsWeekdaysAndBounds() {
        val recurring = shift().copy(startDate = "2026-12-14", endDate = "2026-12-31", weekdays = "1,3,5")
        assertTrue(findShiftConflicts(shift(), listOf(recurring)).isEmpty())
        assertEquals(listOf(recurring), findShiftConflicts(shift(date = "2026-12-18"), listOf(recurring)))
    }
}

