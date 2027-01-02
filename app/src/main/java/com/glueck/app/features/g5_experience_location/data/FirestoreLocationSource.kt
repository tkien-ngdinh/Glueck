package com.glueck.app.features.g5_experience_location.data

import com.glueck.app.core.contracts.AccessChecker
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.CreateLocationShareRequest
import com.glueck.app.core.contracts.LocationPoint
import com.glueck.app.core.contracts.LocationShareContract
import com.glueck.app.core.contracts.LocationShareMode
import com.glueck.app.core.contracts.LocationShareSession
import com.glueck.app.core.contracts.LocationShareStatus
import com.glueck.app.core.contracts.LocationShareTtl
import com.glueck.app.features.g4_care_coordination.data.G4FirebaseClients
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestoreException
import java.util.Date
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout

private const val COLLECTION_PROFILES = "profiles"
private const val COLLECTION_LOCATION_SESSIONS = "location_sessions"
private const val LOCATION_IO_TIMEOUT_MILLIS = 8_000L

data class RemoteLocationSession(
    val session: LocationShareSession,
    val viewerAccountIds: Set<String> = emptySet(),
    val requestId: String? = null,
    val restrictViewers: Boolean = false,
)

interface LocationShareRemoteGateway {
    suspend fun findSession(profileId: String, shareId: String): Result<RemoteLocationSession?>
    suspend fun listSessions(profileId: String): Result<List<RemoteLocationSession>>
    suspend fun createSession(remote: RemoteLocationSession): Result<Unit>
    suspend fun updatePoint(profileId: String, shareId: String, point: LocationPoint): Result<Unit>
    suspend fun updateStatus(
        profileId: String,
        shareId: String,
        status: LocationShareStatus,
        clearPoint: Boolean,
    ): Result<Unit>
    suspend fun addViewer(
        profileId: String,
        shareId: String,
        viewerAccountId: String,
    ): Result<Unit>
}

