# Nib: product requirements

Team Hush · iQOO Builders Cup · Open Innovation

## In one line

**Nib is the version of you that already figured it out.** It's an AI pen for your phone. It draws the next step when you're stuck, circles the price when you're deciding, and uses red ink when you're in danger.

## The problem

People get stuck at the exact spot where nobody can see what they see.

- **Mom** can't find the share button. Over the phone, "tap the little arrow" doesn't help.
- **A kid** gets a wall of text from an AI, when a circle around the mistake would do.
- **You** are about to pay 14K for something that costs 10K elsewhere.
- **Mom again** gets a message from her "bank" asking for a code, with a 30-minute deadline.

Chat assistants answer in words. These moments need someone to point.

Evidence, with sources on the deck's slides: 90% of adults aged 60+ own a smartphone, and about 70% of older adults say they need help with a new device. People aged 60+ lost $7.7B to scams in 2025 (FBI figures). 62% of shoppers in one survey have regretted an impulse buy.

## Who it's for

| Person | What they need | What makes them quit |
|---|---|---|
| **Mom, 67.** The main user | To do it herself, without feeling slow | Small text, jargon, anything that takes over her phone |
| **Leo, her son.** Sets it up | To know she's okay without watching her screen | Feeling like he's spying, or constant alerts |
| **The kid, 12** | To find the mistake without being told the answer | Being lectured |
| **You, the buyer** | A quick second opinion before paying | Nagging, or a wrong price |

## Rules Nib never breaks

1. **It points, you tap.** Nib never buys, sends, pays or types for you.
2. **It says when it doesn't know.** No circle is better than a wrong circle.
3. **It never calls a page safe.** It only says when something looks wrong.
4. **Your screen, pages and voice stay on the phone.**
5. **You can read, fix or delete anything it remembers.**
6. **It helps less as you get better.** Needing Nib less is the goal.

## What it must do

**Must** = the prototype fails without it. **Should** = build it if the musts work. **Later** = the pitch only.

### Asking

| ID | Requirement | Priority | It's done when |
|---|---|---|---|
| A1 | Hold volume-down to ask, from any app | Must | Holding for 0.4 s starts listening, and a short press still lowers the volume |
| A2 | Ask by voice, turned into text on the phone | Must | A spoken question shows as text, in flight mode |
| A3 | Floating button as another way to ask | Should | Works on phones where the volume key doesn't |
| A4 | Nib says each step aloud as well as showing it | Should | The voice and the bubble use the same words |

### Stuck on a screen

| ID | Requirement | Priority | It's done when |
|---|---|---|---|
| S1 | Circle the one thing to tap next | Must | The circle is on a real button, never on empty space |
| S2 | Show a short instruction beside it | Must | 10 words or fewer, and it doesn't cover the target |
| S3 | Wait for the tap, then show the next step | Must | Mom gets from the gallery to a sent photo with no other help |
| S4 | Stop at any time | Must | Pressing volume-down or the ✕ clears all ink |
| S5 | Say so when it can't find the right button | Must | Shows "I can't see it on this screen" and draws nothing |
| S6 | Do the taps itself after a fingerprint | Later | See open question 3 |

### Stuck on paper

| ID | Requirement | Priority | It's done when |
|---|---|---|---|
| P1 | Photograph a page and draw on the photo | Must | Ink lines up with the handwriting |
| P2 | Show what Nib read and let you fix it | Must | Any line can be corrected before checking |
| P3 | Find the first wrong line in a one-unknown equation | Must | `3(x − 2) = 12`, then `3x − 2 = 12`: the second line gets circled |
| P4 | Give a hint, never the answer | Must | The hint doesn't contain the corrected line or the value of x |
| P5 | Check the new attempt | Must | A fixed page gets a green tick |
| P6 | Draw a simple diagram, such as the moon's phases | Should | Built from a ready-made template, with one question to answer |
| P7 | Ink follows the paper as the phone moves | Later | |
| P8 | Guitar chords, medicine boxes, AC remote, labels | Later | |

### Deciding

