import assert from "node:assert/strict";
import fs from "node:fs";
import path from "node:path";
import { after, before, describe, it } from "node:test";
import { assertFails, assertSucceeds, initializeTestEnvironment } from "@firebase/rules-unit-testing";
import { collection, doc, getDoc, getDocs, query, setDoc, updateDoc, where } from "firebase/firestore";

const RULES_PATH = path.resolve(import.meta.dirname, "../firestore.rules");
let testEnv;

before(async () => {
  testEnv = await initializeTestEnvironment({
    projectId: "glueck-c25-rules-test",
    firestore: {
      rules: fs.readFileSync(RULES_PATH, "utf8"),
    },
  });
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await setDoc(doc(db, "care_chat_channels/ch-fam"), {
      type: "FAMILY",
      profileId: "p1",
      ownerAccountId: "owner",
      closed: false,
    });
    await setDoc(doc(db, "care_chat_channels/ch-fam/members/owner"), {
      role: "ADMIN",
      joinedAtEpochMillis: 1000,
      removedAtEpochMillis: null,
    });
    await setDoc(doc(db, "care_chat_channels/ch-fam/members/late-joiner"), {
      role: "MEMBER",
      joinedAtEpochMillis: 5000,
      removedAtEpochMillis: null,
    });
    await setDoc(doc(db, "care_chat_channels/ch-fam/members/removed"), {
      role: "MEMBER",
      joinedAtEpochMillis: 1000,
      removedAtEpochMillis: 2000,
    });
    await setDoc(doc(db, "care_chat_channels/ch-fam/messages/m-old"), {
      senderAccountId: "owner",
      sentAtEpochMillis: 2000,
      text: "Tin trước khi tham gia",
    });
    await setDoc(doc(db, "care_chat_channels/ch-fam/messages/m-new"), {
      senderAccountId: "owner",
      sentAtEpochMillis: 6000,
      text: "Tin sau khi tham gia",
    });
    await setDoc(doc(db, "care_chat_channels/ch-fam/invites/invitee-1"), {
      channelId: "ch-fam",
      inviteeAccountId: "invitee-1",
      status: "PENDING",
    });
  });
});

after(async () => {
  await testEnv.cleanup();
});

describe("C25 care_chat_channels rules (#134)", () => {
  it("restricts late-joiner to messages sent at or after joinedAtEpochMillis", async () => {
    const lateDb = testEnv.authenticatedContext("late-joiner").firestore();
    await assertFails(getDoc(doc(lateDb, "care_chat_channels/ch-fam/messages/m-old")));
    await assertSucceeds(getDoc(doc(lateDb, "care_chat_channels/ch-fam/messages/m-new")));
  });

  it("blocks removed member and blocks direct client writes to messages", async () => {
    const removedDb = testEnv.authenticatedContext("removed").firestore();
    await assertFails(getDoc(doc(removedDb, "care_chat_channels/ch-fam/messages/m-new")));

    const ownerDb = testEnv.authenticatedContext("owner").firestore();
    await assertFails(
      setDoc(doc(ownerDb, "care_chat_channels/ch-fam/messages/client-forged"), {
        senderAccountId: "owner",
        sentAtEpochMillis: 7000,
        text: "Forged",
      }),
    );
  });

  it("allows monotonic read_cursors only for own uid", async () => {
    const lateDb = testEnv.authenticatedContext("late-joiner").firestore();
    await assertSucceeds(
      setDoc(doc(lateDb, "care_chat_channels/ch-fam/read_cursors/late-joiner"), {
        accountId: "late-joiner",
        lastReadAtEpochMillis: 6000,
      }),
    );
    await assertFails(
      updateDoc(doc(lateDb, "care_chat_channels/ch-fam/read_cursors/late-joiner"), {
        lastReadAtEpochMillis: 5000,
      }),
    );
    await assertSucceeds(
      updateDoc(doc(lateDb, "care_chat_channels/ch-fam/read_cursors/late-joiner"), {
        lastReadAtEpochMillis: 7000,
      }),
    );
  });

  it("allows list query scoped by joinedAtEpochMillis, isolates member_prefs, and restricts invites (#148 Suggestion 7)", async () => {
    const lateDb = testEnv.authenticatedContext("late-joiner").firestore();
    const q = query(
      collection(lateDb, "care_chat_channels/ch-fam/messages"),
      where("sentAtEpochMillis", ">=", 5000),
    );
    const snap = await assertSucceeds(getDocs(q));
    assert.equal(snap.docs.length, 1);
    assert.equal(snap.docs[0].id, "m-new");

    await assertSucceeds(
      setDoc(doc(lateDb, "care_chat_channels/ch-fam/member_prefs/late-joiner"), {
        accountId: "late-joiner",
        muted: true,
      }),
    );
    await assertFails(
      setDoc(doc(lateDb, "care_chat_channels/ch-fam/member_prefs/owner"), {
        accountId: "owner",
        muted: true,
      }),
    );

    const inviteeDb = testEnv.authenticatedContext("invitee-1").firestore();
    await assertSucceeds(getDoc(doc(inviteeDb, "care_chat_channels/ch-fam/invites/invitee-1")));
    await assertFails(getDoc(doc(lateDb, "care_chat_channels/ch-fam/invites/invitee-1")));
  });
});
