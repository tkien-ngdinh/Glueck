package com.glueck.app.features.g2_medication.data

import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.contracts.ActiveMedication
import com.glueck.app.core.contracts.CabinetStockItem
import com.glueck.app.core.contracts.CabinetStockQuery
import com.glueck.app.core.contracts.CabinetStockSnapshot
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.DavMedicationSource
import com.glueck.app.core.contracts.MedicationOccurrence
import com.glueck.app.core.contracts.MedicationOccurrenceStatus
import com.glueck.app.core.contracts.MedicationProduct
import com.glueck.app.core.contracts.MedicationSnapshot
import com.glueck.app.core.contracts.MedicationSummaryProvider
import com.glueck.app.core.contracts.MedicationUseSource
import com.glueck.app.core.contracts.MedicationUseSourceKind
import java.math.BigDecimal
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class FakeG2MedicationReadApi internal constructor(
    private val authRepository: AuthRepository,
    private val fixtures: FakeG2MedicationFixtures,
    private val clock: () -> Long = System::currentTimeMillis,
) : MedicationSummaryProvider, CabinetStockQuery {
    @Inject
    constructor(authRepository: AuthRepository) : this(
        authRepository,
        demoMedicationFixtures(System.currentTimeMillis()),
    )

    override suspend fun currentMedications(profileId: String): Result<MedicationSnapshot<ActiveMedication>> =
        read(profileId, fixtures.medicationGrants, activeProfileRequired = true) {
            val profile = fixtures.profiles[profileId]
            MedicationSnapshot(
                profileId = profileId,
                items = profile?.activeMedications.orEmpty().sortedBy { it.medicationId },
                revision = profile?.revision,
                updatedAtEpochMillis = profile?.updatedAtEpochMillis,
            )
        }

    override suspend fun upcomingIntakes(
        profileId: String,
        untilExclusiveEpochMillis: Long,
    ): Result<MedicationSnapshot<MedicationOccurrence>> =
        read(profileId, fixtures.medicationGrants, activeProfileRequired = true) { now ->
            openOccurrenceSnapshot(profileId, now, untilExclusiveEpochMillis)
        }

    override suspend fun openIntakes(
        profileId: String,
        fromInclusiveEpochMillis: Long,
        untilExclusiveEpochMillis: Long,
    ): Result<MedicationSnapshot<MedicationOccurrence>> =
        read(profileId, fixtures.medicationGrants, activeProfileRequired = true) {
            openOccurrenceSnapshot(profileId, fromInclusiveEpochMillis, untilExclusiveEpochMillis)
        }

    private fun openOccurrenceSnapshot(
        profileId: String,
        fromInclusiveEpochMillis: Long,
        untilExclusiveEpochMillis: Long,
    ): MedicationSnapshot<MedicationOccurrence> {
        val profile = fixtures.profiles[profileId]
        val medications = profile?.activeMedications.orEmpty().associateBy { it.medicationId }
        val occurrences = profile?.occurrences.orEmpty().asSequence()
            .filter { it.dueAtEpochMillis >= fromInclusiveEpochMillis && it.dueAtEpochMillis < untilExclusiveEpochMillis }
            .filter {
                it.status == MedicationOccurrenceStatus.SCHEDULED ||
                    it.status == MedicationOccurrenceStatus.SNOOZED
            }
            .filter { it.scheduleVersion == profile?.currentScheduleVersions?.get(it.scheduleId) }
            .mapNotNull { occurrence ->
                medications[occurrence.medicationId]?.let { occurrence.toContract(it) }
            }
            .sortedWith(compareBy(MedicationOccurrence::dueAtEpochMillis, MedicationOccurrence::occurrenceId))
            .toList()
        return MedicationSnapshot(profileId, occurrences, profile?.revision, profile?.updatedAtEpochMillis)
    }

    override suspend fun stock(householdId: String): Result<CabinetStockSnapshot> =
        read(householdId, fixtures.stockGrants, activeProfileRequired = false) {
            val cabinet = fixtures.cabinets[householdId] ?: return@read CabinetStockSnapshot(
                householdId = householdId,
                updatedAtEpochMillis = null,
                items = emptyList(),
            )
            cabinet.copy(items = cabinet.items.sortedBy { it.stockId })
        }

    private fun <T> read(
        targetId: String,
        grants: Map<Pair<String, String>, FakeG2ReadGrant>,
        activeProfileRequired: Boolean,
        load: (now: Long) -> T,
    ): Result<T> {
        val session = authRepository.currentSession.value
        if (!session.isSignedIn || session.uid.isBlank()) return Result.failure(ContractError.Unauthenticated())
        if (targetId.isBlank()) return Result.failure(ContractError.Conflict(message = "Blank G2 target ID"))
        if (activeProfileRequired && targetId != session.activeProfileId) {
            return Result.failure(ContractError.Forbidden())
        }

        val grant = grants[session.uid to targetId]
        if (grant == null || grant.revoked) return Result.failure(ContractError.Forbidden())
        val now = clock()
        if (grant.expiresAtEpochMillis?.let { it <= now } == true) {
            return Result.failure(ContractError.Expired())
        }

        val result = load(now)
        val current = authRepository.currentSession.value
        if (!current.isSignedIn || current.uid.isBlank()) return Result.failure(ContractError.Unauthenticated())
        if (current.uid != session.uid || (activeProfileRequired && current.activeProfileId != targetId)) {
            return Result.failure(ContractError.Forbidden())
        }
        return Result.success(result)
    }
}

