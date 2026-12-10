# VoxLine — Precision Push-to-Talk Walkie-Talkie PWA

VoxLine is an installable, real-time push-to-talk (PTT) walkie-talkie web application built for instant voice communication across mobile and desktop devices. Users join in seconds with just a name and a photo, land directly on a single open live frequency, and transmit low-latency voice audio with authentic radio squelch, roger beep acoustics, and tactile haptics.

---

## User Review & Critical Decisions

> [!IMPORTANT]
> Your Phase 1 preferences are locked in below. Review the default hardware ergonomics and audio handling details before we begin building.

- **Confirmed Brand Identity**: **VoxLine** (appears on the home screen icon, app header, and installable PWA manifest).
- **Confirmed Visual Style**: **Precision Tactical Dark** — matte obsidian chassis, machined graphite surfaces, and high-visibility signal orange reserved for active push-to-talk transmission.
- **Confirmed Channel Model**: **Single Open Frequency** — every connected device enters the live shared channel immediately upon joining with no room codes or channel switching friction.
- **Confirmed Radio Acoustics & Tactiles**: **Authentic radio squelch, roger beep, and haptics** synthesized locally for zero-latency tactile feedback.
- **Recommended Default — Identity Persistence**: Your name and photo are stored locally on your device so returning visits reconnect straight into the live frequency without re-entering details, while an inline profile drawer lets you update your name or photo anytime.
- **Recommended Default — Half-Duplex Floor Control**: True walkie-talkie turn-taking (one active speaker at a time, with a 60-second safety cap per transmission and instant release on disconnect) prevents overlapping feedback and echoes across nearby devices.

---

## 1. Overview & Core Concept

- **What It Does**: Transforms any smartphone, tablet, or desktop browser into a dedicated, installable push-to-talk radio handset. After choosing a display name and capturing or uploading a profile photo, operators immediately see everyone live on the open frequency and hold a single oversized tactile button (or the desktop Spacebar) to broadcast live voice audio to all connected peers.
- **Target Audience & Context**: Field crews, event teams, road-trip convoys, warehouse coordinators, families, and small groups who need frictionless, instant voice contact without phone numbers, passwords, or call ringing delays.
- **Key Value**: Zero-account onboarding combined with standalone PWA installation delivers near-native radio speed—tap the home screen icon, hold to talk, release to hear the roger beep.

---

## 2. User Experience & Visual Design

### Key User Flows

1. **Zero-Friction Join (Name & Photo Only)**:
   - First-time visitors open a focused dark hardware intake console.
   - Users enter their call sign / display name and attach a photo either via **live camera capture** (in-browser viewfinder with instant circular crop) or **photo upload** from their device library. Images are automatically center-cropped and compressed on-device for fast presence sync.
   - Tapping **Join Open Frequency** requests microphone permission cleanly, initializes the Web Audio acoustic engine, and enters the live channel.
   - An inline **Install App** trigger is available immediately for supported devices (and an iOS Safari Add-to-Home-Screen guide on iPhones/iPads).
2. **Live Open-Frequency Transceiver**:
   - **Standby State**: Displays the active open frequency readout, real-time online operator roster with portraits, and the recessed signal-orange Push-to-Talk actuator ready in the thumb zone.
   - **Transmitting (TX)**: Holding the PTT button (touch, pointer, or desktop Spacebar) fires a crisp tactile haptic pulse and squelch key-up click, locks the channel floor on the server, illuminates the actuator and live waveform meter in signal orange, and streams live microphone audio to all connected operators. Releasing fires the synthesized roger beep and immediately frees the channel.
   - **Receiving (RX)**: When another operator keys up, their circular portrait expands into the central active-speaker spotlight, the frequency display shifts to warm amber (`RECEIVING`), a live audio oscilloscope animates to their incoming voice, and their voice plays cleanly through the device speaker with radio voice clarity shaping followed by a squelch tail and roger beep when they finish.
   - **Channel Busy Handling**: Attempting to press PTT while another operator holds the floor triggers a subtle busy double-tone, a gentle haptic rejection pulse, and a clear status prompt naming the active speaker.
