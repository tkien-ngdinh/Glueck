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
            assertNull(product.activeIngredientText)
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
        val negativeQuantity = stockItem.copy(stockId = "g", availableQuantity = BigDecimal("-1"))
        val negativeThreshold = stockItem.copy(stockId = "h", lowStockThreshold = BigDecimal("-1"))
        val cabinet = CabinetStockSnapshot(
            householdId, now,
            listOf(inStock, noQuantity, noThreshold, low, noUnit, out, negativeQuantity, negativeThreshold),
        )
        val api = api(fixtures.copy(cabinets = mapOf(householdId to cabinet)))
        auth.signInDemo(CareRole.VIEW_ONLY).getOrThrow()

        val items = api.stock(householdId).getOrThrow().items
        assertEquals(listOf("a", "b", "c", "d", "e", "f", "g", "h"), items.map { it.stockId })
        assertEquals(
            listOf(
                CabinetStockAlert.OUT_OF_STOCK,
                CabinetStockAlert.LOW,
                CabinetStockAlert.IN_STOCK,
                CabinetStockAlert.UNKNOWN,
                CabinetStockAlert.UNKNOWN,
                CabinetStockAlert.UNKNOWN,
                CabinetStockAlert.UNKNOWN,
                CabinetStockAlert.UNKNOWN,
            ),
            items.map { it.alert },
        )
    }

    @Test
    fun bindingsUseFakeOnlyInFakeMode() {
        val fake = api()
        val forbiddenReal = Provider<FirestoreG2ReadApi> { error("Loaded Firebase in FAKE mode") }
        assertSame(fake, G2DiModule.provideMedicationSummaryProvider(DataSourceMode.FAKE, Provider { fake }, forbiddenReal))
        assertSame(fake, G2DiModule.provideCabinetStockQuery(DataSourceMode.FAKE, Provider { fake }, forbiddenReal))

        val forbiddenFake = Provider<FakeG2MedicationReadApi> { error("Loaded Fake in a real data mode") }
        val selectedReal = IllegalStateException("Real provider selected")
        val real = Provider<FirestoreG2ReadApi> { throw selectedReal }
        for (mode in listOf(DataSourceMode.EMULATOR, DataSourceMode.FIREBASE)) {
            assertSame(selectedReal, runCatching { G2DiModule.provideMedicationSummaryProvider(mode, forbiddenFake, real) }.exceptionOrNull())
            assertSame(selectedReal, runCatching { G2DiModule.provideCabinetStockQuery(mode, forbiddenFake, real) }.exceptionOrNull())
        }
    }

    @Test
    fun openIntakesKeepOverdueOpenOccurrencesWithinExplicitWindow() = runTest {
        val overdueSnoozed = occurrence("b-snoozed", now - 10).copy(
            status = MedicationOccurrenceStatus.SNOOZED,
            scheduledAtEpochMillis = now - 200,
        )
        val rows = listOf(
            occurrence("before-start", now - 101),
            occurrence("at-start", now - 100),
            occurrence("z-overdue", now - 10),
            overdueSnoozed,
            occurrence("a-overdue", now - 10),
            occurrence("at-now", now),
            occurrence("future", now + 10),
            occurrence("at-end", now + 100),
            occurrence("recorded", now - 10).copy(status = MedicationOccurrenceStatus.RECORDED),
            occurrence("canceled", now - 10).copy(status = MedicationOccurrenceStatus.CANCELED),
            occurrence("old-version", now - 10).copy(scheduleVersion = 1),
            occurrence("removed-schedule", now - 10).copy(scheduleId = "removed"),
            occurrence("inactive-med", now - 10).copy(medicationId = "inactive"),
        )
        val profile = fixtures.profiles.getValue(profileId).copy(occurrences = rows)
        val api = api(fixtures.copy(profiles = mapOf(profileId to profile)))
        auth.signInDemo(CareRole.OWNER).getOrThrow()

        val snapshot = api.openIntakes(profileId, now - 100, now + 100).getOrThrow()
        assertEquals(
            listOf("at-start", "a-overdue", "b-snoozed", "z-overdue", "at-now", "future"),
            snapshot.items.map { it.occurrenceId },
        )
        assertEquals(now - 200, snapshot.items[2].scheduledAtEpochMillis)
        assertEquals(MedicationOccurrenceStatus.SNOOZED, snapshot.items[2].status)
        assertEquals(7L, snapshot.revision)
        assertEquals(now - 100, snapshot.updatedAtEpochMillis)
        assertEquals(listOf("at-now", "future"), api.upcomingIntakes(profileId, now + 100)
            .getOrThrow().items.map { it.occurrenceId })
        assertTrue(api.openIntakes(profileId, now, now).getOrThrow().items.isEmpty())
        assertTrue(api.openIntakes(profileId, now + 1, now).getOrThrow().items.isEmpty())
    }

    @Test
    fun openIntakesRequireMedicationGrantAndCurrentSessionEvenForEmptyWindows() = runTest {
        val api = api()
        assertFailure<ContractError.Unauthenticated>(api.openIntakes(profileId, now, now))
        auth.signInDemo(CareRole.OWNER).getOrThrow()
        assertFailure<ContractError.Conflict>(api.openIntakes(" ", now, now))
        assertFailure<ContractError.Forbidden>(api.openIntakes("other", now, now))
        val empty = api(fixtures.copy(profiles = emptyMap())).openIntakes(profileId, now - 100, now + 100)
            .getOrThrow()
        assertTrue(empty.items.isEmpty())
        assertNull(empty.revision)
        val expired = api(fixtures.copy(medicationGrants = mapOf(
            (owner to profileId) to FakeG2ReadGrant(expiresAtEpochMillis = now),
        )))
        assertFailure<ContractError.Expired>(expired.openIntakes(profileId, now, now))
        val revoked = api(fixtures.copy(medicationGrants = mapOf(
            (owner to profileId) to FakeG2ReadGrant(revoked = true),
        )))
        assertFailure<ContractError.Forbidden>(revoked.openIntakes(profileId, now, now))
        auth.setActiveProfile("other").getOrThrow()
        assertFailure<ContractError.Forbidden>(api.openIntakes(profileId, now, now))
        auth.signInDemo(CareRole.VIEW_ONLY).getOrThrow()
        auth.setActiveProfile(profileId).getOrThrow()
        assertTrue(api.stock(householdId).isSuccess)
        assertFailure<ContractError.Forbidden>(api.openIntakes(profileId, now, now))
        auth.signOut().getOrThrow()
        assertFailure<ContractError.Unauthenticated>(api.openIntakes(profileId, now, now))
    }

    @Test
    fun activeIngredientTextIsPreservedAcrossMedicationOccurrenceAndStock() = runTest {
        val product = dav.copy(activeIngredientText = "Hoạt chất fixture 5 mg").toMedicationProduct()
        val profile = fixtures.profiles.getValue(profileId).copy(
            activeMedications = listOf(medication.copy(product = product)),
        )
        val api = api(fixtures.copy(
            profiles = mapOf(profileId to profile),
            cabinets = mapOf(householdId to CabinetStockSnapshot(
                householdId, now, listOf(stockItem.copy(product = product)),
            )),
        ))
        auth.signInDemo(CareRole.OWNER).getOrThrow()
        val products = listOf(
            api.currentMedications(profileId).getOrThrow().items.single().product,
            api.upcomingIntakes(profileId, now + 100).getOrThrow().items.single().product,
            api.openIntakes(profileId, now - 100, now + 100).getOrThrow().items.single().product,
        )
        auth.signInDemo(CareRole.VIEW_ONLY).getOrThrow()
        for (actual in products + api.stock(householdId).getOrThrow().items.single().product) {
            assertEquals("Hoạt chất fixture 5 mg", actual.activeIngredientText)
            assertEquals(product.dav, actual.dav)
        }
        assertEquals("", dav.copy(activeIngredientText = "").toMedicationProduct().activeIngredientText)
        assertNull(dav.toMedicationProduct().activeIngredientText)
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
