package com.glueck.app.features.g5_experience_location.data

import com.glueck.app.core.contracts.AccessChecker
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.CreateLocationShareRequest
import com.glueck.app.core.contracts.LocationPoint
import com.glueck.app.core.contracts.LocationShareContract
import com.glueck.app.core.contracts.LocationShareSession
import com.glueck.app.core.contracts.LocationShareStatus
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

/**
 * In-memory Fake implementation of [LocationShareContract] (C24) for Week 1 parallel
 * development of G3 (C25 Chat) and G1 (C18 Help).
 *
 * Enforces:
 * - [AccessChecker] authorization on [CareScope.LOCATION_SHARING].
 * - TTL 15/30/60 minutes with automatic coordinate hiding upon expiry, stop, or revocation.
 * - At most 1 active broadcast session per device and 3 concurrent viewing sessions.
 * - Out-of-order GPS sequence protection (`sequence <= lastSequence` never overwrites newer points).
 */
@Singleton
class FakeLocationShareContract internal constructor(
    private val accessChecker: AccessChecker,
    private val clock: () -> Long,
) : LocationShareContract {

    @Inject
    constructor(accessChecker: AccessChecker) : this(
        accessChecker = accessChecker,
        clock = { System.currentTimeMillis() },
    )

    private data class StoredSession(
        val session: LocationShareSession,
        val viewerAccountIds: MutableSet<String>,
    )

    private val mutex = Mutex()
    private val idCounter = AtomicLong(0L)
    private val sessionsById = LinkedHashMap<String, StoredSession>()
    private val shareIdByRequestId = HashMap<String, String>()

    override suspend fun createSession(
        request: CreateLocationShareRequest,
    ): Result<LocationShareSession> = mutex.withLock {
        val now = clock()
        val authResult = accessChecker.checkAccess(
            actorId = request.actorId,
            profileId = request.profileId,
            scope = CareScope.LOCATION_SHARING,
            action = CareAction.WRITE,
            serverNowEpochMillis = now,
        )
        if (authResult.isFailure) {
            return Result.failure(authResult.exceptionOrNull() ?: ContractError.Forbidden())
        }

        if (request.deviceId.isBlank()) {
            return Result.failure(ContractError.Forbidden("Device ID is required"))
        }

        request.requestId?.let { reqId ->
            shareIdByRequestId[reqId]?.let { existingId ->
                sessionsById[existingId]?.let { existing ->
                    val refreshed = refreshExpiration(existing.session, now)
                    sessionsById[existingId] = existing.copy(session = refreshed)
                    return Result.success(refreshed)
                }
            }
        }

        expireStaleSessions(now)

        val activeForDevice = sessionsById.values.count {
            it.session.deviceId == request.deviceId &&
                it.session.status == LocationShareStatus.ACTIVE
        }
        if (activeForDevice >= LocationShareContract.MAX_ACTIVE_BROADCAST_SESSIONS_PER_DEVICE) {
            return Result.failure(
                ContractError.Busy("Device ${request.deviceId} already has an active location share session"),
            )
        }

        val initialViewers = request.viewerAccountIds
            .filter { it.isNotBlank() && it != request.actorId }
            .toMutableSet()
        if (initialViewers.size > LocationShareContract.MAX_CONCURRENT_VIEWING_SESSIONS) {
            return Result.failure(
                ContractError.Busy(
                    "Maximum ${LocationShareContract.MAX_CONCURRENT_VIEWING_SESSIONS} concurrent viewing sessions allowed",
                ),
            )
        }

        val shareId = "loc-${idCounter.incrementAndGet()}"
        val initialPoint = request.initialPoint
        val session = LocationShareSession(
            shareId = shareId,
            ownerAccountId = request.actorId,
            profileId = request.profileId,
            deviceId = request.deviceId,
            channelId = request.channelId,
            mode = request.mode,
            ttl = request.ttl,
            status = LocationShareStatus.ACTIVE,
            createdAtEpochMillis = now,
            expiresAtEpochMillis = now + request.ttl.durationMillis,
            latestPoint = initialPoint,
            lastSequence = initialPoint?.sequence ?: 0L,
            viewerCount = initialViewers.size,
        )
        sessionsById[shareId] = StoredSession(session = session, viewerAccountIds = initialViewers)
        request.requestId?.let { shareIdByRequestId[it] = shareId }
        return Result.success(session)
    }

    override suspend fun updatePoint(
        shareId: String,
        actorId: String,
        point: LocationPoint,
    ): Result<LocationShareSession> = mutex.withLock {
        val now = clock()
        val stored = sessionsById[shareId]
            ?: return Result.failure(ContractError.NotFound("Location share session not found: $shareId"))

        val authResult = accessChecker.checkAccess(
            actorId = actorId,
            profileId = stored.session.profileId,
            scope = CareScope.LOCATION_SHARING,
            action = CareAction.WRITE,
            serverNowEpochMillis = now,
        )
        if (authResult.isFailure) {
            val error = authResult.exceptionOrNull() ?: ContractError.Forbidden()
            if (error is ContractError.Forbidden || error is ContractError.Expired) {
                val revoked = stored.session.copy(
                    status = if (error is ContractError.Expired) {
                        LocationShareStatus.EXPIRED
                    } else {
                        LocationShareStatus.REVOKED
                    },
                    latestPoint = null,
                )
                sessionsById[shareId] = stored.copy(session = revoked)
            }
            return Result.failure(error)
        }

        if (stored.session.ownerAccountId != actorId) {
            return Result.failure(ContractError.Forbidden("Only session owner can publish location points"))
        }

        val current = refreshExpiration(stored.session, now)
        if (current != stored.session) {
            sessionsById[shareId] = stored.copy(session = current)
        }

        when (current.status) {
            LocationShareStatus.EXPIRED -> {
                return Result.failure(ContractError.Expired("Location share session has expired"))
            }
            LocationShareStatus.STOPPED,
            LocationShareStatus.REVOKED,
            -> {
                return Result.failure(
                    ContractError.Forbidden("Location share session is ${current.status.name.lowercase()}"),
                )
            }
            LocationShareStatus.ACTIVE -> Unit
        }

        // Guard against late/out-of-order GPS points: never overwrite a newer sequence.
        if (current.latestPoint != null && point.sequence <= current.lastSequence) {
            return Result.success(current)
        }

        val updated = current.copy(
            latestPoint = point,
            lastSequence = point.sequence,
        )
        sessionsById[shareId] = stored.copy(session = updated)
        return Result.success(updated)
    }

    override suspend fun stopSession(
        shareId: String,
        actorId: String,
    ): Result<Unit> = mutex.withLock {
        val now = clock()
        val stored = sessionsById[shareId]
            ?: return Result.failure(ContractError.NotFound("Location share session not found: $shareId"))

        val authResult = accessChecker.checkAccess(
            actorId = actorId,
            profileId = stored.session.profileId,
            scope = CareScope.LOCATION_SHARING,
            action = CareAction.WRITE,
            serverNowEpochMillis = now,
        )
        if (authResult.isFailure) {
            return Result.failure(authResult.exceptionOrNull() ?: ContractError.Forbidden())
        }

        if (stored.session.ownerAccountId != actorId) {
            return Result.failure(ContractError.Forbidden("Only session owner can stop location sharing"))
        }

        val stopped = stored.session.copy(
            status = LocationShareStatus.STOPPED,
            latestPoint = null,
        )
        sessionsById[shareId] = stored.copy(session = stopped)
        return Result.success(Unit)
    }

    override suspend fun getVisibleSessions(
        actorId: String,
        profileId: String?,
        nowEpochMillis: Long?,
    ): Result<List<LocationShareSession>> = mutex.withLock {
        if (actorId.isBlank()) {
            return Result.failure(ContractError.Unauthenticated("Actor ID is required"))
        }

        val evalNow = nowEpochMillis ?: clock()
        expireStaleSessions(evalNow)

        if (profileId != null) {
            val authResult = accessChecker.checkAccess(
                actorId = actorId,
                profileId = profileId,
                scope = CareScope.LOCATION_SHARING,
                action = CareAction.READ,
                serverNowEpochMillis = evalNow,
            )
            if (authResult.isFailure) {
                return Result.failure(authResult.exceptionOrNull() ?: ContractError.Forbidden())
            }
        }

        val visible = mutableListOf<LocationShareSession>()
        val checkedProfiles = HashMap<String, Boolean>()

        for ((shareId, stored) in sessionsById) {
            val session = stored.session
            if (profileId != null && session.profileId != profileId) continue

            val permitted = checkedProfiles.getOrPut(session.profileId) {
                accessChecker.checkAccess(
                    actorId = actorId,
                    profileId = session.profileId,
                    scope = CareScope.LOCATION_SHARING,
                    action = CareAction.READ,
                    serverNowEpochMillis = evalNow,
                ).isSuccess
            }
            if (!permitted) continue

            if (session.status == LocationShareStatus.ACTIVE && actorId != session.ownerAccountId) {
                if (actorId !in stored.viewerAccountIds) {
                    if (stored.viewerAccountIds.size >= LocationShareContract.MAX_CONCURRENT_VIEWING_SESSIONS) {
                        continue
                    }
                    stored.viewerAccountIds.add(actorId)
                    val updated = session.copy(viewerCount = stored.viewerAccountIds.size)
                    sessionsById[shareId] = stored.copy(session = updated)
                    visible.add(updated)
                    continue
                }
            }

            visible.add(
                if (session.status == LocationShareStatus.ACTIVE) {
                    session
                } else {
                    session.copy(latestPoint = null)
                },
            )
        }

        return Result.success(visible)
    }

    private fun expireStaleSessions(nowEpochMillis: Long) {
        for ((shareId, stored) in sessionsById) {
            val refreshed = refreshExpiration(stored.session, nowEpochMillis)
            if (refreshed != stored.session) {
                sessionsById[shareId] = stored.copy(session = refreshed)
            }
        }
    }

    private fun refreshExpiration(
        session: LocationShareSession,
        nowEpochMillis: Long,
    ): LocationShareSession {
        if (session.status == LocationShareStatus.ACTIVE && nowEpochMillis >= session.expiresAtEpochMillis) {
            return session.copy(
                status = LocationShareStatus.EXPIRED,
                latestPoint = null,
            )
        }
        return session
    }
}
