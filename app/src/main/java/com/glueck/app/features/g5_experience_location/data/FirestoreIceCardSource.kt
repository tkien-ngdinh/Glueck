package com.glueck.app.features.g5_experience_location.data

import com.glueck.app.core.contracts.AccessChecker
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.HealthHistoryKind
import com.glueck.app.core.contracts.HealthTimelineQuery
import com.glueck.app.core.contracts.MedicationSummaryProvider
import com.glueck.app.core.contracts.ProfileRepository
import com.glueck.app.core.database.IceCardDao
import com.glueck.app.core.database.IceCardEntity
import com.glueck.app.features.g4_care_coordination.data.G4FirebaseClients
import com.glueck.app.features.g5_experience_location.model.EmergencyCardRepository
import com.glueck.app.features.g5_experience_location.model.EmergencyCardSnapshot
import com.glueck.app.features.g5_experience_location.model.EmergencyCardUpdate
import com.glueck.app.features.g5_experience_location.model.EmergencyContact
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

private const val ONE_HOUR_MILLIS = 3_600_000L
private const val TWENTY_FOUR_HOURS_MILLIS = 24L * ONE_HOUR_MILLIS
private const val SEVEN_DAYS_MILLIS = 7L * TWENTY_FOUR_HOURS_MILLIS
private const val SAVE_TIMEOUT_MILLIS = 5_000L

data class RemoteIceCard(
    val displayName: String,
    val bloodType: String,
    val allergies: List<String>,
    val conditions: List<String>,
    val contacts: List<EmergencyContact>,
    val lockScreenShareEnabled: Boolean,
    val updatedAtEpochMillis: Long,
)

interface IceCardRemoteGateway {
    suspend fun fetchCard(profileId: String): Result<RemoteIceCard?>
    suspend fun saveCard(uid: String, profileId: String, card: RemoteIceCard): Result<Long>
}

