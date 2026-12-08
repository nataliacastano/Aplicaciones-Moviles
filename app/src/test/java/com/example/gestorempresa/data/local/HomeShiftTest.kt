package com.example.gestorempresa.data.local

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class HomeShiftTest {
    @Test fun oneOffShiftOnlyOccursOnItsDate() {
        val shift = shift(start = "2026-12-08", end = "2026-12-08")
        assertTrue(shift.occursOn(LocalDate.parse("2026-12-08")))
        assertFalse(shift.occursOn(LocalDate.parse("2026-12-09")))
    }

    @Test fun weeklyShiftRespectsSelectedWeekdaysAndDateBounds() {
        val shift = shift(start = "2026-12-07", end = "2026-12-20", weekdays = "1,3,5")
        assertTrue(shift.occursOn(LocalDate.parse("2026-12-07"))) // lunes
        assertFalse(shift.occursOn(LocalDate.parse("2026-12-08"))) // martes
        assertFalse(shift.occursOn(LocalDate.parse("2026-12-21"))) // fuera del periodo
    }

    private fun shift(start: String, end: String, weekdays: String = "") = HomeShift(
        workerKind = "EMPLEADO", workerId = 12, projectId = 34, startDate = start, endDate = end,
        weekdays = weekdays, startTime = "22:00", endTime = "02:00"
    )
}
