package com.glueck.app.core.contracts

/**
 * C24 Time-Bounded Location Sharing contract (owned by G5 Diệp).
 *
 * Allows G3 (C25 Chat) and G1 (C18 Help) to attach lightweight location-share cards
 * (`shareId`, timestamps, [LocationShareMode]) into conversations without collecting raw GPS
 * themselves. Raw coordinates are never sent to AI (C14), FCM payloads (T02b), or offline
 * outbox/bundles (T03/C19), and are hidden whenever a session stops, expires, or is revoked.
 */
interface LocationShareContract {

    /**
     * Starts a time-bounded location sharing session after verifying [CareScope.LOCATION_SHARING]
     * write access via [AccessChecker].
     *
     * Enforces at most 1 active broadcast session per sender device and at most 3 concurrent
     * viewing sessions; fails with [ContractError.Busy] when limits are exceeded.
     */
    suspend fun createSession(request: CreateLocationShareRequest): Result<LocationShareSession>

    /**
     * Publishes a new GPS point to an active session.
     *
     * Late or out-of-order points (`point.sequence <= session.lastSequence`) never overwrite
     * newer coordinates. Fails with [ContractError.Expired] if TTL has elapsed or
     * [ContractError.Forbidden] if access was revoked.
     */
    suspend fun updatePoint(
        shareId: String,
        actorId: String,
        point: LocationPoint,
    ): Result<LocationShareSession>

    /**
     * Stops an active sharing session immediately and hides any stored coordinates.
     */
    suspend fun stopSession(
        shareId: String,
        actorId: String,
    ): Result<Unit>

    /**
     * Lists location-sharing sessions visible to [actorId] (optionally filtered by [profileId]).
     *
     * Evaluates TTL against [nowEpochMillis] (or provider clock if null) and checks
     * [AccessChecker] permissions. Expired, stopped, or revoked sessions never expose
     * [LocationShareSession.latestPoint].
     */
    suspend fun getVisibleSessions(
        actorId: String,
        profileId: String? = null,
        nowEpochMillis: Long? = null,
    ): Result<List<LocationShareSession>>

    companion object {
        const val MAX_ACTIVE_BROADCAST_SESSIONS_PER_DEVICE = 1
        const val MAX_CONCURRENT_VIEWING_SESSIONS = 3
    }
}

enum class LocationShareMode {
    SNAPSHOT,
    LIVE,
}

enum class LocationShareTtl(val durationMinutes: Int) {
    MINUTES_15(15),
    MINUTES_30(30),
    MINUTES_60(60),
    ;

    val durationMillis: Long
        get() = durationMinutes * 60_000L
}

enum class LocationShareStatus {
    ACTIVE,
    STOPPED,
    EXPIRED,
    REVOKED,
}

data class LocationPoint(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float,
    val capturedAtEpochMillis: Long,
    val sequence: Long,
)

data class CreateLocationShareRequest(
    val actorId: String,
    val profileId: String,
    val deviceId: String,
    val mode: LocationShareMode,
    val ttl: LocationShareTtl,
    val channelId: String? = null,
    val viewerAccountIds: Set<String> = emptySet(),
    val initialPoint: LocationPoint? = null,
    val requestId: String? = null,
    val isEmergencySos: Boolean = false,
    /** When true, only the owner and accounts listed in [viewerAccountIds] may view or register. */
    val restrictViewers: Boolean = false,
)

data class LocationShareSession(
    val shareId: String,
    val ownerAccountId: String,
    val profileId: String,
    val deviceId: String,
    val channelId: String? = null,
    val mode: LocationShareMode,
    val ttl: LocationShareTtl,
    val status: LocationShareStatus,
    val createdAtEpochMillis: Long,
    val expiresAtEpochMillis: Long,
    /** Always null when [status] is not [LocationShareStatus.ACTIVE]. */
    val latestPoint: LocationPoint? = null,
    val lastSequence: Long = 0L,
    val viewerCount: Int = 0,
    val isEmergencySos: Boolean = false,
) {
    fun toCardRef(): LocationShareCardRef = LocationShareCardRef(
        shareId = shareId,
        profileId = profileId,
        mode = mode,
        createdAtEpochMillis = createdAtEpochMillis,
        expiresAtEpochMillis = expiresAtEpochMillis,
    )
}

/**
 * Minimal chat/help attachment reference for C25 (Chat) and C18 (Help).
 * Contains no raw GPS coordinates.
 */
data class LocationShareCardRef(
    val shareId: String,
    val profileId: String,
    val mode: LocationShareMode,
    val createdAtEpochMillis: Long,
    val expiresAtEpochMillis: Long,
)
