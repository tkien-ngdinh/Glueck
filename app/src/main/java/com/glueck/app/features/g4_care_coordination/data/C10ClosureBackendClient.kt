package com.glueck.app.features.g4_care_coordination.data

import com.glueck.app.BuildConfig
import com.glueck.app.core.contracts.PushEventPayload
import com.glueck.app.core.contracts.PushEventType
import com.glueck.app.core.contracts.PushGenericTitleKey
import com.glueck.app.core.data.DataSourceMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Result of notifying the Render backend to terminate active C11 calls linked to a closed/canceled engagement.
 */
data class EngagementCallRevokeSummary(
    val contacted: Boolean = false,
    val revokedCallIds: List<String> = emptyList(),
    val roomCleanupPending: Boolean = false,
    val errorMessage: String? = null,
)

/**
 * Observable status of asynchronous post-closure side effects (C11 call disconnect & T02b pushes).
 */
typealias ClosureSideEffectMap = Map<String, EngagementClosureSideEffectState>

data class EngagementClosureSideEffectState(
    val disconnectingCalls: Boolean = false,
    val callDisconnectFailed: Boolean = false,
    val revokedCallIds: List<String> = emptyList(),
)

/**
 * C10-T06 RTC disconnect hook calling `POST /calls/revoke-engagement` on the zero-Blaze Render backend (#129).
 */
interface C10ClosureBackendClient {
    /**
     * Requests immediate termination of active C11 calls tied to ([profileId], [engagementId]).
     * When [targetAccountId] is non-null (C23 shift handover), only calls involving that account are ended.
     */
    suspend fun revokeEngagementCalls(
        profileId: String,
        engagementId: String,
        targetAccountId: String? = null,
    ): EngagementCallRevokeSummary
}

@Singleton
class RenderC10ClosureBackendClient @Inject constructor(
    private val mode: DataSourceMode,
    private val idTokenProvider: BackendIdTokenProvider,
    private val transport: BackendHttpTransport,
) : C10ClosureBackendClient {

    override suspend fun revokeEngagementCalls(
        profileId: String,
        engagementId: String,
        targetAccountId: String?,
    ): EngagementCallRevokeSummary {
        if (mode == DataSourceMode.FAKE) {
            return EngagementCallRevokeSummary(contacted = true)
        }

        val baseUrl = GlueckBackendConfig.resolveBaseUrl(
            mode = mode,
            configuredBaseUrl = BuildConfig.GLUECK_BACKEND_BASE_URL,
            emulatorHost = BuildConfig.FIREBASE_EMULATOR_HOST,
        ) ?: return EngagementCallRevokeSummary(
            contacted = false,
            errorMessage = "Backend URL is not configured.",
        )

        val token = idTokenProvider.getIdToken()?.takeIf { it.isNotBlank() }
            ?: return EngagementCallRevokeSummary(
                contacted = false,
                errorMessage = "Missing Firebase ID token.",
            )

        val payload = JSONObject()
            .put("profileId", profileId.trim())
            .put("engagementId", engagementId.trim())
            .apply {
                targetAccountId?.trim()?.takeIf { it.isNotEmpty() }?.let { put("targetAccountId", it) }
            }
            .toString()

        return runCatching {
            val response = transport.postJson(
                url = "$baseUrl/calls/revoke-engagement",
                jsonBody = payload,
                headers = mapOf("Authorization" to "Bearer $token"),
            )
            if (response.statusCode !in 200..299) {
                return@runCatching EngagementCallRevokeSummary(
                    contacted = false,
                    errorMessage = "HTTP ${response.statusCode}",
                )
            }
            val json = JSONObject(response.body)
            val idsArray = json.optJSONArray("revokedCallIds")
            val revoked = buildList {
                if (idsArray != null) {
                    for (i in 0 until idsArray.length()) {
                        val id = idsArray.optString(i)
                        if (id.isNotBlank()) add(id)
                    }
                }
            }
            val pending = json.optBoolean("roomCleanupPending", false)
            EngagementCallRevokeSummary(
                contacted = true,
                revokedCallIds = revoked,
                roomCleanupPending = pending,
            )
        }.getOrElse { err ->
            EngagementCallRevokeSummary(
                contacted = false,
                errorMessage = err::class.java.simpleName,
            )
        }
    }
}

