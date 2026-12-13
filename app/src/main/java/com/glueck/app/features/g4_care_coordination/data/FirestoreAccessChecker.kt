package com.glueck.app.features.g4_care_coordination.data

import android.content.Context
import com.glueck.app.BuildConfig
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.contracts.AccessChangeReason
import com.glueck.app.core.contracts.AccessChangedEvent
import com.glueck.app.core.contracts.AccessChecker
import com.glueck.app.core.contracts.AccessDecision
import com.glueck.app.core.contracts.CallContextRef
import com.glueck.app.core.contracts.CallDecision
import com.glueck.app.core.contracts.CallPolicy
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.GrantStatus
import com.glueck.app.core.contracts.ProfileGrant
import com.glueck.app.core.data.DataSourceMode
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.tasks.await
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Firestore-backed representation of a `/call_policies/{policyId}` document.
 */
data class CallPolicyRecord(
    val callerAccountId: String,
    val calleeAccountId: String,
    val profileId: String,
    val policy: CallPolicy,
    val updatedAtEpochMillis: Long,
)

/**
 * Remote data-access abstraction for C02 Firestore collections (`profile_grants` & `call_policies`),
 * allowing [FirestoreAccessChecker] to run both on real Firebase/Emulator and in deterministic JVM tests.
 */
interface AccessGrantRemoteSource {
    suspend fun getGrant(profileId: String, granteeAccountId: String): Result<ProfileGrant?>
    suspend fun listActiveGrants(granteeAccountId: String): Result<List<ProfileGrant>>
    suspend fun findCallPolicies(callerAccountId: String, calleeAccountId: String): Result<List<CallPolicyRecord>>
    fun observeGrantsForActor(actorId: String): Flow<List<ProfileGrant>>
    fun observeCallPoliciesForActor(actorId: String): Flow<List<CallPolicyRecord>>
}

/**
 * Production & Emulator [AccessChecker] backed by Cloud Firestore (C02).
 *
 * Security invariants:
 * - Actor identity is checked by UID (and optional [authenticatedUidProvider] fail-closed check).
 * - TTL windows are evaluated against server UTC epoch millis (`serverNowEpochMillis` or server-aligned clock).
 * - [CallPolicy] queries `/call_policies` strictly independently from `/profile_grants` health/medication/inventory scopes.
 * - [observeAccessChanged] broadcasts both real-time revocation/scope mutations and automatic per-subscriber TTL expiration.
 */
