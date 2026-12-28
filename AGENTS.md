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
2. **Build** with the x86_64 native libraries too, so the model runs natively instead of through ARM translation:
   `gradlew assembleDebug testDebugUnitTest "-Pnib.emulator=true"`
   Without the flag the APK is arm64-only, as before.
3. **Install and add the model:**
   `adb -e install -r app/build/outputs/apk/debug/app-debug.apk`
   `adb -e push gemma-4-E2B-it.litertlm /sdcard/Android/data/com.hush.nib/files/`
   `adb -e shell settings put secure enabled_accessibility_services com.hush.nib/com.hush.nib.NibService`
4. **Ask a question by typing instead of speaking** (debug builds only):
   `adb -e shell am broadcast -n com.hush.nib/.AskReceiver --es q "'how do I turn on wifi'"`
   This hands the words to Nib exactly where the speech screen would.
5. **Or use the scripts in `starter/tools/emu/`** (PowerShell, run from `starter/`):
   - `build.ps1`: the build above, plus the unit tests.
   - `setup.ps1`: installs the APK, pushes the model if it's missing (`-Model <folder>`), turns the service on, and waits until the model has loaded.
   - `ask.ps1 "question" -Expect "label"`: asks once, prints what Nib circled and how long it took, plus PASS/FAIL and any crash.
   - `follow.ps1 "question"`: plays the person, tapping whatever Nib circles until Nib says it's done.
   - `soak.ps1 -Runs 20`: alternates the wifi and send-photo scenarios and fails on any crash or restart.
6. **Watch:** `adb -e logcat -s Nib:D` shows the model's raw reply (debug builds only). Crashes: `adb -e logcat -b crash`, `adb -e shell run-as com.hush.nib cat files/last-crash.txt`, `adb -e shell dumpsys activity exit-info com.hush.nib`.

## Change log (newest first)

### 2026-12-27 (evening) — Siddharth (with Claude Code): settings questions go to the right page

**The online key is refused.** Since 23 Dec at the latest the credit service answers "401: User not found" to our key, for every model. Finalist teams get new credits. Until someone puts a new key in `starter/local.properties` (`nib.cloudKey=`) and rebuilds, cloud mode can't answer anything the phone can't work out by itself.

**Settings questions.** Asked "make the text bigger" on the home screen, Nib looked for a button that says so and then sent people hunting through their apps. Now it works out which of 56 settings they mean, asks "That's in Settings: Size of text. Shall I open it?", opens the page by Android's own name for it, and circles the switch or slider (`SettingsGuide.kt`, and "The phone's own settings" in `NibService.kt`).

- It reads whether a switch is already on, and then says so instead of pointing at it. It finds volume, brightness and text-size sliders, and says "You did it!" once a switch or slider has moved. Dark mode redraws the page and hides the tap, so Nib looks at the switch itself.
- On a list it circles the app they named ("stop WhatsApp notifications"), or waits while they pick one and then circles its button (Uninstall).
- With the PC and the online model both out, the phone's own AI now answers this too, and Nib no longer waits for a dead model at every step.
- "Reset the phone" is only offered when their own words say so (`wiping`), never on an AI's guess alone.
- Clear words ("turn on wifi") need no AI. Anything else is one question to the AI, answered with a number.
- What Nib offers by itself (Wi-Fi off, storage full) uses the same list.

**App questions.** The AI picked the right app ("wake me up at 5": Clock) and Nib's word check threw it away. Now it is believed once the whole app list is on screen, and the search bar is no longer offered to it as an answer. If their swipe didn't open the list, Nib asks again. While they type an app's name in Search, it waits and goes on when the app opens.

**To add or change a setting:** edit `PLACES` in `SettingsGuide.kt`, score all questions with `tools/pc/try_settings.py` (a new name can change other answers), then walk them on the emulator with `tools/emu/settings.py`. All questions in there have been seen now, so write new ones for an honest score.

**On the iQOO 16, first thing:** its menu names in `SettingsGuide.kt` are mostly guesses. Nib opens pages by their Android names, so most should work, but check them. In a debug build, `adb shell am broadcast -n com.hush.nib/.AskReceiver --es q '!tree'` prints every name on the screen (`adb logcat -s NibTree`).

