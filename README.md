# DUO — a private two-person chat where your cartoon self pops up over their screen

DUO is a native Android app (Kotlin, Jetpack Compose, Firebase). Two people pair with a code, each designs
their own character, and when one sends a message the other sees that character appear **over whatever app
they are using** (TikTok, Chrome, a game…), type, and show the message. They can read it, answer it from the
overlay, or open the full chat.

---

## 0. Read this first: what is and isn't verified

This project was written in a sandbox that had **no Android SDK, no Kotlin compiler, no Gradle and no network**.
So:

| Verified here | Not verified here (you must do it) |
|---|---|
| Cloud Function logic: 5 Node tests pass (`cd functions && node --test`) | **Kotlin compilation.** Expect to fix a few small compile errors on the first sync. |
| JSON, XML and manifest are well-formed | Unit tests in `app/src/test` (they are written but were not run) |
| Pure-logic expectations (pairing codes, mood, "which messages reach the overlay") re-checked in a Python mirror | Firestore rules (publish them, then run the checklist in section 7) |
| Static checks: balanced brackets, every `import`/`R.` reference resolves | **Everything on a real phone**: the overlay, animations, permissions, battery behavior |

Nothing in this README claims the app was run. Section 7 is the real-device test plan; please work through it.
If the first Gradle sync reports an error, send it back and it will be a quick fix.

---

## 1. What you get

| Requirement | Where |
|---|---|
| Real floating overlay (`SYSTEM_ALERT_WINDOW`, `TYPE_APPLICATION_OVERLAY`, foreground service) | `overlay/OverlayController.kt`, `overlay/OverlayService.kt` |
| Drag, minimize to a head chip, dismiss (drag to ✕), tap to expand, auto-hide timer, no overlapping messages, on/off setting | `OverlayController` + `ui/screens/SettingsScreens.kt` |
| Reply from the overlay (text and ❤️), open full chat | `OverlayController` (focus is only taken while you type) |
| Avatar editor: gender, face, skin, hair + color, eyes + color, brows, expression, outfit + color, glasses, accessories, proportions, live preview | `ui/screens/AvatarScreens.kt` |
| 10 animation states: idle, typing, sending, received, love, sad, excited, sleeping, walking, error | `avatar/AvatarMotion.kt`, `AvatarRenderer.kt`, `AvatarEffects.kt` |
| Avatars sync between phones (a ~200-byte config in Firestore, drawn by the same renderer on both) | `data/AvatarConfig.kt` |
| Experimental 3D avatar editor, face-analysis suggestions, and live two-person Filament stage | `avatar3d`, `ui/screens/CoupleStageScreen.kt`, [3D asset contract](docs/avatar3d.md) |
| Chat: text, emoji, timestamps, sent/delivered/read, typing, online, history, reply, delete, notifications | `data/DuoRepository.kt`, `ui/ChatViewModel.kt`, `ui/screens/ChatScreen.kt` |
| Pairing: code → requester sees the name → request → owner approves; unpair; block | `PairingScreen.kt`, `DuoRepository.kt`, `firestore.rules` |
| Dark and light themes, onboarding, settings (avatar, overlay, privacy) | `ui/theme`, `ui/screens` |
| Background wake-up push (no message text in the push) | `functions/index.js`, `push/DuoMessagingService.kt` |

**Why a procedural avatar instead of Lottie/Rive?** A customizable character has about 10^9 possible looks.
Lottie/Rive would need one file per combination or heavy runtime recoloring. DUO instead draws the character
from its 15 parameters with `android.graphics` (no asset files, tiny, fast on low-end phones), and the overlay
uses plain Android views so no Compose is needed inside a Service.

The optional 3D editor is a separate foundation and does not replace the procedural renderer used by the
overlay or thumbnails. MediaPipe only measures facial landmarks/blendshapes and suggests stylized settings;
it does not generate a complete Bitmoji. A more faithful appearance requires a Blender GLB asset with the
named nodes/materials/morph targets described in [docs/avatar3d.md](docs/avatar3d.md).

---

## 2. Prerequisites

* Android Studio (current stable) with Android SDK 35 installed. It bundles JDK 17+.
* Two Android phones, Android 8.0 (API 26) or newer. Android 13+ asks for the notification permission.
* A Google account for Firebase.
* For the optional push function: Node.js 20 and the Firebase CLI (`npm i -g firebase-tools`).

---

## 3. Firebase setup (once, about 10 minutes)

1. Go to <https://console.firebase.google.com> → **Add project** (Google Analytics is not needed).
2. **Project overview → Add app → Android.** Package name: `app.duo.couple`. Register the app.
3. Download **`google-services.json`** and put it at `DUO/app/google-services.json`.
   (It identifies your project; it is not a private server secret. It is git-ignored anyway.)