3. **Device Installation & Connectivity Awareness**:
   - The top bar provides a one-tap **Install App** button (automatically hidden once launched in standalone home-screen mode, and adapted into a concise visual sheet on iOS Safari).
   - If the network drops, a subtle non-intrusive offline banner appears while preserving the installed UI shell, and the radio automatically reconnects and re-syncs the operator roster when signal returns.

### Visual Identity & Theme

- **Aesthetic Direction**: **Precision Tactical Dark** — inspired by rugged anodized field transceivers and minimalist Braun/industrial audio instruments. Tactile matte depth, hairline precision markings, and generous breathing room without cluttered sci-fi noise.
- **Color Palette & Mood (60-30-10 Discipline)**:
  - **60% Dominant Canvas (`--background`)**: Deep matte obsidian (`#0B0D10`) for zero-glare night and daylight contrast.
  - **30% Structural Surfaces (`--surface`, `--surface-elevated`, `--border`)**: Machined dark graphite (`#14171D` and `#1C2028`) with fine 1px metallic hairlines (`rgba(255, 255, 255, 0.08)`) and crisp off-white primary text (`#F3F5F8`) paired with muted steel secondary labels (`#8B94A5`).
  - **10% Accent Budget (`--primary`, `--accent-rx`)**: International Signal Orange (`#FF5500`) concentrated strictly on the PTT actuator, active `TRANSMITTING` state, and primary call-to-action; warm Signal Amber (`#F59E0B`) reserved for incoming `RECEIVING` voice state. Semantic states always pair color with clear text labels (`STANDBY`, `TRANSMITTING`, `RECEIVING`, `BUSY`).
- **Typography & Hierarchy**:
  - **Display & Call Signs**: `Barlow Condensed` (SemiBold/Bold) for crisp, high-legibility operator names, channel headings, and handset wordmark with balanced wrapping.
  - **UI & Body Controls**: `DM Sans` (Regular/Medium) for readable prompts, settings, and operator lists with slight dark-mode optical tracking compensation.
  - **Precision Readouts**: `JetBrains Mono` with `tabular-nums` strictly for live transmission timers (`00:04.2`), frequency readout (`462.5625 MHz`), and audio dB meters so digits never jitter.
- **Responsive Spatial Architecture**:
  - **Mobile Handset Layout (375px–430px)**: Full-viewport touch-first ergonomics following thumb-zone distribution—compact 52px top bar (VoxLine wordmark, Install action, Profile trigger), central stretch zone for the active speaker spotlight, waveform visualizer, and horizontal operator strip, and a natural bottom thumb zone anchored by a large ≥148px circular recessed PTT button with `touch-action: none` pointer capture. Combined sticky chrome stays well within the 15% mobile height budget.
  - **Desktop Dispatch Layout (1440px)**: Expands into a full-width 3-column tactical console (`max-w-7xl`) so desktop screens never feel like a narrow floating phone strip:
    - *Left Column*: Active Operators roster with portraits, live speaker highlight, shareable invite URL copy action, and current user profile card.
    - *Center Focal Anchor*: Primary Transceiver Deck with the active speaker spotlight, live acoustic waveform, oversized tactile PTT actuator, and Spacebar hold-to-talk cue.
    - *Right Column*: Live Transmission Log (recent voice bursts with portrait, name, duration, and time) and tactile Radio Controls (Speaker Volume/Mute, Squelch & Roger Beep toggle, Haptics toggle, and Microphone input check).
- **Anti-Slop Restraint**: Clean unboxed metadata separated by typographic dots (`·`), zero static pill badge clutter, zero decorative pulsing dots (live indicators illuminate strictly during actual WebSocket activity or live audio), and zero fake latency or system telemetry tickers.

### Interactive Feedback & Motion

- **Tactile Micro-Interactions**: Sub-150ms button depression curves (`transform` and `opacity` only) on the PTT actuator so pressing feels physically mechanical, paired with smooth concentric acoustic level rings driven by real microphone/speaker amplitude.
- **Resilient UI States**: Dedicated microphone-permission prompt with clear recovery instructions if denied, graceful empty-roster message when you are the first operator on the frequency, offline/reconnecting banners, and automatic fallback portrait monogram if an image fails to load.

