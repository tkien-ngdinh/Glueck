package com.glueck.app.core.contracts

import kotlinx.coroutines.flow.Flow

/**
 * C02 Access Control & Call Policy contract, owned by G4 (BE Lead).
 *
 * All cross-package reads, writes, and 1-1 call initiations in Glueck must verify
 * permissions through this contract. Access is the intersection of granted scopes,
 * active validity window (evaluated against server UTC epoch milliseconds), and
 * engagement/relationship status. Client-supplied roles are never trusted as proof.
 */
interface AccessChecker {

    /**
     * Checks whether the authenticated actor is permitted to perform [action]
     * within [scope] on the target [profileId] (or household resource when applicable).
     *
     * @param actorId Authenticated account ID derived from Firebase Auth token (empty/blank fails with [ContractError.Unauthenticated]).
     * @param profileId Target profile ID (or household ID for [CareScope.HOUSEHOLD_INVENTORY] / [CareScope.SHARED_ASSETS]).
     * @param scope Domain data or capability scope being accessed.
     * @param action Operation requested on the target scope.
     * @param engagementId Optional support engagement ID required when access is scoped to a C10 shift/engagement.
     * @param serverNowEpochMillis Optional server UTC timestamp override for deterministic evaluation/testing; null uses checker's server clock.
     * @return [Result.success] containing [AccessDecision] when permitted, or [Result.failure] with
     * [ContractError.Unauthenticated], [ContractError.Expired], or [ContractError.Forbidden].
     */
    suspend fun checkAccess(
        actorId: String,
        profileId: String,
        scope: CareScope,
        action: CareAction,
        engagementId: String? = null,
        serverNowEpochMillis: Long? = null,
    ): Result<AccessDecision>

    /**
     * Lists all active (non-revoked, non-expired) grants visible to [actorId].
     * Used by home/profile pickers (C01, C13) to determine which profiles the actor can see.
     *
     * @param actorId Authenticated account ID derived from Firebase Auth token.
     * @param requiredScope Optional filter to return only grants containing this [CareScope].
     * @param serverNowEpochMillis Optional server UTC timestamp for filtering expired/not-yet-effective grants.
     * @return [Result.success] with the list of active [ProfileGrant]s, or [Result.failure] with [ContractError.Unauthenticated].
     */
    suspend fun listVisibleProfiles(
        actorId: String,
        requiredScope: CareScope? = null,
        serverNowEpochMillis: Long? = null,
    ): Result<List<ProfileGrant>>

    /**
     * Evaluates whether [callerAccountId] is allowed to initiate or accept a 1-1 voice/video call
     * with [calleeAccountId] under an active [CallPolicy].
     *
     * Call permission is strictly decoupled from health-data read scopes.
     *
     * @param callerAccountId Authenticated account ID initiating or participating in the call.
     * @param calleeAccountId Target account ID to contact.
     * @param context Optional context (channelId, profileId, engagementId) associated with the call.
     * @param serverNowEpochMillis Optional server UTC timestamp for evaluating shift/engagement call windows.
     * @return [Result.success] with [CallDecision] when allowed, or [Result.failure] with
     * [ContractError.Unauthenticated], [ContractError.Expired], or [ContractError.Forbidden].
     */
    suspend fun canCall(
        callerAccountId: String,
        calleeAccountId: String,
        context: CallContextRef? = null,
        serverNowEpochMillis: Long? = null,
    ): Result<CallDecision>

    /**
     * Emits real-time access change events whenever a grant or call policy for [actorId]
     * is granted, partially revoked, fully revoked, or expired.
     *
     * Consumers (G1 RTC/C01, G2 reminders, G3 chat listeners, G5 home/location) must subscribe
     * to lock UI, cancel reminders, disconnect RTC, or clear sensitive caches upon revocation.
     *
     * @param actorId Authenticated account ID to observe.
     * @return Cold/hot [Flow] emitting [AccessChangedEvent] on each permission state transition.
     */
    fun observeAccessChanged(actorId: String): Flow<AccessChangedEvent>
}

/**
 * Five canonical user roles defined in PROPOSAL_SPEC (Section II).
 * Roles describe relationship intent only; actual authorization is always enforced via [ProfileGrant.scopes] and [ProfileGrant.callPolicy].
 */
enum class CareRole {
    /** Self-manager / profile owner with full control over their own profile and sharing lifecycle. */
    OWNER,

    /** Care recipient who owns or is linked to an account; can view/record/call per capability and grant. */
    CARE_RECIPIENT,

    /** Family caregiver participating in tasks, logs, and handoffs within explicitly granted scopes. */
    FAMILY_CAREGIVER,

    /** External helper invited for a bounded support engagement (C10); access terminates when engagement ends. */
    EXTERNAL_HELPER,

    /** Read-only observer; cannot mutate data or re-share to others. */
    VIEW_ONLY,
}

/**
 * Granular domain scopes separating health records, inventory, location, chat, and call capabilities.
 * Private notes (C16) are intentionally excluded and can never be granted to another account.
 */
enum class CareScope {
    /** Basic profile identity, declared medical history, documents, and timeline (C01). */
    PROFILE_CORE,

    /** Prescriptions, medication schedules, and intake confirmation records (C03, C04, C17). */
    MEDICATION,

