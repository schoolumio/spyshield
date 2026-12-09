# SpyShield AI — Feasibility Assessment & System Architecture

## 1. Feasibility (what the platforms actually allow)

| Goal | Android | iOS | Verdict |
|---|---|---|---|
| Know when *another* app records the screen | Not exposed to apps. | Not exposed. | **Not possible.** Never claimed. |
| Know the screen of *this app's own windows* is being captured | `WindowManager.addScreenRecordingCallback` (API 35+, `DETECT_SCREEN_RECORDING`) | `UITraitCollection.sceneCaptureState` / `UIScreen.isCaptured` (iOS 11+/17+) | **Confirmed-capable, own windows only.** |
| Screenshot taken | Android 14+ `Activity.ScreenCaptureCallback` is not used (own-app only, low value). | `userDidTakeScreenshotNotification` (after the fact) | Partial. |
| Detect a call is active | `TelephonyCallback` (31+) / `PhoneStateListener` (29–30), `READ_PHONE_STATE` | `CXCallObserver` (cellular/CallKit calls only) | Possible for cellular/CallKit. |
| Detect WhatsApp/VoIP call state | Only via notification-listener on the call notification (category=call, ongoing); never reads text. User must grant it. | Not possible unless the VoIP app uses CallKit. | Partial/best-effort. |
| Detect other apps using the microphone | `AudioManager.AudioRecordingCallback` reports concurrent recordings (silenced-state, client audio source; package names are not given to ordinary apps). | `AVAudioSession` route/interruption only. | Partial: *indicator*, never proof of spying. |
| Foreground app | `UsageStatsManager` (user grants Usage Access) | Not possible | Android only, optional. |
| Mute/end another app's call, block other apps' recording | Not possible | Not possible | **Never claimed or attempted.** |
| Inspect WhatsApp content / inject into it / accessibility surveillance | Prohibited by policy and ethics | Same | **Out of scope by design.** |

Conclusion: a *truthful* product is feasible if it (a) reports CONFIRMED only when the OS explicitly says so, (b) offers SUSPICIOUS as a clearly-labelled heuristic that cannot become CONFIRMED, (c) says UNKNOWN when it cannot know, and (d) never says "safe". See `docs/FEATURE_SUPPORT.md`.

## 2. Components

```
┌─────────────────────────┐      ┌──────────────────────────┐
│ Android app (Kotlin)    │      │ iOS app (SwiftUI)        │
│  detection-core (JVM)   │      │  SpyShieldCore (Swift)   │
│  monitors → Coordinator │      │  monitors → ProtectionModel
│  Room+SQLCipher, DataStore     │  SwiftData (FileProtection), Keychain
└───────────┬─────────────┘      └───────────┬──────────────┘
            │ HTTPS (TLS pinning, JWT)       │
            ▼                                ▼
      ┌──────────────────────────────────────────────┐
      │ NestJS API  ─ PostgreSQL ─ Redis (throttling)│
      │ auth · account/export/delete · consent log   │
      │ billing verify (Google Play v2 / Apple JWS)  │
      │ premium+consent sync · assistant · push · ops│
      └──────────────────────────────────────────────┘
```

* **Detection runs entirely on device.** The backend never receives call state, call metadata, audio, screen content, contacts, or messages.
* **Engine** (`android/detection-core`, `ios/SpyShieldCore`) is a pure, deterministic function of signals → classification; both ports share the same rule table and are tested with equivalent cases.
* **Classification rules**
  * `CONFIRMED`: only from an OS `ScreenCaptureState = CAPTURING` signal (scope: own windows).
  * `SUSPICIOUS`: ≥ N *distinct indicator categories* inside a 5-minute window, only while a call is active (N = 3/2/1 for LOW/MEDIUM/HIGH sensitivity). Never promoted to CONFIRMED.
  * `UNKNOWN`: call active without confirmation, or an enabled monitor lacks permission / errored.
  * `CLEAR`: no indicators now. **Does not mean recording is impossible**; UI copy says so.
* **AI assistant** is optional, server-side, Premium, and sees only sanitized incident summaries the user chooses to send. It explains and advises; it can never change a classification. Output guard blocks claims of certainty or instructions to take covert actions; if no provider is configured the API returns 503 (no canned fake answers).

## 3. Data flow & retention
* Local incidents: encrypted DB (SQLCipher, passphrase wrapped by Android Keystore / iOS file protection), retention default 90 days, user-configurable, one-tap delete-all.
* Cloud sync: off by default, requires Premium entitlement **and** recorded consent, whitelisted fields only (classification, timestamps, indicator categories, app label optional).
* Audit log: security-relevant events, IP stored as keyed HMAC (not raw).

## 4. Security architecture
* Passwords: scrypt, per-user salt. Access JWT (HS256, short TTL, `iss`/`aud` checked); refresh tokens opaque, hashed at rest, rotated on use, reuse ⇒ family revoked.
* Rate limits: global + stricter on auth routes; Redis-backed store when `REDIS_URL` is set.
* Config via zod, process fails fast on missing/weak secrets in production. No secrets in the repo (`.env.example` only).
* Transport: TLS only, certificate pinning on Android (SPKI pins injected at build), ATS on iOS. `network_security_config` disallows cleartext.
* Android hardening: no accessibility, no overlay, no SMS/contacts/mic/camera permissions (verified on the built APK manifest), `allowBackup=false`, R8 minify, crash reporter is local and sanitised.
* Billing: client displays Play/StoreKit localized prices (no hardcoded prices); server verifies purchases and owns entitlement state.
* Push: data-only payloads, whitelisted types, no sensitive content.
