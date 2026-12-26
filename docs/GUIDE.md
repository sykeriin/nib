# How Nib runs on your phone

Nothing here has been tried on a real phone yet. It describes what the code is built to do.

## Set up once

1. Use a phone with Android 11 or newer and a 64-bit ARM chip. 8 GB of memory is a safe guess.
2. Install the app:

   ```powershell
   adb install -r starter\app\build\outputs\apk\debug\app-debug.apk
   ```

3. Download `gemma-4-E2B-it.litertlm` (about 2.5 GB) from [litert-community/gemma-4-E2B-it-litert-lm](https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm), then copy it over:

   ```powershell
   adb push gemma-4-E2B-it.litertlm /sdcard/Android/data/com.hush.nib/files/
   ```

4. Open Nib, read the three welcome pages, and tap **Turn Nib on**. It opens Android's accessibility list. Tap Nib and switch it on. If the switch is grey, open Nib's app info, tap the three dots, then **Allow restricted settings**.

## Every day

| You | Nib |
|---|---|
| Hold volume-down for half a second, in any app | Shows the ink drop and listens. A quick press still lowers the volume |
| Say what you want | Shows your words as you speak |
| Wait a moment | Circles one button and says one short line |
| Tap the circled button | Looks at the next screen and circles the next thing, six steps at most |
| Press volume-down or ✕ | Stops and clears the ink |

The first time you ask, Android asks for the microphone.

**Price:** on a product, ask "Is this a good price?" Nib circles the price and shows the sum from the saved prices.

**Red ink:** if a page asks for a code and something else is wrong, Nib strikes it out, buzzes and offers to call your trusted person. It can miss things.

**Maths:** open Nib, photograph your working, fix any misread line, and check.

## The cloud model (off by default)

Settings → **The model** → **Use a cloud model instead**. Fill in an https address for an OpenAI-style chat service, a model name and your API key. Your question and the text on the buttons and rows on screen are then sent there, which can include names and message previews. Long numbers and email addresses are blanked first. Text you typed and password boxes are never read, and screens that mention a code or PIN stay on the phone.

The address and model name filled in to start with (Hugging Face's router and SmolLM3-3B) are untested. Check that your provider serves the model you name.

## If it does not respond

- Check that Nib is still switched on.
- If the volume key does nothing, turn on the floating ask button in Settings.
- Let Nib run in the background in your battery settings.
- "My brain isn't installed yet" means the model file is missing or misnamed.
