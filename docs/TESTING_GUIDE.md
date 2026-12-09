> **New to this? Use `docs/BEGINNER_GUIDE.md` instead — it starts from zero and uses clicks, not commands.**

# How to test SpyShield — step by step (explained simply)

Think of it as three tests, from easiest to hardest. Do them in order. Tick each box.
If a step fails, write down the step number and the exact words on the screen — that is a bug report.

---
## LEVEL 1 — "Do the robot checks pass?" (no phone needed, 10 minutes)
You need a computer with: Java 21, Node 22, and PostgreSQL 16 (or Docker). Open a terminal in the project folder.

### 1A. The brain (detection engine)
1. `cd android`
2. `./gradlew :detection-core:test`
3. ✅ You should see `BUILD SUCCESSFUL`. (31 little tests, one per rule.)

### 1B. The Android app's logic
1. Still in `android`: `./gradlew :app:testDevDebugUnitTest`
2. ✅ `BUILD SUCCESSFUL` (32 tests).
3. `./gradlew :app:lintDevDebug` → ✅ no errors (a report appears in `app/build/reports`).

### 1C. The server
1. Start a throw-away database: `docker run -d --name spy-test-db -e POSTGRES_HOST_AUTH_METHOD=trust -e POSTGRES_DB=spyshield_test -p 5433:5432 postgres:16`
2. `cd backend && npm ci && npm test`
3. ✅ `Tests: 54 passed`.
4. Clean up: `docker rm -f spy-test-db`

### 1D. iPhone brain (Mac or Linux with Swift)
1. `cd ios/SpyShieldCore && swift test` → ✅ 19 passed.

---
## LEVEL 2 — "Does the server really work?" (15 minutes)
1. `cd backend && docker compose up --build` (starts database, Redis, server).
2. Open http://localhost:3000/healthz → ✅ `{"status":"ok"}`. Then `/readyz` → ✅ ok.
3. Make an account:
   `curl -s localhost:3000/v1/auth/register -H 'content-type: application/json' -d '{"email":"me@test.dev","password":"a-Long-Passphrase-123"}'`
   ✅ you get an `accessToken` and `refreshToken`.
4. Ask who you are (paste the token): `curl -s localhost:3000/v1/me -H 'authorization: Bearer <accessToken>'`
   ✅ `premium: false`.
5. Try to use a paid thing without paying: `curl -si localhost:3000/v1/sync/incidents -H 'authorization: Bearer <accessToken>'`
   ✅ refused (not 200). The server guards paid features.
6. Try the AI helper: `POST /v1/assistant/explain` → ✅ refused (Premium + consent needed) or "503 not configured". It must never return a made-up answer.
7. Type the wrong password 12 times fast → ✅ you get "429 too many requests". That is the lock on the door.
8. Stop it: `Ctrl+C`, then `docker compose down -v`.

(Real purchases, push messages and the real AI need real accounts/keys — see LEVEL 4.)

---
## LEVEL 3 — "Does the app work on a real phone?" (45 minutes)
**You need an Android phone, ideally Android 15 or newer** (the "definitely recording" test only works there). Older phones still test everything else.

### 3A. Put the app on the phone
1. Install Android Studio. Open the `android` folder.
2. On the phone: Settings → About phone → tap **Build number** 7 times → Developer options → turn on **USB debugging**. Plug it in; tap **Allow**.
3. In Android Studio pick the build variant **devDebug**, press ▶ Run.
4. ✅ The SpyShield welcome screen appears.

### 3B. First-run checks
1. Read the welcome and consent screens. ✅ Nothing is ticked for you, and no screen says "you are safe" or "100%".
2. Turn protection on. ✅ A permanent notification appears (this is the honest "I am watching" sign).
3. Find the **"What it cannot do"** / **"What this can and cannot do"** text. ✅ It says it cannot see other apps recording and cannot control other apps' calls.
4. Dashboard with nothing happening → ✅ shows **Clear**, and the words explain Clear ≠ safe. If the phone isn't Android 15, ✅ it says screen-recording detection isn't available (not "Clear" for that part).

