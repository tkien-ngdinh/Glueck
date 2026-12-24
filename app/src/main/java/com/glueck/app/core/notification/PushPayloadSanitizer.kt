package com.glueck.app.core.notification

import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.PushEventPayload
import com.glueck.app.core.contracts.PushEventType
import com.glueck.app.core.contracts.PushGenericTitleKey

/**
 * Strict allowlist sanitizer for T02b FCM push payloads.
 *
 * Rejects any unexpected/sensitive key (medication names, prescriptions, GPS coordinates,
 * private chat text) and enforces opaque-ID syntax before a payload can be routed.
 */
object PushPayloadSanitizer {

    const val KEY_EVENT_ID = "eventId"
    const val KEY_EVENT_TYPE = "eventType"
    const val KEY_TARGET_ROUTE_ID = "targetRouteId"
    const val KEY_GENERIC_TITLE_KEY = "genericTitleKey"
    const val KEY_OCCURRED_AT = "occurredAtEpochMillis"
    const val KEY_PROFILE_ID = "profileId"
    const val KEY_ENGAGEMENT_ID = "engagementId"
    const val KEY_SENDER_ACCOUNT_ID = "senderAccountId"
    const val KEY_RECIPIENT_ACCOUNT_ID = "recipientAccountId"

    /** Strict allowlist of permitted FCM data keys. All other keys are rejected. */
    val ALLOWED_KEYS: Set<String> = setOf(
        KEY_EVENT_ID,
        KEY_EVENT_TYPE,
        KEY_TARGET_ROUTE_ID,
        KEY_GENERIC_TITLE_KEY,
        KEY_OCCURRED_AT,
        KEY_PROFILE_ID,
        KEY_ENGAGEMENT_ID,
        KEY_SENDER_ACCOUNT_ID,
        KEY_RECIPIENT_ACCOUNT_ID,
    )

    private val OPAQUE_ID_REGEX = Regex("^[A-Za-z0-9._:-]{1,128}$")

    /**
     * Parses and strictly validates a raw FCM data map into a [PushEventPayload].
     *
     * @param rawData Raw FCM key-value map.
     * @return [Result.success] with a clean [PushEventPayload], or [Result.failure]
     * with [ContractError.Forbidden] if any unknown key or invalid value is detected.
     */
    fun parseAndValidate(rawData: Map<String, String>): Result<PushEventPayload> {
        if (rawData.isEmpty()) {
            return Result.failure(ContractError.Forbidden("Push payload must not be empty"))
        }

        val disallowedKeys = rawData.keys - ALLOWED_KEYS
        if (disallowedKeys.isNotEmpty()) {
            return Result.failure(
                ContractError.Forbidden(
                    "Push payload contains disallowed keys: ${disallowedKeys.sorted().joinToString()}",
                ),
            )
        }

        val eventTypeRaw = rawData[KEY_EVENT_TYPE]
        val eventType = PushEventType.entries.firstOrNull { it.name == eventTypeRaw }
            ?: return Result.failure(ContractError.Forbidden("Unknown push eventType"))

        val titleKey = PushGenericTitleKey.fromWireValue(rawData[KEY_GENERIC_TITLE_KEY])
            ?: return Result.failure(ContractError.Forbidden("Invalid or non-generic push title key"))

        val occurredAt = rawData[KEY_OCCURRED_AT]?.toLongOrNull()
            ?: return Result.failure(ContractError.Forbidden("Invalid occurredAtEpochMillis"))

        val payload = PushEventPayload(
            eventId = rawData[KEY_EVENT_ID].orEmpty(),
            type = eventType,
            targetRouteId = rawData[KEY_TARGET_ROUTE_ID].orEmpty(),
            genericTitleKey = titleKey,
            occurredAtEpochMillis = occurredAt,
            profileId = rawData[KEY_PROFILE_ID]?.takeIf { it.isNotBlank() },
            engagementId = rawData[KEY_ENGAGEMENT_ID]?.takeIf { it.isNotBlank() },
            senderAccountId = rawData[KEY_SENDER_ACCOUNT_ID]?.takeIf { it.isNotBlank() },
            recipientAccountId = rawData[KEY_RECIPIENT_ACCOUNT_ID]?.takeIf { it.isNotBlank() },
        )
        return validatePayload(payload)
    }