@Singleton
class FirestoreAccessChecker internal constructor(
    private val remoteSource: AccessGrantRemoteSource,
    private val serverClock: () -> Long,
    private val authenticatedUidProvider: () -> String?,
) : AccessChecker {

    @Inject
    constructor(
        remoteSource: AccessGrantRemoteSource,
    ) : this(
        remoteSource = remoteSource,
        serverClock = { System.currentTimeMillis() },
        authenticatedUidProvider = { null },
    )

    private val eventSeq = AtomicLong(0L)

    override suspend fun checkAccess(
        actorId: String,
        profileId: String,
        scope: CareScope,
        action: CareAction,
        engagementId: String?,
        serverNowEpochMillis: Long?,
    ): Result<AccessDecision> {
        validateActorUid(actorId)?.let { return Result.failure(it) }
        if (profileId.isBlank()) {
            return Result.failure(ContractError.Forbidden("Blank target profile/household ID"))
        }

        val grant = remoteSource.getGrant(profileId, actorId).getOrElse { err ->
            return Result.failure(err)
        } ?: return Result.failure(
            ContractError.Forbidden("No grant found for actor=$actorId on target=$profileId"),
        )

        if (grant.granteeAccountId != actorId || grant.profileId != profileId) {
            return Result.failure(ContractError.Forbidden("Grant identity mismatch"))
        }
        if (engagementId != null && grant.engagementId != engagementId) {
            return Result.failure(ContractError.Forbidden("Grant engagement mismatch"))
        }

        val now = serverNowEpochMillis ?: serverClock()
        return when (resolveEffectiveStatus(grant, now)) {
            GrantStatus.EXPIRED -> Result.failure(
                ContractError.Expired("Grant ${grant.grantId} has expired"),
            )

            GrantStatus.REVOKED, GrantStatus.PENDING_EFFECTIVE -> Result.failure(
                ContractError.Forbidden("Grant ${grant.grantId} is not active"),
            )

            GrantStatus.ACTIVE -> {
                val allowedActions = grant.scopes[scope].orEmpty()
                if (action in allowedActions) {
                    Result.success(
                        AccessDecision(
                            grantId = grant.grantId,
                            actorId = actorId,
                            profileId = profileId,
                            role = grant.role,
                            scope = scope,
                            action = action,
                            evaluatedAtEpochMillis = now,
                            grantRevision = grant.revision,
                            isSimulated = false,
                        ),
                    )
                } else {
                    Result.failure(
                        ContractError.Forbidden("Actor=$actorId lacks $action on $scope for target=$profileId"),
                    )
                }
            }
        }
    }

    override suspend fun listVisibleProfiles(
        actorId: String,
        requiredScope: CareScope?,
        serverNowEpochMillis: Long?,
    ): Result<List<ProfileGrant>> {
        validateActorUid(actorId)?.let { return Result.failure(it) }

        val now = serverNowEpochMillis ?: serverClock()
        val grants = remoteSource.listActiveGrants(actorId).getOrElse { err ->
            return Result.failure(err)
        }
        val active = grants.filter { grant ->
            grant.granteeAccountId == actorId &&
                resolveEffectiveStatus(grant, now) == GrantStatus.ACTIVE &&
                (requiredScope == null || grant.scopes.containsKey(requiredScope))
        }
        return Result.success(active)
    }

    override suspend fun canCall(
        callerAccountId: String,
        calleeAccountId: String,
        context: CallContextRef?,
        serverNowEpochMillis: Long?,
    ): Result<CallDecision> {
        validateActorUid(callerAccountId)?.let { return Result.failure(it) }
        if (calleeAccountId.isBlank() || callerAccountId == calleeAccountId) {
            return Result.failure(ContractError.Forbidden("Invalid callee account"))
        }

        val policies = remoteSource.findCallPolicies(callerAccountId, calleeAccountId).getOrElse { err ->
            return Result.failure(err)
        }
        val filtered = policies.filter { record ->
            (context?.profileId == null || record.profileId == context.profileId) &&
                (context?.engagementId == null || record.policy.engagementId == null || record.policy.engagementId == context.engagementId)
        }
        if (filtered.isEmpty()) {
            return Result.failure(
                ContractError.Forbidden("No CallPolicy found between $callerAccountId and $calleeAccountId"),
            )
        }

        val now = serverNowEpochMillis ?: serverClock()
        var sawExpired = false
        for (record in filtered) {
            val policy = record.policy
            if (policy.isRevoked) continue
            if (now < policy.effectiveFromEpochMillis) continue
            if (policy.expiresAtEpochMillis != null && now >= policy.expiresAtEpochMillis) {
                sawExpired = true
                continue
            }
            if (!policy.canInitiate || (!policy.allowedAudio && !policy.allowedVideo)) continue

            return Result.success(
                CallDecision(
                    policyId = policy.policyId,
                    callerAccountId = callerAccountId,
                    calleeAccountId = calleeAccountId,
                    allowedAudio = policy.allowedAudio,
                    allowedVideo = policy.allowedVideo,
                    evaluatedAtEpochMillis = now,
                    isSimulated = false,
                ),
            )
        }

        return if (sawExpired) {
            Result.failure(ContractError.Expired("CallPolicy between $callerAccountId and $calleeAccountId expired"))
        } else {
            Result.failure(ContractError.Forbidden("CallPolicy does not permit calling"))
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeAccessChanged(actorId: String): Flow<AccessChangedEvent> {
        if (actorId.isBlank()) return emptyFlow()

        return flow {
            val latestGrants = MutableStateFlow<List<ProfileGrant>>(emptyList())
            val latestPolicies = MutableStateFlow<List<CallPolicyRecord>>(emptyList())
            val localEmittedExpiryKeys = mutableSetOf<String>()

            val grantDiffFlow = flow {
                var initialized = false
                var previousById = emptyMap<String, ProfileGrant>()
                remoteSource.observeGrantsForActor(actorId)
                    .onEach { latestGrants.value = it }
                    .collect { currentList ->
                        val currentById = currentList.associateBy { it.grantId }
                        if (!initialized) {
                            initialized = true
                            previousById = currentById
                            return@collect
                        }
                        val now = serverClock()
                        for ((grantId, current) in currentById) {
                            val prev = previousById[grantId]
                            val event = diffGrantTransition(actorId, prev, current, now)
                            if (event != null) emit(event)
                        }
                        for ((grantId, prev) in previousById) {
                            if (grantId !in currentById && prev.status != GrantStatus.REVOKED) {
                                emit(
                                    AccessChangedEvent(
                                        eventId = nextEventId(),
                                        actorId = actorId,
                                        profileId = prev.profileId,
                                        grantId = prev.grantId,
                                        reason = AccessChangeReason.FULL_GRANT_REVOKED,
                                        revokedScopes = prev.scopes.keys,
                                        callPolicyRevoked = prev.callPolicy != null,
                                        occurredAtEpochMillis = now,
                                        revision = prev.revision + 1L,
                                    ),
                                )
                            }
                        }
                        previousById = currentById
                    }
            }

            val policyDiffFlow = flow {
                var initialized = false
                var previousById = emptyMap<String, CallPolicyRecord>()
                remoteSource.observeCallPoliciesForActor(actorId)
                    .onEach { latestPolicies.value = it }
                    .collect { currentList ->
                        val currentById = currentList.associateBy { it.policy.policyId }
                        if (!initialized) {
                            initialized = true
                            previousById = currentById
                            return@collect
                        }
                        val now = serverClock()
                        for ((policyId, current) in currentById) {
                            val prev = previousById[policyId]
                            if (prev != null && !prev.policy.isRevoked && current.policy.isRevoked) {
                                emit(
                                    AccessChangedEvent(
                                        eventId = nextEventId(),
                                        actorId = actorId,
                                        profileId = current.profileId,
                                        grantId = policyId,
                                        reason = AccessChangeReason.CALL_POLICY_REVOKED,
                                        callPolicyRevoked = true,
                                        occurredAtEpochMillis = now,
                                        revision = 1L,
                                    ),
                                )
                            }
                        }
                        for ((policyId, prev) in previousById) {
                            if (policyId !in currentById && !prev.policy.isRevoked) {
                                emit(
                                    AccessChangedEvent(
                                        eventId = nextEventId(),
                                        actorId = actorId,
                                        profileId = prev.profileId,
                                        grantId = policyId,
                                        reason = AccessChangeReason.CALL_POLICY_REVOKED,
                                        callPolicyRevoked = true,
                                        occurredAtEpochMillis = now,
                                        revision = 1L,
                                    ),
                                )
                            }
                        }
                        previousById = currentById
                    }
            }

            val expiryFlow = combine(latestGrants, latestPolicies) { grants, policies ->
                grants to policies
            }.flatMapLatest { (grants, policies) ->
                flow {
                    while (true) {
                        val nextDelay = computeNextExpiryDelay(grants, policies, localEmittedExpiryKeys) ?: break
                        if (nextDelay > 0L) {
                            delay(nextDelay)
                        }
                        val now = serverClock()
                        val expired = collectExpiredEvents(actorId, grants, policies, now, localEmittedExpiryKeys)
                        for (event in expired) {
                            emit(event)
                        }
                    }
                }
            }

            emitAll(merge(grantDiffFlow, policyDiffFlow, expiryFlow))
        }
    }

    private fun validateActorUid(actorId: String): ContractError? {
        if (actorId.isBlank()) {
            return ContractError.Unauthenticated("Actor must be authenticated")
        }
        val sessionUid = authenticatedUidProvider()
        if (sessionUid != null && sessionUid != actorId) {
            return ContractError.Forbidden("Actor UID does not match authenticated session")
        }
        return null
    }

    private fun resolveEffectiveStatus(grant: ProfileGrant, serverNow: Long): GrantStatus =
        when {
            grant.status == GrantStatus.REVOKED -> GrantStatus.REVOKED
            grant.status == GrantStatus.EXPIRED -> GrantStatus.EXPIRED
            grant.expiresAtEpochMillis != null && serverNow >= grant.expiresAtEpochMillis ->
                GrantStatus.EXPIRED

            serverNow < grant.effectiveFromEpochMillis ||
                grant.status == GrantStatus.PENDING_EFFECTIVE -> GrantStatus.PENDING_EFFECTIVE

            else -> GrantStatus.ACTIVE
        }

    private fun diffGrantTransition(
        actorId: String,
        prev: ProfileGrant?,
        current: ProfileGrant,
        now: Long,
    ): AccessChangedEvent? {
        if (prev == null) {
            return AccessChangedEvent(
                eventId = nextEventId(),
                actorId = actorId,
                profileId = current.profileId,
                grantId = current.grantId,
                reason = AccessChangeReason.GRANTED,
                occurredAtEpochMillis = now,
                revision = current.revision,
            )
        }
        if (prev.status != GrantStatus.REVOKED && current.status == GrantStatus.REVOKED) {
            return AccessChangedEvent(
                eventId = nextEventId(),
                actorId = actorId,
                profileId = current.profileId,
                grantId = current.grantId,
                reason = AccessChangeReason.FULL_GRANT_REVOKED,
                revokedScopes = prev.scopes.keys,
                callPolicyRevoked = current.callPolicy?.isRevoked == true,
                occurredAtEpochMillis = now,
                revision = current.revision,
            )
        }
        if (prev.status != GrantStatus.EXPIRED && current.status == GrantStatus.EXPIRED) {
            return AccessChangedEvent(
                eventId = nextEventId(),
                actorId = actorId,
                profileId = current.profileId,
                grantId = current.grantId,
                reason = AccessChangeReason.EXPIRED,
                revokedScopes = prev.scopes.keys,
                callPolicyRevoked = prev.callPolicy != null,
                occurredAtEpochMillis = now,
                revision = current.revision,
            )
        }

        val removedScopes = prev.scopes.keys - current.scopes.keys
        val reducedActionScopes = prev.scopes.entries
            .filter { (scope, actions) ->
                scope in current.scopes && (actions - current.scopes[scope].orEmpty()).isNotEmpty()
            }
            .map { it.key }
            .toSet()
        val revokedScopes = removedScopes + reducedActionScopes
        if (revokedScopes.isNotEmpty()) {
            return AccessChangedEvent(
                eventId = nextEventId(),
                actorId = actorId,
                profileId = current.profileId,
                grantId = current.grantId,
                reason = AccessChangeReason.PARTIAL_SCOPE_REVOKED,
                revokedScopes = revokedScopes,
                callPolicyRevoked = false,
                occurredAtEpochMillis = now,
                revision = current.revision,
            )
        }

        if (prev.scopes != current.scopes || prev.expiresAtEpochMillis != current.expiresAtEpochMillis) {
            return AccessChangedEvent(
                eventId = nextEventId(),
                actorId = actorId,
                profileId = current.profileId,
                grantId = current.grantId,
                reason = AccessChangeReason.SCOPE_UPDATED,
                occurredAtEpochMillis = now,
                revision = current.revision,
            )
        }
        return null
    }

    private fun computeNextExpiryDelay(
        grants: List<ProfileGrant>,
        policies: List<CallPolicyRecord>,
        emittedKeys: Set<String>,
    ): Long? {
        val now = serverClock()
        var earliest: Long? = null
        for (grant in grants) {
            if (grant.status == GrantStatus.REVOKED) continue
            val expiresAt = grant.expiresAtEpochMillis ?: continue
            val key = "grant:${grant.grantId}:${grant.revision}"
            if (key in emittedKeys) continue
            if (earliest == null || expiresAt < earliest) earliest = expiresAt
        }
        for (record in policies) {
            if (record.policy.isRevoked) continue
            val expiresAt = record.policy.expiresAtEpochMillis ?: continue
            val key = "policy:${record.policy.policyId}"
            if (key in emittedKeys) continue
            if (earliest == null || expiresAt < earliest) earliest = expiresAt
        }
        return earliest?.let { (it - now).coerceAtLeast(0L) }
    }

    private fun collectExpiredEvents(
        actorId: String,
        grants: List<ProfileGrant>,
        policies: List<CallPolicyRecord>,
        serverNow: Long,
        emittedKeys: MutableSet<String>,
    ): List<AccessChangedEvent> {
        val out = mutableListOf<AccessChangedEvent>()
        for (grant in grants) {
            if (grant.status == GrantStatus.REVOKED) continue
            val expiresAt = grant.expiresAtEpochMillis ?: continue
            val key = "grant:${grant.grantId}:${grant.revision}"
            if (serverNow >= expiresAt && emittedKeys.add(key)) {
                out.add(
                    AccessChangedEvent(
                        eventId = nextEventId(),
                        actorId = actorId,
                        profileId = grant.profileId,
                        grantId = grant.grantId,
                        reason = AccessChangeReason.EXPIRED,
                        revokedScopes = grant.scopes.keys,
                        callPolicyRevoked = grant.callPolicy != null,
                        occurredAtEpochMillis = serverNow,
                        revision = grant.revision,
                    ),
                )
            }
        }
        for (record in policies) {
            if (record.policy.isRevoked) continue
            val expiresAt = record.policy.expiresAtEpochMillis ?: continue
            val key = "policy:${record.policy.policyId}"
            if (serverNow >= expiresAt && emittedKeys.add(key)) {
                out.add(
                    AccessChangedEvent(
                        eventId = nextEventId(),
                        actorId = actorId,
                        profileId = record.profileId,
                        grantId = record.policy.policyId,
                        reason = AccessChangeReason.EXPIRED,
                        callPolicyRevoked = true,
                        occurredAtEpochMillis = serverNow,
                        revision = 1L,
                    ),
                )
            }
        }
        return out
    }

    private fun nextEventId(): String = "evt-fs-${eventSeq.incrementAndGet()}"
}

/**
 * Concrete Firebase Cloud Firestore implementation of [AccessGrantRemoteSource].
 * Connects automatically to the local Firestore Emulator when [DataSourceMode.EMULATOR] is active.
 */
@Singleton
class FirebaseAccessGrantRemoteSource @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val mode: DataSourceMode,
) : AccessGrantRemoteSource {

    private val firestore: FirebaseFirestore by lazy { createConfiguredFirestore() }

    override suspend fun getGrant(profileId: String, granteeAccountId: String): Result<ProfileGrant?> =
        runFirestoreCall {
            val docId = "${profileId}__${granteeAccountId}"
            val snapshot = firestore
                .collection(COLLECTION_PROFILE_GRANTS)
                .document(docId)
                .get(Source.SERVER)
                .await()
            if (!snapshot.exists()) null else snapshot.toProfileGrant()
        }

    override suspend fun listActiveGrants(granteeAccountId: String): Result<List<ProfileGrant>> =
        runFirestoreCall {
            val query = firestore
                .collection(COLLECTION_PROFILE_GRANTS)
                .whereEqualTo(FIELD_GRANTEE_ID, granteeAccountId)
                .whereEqualTo(FIELD_STATUS, GrantStatus.ACTIVE.name)
                .get(Source.SERVER)
                .await()
            query.documents.mapNotNull { it.toProfileGrant() }
        }

    override suspend fun findCallPolicies(
        callerAccountId: String,
        calleeAccountId: String,
    ): Result<List<CallPolicyRecord>> = runFirestoreCall {
        val query = firestore
            .collection(COLLECTION_CALL_POLICIES)
            .whereEqualTo(FIELD_CALLER_ID, callerAccountId)
            .whereEqualTo(FIELD_CALLEE_ID, calleeAccountId)
            .get(Source.SERVER)
            .await()
        query.documents.mapNotNull { it.toCallPolicyRecord() }
    }

    override fun observeGrantsForActor(actorId: String): Flow<List<ProfileGrant>> = callbackFlow {
        val registration = firestore
            .collection(COLLECTION_PROFILE_GRANTS)
            .whereEqualTo(FIELD_GRANTEE_ID, actorId)
            .addSnapshotListener { snapshot, error ->
                if (error != null) return@addSnapshotListener
                val grants = snapshot?.documents?.mapNotNull { it.toProfileGrant() }.orEmpty()
                trySend(grants)
            }
        awaitClose { registration.remove() }
    }

    override fun observeCallPoliciesForActor(actorId: String): Flow<List<CallPolicyRecord>> = callbackFlow {
        val asCaller = MutableStateFlow<List<CallPolicyRecord>>(emptyList())
        val asCallee = MutableStateFlow<List<CallPolicyRecord>>(emptyList())

        val emitMerged = {
            val combined = (asCaller.value + asCallee.value).distinctBy { it.policy.policyId }
            trySend(combined)
        }

        val callerReg = firestore
            .collection(COLLECTION_CALL_POLICIES)
            .whereEqualTo(FIELD_CALLER_ID, actorId)
            .addSnapshotListener { snapshot, error ->
                if (error != null) return@addSnapshotListener
                asCaller.value = snapshot?.documents?.mapNotNull { it.toCallPolicyRecord() }.orEmpty()
                emitMerged()
            }

        val calleeReg = firestore
            .collection(COLLECTION_CALL_POLICIES)
            .whereEqualTo(FIELD_CALLEE_ID, actorId)
            .addSnapshotListener { snapshot, error ->
                if (error != null) return@addSnapshotListener
                asCallee.value = snapshot?.documents?.mapNotNull { it.toCallPolicyRecord() }.orEmpty()
                emitMerged()
            }

        awaitClose {
            callerReg.remove()
            calleeReg.remove()
        }
    }

    private fun createConfiguredFirestore(): FirebaseFirestore {
        val app = if (FirebaseApp.getApps(context).isNotEmpty()) {
            FirebaseApp.getInstance()
        } else if (mode == DataSourceMode.EMULATOR) {
            val options = FirebaseOptions.Builder()
                .setProjectId(EMULATOR_PROJECT_ID)
                .setApplicationId(EMULATOR_APP_ID)
                .setApiKey(EMULATOR_PLACEHOLDER_KEY)
                .build()
            FirebaseApp.initializeApp(context, options)
        } else {
            throw ContractError.NotFound("FirebaseApp is not configured on this device")
        }

        return FirebaseFirestore.getInstance(app).also { db ->
            if (mode == DataSourceMode.EMULATOR) {
                db.useEmulator(BuildConfig.FIREBASE_EMULATOR_HOST, FIRESTORE_EMULATOR_PORT)
            }
        }
    }

    private inline fun <T> runFirestoreCall(block: () -> T): Result<T> = try {
        Result.success(block())
    } catch (error: ContractError) {
        Result.failure(error)
    } catch (error: FirebaseFirestoreException) {
        Result.failure(mapFirestoreError(error))
    } catch (error: Exception) {
        Result.failure(ContractError.Network(error.message ?: "Firestore request failed"))
    }

    private fun mapFirestoreError(error: FirebaseFirestoreException): ContractError =
        when (error.code) {
            FirebaseFirestoreException.Code.UNAUTHENTICATED ->
                ContractError.Unauthenticated(error.message ?: "Unauthenticated")
            FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                ContractError.Forbidden(error.message ?: "Permission denied by Firestore Rules")
            FirebaseFirestoreException.Code.NOT_FOUND ->
                ContractError.NotFound(error.message ?: "Document not found")
            FirebaseFirestoreException.Code.ABORTED,
            FirebaseFirestoreException.Code.FAILED_PRECONDITION,
            -> ContractError.Conflict(message = error.message ?: "Firestore conflict")
            else -> ContractError.Network(error.message ?: "Firestore network/service error")
        }

    private fun DocumentSnapshot.toProfileGrant(): ProfileGrant? {
        val profileId = getString("profileId") ?: return null
        val ownerId = getString("ownerAccountId") ?: return null
        val granteeId = getString(FIELD_GRANTEE_ID) ?: return null
        val role = getString("role")?.let { name -> CareRole.entries.firstOrNull { it.name == name } }
            ?: CareRole.VIEW_ONLY
        val status = getString(FIELD_STATUS)?.let { name -> GrantStatus.entries.firstOrNull { it.name == name } }
            ?: GrantStatus.REVOKED
        val effectiveFrom = readEpochMillis("effectiveFrom") ?: 0L
        val expiresAt = readEpochMillis("expiresAt")
        val updatedAt = readEpochMillis("updatedAt") ?: effectiveFrom
        val revision = getLong("revision") ?: 1L
        val scopes = parseScopes(get("scopes"))

        return ProfileGrant(
            grantId = id,
            profileId = profileId,
            ownerAccountId = ownerId,
            granteeAccountId = granteeId,
            role = role,
            purpose = getString("purpose").orEmpty(),
            scopes = scopes,
            callPolicy = null, // CallPolicy is strictly stored in /call_policies
            engagementId = getString("engagementId"),
            status = status,
            effectiveFromEpochMillis = effectiveFrom,
            expiresAtEpochMillis = expiresAt,
            revision = revision,
            updatedAtEpochMillis = updatedAt,
        )
    }

    private fun DocumentSnapshot.toCallPolicyRecord(): CallPolicyRecord? {
        val callerId = getString(FIELD_CALLER_ID) ?: return null
        val calleeId = getString(FIELD_CALLEE_ID) ?: return null
        val profileId = getString("profileId").orEmpty()
        val effectiveFrom = readEpochMillis("effectiveFrom") ?: 0L
        val expiresAt = readEpochMillis("expiresAt")
        val updatedAt = readEpochMillis("updatedAt") ?: effectiveFrom

        val policy = CallPolicy(
            policyId = id,
            allowedAudio = getBoolean("allowedAudio") ?: true,
            allowedVideo = getBoolean("allowedVideo") ?: true,
            canInitiate = getBoolean("canInitiate") ?: true,
            canReceive = getBoolean("canReceive") ?: true,
            effectiveFromEpochMillis = effectiveFrom,
            expiresAtEpochMillis = expiresAt,
            engagementId = getString("engagementId"),
            isRevoked = getBoolean("isRevoked") ?: false,
        )
        return CallPolicyRecord(
            callerAccountId = callerId,
            calleeAccountId = calleeId,
            profileId = profileId,
            policy = policy,
            updatedAtEpochMillis = updatedAt,
        )
    }

    private fun DocumentSnapshot.readEpochMillis(field: String): Long? =
        when (val raw = get(field)) {
            is Timestamp -> raw.toDate().time
            is Number -> raw.toLong()
            else -> null
        }

    private fun parseScopes(raw: Any?): Map<CareScope, Set<CareAction>> {
        val rawMap = raw as? Map<*, *> ?: return emptyMap()
        val result = linkedMapOf<CareScope, Set<CareAction>>()
        for ((scopeKey, actionsRaw) in rawMap) {
            val scope = CareScope.entries.firstOrNull { it.name == scopeKey?.toString() } ?: continue
            val actionsList = actionsRaw as? Iterable<*> ?: continue
            val actions = actionsList.mapNotNull { item ->
                CareAction.entries.firstOrNull { it.name == item?.toString() }
            }.toSet()
            if (actions.isNotEmpty()) {
                result[scope] = actions
            }
        }
        return result
    }

    private companion object {
        const val COLLECTION_PROFILE_GRANTS = "profile_grants"
        const val COLLECTION_CALL_POLICIES = "call_policies"
        const val FIELD_GRANTEE_ID = "granteeAccountId"
        const val FIELD_STATUS = "status"
        const val FIELD_CALLER_ID = "callerAccountId"
        const val FIELD_CALLEE_ID = "calleeAccountId"
        const val FIRESTORE_EMULATOR_PORT = 8080
        const val EMULATOR_PROJECT_ID = "glueck-app-60a0d"
        const val EMULATOR_APP_ID = "1:000000000000:android:glueckemulator"
        const val EMULATOR_PLACEHOLDER_KEY = "demo-emulator-only"
    }
}
