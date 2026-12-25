package com.glueck.app.features.g5_experience_location.location

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocationHelpersTest {

    @Test
    fun isValidCoordinatesAcceptsWgs84AndRejectsOutOfRangeOrNonFiniteValues() {
        assertTrue(LocationHelpers.isValidCoordinates(10.762622, 106.660172))
        assertTrue(LocationHelpers.isValidCoordinates(-90.0, -180.0))
        assertTrue(LocationHelpers.isValidCoordinates(90.0, 180.0))

        assertFalse(LocationHelpers.isValidCoordinates(Double.NaN, 106.66))
        assertFalse(LocationHelpers.isValidCoordinates(10.76, Double.POSITIVE_INFINITY))
        assertFalse(LocationHelpers.isValidCoordinates(90.1, 106.66))
        assertFalse(LocationHelpers.isValidCoordinates(-91.0, 106.66))
        assertFalse(LocationHelpers.isValidCoordinates(10.76, 180.1))
        assertFalse(LocationHelpers.isValidCoordinates(10.76, -181.0))
    }
}
