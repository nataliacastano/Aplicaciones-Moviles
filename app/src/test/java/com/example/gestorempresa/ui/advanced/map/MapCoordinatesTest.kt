package com.example.gestorempresa.ui.advanced.map

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MapCoordinatesTest {
    @Test fun acceptsValidCoordinatesIncludingBoundaries() {
        assertTrue(hasValidCoordinates(40.0, -3.7))
        assertTrue(hasValidCoordinates(0.0, 0.0))
        assertTrue(hasValidCoordinates(-90.0, 180.0))
    }

    @Test fun rejectsMissingNonFiniteAndOutOfRangeCoordinates() {
        assertFalse(hasValidCoordinates(null, 0.0))
        assertFalse(hasValidCoordinates(0.0, null))
        assertFalse(hasValidCoordinates(Double.NaN, 0.0))
        assertFalse(hasValidCoordinates(0.0, Double.POSITIVE_INFINITY))
        assertFalse(hasValidCoordinates(91.0, 0.0))
        assertFalse(hasValidCoordinates(0.0, -181.0))
    }
}