@Singleton
class FirestoreIceCardRemoteGateway @Inject constructor(
    private val clients: G4FirebaseClients,
) : IceCardRemoteGateway {

    override suspend fun fetchCard(profileId: String): Result<RemoteIceCard?> = runFirestoreCall {
        val snap = clients.firestore
            .collection(COLLECTION_PROFILES)
            .document(profileId)
            .collection(COLLECTION_EMERGENCY_CARD)
            .document(DOC_DEFAULT_CARD)
            .get()
            .await()

        if (!snap.exists()) return@runFirestoreCall null

        val contactsRaw = (snap.get(FIELD_CONTACTS) as? List<*>)
            .orEmpty()
            .mapNotNull { item ->
                val map = item as? Map<*, *> ?: return@mapNotNull null
                val name = (map["name"] as? String).orEmpty()
                val relation = (map["relation"] as? String).orEmpty()
                val phone = (map["phone"] as? String).orEmpty()
                if (name.isBlank() && phone.isBlank()) null else EmergencyContact(name, relation, phone)
            }

        val updatedAt = snap.getTimestamp(FIELD_UPDATED_AT)?.toDate()?.time
            ?: snap.getLong(FIELD_CLIENT_UPDATED_AT)
            ?: System.currentTimeMillis()

        RemoteIceCard(
            displayName = snap.getString(FIELD_DISPLAY_NAME).orEmpty(),
            bloodType = snap.getString(FIELD_BLOOD_TYPE).orEmpty(),
            allergies = (snap.get(FIELD_ALLERGIES) as? List<*>)?.mapNotNull { it as? String }.orEmpty(),
            conditions = (snap.get(FIELD_CONDITIONS) as? List<*>)?.mapNotNull { it as? String }.orEmpty(),
            contacts = contactsRaw,
            lockScreenShareEnabled = snap.getBoolean(FIELD_LOCK_SCREEN_SHARE) ?: false,
            updatedAtEpochMillis = updatedAt,
        )
    }

    override suspend fun saveCard(
        uid: String,
        profileId: String,
        card: RemoteIceCard,
    ): Result<Long> = runFirestoreCall {
        val payload = mapOf(
            FIELD_DISPLAY_NAME to card.displayName,
            FIELD_BLOOD_TYPE to card.bloodType,
            FIELD_ALLERGIES to card.allergies,
            FIELD_CONDITIONS to card.conditions,
            FIELD_CONTACTS to card.contacts.map { contact ->
                mapOf(
                    "name" to contact.name,
                    "relation" to contact.relation,
                    "phone" to contact.phone,
                )
            },
            FIELD_LOCK_SCREEN_SHARE to card.lockScreenShareEnabled,
            FIELD_CLIENT_UPDATED_AT to card.updatedAtEpochMillis,
            FIELD_UPDATED_BY to uid,
            FIELD_UPDATED_AT to FieldValue.serverTimestamp(),
        )

        clients.firestore
            .collection(COLLECTION_PROFILES)
            .document(profileId)
            .collection(COLLECTION_EMERGENCY_CARD)
            .document(DOC_DEFAULT_CARD)
            .set(payload, SetOptions.merge())
            .await()

        card.updatedAtEpochMillis
    }

    private suspend fun <T> runFirestoreCall(block: suspend () -> T): Result<T> =
        try {
            Result.success(block())
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseFirestoreException) {
            Result.failure(e.toContractError())
        } catch (e: Throwable) {
            Result.failure(ContractError.Network(e.message ?: "Lỗi kết nối Firestore"))
        }

    private fun FirebaseFirestoreException.toContractError(): ContractError = when (code) {
        FirebaseFirestoreException.Code.UNAUTHENTICATED -> ContractError.Unauthenticated(message.orEmpty())
        FirebaseFirestoreException.Code.PERMISSION_DENIED -> ContractError.Forbidden(message.orEmpty())
        FirebaseFirestoreException.Code.NOT_FOUND -> ContractError.NotFound(message.orEmpty())
        FirebaseFirestoreException.Code.UNAVAILABLE,
        FirebaseFirestoreException.Code.DEADLINE_EXCEEDED,
        FirebaseFirestoreException.Code.ABORTED,
        -> ContractError.Network(message.orEmpty())
        else -> ContractError.Retryable(message.orEmpty())
    }

    private companion object {
        const val COLLECTION_PROFILES = "profiles"
        const val COLLECTION_EMERGENCY_CARD = "emergency_card"
        const val DOC_DEFAULT_CARD = "default"

        const val FIELD_DISPLAY_NAME = "displayName"
        const val FIELD_BLOOD_TYPE = "bloodType"
        const val FIELD_ALLERGIES = "allergies"
        const val FIELD_CONDITIONS = "conditions"
        const val FIELD_CONTACTS = "contacts"
        const val FIELD_LOCK_SCREEN_SHARE = "lockScreenShareEnabled"
        const val FIELD_CLIENT_UPDATED_AT = "clientUpdatedAtEpochMs"
        const val FIELD_UPDATED_BY = "updatedBy"
        const val FIELD_UPDATED_AT = "updatedAt"
    }
}

