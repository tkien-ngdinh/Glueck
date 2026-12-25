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
 * Week-1 fake implementation of [PushEventRouter] for parallel development across G1–G5.
 *
 * Validates payload hygiene via [PushPayloadSanitizer], reads the authenticated actor from
 * T01 [AuthRepository], re-checks permissions through C02 [AccessChecker], and resolves
 * canonical deep-link routes via [GlueckScreen].
 */
@Singleton
class FakePushEventRouter internal constructor(
    private val authRepository: AuthRepository,
    private val accessChecker: AccessChecker,
    private val clock: () -> Long = { System.currentTimeMillis() },
) : PushEventRouter {

    /**
     * Default constructor injected by Hilt.
     *
     * @param authRepository Active session provider (T01).
     * @param accessChecker Permission & call policy checker (C02).
     */
    @Inject
    constructor(
        authRepository: AuthRepository,
        accessChecker: AccessChecker,
    ) : this(
        authRepository = authRepository,
        accessChecker = accessChecker,
        clock = { System.currentTimeMillis() },
    )

    private val _routedEvents = MutableSharedFlow<PushRouteResult>(extraBufferCapacity = 64)
    override val routedEvents: Flow<PushRouteResult> = _routedEvents.asSharedFlow()

    /**
     * Parses and validates a raw FCM data map using [PushPayloadSanitizer].
     *
     * @param rawData Raw key-value map from FCM.
     * @return [Result.success] with a sanitized [PushEventPayload], or [Result.failure] with [ContractError.Forbidden].
     */
    override suspend fun parseAndValidateRawData(
        rawData: Map<String, String>,
    ): Result<PushEventPayload> = PushPayloadSanitizer.parseAndValidate(rawData)

    /**
     * Validates [payload], verifies active session and C02 permissions, builds the canonical
     * [GlueckScreen] deep-link route, and emits the resulting [PushRouteResult].
     *
     * @param payload Structured push event payload.
     * @param serverNowEpochMillis Optional server UTC epoch millis for deterministic expiry tests.
     * @return [Result.success] with [PushRouteResult] or [Result.failure] with [ContractError].
     */
    override suspend fun routeEvent(
        payload: PushEventPayload,
        serverNowEpochMillis: Long?,
    ): Result<PushRouteResult> {
        PushPayloadSanitizer.validatePayload(payload).getOrElse { return Result.failure(it) }

        val session = authRepository.currentSession.value
        if (!session.isSignedIn || session.uid.isBlank()) {
            return Result.failure(ContractError.Unauthenticated("Sign in required to open push event"))
        }

        if (payload.recipientAccountId != null && payload.recipientAccountId != session.uid) {
            return Result.failure(ContractError.Forbidden("Push event does not match signed-in account"))
        }

        val now = serverNowEpochMillis ?: clock()
        val routeResult = when (payload.type) {
            PushEventType.CALL_INCOMING,
            PushEventType.CALL_MISSED,
                -> routeCallEvent(session.uid, payload, now)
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
                -> routeHelpRequest(session.uid, payload, now)
            PushEventType.CHAT_MESSAGE_NEW -> routeChatMessage(session.uid, payload, now)
            PushEventType.HEALTH_THRESHOLD_EXCEEDED -> accessChecker.checkAccess(
                actorId = session.uid,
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

        return routeResult.onSuccess { resolved ->
            _routedEvents.emit(resolved)
        }
    }

    /**
     * Parses, validates, authorizes, and routes a raw FCM data map in one call.
     *
     * @param rawData Raw key-value map from FCM.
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

        val callCheck = accessChecker.canCall(
            callerAccountId = callerUid,
            calleeAccountId = calleeUid,
            context = CallContextRef(
                profileId = payload.profileId,
                engagementId = payload.engagementId,
            ),
            serverNowEpochMillis = serverNow,
        )
        return callCheck.map {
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
            // External helpers in an active C10 engagement may hold CARE_TASKS_HANDOFF without PROFILE_CORE.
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

        val chatCheck = accessChecker.checkAccess(
            actorId = actorUid,
            profileId = profileId,
            scope = CareScope.CARE_CHAT,
            action = CareAction.READ,
            engagementId = payload.engagementId,
            serverNowEpochMillis = serverNow,
        )
        return chatCheck.map {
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
        isSimulated = true,
    )
}