    /**
     * Validates an already-constructed [PushEventPayload] to ensure all IDs are opaque,
     * safe against path traversal, and free of free-form text.
     *
     * @param payload Structured push event payload.
     * @return [Result.success] with [payload], or [Result.failure] with [ContractError.Forbidden].
     */
    fun validatePayload(payload: PushEventPayload): Result<PushEventPayload> {
        if (!isValidOpaqueId(payload.eventId)) {
            return Result.failure(ContractError.Forbidden("Invalid push eventId"))
        }
        if (!isValidOpaqueId(payload.targetRouteId)) {
            return Result.failure(ContractError.Forbidden("Invalid push targetRouteId"))
        }
        if (payload.occurredAtEpochMillis <= 0L) {
            return Result.failure(ContractError.Forbidden("occurredAtEpochMillis must be positive"))
        }
        if (payload.profileId != null && !isValidOpaqueId(payload.profileId)) {
            return Result.failure(ContractError.Forbidden("Invalid push profileId"))
        }
        if (payload.engagementId != null && !isValidOpaqueId(payload.engagementId)) {
            return Result.failure(ContractError.Forbidden("Invalid push engagementId"))
        }
        if (payload.senderAccountId != null && !isValidOpaqueId(payload.senderAccountId)) {
            return Result.failure(ContractError.Forbidden("Invalid push senderAccountId"))
        }
        if (payload.recipientAccountId != null && !isValidOpaqueId(payload.recipientAccountId)) {
            return Result.failure(ContractError.Forbidden("Invalid push recipientAccountId"))
        }
        if (!isMatchingTitleKey(payload.type, payload.genericTitleKey)) {
            return Result.failure(ContractError.Forbidden("genericTitleKey does not match eventType"))
        }
        validateRequiredContextFields(payload).getOrElse { return Result.failure(it) }
        return Result.success(payload)
    }

    private fun isValidOpaqueId(value: String): Boolean =
        OPAQUE_ID_REGEX.matches(value) && !value.contains("..")

    private fun isMatchingTitleKey(
        type: PushEventType,
        titleKey: PushGenericTitleKey,
    ): Boolean = when (type) {
        PushEventType.CALL_INCOMING -> titleKey == PushGenericTitleKey.CALL_INCOMING
        PushEventType.CALL_REVOKED -> titleKey == PushGenericTitleKey.CALL_REVOKED
        PushEventType.CALL_MISSED -> titleKey == PushGenericTitleKey.CALL_MISSED
        PushEventType.HELP_REQUEST_CREATED,
        PushEventType.HELP_REQUEST_CLAIMED,
        PushEventType.HELP_REQUEST_UNCLAIMED,
            -> titleKey == PushGenericTitleKey.HELP_REQUEST
        PushEventType.CHAT_MESSAGE_NEW -> titleKey == PushGenericTitleKey.CHAT_MESSAGE
        PushEventType.HEALTH_THRESHOLD_EXCEEDED -> titleKey == PushGenericTitleKey.HEALTH_THRESHOLD
        PushEventType.ACCESS_CHANGED -> titleKey == PushGenericTitleKey.ACCESS_CHANGED
        PushEventType.SYNC_HINT -> titleKey == PushGenericTitleKey.SYNC_HINT
    }

    private fun validateRequiredContextFields(payload: PushEventPayload): Result<Unit> =
        when (payload.type) {
            PushEventType.HEALTH_THRESHOLD_EXCEEDED -> if (
                payload.profileId != null && payload.targetRouteId == payload.profileId &&
                payload.engagementId == null && payload.senderAccountId == null
            ) Result.success(Unit) else Result.failure(ContractError.Forbidden("Invalid threshold push context"))

            PushEventType.CALL_INCOMING,
            PushEventType.CALL_MISSED,
                -> if (payload.senderAccountId == null) {
                Result.failure(
                    ContractError.Forbidden("${payload.type.name} requires senderAccountId"),
                )
            } else {
                Result.success(Unit)
            }

            PushEventType.HELP_REQUEST_CREATED,
            PushEventType.HELP_REQUEST_CLAIMED,
            PushEventType.HELP_REQUEST_UNCLAIMED,
            PushEventType.CHAT_MESSAGE_NEW,
                -> if (payload.profileId == null) {
                Result.failure(
                    ContractError.Forbidden("${payload.type.name} requires profileId"),
                )
            } else {
                Result.success(Unit)
            }

            PushEventType.CALL_REVOKED,
            PushEventType.ACCESS_CHANGED,
            PushEventType.SYNC_HINT,
                -> Result.success(Unit)
        }
}