@Singleton
class FirestoreIceCardRepository internal constructor(
    private val accessChecker: AccessChecker,
    private val iceCardDao: IceCardDao,
    private val remote: IceCardRemoteGateway,
    private val medicationProvider: MedicationSummaryProvider,
    private val healthTimelineQuery: HealthTimelineQuery,
    private val clock: () -> Long,
    private val profileRepository: ProfileRepository? = null,
) : EmergencyCardRepository {

    @Inject
    constructor(
        accessChecker: AccessChecker,
        iceCardDao: IceCardDao,
        remote: IceCardRemoteGateway,
        medicationProvider: MedicationSummaryProvider,
        healthTimelineQuery: HealthTimelineQuery,
        profileRepository: ProfileRepository,
    ) : this(
        accessChecker = accessChecker,
        iceCardDao = iceCardDao,
        remote = remote,
        medicationProvider = medicationProvider,
        healthTimelineQuery = healthTimelineQuery,
        clock = { System.currentTimeMillis() },
        profileRepository = profileRepository,
    )

    override suspend fun loadEmergencyCard(
        actorId: String,
        profileId: String,
        simulateStale: Boolean,
    ): Result<EmergencyCardSnapshot> {
        val access = accessChecker.checkAccess(
            actorId = actorId,
            profileId = profileId,
            scope = CareScope.EMERGENCY_CARD,
            action = CareAction.READ,
        )
        if (access.isFailure) {
            return Result.failure(access.exceptionOrNull() ?: ContractError.Forbidden())
        }

        val now = clock()
        val cached = iceCardDao.getByProfileId(profileId)
        val (activeMeds, medsUpdatedAt) = loadActiveMedicationsAndUpdatedAt(profileId, cached)
        val (latestVitals, vitalsUpdatedAt) = loadLatestVitalsAndUpdatedAt(profileId, now, cached)
        val historyEntries = profileRepository?.healthHistory(profileId)?.getOrNull().orEmpty()
        val historyUpdatedAt = historyEntries.maxOfOrNull { it.recordedAtEpochMillis }
        val latestUpstreamChangeAt = listOfNotNull(medsUpdatedAt, historyUpdatedAt, vitalsUpdatedAt).maxOrNull()

        val remoteResult = remote.fetchCard(profileId)
        if (remoteResult.isSuccess) {
            val remoteCard = remoteResult.getOrNull()
            if (remoteCard != null) {
                val entity = IceCardEntity(
                    profileId = profileId,
                    displayName = remoteCard.displayName,
                    bloodType = remoteCard.bloodType,
                    allergiesJson = encodeStringList(remoteCard.allergies),
                    conditionsJson = encodeStringList(remoteCard.conditions),
                    activeMedicationsJson = encodeStringList(activeMeds),
                    latestVitalsSummary = latestVitals,
                    contactsJson = encodeContacts(remoteCard.contacts),
                    lockScreenShareEnabled = remoteCard.lockScreenShareEnabled,
                    sourceUpdatedAtEpochMs = remoteCard.updatedAtEpochMillis,
                    cachedAtEpochMs = now,
                )
                iceCardDao.upsert(entity)
                return Result.success(entity.toSnapshot(now, simulateStale, latestUpstreamChangeAt))
            }

            if (cached != null) {
                return Result.success(cached.toSnapshot(now, simulateStale, latestUpstreamChangeAt))
            }

            // Prefill an uninitialized emergency card from C01 profile core & active health history.
            val profileName = profileRepository?.profile(profileId)?.getOrNull()?.displayName.orEmpty()
            val prefillAllergies = historyEntries
                .filter { it.draft.isActive && it.draft.kind == HealthHistoryKind.ALLERGY }
                .map { it.draft.text }
                .distinct()
            val prefillConditions = historyEntries
                .filter { it.draft.isActive && it.draft.kind == HealthHistoryKind.CONDITION }
                .map { it.draft.text }
                .distinct()

            return Result.success(
                EmergencyCardSnapshot(
                    profileId = profileId,
                    displayName = profileName,
                    bloodType = "",
                    allergies = prefillAllergies,
                    conditions = prefillConditions,
                    activeMedications = activeMeds,
                    latestVitalsSummary = latestVitals,
                    contacts = emptyList(),
                    sourceUpdatedAtEpochMillis = now,
                    isStaleSource = simulateStale || (latestUpstreamChangeAt != null && latestUpstreamChangeAt > now),
                    lockScreenShareEnabled = false,
                ),
            )
        }

        val error = remoteResult.exceptionOrNull()
        if (error is ContractError.Forbidden || error is ContractError.Unauthenticated) {
            return Result.failure(error)
        }

        // Offline / network fallback to Room cache
        if (cached != null) {
            return Result.success(cached.toSnapshot(now, simulateStale = true))
        }

        return Result.failure(error ?: ContractError.Network("Không thể tải thẻ khẩn cấp"))
    }

    override suspend fun saveEmergencyCard(
        actorId: String,
        update: EmergencyCardUpdate,
    ): Result<EmergencyCardSnapshot> {
        val access = accessChecker.checkAccess(
            actorId = actorId,
            profileId = update.profileId,
            scope = CareScope.EMERGENCY_CARD,
            action = CareAction.WRITE,
        )
        if (access.isFailure) {
            return Result.failure(access.exceptionOrNull() ?: ContractError.Forbidden())
        }

        val now = clock()
        val existing = iceCardDao.getByProfileId(update.profileId)
        val (activeMeds, _) = loadActiveMedicationsAndUpdatedAt(update.profileId, existing)
        val latestVitals = loadLatestVitals(update.profileId, now, existing)

        val entity = IceCardEntity(
            profileId = update.profileId,
            displayName = update.displayName.trim(),
            bloodType = update.bloodType.trim(),
            allergiesJson = encodeStringList(update.allergies.map { it.trim() }.filter { it.isNotEmpty() }),
            conditionsJson = encodeStringList(update.conditions.map { it.trim() }.filter { it.isNotEmpty() }),
            activeMedicationsJson = encodeStringList(activeMeds),
            latestVitalsSummary = latestVitals,
            contactsJson = encodeContacts(update.contacts),
            lockScreenShareEnabled = update.lockScreenShareEnabled,
            sourceUpdatedAtEpochMs = now,
            cachedAtEpochMs = now,
        )
        val remoteResult = withTimeoutOrNull(SAVE_TIMEOUT_MILLIS) {
            remote.saveCard(
                uid = actorId,
                profileId = update.profileId,
                card = RemoteIceCard(
                    displayName = entity.displayName,
                    bloodType = entity.bloodType,
                    allergies = decodeStringList(entity.allergiesJson),
                    conditions = decodeStringList(entity.conditionsJson),
                    contacts = decodeContacts(entity.contactsJson),
                    lockScreenShareEnabled = entity.lockScreenShareEnabled,
                    updatedAtEpochMillis = now,
                ),
            )
        }

        val error = remoteResult?.exceptionOrNull()
        if (error is ContractError.Forbidden || error is ContractError.Unauthenticated) {
            return Result.failure(error)
        }

        // Persist to Room only after remote accepts or is offline/timed out (never on Forbidden/Unauthenticated).
        iceCardDao.upsert(entity)
        val synced = remoteResult?.isSuccess == true
        return Result.success(entity.toSnapshot(now, simulateStale = !synced))
    }

    override suspend fun setLockScreenShareEnabled(
        actorId: String,
        profileId: String,
        enabled: Boolean,
    ): Result<EmergencyCardSnapshot> {
        val access = accessChecker.checkAccess(
            actorId = actorId,
            profileId = profileId,
            scope = CareScope.EMERGENCY_CARD,
            action = CareAction.WRITE,
        )
        if (access.isFailure) {
            return Result.failure(access.exceptionOrNull() ?: ContractError.Forbidden())
        }

        val now = clock()
        val cached = iceCardDao.getByProfileId(profileId)
        val entity = if (cached != null) {
            cached.copy(
                lockScreenShareEnabled = enabled,
                sourceUpdatedAtEpochMs = now,
                cachedAtEpochMs = now,
            )
        } else {
            val loaded = loadEmergencyCard(actorId, profileId, simulateStale = false)
                .getOrElse { return Result.failure(it) }
            IceCardEntity(
                profileId = profileId,
                displayName = loaded.displayName,
                bloodType = loaded.bloodType,
                allergiesJson = encodeStringList(loaded.allergies),
                conditionsJson = encodeStringList(loaded.conditions),
                activeMedicationsJson = encodeStringList(loaded.activeMedications),
                latestVitalsSummary = loaded.latestVitalsSummary,
                contactsJson = encodeContacts(loaded.contacts),
                lockScreenShareEnabled = enabled,
                sourceUpdatedAtEpochMs = now,
                cachedAtEpochMs = now,
            )
        }

        val remoteResult = withTimeoutOrNull(SAVE_TIMEOUT_MILLIS) {
            remote.saveCard(
                uid = actorId,
                profileId = profileId,
                card = RemoteIceCard(
                    displayName = entity.displayName,
                    bloodType = entity.bloodType,
                    allergies = decodeStringList(entity.allergiesJson),
                    conditions = decodeStringList(entity.conditionsJson),
                    contacts = decodeContacts(entity.contactsJson),
                    lockScreenShareEnabled = enabled,
                    updatedAtEpochMillis = now,
                ),
            )
        }

        val error = remoteResult?.exceptionOrNull()
        if (error is ContractError.Forbidden || error is ContractError.Unauthenticated) {
            return Result.failure(error)
        }

        iceCardDao.upsert(entity)
        val synced = remoteResult?.isSuccess == true
        return Result.success(entity.toSnapshot(now, simulateStale = !synced))
    }

    private suspend fun loadActiveMedicationsAndUpdatedAt(
        profileId: String,
        cached: IceCardEntity?,
    ): Pair<List<String>, Long?> {
        val snapshot = medicationProvider.currentMedications(profileId).getOrNull()
        val meds = snapshot?.items.orEmpty()
        val latestUpdatedAt = listOfNotNull(
            snapshot?.updatedAtEpochMillis,
            meds.maxOfOrNull { it.source.updatedAtEpochMillis },
        ).maxOrNull()
        if (meds.isNotEmpty()) {
            val formatted = meds.map { med ->
                val strength = med.product.strengthText?.let { " $it" }.orEmpty()
                val dose = med.doseText?.let { " - $it" }.orEmpty()
                "${med.product.displayName}$strength$dose"
            }
            return formatted to latestUpdatedAt
        }
        return cached?.let { decodeStringList(it.activeMedicationsJson) }.orEmpty() to latestUpdatedAt
    }

    private suspend fun loadLatestVitalsAndUpdatedAt(
        profileId: String,
        now: Long,
        cached: IceCardEntity?,
    ): Pair<String?, Long?> {
        val snapshot = healthTimelineQuery.healthTimeline(
            profileId = profileId,
            fromInclusiveEpochMillis = now - SEVEN_DAYS_MILLIS,
            untilExclusiveEpochMillis = now + ONE_HOUR_MILLIS,
        ).getOrNull()
        val entry = snapshot?.entries?.firstOrNull()
        val updatedAt = listOfNotNull(
            snapshot?.updatedAtEpochMillis,
            entry?.recordedAtEpochMillis,
        ).maxOrNull()
        if (entry != null) {
            val unit = entry.unit?.let { " $it" }.orEmpty()
            return "${entry.label}: ${entry.recordedValue}$unit" to updatedAt
        }
        return cached?.latestVitalsSummary to updatedAt
    }

    private suspend fun loadLatestVitals(profileId: String, now: Long, cached: IceCardEntity?): String? =
        loadLatestVitalsAndUpdatedAt(profileId, now, cached).first

    private fun IceCardEntity.toSnapshot(
        now: Long,
        simulateStale: Boolean,
        latestUpstreamChangeAtEpochMs: Long? = null,
    ): EmergencyCardSnapshot {
        val isUpstreamNewer = latestUpstreamChangeAtEpochMs != null &&
            latestUpstreamChangeAtEpochMs > sourceUpdatedAtEpochMs
        val isStale = simulateStale || isUpstreamNewer || (now - sourceUpdatedAtEpochMs > TWENTY_FOUR_HOURS_MILLIS)
        return EmergencyCardSnapshot(
            profileId = profileId,
            displayName = displayName,
            bloodType = bloodType,
            allergies = decodeStringList(allergiesJson),
            conditions = decodeStringList(conditionsJson),
            activeMedications = decodeStringList(activeMedicationsJson),
            latestVitalsSummary = latestVitalsSummary,
            contacts = decodeContacts(contactsJson),
            sourceUpdatedAtEpochMillis = sourceUpdatedAtEpochMs,
            isStaleSource = isStale,
            lockScreenShareEnabled = lockScreenShareEnabled,
        )
    }
}

