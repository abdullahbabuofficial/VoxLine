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
const { initializeApp } = require("firebase-admin/app");
const { getFirestore } = require("firebase-admin/firestore");
const { getMessaging } = require("firebase-admin/messaging");
const logger = require("firebase-functions/logger");

initializeApp();

const DATABASE_ID = "ai-studio-android-c38c6f37-d3f5-4f4e-8dc0-885fedde5287";
const OPEN_FREQUENCY_MHZ = "462.5625";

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
