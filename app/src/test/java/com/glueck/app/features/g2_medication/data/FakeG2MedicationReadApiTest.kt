package com.glueck.app.features.g2_medication.data

import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.auth.FakeAuthRepository
import com.glueck.app.core.auth.SessionCleanupRegistry
import com.glueck.app.core.contracts.ActiveMedication
import com.glueck.app.core.contracts.CabinetStockAlert
import com.glueck.app.core.contracts.CabinetStockItem
import com.glueck.app.core.contracts.CabinetStockSnapshot
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.DavMedicationSource
import com.glueck.app.core.contracts.MedicationIntakeSource
import com.glueck.app.core.contracts.MedicationOccurrenceStatus
import com.glueck.app.core.contracts.MedicationUseSource
import com.glueck.app.core.contracts.MedicationUseSourceKind
import com.glueck.app.core.contracts.RecordedMedicationIntake
import com.glueck.app.core.data.DataSourceMode
import com.glueck.app.features.g2_medication.di.G2DiModule
import java.math.BigDecimal
import javax.inject.Provider
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class FakeG2MedicationReadApiTest {
    private val auth = FakeAuthRepository(SessionCleanupRegistry())
    private val owner = "fake-owner-001"
    private val stockReader = "fake-view_only-001"
    private val profileId = "profile-self-001"
    private val householdId = "household-test"
    private var now = 1_800_000_000_000L
    private val dav = DavCatalogDrug(
        sourceId = 42L,
        medicineName = "Fixture DAV",
        normalizedName = "fixture dav",
        registrationNumber = "TEST",
        activeIngredientText = null,
        strengthText = null,
        dosageForm = null,
        manufacturerName = null,
        sourceUrl = "https://example.invalid/drug/42",
        retrievedAtUtc = "2026-11-27T08:00:00Z",
        rank = null,
    )
    private val medication = ActiveMedication(
        medicationId = "med-test",
        product = dav.toMedicationProduct(),
        doseText = null,
        source = MedicationUseSource(MedicationUseSourceKind.CONFIRMED_PRESCRIPTION, "rx-test", now - 60_000),
        lastRecordedIntake = null,
    )
    private val stockItem = CabinetStockItem("stock-test", medication.product, BigDecimal.ONE, "viên", BigDecimal.ONE)
    private val fixtures = FakeG2MedicationFixtures(
        medicationGrants = mapOf((owner to profileId) to FakeG2ReadGrant()),
        stockGrants = mapOf((stockReader to householdId) to FakeG2ReadGrant()),
        profiles = mapOf(
            profileId to FakeG2MedicationProfile(
                revision = 7,
                updatedAtEpochMillis = now - 100,
                activeMedications = listOf(medication),
                currentScheduleVersions = mapOf("schedule-test" to 2L),
                occurrences = listOf(occurrence("next", now + 10)),
            ),
        ),
        cabinets = mapOf(householdId to CabinetStockSnapshot(householdId, now, listOf(stockItem))),
    )

    @Test
    fun profileReadDoesNotGrantStockReadEvenForOwnerRole() = runTest {
        val api = api()
        auth.signInDemo(CareRole.OWNER).getOrThrow()

        assertEquals(medication, api.currentMedications(profileId).getOrThrow().items.single())
        assertEquals("next", api.upcomingIntakes(profileId, now + 100).getOrThrow().items.single().occurrenceId)
        assertFailure<ContractError.Forbidden>(api.stock(householdId))
    }

    @Test
    fun stockReadDoesNotGrantMedicationReadEvenWithTheProfileSelected() = runTest {
        val api = api()
        auth.signInDemo(CareRole.VIEW_ONLY).getOrThrow()
        auth.setActiveProfile(profileId).getOrThrow()

        assertEquals(stockItem, api.stock(householdId).getOrThrow().items.single())
        assertFailure<ContractError.Forbidden>(api.currentMedications(profileId))
        assertFailure<ContractError.Forbidden>(api.upcomingIntakes(profileId, now + 100))
        assertFailure<ContractError.Forbidden>(api.stock("other-household"))
    }

    @Test
    fun allReadsRequireAnAuthenticatedSession() = runTest {
        val api = api()
        assertFailure<ContractError.Unauthenticated>(api.currentMedications(profileId))
        assertFailure<ContractError.Unauthenticated>(api.upcomingIntakes(profileId, now + 100))
        assertFailure<ContractError.Unauthenticated>(api.stock(householdId))
    }

    @Test
    fun grantsExpireAtTheBoundaryAndRevokedGrantsAreForbidden() = runTest {
        val api = api(
            fixtures.copy(
                medicationGrants = mapOf((owner to profileId) to FakeG2ReadGrant(expiresAtEpochMillis = now + 1)),
                stockGrants = mapOf(
                    (owner to householdId) to FakeG2ReadGrant(
                        expiresAtEpochMillis = now + 1,
                        revoked = true,
                    ),
                    (stockReader to householdId) to FakeG2ReadGrant(expiresAtEpochMillis = now + 1),
                ),
            ),
        )
        auth.signInDemo(CareRole.OWNER).getOrThrow()
        assertTrue(api.currentMedications(profileId).isSuccess)
        assertFailure<ContractError.Forbidden>(api.stock(householdId))
        now++
        assertFailure<ContractError.Expired>(api.currentMedications(profileId))
        assertFailure<ContractError.Expired>(api.upcomingIntakes(profileId, now + 100))
        assertFailure<ContractError.Forbidden>(api.stock(householdId))
        auth.signInDemo(CareRole.VIEW_ONLY).getOrThrow()
        assertFailure<ContractError.Expired>(api.stock(householdId))
    }

    @Test
    fun changingProfileAndAccountDoesNotReusePreviousData() = runTest {
        val secondProfile = "other-profile"
        val otherMedication = medication.copy(medicationId = "other-medication")
        val otherHousehold = "other-household"
        val otherCabinet = CabinetStockSnapshot(otherHousehold, now, listOf(stockItem.copy(stockId = "other-stock")))
        val api = api(
            fixtures.copy(
                medicationGrants = fixtures.medicationGrants + ((owner to secondProfile) to FakeG2ReadGrant()),
                stockGrants = fixtures.stockGrants + ((owner to otherHousehold) to FakeG2ReadGrant()),
                profiles = fixtures.profiles + (
                    secondProfile to FakeG2MedicationProfile(1, now, listOf(otherMedication))
                ),
                cabinets = fixtures.cabinets + (otherHousehold to otherCabinet),
            ),
        )
        auth.signInDemo(CareRole.OWNER).getOrThrow()
        assertEquals(medication, api.currentMedications(profileId).getOrThrow().items.single())
        assertEquals("other-stock", api.stock(otherHousehold).getOrThrow().items.single().stockId)

        auth.setActiveProfile(secondProfile).getOrThrow()
        assertFailure<ContractError.Forbidden>(api.currentMedications(profileId))
        assertFailure<ContractError.Forbidden>(api.upcomingIntakes(profileId, now + 100))
        assertEquals(otherMedication, api.currentMedications(secondProfile).getOrThrow().items.single())
        assertEquals("other-stock", api.stock(otherHousehold).getOrThrow().items.single().stockId)

        auth.signInDemo(CareRole.VIEW_ONLY).getOrThrow()
        auth.setActiveProfile(secondProfile).getOrThrow()
        assertFailure<ContractError.Forbidden>(api.currentMedications(secondProfile))
        assertFailure<ContractError.Forbidden>(api.stock(otherHousehold))
        assertEquals(stockItem, api.stock(householdId).getOrThrow().items.single())
        auth.signOut().getOrThrow()
        assertFailure<ContractError.Unauthenticated>(api.stock(householdId))
    }

    @Test
    fun authorizedEmptyDataDiffersFromForbiddenAndBlankInput() = runTest {
        val api = api(fixtures.copy(profiles = emptyMap(), cabinets = emptyMap()))
        auth.signInDemo(CareRole.OWNER).getOrThrow()
        val medications = api.currentMedications(profileId).getOrThrow()
        assertTrue(medications.items.isEmpty())
        assertNull(medications.revision)
        assertNull(medications.updatedAtEpochMillis)
        assertTrue(api.upcomingIntakes(profileId, now + 100).getOrThrow().items.isEmpty())
        assertFailure<ContractError.Forbidden>(api.stock(householdId))
        assertFailure<ContractError.Conflict>(api.currentMedications(" "))

        auth.signInDemo(CareRole.VIEW_ONLY).getOrThrow()
        val stock = api.stock(householdId).getOrThrow()
        assertTrue(stock.items.isEmpty())
        assertNull(stock.updatedAtEpochMillis)
        assertFailure<ContractError.Forbidden>(api.currentMedications(profileId))
        assertFailure<ContractError.Conflict>(api.stock(""))
    }

    @Test
    fun davNullsAndProvenanceSurviveAllReadProjections() = runTest {
        val api = api()
        auth.signInDemo(CareRole.OWNER).getOrThrow()
        val medications = api.currentMedications(profileId).getOrThrow()
        val active = medications.items.single()
        val upcoming = api.upcomingIntakes(profileId, now + 100).getOrThrow().items.single()
        auth.signInDemo(CareRole.VIEW_ONLY).getOrThrow()
        val stock = api.stock(householdId).getOrThrow().items.single()

        for (product in listOf(active.product, upcoming.product, stock.product)) {
            assertNull(product.strengthText)
            assertNull(product.dosageForm)
            assertEquals(DavMedicationSource(dav.sourceId, dav.sourceUrl, dav.retrievedAtUtc), product.dav)
        }
        assertNull(active.doseText)
        assertNull(upcoming.doseText)
        assertNull(active.lastRecordedIntake)
        assertEquals(medication.source, active.source)
        assertEquals(medication.source, upcoming.source)
        assertEquals(7L, medications.revision)
        assertEquals(now - 100, medications.updatedAtEpochMillis)
    }

    @Test
    fun currentMedicationsHaveStableOrderAndKeepRecordedIntakeSeparateFromTheSchedule() = runTest {
        val intake = RecordedMedicationIntake("previous", now - 1, null, MedicationIntakeSource.CAREGIVER_REPORTED)
        val second = medication.copy(medicationId = "z", lastRecordedIntake = intake)
        val profile = fixtures.profiles.getValue(profileId).copy(activeMedications = listOf(second, medication))
        val api = api(fixtures.copy(profiles = mapOf(profileId to profile)))
        auth.signInDemo(CareRole.OWNER).getOrThrow()

        val items = api.currentMedications(profileId).getOrThrow().items
        assertEquals(listOf(medication, second), items)
        assertEquals(intake, items.last().lastRecordedIntake)
    }

    @Test
    fun upcomingIntakesUseEffectiveTimeAndCurrentOpenOccurrencesInHalfOpenWindow() = runTest {
        val snoozed = occurrence("a-snoozed", now + 10).copy(
            status = MedicationOccurrenceStatus.SNOOZED,
            scheduledAtEpochMillis = now - 300,
        )
        val rows = listOf(
            occurrence("z-tie", now + 10),
            occurrence("at-end", now + 100),
            occurrence("past", now - 1),
            occurrence("obsolete", now + 1).copy(scheduleVersion = 1),
            occurrence("recorded", now + 1).copy(status = MedicationOccurrenceStatus.RECORDED),
            occurrence("canceled", now + 1).copy(status = MedicationOccurrenceStatus.CANCELED),
            occurrence("inactive-med", now + 1).copy(medicationId = "inactive"),
            occurrence("removed-schedule", now + 1).copy(scheduleId = "removed"),
            snoozed,
            occurrence("at-now", now),
        )
        val profile = fixtures.profiles.getValue(profileId).copy(occurrences = rows)
        val api = api(fixtures.copy(profiles = mapOf(profileId to profile)))
        auth.signInDemo(CareRole.OWNER).getOrThrow()

        val result = api.upcomingIntakes(profileId, now + 100).getOrThrow().items
        assertEquals(listOf("at-now", "a-snoozed", "z-tie"), result.map { it.occurrenceId })
        val deferred = result[1]
        assertEquals(now - 300, deferred.scheduledAtEpochMillis)
        assertEquals(now + 10, deferred.dueAtEpochMillis)
        assertEquals("Asia/Ho_Chi_Minh", deferred.scheduleZoneId)
        assertEquals(MedicationOccurrenceStatus.SNOOZED, deferred.status)
        assertEquals(2L, deferred.scheduleVersion)
        assertTrue(api.upcomingIntakes(profileId, now).getOrThrow().items.isEmpty())
    }

    @Test
    fun stockReportsThresholdsInTheSameUnitWithoutTreatingUnknownAsZero() = runTest {
        val out = stockItem.copy(stockId = "a", availableQuantity = BigDecimal.ZERO, lowStockThreshold = null)
        val low = stockItem.copy(stockId = "b", availableQuantity = BigDecimal("1.00"))
        val inStock = stockItem.copy(stockId = "c", availableQuantity = BigDecimal("1.25"))
        val noQuantity = stockItem.copy(stockId = "d", availableQuantity = null)
        val noUnit = stockItem.copy(stockId = "e", unit = null)
        val noThreshold = stockItem.copy(stockId = "f", lowStockThreshold = null)
        val cabinet = CabinetStockSnapshot(householdId, now, listOf(inStock, noQuantity, noThreshold, low, noUnit, out))
        val api = api(fixtures.copy(cabinets = mapOf(householdId to cabinet)))
        auth.signInDemo(CareRole.VIEW_ONLY).getOrThrow()

        val items = api.stock(householdId).getOrThrow().items
        assertEquals(listOf("a", "b", "c", "d", "e", "f"), items.map { it.stockId })
        assertEquals(
            listOf(
                CabinetStockAlert.OUT_OF_STOCK,
                CabinetStockAlert.LOW,
                CabinetStockAlert.IN_STOCK,
                CabinetStockAlert.UNKNOWN,
                CabinetStockAlert.UNKNOWN,
                CabinetStockAlert.UNKNOWN,
            ),
            items.map { it.alert },
        )
    }

    @Test
    fun bindingsUseFakeOnlyInFakeMode() = runTest {
        val fake = api()
        assertSame(fake, G2DiModule.provideMedicationSummaryProvider(DataSourceMode.FAKE, Provider { fake }))
        assertSame(fake, G2DiModule.provideCabinetStockQuery(DataSourceMode.FAKE, Provider { fake }))

        val forbiddenFake = Provider<FakeG2MedicationReadApi> { error("Loaded Fake in a real data mode") }
        for (mode in listOf(DataSourceMode.EMULATOR, DataSourceMode.FIREBASE)) {
            val meds = G2DiModule.provideMedicationSummaryProvider(mode, forbiddenFake)
            val cabinet = G2DiModule.provideCabinetStockQuery(mode, forbiddenFake)
            assertFailure<ContractError.NotFound>(meds.currentMedications(profileId))
            assertFailure<ContractError.NotFound>(meds.upcomingIntakes(profileId, now + 100))
            assertFailure<ContractError.NotFound>(cabinet.stock(householdId))
        }
    }

    private fun api(data: FakeG2MedicationFixtures = fixtures) = FakeG2MedicationReadApi(auth, data) { now }

    private fun occurrence(id: String, due: Long) = FakeG2MedicationOccurrence(
        occurrenceId = id,
        scheduleId = "schedule-test",
        scheduleVersion = 2,
        medicationId = medication.medicationId,
        scheduledAtEpochMillis = due,
        dueAtEpochMillis = due,
        scheduleZoneId = "Asia/Ho_Chi_Minh",
        status = MedicationOccurrenceStatus.SCHEDULED,
    )

    private inline fun <reified E : ContractError> assertFailure(result: Result<*>) {
        assertThrows(E::class.java) { result.getOrThrow() }
    }
}