    /** Household medicine stock lots and movements (C05) — decoupled from personal health profile access. */
    HOUSEHOLD_INVENTORY,

    /** Visits, preparation checklists, and visit summaries/PDF reports (C06). */
    VISITS_REPORTS,

    /** Vitals, symptoms, lifestyle logs, step sessions, and self-care goals (C07, C20). */
    HEALTH_TRACKING,

    /** Maternal-child milestones, baby care logs, and WHO growth charts (C08). */
    MATERNAL_CHILD,

    /** Vaccination records and planned doses (C21). */
    VACCINATION,

    /** Care tasks, contact logs, and shift handoffs (C09). */
    CARE_TASKS_HANDOFF,

    /** Support engagements, proposals, shifts, and shift replacement (C10, C23). */
    SUPPORT_SHIFTS,

    /** Emergency card minimal summary (C12). */
    EMERGENCY_CARD,

    /** Reusable shared care assets reservation & custody (C22) — contains no medical records. */
    SHARED_ASSETS,

    /** Time-bounded location sharing sessions (C24) — decoupled from profile & chat scopes. */
    LOCATION_SHARING,

    /** In-app family/care chat channels (C25) — membership does not grant health profile access. */
    CARE_CHAT,

    /** Grant management, invitations, and revocation (C02) — restricted to OWNER. */
    ACCESS_MANAGEMENT,
}

/**
 * Standard operations evaluated against a [CareScope].
 */
enum class CareAction {
    READ,
    WRITE,
    CONFIRM_INTAKE,
    EXPORT_REPORT,
    MANAGE_GRANT,
}

/**
 * Lifecycle status of a [ProfileGrant].
 */
enum class GrantStatus {
    /** Accepted/scheduled but server time is before [ProfileGrant.effectiveFromEpochMillis]. */
    PENDING_EFFECTIVE,

    /** Currently valid and enforceable. */
    ACTIVE,

    /** Server time has passed [ProfileGrant.expiresAtEpochMillis]. */
    EXPIRED,

    /** Explicitly revoked by the profile owner (or engagement closure). */
    REVOKED,
}

/**
 * Independent 1-1 audio/video call authorization policy (C02 / C11).
 * A user may have an active [CallPolicy] without any health-data read scopes, and vice versa.
 */
data class CallPolicy(
    val policyId: String,
    val allowedAudio: Boolean,
    val allowedVideo: Boolean,
    val canInitiate: Boolean,
    val canReceive: Boolean,
    val effectiveFromEpochMillis: Long,
    val expiresAtEpochMillis: Long? = null,
    val engagementId: String? = null,
    val isRevoked: Boolean = false,
)

/**
 * Represents a time-bounded, purpose-scoped permission grant for a specific [granteeAccountId]
 * on a [profileId] (or household resource).
 */
data class ProfileGrant(
    val grantId: String,
    val profileId: String,
    val ownerAccountId: String,
    val granteeAccountId: String,
    val role: CareRole,
    val purpose: String,
    val scopes: Map<CareScope, Set<CareAction>>,
    val callPolicy: CallPolicy? = null,
    val engagementId: String? = null,
    val status: GrantStatus,
    val effectiveFromEpochMillis: Long,
    val expiresAtEpochMillis: Long? = null,
    val revision: Long,
    val updatedAtEpochMillis: Long,
)

/**
 * Positive authorization proof returned by [AccessChecker.checkAccess].
 */
data class AccessDecision(
    val grantId: String,
    val actorId: String,
    val profileId: String,
    val role: CareRole,
    val scope: CareScope,
    val action: CareAction,
    val evaluatedAtEpochMillis: Long,
    val grantRevision: Long,
    /** True when produced by FakeAccessChecker; never treated as server verification. */
    val isSimulated: Boolean = false,
)

/**
 * Optional contextual metadata passed to [AccessChecker.canCall].
 * Presence of a channelId or profileId never escalates call permissions.
 */
data class CallContextRef(
    val channelId: String? = null,
    val profileId: String? = null,
    val engagementId: String? = null,
)

/**
 * Positive call authorization result returned by [AccessChecker.canCall].
 */
data class CallDecision(
    val policyId: String,
    val callerAccountId: String,
    val calleeAccountId: String,
    val allowedAudio: Boolean,
    val allowedVideo: Boolean,
    val evaluatedAtEpochMillis: Long,
    val isSimulated: Boolean = false,
)

/**
 * Reason why an actor's effective access changed.
 */
enum class AccessChangeReason {
    GRANTED,
    SCOPE_UPDATED,
    PARTIAL_SCOPE_REVOKED,
    FULL_GRANT_REVOKED,
    CALL_POLICY_REVOKED,
    EXPIRED,
    ENGAGEMENT_CLOSED,
}

/**
 * Event broadcast via [AccessChecker.observeAccessChanged] so all packages can react
 * immediately (lock screens, cancel alarms, disconnect RTC, clear cached data).
 */
data class AccessChangedEvent(
    val eventId: String,
    val actorId: String,
    val profileId: String,
    val grantId: String,
    val reason: AccessChangeReason,
    val revokedScopes: Set<CareScope> = emptySet(),
    val callPolicyRevoked: Boolean = false,
    val occurredAtEpochMillis: Long,
    val revision: Long,
)