### 3C. The "definitely" test (Android 15+ only)
1. Keep SpyShield open on screen.
2. Pull down Quick Settings → tap **Screen record** → Start.
3. ✅ SpyShield turns **CONFIRMED** and alerts you. Stop recording → it resolves, and an entry is in **History**.
4. Now record while **another** app (e.g., Settings) is on screen, with SpyShield in the background. ✅ SpyShield does NOT claim anything — it can't see that. That is expected and honest.

### 3D. The "maybe" test
1. Install any free voice-recorder app and a screen-recorder app (they count as warning signs).
2. Make a normal phone call to a friend (allow the Phone permission when asked). ✅ Status becomes **Unknown/Checking** during the call.
3. During the call, start recording in the voice-recorder app. ✅ Status can become **SUSPICIOUS** (needs enough different clues for your sensitivity setting; try Settings → Alert sensitivity → High). It must never say CONFIRMED here.
4. End the call. ✅ It returns to Clear after the clues expire (5 minutes).

### 3E. WhatsApp test (no message reading!)
1. Settings → Notification access → allow SpyShield (read the explanation first).
2. Have a friend WhatsApp-call you. ✅ SpyShield notices "a WhatsApp call is active" and shows **Unknown** (it can't see inside). ✅ It never shows what was said or typed.
3. Tap **Warn the other person**. ✅ The phone's share sheet opens with a ready message. **Nothing is sent until you choose an app and press send.** Send it to your friend as a test.
4. Tap **Open WhatsApp** → opens WhatsApp. ✅ No button claims to mute/end WhatsApp.

### 3F. Phone-call actions
1. During a normal call tap **End call** → ✅ call ends (some phone brands refuse; then the app says so).
2. Tap **Mute microphone** → ✅ message says it may not be respected by other apps.

### 3G. Emergency privacy mode
1. Turn it on → ✅ sensitive details are hidden and guidance appears. ✅ Text says it can't stop outside recording.
2. Note: in this mode the app blocks screenshots of itself — so it can't detect recording of itself. The screen says so.

### 3H. Privacy & your data
1. Settings → Privacy: ✅ every sharing switch is OFF by default.
2. Delete all history → ✅ History is empty. Reboot phone → ✅ protection comes back by itself (if protection was on before the reboot).
3. Turn on airplane mode → ✅ detection still works (it never needed the internet).

### 3I. Point the app at your own server (optional)
Run the server (Level 2) on your computer; phone and computer on the same Wi-Fi. Build the **dev** flavor with your computer's address as `BACKEND_URL`. Create an account in the app → ✅ it appears in the database (`select email from users;`), and the password is NOT in plain text.

### 3J. The phone-in-the-lab robot tests (optional, needs an emulator or the phone)
`cd android && ./gradlew :app:connectedDevDebugAndroidTest` → ✅ passes. (These test the encrypted storage and the screens; they were written but never run by the author — **you are the first to run them**, so report failures.)

---
## LEVEL 4 — "Before real customers" (needs accounts; do not skip)
| Test | What you need | ✅ Pass when |
|---|---|---|
| Real purchase | Google Play Console + a licensed tester account + subscription products | Premium unlocks after buying, locks after cancelling/refund, price shown is Google's, "Restore" works |
| iPhone app | A Mac with Xcode: `brew install xcodegen && cd ios && xcodegen generate`, open the project, Run on iPhone | App opens, screen-capture alert appears while screen-recording or mirroring, a CallKit call shows "call active" |
| App Store purchase | App Store Connect sandbox tester | Same as above with StoreKit |
| Push alerts | Firebase project / Apple push key in server secrets | A test push reaches the phone and contains no private text |
| AI assistant | Provider API key on the server | Answers are helpful, never say "you are safe/certain", and refusal when asked to do something unsafe |
| Security check | A professional penetration test | No serious findings left open |
| Many phones | Samsung, Xiaomi, Pixel; Android 10→16 | Protection survives battery savers (or the app explains how to allow it) |
| Lawyer | Nigerian data-protection lawyer | Privacy policy/terms approved; NDPC registration question answered |

---
## Reporting a bug (one minute)
Write: phone model, Android/iOS version, which step number, what you expected, what happened, and a screenshot. Please do **not** include real phone numbers or messages.
