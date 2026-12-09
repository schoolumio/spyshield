# SpyShield — Beginner Guide (start here)

No experience needed. Every step says WHAT to click or type and WHERE. Do them in order.
You only need **a computer** and, for Part 4, **an Android phone**.

---
## Part 0 — Words you will see
- **Terminal** = a window where you type a command and press Enter. You will barely need it.
- **Folder** = a place that holds files.
- **Android Studio** = a free program from Google that opens, tests and installs Android apps. It does the scary stuff with buttons.
- **Test** = a little robot that checks one rule and says ✅ or ❌.

---
## Part 1 — Get the program onto your computer (15 min)

**1.1 Install Android Studio**
1. Go to https://developer.android.com/studio and click the big **Download Android Studio** button.
2. Open the file you downloaded and click Next/Install until it finishes (say yes to everything it suggests).
3. Open Android Studio. First time it downloads extras ("SDK"). Wait until the progress bar finishes. This can take 10–20 minutes.

**1.2 Download the SpyShield code (no Terminal needed)**
1. Open your browser, go to the project on GitHub: `github.com/schoolumio/spyshield` (log in to GitHub; it's a private project, so you need to be allowed in).
2. Near the top-left, click the box that says **main** (or the branch name) and choose the branch **`ccr-b32e748d-u0kmmm`**. (This is where all the new work is saved.)
3. Click the green **Code** button → **Download ZIP**.
4. Find the ZIP in your Downloads folder, **right-click → Extract All** (Windows) or **double-click** (Mac).
5. You now have a folder called something like `spyshield-ccr-b32e748d-u0kmmm`. Inside it is a folder called **`android`**. Remember where it is.

---
## Part 2 — Open it and run the robot checks (20 min)

**2.1 Open the project**
1. In Android Studio: **File → Open**.
2. Pick the folder named **`android`** (the one INSIDE the folder you extracted — not the big outer one). Click **OK**. Choose **Trust Project** if asked.
3. Look at the bottom of the window. A bar says "Gradle sync…" or "Building…". **Wait until it stops moving.** First time can take 10–15 minutes. It is downloading helpers. ☕
4. ✅ Pass: the bar stops and there is no red **Sync failed** message.
   ❌ If it says "Sync failed": click the blue **Try again / Sync Now** link once. If still red, take a screenshot and send it to me.

**2.2 Run the brain tests (this is the `./gradlew :detection-core:test` from before — now with a mouse)**
1. On the right edge of Android Studio click the little **elephant icon "Gradle"** (if you don't see it: **View → Tool Windows → Gradle**).
2. Click the little arrows to open: **detection-core → Tasks → verification**.
3. **Double-click `test`**.
4. A panel opens at the bottom and scrolls text. Wait.
5. ✅ Pass: the last lines say **BUILD SUCCESSFUL**. ❌ Fail: it says **BUILD FAILED** in red — screenshot it.

**2.3 Run the app-logic tests**
1. In the same Gradle panel open: **app → Tasks → verification**.
2. Double-click **`testDevDebugUnitTest`**.
3. ✅ **BUILD SUCCESSFUL**.

(You just ran 63 robot tests. If both say BUILD SUCCESSFUL, the "brain" and the app's logic work.)

> **If you'd rather type:** at the very bottom of Android Studio click **Terminal**. A black box opens, already inside the right folder. Type `./gradlew :detection-core:test` (Windows: `gradlew :detection-core:test`) and press Enter. Same result as 2.2.

---
## Part 3 — Put the app on your phone (15 min)

**3.1 Get the phone ready (Android phone)**
1. Phone **Settings → About phone**. Find **Build number**. **Tap it 7 times fast**. It says "You are now a developer!"
2. Go back to **Settings → System → Developer options** (or search "Developer options").
3. Turn on **USB debugging**.
4. Plug the phone into the computer with a USB cable. On the phone a box asks "Allow USB debugging?" → tick "Always allow" → **Allow**.
   (If the phone only charges, pull down the notification "USB" and choose **File transfer**.)

**3.2 Pick the right version of the app**
1. In Android Studio: **View → Tool Windows → Build Variants**.
2. In the list next to **:app**, choose **devDebug**.

**3.3 Press Play**
1. At the top, the device box should show your phone's name. (If it says "No devices", unplug and replug the cable and accept the box on the phone again.)
2. Click the green **▶ Run** button.
3. Wait 1–3 minutes. SpyShield opens on your phone. 🎉

---
## Part 4 — Things to check on the phone

Do each and tick it. ✅ = what you should see.

1. **Welcome + consent:** read it. ✅ No box is ticked for you. ✅ No sentence says "you are safe" or "100% protected".
2. **Turn protection on.** ✅ A notification stays at the top of the phone (that's the app telling you it's watching).
3. **Home screen with nothing happening:** ✅ shows **Clear**, and the words say Clear does *not* mean safe.
4. **Find the text "What it cannot do".** ✅ It says it can't see other apps recording and can't control other apps' calls.
5. **Recording test (only works if your phone is Android 15 or newer; Settings → About phone → Android version):**
   1. Keep SpyShield open.
   2. Swipe down from the top **twice** to open Quick Settings. Tap **Screen record** → **Start**.
   3. ✅ SpyShield turns red: **CONFIRMED** and alerts you.
   4. Stop recording. ✅ It goes back to normal and the event shows in **History**.
   (Older phone? ✅ the app should say this check isn't available on your Android version. That's correct and honest.)
6. **Call test:** call a friend (allow the Phone permission when asked). ✅ During the call the status shows **Unknown**/"checking" (it can't see inside calls). End the call.
7. **Warn button:** during a call open the **Live protection** screen and tap **Warn the other person**. ✅ Your phone's share menu opens with a ready-made sentence. **Nothing is sent until YOU pick an app and press send.** Pick WhatsApp → pick a friend → send as a test.
8. **Emergency privacy mode:** turn it on. ✅ Private details hide and tips appear.
9. **Privacy settings:** ✅ every "share data" switch is OFF. Tap **Delete history** → ✅ History is empty.
10. **Airplane mode on:** ✅ the app still works (it never needs internet to detect).

---
## Part 5 — If something is wrong
Send me:
1. Which **Part and step number**.
2. What you expected, what happened.
3. A **screenshot** (computer: Windows key+Shift+S / Mac: Shift+Cmd+4; phone: Power+Volume Down).
Please blur real phone numbers and names.

---
## Part 6 — Later (not today)
The server, iPhone app, real purchases and AI helper need extra accounts and a Mac for iPhone. Do those only after Parts 1–4 work. They are in `docs/TESTING_GUIDE.md` (Levels 2 and 4) and `docs/PRODUCTION_READINESS.md`.