internal data class FakeG2MedicationFixtures(
    val medicationGrants: Map<Pair<String, String>, FakeG2ReadGrant> = emptyMap(),
    val stockGrants: Map<Pair<String, String>, FakeG2ReadGrant> = emptyMap(),
    val profiles: Map<String, FakeG2MedicationProfile> = emptyMap(),
    val cabinets: Map<String, CabinetStockSnapshot> = emptyMap(),
)

internal data class FakeG2ReadGrant(val expiresAtEpochMillis: Long? = null, val revoked: Boolean = false)

internal data class FakeG2MedicationProfile(
    val revision: Long,
    val updatedAtEpochMillis: Long,
    val activeMedications: List<ActiveMedication>,
    val currentScheduleVersions: Map<String, Long> = emptyMap(),
    val occurrences: List<FakeG2MedicationOccurrence> = emptyList(),
)

internal data class FakeG2MedicationOccurrence(
    val occurrenceId: String,
    val scheduleId: String,
    val scheduleVersion: Long,
    val medicationId: String,
    val scheduledAtEpochMillis: Long,
    val dueAtEpochMillis: Long,
    val scheduleZoneId: String,
    val status: MedicationOccurrenceStatus,
) {
    fun toContract(medication: ActiveMedication) = MedicationOccurrence(
        occurrenceId = occurrenceId,
        scheduleId = scheduleId,
        scheduleVersion = scheduleVersion,
        medicationId = medicationId,
        product = medication.product,
        doseText = medication.doseText,
        scheduledAtEpochMillis = scheduledAtEpochMillis,
        dueAtEpochMillis = dueAtEpochMillis,
        scheduleZoneId = scheduleZoneId,
        status = status,
        source = medication.source,
    )
}

internal fun DavCatalogDrug.toMedicationProduct() = MedicationProduct(
    displayName = medicineName,
    strengthText = strengthText,
    dosageForm = dosageForm,
    dav = DavMedicationSource(sourceId, sourceUrl, retrievedAtUtc),
    activeIngredientText = activeIngredientText,
)

private fun demoMedicationFixtures(now: Long): FakeG2MedicationFixtures {
    val owner = "fake-owner-001"
    val profileId = "profile-self-001"
    val householdId = "household-demo-001"
    val product = DavCatalogDrug(
        sourceId = 1L,
        medicineName = "Thuốc mô phỏng",
        normalizedName = "thuoc mo phong",
        registrationNumber = "DEMO",
        activeIngredientText = null,
        strengthText = null,
        dosageForm = null,
        manufacturerName = null,
        sourceUrl = "https://example.invalid/dav/demo",
        retrievedAtUtc = "2026-11-27T00:00:00Z",
        rank = null,
    ).toMedicationProduct()
    val medication = ActiveMedication(
        medicationId = "medication-demo-001",
        product = product,
        doseText = null,
        source = MedicationUseSource(MedicationUseSourceKind.USER_DECLARED, "declaration-demo-001", now),
        lastRecordedIntake = null,
    )
    val due = now + 3_600_000L
    val occurrence = FakeG2MedicationOccurrence(
        occurrenceId = "occurrence-demo-001",
        scheduleId = "schedule-demo-001",
        scheduleVersion = 1L,
        medicationId = medication.medicationId,
        scheduledAtEpochMillis = due,
        dueAtEpochMillis = due,
        scheduleZoneId = "Asia/Ho_Chi_Minh",
        status = MedicationOccurrenceStatus.SCHEDULED,
    )
    return FakeG2MedicationFixtures(
        medicationGrants = mapOf(
            (owner to profileId) to FakeG2ReadGrant(),
            ("fake-family_caregiver-001" to profileId) to FakeG2ReadGrant(),
        ),
        stockGrants = mapOf(
            (owner to householdId) to FakeG2ReadGrant(),
            ("fake-view_only-001" to householdId) to FakeG2ReadGrant(),
        ),
        profiles = mapOf(
            profileId to FakeG2MedicationProfile(
                revision = 1L,
                updatedAtEpochMillis = now,
                activeMedications = listOf(medication),
                currentScheduleVersions = mapOf(occurrence.scheduleId to occurrence.scheduleVersion),
                occurrences = listOf(occurrence),
            ),
        ),
        cabinets = mapOf(
            householdId to CabinetStockSnapshot(
                householdId = householdId,
                updatedAtEpochMillis = now,
                items = listOf(CabinetStockItem("stock-demo-001", product, BigDecimal.ONE, "viên", BigDecimal.ONE)),
            ),
        ),
    )
}
