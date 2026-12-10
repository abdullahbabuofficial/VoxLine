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
