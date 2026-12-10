# ⚠️ Obsolete — see the real architecture docs

This file previously described VoxLine as an **installable PWA with an Express + WebSocket
binary-PCM server, React, service workers, and the Web Audio API**. That description does **not**
match this repository and was misleading (audit finding H16).

**VoxLine is a native Android app**, not a PWA:

- **UI:** Kotlin + Jetpack Compose (Material 3), package `com.voxline.app`.
- **Identity/presence/floor:** Firebase Auth (anonymous by default, Google optional) + Cloud
  Firestore (named database; see `firebase.json`).
- **Voice:** `AudioRecord`/`AudioTrack` at 8 kHz mono PCM16 with a custom IMA-ADPCM codec (4:1),
  relayed as base64 chunk documents in Firestore; half-duplex floor control via an atomic Firestore
  transaction.
- **Background / locked real-time:** a foreground service (`VoxLineRadioService`,
  `microphone|mediaPlayback`) plays receive audio with the screen off; a high-priority FCM data
  message (`VoxLineMessagingService` + the `functions/` Cloud Function) wakes a dead process.
- **Server:** Firebase Cloud Functions in `functions/` (FCM fan-out, presence expiry, TTL cleanup).

### Authoritative documentation
- Architecture, build & run: `README.md`
- Full issue register + phased roadmap: `docs/VOXLINE_AUDIT_AND_ROADMAP.md`
- Manual / device / secret setup: `docs/DEPLOYMENT_CHECKLIST.md`

There is no PWA, no Express server, no WebSocket, and no React in this project.