**Tested:** 191 unit tests pass. On the emulator with the AI on the PC, 58 of 65 settings questions Nib had never seen ended in the right place at the first try (before: 6 of 20); app questions went from 2 of 7 to 30 of 33. All scores: `docs/PLAN.md`, "Settings questions". The 25 pages Nib offers by itself all open. No crash.
**Not tested:** any of this on a real phone, Samsung's and iQOO's own menus, the online model, a release build.

### 2026-12-27 (daytime) — Siddharth (with Claude Code): fewer false alarms, faster phone AI

**Fewer false alarms** (`notice.json`, `Notice.kt`, `try_moments.py`). Nib no longer offers a reminder for a plan someone turned down, or one that is cancelled, over or already set. It no longer calls a bank's own OTP message or a cash-on-delivery parcel a scam. Why and scores: `docs/PLAN.md`, "What it notices".

**Missed scams fixed:** every chat from an unknown number has a "Block" button, and Nib told them apart only by that, so the second stranger's scam was skipped as already checked. It now goes by the messages.

**Faster:** the phone's model and the PC server now use LiteRT-LM's speculative decoding (`Brain.kt`, `nib_server.py`). Same answers, about 15% sooner where we could measure it.

**Model stays Gemma 4 E4B.** Gemma 4 12B and Qwen3.5-9B were tried; the table is in `docs/PLAN.md`.

`moments.tsv` has 94 new screens: `hard`, `final` and `sealed`. All of them have been seen now, so write new ones for an honest score.

**Tested:** 167 unit tests pass. Emulator, AI on the PC: 80 of the 82 new screens that can be shown there, no crash. Two false alarms are left: a coffee plan turned down with "Sorry, stuck at work", and an order arriving today. With the model on the emulator itself (E2B, processor), five sample messages: cancelled and moved plans right, a power-cut scam missed.
**Not tested:** any of this on a real phone, the speed-up on a phone's graphics chip, a release build.

### 2026-12-27 — Siddharth (with Claude Code): Nib offers help by itself, Gemma 4 on the phone

**Proactive help** (`Notice.kt`, `Stuck.kt`, `assets/notice.json`, "Helping without being asked" in `NibService.kt`). Without being asked, Nib spots a scam, an app asking for access it doesn't need, an error it can fix, a date to remember, or someone lost in Settings. It shows one silent line with one button. How it decides, scores and gaps: `docs/PLAN.md`, "What the phone AI must be able to do". Switch: Nib's Settings, "Offer help by itself".

- To change what it notices, edit `notice.json`, then score it with `tools/pc/try_moments.py` (add new screens to `app/src/test/resources/moments.tsv`, and never tune on the set called `fresh`). The rules live in both `Notice.kt` and `try_moments.py`: change both.
- These screens never go to the cloud model.

**The phone's model is now Gemma 4 on LiteRT-LM** (SmolLM3 and llama.cpp are gone). 12 GB phones get E4B (3.5 GB download), others E2B (2.5 GB). `ModelDownload.kt` deletes the old SmolLM3 file.

**AI on a PC, for phones too small for E4B (debug builds only).** Put `nib.pcUrl=http://<PC address>:8017/v1/chat/completions` and `nib.pcKey=<16+ random letters>` in `starter/local.properties` (never commit them), allow port 8017 from your home network in the firewall, run `starter/tools/pc/start.ps1`, and rebuild. Without those two lines nothing changes for you. Release builds can't use it.

**Tested:** 163 unit tests pass. Emulator: alarm, calendar, scam advice, airplane mode, permission box, being lost, dismissing, moving on; also with the model running on the emulator itself (E2B on the processor, 4 to 7 s). Galaxy S24 FE with the AI on a PC: the same except the alarm and airplane mode, plus 45 real apps opened and scrolled with no offers and no crash.
**Not tested:** a release build of this version, Gemma on a real phone's graphics chip, E4B on any phone, the 2.5 and 3.5 GB downloads in the app, camera help with Gemma.

### 2026-12-22 — Durva (with Claude Code): website says "local model"

