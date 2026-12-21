package com.glueck.app.features.g3_tracking_chat.data

import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.VaccinationDose
import com.glueck.app.core.contracts.VaccinationDoseSnapshot
import com.glueck.app.core.contracts.VaccinationDoseStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackingDetailsTest {
    private val target = G3Target("owner", "profile")

    @Test fun stepCounterUsesBaselineAndDoesNotDoubleCountResetOrUnchangedSamples() {
        val counter = StepSessionAggregator()
        val samples = listOf(120f, 125f, 125f, Float.NaN, 2f, 9f)
        assertEquals(listOf(0, 5, 5, 5, 5, 12), samples.map(counter::countSinceBoot))
        val detector = StepSessionAggregator()
        assertEquals(listOf(1, 2, 3), List(3) { detector.detectStep() })
    }

    @Test fun thresholdUsesMetricEffectiveTimeAndStrictBounds() {
        val threshold = UserThreshold(HealthMetric.Steps, 50.0, 100.0, 1000, "owner")
        assertTrue(threshold.isValid)
        assertFalse(threshold.copy(lower = 101.0).isValid)
        assertFalse(threshold.copy(lower = Double.NaN).isValid)
        assertFalse(threshold.exceededBy(HealthReading(HealthMetric.Steps, 101.0, 999)))
        assertFalse(threshold.exceededBy(HealthReading(HealthMetric.Steps, 100.0, 1000)))
        assertFalse(threshold.exceededBy(HealthReading(HealthMetric.Sleep, 5.0, 1000)))
        assertTrue(threshold.exceededBy(HealthReading(HealthMetric.Steps, 101.0, 1000)))
        assertTrue(threshold.exceededBy(HealthReading(HealthMetric.Steps, 49.0, 1000)))
    }

    @Test fun thresholdCacheSkipsUnknownMetricsAndInvalidBounds() {
        val row = ThresholdRow("owner", "profile", "Steps", 50.0, 100.0, 1000, "owner")
        assertEquals(UserThreshold(HealthMetric.Steps, 50.0, 100.0, 1000, "owner"), row.toThreshold())
        assertNull(row.copy(metric = "LegacySteps").toThreshold())
        assertNull(row.copy(lower = 101.0).toThreshold())
    }

    @Test fun maternalProjectionRoundTripsAndRetainsLegacyChildMeasurements() {
        val pregnancy = Pregnancy(1000, 16, 2000, 58.5)
        val feeding = BabyCareEvent(2000, BabyCareKind.FEEDING, 20)
        val diaper = BabyCareEvent(2000, BabyCareKind.DIAPER, note = "Changed after lunch", diaperCondition = DiaperCondition.WET)
        val sleep = BabyCareEvent(2000, BabyCareKind.SLEEP, 50)
        for (payload in listOf(pregnancy, feeding, diaper, sleep)) {
            val fields = payload.firestoreFields() + ("revision" to 4)
            val row = requireNotNull(maternalRecordRow(target, "id", fields))
            assertEquals("owner", row.accountId)
            assertEquals("profile", row.profileId)
            assertEquals(MaternalChildRecord("id", 4, payload), row.toRecord())
            assertNull(maternalRecordRow(target, "id", fields + ("deleted" to true)))
        }
        val growth = mapOf(
            "type" to "CHILD_MEASUREMENT", "birthEpochDay" to 20100L, "measuredEpochDay" to 20145L,
            "sex" to "GIRLS", "weightKg" to 4.5, "lengthOrHeightCm" to 56.0, "position" to "LYING",
        )
        val old = requireNotNull(maternalRecordRow(target, "child", growth)?.toRecord())
        val measurement = (old.payload as BabyCareEvent).measurement
        assertEquals(1L, old.revision)
        assertEquals(45L, measurement?.ageDays)
        assertEquals(GrowthSex.GIRLS, measurement?.sex)
        assertFalse(BabyCareEvent(1000, BabyCareKind.SLEEP).isValid())
    }

    @Test fun maternalMutationRejectsStaleEditsAndDeletionCanBeRetried() {
        assertEquals(1L, nextMaternalRevision(null, null, false))
        val first = MaternalRevision(1, false)
        assertEquals(2L, nextMaternalRevision(first, 1, true))
        assertThrows(ContractError.Conflict::class.java) { nextMaternalRevision(first, 2, false) }
        val deleted = MaternalRevision(2, true)
        assertNull(nextMaternalRevision(deleted, 1, true))
        assertThrows(ContractError.Conflict::class.java) { nextMaternalRevision(deleted, 2, false) }
        assertThrows(ContractError.Conflict::class.java) { nextMaternalRevision(null, 1, true) }
    }

    @Test fun markerRangeAndVaccinationProjectionUseStableSourceIdsAndDates() {
        val marker = JournalMarker("visit:1", JournalMarkerKind.VISIT, "Visit", 50)
        assertEquals(listOf(marker), listOf(marker, marker, marker.copy(id = "old", at = 49)).inJournalRange(50, 51))
        val planned = VaccinationDose("planned", "A", VaccinationDoseStatus.PLANNED, null, null, null, false, true, 1)
        val administered = planned.copy(
            doseId = "administered", status = VaccinationDoseStatus.COMPLETED, appointmentAtEpochMillis = 900,
            performedAtEpochMillis = 800, duplicateReviewPending = false,
        )
        val result = VaccinationDoseSnapshot(target.profileId, listOf(planned, administered, planned)).timelineDoses()
        assertEquals(listOf("administered", "planned"), result.map { it.doseId })
        assertEquals(800L, result.first().atEpochMillis)
        assertTrue(result.last().duplicateReviewPending)
    }
}