---

## 3. Key Product Decisions & Trade-Offs

- **Decision 1: Real-Time Binary PCM Audio Streaming over WebSockets**
  - *Chosen Approach*: Capture microphone audio via the Web Audio API, downsample cleanly to 16 kHz mono 16-bit PCM frames, stream binary chunks over a persistent WebSocket server, and schedule playback seamlessly on receiving clients with a tiny jitter buffer and voice-clarity bandpass filter.
  - *Why*: Achieves sub-150ms walkie-talkie latency and works reliably across iOS Safari, Android Chrome, and Desktop browsers without the broken codec-header and multi-second buffering issues common when streaming `MediaRecorder` blobs mid-stream.
  - *Alternatives Considered*: Peer-to-peer WebRTC mesh (requires complex TURN relays for cellular NAT traversal and scales poorly as group size grows) and `MediaRecorder` chunked WebM (fails on Safari and introduces 500ms–1.5s latency).

- **Decision 2: Synthesized Web Audio Radio SFX Instead of Static Audio Files**
  - *Chosen Approach*: Generate the squelch noise burst, key-up mechanical click, roger beep chirp, and busy double-tone programmatically via Web Audio oscillators and filtered noise buffers.
  - *Why*: Instant zero-latency playback even when offline, zero network asset load failures, crisp tuning, and tiny bundle footprint.
  - *Alternatives Considered*: Loading external MP3/WAV sound files (prone to mobile autoplay latency and extra asset overhead).

- **Decision 3: Device-Local Profile Persistence + Server-Authoritative Live State**
  - *Chosen Approach*: Store the user's display name and compressed portrait locally in browser storage for instant frictionless entry, while keeping active presence, half-duplex floor locks, and recent session transmissions authoritative on the server.
  - *Why*: Matches the "join using a name and photo only" requirement with zero login wall, zero password friction, and guaranteed real-time consistency across all connected devices.
  - *Alternatives Considered*: Full account authentication with database sign-up (adds unnecessary sign-in barriers that conflict with instant walkie-talkie access).

---

## 4. Technical Architecture & Data Strategy *(Technical Reference)*

### Architecture & Component Diagram

```
┌────────────────────────────────────────────────────────────────────────────┐
│                        INSTALLABLE PWA CLIENT (Browser)                    │
│                                                                            │
│  ┌─────────────────────┐   ┌────────────────────────────────────────────┐  │
│  │  Identity & Profile │   │         Live Transceiver Workspace         │  │
│  │  - Name + Photo     │   │  ┌─────────────┐ ┌──────────┐ ┌─────────┐  │  │
│  │  - Camera / Upload  │   │  │ Operators   │ │ Center   │ │ Log &   │  │  │
│  │  - Local Storage    │   │  │ Roster      │ │ PTT Deck │ │ Audio   │  │  │
│  │                     │   │  │ + Invite    │ │ + Meter  │ │ Controls│  │  │
│  └──────────┬──────────┘   │  └─────────────┘ └────┬─────┘ └─────────┘  │  │
│             │              └───────────────────────┼────────────────────┘  │
│             ▼                                      ▼                       │
│  ┌──────────────────────────────────────────────────────────────────────┐  │
│  │  Client Engines:                                                     │  │
│  │  • Audio Engine (Mic PCM Capture, Jitter-Buffered RX, Bandpass FX)   │  │
│  │  • Radio SFX & Haptics (Squelch, Key-Up, Roger Beep, Vibration)      │  │
│  │  • PWA Manager (Service Worker, Install Prompt, Online Monitor)      │  │
│  │  • Realtime Socket Client (Auto-Reconnect, Heartbeat, State Sync)    │  │
│  └──────────────────────────────────┬───────────────────────────────────┘  │
└─────────────────────────────────────┼──────────────────────────────────────┘
                                      │  HTTP + WebSocket (Port 3000)
                                      │  JSON Control Events + Binary PCM
                                      ▼
┌────────────────────────────────────────────────────────────────────────────┐
│                   AUTHORITATIVE REALTIME SERVER (Express + WS)             │
│                                                                            │
│  • Serves Vite App (Dev) / Built PWA Assets & Manifest (Prod)              │
│  • Open Frequency Registry: Connected Operators (ID, Name, Photo)          │
│  • Half-Duplex Floor Controller: Single-Speaker Lock + 60s Safety Timeout  │
│  • Binary Audio Relay: Broadcasts Active Speaker PCM to All Other Peers    │
│  • Session Transmission History: Rolling Last-20 Broadcast Summaries       │
└────────────────────────────────────────────────────────────────────────────┘
```