`website/`: every visible mention of Gemma (the how-it-works step, the layer and part labels, the 3D phone, the clock note, the editable reply) now says "local model"; the model size and LiteRT-LM line are gone. Built and checked in the browser: no "Gemma" left in the page text, no console errors. The clock's seconds are still the earlier estimate.

### 2026-12-20 — Durva (with Claude Code): website on phones

`website/style.css`: the menu links no longer wrap on narrow screens. Checked at 375x812 in the browser: no sideways scrolling, demo pointer and footer fit. Not tried on a real phone.

### 2026-12-20 — Durva (with Claude Code): app download removed

**Took the "Get the Android app" button off the website.** The APK may carry the built-in cloud key. Checked the Drive link is no longer in `website/index.html`.

### 2026-12-20 — Durva (with Claude Code): app download on the website

**Added a "Get the Android app" button** next to both demo buttons, linking to the APK on Drive (`nib-0.2-release.apk`). Built the site and checked the button is in the page; the APK itself was not downloaded or tested.

### 2026-12-20 (10) — Siddharth (with Claude Code)

**The built-in cloud key is now encrypted in the APK.** `build.gradle.kts` encrypts `nib.cloudKey` with a fresh random one-time pad each build (`BuildConfig.CLOUD_KEY_A` = key XOR pad, `CLOUD_KEY_B` = pad); `Settings.kt builtInKey` decrypts it at run time.
- Searching the APK for the key (or the part after `sk-or-v1-`) now finds nothing. Checked.
- Limit: the pad ships in the APK too, so someone who decompiles the app can still recover the key. Only a server that holds the key fixes that. Keep using a small-limit key for builds that leave our hands.
- Pressing Save in Settings no longer writes the built-in key into Nib's settings file in plain text (only a different key someone types is saved). `allowBackup` was already false.

**Tested:** emulator, fresh install: no plain key in the APK, Nib still connects with it (402 from the empty pool, not 401), and after Save the settings file has no key.

### 2026-12-20 — Durva (with Claude Code): website videos

**New demo video and a team video.** `website/`: the "Watch the demo" buttons now link to https://youtu.be/s7lFzlEqbPU; an "Is there a demo?" prompt (also the one on page load) makes the avatar circle it; a team video button (https://youtu.be/vYvEzXMXn0I) is the last thing on the page. Checked in the browser at desktop width.

### 2026-12-20 (9) — Siddharth (with Claude Code)

**The cloud API key can be built into the APK**, so a fresh install (cloud is the default since (8)) works without typing a 70-character key.
- Put `nib.cloudKey=<key>` in `starter/local.properties`. That file is git-ignored: **never commit it**. The build turns it into `BuildConfig.CLOUD_KEY`, and `Settings.cloudKey` uses it until someone saves a different key in Settings.
- Without that line the APK has no key, as before (Nib then says "I couldn't reach the cloud model").
- Anyone who has the APK can pull the key out of it. Use a key made for the judging with a small spending limit, and cancel it afterwards.
- The key field in Settings shows dots, so the built-in key isn't shown on screen.

**Tested:** emulator, fresh install, no key typed: the cloud calls went out with the built-in key (402 from the empty credit pool, not 401) and the free Nemotron model answered. Unit tests pass.

### 2026-12-20 (8) — Siddharth (with Claude Code)

**Cloud mode is now the default on a fresh install** (`Settings.useCloud` defaults to true). Why: the phone model gets Nib killed for low memory on 8 GB phones with apps open (see (7)).
- The welcome page no longer says the screen stays on the phone: it now says the question and screen words go to a cloud model (long numbers and emails blanked), that code/PIN screens and photos stay on the phone, and that the phone model can be chosen in Settings.
- The download card now offers the phone model as the fallback for no internet / cloud unreachable.
- **A key is still needed.** With no API key, every cloud model answers 401 and Nib says "I couldn't reach the cloud model. Check Settings." The key is not in the APK.

**Tested:** emulator, fresh install: Home says "Using the cloud model.", the card shows its new text, and a question with no key gives the 401s and that message. Unit tests pass.

### 2026-12-20 (7) — Siddharth (with Claude Code)

