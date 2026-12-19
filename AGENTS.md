# AGENTS.md — read this first

Nib is built by two people. This file is how we keep each other (and our AI coding agents) in sync.

## Rules for both of us

1. **Read the change log below before you start work.** It says what the other person changed since you last synced.
2. **Every time you push, add an entry at the top of the change log**: date, who, what changed, why, and how you tested it. Keep it short. Your agent should do this too.
3. **Emulator first, phone second.** Every new feature or fix runs end to end on the phone-like emulator (see below) before anyone tries it on a real phone. Only once it works there does it go to a phone.

## Testing on the emulator

The emulator is set up to behave like our test phone (Galaxy S24 FE: Android 16+, 8 GB RAM, 1080×2340), with the real on-device model.

1. **Emulator.** Make an AVD from the `android-36.1` `google_apis_playstore` x86_64 image with `hw.ramSize=8192`, `hw.lcd.width=1080`, `hw.lcd.height=2340`, `hw.lcd.density=420`, `hw.cpu.ncore=8`, `disk.dataPartition.size=16G`. Start it with:
   `emulator -avd Nib_S24FE -no-snapshot -no-boot-anim -no-window`
   (`-no-window` because the emulator's window crashed on one of our PCs; adb works the same.)
2. **Build** with the x86_64 native libraries too, so llama.cpp runs natively instead of through ARM translation:
   `gradlew assembleDebug testDebugUnitTest "-Pnib.emulator=true"`
   Without the flag the APK is arm64-only, as before.
3. **Install and add the model:**
   `adb -e install -r app/build/outputs/apk/debug/app-debug.apk`
   `adb -e push SmolLM3-Q4_K_M.gguf /sdcard/Android/data/com.hush.nib/files/`
   `adb -e shell settings put secure enabled_accessibility_services com.hush.nib/com.hush.nib.NibService`
4. **Ask a question by typing instead of speaking** (debug builds only):
   `adb -e shell am broadcast -n com.hush.nib/.AskReceiver --es q "'how do I turn on wifi'"`
   This hands the words to Nib exactly where the speech screen would.
5. **Watch:** `adb -e logcat -s Nib:D` shows the model's raw reply (debug builds only). Crashes: `adb -e logcat -b crash`, `adb -e shell run-as com.hush.nib cat files/last-crash.txt`, `adb -e shell dumpsys activity exit-info com.hush.nib`.

## Change log (newest first)

### 2026-12-19 — Siddharth (with Claude Code)

**Added `docs/PLAN.md`: the staged build plan.** Read it before picking up work. Stages go in order of importance: 1. "Stuck" fast and right, 2. scam stop, 3. price check, 4. memory, 5. paper mode, 6. faster model and honest website numbers, 7. point at anything. It also lists what we're borrowing from [opensky](https://github.com/saadkamal/opensky) (an open-source desktop agent): check the screen locally before asking the model, have the model reply with only a number, confirm each step really happened, and replay remembered paths with no model. No code changes.

### 2026-12-18 — Siddharth (with Claude Code)

**Fixed: the on-device model never answered.** `Brain.kt`
- llamacpp-kotlin 0.5.1's native `doCompletion` always returns an empty map; the text only comes out token by token through the callback given to `startEngine`, and only when `emit_partial_completion` is true. Nib passed `{}` and `false` and read `result["text"]`, so every reply was `""` and Nib always said "I can't see it on this screen". `LocalBrain` now collects the tokens from the callback (the library's own `LlamaHelper` does the same).
- This hits real phones too, not just the emulator.

**Fixed: Nib looped by itself.** `NibService.kt`
- `onScreenChanged` treated any window-change event as "the person did the step". Nib's own bubble/ink overlay sends one the moment it appears, so Nib asked the model again about every 25 s with no one touching the phone ("Tap X again…"). It now ignores events from Nib's own package and `com.android.systemui`.

**Added for testing (no change to release behaviour):**
- `app/src/debug/…/AskReceiver.kt` + debug manifest: the typed-question broadcast above. Protected by the `DUMP` permission, so only adb can send it; not in release builds.
- `-Pnib.emulator=true` Gradle flag: also packs x86_64.
- Debug builds log the model's raw reply (`Model reply: …`) and every window change while waiting for a tap.

**Tested on the emulator** (8 GB, real SmolLM3 model): the model loads in ~5 s; "how do I turn on wifi" in Settings → "Tap 'Network & internet'"; tapping it → Nib guides the next screen. No crashes over 6 model calls. 56 unit tests pass.

**Still open (seen on the emulator, not fixed):**
- The "circle" draws as a short blue line just above the target instead of around it.
- The model can pick the wrong next step (on Network & internet it said "Hotspot & tethering" instead of "Internet").
- Answers take ~28 s on the emulator (PC CPU); phone speed unknown.
- Holding volume-down did nothing on the emulator; check on a real phone.
- The scam check misses the fake bank page until you tap its code box, and after "Hold 5 seconds to continue" it stays off for that page for the rest of the session.
- "This is my real bank" does nothing on a phone with no fingerprint set up.
