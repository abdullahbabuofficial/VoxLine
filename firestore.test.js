const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_op_01";
const BOB_UID = "bob_op_02";
const CHANNEL_ID = "open-4625625";
const FREQ_MHZ = "462.5625";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated users are denied across all collections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("operators").where("activeChannel", "==", FREQ_MHZ).get());
  await assertFails(unauthDb.collection("channels").doc(CHANNEL_ID).get());
  await assertFails(
    unauthDb.collection("operators").doc(ALICE_UID).set({
      userId: ALICE_UID,
      callSign: "ALPHA-01",
      photoBase64: "",
      status: "STANDBY",
      activeChannel: FREQ_MHZ,
      lastSeenAt: new Date(Date.now() - 1000),
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Operator profile: create, partial update, cross-user denial, and bad avatar rejection", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 2000);

  // Valid create matching Kotlin VoxLineRepository
  await assertSucceeds(
    aliceDb.collection("operators").doc(ALICE_UID).set({
      userId: ALICE_UID,
      callSign: "ALPHA-01",
      photoBase64: "data:image/jpeg;base64,/9j/4AAQSkZJRgABAQAAAQABAAD/",
      status: "STANDBY",
      activeChannel: FREQ_MHZ,
      lastSeenAt: now,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Valid partial update (preserves createdAt and userId)
  await assertSucceeds(
    aliceDb.collection("operators").doc(ALICE_UID).update({
      callSign: "ALPHA-ACTUAL",
      status: "TRANSMITTING",
      lastSeenAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Valid filtered list query
  await assertSucceeds(
    bobDb.collection("operators").where("activeChannel", "==", FREQ_MHZ).get()
  );

  // Unfiltered list query rejected
  await assertFails(bobDb.collection("operators").get());

  // Cross-user update rejected
  await assertFails(
    bobDb.collection("operators").doc(ALICE_UID).update({
      callSign: "HIJACKED",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Non-image XSS payload in photoBase64 rejected
  await assertFails(
    bobDb.collection("operators").doc(BOB_UID).set({
      userId: BOB_UID,
      callSign: "BRAVO-02",
      photoBase64: "javascript:alert(1)0000000000",
      status: "STANDBY",
      activeChannel: FREQ_MHZ,
      lastSeenAt: now,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Shadow field injection rejected
  await assertFails(
    bobDb.collection("operators").doc(BOB_UID).set({
      userId: BOB_UID,
      callSign: "BRAVO-02",
      photoBase64: "",
      status: "STANDBY",
      activeChannel: FREQ_MHZ,
      isAdmin: true,
      lastSeenAt: now,
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("Half-duplex floor control: single active speaker lock and owner-only release", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const t1 = new Date(Date.now() - 5000);

  // Seed operator docs so the floor rule can verify the published speaker identity (M1).
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const now = new Date(Date.now() - 6000);
    await ctx.firestore().collection("operators").doc(ALICE_UID).set({
      userId: ALICE_UID, callSign: "ALPHA-01", photoBase64: "", status: "STANDBY",
      activeChannel: FREQ_MHZ, lastSeenAt: now, createdAt: now, updatedAt: now,
    });
    await ctx.firestore().collection("operators").doc(BOB_UID).set({
      userId: BOB_UID, callSign: "BRAVO-02", photoBase64: "", status: "STANDBY",
      activeChannel: FREQ_MHZ, lastSeenAt: now, createdAt: now, updatedAt: now,
    });
  });

  // Initialize IDLE channel
  await assertSucceeds(
    aliceDb.collection("channels").doc(CHANNEL_ID).set({
      channelId: CHANNEL_ID,
      frequencyMhz: FREQ_MHZ,
      floorStatus: "IDLE",
      speakerUid: "",
      speakerName: "",
      speakerPhoto: "",
      activeTransmissionId: "",
      floorStartedAt: t1,
      updatedAt: t1,
    })
  );

  // Alice acquires floor
  await assertSucceeds(
    aliceDb.collection("channels").doc(CHANNEL_ID).update({
      floorStatus: "ACTIVE",
      speakerUid: ALICE_UID,
      speakerName: "ALPHA-01",
      speakerPhoto: "",
      activeTransmissionId: "tx_alice_01",
      floorStartedAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // M1: Alice cannot claim the floor under a forged call sign (≠ her operator doc).
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("channels").doc(CHANNEL_ID).set({
      channelId: CHANNEL_ID, frequencyMhz: FREQ_MHZ, floorStatus: "IDLE",
      speakerUid: "", speakerName: "", speakerPhoto: "", activeTransmissionId: "",
      floorStartedAt: t1, updatedAt: t1,
    });
  });
  await assertFails(
    aliceDb.collection("channels").doc(CHANNEL_ID).update({
      floorStatus: "ACTIVE",
      speakerUid: ALICE_UID,
      speakerName: "IMPERSONATOR",
      speakerPhoto: "",
      activeTransmissionId: "tx_alice_forge",
      floorStartedAt: new Date(Date.now() - 900),
      updatedAt: new Date(Date.now() - 900),
    })
  );

  // L8: an IDLE floor may not carry a lingering speaker name/photo.
  await assertFails(
    aliceDb.collection("channels").doc(CHANNEL_ID).update({
      floorStatus: "IDLE",
      speakerUid: "",
      speakerName: "ALPHA-01",
      speakerPhoto: "",
      activeTransmissionId: "",
      floorStartedAt: new Date(Date.now() - 800),
      updatedAt: new Date(Date.now() - 800),
    })
  );

  // Alice re-acquires legitimately for the rest of the scenario.
  await assertSucceeds(
    aliceDb.collection("channels").doc(CHANNEL_ID).update({
      floorStatus: "ACTIVE",
      speakerUid: ALICE_UID,
      speakerName: "ALPHA-01",
      speakerPhoto: "",
      activeTransmissionId: "tx_alice_01b",
      floorStartedAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Bob cannot hijack active floor before 60s expiry
  await assertFails(
    bobDb.collection("channels").doc(CHANNEL_ID).update({
      floorStatus: "ACTIVE",
      speakerUid: BOB_UID,
      speakerName: "BRAVO-02",
      speakerPhoto: "",
      activeTransmissionId: "tx_bob_01",
      floorStartedAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Bob cannot force-release Alice's active floor before 60s expiry
  await assertFails(
    bobDb.collection("channels").doc(CHANNEL_ID).update({
      floorStatus: "IDLE",
      speakerUid: "",
      speakerName: "",
      speakerPhoto: "",
      activeTransmissionId: "",
      floorStartedAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Alice releases her own floor
  await assertSucceeds(
    aliceDb.collection("channels").doc(CHANNEL_ID).update({
      floorStatus: "IDLE",
      speakerUid: "",
      speakerName: "",
      speakerPhoto: "",
      activeTransmissionId: "",
      floorStartedAt: new Date(Date.now() - 200),
      updatedAt: new Date(Date.now() - 200),
    })
  );

  // Stale lease > 60s can be claimed by Bob
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("channels").doc(CHANNEL_ID).set({
      channelId: CHANNEL_ID,
      frequencyMhz: FREQ_MHZ,
      floorStatus: "ACTIVE",
      speakerUid: ALICE_UID,
      speakerName: "ALPHA-01",
      speakerPhoto: "",
      activeTransmissionId: "tx_stale_01",
      floorStartedAt: new Date(Date.now() - 65000),
      updatedAt: new Date(Date.now() - 65000),
    });
  });

  await assertSucceeds(
    bobDb.collection("channels").doc(CHANNEL_ID).update({
      floorStatus: "ACTIVE",
      speakerUid: BOB_UID,
      speakerName: "BRAVO-02",
      speakerPhoto: "",
      activeTransmissionId: "tx_bob_takeover",
      floorStartedAt: new Date(Date.now() - 200),
      updatedAt: new Date(Date.now() - 200),
    })
  );
});

test("Transmissions and streaming audio chunks: create, stream, finalize, and query", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const startedAt = new Date(Date.now() - 3000);
  const txId = "tx_alice_100";

  // Alice creates transmission
  await assertSucceeds(
    aliceDb
      .collection("channels")
      .doc(CHANNEL_ID)
      .collection("transmissions")
      .doc(txId)
      .set({
        channelId: CHANNEL_ID,
        speakerUid: ALICE_UID,
        speakerName: "ALPHA-01",
        speakerPhoto: "",
        status: "ACTIVE",
        durationMs: 0,
        audioPreviewBase64: "",
        startedAt,
        updatedAt: startedAt,
      })
  );

  // Alice streams audio chunk
  await assertSucceeds(
    aliceDb
      .collection("channels")
      .doc(CHANNEL_ID)
      .collection("transmissions")
      .doc(txId)
      .collection("chunks")
      .doc("c_00000")
      .set({
        txId,
        speakerUid: ALICE_UID,
        seq: 0,
        pcmAdpcmBase64: "AQIDBAUGBwg=",
        createdAt: new Date(Date.now() - 2000),
      })
  );

  // Bob cannot inject audio chunks into Alice's transmission
  await assertFails(
    bobDb
      .collection("channels")
      .doc(CHANNEL_ID)
      .collection("transmissions")
      .doc(txId)
      .collection("chunks")
      .doc("c_00001")
      .set({
        txId,
        speakerUid: BOB_UID,
        seq: 1,
        pcmAdpcmBase64: "AQIDBA==",
        createdAt: new Date(Date.now() - 1500),
      })
  );

  // Bob can observe Alice's chunks using Kotlin-aligned query
  await assertSucceeds(
    bobDb
      .collection("channels")
      .doc(CHANNEL_ID)
      .collection("transmissions")
      .doc(txId)
      .collection("chunks")
      .where("txId", "==", txId)
      .get()
  );

  // Alice finalizes transmission
  await assertSucceeds(
    aliceDb
      .collection("channels")
      .doc(CHANNEL_ID)
      .collection("transmissions")
      .doc(txId)
      .update({
        status: "COMPLETED",
        durationMs: 2400,
        audioPreviewBase64: "AQIDBAUGBwg=",
        updatedAt: new Date(Date.now() - 500),
      })
  );

  // Terminal state lock: cannot edit once COMPLETED
  await assertFails(
    aliceDb
      .collection("channels")
      .doc(CHANNEL_ID)
      .collection("transmissions")
      .doc(txId)
      .update({
        durationMs: 9999,
        updatedAt: new Date(Date.now() - 100),
      })
  );

  // M3: no new chunks may be appended once the parent transmission is COMPLETED.
  await assertFails(
    aliceDb
      .collection("channels")
      .doc(CHANNEL_ID)
      .collection("transmissions")
      .doc(txId)
      .collection("chunks")
      .doc("c_00002")
      .set({
        txId,
        speakerUid: ALICE_UID,
        seq: 2,
        pcmAdpcmBase64: "AQIDBA==",
        createdAt: new Date(Date.now() - 400),
      })
  );

  // Bob queries transmission log using exact Kotlin query
  await assertSucceeds(
    bobDb
      .collection("channels")
      .doc(CHANNEL_ID)
      .collection("transmissions")
      .where("startedAt", ">", new Date(0))
      .orderBy("startedAt", "desc")
      .limit(25)
      .get()
  );
});