@Singleton
class FirestoreLocationShareRemoteGateway @Inject constructor(
    private val clients: G4FirebaseClients,
) : LocationShareRemoteGateway {

    override suspend fun findSession(
        profileId: String,
        shareId: String,
    ): Result<RemoteLocationSession?> = runLocationFirestoreCall {
        val snap = sessionDoc(profileId, shareId).get().await()
        if (!snap.exists()) null else snap.toRemoteLocationSession()
    }

    override suspend fun listSessions(
        profileId: String,
    ): Result<List<RemoteLocationSession>> = runLocationFirestoreCall {
        val snapshot = clients.firestore
            .collection(COLLECTION_PROFILES)
            .document(profileId)
            .collection(COLLECTION_LOCATION_SESSIONS)
            .whereEqualTo(FIELD_STATUS, LocationShareStatus.ACTIVE.name)
            .get()
            .await()
        snapshot.documents.mapNotNull { doc -> doc.toRemoteLocationSession() }
    }

    override suspend fun createSession(remote: RemoteLocationSession): Result<Unit> = runLocationFirestoreCall {
        val s = remote.session
        val payload = hashMapOf<String, Any?>(
            FIELD_SHARE_ID to s.shareId,
            FIELD_OWNER_ACCOUNT_ID to s.ownerAccountId,
            FIELD_PROFILE_ID to s.profileId,
            FIELD_DEVICE_ID to s.deviceId,
            FIELD_CHANNEL_ID to s.channelId,
            FIELD_MODE to s.mode.name,
            FIELD_TTL_MINUTES to s.ttl.durationMinutes,
            FIELD_STATUS to s.status.name,
            FIELD_IS_EMERGENCY_SOS to s.isEmergencySos,
            FIELD_CREATED_AT_MILLIS to s.createdAtEpochMillis,
            FIELD_EXPIRES_AT_MILLIS to s.expiresAtEpochMillis,
            FIELD_EXPIRES_AT to Timestamp(Date(s.expiresAtEpochMillis)),
            FIELD_LAST_SEQUENCE to s.lastSequence,
            FIELD_LATEST_POINT to s.latestPoint?.toFirestoreMap(),
            FIELD_VIEWER_ACCOUNT_IDS to remote.viewerAccountIds.toList(),
            FIELD_RESTRICT_VIEWERS to remote.restrictViewers,
            FIELD_REQUEST_ID to remote.requestId,
            FIELD_UPDATED_AT to FieldValue.serverTimestamp(),
        )
        sessionDoc(s.profileId, s.shareId).set(payload).await()
    }

    override suspend fun updatePoint(
        profileId: String,
        shareId: String,
        point: LocationPoint,
    ): Result<Unit> = runLocationFirestoreCall {
        val updates = hashMapOf<String, Any?>(
            FIELD_LATEST_POINT to point.toFirestoreMap(),
            FIELD_LAST_SEQUENCE to point.sequence,
            FIELD_UPDATED_AT to FieldValue.serverTimestamp(),
        )
        sessionDoc(profileId, shareId).update(updates).await()
    }

    override suspend fun updateStatus(
        profileId: String,
        shareId: String,
        status: LocationShareStatus,
        clearPoint: Boolean,
    ): Result<Unit> = runLocationFirestoreCall {
        val updates = hashMapOf<String, Any?>(
            FIELD_STATUS to status.name,
            FIELD_UPDATED_AT to FieldValue.serverTimestamp(),
        )
        if (clearPoint) {
            updates[FIELD_LATEST_POINT] = null
        }
        sessionDoc(profileId, shareId).update(updates).await()
    }

    override suspend fun addViewer(
        profileId: String,
        shareId: String,
        viewerAccountId: String,
    ): Result<Unit> = runLocationFirestoreCall {
        val updates = hashMapOf<String, Any?>(
            FIELD_VIEWER_ACCOUNT_IDS to FieldValue.arrayUnion(viewerAccountId),
            FIELD_UPDATED_AT to FieldValue.serverTimestamp(),
        )
        sessionDoc(profileId, shareId).update(updates).await()
    }

    private fun sessionDoc(profileId: String, shareId: String) =
        clients.firestore
            .collection(COLLECTION_PROFILES)
            .document(profileId)
            .collection(COLLECTION_LOCATION_SESSIONS)
            .document(shareId)

    private fun LocationPoint.toFirestoreMap(): Map<String, Any> = mapOf(
        "latitude" to latitude,
        "longitude" to longitude,
        "accuracyMeters" to accuracyMeters.toDouble(),
        "capturedAtEpochMillis" to capturedAtEpochMillis,
        "sequence" to sequence,
    )

    private fun com.google.firebase.firestore.DocumentSnapshot.toRemoteLocationSession(): RemoteLocationSession? {
        val shareId = getString(FIELD_SHARE_ID) ?: id
        val ownerAccountId = getString(FIELD_OWNER_ACCOUNT_ID) ?: return null
        val profileId = getString(FIELD_PROFILE_ID) ?: return null
        val deviceId = getString(FIELD_DEVICE_ID).orEmpty()
        val mode = runCatching { LocationShareMode.valueOf(getString(FIELD_MODE).orEmpty()) }
            .getOrDefault(LocationShareMode.LIVE)
        val ttlMinutes = getLong(FIELD_TTL_MINUTES)?.toInt() ?: 30
        val ttl = LocationShareTtl.entries.firstOrNull { it.durationMinutes == ttlMinutes }
            ?: LocationShareTtl.MINUTES_30
        val status = runCatching { LocationShareStatus.valueOf(getString(FIELD_STATUS).orEmpty()) }
            .getOrDefault(LocationShareStatus.STOPPED)
        val createdAt = getLong(FIELD_CREATED_AT_MILLIS) ?: 0L
        val expiresAt = getTimestamp(FIELD_EXPIRES_AT)?.toDate()?.time
            ?: getLong(FIELD_EXPIRES_AT_MILLIS)
            ?: (createdAt + ttl.durationMillis)
        val lastSequence = getLong(FIELD_LAST_SEQUENCE) ?: 0L
        val viewers = (get(FIELD_VIEWER_ACCOUNT_IDS) as? List<*>)
            ?.mapNotNull { it as? String }
            ?.toSet()
            .orEmpty()
        val isEmergencySos = getBoolean(FIELD_IS_EMERGENCY_SOS) ?: false
        val latestPoint = if (status == LocationShareStatus.ACTIVE) {
            (get(FIELD_LATEST_POINT) as? Map<*, *>)?.let { map ->
                val lat = (map["latitude"] as? Number)?.toDouble()
                val lng = (map["longitude"] as? Number)?.toDouble()
                val acc = (map["accuracyMeters"] as? Number)?.toFloat() ?: 0f
                val capturedAt = (map["capturedAtEpochMillis"] as? Number)?.toLong() ?: createdAt
                val seq = (map["sequence"] as? Number)?.toLong() ?: lastSequence
                if (lat != null && lng != null) {
                    LocationPoint(
                        latitude = lat,
                        longitude = lng,
                        accuracyMeters = acc,
                        capturedAtEpochMillis = capturedAt,
                        sequence = seq,
                    )
                } else {
                    null
                }
            }
        } else {
            null
        }
        return RemoteLocationSession(
            session = LocationShareSession(
                shareId = shareId,
                ownerAccountId = ownerAccountId,
                profileId = profileId,
                deviceId = deviceId,
                channelId = getString(FIELD_CHANNEL_ID),
                mode = mode,
                ttl = ttl,
                status = status,
                createdAtEpochMillis = createdAt,
                expiresAtEpochMillis = expiresAt,
                latestPoint = latestPoint,
                lastSequence = lastSequence,
                viewerCount = viewers.size,
                isEmergencySos = isEmergencySos,
            ),
            viewerAccountIds = viewers,
            requestId = getString(FIELD_REQUEST_ID),
            restrictViewers = getBoolean(FIELD_RESTRICT_VIEWERS) ?: false,
        )
    }

    private suspend fun <T> runLocationFirestoreCall(block: suspend () -> T): Result<T> = try {
        Result.success(withTimeout(LOCATION_IO_TIMEOUT_MILLIS) { block() })
    } catch (_: TimeoutCancellationException) {
        Result.failure(ContractError.Network("Location request timed out"))
    } catch (ce: CancellationException) {
        throw ce
    } catch (fse: FirebaseFirestoreException) {
        Result.failure(fse.toContractError())
    } catch (t: Throwable) {
        Result.failure(ContractError.Network(t.message ?: "Location Firestore error"))
    }

    private fun FirebaseFirestoreException.toContractError(): ContractError = when (code) {
        FirebaseFirestoreException.Code.PERMISSION_DENIED ->
            ContractError.Forbidden(message ?: "Permission denied for location session")
        FirebaseFirestoreException.Code.UNAUTHENTICATED ->
            ContractError.Unauthenticated(message ?: "Authentication required")
        FirebaseFirestoreException.Code.NOT_FOUND ->
            ContractError.NotFound(message ?: "Location session not found")
        FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED ->
            ContractError.Busy(message ?: "Too many location requests")
        else ->
            ContractError.Network(message ?: "Firestore location error: $code")
    }

    private companion object {
        const val FIELD_SHARE_ID = "shareId"
        const val FIELD_OWNER_ACCOUNT_ID = "ownerAccountId"
        const val FIELD_PROFILE_ID = "profileId"
        const val FIELD_DEVICE_ID = "deviceId"
        const val FIELD_CHANNEL_ID = "channelId"
        const val FIELD_MODE = "mode"
        const val FIELD_TTL_MINUTES = "ttlMinutes"
        const val FIELD_STATUS = "status"
        const val FIELD_IS_EMERGENCY_SOS = "isEmergencySos"
        const val FIELD_CREATED_AT_MILLIS = "createdAtEpochMillis"
        const val FIELD_EXPIRES_AT_MILLIS = "expiresAtEpochMillis"
        const val FIELD_EXPIRES_AT = "expiresAt"
        const val FIELD_LAST_SEQUENCE = "lastSequence"
        const val FIELD_LATEST_POINT = "latestPoint"
        const val FIELD_VIEWER_ACCOUNT_IDS = "viewerAccountIds"
        const val FIELD_RESTRICT_VIEWERS = "restrictViewers"
        const val FIELD_REQUEST_ID = "requestId"
        const val FIELD_UPDATED_AT = "updatedAt"
    }
}

