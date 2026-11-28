<img src="docs/icon.png" width="96" alt="Sibau icon">

# Sibau

**One floating button. Talk anywhere.** An offline voice-typing and voice-notes app for Android.

<p align="center"><img src="docs/demo.gif" width="320" alt="Sibau demo: typing into a search box, then saving a titled note"><br><sub>Animated mock-up of the app</sub></p>

- **A text box is selected** (YouTube search, Google, WhatsApp, email…): tap the button, talk, tap again, and Sibau types what you said straight into the box.
- **Nothing is selected:** Sibau saves it as a note, with the date and a short title written by a small on-phone AI.

Speech recognition and titles run on the phone. No account, no cloud, and recordings are never saved.

## How it works

| Part | What runs it |
|---|---|
| Floating button + typing into other apps | Android Accessibility Service (overlay + the focused text box only) |
| Speech to text | [Parakeet TDT 0.6B v3](https://huggingface.co/istupakov/parakeet-tdt-0.6b-v3-onnx) (int8 ONNX) on ONNX Runtime, greedy TDT decoding ported from [onnx-asr](https://github.com/istupakov/onnx-asr) |
| Note titles | [Gemma 3 270M](https://huggingface.co/onnx-community/gemma-3-270m-it-ONNX) (q4 ONNX) with a built-in BPE tokenizer |
| Clean-up | Rule-based: removes "um/uh" and repeated words, applies your Words list |

The two models (about 1 GB) are downloaded once on first launch. That is the only time the app uses the internet.

Parakeet understands 25 European languages.

## Install

1. Download `Sibau.apk` from [Releases](../../releases) and open it on your phone.
2. Open Sibau and follow Setup: microphone, model download, turn on **Sibau button** in Accessibility, battery "No restrictions".
3. **"Restricted setting" when turning on Accessibility?** Open App info for Sibau, tap ⋮, choose **Allow restricted settings**, then try again.
   - If App info has no ⋮ menu, run this from a PC with USB debugging on:
     ```
     adb shell appops set app.sibau ACCESS_RESTRICTED_SETTINGS allow
     ```

Requires Android 8.0+ on a 64-bit (arm64) phone, about 1 GB of free storage, and 4 GB+ RAM.

## Build

```
cd app
./gradlew :app:assembleRelease
```

- **JDK 17 and the Android SDK (platform 35)** are needed. Point to the SDK with `local.properties` (`sdk.dir=...`) or `ANDROID_HOME`.
- **Release signing:** put a `keystore.properties` file next to `settings.gradle.kts` with `storeFile`, `storePassword`, `keyAlias` and `keyPassword`. Without it the release APK is built unsigned.
- **Engine test on a PC:** `app/enginetest` runs the same Parakeet, Gemma and clean-up code on the desktop JVM. Point the `PARAKEET_DIR`, `WAV` and `GEMMA` environment variables at local files, then run `gradle run`.

## Limits

- No text in password boxes (Android blocks this), and some apps (games, some banking apps) refuse typed text. In those, Sibau saves a note and copies the text.
- Words appear after you tap stop, not live.
- It can't record phone calls, doesn't tell speakers apart, and only supports European languages.
- No sync or backup: notes stay on the phone.

## Licences

- **App code:** MIT (see [LICENSE](LICENSE)).
- **Bundled in `app/app/src/main/assets`:**
  - `nemo128.onnx` and `vocab.txt` come from [istupakov/parakeet-tdt-0.6b-v3-onnx](https://huggingface.co/istupakov/parakeet-tdt-0.6b-v3-onnx). They are based on NVIDIA's Parakeet TDT 0.6B v3 (CC-BY-4.0).
  - `gemma_tok.bin` is the Gemma 3 tokenizer converted to a compact format. Gemma is provided under and subject to the [Gemma Terms of Use](https://ai.google.dev/gemma/terms).
- **Downloaded at runtime:** the model weights come from Hugging Face under their own licences: Parakeet (CC-BY-4.0) and Gemma (Gemma Terms of Use).
