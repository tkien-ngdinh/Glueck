package com.glueck.app.features.g4_care_coordination.data

import com.glueck.app.core.contracts.AccessChangeReason
import com.glueck.app.core.contracts.AccessChangedEvent
import com.glueck.app.core.contracts.AccessChecker
import com.glueck.app.core.contracts.AccessDecision
import com.glueck.app.core.contracts.CallContextRef
import com.glueck.app.core.contracts.CallDecision
import com.glueck.app.core.contracts.CallPolicy
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.GrantStatus
import com.glueck.app.core.contracts.ProfileGrant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.emitAll
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

/**
 * In-memory fake implementation of [AccessChecker] for Week 1 parallel development and unit tests.
 *
 * Pre-seeds realistic grants for all 5 [CareRole]s, enforces server-time expiration checks,
 * decouples [CallPolicy] and [CareScope.HOUSEHOLD_INVENTORY] from medical profile scopes,
 * and broadcasts [AccessChangedEvent] on grant or call policy mutations.
 *
 * All decisions returned by this implementation set `isSimulated = true`.
 */
@Singleton
class FakeAccessChecker internal constructor(
    private val clock: () -> Long,
    seedDefaults: Boolean = true,
) : AccessChecker {

    /**
     * Default constructor used by Hilt DI; reads current UTC epoch millis from the system clock.
     */
    @Inject
    constructor() : this(clock = { System.currentTimeMillis() }, seedDefaults = true)

    private val mutex = Mutex()
    private val eventSeq = AtomicLong(0L)
    private val grantsById = LinkedHashMap<String, ProfileGrant>()
    private val callPoliciesByPair = LinkedHashMap<Pair<String, String>, CallPolicy>()
    private val accessEvents = MutableSharedFlow<AccessChangedEvent>(extraBufferCapacity = 64)
    private val stateVersion = MutableStateFlow(0L)

    init {
        if (seedDefaults) {
            seedDefaultData()
        }
    }

    /**
     * Checks whether [actorId] has an active, non-expired grant permitting [action] on [scope]
     * for [profileId]. Evaluates against [serverNowEpochMillis] (or the injected [clock]).
     *
     * @param actorId Authenticated account ID; blank fails with [ContractError.Unauthenticated].
     * @param profileId Target profile ID or household ID.
     * @param scope Domain scope requested.
     * @param action Operation requested within [scope].
     * @param engagementId Optional support engagement ID for C10-scoped grants.
     * @param serverNowEpochMillis Optional server UTC epoch millis override.
     * @return [Result.success] with [AccessDecision] or [Result.failure] with [ContractError].
     */
    override suspend fun checkAccess(
        actorId: String,
        profileId: String,
        scope: CareScope,
        action: CareAction,
        engagementId: String?,
        serverNowEpochMillis: Long?,
    ): Result<AccessDecision> {
        if (actorId.isBlank()) {
            return Result.failure(ContractError.Unauthenticated("Actor must be authenticated"))
        }

        val now = serverNowEpochMillis ?: clock()
        return mutex.withLock {
            val candidates = grantsById.values.filter {
                it.granteeAccountId == actorId && it.profileId == profileId
            }
            if (candidates.isEmpty()) {
                return@withLock Result.failure(
                    ContractError.Forbidden("No grant found for actor=$actorId on profile=$profileId"),
                )
            }

            val engagementMatches = if (engagementId != null) {
                candidates.filter { it.engagementId == engagementId }
            } else {
                candidates
            }
            if (engagementMatches.isEmpty()) {
                return@withLock Result.failure(
                    ContractError.Forbidden("Grant does not match engagement=$engagementId"),
                )
            }

            var sawExpired = false
            for (grant in engagementMatches) {
                if (grant.role == CareRole.EXTERNAL_HELPER &&
                    engagementId != null &&
                    grant.engagementId != engagementId
                ) {
                    continue
                }

                when (resolveEffectiveStatus(grant, now)) {
                    GrantStatus.EXPIRED -> {
                        sawExpired = true
                        continue
                    }

                    GrantStatus.REVOKED, GrantStatus.PENDING_EFFECTIVE -> continue

                    GrantStatus.ACTIVE -> {
                        val allowedActions = grant.scopes[scope].orEmpty()
                        if (action in allowedActions) {
                            return@withLock Result.success(
                                AccessDecision(
                                    grantId = grant.grantId,
                                    actorId = actorId,
                                    profileId = profileId,
                                    role = grant.role,
                                    scope = scope,
                                    action = action,
                                    evaluatedAtEpochMillis = now,
                                    grantRevision = grant.revision,
                                    isSimulated = true,
                                ),
                            )
                        }
                    }
                }
            }

            if (sawExpired) {
                Result.failure(ContractError.Expired("Grant for profile=$profileId has expired"))
            } else {
                Result.failure(
                    ContractError.Forbidden(
                        "Actor=$actorId lacks $action on $scope for profile=$profileId",
                    ),
                )
            }
        }
    }

    /**
     * Lists all currently active [ProfileGrant]s visible to [actorId], optionally filtered by [requiredScope].
     *
     * @param actorId Authenticated account ID; blank fails with [ContractError.Unauthenticated].
     * @param requiredScope Optional scope filter.
     * @param serverNowEpochMillis Optional server UTC epoch millis override.
     * @return [Result.success] containing active grants or [Result.failure] with [ContractError.Unauthenticated].
     */
    override suspend fun listVisibleProfiles(
        actorId: String,
        requiredScope: CareScope?,
        serverNowEpochMillis: Long?,
    ): Result<List<ProfileGrant>> {
        if (actorId.isBlank()) {
            return Result.failure(ContractError.Unauthenticated("Actor must be authenticated"))
        }

        val now = serverNowEpochMillis ?: clock()
        return mutex.withLock {
            val activeGrants = grantsById.values.filter { grant ->
                grant.granteeAccountId == actorId &&
                        resolveEffectiveStatus(grant, now) == GrantStatus.ACTIVE &&
                        (requiredScope == null || grant.scopes.containsKey(requiredScope))
            }
            Result.success(activeGrants)
        }
    }

    /**
     * Lists all grants (across all roles and statuses) attached to [profileId] for S02 owner management UI.
     *
     * @param profileId Target profile ID (or household ID).
     * @param serverNowEpochMillis Optional server UTC epoch millis used to compute effective status.
     * @return Grants sorted by role order and grantId with effective status resolved against [serverNowEpochMillis].
     */
    suspend fun listGrantsForProfile(
        profileId: String,
        serverNowEpochMillis: Long? = null,
    ): List<ProfileGrant> {
        val now = serverNowEpochMillis ?: clock()
        return mutex.withLock {
            grantsById.values
                .filter { it.profileId == profileId }
                .map { grant -> grant.copy(status = resolveEffectiveStatus(grant, now)) }
                .sortedWith(compareBy({ it.role.ordinal }, { it.grantId }))
        }
    }

    /**
     * Evaluates 1-1 call permission between [callerAccountId] and [calleeAccountId] using
     * an active [CallPolicy], completely independent of health-data read scopes.
     *
     * @param callerAccountId Authenticated caller account ID.
     * @param calleeAccountId Target callee account ID.
     * @param context Optional call context (channel, profile, engagement).
     * @param serverNowEpochMillis Optional server UTC epoch millis override.
     * @return [Result.success] with [CallDecision] or [Result.failure] with [ContractError].
     */
    override suspend fun canCall(
        callerAccountId: String,
        calleeAccountId: String,
        context: CallContextRef?,
        serverNowEpochMillis: Long?,
    ): Result<CallDecision> {
        if (callerAccountId.isBlank()) {
            return Result.failure(ContractError.Unauthenticated("Caller must be authenticated"))
        }
        if (calleeAccountId.isBlank() || callerAccountId == calleeAccountId) {
            return Result.failure(ContractError.Forbidden("Invalid callee account"))
        }

        val now = serverNowEpochMillis ?: clock()
        return mutex.withLock {
            val policy = findMatchingCallPolicyLocked(callerAccountId, calleeAccountId, context)
                ?: return@withLock Result.failure(
                    ContractError.Forbidden(
                        "No CallPolicy found between $callerAccountId and $calleeAccountId",
                    ),
                )

            if (policy.isRevoked) {
                return@withLock Result.failure(ContractError.Forbidden("CallPolicy has been revoked"))
            }
            if (now < policy.effectiveFromEpochMillis) {
                return@withLock Result.failure(ContractError.Forbidden("CallPolicy is not yet effective"))
            }
            if (policy.expiresAtEpochMillis != null && now >= policy.expiresAtEpochMillis) {
                return@withLock Result.failure(ContractError.Expired("CallPolicy has expired"))
            }
            if (!policy.canInitiate || (!policy.allowedAudio && !policy.allowedVideo)) {
                return@withLock Result.failure(
                    ContractError.Forbidden("CallPolicy does not allow initiating a call"),
                )
            }
            if (context?.engagementId != null &&
                policy.engagementId != null &&
                policy.engagementId != context.engagementId
            ) {
                return@withLock Result.failure(
                    ContractError.Forbidden("CallPolicy engagement mismatch"),
                )
            }

            Result.success(
                CallDecision(
                    policyId = policy.policyId,
                    callerAccountId = callerAccountId,
                    calleeAccountId = calleeAccountId,
                    allowedAudio = policy.allowedAudio,
                    allowedVideo = policy.allowedVideo,
                    evaluatedAtEpochMillis = now,
                    isSimulated = true,
                ),
            )
        }
    }

    /** The fake has no auth session, so both sides of a call get the same answer. */
    override suspend fun canReceiveCall(
        callerAccountId: String,
        calleeAccountId: String,
        context: CallContextRef?,
        serverNowEpochMillis: Long?,
    ): Result<CallDecision> = canCall(callerAccountId, calleeAccountId, context, serverNowEpochMillis)

    /**
     * Observes real-time [AccessChangedEvent]s targeted at [actorId], including automatic
     * [AccessChangeReason.EXPIRED] emissions when grant or standalone call policy TTLs elapse on [clock].
     * Each subscriber tracks its own emitted expiry keys so concurrent collectors never starve one another.
     *
     * @param actorId Authenticated account ID to filter events for.
     * @return [Flow] emitting permission changes and TTL expirations for [actorId].
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeAccessChanged(actorId: String): Flow<AccessChangedEvent> {
        val mutationFlow = accessEvents.filter { it.actorId == actorId }
        val expiryFlow = flow {
            val localEmittedKeys = mutableSetOf<String>()
            emitAll(
                stateVersion.flatMapLatest {
                    flow {
                        while (true) {
                            val nextDelayMillis = computeNextExpiryDelayMillis(actorId, localEmittedKeys) ?: break
                            if (nextDelayMillis > 0L) {
                                delay(nextDelayMillis)
                            }
                            val expiredEvents = collectNewlyExpiredEvents(actorId, clock(), localEmittedKeys)
                            for (event in expiredEvents) {
                                emit(event)
                            }
                        }
                    }
                },
            )
        }
        return merge(mutationFlow, expiryFlow)
    }

    /**
     * Inserts or updates a [ProfileGrant] in the fake store and emits an [AccessChangedEvent].
     *
     * @param grant Grant to store.
     * @param reason Event reason to broadcast.
     */
    suspend fun upsertGrant(
        grant: ProfileGrant,
        reason: AccessChangeReason = AccessChangeReason.GRANTED,
    ) {
        val event = mutex.withLock {
            grantsById[grant.grantId] = grant
            grant.callPolicy?.let { policy ->
                callPoliciesByPair[grant.granteeAccountId to grant.ownerAccountId] = policy
                callPoliciesByPair[grant.ownerAccountId to grant.granteeAccountId] = policy
            }
            stateVersion.value += 1L
            AccessChangedEvent(
                eventId = nextEventId(),
                actorId = grant.granteeAccountId,
                profileId = grant.profileId,
                grantId = grant.grantId,
                reason = reason,
                occurredAtEpochMillis = clock(),
                revision = grant.revision,
            )
        }
        accessEvents.emit(event)
    }

    /**
     * Registers a standalone [CallPolicy] between two accounts without granting any health scopes.
     *
     * @param callerAccountId Caller account ID.
     * @param calleeAccountId Callee account ID.
     * @param policy Call authorization policy.
     */
    suspend fun upsertCallPolicy(
        callerAccountId: String,
        calleeAccountId: String,
        policy: CallPolicy,
    ) {
        mutex.withLock {
            callPoliciesByPair[callerAccountId to calleeAccountId] = policy
            stateVersion.value += 1L
        }
    }

    /**
     * Partially revokes specific [scopesToRevoke] from an existing grant while preserving remaining scopes.
     * Emits [AccessChangeReason.PARTIAL_SCOPE_REVOKED] with the revoked scopes.
     *
     * @param grantId Target grant ID.
     * @param scopesToRevoke Set of scopes to remove from the grant.
     * @return Updated [ProfileGrant] or null if [grantId] does not exist.
     */
    suspend fun revokeScopes(
        grantId: String,
        scopesToRevoke: Set<CareScope>,
    ): ProfileGrant? {
        var emittedEvent: AccessChangedEvent? = null
        val updated = mutex.withLock {
            val existing = grantsById[grantId] ?: return@withLock null
            val remainingScopes = existing.scopes.filterKeys { it !in scopesToRevoke }
            val nextRevision = existing.revision + 1L
            val now = clock()
            val nextGrant = existing.copy(
                scopes = remainingScopes,
                revision = nextRevision,
                updatedAtEpochMillis = now,
            )
            grantsById[grantId] = nextGrant
            stateVersion.value += 1L
            emittedEvent = AccessChangedEvent(
                eventId = nextEventId(),
                actorId = existing.granteeAccountId,
                profileId = existing.profileId,
                grantId = grantId,
                reason = AccessChangeReason.PARTIAL_SCOPE_REVOKED,
                revokedScopes = scopesToRevoke,
                callPolicyRevoked = false,
                occurredAtEpochMillis = now,
                revision = nextRevision,
            )
            nextGrant
        }
        emittedEvent?.let { accessEvents.emit(it) }
        return updated
    }

    /**
     * Fully revokes a grant and its attached [CallPolicy], emitting [AccessChangeReason.FULL_GRANT_REVOKED].
     *
     * @param grantId Target grant ID.
     * @param reason Reason for revocation (defaults to [AccessChangeReason.FULL_GRANT_REVOKED]).
     * @return Updated [ProfileGrant] or null if [grantId] does not exist.
     */
    suspend fun revokeGrant(
        grantId: String,
        reason: AccessChangeReason = AccessChangeReason.FULL_GRANT_REVOKED,
    ): ProfileGrant? {
        var emittedEvent: AccessChangedEvent? = null
        val updated = mutex.withLock {
            val existing = grantsById[grantId] ?: return@withLock null
            val now = clock()
            val nextRevision = existing.revision + 1L
            val revokedCallPolicy = existing.callPolicy?.copy(isRevoked = true)
            val nextGrant = existing.copy(
                status = GrantStatus.REVOKED,
                scopes = emptyMap(),
                callPolicy = revokedCallPolicy,
                revision = nextRevision,
                updatedAtEpochMillis = now,
            )
            grantsById[grantId] = nextGrant
            if (revokedCallPolicy != null) {
                callPoliciesByPair[existing.granteeAccountId to existing.ownerAccountId] = revokedCallPolicy
                callPoliciesByPair[existing.ownerAccountId to existing.granteeAccountId] = revokedCallPolicy
            }
            stateVersion.value += 1L
            emittedEvent = AccessChangedEvent(
                eventId = nextEventId(),
                actorId = existing.granteeAccountId,
                profileId = existing.profileId,
                grantId = grantId,
                reason = reason,
                revokedScopes = existing.scopes.keys,
                callPolicyRevoked = revokedCallPolicy != null,
                occurredAtEpochMillis = now,
                revision = nextRevision,
            )
            nextGrant
        }
        emittedEvent?.let { accessEvents.emit(it) }
        return updated
    }

    /**
     * Revokes the [CallPolicy] across all lookup paths (both A->B, B->A directions and any
     * owning [ProfileGrant.callPolicy]) without touching health-data scopes, and broadcasts
     * [AccessChangeReason.CALL_POLICY_REVOKED] to both affected accounts.
     *
     * @param callerAccountId First participant account ID.
     * @param calleeAccountId Second participant account ID.
     * @param profileId Profile ID for event metadata.
     */
    suspend fun revokeCallPolicy(
        callerAccountId: String,
        calleeAccountId: String,
        profileId: String = DEFAULT_PROFILE_ID,
    ) {
        val emittedEvents = mutableListOf<AccessChangedEvent>()
        mutex.withLock {
            val existing = callPoliciesByPair[callerAccountId to calleeAccountId]
                ?: callPoliciesByPair[calleeAccountId to callerAccountId]
                ?: grantsById.values.firstOrNull { grant ->
                    grant.callPolicy != null && (
                            (grant.granteeAccountId == callerAccountId && grant.ownerAccountId == calleeAccountId) ||
                                    (grant.ownerAccountId == callerAccountId && grant.granteeAccountId == calleeAccountId)
                            )
                }?.callPolicy
                ?: return@withLock

            val targetPolicyId = existing.policyId
            val now = clock()
            val affectedActors = linkedSetOf(callerAccountId, calleeAccountId)

            // 1. Revoke all pair entries matching either direction or the same policyId
            for ((pair, policy) in callPoliciesByPair.entries.toList()) {
                val matchesPair = (pair.first == callerAccountId && pair.second == calleeAccountId) ||
                        (pair.first == calleeAccountId && pair.second == callerAccountId)
                if (matchesPair || policy.policyId == targetPolicyId) {
                    callPoliciesByPair[pair] = policy.copy(isRevoked = true)
                    affectedActors.add(pair.first)
                    affectedActors.add(pair.second)
                }
            }

            // 2. Revoke embedded callPolicy inside any matching ProfileGrant
            var resolvedProfileId = profileId
            for ((grantId, grant) in grantsById.entries.toList()) {
                val grantPolicy = grant.callPolicy ?: continue
                val matchesPair = (grant.granteeAccountId == callerAccountId && grant.ownerAccountId == calleeAccountId) ||
                        (grant.ownerAccountId == callerAccountId && grant.granteeAccountId == calleeAccountId)
                if (matchesPair || grantPolicy.policyId == targetPolicyId) {
                    resolvedProfileId = grant.profileId
                    grantsById[grantId] = grant.copy(
                        callPolicy = grantPolicy.copy(isRevoked = true),
                        revision = grant.revision + 1L,
                        updatedAtEpochMillis = now,
                    )
                }
            }

            stateVersion.value += 1L
            for (actor in affectedActors) {
                emittedEvents.add(
                    AccessChangedEvent(
                        eventId = nextEventId(),
                        actorId = actor,
                        profileId = resolvedProfileId,
                        grantId = targetPolicyId,
                        reason = AccessChangeReason.CALL_POLICY_REVOKED,
                        callPolicyRevoked = true,
                        occurredAtEpochMillis = now,
                        revision = 1L,
                    ),
                )
            }
        }
        for (event in emittedEvents) {
            accessEvents.emit(event)
        }
    }

    private suspend fun computeNextExpiryDelayMillis(
        actorId: String,
        localEmittedKeys: Set<String>,
    ): Long? = mutex.withLock {
        val now = clock()
        var earliestExpiry: Long? = null
        val grantEmbeddedPolicyIds = grantsById.values
            .asSequence()
            .filter { it.granteeAccountId == actorId }
            .mapNotNull { it.callPolicy?.policyId }
            .toSet()

        for (grant in grantsById.values) {
            if (grant.granteeAccountId != actorId || grant.status == GrantStatus.REVOKED) continue
            val expiresAt = grant.expiresAtEpochMillis ?: continue
            val key = "grant:${grant.grantId}:${grant.revision}"
            if (key in localEmittedKeys) continue
            if (earliestExpiry == null || expiresAt < earliestExpiry) {
                earliestExpiry = expiresAt
            }
        }

        for ((pair, policy) in callPoliciesByPair) {
            if (pair.first != actorId || policy.isRevoked) continue
            if (policy.policyId in grantEmbeddedPolicyIds) continue
            val expiresAt = policy.expiresAtEpochMillis ?: continue
            val key = "policy:${policy.policyId}:${pair.first}"
            if (key in localEmittedKeys) continue
            if (earliestExpiry == null || expiresAt < earliestExpiry) {
                earliestExpiry = expiresAt
            }
        }

        earliestExpiry?.let { (it - now).coerceAtLeast(0L) }
    }

    private suspend fun collectNewlyExpiredEvents(
        actorId: String,
        serverNow: Long,
        localEmittedKeys: MutableSet<String>,
    ): List<AccessChangedEvent> = mutex.withLock {
        val events = mutableListOf<AccessChangedEvent>()
        val grantEmbeddedPolicyIds = grantsById.values
            .asSequence()
            .filter { it.granteeAccountId == actorId }
            .mapNotNull { it.callPolicy?.policyId }
            .toSet()

        for (grant in grantsById.values) {
            if (grant.granteeAccountId != actorId || grant.status == GrantStatus.REVOKED) continue
            val expiresAt = grant.expiresAtEpochMillis ?: continue
            val key = "grant:${grant.grantId}:${grant.revision}"
            if (serverNow >= expiresAt && localEmittedKeys.add(key)) {
                events.add(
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

        for ((pair, policy) in callPoliciesByPair) {
            if (pair.first != actorId || policy.isRevoked) continue
            if (policy.policyId in grantEmbeddedPolicyIds) continue
            val expiresAt = policy.expiresAtEpochMillis ?: continue
            val key = "policy:${policy.policyId}:${pair.first}"
            if (serverNow >= expiresAt && localEmittedKeys.add(key)) {
                events.add(
                    AccessChangedEvent(
                        eventId = nextEventId(),
                        actorId = actorId,
                        profileId = DEFAULT_PROFILE_ID,
                        grantId = policy.policyId,
                        reason = AccessChangeReason.EXPIRED,
                        callPolicyRevoked = true,
                        occurredAtEpochMillis = serverNow,
                        revision = 1L,
                    ),
                )
            }
        }

        events
    }

    /**
     * Revokes all grants and call policies tied to a closed C10 support engagement.
     *
     * @param engagementId Closed engagement ID.
     */
    suspend fun closeEngagement(engagementId: String) {
        val matchingIds = mutex.withLock {
            grantsById.values
                .filter { it.engagementId == engagementId }
                .map { it.grantId }
        }
        for (grantId in matchingIds) {
            revokeGrant(grantId, reason = AccessChangeReason.ENGAGEMENT_CLOSED)
        }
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

    private fun findMatchingCallPolicyLocked(
        callerAccountId: String,
        calleeAccountId: String,
        context: CallContextRef?,
    ): CallPolicy? {
        val direct = callPoliciesByPair[callerAccountId to calleeAccountId]
        if (direct != null) return direct

        return grantsById.values.firstOrNull { grant ->
            grant.callPolicy != null &&
                    ((grant.granteeAccountId == callerAccountId && grant.ownerAccountId == calleeAccountId) ||
                            (grant.ownerAccountId == callerAccountId && grant.granteeAccountId == calleeAccountId)) &&
                    (context?.profileId == null || grant.profileId == context.profileId)
        }?.callPolicy
    }

    private fun nextEventId(): String = "evt-fake-${eventSeq.incrementAndGet()}"

    private fun seedDefaultData() {
        val now = clock()
        val effectiveFrom = now - ONE_DAY_MILLIS
        val helperExpiresAt = now + SEVEN_DAYS_MILLIS

        // 1. OWNER: full control over own profile and access management
        grantsById[GRANT_OWNER] = ProfileGrant(
            grantId = GRANT_OWNER,
            profileId = DEFAULT_PROFILE_ID,
            ownerAccountId = ACTOR_OWNER,
            granteeAccountId = ACTOR_OWNER,
            role = CareRole.OWNER,
            purpose = "Chủ sở hữu hồ sơ",
            scopes = mapOf(
                CareScope.PROFILE_CORE to setOf(CareAction.READ, CareAction.WRITE, CareAction.EXPORT_REPORT),
                CareScope.MEDICATION to setOf(CareAction.READ, CareAction.WRITE, CareAction.CONFIRM_INTAKE),
                CareScope.VISITS_REPORTS to setOf(CareAction.READ, CareAction.WRITE, CareAction.EXPORT_REPORT),
                CareScope.HEALTH_TRACKING to setOf(CareAction.READ, CareAction.WRITE),
                CareScope.MATERNAL_CHILD to setOf(CareAction.READ, CareAction.WRITE),
                CareScope.VACCINATION to setOf(CareAction.READ, CareAction.WRITE, CareAction.EXPORT_REPORT),
                CareScope.CARE_TASKS_HANDOFF to setOf(CareAction.READ, CareAction.WRITE),
                CareScope.SUPPORT_SHIFTS to setOf(CareAction.READ, CareAction.WRITE),
                CareScope.EMERGENCY_CARD to setOf(CareAction.READ, CareAction.WRITE, CareAction.EXPORT_REPORT),
                CareScope.SHARED_ASSETS to setOf(CareAction.READ, CareAction.WRITE),
                CareScope.LOCATION_SHARING to setOf(CareAction.READ, CareAction.WRITE),
                CareScope.CARE_CHAT to setOf(CareAction.READ, CareAction.WRITE),
                CareScope.ACCESS_MANAGEMENT to setOf(CareAction.READ, CareAction.WRITE, CareAction.MANAGE_GRANT),
            ),
            status = GrantStatus.ACTIVE,
            effectiveFromEpochMillis = effectiveFrom,
            expiresAtEpochMillis = null,
            revision = 1L,
            updatedAtEpochMillis = now,
        )

        // 2. CARE_RECIPIENT: reads own care plan, confirms medication intake, views own grants
        grantsById[GRANT_RECIPIENT] = ProfileGrant(
            grantId = GRANT_RECIPIENT,
            profileId = DEFAULT_PROFILE_ID,
            ownerAccountId = ACTOR_OWNER,
            granteeAccountId = ACTOR_CARE_RECIPIENT,
            role = CareRole.CARE_RECIPIENT,
            purpose = "Người được chăm sóc tự theo dõi và xác nhận thuốc",
            scopes = mapOf(
                CareScope.PROFILE_CORE to setOf(CareAction.READ, CareAction.WRITE),
                CareScope.MEDICATION to setOf(CareAction.READ, CareAction.CONFIRM_INTAKE),
                CareScope.EMERGENCY_CARD to setOf(CareAction.READ, CareAction.EXPORT_REPORT),
                CareScope.CARE_TASKS_HANDOFF to setOf(CareAction.READ, CareAction.WRITE),
                CareScope.CARE_CHAT to setOf(CareAction.READ, CareAction.WRITE),
                CareScope.ACCESS_MANAGEMENT to setOf(CareAction.READ),
            ),
            callPolicy = CallPolicy(
                policyId = "call-recipient-owner",
                allowedAudio = true,
                allowedVideo = true,
                canInitiate = true,
                canReceive = true,
                effectiveFromEpochMillis = effectiveFrom,
            ),
            status = GrantStatus.ACTIVE,
            effectiveFromEpochMillis = effectiveFrom,
            expiresAtEpochMillis = null,
            revision = 1L,
            updatedAtEpochMillis = now,
        )

        // 3. FAMILY_CAREGIVER: scoped care & medication + separate CallPolicy (no ACCESS_MANAGEMENT)
        val familyCallPolicy = CallPolicy(
            policyId = "call-family-owner",
            allowedAudio = true,
            allowedVideo = true,
            canInitiate = true,
            canReceive = true,
            effectiveFromEpochMillis = effectiveFrom,
        )
        grantsById[GRANT_FAMILY] = ProfileGrant(
            grantId = GRANT_FAMILY,
            profileId = DEFAULT_PROFILE_ID,
            ownerAccountId = ACTOR_OWNER,
            granteeAccountId = ACTOR_FAMILY_CAREGIVER,
            role = CareRole.FAMILY_CAREGIVER,
            purpose = "Người thân hỗ trợ nhắc thuốc và bàn giao chăm sóc",
            scopes = mapOf(
                CareScope.PROFILE_CORE to setOf(CareAction.READ),
                CareScope.MEDICATION to setOf(CareAction.READ, CareAction.CONFIRM_INTAKE),
                CareScope.EMERGENCY_CARD to setOf(CareAction.READ, CareAction.EXPORT_REPORT),
                CareScope.CARE_TASKS_HANDOFF to setOf(CareAction.READ, CareAction.WRITE),
                CareScope.CARE_CHAT to setOf(CareAction.READ, CareAction.WRITE),
            ),
            callPolicy = familyCallPolicy,
            status = GrantStatus.ACTIVE,
            effectiveFromEpochMillis = effectiveFrom,
            expiresAtEpochMillis = null,
            revision = 1L,
            updatedAtEpochMillis = now,
        )
        callPoliciesByPair[ACTOR_FAMILY_CAREGIVER to ACTOR_OWNER] = familyCallPolicy
        callPoliciesByPair[ACTOR_OWNER to ACTOR_FAMILY_CAREGIVER] = familyCallPolicy

        // 4. EXTERNAL_HELPER: time-bounded & engagement-scoped (C10)
        val helperCallPolicy = CallPolicy(
            policyId = "call-helper-eng-1",
            allowedAudio = true,
            allowedVideo = true,
            canInitiate = true,
            canReceive = true,
            effectiveFromEpochMillis = effectiveFrom,
            expiresAtEpochMillis = helperExpiresAt,
            engagementId = DEFAULT_ENGAGEMENT_ID,
        )
        grantsById[GRANT_HELPER] = ProfileGrant(
            grantId = GRANT_HELPER,
            profileId = DEFAULT_PROFILE_ID,
            ownerAccountId = ACTOR_OWNER,
            granteeAccountId = ACTOR_EXTERNAL_HELPER,
            role = CareRole.EXTERNAL_HELPER,
            purpose = "Hỗ trợ ca chăm sóc đợt 1 tuần",
            scopes = mapOf(
                CareScope.MEDICATION to setOf(CareAction.READ, CareAction.CONFIRM_INTAKE),
                CareScope.CARE_TASKS_HANDOFF to setOf(CareAction.READ, CareAction.WRITE),
                CareScope.SUPPORT_SHIFTS to setOf(CareAction.READ, CareAction.WRITE),
                CareScope.CARE_CHAT to setOf(CareAction.READ, CareAction.WRITE),
            ),
            callPolicy = helperCallPolicy,
            engagementId = DEFAULT_ENGAGEMENT_ID,
            status = GrantStatus.ACTIVE,
            effectiveFromEpochMillis = effectiveFrom,
            expiresAtEpochMillis = helperExpiresAt,
            revision = 1L,
            updatedAtEpochMillis = now,
        )
        callPoliciesByPair[ACTOR_EXTERNAL_HELPER to ACTOR_OWNER] = helperCallPolicy
        callPoliciesByPair[ACTOR_OWNER to ACTOR_EXTERNAL_HELPER] = helperCallPolicy

        // 5. VIEW_ONLY: read-only on selected scopes, no write/manage, no CallPolicy
        grantsById[GRANT_VIEW_ONLY] = ProfileGrant(
            grantId = GRANT_VIEW_ONLY,
            profileId = DEFAULT_PROFILE_ID,
            ownerAccountId = ACTOR_OWNER,
            granteeAccountId = ACTOR_VIEW_ONLY,
            role = CareRole.VIEW_ONLY,
            purpose = "Người thân chỉ xem thẻ khẩn cấp và lịch thuốc",
            scopes = mapOf(
                CareScope.MEDICATION to setOf(CareAction.READ),
                CareScope.EMERGENCY_CARD to setOf(CareAction.READ),
            ),
            callPolicy = null,
            status = GrantStatus.ACTIVE,
            effectiveFromEpochMillis = effectiveFrom,
            expiresAtEpochMillis = null,
            revision = 1L,
            updatedAtEpochMillis = now,
        )

        // 6. Decoupled Household Inventory grant (C05) — does NOT grant medical profile access
        grantsById[GRANT_INVENTORY_ONLY] = ProfileGrant(
            grantId = GRANT_INVENTORY_ONLY,
            profileId = DEFAULT_HOUSEHOLD_ID,
            ownerAccountId = ACTOR_OWNER,
            granteeAccountId = ACTOR_INVENTORY_MANAGER,
            role = CareRole.FAMILY_CAREGIVER,
            purpose = "Quản lý kho thuốc gia đình (tách khỏi hồ sơ sức khỏe)",
            scopes = mapOf(
                CareScope.HOUSEHOLD_INVENTORY to setOf(CareAction.READ, CareAction.WRITE),
            ),
            callPolicy = null,
            status = GrantStatus.ACTIVE,
            effectiveFromEpochMillis = effectiveFrom,
            expiresAtEpochMillis = null,
            revision = 1L,
            updatedAtEpochMillis = now,
        )

        // S05 reads inventory & S22 manages shared assets on the demo household as the signed-in owner.
        grantsById[GRANT_HOUSEHOLD_OWNER] = grantsById.getValue(GRANT_INVENTORY_ONLY).copy(
            grantId = GRANT_HOUSEHOLD_OWNER,
            granteeAccountId = ACTOR_OWNER,
            role = CareRole.OWNER,
            purpose = "Chủ hộ quản lý kho thuốc & thiết bị dùng chung mẫu",
            scopes = mapOf(
                CareScope.HOUSEHOLD_INVENTORY to setOf(CareAction.READ),
                CareScope.SHARED_ASSETS to setOf(CareAction.READ, CareAction.WRITE),
            ),
        )
    }

    companion object {
        const val DEFAULT_PROFILE_ID = "profile-self-001"
        const val DEFAULT_HOUSEHOLD_ID = "household-demo-001"
        const val DEFAULT_ENGAGEMENT_ID = "engagement-01"

        const val ACTOR_OWNER = "fake-owner-001"
        const val ACTOR_CARE_RECIPIENT = "fake-care_recipient-001"
        const val ACTOR_FAMILY_CAREGIVER = "fake-family_caregiver-001"
        const val ACTOR_EXTERNAL_HELPER = "fake-external_helper-001"
        const val ACTOR_VIEW_ONLY = "fake-view_only-001"
        const val ACTOR_INVENTORY_MANAGER = "fake-inventory-001"

        const val GRANT_OWNER = "grant-owner-01"
        const val GRANT_RECIPIENT = "grant-recipient-01"
        const val GRANT_FAMILY = "grant-family-01"
        const val GRANT_HELPER = "grant-helper-01"
        const val GRANT_VIEW_ONLY = "grant-viewer-01"
        const val GRANT_INVENTORY_ONLY = "grant-inventory-01"
        private const val GRANT_HOUSEHOLD_OWNER = "grant-household-owner-01"

        private const val ONE_DAY_MILLIS = 86_400_000L
        private const val SEVEN_DAYS_MILLIS = 7L * ONE_DAY_MILLIS
    }
}