**Fix for (6): Nib couldn't open the model it downloaded.** Found on the S24 FE: `FileNotFoundException ... EACCES`. DownloadManager's file belongs to the downloader's own user id (u0_a72), so Nib could rename it but not read it.
- `ModelDownload.finish()`: once the download succeeds, Nib copies it through `DownloadManager.openDownloadedFile()` into `SmolLM3-Q4_K_M.gguf.copy` (owned by Nib), checks the size, renames it to the model's name and removes the downloader's copy. Off the main thread; the card says "Almost done" meanwhile. Needs about 4 GB free while copying (the failure text says so).
- `installed()` now checks the model is readable, not just that it exists.
- `Brain.kt ready()`: the "model-loading" marker is written after the file is opened, so a plain open error no longer looks like a native crash (it was blocking warm-up and showing the crash card).

**Tested on the S24 FE (Wi-Fi):** model removed, card shown, Download: 0→83% in ~50 s, "Almost done", then "Using SmolLM3-3B on this phone". The file is owned by Nib and its SHA-256 matches Hugging Face (8334b850…863e). In phone-model mode it loaded and answered a Settings question.

**Open problem, not from this change:** in phone-model mode the S24 FE then killed Nib for LOW_MEMORY three times in a minute while reloading the model (2.4 GB free). The loading marker stopped the loop as designed. Phone-model mode needs more memory than this phone often has free; cloud mode (with the 3 GB check from (5)) is unaffected.

### 2026-12-20 (6) — Siddharth (with Claude Code)

**A fresh install can now get the phone model itself.** Before, the only way was `adb push`, so a new phone was stuck in Basic mode.
- `ModelDownload.kt`: when the model is missing, Home shows a "Give Nib its brain" card with a Download (1.9 GB) button. It uses Android's DownloadManager: Wi-Fi only, keeps going with the app closed, resumes after drops, shows a notification when done.
- The file comes from ggml-org/SmolLM3-3B-GGUF, pinned to one commit. It downloads as `SmolLM3-Q4_K_M.gguf.part` and is renamed only when Android says it finished and the size is exactly 1,915,305,312 bytes, so Nib never loads half a model. A wrong size deletes it and the card says "Try again".
- `NibService.modelInstalled()` and the Home mode line both go through `ModelDownload.installed()`, which also finishes a download that completed while Nib was closed. The model is loaded on the first question after that.
- The card shows the percentage, updated every 2 s.

**Crash fix (old, in `Ui.kt` `style()`): Home crashed on open on Android 16 API 36.1** (our emulator image). `fontVariationSettings = null` throws UnsupportedOperationException there. It now sets a throwaway weight first instead of null. Our S24 FE (API 37.0) never hit it.

**Tested:** unit tests. Emulator: uninstalled Nib (no model, no settings), went through welcome to Home, saw the card, started the download, the percentage went up, no crashes, Nib stayed in Basic mode while it ran. The emulator downloads at only ~0.4 MB/s, so the finish (rename, model loads) is being tested on the S24 FE instead: see the next entry if it found anything.

### 2026-12-20 (5) — Siddharth (with Claude Code)

**Cloud model: Haiku 5.5 first, then five fallbacks.** Brain.kt `CLOUD_FALLBACKS`: Gemma 4 26B → DeepSeek V4 Flash → Nemotron 3.5 Lightning (free) → `openrouter/free`, then the model on the phone.
- Why: the AI Credit service (creditclaim.reskilll.com) resells one shared OpenRouter balance, and it ran dry. Our key still has about $49.98, but every paid model answers 402 ("can only afford N tokens"). Only the free models still work. Only Reskilll can top it up.
- 402 retries the same model at half the tokens, then moves on. No network (`Offline`) skips the cloud and goes straight to the phone model.
- Free models get 2000 tokens and `reasoning: {effort: low}`: at full thinking they took 20–35 s; with thinking off they picked wrong buttons.
- New defaults in Settings.kt: the credit service URL and `anthropic/claude-haiku-5.5`. The key is still typed in Settings, never built in.
- Debug builds log `Cloud tries:` (each model and its error), which model answered (`Model reply: 3 (model)`), and every `Said:` line.

