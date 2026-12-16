import { getFirestore, Timestamp } from "firebase-admin/firestore";
import type { CallContext, CallStore, PolicyCheck, PolicyResult, Tx } from "./callCore";

/** Firestore-backed [CallStore]. Everything in a call runs in one transaction. */
export function firestoreCallStore(): CallStore {
  const db = getFirestore();
  return {
    run: (fn) =>
      db.runTransaction(async (t) => {
        // Firestore needs every read before the first write; writes are buffered until fn returns.
        const writes: Array<[string, Record<string, unknown>]> = [];
        const tx: Tx = {
          get: async (path) => (await t.get(db.doc(path))).data(),
          set: (path, data) => void writes.push([path, data]),
        };
        const result = await fn(tx);
        for (const [path, data] of writes) t.set(db.doc(path), data);
        return result;
      }),
  };
}

const millis = (v: unknown): number | null =>
  v instanceof Timestamp ? v.toMillis() : typeof v === "number" ? v : null;

/**
 * C02 for the server: the same rules as the app's FirestoreAccessChecker.canCall, read with admin
 * rights from call_policies. Never trusts anything the client sent.
 */
export const firestorePolicyCheck: PolicyCheck = async (caller, callee, context, nowMs) => {
  const snap = await getFirestore()
    .collection("call_policies")
    .where("callerAccountId", "==", caller)
    .where("calleeAccountId", "==", callee)
    .get();
  return evaluatePolicies(
    snap.docs.map((d) => ({ id: d.id, data: d.data() })),
    context,
    nowMs,
  );
};

export function evaluatePolicies(
  docs: Array<{ id: string; data: Record<string, unknown> }>,
  context: CallContext | null,
  nowMs: number,
): PolicyResult {
  const matching = docs.filter(({ data }) => {
    if (context?.profileId && data.profileId !== context.profileId) return false;
    const engagement = (data.engagementId as string | null | undefined) ?? null;
    return !context?.engagementId || engagement === null || engagement === context.engagementId;
  });
  let sawExpired = false;
  for (const { id, data } of matching) {
    if (data.isRevoked === true) continue;
    const from = millis(data.effectiveFrom) ?? 0;
    const until = millis(data.expiresAt);
    if (nowMs < from) continue;
    if (until !== null && nowMs >= until) {
      sawExpired = true;
      continue;
    }
    const audio = data.allowedAudio !== false;
    const video = data.allowedVideo !== false;
    if (data.canInitiate === false || (!audio && !video)) continue;
    return { ok: true, policyId: id, allowedAudio: audio, allowedVideo: video, expiresAtEpochMillis: until };
  }
  return { ok: false, reason: sawExpired ? "expired" : "forbidden" };
}
