# Feature Support, Limitations & Test Matrix

## A. Unsupported by design (will not be built)
* Detecting screen recording by **other** apps, or by the OS/OEM outside the app's own windows.
* Muting, ending, or blocking another app's call or recording; "anti-spy shield" claims.
* Reading WhatsApp (or any app's) messages/call audio/media; injecting into other apps; accessibility-service monitoring; screen/audio recording by SpyShield itself.
* Declaring a device "safe/clean/uninfected". `CLEAR` = "no indicators observed right now".
* Sending call metadata or incident content to the backend without Premium + explicit consent.

## B. Partial / best-effort
| Feature | Limitation |
|---|---|
| Screen recording detection | Android 15+ only, and only for SpyShield's own windows. Android 10–14: Unknown. iOS: own scene (iOS 17) / mirroring-capture flag. |
| FLAG_SECURE | Opt-in/emergency only: it blocks OS detection and screenshots of our own UI. |
| Microphone-in-use indicator | Reports concurrent capture sessions; many legitimate apps (assistants, dictation, voice recorders) do the same. Contributes to SUSPICIOUS only. |
| WhatsApp call detection | Needs Notification Access; depends on the app's notification; media/video state is always UNKNOWN. iOS: not possible. |
| Foreground-app correlation | Android + Usage Access grant; sampled, delayed. |
| Screenshot detection (iOS) | After the fact; does not identify the app/actor. |
| Boot/background protection | OEM battery managers may kill the foreground service; the app shows a diagnostic with guidance. |
| Push alerts | Depend on FCM/APNs configuration and user permission. |
| Assistant | Needs configured provider + Premium; may be wrong; informational only. |

## C. Verification status (honest)
| Area | Evidence |
|---|---|
| Detection engine (Kotlin) | 31 JVM tests pass (each classification, window expiry, sensitivity, dedupe, UNKNOWN on denied permission). |
| Android app logic | 32 Robolectric/JVM tests pass (monitors, coordinator integration, alert policy, retention, codec). Lint clean; prod release bundle builds & minifies; built APK manifest checked for forbidden permissions. |
| Android instrumented tests (Keystore, Compose UI) | **Written, compile; not run** (no emulator in the authoring environment). CI job `device-tests` runs them on API 29–36. |
| Backend | 53 tests pass against real PostgreSQL (auth, refresh reuse, rate limit, export/delete, sync/consent gating, assistant guard, billing verification with fixture-signed tokens). Redis throttler path not exercised in tests. |
| Google Play / Apple verification | Verified against locally-generated fixtures/signature chains only; **not tested against live stores**. |
| FCM / APNs / LLM provider | Implemented; **not tested live** (no credentials). Return 503 / disabled when unconfigured. |
| iOS core | 19 `swift test` tests pass on Linux. |
| iOS app layer | Syntax-checked only; **needs macOS/Xcode build and device testing** (CI job `app`). |

## D. Device/OS test matrix (to execute before release)
| OS | Pixel (stock) | Samsung One UI | Xiaomi/HyperOS | Emulator |
|---|---|---|---|---|
| Android 10 (29) | smoke, call, notif | – | battery-kill check | CI |
| Android 12 (31) | call (TelephonyCallback) | call, FGS | battery-kill check | CI |
| Android 13 (33) | notif permission | listener | – | CI |
| Android 14 (34) | FGS specialUse | FGS | – | CI |
| Android 15 (35) | **screen-record callback → CONFIRMED** | same | same | CI |
| Android 16 (36) | same | – | – | CI |
| iOS 16 / 17 / 18 | iPhone SE, 15, 16: capture state, CallKit call, StoreKit sandbox, push | | | Simulator CI |

Per-classification manual cases: CONFIRMED (start system screen recorder over app), SUSPICIOUS (call + mic concurrent + suspicious-app indicators), UNKNOWN (revoke phone permission), CLEAR (idle), emergency mode, restore purchases, offline, token expiry.
