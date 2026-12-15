# Nib: design doc

How Nib looks, sounds and behaves. The requirement numbers (S1, G3 and so on) come from the [PRD](1-PRD.md).

![Eight key screens](screens.png)

## The idea behind the design

Think of a friend leaning over with a pen. They don't grab your phone or give a speech. They circle one thing, wait, and nod when you've done it.

1. **One thing at a time.** One circle, one short sentence. Never two steps at once.
2. **Draw on the real thing.** Ink goes on the button, the paper or the price, not on a copy in a chat.
3. **Blue helps, red stops.** Red is only for danger, so it always means something.
4. **Get out of the way.** Ink disappears the moment you act.
5. **Plain words.** If Mom wouldn't say it, Nib doesn't either.

## The character

Nib is a small ink drop with two eyes. It sits beside the bubble and never covers the target.

| State | Look | Movement |
|---|---|---|
| Listening | Blue | Gently grows and shrinks with your voice |
| Thinking | Blue, eyes up | Slow bob, only if it takes more than half a second |
| Drawing | Blue | Moves with the stroke |
| Waiting for you | Blue, eyes on the target | Still |
| You did it | Green | One small hop |
| Danger | Red, eyes wide | Still. It doesn't bounce or joke |
| Not sure | Grey | Still |

## How it looks

### Colour

| Name | Hex | Used for | Text on top |
|---|---|---|---|
| Ink blue | `#3D5AFE` | Circles, arrows, main buttons | White (5.1:1) |
| Danger red | `#E5383B` | Scam stop only | White, bold, 24 sp or larger (4.2:1) |
| Done green | `#12B886` | Ticks, "Call Leo first" | Near-black (7.1:1) |
| Sun yellow | `#FFC53D` | Diagrams only | Near-black (11.5:1) |
| Near-black | `#14161C` | Text, "not sure" bubble | White (18.1:1) |
| Grey text | `#5E6778` | Secondary text on white | (5.7:1) |
| Pale grey | `#EEF1F6` | Cards | Near-black |
| Pale blue | `#B9C4FF` | Borders, placeholders | Near-black |

The deck puts white text on green. **Don't copy that into the app:** the contrast is only 2.6:1, which is hard to read for someone Mom's age.

### Type

| Use | Font | Size |
|---|---|---|
| Titles | A serif such as Noto Serif, bold | 26 sp |
| Bubbles and buttons | The phone's own font, bold | 20 sp |
| Everything else | The phone's own font | 18 sp minimum |

Follow the phone's text size setting. At the largest size, let screens scroll instead of cutting text off.

### Ink

| Stroke | Shape | Line | Time to draw |
|---|---|---|---|
| Circle | Slightly more than a full loop, 10 dp outside the target, ends not quite meeting | 5 dp blue | 450 ms |
| Arrow | A curve with a small head | 5 dp blue | 450 ms |
| Strike | One rising slash through the code boxes | 10 dp red | 200 ms |
| Tick | One flick | 5 dp green | 250 ms |

- Ink on a busy background gets a thin white outline so it stays visible.
- If the phone is set to remove animations, ink appears at once.

### Touch and feel

- Buttons are at least 56 dp tall, and "Call Leo first" is 72 dp.
- The step landing: no buzz. Getting it right: one light tick. Danger: one strong long buzz.

## How it flows

### Turning it on

1. One line on what Nib does, and a 10-second example.
2. What it reads, what it never does, and how to turn it off (screen 1).
3. Open Android's accessibility settings, with a picture of the switch to look for.
4. Ask for the microphone the first time someone holds the key, not before.
5. Optional: "Who should I call if something looks wrong?" Then, as a separate choice: "Also text Leo when I pause something?" It's off unless switched on.

### Stuck on a screen (screen 2)

Hold the key → the drop appears and listens → your words show as text → circle and bubble → you tap → ink clears → next step → "You did it!"

| If this happens | Nib does this |
|---|---|
| They tap something else | Clears the ink, looks again at the new screen |
| The screen scrolls | Clears the ink and redraws when it stops. Ink must never point at the wrong thing |
| Nothing happens for 20 seconds | Says the step once more, then stays quiet |
| It can't find the button | Screen 8: says so, and suggests one thing to try |
| Six steps and still not done | "I'm going in circles. Want to ask Leo?" |
| A password box is showing | Never reads it, never fills it |

### Stuck on paper (screens 3 and 4)

Take a photo → it freezes → "Did I read this right?" → fix any line → the slip is circled → hint → fix it on paper → take another photo → tick.

- The hint is a question about the circled line. It never includes the fix.
- If they're still stuck after two tries, offer a smaller worked example with different numbers.
- If it isn't a sum Nib can check: "I can't check this kind yet."

### Deciding (screen 5)

Hold the key on a product and ask "Is this a good price?" → the price is circled → the card slides up.

| What Nib found | Title |
|---|---|
| Same product, cheaper, decent seller | "Same one, 10K elsewhere" |
| Same product, cheaper, weak seller | "Cheaper, but I'd be careful" and the reason |
| This is the best price it has | "This looks like a fair price" |
| Not sure it matches | "Not sure it's the same one" |
| No saved prices | "I don't have prices for this" |

"Keep this one" looks normal, with no guilt-trip wording. It's their money.

### In danger (screen 6)

The page appears → red strike and buzz → the reason → three choices.

1. **Call Leo first** is biggest and on top.
2. **Leave this page** goes to the home screen.
3. **Continue with fingerprint** is plain text at the bottom. With no fingerprint set up, it becomes "Hold for 5 seconds to continue".

- **Give the reason, not a score.** "This page asks for a code, and it's rushing you."
- If she continues, don't ask again on that page.
- If the page is fine, "This is my real bank" is in the ⋮ menu. It asks for her fingerprint and saves the site.
- If she hasn't set up Leo, the top button becomes "Call someone you trust".

**What Leo gets:**
- When Nib pauses: "Nib paused a code request on Mom's phone. You may want to call."
- Only if she leaves the page: "She left the page."

Don't send "She's safe". Nib can't know that.

### Memory (screen 7)

Plain sentences, newest first. Tap a line to edit or delete it. "Delete everything" asks once.

How much Nib helps with something you've done before:

| Guided goes finished | What Nib does when asked |
|---|---|
| 0 or 1 | Draws straight away |
| 2 to 4 | Gives the hint in words, then draws after 5 seconds if there's no tap |
| 5 or more | Words only, with a "Show me" button |

Saying "Show me" always brings the ink back. Scam checks never fade.

## How Nib talks

| Do | Don't |
|---|---|
| "Tap the arrow at the bottom" | "Navigate to the share icon" |
| "I can't see it on this screen." | "An error occurred" |
| "You found it yourself." | "Amazing job, superstar!!" |
| "This page asks for a code, and it's rushing you." | "97% scam probability" |
| "I haven't seen a problem" if asked directly | "This page is safe" |
| "Not sure it's the same one." | Guessing |

- 10 words or fewer per step.
- Describe things by shape and place as well as name: "the arrow at the bottom".
- No jokes in red ink moments.

## Making it work for everyone

- **Never rely on colour alone.** Red ink also has the word "Stop", a different shape and a buzz.
- Every step is both shown and spoken. Voice can be switched off.
- Everything can be done with one thumb, so actions sit at the bottom.
- With a screen reader on, Nib reads the step and moves focus to the target instead of drawing.
- Keep all text in one file from day one so it can be translated, and check that bubbles still fit with text 40% longer.
