# Nib build plan

Written 2026-12-19. Stages are in order of importance: finish Stage 1 before starting Stage 2, and so on. If we run out of time, whatever is done is still a working demo.

Every stage ends with **"Done when"**: what must work end to end on the S24 FE emulator (see [AGENTS.md](../AGENTS.md)) before anyone tries it on a phone.

---

## What we take from opensky

[opensky](https://github.com/saadkamal/opensky) is an open-source desktop agent (Electron) that points at, clicks and types into any app by voice. It is the closest thing to Nib that already works well. These are the ideas worth copying, and what each one becomes on Android:

| opensky does | Why it works | Nib version |
|---|---|---|
| **Checks the screen locally first.** "Point to the Search button" matches the accessibility label of a control and points with **no model call** (~270 ms). | The model is the slowest and least reliable part. Most requests name something already on screen. | **Fast path:** match the question against on-screen labels *and their descriptions* (e.g. "Mobile, Wi-Fi, hotspot") before asking SmolLM. One clear match means we circle it at once. |
| **Holds a small local model to a strict output shape** (JSON schema) so it can only answer or pick valid steps. | Small models drift. A fixed shape removes parsing failures. | Our llama.cpp library ignores `grammar`, so: **the model replies with only a number** (the landing page already says "The AI only picks a number"). Nib writes "Tap 'X'" itself. 1–2 tokens instead of ~25, so faster and nothing to mis-parse. |
| **Checks a visible effect after each action** and never assumes it worked. Its own overlay and animations elsewhere don't count. | "Assumed success" causes loops and wrong next steps. | **Step check:** a step counts as done only when the person's tap hit the target, or the app's own screen changed. Never Nib's windows or the status bar (half done on 2026-12-18). |
| **A model can never approve an action.** Paying, sending and deleting always need a person; unknown targets get the same review as risky ones. | Safety rules live in code, not in the prompt. | Red ink stays **rules-only** (Guard.kt). The model is never asked whether a page is safe. Fingerprint, or a fallback, before going on. |
| **Saved workflows** replay a known sequence with no model. | Repeats are fast and the same every time. | **Remembered paths:** when a guided task succeeds, save its taps (app + skill + labels). Next time, replay it with no model, and draw less as the person improves. That is our "helps less over time". |
| **"Show numbers"** puts a badge on every control so you can pick one yourself. | Works when the AI can't tell. | When Nib is unsure: "Which one? Say the number", with small numbers drawn on the candidates. |
| **Local vision model fallback** (Qwen3-VL 2B) when a control has no readable label. | Some apps draw icons with no names. | Later stage: screenshot + small vision model only for unlabeled screens and camera ("point at anything"). |
| **Headless runner with fake drivers, smoke tests and published latency numbers.** | Every change is checked the same way; claims are measured. | **Emulator scenario scripts** in the repo: ask a typed question, expect a target, time it. Fixture tests built from real screen dumps. Website numbers come from these runs. |
| **PRODUCT.md with named rules** (e.g. "ASK-3") kept true in the same change. | Two people can't silently break each other's rules. | A short rules list in AGENTS.md (e.g. "INK-1: never point at the wrong thing"), updated with each change. |

What we skip from opensky: cloud providers and keys, live screen streaming, typing and clicking for the person (Nib never taps for you), workflows edited by hand.

---

## Stage 1: "Stuck" works fast and right (the headline demo)

The first thing anyone sees: Mom asks "how do I send this photo?" and Nib circles each button until it's sent.

1. **Scenario scripts in the repo** (`starter/tools/emu/`): build, install, push the model, ask a typed question, wait for the reply, screenshot, check the log for crashes, report the time to first stroke. These are today's scratch scripts, cleaned up. Every later stage uses them.
2. **Fix the ink:** the "circle" draws as a short line above the target (seen on the emulator). Find out why in `InkView` and make it draw around the target.
3. **Fast path (no model):** score each on-screen item against the question using its label, description and nearby text. One clear winner means circle it right away. Use the model only when there is a tie or no match.
4. **Number-only replies:** the prompt asks for one number (or 0 for "not here" / "done"). `n_predict` drops to about 4. Nib builds the spoken line from the label. Keep `parsePlan` for the cloud model.
5. **Step check:** count a step only when the tap is inside the target or the app's screen changes. Ignore Nib's own windows and System UI (already done), and the "Show me" tap (audit #6). A stale reply must not land on a new question (audit #3).
6. **Volume-down hold:** check it on the emulator with the real key path. If it can't work there, document how to test it on the phone and keep the floating "?" as a backup.

**Done when:** on the emulator, "send this photo" in the Photos/Gallery app and "turn on wifi" in Settings each finish every step with the right circle. The first stroke appears in under 2 s on the fast path. No crashes over 20 runs. Times are logged by the script.

## Stage 2: Red ink stops a scam every time (rules only)

High impact, no model needed, and most fixes are small.

1. Check the page when it **opens**, not only when its content changes (audit #7), and run the check off the main thread.
2. "Hold 5 seconds to continue" only covers **that visit** to the page (audit #1).
3. "This is my real bank" works on phones with no fingerprint (fall back to the device PIN, or a longer hold) (audit #10).
4. The family alert sends **one** SMS per incident (audit #11).

**Done when:** on the emulator, the fake bank demo shows the red panel within 300 ms of opening, every time. After "continue", reopening the page warns again. A phone without a fingerprint can still say "real bank". 10 runs in a row.

## Stage 3: "Check before you pay" on the SSD demo

1. A typed "is this a good price?" on the demo listing gives the right verdict from `prices.json` (brand, model and size must match; delivery added; card offers you don't have dropped).
2. Count delivery on both sides of the comparison (audit #12).
3. Nib never buys. No buy button, no auto-tap.

**Done when:** on the emulator, the SSD demo gives "same one, ₹10K at another store", and a different size gives "not sure". Each answer takes under 1 s (no model).

## Stage 4: Remembers and helps less (opensky's workflows, Nib style)

1. When a guided task finishes, save the path (app, skill, tapped labels) in Memory, in plain sentences the person can read and delete.
2. Next time, replay the saved path with no model; fall back to the model if a label is missing.
3. Help fades for **that** task only (audit #8): draw, then hint, then words only. Scam checks never fade.
4. One `MemoryStore` for the whole app, so deleted memories stay deleted (audit #2).

**Done when:** on the emulator, the second "send this photo" uses no model calls (the log shows replay), the third gives a hint first, and deleting the memory brings full help back.

## Stage 5: Paper mode finds the slip

1. Reset the retry count for each new page (audit #14).
2. Feed sample maths pages to the emulator camera (virtual scene or an injected image) and check the first wrong line gets circled.
3. "The AI never does the sums": `MathCheck` only. Keep the existing tests and add one per demo page.

**Done when:** on the emulator, each sample page circles the right line (or says "all correct"), over 3 pages × 3 runs.

## Stage 6: Faster model and honest numbers

1. Measure the model on the real phone with the Stage 1 scripts: load time, time to first stroke and memory use.
2. If it's too slow, try in order: a smaller model, GPU (Gemma 4 via LiteRT-LM, which the landing page describes), then NPU.
3. Update the landing page so its numbers match what we measured (today it says Gemma 4 on GPU, about 1.2 s; the app now runs Gemma 4 E2B, but its speed on a real phone is not measured yet).

**Done when:** the website numbers come from our own emulator and phone runs.

## Stage 7: Point at anything (stretch)

1. Unlabeled screens: screenshot + a small vision model to pick a spot, used only when the accessibility tree has nothing.
2. Camera: ink stays on the object as the phone moves (medicine dose, guitar chord, AC remote).
3. Optional live prices (sends only the product name and model, as the page promises).

**Done when:** one camera example works end to end on the emulator's virtual scene.

---

## What the phone AI must be able to do by looking at the screen

Added 2026-12-24. "Looking" means reading the button names and words on the screen, as Nib does today. It doesn't see a picture.

| Ability | Today |
|---|---|
| Pick the one button that fits the request | Built |
| Say when the task is finished (Nib then asks the person) | Built |
| Say when nothing on the screen fits | Built |
| Know which phone setting someone means, however they say it | **Built** (27 Dec 2026, `SettingsGuide.kt`), below |
| **Proactive help:** notice by itself that the person may need help, and offer it before they ask | **Built** (27 Dec 2026, `Notice.kt`, `Stuck.kt`): five kinds of moment, below |

Rules for proactive help:

1. **It offers, it doesn't act.** One silent line at the top with one button. It goes away by itself, and nothing happens until they tap. HelpMe [1] did it this way.
2. **Never the online AI.** A screen nobody asked about is judged by the phone's own model, or in debug builds by a PC on the home Wi-Fi (`tools/pc/`). Nib looks away from bank, payment, identity and password apps, and hides code digits before asking the PC.
3. **Plain rules decide when to look, the AI only says yes or no.** Word checks in `assets/notice.json` pick the few screens worth a question. The AI then answers one narrow question in a fixed form, plain code checks the answer, and Nib writes the line itself. One big "should I help?" question gave far more false alarms.
4. **Quiet by default.** The same thing is offered once. 45 s between offers, 5 s for danger and errors. Waving one away silences that kind for 5 minutes, then 10, 20 and so on; danger is never silenced. People in one pilot were annoyed by being told again [3].

### What it notices

| Moment | Example | After the tap |
|---|---|---|
| **Risk** | "Your SIM will be blocked, call this number" | What to do, and a button to call their trusted person if one is set |
| **Access** | A torch app wants the contacts | "Tap Don't allow" |
| **Error** | "You're offline", storage full | Opens the right settings page and circles the switch. Being offline needs no AI |
| **Next step** | "Papa, kal subah 6 baje station" | Sets an alarm if it is within a day, or opens the calendar filled in for them to save |
| **Stuck** | Hopping between Display and Accessibility | "Looking for bigger text? I can show you", then guides them |

**How good it is** (Gemma 4 E4B on a PC, `tools/pc/try_moments.py`): on 24 screens written after the last change to the instructions, all right and no false alarms. On all 286, most of them used for tuning: 284, two false alarms (one of them the phone's own calling app, which Nib skips on a real phone). On a Galaxy S24 FE with the AI on the PC (before the 27 Dec daytime changes): 40 of 40 shown through a stand-in app, and in the last pass over 45 real apps, opened and scrolled, no offers.

**Plans that no longer stand.** The AI often said yes to a plan that had been turned down, so it now also says how the plan stands (refused, cancelled, past, set, asked, agreed) and `Notice.kt` drops the first four. A parcel paid for at the door, with no link and no number, is never called a scam.

**Which model:** E4B on phones with 12 GB of memory or more (iQOO 16), E2B on the rest. On the first 58 screens E4B got 56, E2B 50 and Qwen3.5-4B 48.

**Bigger models, tried 27 Dec 2026** (on a PC, before the changes above):

| | E4B | Gemma 4 12B | Qwen3.5-9B |
|---|---|---|---|
| Download | 3.5 GB | 6.9 GB | 6.0 GB |
| 40 harder screens | 35 | 34 of the 36 it answered | 34 |
| Right button (75) | 72 | 74 | 66 |
| Seconds a screen question | 1.7 | 4.0 | 1.3 |

The 12B is a little better but twice the size and slower, needs about 7.5 GB for itself (so only a 16 GB phone), and on Windows it gives broken replies to some questions (LiteRT-LM issue 4083). Worth trying on a real 16 GB iQOO 16, not before. Qwen3.5-9B is no better.

**Speed-up:** the engine lets Gemma's small helper guess the next words and Gemma check them (`SpeculativeDecodingMode.ADAPTIVE` in `Brain.kt`). Same answers, about 15% sooner on the PC and in the emulator. Google measured about twice the writing speed on a Galaxy S26 Ultra's graphics chip; we have not measured it on a phone.

**Not tested:** E4B running on a phone, any speed on the iQOO 16, real people. **Known gaps:** inbox and chat lists are ignored on purpose, for scams and dates; a chat whose date line has scrolled away can make an old "tomorrow" look new; only English, Hindi and Hinglish are in the word checks; some apps draw text Nib can't read.

### Settings questions

The AI never plans a route. It picks one of 56 settings, or one of eleven everyday things, by number. The route is a list in the app: Android's own page names, plus what Samsung, plain Android and iQOO call each step. "None" is the answer a small model gives worst, so the everyday things have numbers of their own.

| Emulator, Gemma 4 E4B on a PC | Right |
|---|---|
| 20 settings questions from the home screen, before | 6 |
| The same 20 now | 20 |
| All 119 settings questions from the home screen now (all seen by now) | 119 |
| **Never seen, first try:** the AI names the right setting | 203 of 218 |
| **Never seen, first try:** the person ends up in the right place | 58 of 65 |
| Asked inside another app | 32 of 32 |
| Asked inside Settings | 51 of 52 |
| App questions ("wake me up at 5"), before | 2 of 7 |
| App questions now | 30 of 33 |

"Never seen" is four batches, each scored once and then used to fix what it showed (`tools/pc/settings_questions.tsv`, `tools/emu/settings.tsv`).

When the PC and the online model are both out, the phone's own AI answers, on most phones the small Gemma E2B. One idea per line in that list, and setting names in the words people use, took it from 24 to 26 of 32 never-seen questions and cost E4B nothing. Over all 330 questions, all seen by now: E4B 326, E2B 302. With E2B alone on the emulator, the same 20 questions still all end in the right place, at 12 s each. With no AI at all, only the plainest wording works: 23 of 181.

"Reset the phone" is the one page an AI's guess can't open: their own words must say it too. E2B had sent "take my old account off this phone" there.

The misses are nearly all vague wording ("the phone thinks I am in another country"). That is why Nib names the page before it opens it.

### Signs that someone is stuck

From studies, mostly small ones (sources below). Signs 1 and 2 are built and work on the emulator. For the rest, "Can Nib see it" comes from reading the code.

| Sign | What was seen | Can Nib see it? |
|---|---|---|
| **1. Hopping between pages, fast** | The last 6 pages each held for under 6 s, with at least one page repeated. In a test with 9 people and one iPhone app, this caught 73% of the problems, and 61% of its alarms were right [2] | **Built.** Pages are compared by the words on them, kept only as numbers in memory. The home screen doesn't count as the repeated page: opening four apps in a row set it off |
| **2. Scrolling the same list up and down** | 3 of 15 people scrolled past the item they wanted several times without noticing it [4]. Others kept scrolling in the wrong tab [3] | **Built.** 3 changes of direction within 20 s, each at least a quarter of the screen. Those numbers are our guess. Works in Settings and in web pages inside apps; Chrome itself is untested and may not report distances |
| **3. Doing the same thing again** | Tap, wait a few seconds, tap again, then tap very fast [3]. One person kept long-pressing the same wrong item and cancelling [4] | Partly. Only taps on something the app reports as a button. Long presses need one more event type in `nib_service.xml`. A tap that misses is invisible |
| **4. Closing an app and reopening it** | Within 3 s [1]. It did not come up again in the same team's 9-person test | Yes, but weak on its own |
| **5. Staring** | No touch for 10 s [1] | Partly. Reading and watching look the same, so only count it straight after one of the signs above |
| **6. Trying familiar but wrong places** | One person looked in WeChat, Messages and Phone for the memo app, then gave up [4] | Only when Nib knows what they want, so after a question |

What the signs miss: many stuck people do **less**, not more. They stop, stick to buttons they know, or give up the feature, because they fear breaking the phone or bothering family [4]. So the offer has to work without them asking, and the ask button has to be visible.

Not built: sign 5 as a back-up straight after signs 1 and 2. Known false alarm: checking several chats or list items quickly looks the same as being lost.

Sources: [1] [HelpMe, LMU Munich 2017](http://www.medien.ifi.lmu.de/pubdb/publications/pub/duerr2017olderadults/duerr2017olderadults.pdf) (5 then 9 people; also built on Android's accessibility service). [2] [Bader and Pagano 2013](https://teamscale.com/hubfs/26978363/Publications/2013-towards-automated-detection-of-mobile-usability-issues.pdf). [3] [Synapse 2022](https://arxiv.org/abs/2209.09596) (18 people aged 60+; 4 in the pilot). [4] [Hu et al., "I do not dare to try and ask"](https://xrim.hkust.edu.hk/static/publications/daretotry/I_do_not_dare_to_try_and_ask_IJHCI_.pdf) (16 people aged 60 to 81 in Beijing, 15 of them in the phone tasks).

It can be switched off in Nib's Settings. The setup page and [1-PRD.md](1-PRD.md) now say Nib also looks for signs of being stuck.

---

## Decisions for us

- **Model (25 Dec 2026):** Gemma 4 E2B on Google's LiteRT-LM, on the graphics chip with the processor as back-up. On 75 Nib questions run on a PC it picked the right button 67 times, SmolLM3 49. Not yet measured on a real phone. The newest Snapdragon has no ready-made NPU version, so the NPU is not used.
- **Phone:** the website says "built for iQOO"; our test phone is a Galaxy S24 FE. Fine for testing. Say "Android 11+" on the site unless we test on an iQOO.
