package com.glueck.app.features.g4_care_coordination.data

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
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Target namespace separating medical profile grants from household grants.
 */
enum class GrantTargetType(val prefix: String) {
    PROFILE("PROFILE"),
    HOUSEHOLD("HOUSEHOLD"),
    ;

    companion object {
        val HOUSEHOLD_SCOPES: Set<CareScope> = setOf(
            CareScope.HOUSEHOLD_INVENTORY,
            CareScope.SHARED_ASSETS,
        )

        fun forScope(scope: CareScope): GrantTargetType =
            if (scope in HOUSEHOLD_SCOPES) HOUSEHOLD else PROFILE

        fun fromRaw(raw: String?): GrantTargetType? =
            entries.firstOrNull { it.name == raw }

        fun buildGrantDocId(
            targetType: GrantTargetType,
            targetId: String,
            granteeAccountId: String,
        ): String = "${targetType.prefix}__${targetId}__${granteeAccountId}"
    }
}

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
    suspend fun getGrant(
        targetType: GrantTargetType,
        profileId: String,
        granteeAccountId: String,
    ): Result<ProfileGrant?>

    suspend fun listActiveGrants(granteeAccountId: String): Result<List<ProfileGrant>>
    suspend fun findCallPolicies(callerAccountId: String, calleeAccountId: String): Result<List<CallPolicyRecord>>
    fun observeGrantsForActor(actorId: String): Flow<List<ProfileGrant>>
    fun observeCallPoliciesForActor(actorId: String): Flow<List<CallPolicyRecord>>
}

/**
 * Production & Emulator [AccessChecker] backed by Cloud Firestore (C02).
 *
 * Security invariants:
 * - Grant IDs and scopes are strictly namespaced by [GrantTargetType] (`PROFILE__` vs `HOUSEHOLD__`).
 * - Authenticated Firebase UID is verified fail-closed both before and after every suspending call.
 * - TTL windows are evaluated against verified server UTC epoch millis (fail-closed if unavailable).
 * - Snapshot listener errors and session sign-out/switch immediately revoke access and tear down listeners.
 * - Renewed [CallPolicy] documents with the same policyId re-arm TTL expiry tracking.
 */