object NoOpC10ClosureBackendClient : C10ClosureBackendClient {
    override suspend fun revokeEngagementCalls(
        profileId: String,
        engagementId: String,
        targetAccountId: String?,
    ): EngagementCallRevokeSummary = EngagementCallRevokeSummary(contacted = true)
}

/**
 * Application-scoped coordinator executing C10-T06 post-closure network side effects
 * (C11 call termination + `ACCESS_CHANGED` / `SYNC_HINT` push notifications) outside
 * `viewModelScope` so navigating away from S10 never drops revocation pushes or call teardown.
 */
@Singleton
class G4ClosureSideEffectsCoordinator internal constructor(
    private val closureBackendClient: C10ClosureBackendClient,
    private val pushDispatcher: GlueckBackendPushDispatcher?,
    private val appScope: CoroutineScope,
    private val clock: () -> Long,
) {
    @Inject
    constructor(
        closureBackendClient: C10ClosureBackendClient,
        pushDispatcher: GlueckBackendPushDispatcher,
    ) : this(
        closureBackendClient = closureBackendClient,
        pushDispatcher = pushDispatcher,
        appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
        clock = { System.currentTimeMillis() },
    )

    private val _stateByEngagement = MutableStateFlow<ClosureSideEffectMap>(emptyMap())
    val stateByEngagement: StateFlow<ClosureSideEffectMap> = _stateByEngagement.asStateFlow()

    /**
     * Dispatches call termination and cross-party revocation pushes asynchronously in [appScope].
     */
    fun dispatchPostClosure(
        profileId: String,
        engagementId: String,
        revokedHelperUids: List<String>,
        syncRecipients: List<String>,
    ) {
        if (profileId.isBlank() || engagementId.isBlank()) return
        triggerCallDisconnect(profileId, engagementId)

        val dispatcher = pushDispatcher ?: return
        val accessTargets = revokedHelperUids.filter { it.isNotBlank() }.distinct().take(20)
        val syncTargets = syncRecipients.filter { it.isNotBlank() }.distinct().take(20)

        if (accessTargets.isNotEmpty()) {
            appScope.launch {
                runCatching {
                    dispatcher.dispatchPushEvent(
                        recipientAccountIds = accessTargets,
                        payload = PushEventPayload(
                            eventId = "evt-c10-close-${UUID.randomUUID()}",
                            type = PushEventType.ACCESS_CHANGED,
                            targetRouteId = profileId,
                            genericTitleKey = PushGenericTitleKey.ACCESS_CHANGED,
                            occurredAtEpochMillis = clock(),
                            profileId = profileId,
                            engagementId = engagementId,
                        ),
                    )
                }
            }
        }
        if (syncTargets.isNotEmpty()) {
            appScope.launch {
                runCatching {
                    dispatcher.dispatchPushEvent(
                        recipientAccountIds = syncTargets,
                        payload = PushEventPayload(
                            eventId = "evt-c10-sync-${UUID.randomUUID()}",
                            type = PushEventType.SYNC_HINT,
                            targetRouteId = engagementId,
                            genericTitleKey = PushGenericTitleKey.SYNC_HINT,
                            occurredAtEpochMillis = clock(),
                            profileId = profileId,
                            engagementId = engagementId,
                        ),
                    )
                }
            }
        }
    }

    /** Retries C11 call termination on Render after a previous disconnect failure. */
    fun retryCallDisconnect(profileId: String, engagementId: String) {
        if (profileId.isBlank() || engagementId.isBlank()) return
        triggerCallDisconnect(profileId, engagementId)
    }

    private fun triggerCallDisconnect(profileId: String, engagementId: String) {
        _stateByEngagement.update { current ->
            current + (
                engagementId to EngagementClosureSideEffectState(
                    disconnectingCalls = true,
                    callDisconnectFailed = false,
                )
            )
        }
        appScope.launch {
            val result = closureBackendClient.revokeEngagementCalls(profileId, engagementId)
            _stateByEngagement.update { current ->
                current + (
                    engagementId to EngagementClosureSideEffectState(
                        disconnectingCalls = false,
                        callDisconnectFailed = !result.contacted,
                        revokedCallIds = result.revokedCallIds,
                    )
                )
            }
        }
    }
}
