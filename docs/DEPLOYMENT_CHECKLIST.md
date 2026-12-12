# VoxLine — Deployment & Manual Verification Checklist

This file collects every step that **cannot be executed in a headless CI/build environment**
(secrets, a Firebase project, FCM credentials, a release keystore, and on-device behavior).
The application code and configuration for each item are implemented in the repo; the manual
final step is recorded here, per phase.

---

## Firebase project (required for Auth + Firestore + FCM)

- [ ] Create a Firebase project and an Android app with applicationId **`com.voxline.app`**.
- [ ] Download **`google-services.json`** into `app/` (git-ignored). Without it the app builds
      and runs, but Google Sign-In reports "configuration missing" and Firestore is unauthenticated.
- [ ] In Google Cloud console, create an **OAuth 2.0 Web client**; its id is what
      `R.string.default_web_client_id` resolves to (generated from `google-services.json`).
- [ ] Add each developer/CI debug **SHA-1 / SHA-256** signing cert fingerprint to the Firebase app
      (for Google Sign-In). Get them with `./gradlew :app:signingReport`.
- [ ] Deploy `firestore.rules` to the project:
      `firebase deploy --only firestore:rules` (database id is in `firebase.json`).
- [ ] For CI, store the file contents in a `GOOGLE_SERVICES_JSON` repository secret (the
      Android CI workflow materializes it when present).

## FCM — background / locked-screen wake (Phase 2)

- [ ] Enable **Cloud Messaging** in the Firebase project.
- [ ] Deploy the Cloud Function that fans out the high-priority data message on floor-acquire
      (see Phase 2 / Phase 3 deliverables).
- [ ] Confirm the app logs an FCM registration token on first run and writes it to the
      operator's presence doc.
- [ ] **On-device:** with the app swiped away and the device locked, have a second operator key
      up; verify the call-style full-screen notification appears and audio plays. (Cannot be
      verified without two physical devices / FCM.)

## Release signing (Phase 0 / Phase 5)

- [ ] Generate an upload keystore:
      `keytool -genkeypair -v -keystore upload.jks -alias upload -keyalg RSA -keysize 2048 -validity 10000`
- [ ] Provide signing via environment variables (never commit them):
      `KEYSTORE_PATH`, `STORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`.
      Without these, `assembleRelease` falls back to debug signing (builds, but not store-signable).
- [ ] Enroll the app in **Play App Signing**.

## On-device behavior that needs a phone/emulator

- [ ] Microphone capture + playback round-trip over a live Firestore channel.
- [ ] PTT button on touch (down/up), spacebar on a hardware keyboard, and after granting the
      mic permission mid-session.
- [ ] Audio focus / Bluetooth headset routing (`MODE_IN_COMMUNICATION`).
- [ ] Foreground-service notification, wake lock, and Doze-exempt wake (Phase 2).
- [ ] Battery-optimization exemption prompt is shown and respected.

## Store readiness (Phase 5)

- [ ] `minify`/`shrinkResources` release build with correct ProGuard keep rules.
- [ ] Store listing, privacy policy (mic + account data), screenshots, adaptive icon review.

## Cloud Functions deploy (Phases 2–3)

The background/locked wake and the data-hygiene jobs live in `functions/`.

- [ ] `cd functions && npm install`
- [ ] Deploy: `firebase deploy --only functions,firestore:indexes,firestore:rules` (uses the named database in `firebase.json`).
- [ ] Confirm functions appear: `onFloorActive` (FCM wake), `onTransmissionCompleted` (chunk cleanup), `expireStalePresence` (every 5 min), `cleanupOldTransmissions` (daily).
- [ ] The presence sweep needs the `operators(activeChannel ASC, lastSeenAt ASC)` composite index — deployed from `firestore.indexes.json`; verify it is **Enabled** in the console before relying on the sweep.
- [ ] Blaze (pay-as-you-go) billing is required for scheduled functions and outbound FCM.

## Phase 3 deferred migrations (infra + device required)

### Real-time transport — WebRTC/SFU (C4/L6)
The app currently relays audio as base64 ADPCM chunk docs in Firestore (sub-second, correct for half-duplex PTT). To reach true low-latency media:

1. Add a WebRTC client (e.g. `io.getstream:stream-webrtc-android`) and a TURN/STUN config (TURN is mandatory for cellular/NAT; stand up `coturn` or a managed TURN).
2. Reuse Firestore **only for signaling**: a `channels/{id}/signals` subcollection carrying SDP offer/answer + ICE candidates (short-lived; add a TTL cleanup like the chunk one).
3. Because the model is one-speaker-to-many, prefer an **SFU** (e.g. LiveKit/mediasoup/Janus) over a mesh: the speaker publishes one up-stream, the SFU fans out. The foreground `VoxLineRadioService` becomes the subscriber that plays the remote track through `AudioTrack`.
4. Delete the `chunks` collection + its rules once media no longer flows through Firestore (this also retires the per-chunk `get()`, M8).
5. Verify end-to-end latency, reconnect, and background/locked playback on **two real devices** on different networks.

### Cloud Storage previews (H14)
Move the replay preview off the transmission doc:

1. Provision a Storage bucket; add Storage security rules mirroring the Firestore ownership model (only the speaker may write `transmissions/{txId}.bin`; any signed-in operator may read).
2. On finalize, upload the framed preview bytes to Storage and store a `previewUrl` (+ size/codec) on the transmission doc instead of `audioPreviewBase64`.
3. On replay, stream from `previewUrl`. Add a Storage lifecycle rule (or extend `cleanupOldTransmissions`) to delete preview objects with their transmissions.
4. Verify upload/download + replay on a real device.

## Auth providers (Phase 4)

- [ ] In Firebase Console → Authentication → Sign-in method, **enable the Anonymous provider** — this backs the default "Enter the net" entry path (C3).
- [ ] Keep Google enabled (optional sign-in). The client now sends a per-request nonce; no extra config needed.
- [ ] (Optional, future) Offer "link to Google" from an anonymous session via `linkWithCredential` to upgrade identity without losing the uid.

## Phase 5 remaining polish (device/visual-verifiable)

- [ ] i18n: sweep any remaining hardcoded Compose strings into `strings.xml`; verify an RTL locale (M9).
- [ ] Decode avatar base64 off the main thread (e.g. in a `remember`/`LaunchedEffect` on `Dispatchers.Default`) (M12).
- [ ] Expanded-window empty-roster state; add a share deep link + a `VIEW` intent-filter to join the frequency (M14/L5).
- [ ] Camera: guard `launch()` when no camera app resolves; apply `androidx.exifinterface` orientation (incl. transpose/transverse); delete temp capture files; cap avatars at 256 px (L1/L3).
- [ ] Optional: ship a light theme and re-check contrast in both themes (M13).
- [ ] Run the Firestore rules tests locally once: `npm install && npm run test:rules` (needs Java for the emulator).
