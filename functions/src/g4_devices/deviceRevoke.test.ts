/**
 * Unit & HTTP integration tests for C22 remote device revocation & pairing
 * (`deviceRevokeCore`, `handleRevokeDeviceHttp`, `handlePairDeviceHttp`, and `standaloneServer`).
 */

import * as assert from "node:assert/strict";
import type { AddressInfo } from "node:net";
import { describe, it } from "node:test";
import {
  revokePairedDeviceCore,
  validateDeviceRevokeRequest,
  type DeviceRevokeDeps,
  type DeviceRevokeStore,
  type PairedDeviceSnapshot,
} from "./deviceRevokeCore";
import { handleRevokeDeviceHttp, type DeviceRevokeHttpDeps } from "./revokeDevice";
import {
  createPairAttemptLimiter,
  handlePairDeviceHttp,
  validatePairDeviceRequest,
  type PairDeviceHttpDeps,
} from "./pairDevice";
import { createStandalonePushServer } from "../g4_push/standaloneServer";
import type { HttpLikeResponse } from "../shared/httpAuthMiddleware";

const NOW = 1_766_500_000_000;
const HOUSEHOLD = "household-demo-001";
const OWNER = "uid-owner";
const HELPER = "uid-helper";
const STRANGER = "uid-stranger";

interface MemoryDeviceFixture {
  deps: DeviceRevokeDeps;
  httpDeps: DeviceRevokeHttpDeps;
  pairHttpDeps: PairDeviceHttpDeps;
  devices: Map<string, PairedDeviceSnapshot>;
  activeGrants: Set<string>;
  revokedAuthUids: string[];
  deletedFcmTokens: Array<{ uid: string; tokenId: string }>;
  audits: Array<{ actorUid: string; deviceId: string }>;
}

function createMemoryFixture(): MemoryDeviceFixture {
  const devices = new Map<string, PairedDeviceSnapshot>([
    [
      "dev-helper-01",
      {
        deviceId: "dev-helper-01",
        householdId: HOUSEHOLD,
        ownerAccountId: OWNER,
        pairedAccountId: HELPER,
        status: "ACTIVE",
        fcmTokenId: "fcm-helper-dev-01",
      },
    ],
  ]);

  const activeGrants = new Set<string>([`HOUSEHOLD__${HOUSEHOLD}__${HELPER}`]);
  const revokedAuthUids: string[] = [];
  const deletedFcmTokens: Array<{ uid: string; tokenId: string }> = [];
  const audits: Array<{ actorUid: string; deviceId: string }> = [];

  const store: DeviceRevokeStore = {
    getHouseholdOwner: async (hId) => (hId === HOUSEHOLD ? OWNER : null),
    getPairedDevice: async (hId, dId) => (hId === HOUSEHOLD ? devices.get(dId) ?? null : null),
    revokeDeviceAndGrantAtomically: async (_hId, dId, _revokedBy, pairedUid, shouldRevokeGrant) => {
      const existing = devices.get(dId);
      if (!existing) throw new Error("DEVICE_NOT_FOUND");
      const alreadyRevoked = existing.status === "REVOKED";
      if (!alreadyRevoked) {
        devices.set(dId, { ...existing, status: "REVOKED" });
      }
      let grantRevoked = false;
      if (shouldRevokeGrant) {
        const key = `HOUSEHOLD__${HOUSEHOLD}__${pairedUid}`;
        if (activeGrants.has(key)) {
          activeGrants.delete(key);
          grantRevoked = true;
        }
      }
      return { alreadyRevoked, grantRevoked };
    },
    deleteDeviceFcmToken: async (uid, tokenId) => {
      deletedFcmTokens.push({ uid, tokenId });
    },
    revokeUserRefreshTokens: async (uid) => {
      revokedAuthUids.push(uid);
      return true;
    },
    appendRevocationAudit: async (_owner, actorUid, _hId, deviceId) => {
      audits.push({ actorUid, deviceId });
    },
  };

  const deps: DeviceRevokeDeps = { store, now: () => NOW };
  const verifyIdToken = async (token: string) =>
    token === "token-owner" ? OWNER : token === "token-stranger" ? STRANGER : HELPER;

  const httpDeps: DeviceRevokeHttpDeps = { ...deps, verifyIdToken };
  const pairHttpDeps: PairDeviceHttpDeps = {
    now: () => NOW,
    verifyIdToken,
    rateLimiter: createPairAttemptLimiter(5, 15, 15 * 60 * 1000),
    store: {
      pairByTokenOrCode: async (uid, req) => {
        if (req.pairCode !== "GLK-PAIR-8492") {
          return { ok: false, status: 404, error: "NOT_FOUND", message: "Code not found" };
        }
        return {
          ok: true,
          status: 200,
          device: {
            deviceId: "dev-paired-new",
            householdId: req.householdId,
            ownerAccountId: OWNER,
            deviceName: req.deviceName,
            pairedAccountId: uid,
            pairedDisplayName: req.pairedDisplayName,
            pairTokenId: req.tokenId ?? "tok-01",
            status: "ACTIVE",
            grantGranted: uid !== OWNER,
          },
        };
      },
    },
  };

  return { deps, httpDeps, pairHttpDeps, devices, activeGrants, revokedAuthUids, deletedFcmTokens, audits };
}