| ID | Requirement | Priority | It's done when |
|---|---|---|---|
| D1 | Read the product, size and price on screen | Must | Correct on every saved demo listing |
| D2 | Compare only the exact same product | Must | A different size or model gives "Not sure it's the same one" |
| D3 | Compare the full price: delivery and offers you can use | Must | The sum is shown, not only the total |
| D4 | Say how the seller looks | Must | Shows rating, returns and warranty, not only a verdict |
| D5 | Say which prices are saved and from what date | Must | The date is visible on the card |
| D6 | Live prices | Later | |

### In danger

| ID | Requirement | Priority | It's done when |
|---|---|---|---|
| G1 | Spot a page asking for a code when something else is also wrong | Must | The demo page is struck out, and a normal login page isn't |
| G2 | Red strike, strong buzz and a short reason | Must | Text reads "Stop. Your bank will never ask for this code." |
| G3 | "Call Leo first" is the biggest button | Must | One tap opens the dialler with Leo's number |
| G4 | Continuing needs a fingerprint | Must | Holding a button for 5 seconds works if no fingerprint is set up |
| G5 | Leaving is always possible | Must | Back and Home always work |
| G6 | Text Leo, if Mom agreed during setup | Should | The text holds no page content, code or bank name |
| G7 | Spot screen-sharing apps, and payments right after a call | Later | |

### Memory

| ID | Requirement | Priority | It's done when |
|---|---|---|---|
| M1 | Save what happened as plain sentences | Must | "You sent a photo to Leo" and not a log entry |
| M2 | Read, edit or delete any line, or all of it | Must | Deleted lines never affect Nib again |
| M3 | Help less with things you've learned | Must | After two guided goes, Nib gives a hint before it draws |
| M4 | Set one goal and show progress towards it | Should | "Four skipped. That's 9K towards your trip." |

## How well it must work

These are targets. **None has been measured yet.**

| What | Target |
|---|---|
| End of question to first stroke | under 1.5 s |
| Scam page shown to red ink | under 300 ms |
| Battery while idle | under 1% an hour |
| Circles on the right button, across the test set | 9 of 10 |
| Normal pages wrongly struck out, across the test set | 0 |
| Pages, screens or voice recordings sent to a server | 0 |

## The prototype's four demos

1. **Mom's photo:** gallery to sent, three circles, all her own taps.
2. **The maths page:** the slip gets circled on real paper, then the kid fixes it and gets a tick.
3. **The SSD:** 14K gets circled, and the same one is 10K elsewhere.
4. **The fake bank:** red ink, "Call Leo first", and Leo's text.

## Not building

- A chat window
- A general assistant that answers anything
- Buying, paying or sending for someone
- Live scanning of everything on screen. Nib reads the screen when asked, for the scam check, and to notice moments to offer help (docs/PLAN.md). What it notices by itself never goes to the cloud
- An iPhone version, because it doesn't let one app draw over others this way
- Accounts, logins or a server

## How we'll know it works

| Question | What we'd watch |
|---|---|
| Does it help? | People who finish the task without asking another person |
| Do they learn it? | People who do it again later with less ink |
| Is it trusted? | People who keep Nib switched on after a week |
| Does red ink help? | People who leave or call, compared with those who continue |

## Risks

| Risk | What we do about it |
|---|---|
| Circling the wrong button | The AI can only pick from buttons the phone found |
| Missing a scam | Never say a page is safe, and say plainly that Nib can miss things |
| Crying wolf | Needs two warning signs, and stays quiet on saved sites |
| The permission looks scary | Explain what Nib reads, what it never does, and how to turn it off, before asking |
| Alerts feel like spying | Mom chooses to switch them on, sees every text, and can stop them |
| Wrong price | Match the exact model, show the sum, or say "not sure" |

## Open questions

1. **Can we use code prepared before the Cup starts?** Ask the organisers. The rules say work must be built during the Cup.
2. **Will iQOO lend a phone?** The Samsung we have is too old (details in the technical design).
3. **Does Google Play allow this?** Play limits apps that use the accessibility permission, especially ones that act on their own, and apps that send texts. The prototype is installed directly, so it isn't blocked. Read both policies before promising a Play Store release, or the "taps it through for her" line on slide 5.
