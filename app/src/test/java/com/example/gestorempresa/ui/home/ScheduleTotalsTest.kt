package com.example.gestorempresa.ui.home

import com.example.gestorempresa.data.local.HomeShift
import java.time.YearMonth
import org.junit.Assert.*
import org.junit.Test

class ScheduleTotalsTest {
    @Test fun weeklyExampleHasThirtyEightHoursAndPointChangeReplacesUsualTime() {
        val base = HomeShift(workerKind = "EMPLEADO", workerId = 1, projectId = 0,
            startDate = "2026-12-01", endDate = "9999-12-31", startTime = "08:00", endTime = "16:00")
        val week = (1..5).map { day -> base.copy(id = day.toLong(), weekdays = day.toString(),
            endTime = if (day == 5) "14:00" else "16:00") }
        val december = plannedMonth(week, YearMonth.of(2026, 12))
        // December 2026 has 19 Monday–Thursday days and four Fridays.
        assertEquals((19 * 8 + 4 * 6) * 60, december.minutes)
        val change = base.copy(id = 9, startDate = "2026-12-07", endDate = "2026-12-07",
            exceptionKind = "Cambio puntual", endTime = "12:00")
        val off = base.copy(id = 10, startDate = "2026-12-08", endDate = "2026-12-08",
            exceptionKind = "Permiso", endTime = "08:00")
        assertEquals(december.minutes - 12 * 60, plannedMonth(week + change + off, YearMonth.of(2026, 12)).minutes)
    }
    @Test fun monthUsesActualWeekdaysAndExcludesDaysOff() {
        val monday = HomeShift(workerKind = "EMPLEADO", workerId = 1, projectId = 0,
            startDate = "2026-12-01", endDate = "9999-12-31", weekdays = "1", startTime = "08:00", endTime = "15:00")
        val off = monday.copy(startDate = "2026-12-07", endDate = "2026-12-07", weekdays = "", exceptionKind = "Vacaciones")
        val template = monday.copy(exceptionKind = "PLANTILLA")
        val result = plannedMonth(listOf(monday, off, template), YearMonth.of(2026, 12))
        assertEquals(3 * 7 * 60, result.minutes)
        assertEquals(3, result.workingDays)
    }
}
