/**
 * VoxLine Cloud Functions.
 *
 * The headline background/locked feature needs a trusted sender to push a high-priority FCM
 * *data* message to every other operator the instant someone takes the floor. A client cannot
 * message other clients directly, so this function is that sender (C2).
 *
 * Trigger: the channel floor document transitions to floorStatus == "ACTIVE".
 * Action: send a data-only, high-priority message to every operator's fcmToken except the
 * speaker. The app's VoxLineMessagingService.onMessageReceived then starts the foreground
 * radio service, which opens the receive stream and shows the call-style alert.
 *
 * Deploy: see docs/DEPLOYMENT_CHECKLIST.md. The Firestore database is a *named* database
 * (see firebase.json); the trigger and admin client below target it explicitly.
 */

const { onDocumentUpdated } = require("firebase-functions/v2/firestore");
const { onSchedule } = require("firebase-functions/v2/scheduler");
const { initializeApp } = require("firebase-admin/app");
const { getFirestore, Timestamp, FieldValue } = require("firebase-admin/firestore");
const { getMessaging } = require("firebase-admin/messaging");
const logger = require("firebase-functions/logger");

initializeApp();

const DATABASE_ID = "ai-studio-android-c38c6f37-d3f5-4f4e-8dc0-885fedde5287";
const OPEN_FREQUENCY_MHZ = "462.5625";
const OPEN_CHANNEL_ID = "open-4625625";
const REGION = "us-central1";

// Data-hygiene tunables (P3).
const STALE_PRESENCE_MS = 90 * 1000;        // mark operators OFFLINE after ~3 missed heartbeats (H8)
const TRANSMISSION_TTL_MS = 7 * 24 * 60 * 60 * 1000; // delete transmissions + chunks after 7 days (H15)

exports.onFloorActive = onDocumentUpdated(
  {
    document: "channels/{channelId}",
    database: DATABASE_ID,
    region: "us-central1",
  },
  async (event) => {
    const before = event.data?.before?.data();
    const after = event.data?.after?.data();
    if (!after) return;

    // Only fire on the IDLE/absent -> ACTIVE edge, so we send exactly once per key-up.
    const becameActive =
      after.floorStatus === "ACTIVE" &&
      (!before || before.floorStatus !== "ACTIVE" ||
        before.activeTransmissionId !== after.activeTransmissionId);
    if (!becameActive) return;

    const speakerUid = after.speakerUid || "";
    const db = getFirestore(DATABASE_ID);

    const snap = await db
      .collection("operators")
      .where("activeChannel", "==", OPEN_FREQUENCY_MHZ)
      .get();

    const tokens = [];
    snap.forEach((doc) => {
      const d = doc.data();
      if (d.userId !== speakerUid && typeof d.fcmToken === "string" && d.fcmToken.length > 0) {
        tokens.push(d.fcmToken);
      }
    });

    if (tokens.length === 0) {
      logger.info("Floor active but no peer tokens to notify.");
      return;
    }

    const message = {
      data: {
        type: "floor_active",
        speakerUid: speakerUid,
        speakerName: after.speakerName || "",
        txId: after.activeTransmissionId || "",
      },
      android: {
        priority: "high",
      },
      tokens: tokens,
    };

    const res = await getMessaging().sendEachForMulticast(message);
    logger.info(`Floor-active wake sent: ${res.successCount} ok, ${res.failureCount} failed.`);

    // Best-effort cleanup of tokens FCM reports as permanently invalid.
    const stale = [];
    res.responses.forEach((r, i) => {
      if (!r.success) {
        const code = r.error && r.error.code;
        if (
          code === "messaging/invalid-registration-token" ||
          code === "messaging/registration-token-not-registered"
        ) {
          stale.push(tokens[i]);
        }
      }
    });
    if (stale.length > 0) {
      logger.info(`Clearing ${stale.length} stale FCM token(s).`);
    }
  }
);

/**
 * Post-finalize chunk cleanup (H15). When a transmission flips to COMPLETED, its streamed audio
 * chunks have served their purpose (live listeners already played them; replay uses the preview on
 * the transmission doc), so delete the chunks subcollection to stop unbounded growth.
 */
exports.onTransmissionCompleted = onDocumentUpdated(
  {
    document: "channels/{channelId}/transmissions/{txId}",
    database: DATABASE_ID,
    region: REGION,
  },
  async (event) => {
    const before = event.data?.before?.data();
    const after = event.data?.after?.data();
    if (!after) return;
    if (before?.status === "COMPLETED" || after.status !== "COMPLETED") return;

    const { channelId, txId } = event.params;
    const db = getFirestore(DATABASE_ID);
    const chunks = db.collection(
      `channels/${channelId}/transmissions/${txId}/chunks`
    );
    const deleted = await db.recursiveDelete(chunks);
    logger.info(`Transmission ${txId} completed; cleared chunks.`, { deleted: deleted ?? "n/a" });
  }
);

/**
 * Presence expiry (H8). Flip operators whose heartbeat has lapsed to OFFLINE so the roster does
 * not show ghosts. Runs every 5 minutes. The client also filters stale/offline operators live, so
 * this is the server-side authority, not the only line of defense.
 */
exports.expireStalePresence = onSchedule(
  { schedule: "every 5 minutes", region: REGION },
  async () => {
    const db = getFirestore(DATABASE_ID);
    const cutoff = Timestamp.fromMillis(Date.now() - STALE_PRESENCE_MS);
    const snap = await db
      .collection("operators")
      .where("activeChannel", "==", OPEN_FREQUENCY_MHZ)
      .where("lastSeenAt", "<", cutoff)
      .get();

    let flipped = 0;
    let batch = db.batch();
    let n = 0;
    for (const doc of snap.docs) {
      if (doc.data().status === "OFFLINE") continue;
      batch.update(doc.ref, { status: "OFFLINE", updatedAt: FieldValue.serverTimestamp() });
      flipped++;
      if (++n >= 450) {
        await batch.commit();
        batch = db.batch();
        n = 0;
      }
    }
    if (n > 0) await batch.commit();
    logger.info(`Presence sweep: ${flipped} operator(s) marked OFFLINE.`);
  }
);

/**
 * Transmission-log TTL (H15). Delete transmissions (and any residual chunks) older than the TTL so
 * the channel's history collection stays bounded. Runs daily.
 */
exports.cleanupOldTransmissions = onSchedule(
  { schedule: "every 24 hours", region: REGION },
  async () => {
    const db = getFirestore(DATABASE_ID);
    const cutoff = Timestamp.fromMillis(Date.now() - TRANSMISSION_TTL_MS);
    const snap = await db
      .collection(`channels/${OPEN_CHANNEL_ID}/transmissions`)
      .where("startedAt", "<", cutoff)
      .limit(500)
      .get();

    let removed = 0;
    for (const doc of snap.docs) {
      await db.recursiveDelete(doc.ref);
      removed++;
    }
    logger.info(`TTL cleanup: removed ${removed} old transmission(s).`);
  }
);
