import { onRequest } from "firebase-functions/v2/https";

/**
 * T02b FCM Push Event Dispatcher skeleton (owned by G4 - Quỳnh).
 *
 * Enforces strict allowlist payload sanitization on the server side so sensitive data
 * (medication names, prescriptions, GPS coordinates, private chat text) can never enter
 * FCM payloads or appear on lock screens.
 *
 * Week 1 (Spark / Local Emulator): validates request auth header & payload hygiene and
 * returns the sanitized data-only FCM envelope without sending live device notifications.
 */

export type PushEventType =
  | "CALL_INCOMING"
  | "CALL_REVOKED"
  | "CALL_MISSED"
  | "HELP_REQUEST_CREATED"
  | "HELP_REQUEST_CLAIMED"
  | "HELP_REQUEST_UNCLAIMED"
  | "CHAT_MESSAGE_NEW"
  | "ACCESS_CHANGED"
  | "SYNC_HINT";

export type PushGenericTitleKey =
  | "push_title_call_incoming"
  | "push_title_call_revoked"
  | "push_title_call_missed"
  | "push_title_help_request"
  | "push_title_chat_message"
  | "push_title_access_changed"
  | "push_title_sync_hint";

export interface SanitizedFcmDataPayload {
  eventId: string;
  eventType: PushEventType;
  targetRouteId: string;
  genericTitleKey: PushGenericTitleKey;
  occurredAtEpochMillis: string;
  profileId?: string;
  engagementId?: string;
  senderAccountId?: string;
}

export type PushValidationResult =
  | { ok: true; recipientAccountIds: string[]; data: SanitizedFcmDataPayload }
  | { ok: false; code: "INVALID_PAYLOAD" | "DISALLOWED_KEYS"; reason: string };

const ALLOWED_REQUEST_KEYS = new Set<string>([
  "recipientAccountIds",
  "eventId",
  "eventType",
  "targetRouteId",
  "genericTitleKey",
  "occurredAtEpochMillis",
  "profileId",
  "engagementId",
  "senderAccountId",
]);

const EXPECTED_TITLE_BY_EVENT: Record<PushEventType, PushGenericTitleKey> = {
  CALL_INCOMING: "push_title_call_incoming",
  CALL_REVOKED: "push_title_call_revoked",
  CALL_MISSED: "push_title_call_missed",
  HELP_REQUEST_CREATED: "push_title_help_request",
  HELP_REQUEST_CLAIMED: "push_title_help_request",
  HELP_REQUEST_UNCLAIMED: "push_title_help_request",
  CHAT_MESSAGE_NEW: "push_title_chat_message",
  ACCESS_CHANGED: "push_title_access_changed",
  SYNC_HINT: "push_title_sync_hint",
};

const REQUIRED_CONTEXT_FIELDS_BY_EVENT: Record<
  PushEventType,
  ReadonlyArray<"senderAccountId" | "profileId">
> = {
  CALL_INCOMING: ["senderAccountId"],
  CALL_MISSED: ["senderAccountId"],
  CALL_REVOKED: [],
  HELP_REQUEST_CREATED: ["profileId"],
  HELP_REQUEST_CLAIMED: ["profileId"],
  HELP_REQUEST_UNCLAIMED: ["profileId"],
  CHAT_MESSAGE_NEW: ["profileId"],
  ACCESS_CHANGED: [],
  SYNC_HINT: [],
};

const OPAQUE_ID_REGEX = /^[A-Za-z0-9._:-]{1,128}$/;

/**
 * Checks whether a value is a safe opaque identifier without whitespace or path traversal.
 *
 * @param value Candidate value to check.
 * @returns True if value is a safe opaque ID string.
 */
function isValidOpaqueId(value: unknown): value is string {
  return (
    typeof value === "string" &&
    OPAQUE_ID_REGEX.test(value) &&
    !value.includes("..")
  );
}

/**
 * Validates and builds a sanitized, data-only FCM push payload from an untrusted request body.
 * Rejects any key outside [ALLOWED_REQUEST_KEYS] to block PHI/PII leakage.
 *
 * @param rawBody Untrusted JSON request body.
 * @returns [PushValidationResult] containing the sanitized payload or a structured rejection reason.
 */