describe("C22 Remote Device Pairing & Atomic Self-Healing Revocation (#114)", () => {
  it("validates payload allowlists for both revoke and pair endpoints", () => {
    const dirtyRevoke = validateDeviceRevokeRequest({
      householdId: HOUSEHOLD,
      deviceId: "dev-helper-01",
      patientDiagnosis: "forbidden",
    });
    assert.equal(dirtyRevoke.ok, false);

    const defaultOpt = validateDeviceRevokeRequest({ householdId: HOUSEHOLD, deviceId: "dev-helper-01" });
    assert.equal(defaultOpt.ok, true);
    if (defaultOpt.ok) assert.equal(defaultOpt.data.revokeAuthTokens, false);

    const dirtyPair = validatePairDeviceRequest({
      householdId: HOUSEHOLD,
      pairCode: "GLK-PAIR-8492",
      deviceName: "Pixel 8",
      pairedDisplayName: "Cô Mai",
      extraSecret: "nope",
    });
    assert.equal(dirtyPair.ok, false);
  });

  it("revokes device + household grant atomically without nuking other devices by default, and self-heals lingering grants", async () => {
    const f = createMemoryFixture();

    const res1 = await revokePairedDeviceCore(f.deps, OWNER, {
      householdId: HOUSEHOLD,
      deviceId: "dev-helper-01",
      reason: "Kết thúc đợt hỗ trợ",
    });
    assert.equal(res1.ok, true);
    if (!res1.ok) return;
    assert.equal(res1.deviceStatus, "REVOKED");
    assert.equal(res1.alreadyRevoked, false);
    assert.equal(res1.grantRevoked, true);
    assert.equal(res1.refreshTokensRevoked, false);
    assert.equal(f.activeGrants.size, 0);
    assert.equal(f.revokedAuthUids.length, 0);
    assert.equal(f.audits.length, 1);

    // Self-healing test: simulate partial failure where device was already REVOKED but grant lingered
    f.activeGrants.add(`HOUSEHOLD__${HOUSEHOLD}__${HELPER}`);
    const healed = await revokePairedDeviceCore(f.deps, OWNER, {
      householdId: HOUSEHOLD,
      deviceId: "dev-helper-01",
    });
    assert.equal(healed.ok, true);
    if (!healed.ok) return;
    assert.equal(healed.alreadyRevoked, true);
    assert.equal(healed.grantRevoked, true);
    assert.equal(f.activeGrants.size, 0);

    // Clean idempotent retry once both device and grant are revoked
    const res3 = await revokePairedDeviceCore(f.deps, OWNER, {
      householdId: HOUSEHOLD,
      deviceId: "dev-helper-01",
    });
    assert.equal(res3.ok, true);
    if (!res3.ok) return;
    assert.equal(res3.alreadyRevoked, true);
    assert.equal(res3.grantRevoked, false);
  });

  it("blocks strangers with 403 and supports live /devices/pair & /devices/revoke on standaloneServer", async () => {
    const f = createMemoryFixture();

    let statusCode = 0;
    const captureRes: HttpLikeResponse = {
      status(code: number) {
        statusCode = code;
        return captureRes;
      },
      json() {
        // no-op
      },
    };
    await handleRevokeDeviceHttp({ method: "GET", headers: {}, body: {} }, captureRes, f.httpDeps);
    assert.equal(statusCode, 405);

    const server = createStandalonePushServer(undefined, {
      deviceRevokeDeps: f.httpDeps,
      pairDeviceDeps: f.pairHttpDeps,
      verifyIdToken: async (token) => ({ uid: await f.httpDeps.verifyIdToken(token) }),
    });
    await new Promise<void>((resolve) => server.listen(0, "127.0.0.1", () => resolve()));
    const { port } = server.address() as AddressInfo;
    const baseUrl = `http://127.0.0.1:${port}`;

    try {
      const pairOk = await fetch(`${baseUrl}/devices/pair`, {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          Authorization: "Bearer token-stranger",
        },
        body: JSON.stringify({
          householdId: HOUSEHOLD,
          pairCode: "GLK-PAIR-8492",
          deviceName: "Pixel 9",
          pairedDisplayName: "Tài khoản mới",
        }),
      });
      assert.equal(pairOk.status, 200);
      const pairBody = (await pairOk.json()) as Record<string, unknown>;
      assert.equal(pairBody.ok, true);
      assert.equal(pairBody.grantGranted, true);

      const forbidden = await fetch(`${baseUrl}/devices/revoke`, {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          Authorization: "Bearer token-stranger",
        },
        body: JSON.stringify({ householdId: HOUSEHOLD, deviceId: "dev-helper-01" }),
      });
      assert.equal(forbidden.status, 403);

      const ok = await fetch(`${baseUrl}/devices/revoke`, {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          Authorization: "Bearer token-owner",
        },
        body: JSON.stringify({ householdId: HOUSEHOLD, deviceId: "dev-helper-01" }),
      });
      assert.equal(ok.status, 200);
      const body = (await ok.json()) as Record<string, unknown>;
      assert.equal(body.ok, true);
      assert.equal(body.status, "REVOKED");
      assert.equal(body.grantRevoked, true);
    } finally {
      await new Promise<void>((resolve) => server.close(() => resolve()));
    }
  });

  it("rate-limits repeated failed POST /devices/pair attempts with 429 and resets after window or success", async () => {
    const f = createMemoryFixture();
    let clockMs = NOW;
    const limiter = createPairAttemptLimiter(3, 10, 60_000);
    const deps: PairDeviceHttpDeps = {
      ...f.pairHttpDeps,
      now: () => clockMs,
      rateLimiter: limiter,
    };

    const callPair = async (pairCode: string, token = "token-stranger") => {
      let code = 0;
      let payload: unknown = null;
      const res: HttpLikeResponse = {
        status(c: number) {
          code = c;
          return res;
        },
        json(body: unknown) {
          payload = body;
        },
      };
      await handlePairDeviceHttp(
        {
          method: "POST",
          headers: { authorization: `Bearer ${token}` },
          body: {
            householdId: HOUSEHOLD,
            pairCode,
            deviceName: "Pixel 9",
            pairedDisplayName: "Tester",
          },
        },
        res,
        deps,
      );
      return { code, payload };
    };

    assert.equal((await callPair("GLK-PAIR-0001")).code, 404);
    assert.equal((await callPair("GLK-PAIR-0002")).code, 404);
    assert.equal((await callPair("GLK-PAIR-0003")).code, 404);

    // 4th attempt within window must be blocked with 429 RATE_LIMITED
    const blocked = await callPair("GLK-PAIR-8492");
    assert.equal(blocked.code, 429);
    assert.equal((blocked.payload as Record<string, unknown>).error, "RATE_LIMITED");

    // Advance past 60s window -> valid code succeeds and clears caller bucket
    clockMs += 61_000;
    const recovered = await callPair("GLK-PAIR-8492");
    assert.equal(recovered.code, 200);
  });
});
