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
3. Update the landing page so its numbers match what we measured (today it says Gemma 4 on GPU, about 1.2 s; the app runs SmolLM3 on CPU).

**Done when:** the website numbers come from our own emulator and phone runs.

## Stage 7: Point at anything (stretch)

1. Unlabeled screens: screenshot + a small vision model to pick a spot, used only when the accessibility tree has nothing.
2. Camera: ink stays on the object as the phone moves (medicine dose, guitar chord, AC remote).
3. Optional live prices (sends only the product name and model, as the page promises).

**Done when:** one camera example works end to end on the emulator's virtual scene.

---

## Decisions for us

- **Model:** keep SmolLM3 (llama.cpp, CPU, works today), or go back to Gemma 4 on GPU as the website says? Stage 1's fast path and number-only replies make this matter much less, so decide in Stage 6 with real phone numbers.
- **Phone:** the website says "built for iQOO"; our test phone is a Galaxy S24 FE. Fine for testing. Say "Android 11+" on the site unless we test on an iQOO.