export function validateAndBuildPushPayload(
  rawBody: unknown
): PushValidationResult {
  if (typeof rawBody !== "object" || rawBody === null || Array.isArray(rawBody)) {
    return {
      ok: false,
      code: "INVALID_PAYLOAD",
      reason: "Request body must be a JSON object.",
    };
  }

  const record = rawBody as Record<string, unknown>;
  const disallowedKeys = Object.keys(record).filter(
    (key) => !ALLOWED_REQUEST_KEYS.has(key)
  );
  if (disallowedKeys.length > 0) {
    return {
      ok: false,
      code: "DISALLOWED_KEYS",
      reason: `Disallowed payload keys rejected: ${disallowedKeys.sort().join(", ")}`,
    };
  }

  const recipientsRaw = record["recipientAccountIds"];
  if (
    !Array.isArray(recipientsRaw) ||
    recipientsRaw.length === 0 ||
    recipientsRaw.length > 20 ||
    !recipientsRaw.every((uid) => isValidOpaqueId(uid))
  ) {
    return {
      ok: false,
      code: "INVALID_PAYLOAD",
      reason: "recipientAccountIds must be a non-empty array (max 20) of valid account IDs.",
    };
  }

  const eventId = record["eventId"];
  const targetRouteId = record["targetRouteId"];
  if (!isValidOpaqueId(eventId) || !isValidOpaqueId(targetRouteId)) {
    return {
      ok: false,
      code: "INVALID_PAYLOAD",
      reason: "eventId and targetRouteId must be valid opaque IDs.",
    };
  }

  const eventTypeRaw = record["eventType"];
  if (
    typeof eventTypeRaw !== "string" ||
    !(eventTypeRaw in EXPECTED_TITLE_BY_EVENT)
  ) {
    return {
      ok: false,
      code: "INVALID_PAYLOAD",
      reason: "Unknown or missing eventType.",
    };
  }
  const eventType = eventTypeRaw as PushEventType;

  const expectedTitleKey = EXPECTED_TITLE_BY_EVENT[eventType];
  const titleKeyRaw = record["genericTitleKey"];
  if (titleKeyRaw !== expectedTitleKey) {
    return {
      ok: false,
      code: "INVALID_PAYLOAD",
      reason: `genericTitleKey must be '${expectedTitleKey}' for eventType '${eventType}'.`,
    };
  }

  const occurredAtRaw = record["occurredAtEpochMillis"];
  const occurredAtNum =
    typeof occurredAtRaw === "number"
      ? occurredAtRaw
      : typeof occurredAtRaw === "string"
        ? Number(occurredAtRaw)
        : NaN;
  if (!Number.isSafeInteger(occurredAtNum) || occurredAtNum <= 0) {
    return {
      ok: false,
      code: "INVALID_PAYLOAD",
      reason: "occurredAtEpochMillis must be a positive integer epoch timestamp.",
    };
  }

  const data: SanitizedFcmDataPayload = {
    eventId,
    eventType,
    targetRouteId,
    genericTitleKey: expectedTitleKey,
    occurredAtEpochMillis: String(occurredAtNum),
  };

  for (const optionalKey of ["profileId", "engagementId", "senderAccountId"] as const) {
    const optionalVal = record[optionalKey];
    if (optionalVal !== undefined && optionalVal !== null) {
      if (!isValidOpaqueId(optionalVal)) {
        return {
          ok: false,
          code: "INVALID_PAYLOAD",
          reason: `${optionalKey} must be a valid opaque ID when provided.`,
        };
      }
      data[optionalKey] = optionalVal;
    }
  }

  for (const requiredField of REQUIRED_CONTEXT_FIELDS_BY_EVENT[eventType]) {
    if (!data[requiredField]) {
      return {
        ok: false,
        code: "INVALID_PAYLOAD",
        reason: `${eventType} requires ${requiredField}.`,
      };
    }
  }

  return {
    ok: true,
    recipientAccountIds: recipientsRaw,
    data,
  };
}

/**
 * HTTP Cloud Function skeleton (region asia-southeast1) for dispatching sanitized T02b push events.
 * Week 2 (GĐ2a) will attach Firebase ID Token verification, C02 AccessChecker, and admin.messaging().
 */
export const dispatchPushEvent = onRequest(
  { region: "asia-southeast1" },
  (req, res) => {
    if (req.method !== "POST") {
      res.status(405).json({ ok: false, error: "METHOD_NOT_ALLOWED" });
      return;
    }

    const authHeader = req.headers.authorization;
    if (!authHeader || !authHeader.startsWith("Bearer ")) {
      res.status(401).json({ ok: false, error: "UNAUTHENTICATED" });
      return;
    }

    const validation = validateAndBuildPushPayload(req.body);
    if (!validation.ok) {
      res.status(400).json({
        ok: false,
        error: validation.code,
        message: validation.reason,
      });
      return;
    }

    // Week 1 Spark/Emulator stub: returns sanitized data-only FCM envelope without live FCM delivery.
    res.status(200).json({
      ok: true,
      mode: "spark-emulator-stub",
      recipientCount: validation.recipientAccountIds.length,
      fcmDataPayload: validation.data,
    });
  }
);