@Singleton
class FirestoreAccessChecker @Inject constructor(
    private val remoteSource: AccessGrantRemoteSource,
    private val serverTimeProvider: ServerTimeProvider,
    private val sessionProvider: AuthenticatedSessionProvider,
) : AccessChecker {

    private val eventSeq = AtomicLong(0L)

    override suspend fun checkAccess(
        actorId: String,
        profileId: String,
        scope: CareScope,
        action: CareAction,
        engagementId: String?,
        serverNowEpochMillis: Long?,
    ): Result<AccessDecision> {
        validateSessionActor(actorId)?.let { return Result.failure(it) }
        if (profileId.isBlank()) {
            return Result.failure(ContractError.Forbidden("Blank target profile/household ID"))
        }

        val targetType = GrantTargetType.forScope(scope)
        val expectedGrantId = GrantTargetType.buildGrantDocId(targetType, profileId, actorId)

        val grant = remoteSource.getGrant(targetType, profileId, actorId).getOrElse { err ->
            return Result.failure(err)
        }
        validateSessionActor(actorId)?.let { return Result.failure(it) }

        if (grant == null) {
            return Result.failure(
                ContractError.Forbidden("No grant found for actor=$actorId on target=$profileId"),
            )
        }
        if (grant.grantId != expectedGrantId || grant.granteeAccountId != actorId || grant.profileId != profileId) {
            return Result.failure(ContractError.Forbidden("Grant identity or namespace mismatch"))
        }
        if (engagementId != null && grant.engagementId != engagementId) {
            return Result.failure(ContractError.Forbidden("Grant engagement mismatch"))
        }

        val now = resolveVerifiedServerNow(actorId, serverNowEpochMillis)
            .getOrElse { return Result.failure(it) }
        validateSessionActor(actorId)?.let { return Result.failure(it) }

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
        validateSessionActor(actorId)?.let { return Result.failure(it) }

        val grants = remoteSource.listActiveGrants(actorId).getOrElse { err ->
            return Result.failure(err)
        }
        validateSessionActor(actorId)?.let { return Result.failure(it) }

        val now = resolveVerifiedServerNow(actorId, serverNowEpochMillis)
            .getOrElse { return Result.failure(it) }
        validateSessionActor(actorId)?.let { return Result.failure(it) }

        val expectedTargetType = requiredScope?.let { GrantTargetType.forScope(it) }
        val active = grants.filter { grant ->
            val matchesNamespace = expectedTargetType == null ||
                    grant.grantId == GrantTargetType.buildGrantDocId(expectedTargetType, grant.profileId, actorId)
            grant.granteeAccountId == actorId &&
                    matchesNamespace &&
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
    ): Result<CallDecision> =
        decideCall(callerAccountId, callerAccountId, calleeAccountId, context, serverNowEpochMillis)

    override suspend fun canReceiveCall(
        callerAccountId: String,
        calleeAccountId: String,
        context: CallContextRef?,
        serverNowEpochMillis: Long?,
    ): Result<CallDecision> =
        decideCall(calleeAccountId, callerAccountId, calleeAccountId, context, serverNowEpochMillis)

    /** [actorId] is the side asking; it must be the signed-in account. */
    private suspend fun decideCall(
        actorId: String,
        callerAccountId: String,
        calleeAccountId: String,
        context: CallContextRef?,
        serverNowEpochMillis: Long?,
    ): Result<CallDecision> {
        validateSessionActor(actorId)?.let { return Result.failure(it) }
        if (callerAccountId.isBlank() || calleeAccountId.isBlank() || callerAccountId == calleeAccountId) {
            return Result.failure(ContractError.Forbidden("Invalid callee account"))
        }

        val policies = remoteSource.findCallPolicies(callerAccountId, calleeAccountId).getOrElse { err ->
            return Result.failure(err)
        }
        validateSessionActor(actorId)?.let { return Result.failure(it) }

        val filtered = policies.filter { record ->
            record.callerAccountId == callerAccountId &&
                    record.calleeAccountId == calleeAccountId &&
                    (context?.profileId == null || record.profileId == context.profileId) &&
                    (context?.engagementId == null ||
                            record.policy.engagementId == null ||
                            record.policy.engagementId == context.engagementId)
        }
        if (filtered.isEmpty()) {
            return Result.failure(
                ContractError.Forbidden("No CallPolicy found between $callerAccountId and $calleeAccountId"),
            )
        }

        val now = resolveVerifiedServerNow(actorId, serverNowEpochMillis)
            .getOrElse { return Result.failure(it) }
        validateSessionActor(actorId)?.let { return Result.failure(it) }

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
    override fun observeAccessChanged(actorId: String): Flow<AccessChangedEvent> = channelFlow {
        validateSessionActor(actorId)?.let { error ->
            close(error)
            return@channelFlow
        }

        val latestGrants = MutableStateFlow<List<ProfileGrant>>(emptyList())
        val latestPolicies = MutableStateFlow<List<CallPolicyRecord>>(emptyList())
        val localEmittedExpiryKeys = mutableSetOf<String>()
        val expiryMutex = Mutex()
        val terminationMutex = Mutex()
        var terminated = false
        var lastVerifiedServerNowMs: Long? = null

        suspend fun requireServerNow(): Long {
            val verified = serverTimeProvider.currentServerTimeMillis(actorId)
                ?: throw ContractError.Network("Unable to verify server time for TTL enforcement")
            lastVerifiedServerNowMs = verified
            return verified
        }

        val initialServerNow = try {
            requireServerNow()
        } catch (error: ContractError) {
            close(error)
            return@channelFlow
        }
        validateSessionActor(actorId)?.let { error ->
            close(error)
            return@channelFlow
        }

        var grantJob: Job? = null
        var policyJob: Job? = null
        var expiryJob: Job? = null
        var authJob: Job? = null

        suspend fun terminateFlow(
            error: ContractError,
            emitRevocation: Boolean,
            callerJob: Job?,
        ) {
            val firstToTerminate = terminationMutex.withLock {
                if (terminated) false else {
                    terminated = true
                    true
                }
            }
            if (!firstToTerminate) return

            if (callerJob !== grantJob) grantJob?.cancel()
            if (callerJob !== policyJob) policyJob?.cancel()
            if (callerJob !== expiryJob) expiryJob?.cancel()
            if (callerJob !== authJob) authJob?.cancel()

            if (emitRevocation) {
                val eventNow = lastVerifiedServerNowMs ?: initialServerNow
                val activeGrants = latestGrants.value.filter { it.status != GrantStatus.REVOKED }
                if (activeGrants.isNotEmpty()) {
                    for (grant in activeGrants) {
                        trySend(
                            AccessChangedEvent(
                                eventId = nextEventId(),
                                actorId = actorId,
                                profileId = grant.profileId,
                                grantId = grant.grantId,
                                reason = AccessChangeReason.FULL_GRANT_REVOKED,
                                revokedScopes = grant.scopes.keys,
                                callPolicyRevoked = true,
                                occurredAtEpochMillis = eventNow,
                                revision = grant.revision + 1L,
                            ),
                        )
                    }
                } else {
                    trySend(
                        AccessChangedEvent(
                            eventId = nextEventId(),
                            actorId = actorId,
                            profileId = "",
                            grantId = "",
                            reason = AccessChangeReason.FULL_GRANT_REVOKED,
                            revokedScopes = emptySet(),
                            callPolicyRevoked = true,
                            occurredAtEpochMillis = eventNow,
                            revision = 1L,
                        ),
                    )
                }
            }
            close(error)
        }

        authJob = launch(start = CoroutineStart.LAZY) {
            try {
                sessionProvider.observeCurrentUid().collect { uid ->
                    if (uid.isNullOrBlank()) {
                        terminateFlow(
                            error = ContractError.Unauthenticated("Authenticated session ended"),
                            emitRevocation = true,
                            callerJob = coroutineContext[Job],
                        )
                    } else if (uid != actorId) {
                        terminateFlow(
                            error = ContractError.Forbidden("Authenticated session switched from $actorId to $uid"),
                            emitRevocation = true,
                            callerJob = coroutineContext[Job],
                        )
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                val mapped = error as? ContractError
                    ?: ContractError.Unauthenticated(error.message ?: "Auth state listener failed")
                terminateFlow(
                    error = mapped,
                    emitRevocation = true,
                    callerJob = coroutineContext[Job],
                )
            }
        }

        grantJob = launch(start = CoroutineStart.LAZY) {
            var initialized = false
            var previousById = emptyMap<String, ProfileGrant>()
            try {
                remoteSource.observeGrantsForActor(actorId).collect { rawList ->
                    validateSessionActor(actorId)?.let { throw it }
                    val currentList = rawList.filter { it.granteeAccountId == actorId }
                    val now = requireServerNow()
                    expiryMutex.withLock {
                        pruneStaleGrantExpiryKeys(currentList, now, localEmittedExpiryKeys)
                    }
                    latestGrants.value = currentList

                    val currentById = currentList.associateBy { it.grantId }
                    if (!initialized) {
                        initialized = true
                        previousById = currentById
                        return@collect
                    }
                    for ((grantId, current) in currentById) {
                        val prev = previousById[grantId]
                        val event = diffGrantTransition(actorId, prev, current, now)
                        if (event != null) send(event)
                    }
                    for ((grantId, prev) in previousById) {
                        if (grantId !in currentById && prev.status != GrantStatus.REVOKED) {
                            send(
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
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                val mapped = error as? ContractError
                    ?: ContractError.Network(error.message ?: "Grant listener terminated")
                val shouldRevoke = mapped is ContractError.Forbidden || mapped is ContractError.Unauthenticated
                terminateFlow(mapped, emitRevocation = shouldRevoke, callerJob = coroutineContext[Job])
            }
        }

        policyJob = launch(start = CoroutineStart.LAZY) {
            var initialized = false
            var previousById = emptyMap<String, CallPolicyRecord>()
            try {
                remoteSource.observeCallPoliciesForActor(actorId).collect { rawList ->
                    validateSessionActor(actorId)?.let { throw it }
                    val currentList = rawList.filter {
                        it.callerAccountId == actorId || it.calleeAccountId == actorId
                    }
                    val now = requireServerNow()
                    expiryMutex.withLock {
                        pruneStalePolicyExpiryKeys(currentList, now, localEmittedExpiryKeys)
                    }
                    latestPolicies.value = currentList

                    val currentById = currentList.associateBy { it.policy.policyId }
                    if (!initialized) {
                        initialized = true
                        previousById = currentById
                        return@collect
                    }
                    for ((policyId, current) in currentById) {
                        val prev = previousById[policyId]
                        if (prev != null && !prev.policy.isRevoked && current.policy.isRevoked) {
                            send(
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
                            send(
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
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                val mapped = error as? ContractError
                    ?: ContractError.Network(error.message ?: "CallPolicy listener terminated")
                val shouldRevoke = mapped is ContractError.Forbidden || mapped is ContractError.Unauthenticated
                terminateFlow(mapped, emitRevocation = shouldRevoke, callerJob = coroutineContext[Job])
            }
        }

        expiryJob = launch(start = CoroutineStart.LAZY) {
            try {
                combine(latestGrants, latestPolicies) { grants, policies ->
                    grants to policies
                }.collectLatest { (grants, policies) ->
                    while (true) {
                        val now = requireServerNow()
                        validateSessionActor(actorId)?.let { throw it }
                        val nextDelay = expiryMutex.withLock {
                            computeNextExpiryDelay(grants, policies, now, localEmittedExpiryKeys)
                        } ?: break
                        if (nextDelay > 0L) {
                            delay(nextDelay)
                        }
                        val afterDelayNow = requireServerNow()
                        validateSessionActor(actorId)?.let { throw it }
                        val expired = expiryMutex.withLock {
                            collectExpiredEvents(actorId, grants, policies, afterDelayNow, localEmittedExpiryKeys)
                        }
                        for (event in expired) {
                            send(event)
                        }
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                val mapped = error as? ContractError
                    ?: ContractError.Network(error.message ?: "Expiry tracking terminated")
                val shouldRevoke = mapped is ContractError.Forbidden || mapped is ContractError.Unauthenticated
                terminateFlow(mapped, emitRevocation = shouldRevoke, callerJob = coroutineContext[Job])
            }
        }

        authJob.start()
        grantJob.start()
        policyJob.start()
        expiryJob.start()

        awaitClose {
            authJob.cancel()
            grantJob.cancel()
            policyJob.cancel()
            expiryJob.cancel()
        }
    }

    private fun validateSessionActor(actorId: String): ContractError? {
        if (actorId.isBlank()) {
            return ContractError.Unauthenticated("Actor must be authenticated")
        }
        if (actorId != actorId.trim() || '/' in actorId || actorId == ".." || actorId == ".") {
            return ContractError.Forbidden("Malformed actor UID")
        }
        val currentUid = sessionProvider.currentUid()
        if (currentUid.isNullOrBlank()) {
            return ContractError.Unauthenticated("No active authenticated session")
        }
        if (currentUid != actorId) {
            return ContractError.Forbidden("Actor UID ($actorId) does not match authenticated session")
        }
        return null
    }

    private suspend fun resolveVerifiedServerNow(
        actorId: String,
        serverNowEpochMillis: Long?,
    ): Result<Long> {
        val verifiedNow = serverNowEpochMillis
            ?: serverTimeProvider.currentServerTimeMillis(actorId)
            ?: return Result.failure(
                ContractError.Network("Unable to verify server time for TTL enforcement"),
            )
        return Result.success(verifiedNow)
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

    private fun buildGrantExpiryKey(grant: ProfileGrant): String {
        val expiresAt = grant.expiresAtEpochMillis ?: 0L
        return "grant:${grant.grantId}:${grant.revision}:$expiresAt"
    }

    private fun buildPolicyExpiryKey(record: CallPolicyRecord): String {
        val expiresAt = record.policy.expiresAtEpochMillis ?: 0L
        return "policy:${record.policy.policyId}:$expiresAt:${record.updatedAtEpochMillis}"
    }

    private fun pruneStaleGrantExpiryKeys(
        grants: List<ProfileGrant>,
        nowMs: Long,
        emittedKeys: MutableSet<String>,
    ) {
        for (grant in grants) {
            val expiresAt = grant.expiresAtEpochMillis ?: continue
            if (grant.status != GrantStatus.REVOKED && expiresAt > nowMs) {
                val prefix = "grant:${grant.grantId}:"
                val currentKey = buildGrantExpiryKey(grant)
                emittedKeys.removeAll { key -> key.startsWith(prefix) && key != currentKey }
            }
        }
    }

    private fun pruneStalePolicyExpiryKeys(
        policies: List<CallPolicyRecord>,
        nowMs: Long,
        emittedKeys: MutableSet<String>,
    ) {
        for (record in policies) {
            val expiresAt = record.policy.expiresAtEpochMillis ?: continue
            if (!record.policy.isRevoked && expiresAt > nowMs) {
                val prefix = "policy:${record.policy.policyId}:"
                val currentKey = buildPolicyExpiryKey(record)
                emittedKeys.removeAll { key -> key.startsWith(prefix) && key != currentKey }
            }
        }
    }

    private fun computeNextExpiryDelay(
        grants: List<ProfileGrant>,
        policies: List<CallPolicyRecord>,
        now: Long,
        emittedKeys: Set<String>,
    ): Long? {
        var earliest: Long? = null
        for (grant in grants) {
            if (grant.status == GrantStatus.REVOKED) continue
            val expiresAt = grant.expiresAtEpochMillis ?: continue
            val key = buildGrantExpiryKey(grant)
            if (key in emittedKeys) continue
            if (earliest == null || expiresAt < earliest) earliest = expiresAt
        }
        for (record in policies) {
            if (record.policy.isRevoked) continue
            val expiresAt = record.policy.expiresAtEpochMillis ?: continue
            val key = buildPolicyExpiryKey(record)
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
            val key = buildGrantExpiryKey(grant)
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
            val key = buildPolicyExpiryKey(record)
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
    private val clients: G4FirebaseClients,
) : AccessGrantRemoteSource {

    private val firestore: FirebaseFirestore
        get() = clients.firestore

    override suspend fun getGrant(
        targetType: GrantTargetType,
        profileId: String,
        granteeAccountId: String,
    ): Result<ProfileGrant?> =
        runFirestoreCall {
            val docId = GrantTargetType.buildGrantDocId(targetType, profileId, granteeAccountId)
            val snapshot = firestore
                .collection(COLLECTION_PROFILE_GRANTS)
                .document(docId)
                .get(Source.SERVER)
                .await()
            if (!snapshot.exists()) null else snapshot.toProfileGrant(expectedTargetType = targetType)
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
                if (error != null) {
                    close(mapFirestoreError(error))
                    return@addSnapshotListener
                }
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
                if (error != null) {
                    close(mapFirestoreError(error))
                    return@addSnapshotListener
                }
                asCaller.value = snapshot?.documents?.mapNotNull { it.toCallPolicyRecord() }.orEmpty()
                emitMerged()
            }

        val calleeReg = firestore
            .collection(COLLECTION_CALL_POLICIES)
            .whereEqualTo(FIELD_CALLEE_ID, actorId)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(mapFirestoreError(error))
                    return@addSnapshotListener
                }
                asCallee.value = snapshot?.documents?.mapNotNull { it.toCallPolicyRecord() }.orEmpty()
                emitMerged()
            }

        awaitClose {
            callerReg.remove()
            calleeReg.remove()
        }
    }

    private inline fun <T> runFirestoreCall(block: () -> T): Result<T> = try {
        Result.success(block())
    } catch (error: CancellationException) {
        throw error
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

    private fun DocumentSnapshot.toProfileGrant(
        expectedTargetType: GrantTargetType? = null,
    ): ProfileGrant? {
        val profileId = getString("profileId") ?: return null
        val ownerId = getString("ownerAccountId") ?: return null
        val granteeId = getString(FIELD_GRANTEE_ID) ?: return null
        val targetType = GrantTargetType.fromRaw(getString(FIELD_TARGET_TYPE)) ?: return null
        if (expectedTargetType != null && targetType != expectedTargetType) return null
        if (id != GrantTargetType.buildGrantDocId(targetType, profileId, granteeId)) return null

        val role = getString("role")?.let { name -> CareRole.entries.firstOrNull { it.name == name } }
            ?: CareRole.VIEW_ONLY
        val status = getString(FIELD_STATUS)?.let { name -> GrantStatus.entries.firstOrNull { it.name == name } }
            ?: GrantStatus.REVOKED
        val effectiveFrom = readEpochMillis("effectiveFrom") ?: 0L
        val expiresAt = readEpochMillis("expiresAt")
        val updatedAt = readEpochMillis("updatedAt") ?: effectiveFrom
        val revision = getLong("revision") ?: 1L
        val scopes = parseScopes(get("scopes"), targetType)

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

    private fun parseScopes(
        raw: Any?,
        targetType: GrantTargetType,
    ): Map<CareScope, Set<CareAction>> {
        val rawMap = raw as? Map<*, *> ?: return emptyMap()
        val result = linkedMapOf<CareScope, Set<CareAction>>()
        for ((scopeKey, actionsRaw) in rawMap) {
            val scope = CareScope.entries.firstOrNull { it.name == scopeKey?.toString() } ?: continue
            if (GrantTargetType.forScope(scope) != targetType) continue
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
        const val FIELD_TARGET_TYPE = "targetType"
        const val FIELD_GRANTEE_ID = "granteeAccountId"
        const val FIELD_STATUS = "status"
        const val FIELD_CALLER_ID = "callerAccountId"
        const val FIELD_CALLEE_ID = "calleeAccountId"
    }
}
