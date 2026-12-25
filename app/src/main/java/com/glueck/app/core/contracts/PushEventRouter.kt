package com.glueck.app.core.contracts

import kotlinx.coroutines.flow.Flow

/**
 * T02b FCM Push Router & Event Dispatcher contract, owned by G4 (Quỳnh - BE Lead).
 *
 * Centralizes push notification routing for C11 (calls), C18 (help requests),
 * C25 (chat channels), C02 (access changes), and T03 (sync hints).
 *
 * Security invariants:
 * - FCM payloads must NEVER contain sensitive data (medication names, prescriptions,
 *   GPS coordinates, or private chat content).
 * - Before opening any protected route, the router MUST re-verify current permissions
 *   through [AccessChecker].
 */
interface PushEventRouter {

    /**
     * Stream of validated, authorized push routing results for app-level observers
     * (e.g., Navigation host, C11 RTC revoke handler, C02 cache lock, T03 sync trigger).
     */
    val routedEvents: Flow<PushRouteResult>

    /**
     * Parses and validates a raw FCM data map into a strictly sanitized [PushEventPayload].
     * Rejects payloads containing unexpected/sensitive keys or malformed opaque IDs.
     *
     * @param rawData Raw key-value map received from FCM data payload.
     * @return [Result.success] with a sanitized [PushEventPayload], or [Result.failure]
     * with [ContractError.Forbidden] when the payload violates safety constraints.
     */
    suspend fun parseAndValidateRawData(rawData: Map<String, String>): Result<PushEventPayload>

    /**
     * Verifies payload cleanliness, current session, and [AccessChecker] permissions,
     * then resolves the safe internal deep-link route and [PushRouteDirective].
     *
     * @param payload Sanitized push event payload.
     * @param serverNowEpochMillis Optional server UTC epoch millis override for deterministic tests.
     * @return [Result.success] with [PushRouteResult], or [Result.failure] with
     * [ContractError.Unauthenticated], [ContractError.Expired], or [ContractError.Forbidden].
     */
    suspend fun routeEvent(
        payload: PushEventPayload,
        serverNowEpochMillis: Long? = null,
    ): Result<PushRouteResult>

    /**
     * Convenience entry point combining [parseAndValidateRawData] and [routeEvent].
     *
     * @param rawData Raw FCM key-value data payload.
     * @param serverNowEpochMillis Optional server UTC epoch millis override for deterministic tests.
     * @return [Result.success] with [PushRouteResult] or [Result.failure] with [ContractError].
     */
    suspend fun routeRawData(
        rawData: Map<String, String>,
        serverNowEpochMillis: Long? = null,
    ): Result<PushRouteResult>
}

/**
 * Canonical push event codes supported by T02b across Glueck packages.
 */
enum class PushEventType {
    /** C11: Incoming 1-1 audio/video call invitation. */
    CALL_INCOMING,

    /** C11: Active call or CallPolicy was revoked; receiver must terminate RTC immediately. */
    CALL_REVOKED,

    /** C11: Missed 1-1 call notification. */
    CALL_MISSED,

    /** C18: New help request sent to selected care contacts. */
    HELP_REQUEST_CREATED,

    /** C18: A care contact claimed responsibility for the help request. */
    HELP_REQUEST_CLAIMED,

    /** C18: Help request reached follow-up threshold with no claimant yet. */
    HELP_REQUEST_UNCLAIMED,

    /** C25: New message in a family or care channel (content never included in push). */
    CHAT_MESSAGE_NEW,
    HEALTH_THRESHOLD_EXCEEDED,

    /** C02: Grant or CallPolicy changed/revoked/expired; client must re-evaluate UI & caches. */
    ACCESS_CHANGED,

    /** T03: Lightweight server hint telling the client to trigger offline outbox sync. */
    SYNC_HINT,
}

/**
 * Fixed allowlist of generic, non-sensitive notification title keys rendered on lock screens.
 * Free-form text is forbidden in FCM payloads to prevent PHI/PII leakage.
 */
enum class PushGenericTitleKey(val wireValue: String) {
    CALL_INCOMING("push_title_call_incoming"),
    CALL_REVOKED("push_title_call_revoked"),
    CALL_MISSED("push_title_call_missed"),
    HELP_REQUEST("push_title_help_request"),
    CHAT_MESSAGE("push_title_chat_message"),
    HEALTH_THRESHOLD("push_title_health_threshold"),
    ACCESS_CHANGED("push_title_access_changed"),
    SYNC_HINT("push_title_sync_hint"),
    ;

    companion object {
        /**
         * Resolves a wire string to a known [PushGenericTitleKey], or null if unrecognized.
         *
         * @param value Wire value sent in FCM data map.
         * @return Matching [PushGenericTitleKey] or null.
         */
        fun fromWireValue(value: String?): PushGenericTitleKey? =
            entries.firstOrNull { it.wireValue == value }
    }
}

/**
 * Action directive instructing the Android client how to react after routing succeeds.
 */
enum class PushRouteDirective {
    /** Open [PushRouteResult.deepLinkRoute] via NavController. */
    NAVIGATE,

    /** Immediately instruct C11 to disconnect the active RTC room/participant. */
    DISCONNECT_CALL,

    /** Notify active screens to re-check C02 grants and lock/clear revoked data. */
    REFRESH_ACCESS,

    /** Ask T03 SyncEngine / WorkManager to drain or refresh sync state. */
    TRIGGER_SYNC,
}

/**
 * Minimal, sanitized FCM push payload containing only event metadata and opaque IDs.
 */
data class PushEventPayload(
    val eventId: String,
    val type: PushEventType,
    val targetRouteId: String,
    val genericTitleKey: PushGenericTitleKey,
    val occurredAtEpochMillis: Long,
    val profileId: String? = null,
    val engagementId: String? = null,
    val senderAccountId: String? = null,
    val recipientAccountId: String? = null,
)

/**
 * Verified routing output produced by [PushEventRouter].
 */
data class PushRouteResult(
    val eventId: String,
    val type: PushEventType,
    val deepLinkRoute: String,
    val genericTitleKey: PushGenericTitleKey,
    val directive: PushRouteDirective,
    /** True when produced by FakePushEventRouter; never treated as real FCM delivery. */
    val isSimulated: Boolean = false,
)