private fun escapeToken(value: String): String =
    value.replace("\\", "\\\\").replace("|", "\\p").replace("\n", "\\n")

private fun unescapeToken(value: String): String {
    val sb = StringBuilder(value.length)
    var i = 0
    while (i < value.length) {
        val c = value[i]
        if (c == '\\' && i + 1 < value.length) {
            when (value[i + 1]) {
                '\\' -> sb.append('\\')
                'p' -> sb.append('|')
                'n' -> sb.append('\n')
                else -> sb.append(value[i + 1])
            }
            i += 2
        } else {
            sb.append(c)
            i += 1
        }
    }
    return sb.toString()
}

private fun encodeStringList(items: List<String>): String =
    items.joinToString("\n") { escapeToken(it) }

private fun decodeStringList(encoded: String): List<String> =
    if (encoded.isEmpty()) emptyList()
    else encoded.split("\n").map(::unescapeToken).filter { it.isNotEmpty() }

private fun encodeContacts(contacts: List<EmergencyContact>): String =
    contacts.joinToString("\n") { contact ->
        "${escapeToken(contact.name)}|${escapeToken(contact.relation)}|${escapeToken(contact.phone)}"
    }

private fun decodeContacts(encoded: String): List<EmergencyContact> =
    if (encoded.isEmpty()) {
        emptyList()
    } else {
        encoded.split("\n").mapNotNull { line ->
            val parts = line.split("|")
            if (parts.size < 3) return@mapNotNull null
            val contact = EmergencyContact(
                name = unescapeToken(parts[0]),
                relation = unescapeToken(parts[1]),
                phone = unescapeToken(parts[2]),
            )
            if (contact.name.isBlank() && contact.phone.isBlank()) null else contact
        }
    }
