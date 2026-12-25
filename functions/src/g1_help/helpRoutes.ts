/**
 * `POST /help/*` routes of the Render server (C18, #112) and the delivery of their T02b events.
 * An event saved with a change is sent right away; if that fails or the process stops in between,
 * the sweep (and a retried request) sends it again under the same `eventId`.
 */

import { getFirestore } from "firebase-admin/firestore";
import type { AuthenticatedHttpHandler } from "../shared/httpAuthMiddleware";
import { bodyOf, defaultPushDeps, guarded } from "../g1_rtc/callRoutes";
import { evaluatePolicies } from "../g1_rtc/callStore";
import { canSendHelp, dispatchPushEventCore, type PushDispatchDeps } from "../g4_push/pushCore";
import { firestorePushStore } from "../g4_push/pushStore";
import type { StandaloneRouteDefinition } from "../g4_push/standaloneServer";
import {
  claimHelp,
  createHelp,
  eventPath,
  finishHelp,
  type HelpDeps,
  type HelpEvent,
  type HelpStore,
} from "./helpCore";

/** A push nobody could be given for a day is no longer news. */
export const EVENT_MAX_AGE_MS = 24 * 60 * 60_000;
export const HELP_SWEEP_INTERVAL_MS = 30_000;

export interface HelpRouteDeps {
  help: HelpDeps;
  push: () => PushDispatchDeps;
  pendingEvents: () => Promise<HelpEvent[]>;
}

function firestoreHelpStore(): HelpStore {
  const db = getFirestore();
  return {
    run: (fn) =>
      db.runTransaction(async (t) => {
        // Firestore needs every read before the first write; writes are buffered until fn returns.
        const writes: Array<[string, Record<string, unknown>]> = [];
        const result = await fn({
          get: async (path) => (await t.get(db.doc(path))).data(),
          set: (path, data) => void writes.push([path, data]),
          canUseProfile: (uid, profileId, nowMs) =>
            canSendHelp(firestorePushStore((ref) => t.get(ref)), uid, profileId, nowMs),
          checkPolicy: async (caller, callee, context, nowMs) => {
            const snap = await t.get(
              db.collection("call_policies").where("callerAccountId", "==", caller).where("calleeAccountId", "==", callee),
            );
            return evaluatePolicies(
              snap.docs.map((d) => ({ id: d.id, data: d.data() })),
              context,
              nowMs,
            );
          },
        });
        for (const [path, data] of writes) t.set(db.doc(path), data);
        return result;
      }),
  };
}

export function defaultHelpRouteDeps(): HelpRouteDeps {
  return {
    help: {
      store: firestoreHelpStore(),
      now: Date.now,
    },
    push: defaultPushDeps,
    pendingEvents: async () =>
      (await getFirestore().collection("help_events").where("pending", "==", true).get()).docs.map(
        (d) => d.data() as HelpEvent,
      ),
  };
}

/** Sends one owed push. It stays pending until every recipient has it or C02 refuses them. */
export async function deliverHelpEvent(deps: HelpRouteDeps, event: HelpEvent): Promise<void> {
  const settle = () =>
    deps.help.store.run(async (tx) =>
      tx.set(eventPath(event.eventId), { ...event, pending: false } as unknown as Record<string, unknown>),
    );
  try {
    if (deps.help.now() - event.occurredAtEpochMillis > EVENT_MAX_AGE_MS) return await settle();
    const outcome = await dispatchPushEventCore(deps.push(), event.actorAccountId, {
      recipientAccountIds: event.recipientAccountIds,
      eventId: event.eventId,
      eventType: event.eventType,
      targetRouteId: event.requestId,
      genericTitleKey: "push_title_help_request",
      occurredAtEpochMillis: event.occurredAtEpochMillis,
      profileId: event.profileId,
    });
    if (!outcome.ok) {
      console.warn(`[C18] help push not sent (${outcome.error})`);
      // Rate limiting passes; a refusal by C02 does not.
      if (outcome.status !== 429) await settle();
    } else if (outcome.deliveredAccountIds.length + outcome.deniedCount >= event.recipientAccountIds.length) {
      await settle();
    }
  } catch (e) {
    console.warn(`[C18] help push failed (${e instanceof Error ? e.name : typeof e})`);
  }
}

async function deliverById(deps: HelpRouteDeps, eventId: string): Promise<void> {
  try {
    const event = (await deps.help.store.run((tx) => tx.get(eventPath(eventId)))) as unknown as HelpEvent | undefined;
    if (event?.pending) await deliverHelpEvent(deps, event);
  } catch (e) {
    // The change is saved and the event stays pending for the sweep.
    console.warn(`[C18] help push deferred (${e instanceof Error ? e.name : typeof e})`);
  }
}

export async function sweepHelpEvents(deps: HelpRouteDeps): Promise<void> {
  for (const event of await deps.pendingEvents()) await deliverHelpEvent(deps, event);
}

/** Runs [sweepHelpEvents] at start-up (after a sleep) and every [HELP_SWEEP_INTERVAL_MS]. */
export function startHelpEventSweeper(deps: HelpRouteDeps, intervalMs = HELP_SWEEP_INTERVAL_MS): () => void {
  let running = false;
  const sweep = () => {
    if (running) return;
    running = true;
    sweepHelpEvents(deps)
      .catch((e) => console.error(`[C18] help event sweep failed (${e instanceof Error ? e.name : typeof e})`))
      .finally(() => {
        running = false;
      });
  };
  sweep();
  const timer = setInterval(sweep, intervalMs);
  timer.unref();
  return () => clearInterval(timer);
}

export function createHelpRoutes(deps: HelpRouteDeps): StandaloneRouteDefinition[] {
  const route = (path: string, handler: AuthenticatedHttpHandler): StandaloneRouteDefinition => ({
    method: "POST",
    path,
    requireAuth: true,
    handler: guarded(handler),
  });

  return [
    route("/help/create", async (req, res) => {
      const { request, eventId } = await createHelp(deps.help, req.auth.uid, bodyOf(req));
      await deliverById(deps, eventId);
      res.status(200).json({ ok: true, request });
    }),
    route("/help/claim", async (req, res) => {
      const { requestId, baseRevision } = bodyOf(req);
      const { request, eventId } = await claimHelp(deps.help, req.auth.uid, requestId, baseRevision);
      await deliverById(deps, eventId);
      res.status(200).json({ ok: true, request });
    }),
    route("/help/cancel", async (req, res) => {
      const request = await finishHelp(deps.help, req.auth.uid, bodyOf(req).requestId, "CANCELLED");
      res.status(200).json({ ok: true, request });
    }),
    route("/help/complete", async (req, res) => {
      const request = await finishHelp(deps.help, req.auth.uid, bodyOf(req).requestId, "COMPLETED");
      res.status(200).json({ ok: true, request });
    }),
  ];
}