### Data Model & State

- **Operator Profile (Client Local + Server Presence)**:
  - `id`: Session-scoped unique operator identifier assigned by the server.
  - `name`: Sanitized display name / call sign (2–24 characters).
  - `photo`: Compressed 256×256 square JPEG/WebP data URI captured from camera or uploaded file.
  - `joinedAt`: Connection timestamp.
- **Channel Floor State (Server Authoritative)**:
  - `status`: `'idle'` or `'active'`.
  - `speakerId`: Currently transmitting operator ID (or `null`).
  - `startedAt`: Transmission start timestamp used for live duration sync and automatic 60-second safety release.
- **Transmission Log Entry (Rolling In-Memory Session Feed)**:
  - `id`, `speakerName`, `speakerPhoto`, `startedAt`, `durationMs` — appended whenever a speaker finishes a valid transmission and synced to newly joined operators.
- **Audio & Device Preferences (Client Local)**:
  - `sfxEnabled` (squelch & roger beep), `hapticsEnabled`, `outputVolume`, `isMuted`.

### Interactive Component & State Mapping

- **Onboarding Intake & Profile Drawer**: Validates display name length and requires a valid photo (via live camera stream snapshot or file input canvas crop). On submit, persists to local storage and dispatches `operator:join` (or `operator:update`) over WebSocket; updates roster immediately upon server acknowledgement.
- **PTT Hardware Actuator (Touch, Mouse & Keyboard Spacebar)**:
  - Pointer down / Spacebar keydown unlocks Web Audio (crucial for mobile Safari/Chrome autoplay policies), acquires mic stream if not already warm, emits `ptt:request`, and waits for server `floor:granted` (or handles `floor:busy` with busy tone + haptic feedback).
  - While granted, streams 16 kHz PCM binary audio frames to the server and drives the live TX amplitude meter & elapsed timer.
  - Pointer up, pointer cancel, window blur, or Spacebar keyup immediately stops mic capture emission, emits `ptt:release`, plays the roger beep, and returns the deck to `STANDBY`.
- **Incoming Audio Playback Pipeline**: On `floor:granted` from another operator, triggers squelch open SFX, promotes the speaker's portrait and name to the spotlight, decodes incoming binary Int16 PCM chunks into scheduled `AudioBufferSourceNode` segments with gentle voice bandpass filtering, and plays the roger beep on `floor:released`.
- **PWA Install & Offline Controls**: Captures `beforeinstallprompt` for one-click Android/Desktop installation, displays a guided Share-sheet modal on iOS Safari, hides automatically in standalone mode, and monitors `online`/`offline` events to display connectivity status and trigger clean WebSocket re-sync.

### Security & Reliability Safeguards

- **Strict Input & Media Validation**: The server validates every join/update message—enforcing call-sign length limits, rejecting non-image or oversized avatar payloads (strictly allowing compact JPEG/PNG/WebP image data URIs under 120 KB), and capping binary audio packet sizes to protect memory and bandwidth.
- **Safe Rendering & Zero Raw HTML Injection**: Operator names and logs render strictly through React's escaped text bindings, and avatar URLs are validated before rendering so malformed payloads can never inject executable scripts.
- **Floor-Lock Protection & Leak Cleanup**: Only the active floor owner's binary audio packets are relayed to peers; dropped connections, tab switches, or transmissions exceeding 60 seconds automatically release the floor so no single device can stall the frequency.