**Memory: Android was killing Nib (LOW_MEMORY) on the S24 FE.** The phone model needs about 2 GB; the phone had about 2.5 GB free.
- In cloud mode the phone model is unloaded right after it answers (`LocalBrain.unload()`): Nib went from 2.3 GB back to about 70 MB.
- It is only loaded if 3 GB is free (`roomForPhoneModel`); otherwise Nib says it couldn't reach the cloud model instead of being killed.

**Other fixes found by stress testing on the phone:**
- 🔊/🔇 mute button on Nib's bubble, next to ✕. The same setting as "Say each step out loud"; muting stops speech at once.
- Plural names fit the plausibility check: "Notifications" and "Sounds and vibration" were being rejected (Plan.kt `singular`).
- One UI switch rows (Wi-Fi on Connections): tapping the name opens the page without flipping the switch. Nib said "You did it!" anyway; it now checks the switch really flipped.
- "camera khol do" counts as Hindi/Hinglish (`khol do`).

**Stress testing: `starter/tools/emu/stress.ps1` + `phone-abuse.csv`** (32 cases: Settings questions, apps, "for me", Hinglish, injections, gibberish, emoji, long text).
- Plays the person: taps where Nib points, swipes up when Nib asks. Fails on a crash, a Nib restart, silence or "Model failed". Reconnects when USB drops.
- On a phone: `powershell -Command "& .\tools\emu\stress.ps1 -Device d -Cases tools\emu\phone-abuse.csv -MaxTaps 2"`. Mute Nib first. The built-in list has factory reset and delete cases: emulator only.

**Tested:** 118 unit tests. Emulator: the fallback chain, an internet-off ask, and memory after the unload. Phone (S24 FE, One UI): 15 of 32 cases, 14 passed. The one failure was the LOW_MEMORY kill, fixed above and rerun clean. Not tested on the phone: the phone-model fallback itself (the free cloud models always answered).

**Durva:** please add your own entry here on every push, the same way.

### 2026-12-20 (4) — Durva (with Claude Code)

**Demo video in the repo:** `demo/nib-demo-phone.mp4` (1:44, male voiceover, new music). A compressed copy of the 75 MB original, which stays off GitHub. Filmed on an emulator with typed questions and a laptop model. Frames and loudness checked. The website's YouTube link was added before this cut was finished, so it likely shows the first one: upload this one and update the link.

### 2026-12-20 (3) — Durva (with Claude Code)