4. **Build → Authentication → Get started → Sign-in method → Email/Password → Enable.**
5. **Build → Firestore Database → Create database** (pick a region near you, start in *production mode*).
6. **Publish the security rules.** Either paste `firestore.rules` into *Firestore → Rules → Publish*, or:
   ```bash
   npm install -g firebase-tools
   firebase login
   firebase use --add          # choose your project
   firebase deploy --only firestore:rules,firestore:indexes
   ```
7. **Optional but recommended: background push.** Without it, messages still arrive whenever the DUO overlay
   service is running (it keeps a live connection), but a phone with the overlay switched off won't get
   notified in the background.
   ```bash
   cd functions && npm install && cd ..
   firebase deploy --only functions      # Cloud Functions require the Blaze (pay-as-you-go) plan
   ```
   Two people will use a tiny fraction of the usual free quotas, but check your own billing page; the Blaze
   plan needs a billing account. The function sends a **data-only** push (`type`, `pairId`, `messageId`). The
   message text never goes through FCM; the phone reads it from Firestore. It also deletes a pair's history
   when someone unpairs.

No server secret is ever placed in the app. The only credentials in the client are the public Firebase config
in `google-services.json`; access is enforced by the rules in `firestore.rules`.

---

## 4. Build the APK

**Android Studio:** *File → Open* the `DUO` folder → wait for Gradle sync → *Build → Build APK(s)*.
The file is `app/build/outputs/apk/debug/app-debug.apk`.

**Command line** (needs JDK 17+, `ANDROID_HOME` set, and Gradle once to create the wrapper):
```bash
cd DUO
gradle wrapper --gradle-version 8.9      # one time; creates ./gradlew
./gradlew testDebugUnitTest              # run the unit tests
./gradlew assembleDebug                  # build the APK
```
`assembleRelease` also works; it is signed with the debug key so you can sideload it for performance testing.
Create your own keystore before giving the APK to anyone else.

If you build without `google-services.json`, the app still launches and shows a "One step left" screen.

---

## 5. Install on two phones

For each phone:

* **USB:** enable *Developer options → USB debugging*, connect, then
  `adb install -r app/build/outputs/apk/debug/app-debug.apk`
* **File transfer:** copy the APK to the phone, open it, and allow *Install unknown apps* for your file manager.

---

## 6. Pair the two phones and try the floating avatar

1. **Phone A:** open DUO → *Create my account* → pick a body type → design the character → *Looks like me*.
2. **Phone B:** do the same with a different account and a different character.
3. **Phone A:** *Share my code* → *Generate my code* → send the code to B (the *Share* button works).
4. **Phone B:** *I have a code* → type it → you'll see *"Connect with A?"* → *Send request*.
5. **Phone A:** *"B wants to connect"* → *Approve*. Both phones open the chat. You each see the other's character.
6. **On Phone B** (the one that will receive): menu **⋮ → Floating overlay**.
   * Tap the switch. Read the explanation. *Continue to Settings*, find **DUO**, turn on
     **Display over other apps**, press back.
   * Allow notifications. Open the battery settings and choose **Unrestricted** for DUO (important on
     Xiaomi, Oppo, Vivo, Huawei, OnePlus, and Samsung "sleeping apps").
   * A "DUO is connected" notification appears. That's the foreground service. It has a **Stop overlay** button.
7. On Phone B, **leave DUO and open TikTok / Chrome / YouTube.**
8. On Phone A, send **"I miss you ❤️"**. On Phone B, within a second or two: the character slides in, types,
   then shows the bubble with a love animation, over the other app. Tap ❤️ or **Reply** to answer without
   leaving, **Open** to jump into DUO.
9. No second phone handy? On B, press **Test the overlay**, then switch apps; a test message appears after 5 s.

Overlay controls: drag the character anywhere (it snaps to a screen edge); drop it on the ✕ that appears at
the bottom to dismiss; **–** minimizes it to a round chip with an unread badge; tap the character or chip to
expand the recent messages; the bubble hides itself after the time you set (3–30 s).

---

## 7. Real-device test plan (Phase 9)

Please run these on at least two different phones (ideally one budget device and one Samsung/Xiaomi) and
on an old (Android 8–10) and a new (Android 14–15) version.

