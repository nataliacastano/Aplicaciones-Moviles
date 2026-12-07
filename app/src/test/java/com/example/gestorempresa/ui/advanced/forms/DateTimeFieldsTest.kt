package com.example.gestorempresa.ui.advanced.forms

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class DateTimeFieldsTest {
    @Test fun insertsDashesAndKeepsOnlyDigits() {
        assertEquals("2026", formatDateInput("2026"))
        assertEquals("2026-1", formatDateInput("20261"))
        assertEquals("2026-11-30", formatDateInput("20261130"))
        assertEquals("2026-11-30", formatDateInput("2026-11-30-99"))
        assertEquals("2026-11", formatDateInput("2026/11"))
    }

    @Test fun acceptsOnlyRealDates() {
        assertEquals(LocalDate.of(2028, 2, 29), parseDate("2028-02-29"))
        assertNull(parseDate("2026-02-29"))
        assertNull(parseDate("2026-13-01"))
        assertNull(parseDate("2026-1-1"))
    }

    @Test fun reportsDateErrors() {
        assertNull(dateError("", required = false))
        assertNotNull(dateError("", required = true))
        assertTrue(dateError("2026-11", required = false)!!.contains("incompleta"))
        assertTrue(dateError("2026-02-30", required = false)!!.contains("no existe"))
        assertNull(dateError("2026-11-30", required = true))
        assertNotNull(dateError("2026-11-01", required = true, min = LocalDate.of(2026, 11, 2)))
    }

    @Test fun formatsAndValidatesTwentyFourHourTimes() {
        assertEquals("08", formatTimeInput("08"))
        assertEquals("08:3", formatTimeInput("083"))
        assertEquals("08:30", formatTimeInput("0830"))
        assertNotNull(parseTime("23:59"))
        assertNull(parseTime("24:00"))
        assertNull(parseTime("8:30"))
        assertNull(parseTime("12:60"))
        assertNull(timeError("", required = false))
        assertNotNull(timeError("25:00", required = false))
    }

    @Test fun checksThatEndIsAfterStart() {
        assertNull(timeRangeError("08:00", "16:00"))
        assertNotNull(timeRangeError("16:00", "08:00"))
        assertNotNull(timeRangeError("08:00", "08:00"))
        assertNull(timeRangeError("08:00", ""))
    }

    @Test fun separatorCursorMappingKeepsInsertionPointsOnTheDigitBoundaries() {
        val transformation = SeparatorTransformation(setOf(4, 6), '-')
            .filter(AnnotatedString("20261130"))
        assertEquals("2026-11-30", transformation.text.text)
        assertEquals(5, transformation.offsetMapping.originalToTransformed(4))
        assertEquals(8, transformation.offsetMapping.originalToTransformed(6))
        assertEquals(4, transformation.offsetMapping.transformedToOriginal(5))
        assertEquals(6, transformation.offsetMapping.transformedToOriginal(8))
    }

    @Test fun separatorMappingDoesNotAddTrailingSpacesOrDashesForIncompleteValues() {
        val transformation = SeparatorTransformation(setOf(4, 8), ' ')
            .filter(AnnotatedString("1234"))
        assertEquals("1234", transformation.text.text)
        assertEquals(4, transformation.offsetMapping.originalToTransformed(4))
    }

    @Test fun digitFilteringPreservesCaretWhenEditingMiddleAndPasting() {
        val edited = digitOnlyFieldValue(TextFieldValue("123945", TextRange(3)), maxDigits = 12)
        assertEquals("123945", edited.text)
        assertEquals(3, edited.selection.start)

        val pasted = digitOnlyFieldValue(TextFieldValue("1234 5678", TextRange(9)), maxDigits = 12)
        assertEquals("12345678", pasted.text)
        assertEquals(8, pasted.selection.start)

        val filtered = digitOnlyFieldValue(TextFieldValue("2026x130", TextRange(6)), maxDigits = 8)
        assertEquals("2026130", filtered.text)
        assertEquals(5, filtered.selection.start)
    }
}
