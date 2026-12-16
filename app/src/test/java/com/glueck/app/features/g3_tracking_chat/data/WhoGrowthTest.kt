package com.glueck.app.features.g3_tracking_chat.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WhoGrowthTest {
    @Test
    fun medianMatchesWhoTablesForBothSexesAndIndicators() {
        for ((sex, medianKg, medianCm) in listOf(
            Triple(GrowthSex.BOYS, 3.3464, 49.8842),
            Triple(GrowthSex.GIRLS, 3.2322, 49.1477),
        )) {
            val sample = GrowthMeasurement(0, 0, sex, medianKg, medianCm, MeasurementPosition.LYING)
            assertEquals(50.0, WhoGrowth.percentile(sample, GrowthMetric.WEIGHT)!!, 0.01)
            assertEquals(50.0, WhoGrowth.percentile(sample, GrowthMetric.LENGTH_HEIGHT)!!, 0.01)
        }
    }

    @Test
    fun heightTransitionUsesWhoDailyTableAndPointSevenCmAdjustmentEachWay() {
        val sample = GrowthMeasurement(0, 730, GrowthSex.BOYS, 12.15, 87.1018, MeasurementPosition.STANDING)
        assertEquals(50.0, WhoGrowth.percentile(sample, GrowthMetric.LENGTH_HEIGHT)!!, 0.01)
        val standingAgeWithLyingMeasurement = sample.copy(
            measuredDay = 731, lengthOrHeightCm = 87.8303, position = MeasurementPosition.LYING,
        )
        assertEquals(50.0, WhoGrowth.percentile(standingAgeWithLyingMeasurement, GrowthMetric.LENGTH_HEIGHT)!!, 0.01)
    }

    @Test
    fun positionsAroundFirstStandardDeviationMatchPublishedWeightLms() {
        val sample = GrowthMeasurement(0, 730, GrowthSex.GIRLS, 13.017504013, 86.4, MeasurementPosition.LYING)
        assertEquals(84.134, WhoGrowth.percentile(sample, GrowthMetric.WEIGHT)!!, 0.02)
    }

    @Test
    fun fiveYearBoundaryAndInvalidDataNeverExtrapolate() {
        val sample = GrowthMeasurement(0, 1826, GrowthSex.GIRLS, 18.2179, 109.4189, MeasurementPosition.STANDING)
        assertEquals(50.0, WhoGrowth.percentile(sample, GrowthMetric.WEIGHT)!!, 0.01)
        assertNull(WhoGrowth.percentile(sample.copy(measuredDay = 1827), GrowthMetric.WEIGHT))
        assertNull(WhoGrowth.percentile(sample.copy(measuredDay = -1), GrowthMetric.LENGTH_HEIGHT))
        assertNull(WhoGrowth.percentile(sample.copy(weightKg = Double.NaN), GrowthMetric.WEIGHT))
        assertNull(WhoGrowth.percentile(sample.copy(birthDay = null), GrowthMetric.WEIGHT))
        assertNull(WhoGrowth.percentile(sample.copy(sex = null), GrowthMetric.WEIGHT))
        assertNull(WhoGrowth.percentile(sample.copy(position = null), GrowthMetric.LENGTH_HEIGHT))
        assertEquals(50.0, WhoGrowth.percentile(sample.copy(position = null), GrowthMetric.WEIGHT)!!, 0.01)
    }
}