**Website: demo video.** `website/index.html`: a "Watch the demo" button (https://youtu.be/PCO4dHSnhf0) at the top and in the closing section. Checked in the browser at desktop width: both links present, no overflow.

### 2026-12-20 (2) — Durva (with Claude Code)

**Three bugs found while filming the demo.** Tested on an API 36 emulator with the laptop model; not on a phone.
- A late screen-change event counted as a tap, so Nib skipped a step and circled the wrong thing. It now only counts if the circled name has gone from the screen.
- "Do it for me" couldn't tap a row that moved while its page slid in, or a switch row that refuses clicks. It now falls back to the only item of that name, then the switch inside the row.
- The guide and setup copy no longer say Nib never taps.
- Still open: on a slow device Nib can read a page mid-slide. Filmed with animations off.

### 2026-12-20 — Durva (with Claude Code)

**"Do it for me", Hindi/Hinglish, and fixes.** Tested on the Xiaomi Pad 6 with typed questions and the laptop model; not on the S24 FE or the emulator.
- ⚠️ **Nib can now tap, if asked** (`DoIt.kt`). Button under the circle, or "do it" / "… for me" / "… kar do". Before each tap it re-reads the live button. It never taps send, pay, delete, install, allow, call, share, clear, OK, Yes, Continue and the like, a dialog button, a switch you didn't name, anything on a code/PIN screen or bank app, buttons in scripts it can't read, or a pick unrelated to the request. The website, deck and PRD still say Nib never taps: update them.
- **No unproven "You did it!":** when only the model says done, Nib asks "Did it work?".
- **Scam stop:** reads code-box hints, checks still pages, "Continue" lasts one visit, "This is my real bank" explains it needs a fingerprint. Tablet: the demo bank is stopped without touching the code box (the other three not tried by hand).
- **Camera can send the photo** to a vision model (Settings, off by default). Not tested: `smollm3` can't see, so it falls back to words.
- **Hindi/Hinglish** (`Hindi.kt`, `values-hi`): a small word list, plus a toggle for Hindi listening, lines and voice. Voice not tried.
- **Home on tablets:** the first tiles stretched over the whole screen and hid Memory, How Nib works and the demos. Fixed.
- **20 tasks on the tablet: 17 pass.** Hotspot and app cache are below the fold (Nib says scroll down); "connect to wifi" logged nothing in the last run and passed in earlier ones.
- **If every model question fails**, check `ollama serve` is running as well as `adb reverse`.
- 114+ unit tests pass.

### 2026-12-19 (6) — Durva (with Claude Code)

**Proper app navigation, a Camera tab that gives tutorials, and a cuter Home.** Tested on the Xiaomi Pad 6 (typed and tapped); not on the S24 FE or the emulator.
- **Bottom nav bar** (`Ui.kt`: `Tab`, `navScreen`, `goTab`): Home, Camera, Memory, Settings. Home stays under the other tabs, so Back from any tab lands on Home. Second-level screens (How Nib works, demos, check a page of maths) get a **back arrow** (`backScreen`, `backBar`). On tablets the content stays a 700 dp column.
- **Camera tab** (`Look.kt`, `CameraActivity`): point at something (a pan, a router), optionally type what you need, tap "Look and help". The phone recognises it with ML Kit (image labels and printed text; new dependency `image-labeling`), and only those words go to the model: never the photo. Emails and long numbers are blanked, the printed text is cut to 300 characters and marked as untrusted, and if it mentions a code or PIN the cloud model is skipped (`NibService.tell`). The reply (one "It looks like…" line, then 3 to 6 steps) is shown with links and phone numbers removed (`cleanTutorial`) and a "can be wrong" note. "Ask again" reruns the same photo with a new question. "Check a page of maths" is one tap away, and has its own back arrow now.
- **Brain.tell()** (`Brain.kt`): a longer reply for tutorials. The local model gets 260 tokens (picks still get 4), the cloud 700.
- **Home** (`HomeActivities.kt`): the mascot floats and has soft cheeks and sparkles; "Hi, I'm Nib!"; four tiles (Point at something, Check my maths, Memory, How Nib works). Original colours kept on purpose. Settings moved from a button into the nav bar.
- **Found:** with the laptop model, the camera needs `adb reverse tcp:11434 tcp:11434` active, or "Nib could not get an answer" shows. A dark photo gives sky/space labels and a generic tutorial. Try a real object.
- 99 unit tests pass (new: `lookPrompt`, `cleanTutorial`).

### 2026-12-19 (5) — Siddharth (with Claude Code)

**From two hand tests on the S24 FE ("open Play Store", "enable dark mode"), all re-checked on the phone with `-Device d`.**
- **Done means done** (`Plan.finishesTask`): tapping the app they asked to open ("open Play Store" → Play Store) finishes the run, and so does tapping a Quick panel tile named in the request ("Dark mode"). Before, Nib kept looking inside Play Store and said "none" three times. Tests added.
- **Samsung's app search doesn't report the tap**, so while waiting on the home screen, leaving it for an app counts as tapping what Nib circled (`homeChanged`).
- **Top panel:** taps there were always ignored (the status-bar rule), so Nib never noticed a Quick panel tap. When the last look was the panel (`inShade`), they count. No quick pick there: notification text ("Laptop display washed out") matched "dark mode" through "display" and opened the Claude app. Swiping down in the middle (notifications only) now gets "Swipe down from the top right of the screen" again.
- **The circle waited 5 s:** after two finished runs of a skill, fading help shows words first and draws later, and every unnamed question counts as skill `OTHER`, so after any two runs every circle waited 5 s. `OTHER` now always draws at once; named skills wait 1.5 s instead of 5. Phone: the circle is drawn within 1 s.
- **Haiku is not deterministic:** in one of three Play Store runs it picked a wrong app inside the folder (the plausibility check only covers the first step).
- **Not checked by tapping:** the dark-mode tile finish (it would switch the phone's dark mode).

### 2026-12-19 (4) — Siddharth (with Claude Code)

**Cloud mode with Claude Haiku 5.5, and fixes found on the real phone.** Tested with typed questions on the S24 FE (scripts now take `-Device d`), because the emulator can't reproduce One UI's home screen, Samsung's speech recognizer or One UI Settings. If a change touches those, an emulator pass means little: run `tools/emu/ask.ps1` / `follow.ps1 -Device d` on a phone.
- **Cloud replies came back empty** (`Brain.kt`). Models that think first (Haiku 5.5) count thinking against `max_tokens`, so 120 ran out before the answer; content was JSON null, read as the text "null". Now 600, and a null answer counts as a failure. Test added.
- **The hint bubble covered low targets** (`NibService.present`): in the words-first mode the bubble sat at the bottom and swallowed taps on items there. It now always gets the target, so it moves clear of it.
- **Filler words picked buttons** (`Plan.quickPick`): "my phone" opened the Phone app, "navigate my settings" tapped "Navigate up". "phone", "navigate", "device", "app" are now generic words. Test added.
- **Home screen: "can't see it" now says how to get there and carries on by itself.** If the answer isn't on the current home page, Nib says "Swipe up to see all your apps" (bubble placed near the top so it doesn't eat the swipe) or, for brightness / dark mode / wifi / flashlight and the like, "Swipe down from the top right of the screen" (One UI opens the Quick panel from the right; the middle only shows notifications). When the person swipes, Nib looks again without being asked. Each look uses one of the run's steps; it gives up after 30 s with no swipe.
- **Samsung's home screen changes in place**: the app list and page turns send only "content changed", so the circle stayed on the old spot over the wrong app. On the home screen Nib now looks again when most of the visible labels changed (`pageChanged`, tested).
- **Listening:** after a second hold, Samsung's recognizer answered "busy" (error 8) eight times in 2 s. A busy reply now waits 1 s before retrying. Not yet confirmed by voice.
- **Merged with Durva's scroll/back hints:** on the home screen the swipe hint goes first (the home pages count as scrollable, so `whereElse` would say "scroll down"); everywhere else Durva's scroll/back hint runs. Fixed after the merge: "folder" now counts as a general section in `plausible` (like Settings or Apps), and once Nib has said "swipe up" it never says it again in that run: in the app list it circles the Search box, and with no Search box on screen (inside a folder) it says go back and looks again after. Phone: Play Store → swipe up → Google folder → (no Play Store inside) go back → "Tap Search".
- **Phone results:** "where is the Play Store" → page-2 dot, then after opening the app list, the Google folder. "Where is my brightness setting" → swipe-down hint → Quick panel → Settings (the brightness slider isn't offered as a target yet).


**Found the likely cause of "Nib crashes a lot": Android was killing it for memory. Fixed on the emulator only, not yet on the phone (see below).** `Brain.kt`
- **What happened:** on the S24 FE, `adb shell dumpsys activity exit-info com.hush.nib` showed `reason=LOW_MEMORY` 16 s after a model answer. That's no Java crash, so `last-crash.txt` and the crash buffer stay empty. Check exit-info whenever Nib "just disappears".
- **Why:** `"use_mmap" to false` made llama.cpp copy the whole 1.9 GB model into Nib's own memory. On the phone Nib held about 2.5 GB, mostly pushed out to swap, with only 1.6 GB free out of 7.4 GB, so Android killed it first.
- **Fix:** `use_mmap` is now `true`, so the weights stay backed by the file and Android can drop and reload them without killing Nib.
- **Emulator:** Nib's native heap went from 2,266 MB to 361 MB, and the model now shows as 1.86 GB of clean file-backed memory. The wifi flow still finishes, the model still answers, there were no crashes, and 89 tests pass. The model now takes about 12 s to load instead of 4 s.
- **Phone: not fixed.** The S24 FE's chip has int8 matrix instructions, so llama.cpp repacks Q4_K_M weights into its own memory as it loads, and mmap can't share them. Nib still held about 2.2 GB there. The x86 emulator never repacks, so only a real phone shows this. Options: an IQ4_XS model file (not repacked), or cloud mode (no local model loaded).

**The phone found two more things:**
- **Volume-down works on the S24 FE.** Nib receives the hold (`Key 25`) and opens listening.
- **One UI calls the wifi menu "Connections"** with no text under it, so the screen check missed it and the model answered instead: correct, in 5 s. "connections" now counts as a wifi word, and there's a test for it.

### 2026-12-19 (3) — Durva (with Claude Code)

**Website: our names in the footer.** `website/index.html`, `website/style.css`: "Made by Durva Sharma and Siddharth Kumar" now sits above the fine print at the end of the page. Checked in the browser at desktop width: one line, no overflow, no console errors. Also pushed to the separate `sykeriin/nib-website` repo.

### 2026-12-19 (2) — Siddharth (with Claude Code)

**Stage 1 of `docs/PLAN.md`: "Stuck" fast and right.** All of it was proven on the emulator (see "Testing on the emulator").
- **Checks the screen before asking the model** (`quickPick` in `Plan.kt`). If one item on screen clearly matches the question, Nib circles it at once, in about 1 s instead of about 20 s. The scoring: a word they said scores 3 and a similar word 2 ("internet" for "wifi"; the list is `synonyms` in `Brain.kt`), and the first real word, the action ("send"), counts double. A word in the small text under an item counts 1. A tie goes to the model. The text under items is only used for matching and is never put in a prompt.
- **The model now replies with just a number** (local model only; the cloud model still gets JSON). `askPrompt(numberOnly = true)` + `parsePick`: `0` means done, and anything else that isn't on the list draws nothing. Items already tapped this run are no longer offered, because the model kept going round in circles.
- **Fixed: the circle drew as a short line.** `InkView.kt`: Android reduces a single arc's sweep mod 360, so the 375° arc drew only 15°. It's now two arcs, kept on screen.
- **Fixed: Nib couldn't see the "Use Wi‑Fi" switch.** `nib_service.xml` now declares `android:isAccessibilityTool="true"`. From Android 14, apps can hide "sensitive" controls from accessibility services that aren't tools, and Settings hides that switch. ⚠️ Google Play checks this claim: only apps whose main job is helping people use their phone may make it. That fits Nib, but keep it in mind for any store listing.
- **Done when the named switch flips** (`finishesTask`). Tapping a switch whose name contains a word from the question ("Use Wi‑Fi" for "turn on wifi") ends the run. There is no extra model call.
- **Step checks:** taps on Nib's own bubble or the status bar no longer count as doing the step (audit #6). A late model reply for an older step is ignored (`stepToken`).
- **Debug builds also log** `Quick pick:`, `Target: x,y`, `Finished` and key events, so the scripts can follow along.
- The screen check runs after the "does this screen show a code or PIN" check, so a run that saw one still never goes to the cloud.

**Emulator results:**
- "How do I turn on wifi", starting with wifi off: Network & internet → Internet → Use Wi‑Fi → "You did it!". Three steps, about 1 s each, no model call, and wifi really is on.
- "How do I send this photo to my son" in Google Photos: the first step (Share) is circled correctly in 0.6 s.
  - After that, the model picked Quick Share in 28 s and then wrongly said "done" (`0`) on Quick Share's setup screen. Google Messages is installed on the emulator, but it wasn't in the share sheet's first row, and Nib can't scroll to find it.
  - So the send-photo flow is **not** passing past step 1.
- Soak (`soak.ps1`, final build): 10 runs alternating wifi and send-photo step 1, 10 right. No crashes, and Nib's process never restarted. An earlier build also passed 20 out of 20.
- 88 unit tests pass.

**Still open:**
- **When the model says "done", nothing checks it.** A wrong `0` shows "You did it!" before the task is done. The switch rule above covers switches only.
- The model is weak at choosing: it answered "4" when "Internet" was the right item. Steps the screen check handles never reach it.
- Nib can't scroll, so an item below the fold (Messages in the share sheet) is never offered.
- **Volume-down can't be tested on the emulator.** `adb shell input keyevent` reaches Android but skips accessibility key filters, and the emulator console's `event send EV_KEY:KEY_VOLUMEDOWN` never arrives. Debug builds now log every key Nib receives (`Key <code> action=…`), so on the phone `adb logcat -s Nib:D` shows whether the hold reaches Nib.
- The phone still has an old build.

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
