/**
 * C18 help requests (G1 #112). The server is the only writer of `help_requests/{requestId}`: every
 * change checks C02 and is committed in one transaction together with the T02b event it owes
 * (`help_events/{eventId}`), so neither a revoked relationship nor a lost connection slips between.
 */

import { conflict, forbidden, expired, type PolicyCheck, type Tx } from "../g1_rtc/callCore";
import { isValidOpaqueId } from "../g4_push/pushCore";

export const RESPONSE_WINDOW_MS = 15 * 60_000;
export const MAX_RECIPIENTS = 10;
export const MAX_NOTE = 500;
const REASONS = ["PICK_UP_ITEMS", "TRANSPORT", "KEEP_COMPANY", "OTHER"];

export type HelpStatus = "WAITING" | "CLAIMED" | "COMPLETED" | "CANCELLED";

export interface HelpDoc {
  requesterAccountId: string;
  recipientAccountIds: string[];
  participants: string[];
  profileId: string;
  reason: string;
  note: string;
  status: HelpStatus;
  claim: { accountId: string; claimedAtEpochMillis: number } | null;
  createdAtEpochMillis: number;
  respondByEpochMillis: number;
  revision: number;
  /** C24 card reference of the sender; never coordinates. Absent when none was attached. */
  locationShare?: LocationCard;
}

export interface LocationCard {
  shareId: string;
  mode: "SNAPSHOT" | "LIVE";
  createdAtEpochMillis: number;
  expiresAtEpochMillis: number;
}

export type HelpRequestView = HelpDoc & { requestId: string };

/** A push still owed for a saved change. `eventId` is stable, so T02b delivers it once. */
export interface HelpEvent {
  eventId: string;
  eventType: "HELP_REQUEST_CREATED" | "HELP_REQUEST_CLAIMED";
  requestId: string;
  actorAccountId: string;
  recipientAccountIds: string[];
  profileId: string;
  occurredAtEpochMillis: number;
  pending: boolean;
}

export interface HelpTx extends Tx {
  /** C02 read inside the transaction, so a revocation cannot commit between check and write. */
  checkPolicy: PolicyCheck;
  /**
   * Whether [uid] may change care coordination of [profileId] (owner or WRITE): the same test T02b
   * applies to the sender of a help push, read inside the transaction.
   */
  canUseProfile: (uid: string, profileId: string, nowMs: number) => Promise<boolean>;
}

export interface HelpStore {
  run<T>(fn: (tx: HelpTx) => Promise<T>): Promise<T>;
}

export interface HelpDeps {
  store: HelpStore;
  now: () => number;
}

const requestPath = (id: string) => `help_requests/${id}`;
export const eventPath = (id: string) => `help_events/${id}`;
const asHelp = (raw: Record<string, unknown> | undefined) => raw as unknown as HelpDoc | undefined;
const record = (value: object) => value as unknown as Record<string, unknown>;
const view = (requestId: string, doc: HelpDoc): HelpRequestView => ({ requestId, ...doc });
const invalid = () => conflict(`A request needs an ID, 1-${MAX_RECIPIENTS} other recipients and a short note`);

/** Only the ID is taken from the client; everything else is read from the C24 session. */
function cardShareId(raw: unknown): string | undefined {
  if (raw === undefined || raw === null) return undefined;
  const { shareId } = raw as Record<string, unknown>;
  if (!isValidOpaqueId(shareId)) throw conflict("Malformed location card");
  return shareId;
}

/**
 * C24: the card must be a share that [actor] made on [profileId] and opened to every recipient.
 * An expired one is still genuine (a late retry); a stopped or revoked one is not.
 */