/**
 * Firestore-backed implementation of [LocationShareContract] (C24).
 *
 * Enforces:
 * - [AccessChecker] authorization on [CareScope.LOCATION_SHARING] (C02).
 * - TTL 15/30/60 minutes with automatic coordinate hiding on expiry, stop, or revocation.
 * - At most 1 active broadcast session per device and 3 concurrent viewing sessions.
 * - Out-of-order GPS sequence protection (`sequence <= lastSequence`).
 * - Idempotency when `requestId` is supplied.
 */
@Singleton
class FirestoreLocationSource internal constructor(
    private val accessChecker: AccessChecker,
    private val gateway: LocationShareRemoteGateway,
    private val clock: () -> Long,
) : LocationShareContract {

    @Inject
    constructor(
        accessChecker: AccessChecker,
        gateway: LocationShareRemoteGateway,
    ) : this(
        accessChecker = accessChecker,
        gateway = gateway,
        clock = { System.currentTimeMillis() },
    )

    private val mutex = Mutex()
    private val shareProfileIndex = HashMap<String, String>()
    private val activeProfileIds = LinkedHashSet<String>()

    suspend fun clearSessionCache() = mutex.withLock {
        shareProfileIndex.clear()
        activeProfileIds.clear()
    }

    suspend fun rememberSessionProfile(shareId: String, profileId: String) = mutex.withLock {
        if (shareId.isNotBlank() && profileId.isNotBlank()) {
            shareProfileIndex[shareId] = profileId
            activeProfileIds.add(profileId)
        }
    }

    override suspend fun createSession(
        request: CreateLocationShareRequest,
    ): Result<LocationShareSession> = mutex.withLock {
        if (request.actorId.isBlank()) {
            return Result.failure(ContractError.Unauthenticated("Actor ID is required"))
        }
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
        request.initialPoint?.let { initial ->
            validateCoordinates(initial)?.let { return Result.failure(it) }
        }

        val existing = gateway.listSessions(request.profileId)
            .getOrElse { return Result.failure(it) }

        val normalizedReqId = request.requestId?.trim()?.takeIf { it.isNotEmpty() }
        if (normalizedReqId != null) {
            existing.firstOrNull {
                it.session.ownerAccountId == request.actorId && it.requestId == normalizedReqId
            }?.let { matched ->
                shareProfileIndex[matched.session.shareId] = request.profileId
                activeProfileIds.add(request.profileId)
                return Result.success(refreshExpiration(matched.session, now))
            }
        }

        val activeForDevice = existing.count { remote ->
            val refreshed = refreshExpiration(remote.session, now)
            if (refreshed.status != remote.session.status && remote.session.ownerAccountId == request.actorId) {
                gateway.updateStatus(request.profileId, remote.session.shareId, refreshed.status, clearPoint = true)
            }
            refreshed.deviceId == request.deviceId && refreshed.status == LocationShareStatus.ACTIVE
        }
        if (activeForDevice >= LocationShareContract.MAX_ACTIVE_BROADCAST_SESSIONS_PER_DEVICE) {
            return Result.failure(
                ContractError.Busy("Device ${request.deviceId} already has an active location share session"),
            )
        }

        val initialViewers = request.viewerAccountIds
            .filter { it.isNotBlank() && it != request.actorId }
            .toSet()
        if (initialViewers.size > LocationShareContract.MAX_CONCURRENT_VIEWING_SESSIONS) {
            return Result.failure(
                ContractError.Busy(
                    "Maximum ${LocationShareContract.MAX_CONCURRENT_VIEWING_SESSIONS} concurrent viewing sessions allowed",
                ),
            )
        }

        val shareId = "loc-${UUID.randomUUID()}"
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
            latestPoint = request.initialPoint,
            lastSequence = request.initialPoint?.sequence ?: 0L,
            viewerCount = initialViewers.size,
            isEmergencySos = request.isEmergencySos,
        )
        val remote = RemoteLocationSession(
            session = session,
            viewerAccountIds = initialViewers,
            requestId = normalizedReqId,
            restrictViewers = request.restrictViewers,
        )
        gateway.createSession(remote).getOrElse { return Result.failure(it) }
        shareProfileIndex[shareId] = request.profileId
        activeProfileIds.add(request.profileId)
        return Result.success(session)
    }

    override suspend fun updatePoint(
        shareId: String,
        actorId: String,
        point: LocationPoint,
    ): Result<LocationShareSession> = mutex.withLock {
        if (actorId.isBlank()) {
            return Result.failure(ContractError.Unauthenticated("Actor ID is required"))
        }
        val (profileId, remote) = resolveSession(shareId, actorId)
            ?: return Result.failure(ContractError.NotFound("Location share session not found: $shareId"))

        if (remote.session.ownerAccountId != actorId) {
            return Result.failure(ContractError.Forbidden("Only session owner can publish location points"))
        }

        val now = clock()
        val authResult = accessChecker.checkAccess(
            actorId = actorId,
            profileId = profileId,
            scope = CareScope.LOCATION_SHARING,
            action = CareAction.WRITE,
            serverNowEpochMillis = now,
        )
        if (authResult.isFailure) {
            val error = authResult.exceptionOrNull() ?: ContractError.Forbidden()
            if (error is ContractError.Forbidden || error is ContractError.Expired) {
                val targetStatus = if (error is ContractError.Expired) {
                    LocationShareStatus.EXPIRED
                } else {
                    LocationShareStatus.REVOKED
                }
                gateway.updateStatus(profileId, shareId, targetStatus, clearPoint = true)
            }
            return Result.failure(error)
        }

        val current = refreshExpiration(remote.session, now)
        if (current.status != remote.session.status) {
            gateway.updateStatus(profileId, shareId, current.status, clearPoint = true)
        }
        when (current.status) {
            LocationShareStatus.EXPIRED ->
                return Result.failure(ContractError.Expired("Location share session has expired"))
            LocationShareStatus.STOPPED,
            LocationShareStatus.REVOKED,
            -> return Result.failure(
                ContractError.Forbidden("Location share session is ${current.status.name.lowercase()}"),
            )
            LocationShareStatus.ACTIVE -> Unit
        }

        validateCoordinates(point)?.let { return Result.failure(it) }

        if (current.mode == LocationShareMode.SNAPSHOT && current.latestPoint != null) {
            return Result.failure(
                ContractError.Conflict(message = "Snapshot session already has a captured location point"),
            )
        }

        if (current.latestPoint != null && point.sequence <= current.lastSequence) {
            return Result.success(current)
        }

        gateway.updatePoint(profileId, shareId, point).getOrElse { return Result.failure(it) }
        return Result.success(
            current.copy(
                latestPoint = point,
                lastSequence = point.sequence,
            ),
        )
    }

    override suspend fun stopSession(
        shareId: String,
        actorId: String,
    ): Result<Unit> = mutex.withLock {
        if (actorId.isBlank()) {
            return Result.failure(ContractError.Unauthenticated("Actor ID is required"))
        }
        val (profileId, remote) = resolveSession(shareId, actorId)
            ?: return Result.failure(ContractError.NotFound("Location share session not found: $shareId"))

        if (remote.session.ownerAccountId != actorId) {
            return Result.failure(ContractError.Forbidden("Only session owner can stop location sharing"))
        }

        val now = clock()
        val authResult = accessChecker.checkAccess(
            actorId = actorId,
            profileId = profileId,
            scope = CareScope.LOCATION_SHARING,
            action = CareAction.WRITE,
            serverNowEpochMillis = now,
        )
        if (authResult.isFailure) {
            val error = authResult.exceptionOrNull() ?: ContractError.Forbidden()
            if (error is ContractError.Forbidden || error is ContractError.Expired) {
                val targetStatus = if (error is ContractError.Expired) {
                    LocationShareStatus.EXPIRED
                } else {
                    LocationShareStatus.REVOKED
                }
                gateway.updateStatus(profileId, shareId, targetStatus, clearPoint = true)
            }
            return Result.failure(error)
        }

        return gateway.updateStatus(
            profileId = profileId,
            shareId = shareId,
            status = LocationShareStatus.STOPPED,
            clearPoint = true,
        )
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
        val targetProfiles = if (profileId != null) {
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
            activeProfileIds.add(profileId)
            listOf(profileId)
        } else {
            activeProfileIds.toList()
        }

        val visible = mutableListOf<LocationShareSession>()
        for (pid in targetProfiles) {
            val permitted = profileId == pid || accessChecker.checkAccess(
                actorId = actorId,
                profileId = pid,
                scope = CareScope.LOCATION_SHARING,
                action = CareAction.READ,
                serverNowEpochMillis = evalNow,
            ).isSuccess
            if (!permitted) continue

            val remotes = gateway.listSessions(pid).getOrElse {
                if (profileId != null) return Result.failure(it) else continue
            }

            for (remote in remotes) {
                shareProfileIndex[remote.session.shareId] = pid
                val refreshed = refreshExpiration(remote.session, evalNow)
                if (refreshed.status != remote.session.status && remote.session.ownerAccountId == actorId) {
                    gateway.updateStatus(pid, refreshed.shareId, refreshed.status, clearPoint = true)
                }

                if (refreshed.status == LocationShareStatus.ACTIVE && actorId != refreshed.ownerAccountId) {
                    if (actorId !in remote.viewerAccountIds) {
                        if (remote.restrictViewers ||
                            remote.viewerAccountIds.size >= LocationShareContract.MAX_CONCURRENT_VIEWING_SESSIONS
                        ) {
                            continue
                        }
                        val registered = gateway.addViewer(pid, refreshed.shareId, actorId)
                        if (registered.isSuccess) {
                            visible.add(refreshed.copy(viewerCount = remote.viewerAccountIds.size + 1))
                        } else {
                            visible.add(refreshed)
                        }
                        continue
                    }
                }

                visible.add(
                    if (refreshed.status == LocationShareStatus.ACTIVE) {
                        refreshed
                    } else {
                        refreshed.copy(latestPoint = null)
                    },
                )
            }
        }
        return Result.success(visible)
    }

    private suspend fun resolveSession(
        shareId: String,
        actorId: String,
    ): Pair<String, RemoteLocationSession>? {
        val indexedProfile = shareProfileIndex[shareId]
        if (indexedProfile != null) {
            val found = gateway.findSession(indexedProfile, shareId).getOrNull()
            if (found != null) return indexedProfile to found
        }
        for (pid in activeProfileIds) {
            if (pid == indexedProfile) continue
            val found = gateway.findSession(pid, shareId).getOrNull()
            if (found != null) {
                shareProfileIndex[shareId] = pid
                return pid to found
            }
        }
        // Fallback after process death when in-memory cache is empty
        val visibleProfiles = accessChecker.listVisibleProfiles(
            actorId = actorId,
            requiredScope = CareScope.LOCATION_SHARING,
        ).getOrNull().orEmpty()
        for (grant in visibleProfiles) {
            val pid = grant.profileId
            if (pid == indexedProfile || pid in activeProfileIds) continue
            val found = gateway.findSession(pid, shareId).getOrNull()
            if (found != null) {
                shareProfileIndex[shareId] = pid
                activeProfileIds.add(pid)
                return pid to found
            }
        }
        return null
    }

    private fun validateCoordinates(point: LocationPoint): IllegalArgumentException? {
        val validLat = point.latitude.isFinite() && point.latitude in -90.0..90.0
        val validLng = point.longitude.isFinite() && point.longitude in -180.0..180.0
        val validAcc = point.accuracyMeters.isFinite() && point.accuracyMeters >= 0f
        return if (validLat && validLng && validAcc) {
            null
        } else {
            IllegalArgumentException(
                "Invalid GPS coordinates: lat=${point.latitude}, lng=${point.longitude}, accuracy=${point.accuracyMeters}",
            )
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