| # | Check | Expected |
|---|---|---|
| 1 | Create account, avatar, pair, approve | Both phones show the same two characters |
| 2 | Change your avatar on A | B's partner character updates within seconds |
| 3 | Send a message A→B with B in TikTok | Overlay appears over TikTok; TikTok keeps playing; nothing is clicked in it |
| 4 | Repeat in Chrome, YouTube, Instagram, a game | Same |
| 5 | Send 5 messages quickly | Max 3 cards stack, none overlap, none lost (all in the chat) |
| 6 | Let a message expire | Bubble hides after your timer; character minimizes to a chip with a badge |
| 7 | Drag to ✕; drag to the other edge | Dismisses; snaps and remembers the side |
| 8 | Reply with text from the overlay (keyboard) | A receives it; keyboard opens and closes cleanly; back/tap-outside leaves reply mode |
| 9 | Type on A, watch B | B's character types (overlay and in-app stage) |
| 10 | Receipts | ✓ sent → ✓✓ delivered → mint ✓✓ read when B opens the chat |
| 11 | Airplane mode on A, send, reconnect | Message shows a clock, then sends; offline banner appears and clears |
| 12 | Kill DUO from recents on B | Overlay service survives (foreground); a message still shows the overlay |
| 13 | Reboot B with "Start after restart" on | Service returns; overlay works without opening the app |
| 14 | Revoke "Display over other apps" in system settings | Service stops; messages fall back to normal notifications |
| 15 | Press **Stop overlay** in the notification | Service stops and stays off |
| 16 | Lock screen + sleep 30 min, then message | Arrives (with the push function deployed, or overlay service alive) |
| 17 | Unpair on A (try "and block") | B returns to the pairing screen; a blocked user's old code/request is refused |
| 18 | Third account enters A's code | Only a *request*; A must approve; it reads nothing |
| 19 | Dark/light theme; rotate; font size 130% | No clipped text |
| 20 | Low-end phone: character animation | Stays smooth (30 fps cap; chip mode redraws only 4×/s) |

**Firestore rules smoke test** (Firebase console → Firestore → Rules → Rules playground, or the emulator):
a signed-in stranger must be denied `get` on `pairs/{id}` and any `messages`, must be denied `list` on `users`,
`pairs`, `pairCodes`, and may only `update` a pending pair's `joinerUid`/`joinerName` to themselves.

---

## 8. Privacy and permissions (what DUO does and does not do)

* The overlay permission is requested **only after** an in-app explanation and a tap on *Continue*.
* DUO **never** reads other apps' screens or content, never watches which apps you use, never taps or types
  in other apps, and uses no accessibility service, screen capture, or usage-stats access. It only draws
  messages and animations sent through DUO. The overlay windows are small, so every touch outside them goes
  straight to the app underneath.
* The foreground service always shows a notification with a **Stop** button; the same switch is in
  *Floating overlay*.
* Battery optimization is respected: DUO tells you what to change; it does not bypass it.
* Data: Firebase Auth (email/password) and Firestore in **your** project. Messages are encrypted in transit but
  **not end-to-end encrypted**: whoever administers the Firebase project could read them. Rules restrict
  messages and presence to the two active members; pairing codes are fetchable only by exact code, expire in
  24 hours, and only create a request the owner must approve.
* Backups are disabled; nothing is copied to cloud backup or a new phone.

---

## 9. Troubleshooting

* **Overlay never appears.** Check: switch on, *Display over other apps* allowed, "DUO is connected" notification
  visible, DUO not in "Optimized/sleeping" battery mode, and you are *not* inside DUO (it hides itself there
  unless you turn off *Hide while DUO is open*).
* **Works for a while then stops (Xiaomi/Oppo/Huawei/Samsung).** Set battery to *Unrestricted* and enable
  *Autostart* / remove DUO from "sleeping apps". This is an OEM policy DUO can't override.
* **"Permission denied" messages.** The rules weren't published (step 3.6) or you changed the package name.
* **Sign-up says email sign-in is off.** Enable Email/Password in Firebase Authentication.
* **Pairing code "isn't valid".** Codes expire after 24 hours and are single use; generate a new one.
* **Gradle can't find `google-services.json`.** Place it in `app/` (not the project root).

---

## 10. Project layout

```
DUO/
  app/src/main/java/app/duo/couple/
    avatar/    renderer, motion (10 states), effects, Compose + View wrappers
    data/      AvatarConfig, models, pairing codes, mood, DuoRepository (Firebase), settings, cache
    overlay/   OverlayController (windows), OverlayService (foreground), BootReceiver, Permissions
    push/      FCM service, notification channels
    ui/        theme, components, AppViewModel, ChatViewModel, screens, DuoRoot
  app/src/test/            JVM unit tests (pairing codes, mood, overlay message filter, avatar config, pair model)
  firestore.rules          security rules
  functions/               optional Cloud Functions (push + history wipe) and tests
```

## 11. Known limitations

* The avatar is a stylized 2D cartoon (layered vector drawing), not a 3D model.
* No end-to-end encryption; one pair per account; email/password sign-in only.
* Android restricts overlays on a few system screens (Settings, permission dialogs, some banking apps);
  Android hides overlays there by design.
* The foreground service type is `specialUse`. That is fine for sideloading; a Play Store release needs the
  Play Console special-use declaration.
