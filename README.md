<div align="center">

<img src="docs/icon.png" width="120" alt="Sibau icon">

# Sibau

**Free, open-source voice typing and voice notes for Android.**<br>
A local Wispr Flow alternative: tap one floating button, talk, and it types for you or saves a note.<br>
Pick the speech model you want. Everything runs on your phone, in 8 languages.

[![Version](https://img.shields.io/github/v/release/kozgiven/sibau?style=for-the-badge&label=version&color=0B6BCB)](https://github.com/kozgiven/sibau/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/kozgiven/sibau/total?style=for-the-badge&color=1F9D63)](https://github.com/kozgiven/sibau/releases)
![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white)
[![Licence: MIT](https://img.shields.io/badge/licence-MIT-141417?style=for-the-badge)](LICENSE)

<a href="https://github.com/kozgiven/sibau/releases/latest/download/Sibau.apk"><img src="https://img.shields.io/badge/Download_APK-1256D8?style=for-the-badge&logo=android&logoColor=white" alt="Download the Sibau APK" height="44"></a>
<a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/kozgiven/sibau"><img src="https://raw.githubusercontent.com/ImranR98/Obtainium/main/assets/graphics/badge_obtainium.png" alt="Get it on Obtainium" height="44"></a>

<sub>Tap **Download APK** on your phone and the file downloads by itself. Then open it to install.</sub>
<!-- ORION BADGE: after Sibau is listed, open it in Orion Store (Developer Mode), copy the "Markdown Badge"
     under Developer Deep Links, and paste it on the line below. -->

[Features](#features) · [Speech models](#speech-models) · [Languages](#languages) · [Install](#install) · [How it works](#how-it-works) · [Build](#build)

<br>

<p>
<img src="docs/demo-1.gif" width="48%" alt="Type anywhere: your words go into the selected text box as you say them">&nbsp;
<img src="docs/demo-2.gif" width="48%" alt="Save a note, then say its name">
</p>
<p>
<img src="docs/demo-3.gif" width="48%" alt="Setup: pick your language, pick a speech model and download it">&nbsp;
<img src="docs/demo-4.gif" width="48%" alt="Search your notes and open one">
</p>

<sub>Sibau 3.0 with sample notes, made on a PC. The download is sped up.</sub>

</div>

## Screenshots

<p>
<img src="docs/screenshots/1.png" width="24%" alt="Your notes, grouped by day">
<img src="docs/screenshots/2.png" width="24%" alt="Recording, with your words showing as you talk">
<img src="docs/screenshots/3.png" width="24%" alt="Choosing the button style and size">
<img src="docs/screenshots/4.png" width="24%" alt="Teaching Sibau your own words">
</p>



## Features

| | |
|---|---|
| ⌨️ **Types for you** | Text box selected (YouTube search, WhatsApp, email…)? Tap, talk, tap, and your words appear in it. |
| ⚡ **Live** | Words show up while you are still talking. |
| 🧠 **Pick your model** | Six open speech models, from small and fast to big and more accurate. [Compare them](#speech-models). |
| 📝 **Saves notes** | Nothing selected? You get a dated note, and a box to name it opens as soon as you stop: say it or type it. |
| 🌍 **8 languages** | English, Spanish, French, German, Thai, Japanese, Korean and Hindi. |
| 🔒 **Private** | No account, no cloud, and recordings are never saved. |
| ✈️ **Works offline** | Internet is only used to download languages and speech models. |
| ✨ **Tidy text** | Removes "um" and repeated words, and fixes the names on your Words list. |
| 🫧 **Your button** | Pearl, Glass or Dark, in three sizes. |
| 📤 **Export and backup** | Markdown, text or CSV, to a folder (such as an Obsidian vault) or shared. Back up and restore on another phone. |
| 💙 **Open source** | Free under the MIT licence. |

## Speech models

Setup shows the models that understand your language. The small one, TinyASR, is built in and always writes the live words. If you pick a bigger one, it writes the finished text after you tap stop. You can switch or delete models in Settings.

| Model | Size | Languages | Accuracy in English |
|---|---|---|---|
| TinyASR | built in | all 8 | 94.5% |
| Parakeet 110M | 132 MB | English | 97.6% |
| Parakeet v2 | 661 MB | English | 98.3% |
| Parakeet v3 | 672 MB | English, Spanish, French, German | 98.1% |
| Parakeet Ultra | 672 MB | English, Spanish, French, German | 98.5% |
| Whisper Small | 375 MB | all 8 | 96.6% |

<sub>Published results on LibriSpeech, clear read-aloud English. Your voice and phone may differ. Bigger models are slower and need more memory; Whisper Small is the slowest. For Thai, Japanese, Korean and Hindi, start with TinyASR: it did as well or better in our small test.</sub>

## Languages

English, Spanish, French, German, Thai, Japanese, Korean and Hindi. Sibau writes down what you say in the language you pick; it does not translate. Setup asks for your language, and you can change it later in **Settings → Voice**. English and Spanish are built in; the others are a 30–40 MB download. The app's menus are in English.

> [!NOTE]
> Versions up to 2.6 listed 46 languages. If you need one that is no longer here, stay on [2.6](https://github.com/kozgiven/sibau/releases/tag/v2.6).

## Install

**1.** On your phone, tap **[Download Sibau.apk](https://github.com/kozgiven/sibau/releases/latest/download/Sibau.apk)** and open the file. If Android asks, allow your browser to install apps.

**2.** Open Sibau and follow Setup:

| Step | What to do |
|---|---|
| 🎙️ Microphone | Allow it |
| 🔘 Sibau button | Turn it on in Accessibility |
| 🔋 Battery | Let Sibau stay on |
| 🌍 Language | Pick the one you speak |
| 🧠 Model | Keep TinyASR, or download a bigger one |

> [!TIP]
> **Seeing "Restricted setting" when you turn on Accessibility?** Open App info for Sibau, tap ⋮, choose **Allow restricted settings**, then try again.

<details>
<summary>No ⋮ menu in App info?</summary>

Run this from a PC with USB debugging on:

```
adb shell appops set app.sibau ACCESS_RESTRICTED_SETTINGS allow
```

</details>

**Requirements:** Android 8.0+, 64-bit (arm64) phone, about 200 MB of free storage, plus the size of any bigger model you download.

## How it works

<img src="docs/how-it-works.png" width="100%" alt="Tap the floating button and talk. Speech becomes text on the phone, then is typed into the selected text box, or saved as a note if no box is selected.">

| Part | What runs it |
|---|---|
| Floating button + typing into other apps | Android Accessibility Service (overlay + the focused text box only) |
| Live words, and the small model | Telegram's [TinyASR](https://huggingface.co/TelegramMessenger/TinyASR) (INT4 models, [Rust library](https://github.com/dkaraush/tinyasr) through a small JNI bridge) |
| Bigger models (Parakeet, Whisper) | [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx), also on the phone |
| Note names | Your own, from the pop-up (the first few words until then) |
| Clean-up | Rule-based: removes "um/uh" and repeated words, applies your Words list |

Sibau takes one language at a time and does not detect it.

## Build

```
cd app
sh native/build.sh   # only after changing the native bridge or the TinyASR version
./gradlew :app:assembleRelease
```

- **JDK 17 and the Android SDK (platform 35)** are needed. Point to the SDK with `local.properties` (`sdk.dir=...`) or `ANDROID_HOME`.
- **Release signing:** put a `keystore.properties` file next to `settings.gradle.kts` with `storeFile`, `storePassword`, `keyAlias` and `keyPassword`. Without it the release APK is built unsigned.
- **sherpa-onnx:** the first build downloads its Android library from GitHub and checks its SHA-256.
- **Native library:** the built `libsibau_asr.so` is in the repository. Rebuilding it needs Rust (`rustup target add aarch64-linux-android`) and the Android NDK.
- **Engine test on a PC:** `app/enginetest` runs the same speech and clean-up code on the desktop JVM. Build `native/sibau_asr.c` for your PC, point `SIBAU_LIB` (its folder), and `WAV` at local files, then run `gradle run`.

## Limits

- No text in password boxes (Android blocks this), and some apps (games, some banking apps) refuse typed text. In those, Sibau saves a note and copies the text.
- Live words are a first draft; the text is corrected once when you tap stop. In a box with several lines that already has text, words are added only when you stop, so formatting is not lost.
- It can't record phone calls, doesn't tell speakers apart, and takes one language at a time.
- No sync: notes stay on the phone. To move them, use Back up notes in Settings.

## Licences

- **App code:** MIT (see [LICENSE](LICENSE)).
- **Speech recognition:** [TinyASR](https://github.com/dkaraush/tinyasr) library and [models](https://huggingface.co/TelegramMessenger/TinyASR), Apache 2.0. The bundled voice detector is [Silero VAD](https://github.com/snakers4/silero-vad) (MIT).
- **Optional models** (downloaded only if you pick them): Parakeet by NVIDIA and Parakeet Ultra by Moondream, based on NVIDIA's v3 (both [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/)); [Whisper](https://github.com/openai/whisper) by OpenAI (MIT). Converted for phones by [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) (Apache 2.0).
- **Font:** [Inter](https://github.com/rsms/inter) (SIL Open Font License 1.1).