async function verifiedCard(
  tx: HelpTx,
  actor: string,
  profileId: string,
  shareId: string,
  recipients: string[],
): Promise<LocationCard> {
  const session = await tx.get(`profiles/${profileId}/location_sessions/${shareId}`);
  const { ownerAccountId, mode, status, createdAtEpochMillis, expiresAtEpochMillis, viewerAccountIds } = session ?? {};
  if (
    !session ||
    ownerAccountId !== actor ||
    session.profileId !== profileId ||
    (status !== "ACTIVE" && status !== "EXPIRED") ||
    (mode !== "SNAPSHOT" && mode !== "LIVE") ||
    typeof createdAtEpochMillis !== "number" ||
    typeof expiresAtEpochMillis !== "number" ||
    !Array.isArray(viewerAccountIds) ||
    !recipients.every((recipient) => viewerAccountIds.includes(recipient))
  ) {
    throw forbidden("Location share not usable for this request");
  }
  return { shareId, mode, createdAtEpochMillis, expiresAtEpochMillis };
}

/**
 * C02: may [requester] still be helped by [helper] on this profile? Same direction as a call from
 * requester to helper; a policy of another profile does not count.
 */
async function requireRelationship(
  tx: HelpTx,
  requester: string,
  helper: string,
  profileId: string,
  now: number,
): Promise<void> {
  const decision = await tx.checkPolicy(requester, helper, { profileId }, now);
  if (!decision.ok) throw decision.reason === "expired" ? expired() : forbidden("Not allowed by C02");
}

export async function createHelp(
  deps: HelpDeps,
  actor: string,
  input: {
    requestId?: unknown;
    recipientAccountIds?: unknown;
    profileId?: unknown;
    reason?: unknown;
    note?: unknown;
    locationShare?: unknown;
  },
): Promise<{ request: HelpRequestView; eventId: string }> {
  const { requestId, recipientAccountIds, profileId, reason, note } = input;
  if (
    !isValidOpaqueId(requestId) ||
    !Array.isArray(recipientAccountIds) ||
    !recipientAccountIds.every(isValidOpaqueId) ||
    typeof reason !== "string" ||
    !REASONS.includes(reason) ||
    typeof note !== "string" ||
    note.length > MAX_NOTE
  ) {
    throw invalid();
  }
  const recipients = [...new Set(recipientAccountIds as string[])].sort();
  if (recipients.length < 1 || recipients.length > MAX_RECIPIENTS || recipients.includes(actor)) throw invalid();
  // Without a profile T02b has nowhere to route the push, so nobody would be told.
  if (!isValidOpaqueId(profileId)) throw forbidden("Choose a profile before asking for help");
  const shareId = cardShareId(input.locationShare);

  const now = deps.now();
  const eventId = `help-created-${requestId}`;

  const request = await deps.store.run(async (tx) => {
    const existing = asHelp(await tx.get(requestPath(requestId)));
    if (existing) {
      // The same draft sent again (a retry after a lost answer) returns what was saved.
      if (existing.requesterAccountId !== actor) throw forbidden();
      const same =
        existing.profileId === profileId &&
        existing.reason === reason &&
        existing.note === note &&
        existing.locationShare?.shareId === shareId &&
        JSON.stringify(existing.recipientAccountIds) === JSON.stringify(recipients);
      if (!same) throw conflict("requestId reused for a different request");
      return existing;
    }
    if (!(await tx.canUseProfile(actor, profileId, now))) {
      throw forbidden("Not allowed to ask for help on this profile");
    }
    for (const recipient of recipients) await requireRelationship(tx, actor, recipient, profileId, now);
    const locationShare = shareId ? await verifiedCard(tx, actor, profileId, shareId, recipients) : undefined;
    const doc: HelpDoc = {
      requesterAccountId: actor,
      recipientAccountIds: recipients,
      participants: [actor, ...recipients],
      profileId,
      reason,
      note,
      status: "WAITING",
      claim: null,
      createdAtEpochMillis: now,
      respondByEpochMillis: now + RESPONSE_WINDOW_MS,
      revision: 1,
      // Firestore refuses an undefined field.
      ...(locationShare ? { locationShare } : {}),
    };
    tx.set(requestPath(requestId), record(doc));
    tx.set(
      eventPath(eventId),
      record({
        eventId,
        eventType: "HELP_REQUEST_CREATED",
        requestId,
        actorAccountId: actor,
        recipientAccountIds: recipients,
        profileId,
        occurredAtEpochMillis: now,
        pending: true,
      } satisfies HelpEvent),
    );
    return doc;
  });
  return { request: view(requestId, request), eventId };
}

