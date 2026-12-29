package com.glueck.app.features.g4_care_coordination.data

import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.contracts.AccessChecker
import com.glueck.app.core.contracts.CallContextRef
import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.PushEventPayload
import com.glueck.app.core.contracts.PushEventRouter
import com.glueck.app.core.contracts.PushEventType
import com.glueck.app.core.contracts.PushRouteDirective
import com.glueck.app.core.contracts.PushRouteResult
import com.glueck.app.core.navigation.GlueckScreen
import com.glueck.app.core.notification.PushPayloadSanitizer
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Production / Emulator implementation of T02b [PushEventRouter] (#81).
 *
 * Enforces Zero-PHI/PII allowlist sanitization via [PushPayloadSanitizer], verifies the
 * active Firebase Auth session, resolves authoritative server UTC time via [ServerTimeProvider],
 * re-checks C02 grants / CallPolicy via [AccessChecker], and emits authorized [PushRouteResult]
 * events with `isSimulated = false`.
 */
@Singleton
class FirebasePushEventRouter private constructor(
    private val authRepository: AuthRepository,
    private val accessChecker: AccessChecker,
    private val serverTimeProvider: ServerTimeProvider,
    private val sessionProvider: AuthenticatedSessionProvider?,
    private val enforceFirebaseSession: Boolean,
) : PushEventRouter {

    @Inject
    constructor(
        authRepository: AuthRepository,
        accessChecker: AccessChecker,
        serverTimeProvider: ServerTimeProvider,
        sessionProvider: AuthenticatedSessionProvider,
    ) : this(
        authRepository = authRepository,
        accessChecker = accessChecker,
        serverTimeProvider = serverTimeProvider,
        sessionProvider = sessionProvider,
        enforceFirebaseSession = true,
    )

    constructor(
        authRepository: AuthRepository,
        accessChecker: AccessChecker,
        serverTimeProvider: ServerTimeProvider,
    ) : this(
        authRepository = authRepository,
        accessChecker = accessChecker,
        serverTimeProvider = serverTimeProvider,
        sessionProvider = null,
        enforceFirebaseSession = false,
    )

    private val _routedEvents = MutableSharedFlow<PushRouteResult>(extraBufferCapacity = 64)
    override val routedEvents: Flow<PushRouteResult> = _routedEvents.asSharedFlow()

    /**
     * Parses and validates a raw FCM data map using [PushPayloadSanitizer].
     *
     * @param rawData Raw key-value map received from FCM.
     * @return [Result.success] with a clean [PushEventPayload], or [Result.failure] with [ContractError.Forbidden].
     */
    override suspend fun parseAndValidateRawData(
        rawData: Map<String, String>,
    ): Result<PushEventPayload> = PushPayloadSanitizer.parseAndValidate(rawData)

    /**
     * Verifies payload hygiene, active session, server-time TTL, and C02 permissions,
     * then emits the resolved deep-link route on [routedEvents].
     *
     * @param payload Sanitized push event payload.
     * @param serverNowEpochMillis Optional server UTC epoch millis override for deterministic tests.
     * @return [Result.success] with [PushRouteResult] (`isSimulated = false`) or [Result.failure] with [ContractError].
     */
    override suspend fun routeEvent(
        payload: PushEventPayload,
        serverNowEpochMillis: Long?,
    ): Result<PushRouteResult> {
        PushPayloadSanitizer.validatePayload(payload).getOrElse { return Result.failure(it) }

        val actorUid = resolveVerifiedSessionUid().getOrElse { return Result.failure(it) }

        if (payload.recipientAccountId != null && payload.recipientAccountId != actorUid) {
            return Result.failure(ContractError.Forbidden("Push event does not match signed-in account"))
        }

        val now = serverNowEpochMillis
            ?: serverTimeProvider.currentServerTimeMillis(actorUid)
            ?: return Result.failure(
                ContractError.Retryable("Unable to verify server time for push authorization"),
            )
        verifySessionUnchanged(actorUid)?.let { return Result.failure(it) }
        val routeResult = when (payload.type) {
            PushEventType.CALL_INCOMING,
            PushEventType.CALL_MISSED,
                -> routeCallEvent(actorUid, payload, now)
            PushEventType.CALL_REVOKED -> Result.success(
                buildResult(
                    payload = payload,
                    deepLinkRoute = GlueckScreen.S11TwoWayCall.createRoute(payload.targetRouteId),
                    directive = PushRouteDirective.DISCONNECT_CALL,
                ),
            )
            PushEventType.HELP_REQUEST_CREATED,
            PushEventType.HELP_REQUEST_CLAIMED,
            PushEventType.HELP_REQUEST_UNCLAIMED,
                -> routeHelpRequest(actorUid, payload, now)
            PushEventType.CHAT_MESSAGE_NEW -> routeChatMessage(actorUid, payload, now)
            PushEventType.HEALTH_THRESHOLD_EXCEEDED -> accessChecker.checkAccess(
                actorId = actorUid,
                profileId = payload.targetRouteId,
                scope = CareScope.HEALTH_TRACKING,
                action = CareAction.READ,
                serverNowEpochMillis = now,
            ).map {
                buildResult(
                    payload = payload,
                    deepLinkRoute = GlueckScreen.S07HealthTracking.createRoute(payload.targetRouteId),
                    directive = PushRouteDirective.NAVIGATE,
                )
            }
            PushEventType.ACCESS_CHANGED -> Result.success(
                buildResult(
                    payload = payload,
                    deepLinkRoute = GlueckScreen.S02AccessSharing.createRoute(payload.targetRouteId),
                    directive = PushRouteDirective.REFRESH_ACCESS,
                ),
            )
            PushEventType.SYNC_HINT -> Result.success(
                buildResult(
                    payload = payload,
                    deepLinkRoute = GlueckScreen.S13HomeWidget.createRoute(),
                    directive = PushRouteDirective.TRIGGER_SYNC,
                ),
            )
        }

        verifySessionUnchanged(actorUid)?.let { return Result.failure(it) }
        return routeResult.onSuccess { resolved ->
            _routedEvents.emit(resolved)
        }
    }

    private fun resolveVerifiedSessionUid(): Result<String> {
        val session = authRepository.currentSession.value
        if (!session.isSignedIn || session.uid.isBlank()) {
            return Result.failure(ContractError.Unauthenticated("Sign in required to open push event"))
        }
        val provider = sessionProvider
        if (enforceFirebaseSession && provider != null) {
            val firebaseUid = provider.currentUid()
            if (firebaseUid.isNullOrBlank()) {
                return Result.failure(ContractError.Unauthenticated("No active Firebase session for push event"))
            }
            if (firebaseUid != session.uid) {
                return Result.failure(ContractError.Forbidden("Firebase UID does not match active session"))
            }
        }
        return Result.success(session.uid)
    }

    private fun verifySessionUnchanged(expectedUid: String): ContractError? {
        val current = resolveVerifiedSessionUid().getOrElse { return it as? ContractError ?: ContractError.Unauthenticated("Session ended") }
        return if (current != expectedUid) {
            ContractError.Forbidden("Account changed while authorizing push event")
        } else {
            null
        }
    }

    /**
     * Parses, sanitizes, authorizes, and routes a raw FCM data map in one call.
     *
     * @param rawData Raw FCM key-value data payload.
     * @param serverNowEpochMillis Optional server UTC epoch millis override.
     * @return [Result.success] with [PushRouteResult] or [Result.failure] with [ContractError].
     */
    override suspend fun routeRawData(
        rawData: Map<String, String>,
        serverNowEpochMillis: Long?,
    ): Result<PushRouteResult> {
        val payload = parseAndValidateRawData(rawData).getOrElse { return Result.failure(it) }
        return routeEvent(payload, serverNowEpochMillis)
    }

    private suspend fun routeCallEvent(
        calleeUid: String,
        payload: PushEventPayload,
        serverNow: Long,
    ): Result<PushRouteResult> {
        val callerUid = payload.senderAccountId
            ?: return Result.failure(
                ContractError.Forbidden("${payload.type.name} push missing senderAccountId"),
            )

        return accessChecker.canReceiveCall(
            callerAccountId = callerUid,
            calleeAccountId = calleeUid,
            context = CallContextRef(
                profileId = payload.profileId,
                engagementId = payload.engagementId,
            ),
            serverNowEpochMillis = serverNow,
        ).map {
            buildResult(
                payload = payload,
                deepLinkRoute = GlueckScreen.S11TwoWayCall.createRoute(payload.targetRouteId),
                directive = PushRouteDirective.NAVIGATE,
            )
        }
    }

    private suspend fun routeHelpRequest(
        actorUid: String,
        payload: PushEventPayload,
        serverNow: Long,
    ): Result<PushRouteResult> {
        val profileId = payload.profileId
            ?: return Result.failure(ContractError.Forbidden("Help request push missing profileId"))

        val primaryCheck = accessChecker.checkAccess(
            actorId = actorUid,
            profileId = profileId,
            scope = CareScope.PROFILE_CORE,
            action = CareAction.READ,
            engagementId = payload.engagementId,
            serverNowEpochMillis = serverNow,
        )
        val effectiveCheck = if (primaryCheck.isFailure &&
            primaryCheck.exceptionOrNull() !is ContractError.Expired &&
            payload.engagementId != null
        ) {
            accessChecker.checkAccess(
                actorId = actorUid,
                profileId = profileId,
                scope = CareScope.CARE_TASKS_HANDOFF,
                action = CareAction.READ,
                engagementId = payload.engagementId,
                serverNowEpochMillis = serverNow,
            )
        } else {
            primaryCheck
        }

        return effectiveCheck.map {
            buildResult(
                payload = payload,
                deepLinkRoute = GlueckScreen.S18HelpRequest.createRoute(payload.targetRouteId),
                directive = PushRouteDirective.NAVIGATE,
            )
        }
    }

    private suspend fun routeChatMessage(
        actorUid: String,
        payload: PushEventPayload,
        serverNow: Long,
    ): Result<PushRouteResult> {
        val profileId = payload.profileId
            ?: return Result.failure(ContractError.Forbidden("Chat message push missing profileId"))

        return accessChecker.checkAccess(
            actorId = actorUid,
            profileId = profileId,
            scope = CareScope.CARE_CHAT,
            action = CareAction.READ,
            engagementId = payload.engagementId,
            serverNowEpochMillis = serverNow,
        ).map {
            buildResult(
                payload = payload,
                deepLinkRoute = GlueckScreen.S25ChatChannels.createRoute(payload.targetRouteId),
                directive = PushRouteDirective.NAVIGATE,
            )
        }
    }

    private fun buildResult(
        payload: PushEventPayload,
        deepLinkRoute: String,
        directive: PushRouteDirective,
    ): PushRouteResult = PushRouteResult(
        eventId = payload.eventId,
        type = payload.type,
        deepLinkRoute = deepLinkRoute,
        genericTitleKey = payload.genericTitleKey,
        directive = directive,
        isSimulated = false,
    )
}
