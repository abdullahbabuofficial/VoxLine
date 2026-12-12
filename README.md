# VoxLine

Precision tactical **push-to-talk (PTT) walkie-talkie** for Android — a single shared
"open frequency" with real-time operator presence, half-duplex floor control, synthesized
radio acoustics, and tactile haptics.

> **Platform:** Native Android (Jetpack Compose) · **Backend:** Firebase (Auth + Cloud Firestore)
> **Min SDK:** 24 · **Target/Compile SDK:** 36 · **Language:** Kotlin · **JDK:** 17

---

## What it is (and what it is not)

VoxLine is a **native Android app**. An older design note under
`public/assets/aistudio/` described a web PWA with a WebSocket PCM server — that document
does **not** describe this codebase and is being reconciled (see the roadmap). The
authoritative description is this README plus
[`docs/VOXLINE_AUDIT_AND_ROADMAP.md`](docs/VOXLINE_AUDIT_AND_ROADMAP.md).

- **Audio:** `AudioRecord`/`AudioTrack`, 8 kHz mono PCM16, custom **IMA-ADPCM** codec (4:1).
- **Signaling / floor control:** Firestore documents + an atomic `runTransaction` floor claim.
- **Identity:** Firebase Auth (Google Sign-In today; an anonymous/local default is on the roadmap).

## Architecture

```
app/src/main/java/com/voxline/app/
├─ MainActivity.kt            # Compose host, auth gate, navigation
├─ ui/                        # Compose screens, components, theme, VoxLineViewModel
├─ audio/                     # RadioAudioEngine, ImaAdpcmCodec, TacticalHaptics
├─ auth/                      # CredentialAuthManager (Google / Credential Manager)
├─ data/
│  ├─ firebase/               # VoxLineRepository, FirestoreErrorHandler
│  ├─ local/                  # UserPreferencesRepository (DataStore), AvatarImageProcessor
│  └─ model/                  # VoxLineModels
└─ network/                   # ConnectivityObserver

firestore.rules               # Default-deny security rules (validated)
firestore.test.js             # Rules test suite (Node; see test/README)
```

## Prerequisites

- JDK 17
- Android SDK (platforms: `android-36`; build-tools 34+). Point the build at it with a
  `local.properties` containing `sdk.dir=/path/to/Android/Sdk`, or set `$ANDROID_HOME`.

## Build & run

```bash
./gradlew :app:assembleDebug        # build debug APK
./gradlew :app:installDebug         # install on a connected device/emulator
./gradlew :app:testDebugUnitTest    # JVM/Robolectric unit tests
./gradlew :app:lintDebug            # Android lint
```

The project **builds on a clean checkout with no secrets**. Google Sign-In and Firebase
features require a `google-services.json` (git-ignored) — without it the app still builds
and runs, and Sign-In reports a missing configuration gracefully. See
[`docs/DEPLOYMENT_CHECKLIST.md`](docs/DEPLOYMENT_CHECKLIST.md) for the full Firebase/FCM/release setup.

## Tests

- **Unit/Robolectric:** `./gradlew :app:testDebugUnitTest`
- **Firestore rules:** `firestore.test.js` exercises the security rules against the Firebase
  emulator. Its Node harness and CI job are added in roadmap Phase 5.

## Project status

Active hardening against a six-phase roadmap (build → in-app correctness → background/locked
real-time audio → real-time transport → identity/docs → store readiness). Full issue register
and task todos: [`docs/VOXLINE_AUDIT_AND_ROADMAP.md`](docs/VOXLINE_AUDIT_AND_ROADMAP.md).