/** Unknown request and someone else's request look the same. */
async function load(tx: HelpTx, requestId: string, actor: string): Promise<HelpDoc> {
  const doc = asHelp(await tx.get(requestPath(requestId)));
  if (!doc || !doc.participants.includes(actor)) throw forbidden();
  return doc;
}

/**
 * Taking a request on and finishing it change care coordination, so the helper needs the C02
 * relationship and WRITE on the profile. Without WRITE the claim push could not be sent either.
 */
async function requireHelper(tx: HelpTx, doc: HelpDoc, helper: string, now: number): Promise<void> {
  await requireRelationship(tx, doc.requesterAccountId, helper, doc.profileId, now);
  if (!(await tx.canUseProfile(helper, doc.profileId, now))) throw forbidden("Not allowed to help on this profile");
}

export async function claimHelp(
  deps: HelpDeps,
  actor: string,
  requestId: unknown,
  baseRevision: unknown,
): Promise<{ request: HelpRequestView; eventId: string }> {
  if (!isValidOpaqueId(requestId)) throw forbidden();
  const now = deps.now();
  const eventId = `help-claimed-${requestId}`;
  const request = await deps.store.run(async (tx) => {
    const doc = await load(tx, requestId, actor);
    if (!doc.recipientAccountIds.includes(actor)) throw forbidden("Not a recipient");
    // A retried claim by the winner must not fail or create a second one.
    if (doc.claim?.accountId === actor) return doc;
    await requireHelper(tx, doc, actor, now);
    if (doc.status !== "WAITING" || doc.revision !== baseRevision) throw conflict("Help request changed meanwhile");
    const next: HelpDoc = {
      ...doc,
      status: "CLAIMED",
      claim: { accountId: actor, claimedAtEpochMillis: now },
      revision: doc.revision + 1,
    };
    tx.set(requestPath(requestId), record(next));
    tx.set(
      eventPath(eventId),
      record({
        eventId,
        eventType: "HELP_REQUEST_CLAIMED",
        requestId,
        actorAccountId: actor,
        recipientAccountIds: [doc.requesterAccountId],
        profileId: doc.profileId,
        occurredAtEpochMillis: now,
        pending: true,
      } satisfies HelpEvent),
    );
    return next;
  });
  return { request: view(requestId, request), eventId };
}

/** `cancel` is the requester's; `complete` is the requester's or the helper's. */
export async function finishHelp(
  deps: HelpDeps,
  actor: string,
  requestId: unknown,
  status: "CANCELLED" | "COMPLETED",
): Promise<HelpRequestView> {
  if (!isValidOpaqueId(requestId)) throw forbidden();
  const now = deps.now();
  const request = await deps.store.run(async (tx) => {
    const doc = await load(tx, requestId, actor);
    if (doc.requesterAccountId !== actor) {
      if (status === "CANCELLED") throw forbidden("Only the requester can cancel");
      if (doc.claim?.accountId !== actor) throw forbidden("Only the requester or the helper can finish");
      await requireHelper(tx, doc, actor, now);
    }
    if (doc.status === status) return doc;
    if (doc.status === "COMPLETED" || doc.status === "CANCELLED") throw conflict("Help request already finished");
    const next: HelpDoc = { ...doc, status, revision: doc.revision + 1 };
    tx.set(requestPath(requestId), record(next));
    return next;
  });
  return view(requestId, request);
}

