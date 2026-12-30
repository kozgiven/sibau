<div align="center">

<img src="docs/icon.png" width="120" alt="Sibau icon">

# Sibau

**One floating button. Talk anywhere.**<br>
Offline voice typing and voice notes for Android.

[![Version](https://img.shields.io/github/v/release/kozgiven/sibau?style=for-the-badge&label=version&color=FF5B2E)](https://github.com/kozgiven/sibau/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/kozgiven/sibau/total?style=for-the-badge&color=1F9D63)](https://github.com/kozgiven/sibau/releases)
![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white)
[![Licence: MIT](https://img.shields.io/badge/licence-MIT-141417?style=for-the-badge)](LICENSE)

<a href="https://github.com/kozgiven/sibau/releases/latest"><img src="https://img.shields.io/badge/Download_APK-GitHub-181717?style=for-the-badge&logo=github&logoColor=white" alt="Download the APK from GitHub" height="44"></a>
<!-- ORION BADGE: after Sibau is listed, open it in Orion Store (Developer Mode), copy the "Markdown Badge"
     under Developer Deep Links, and paste it on the line below. -->

[Features](#features) · [Install](#install) · [How it works](#how-it-works) · [Build](#build)

<br>

<img src="docs/demo.gif" width="100%" alt="Sibau demo: typing into a search box, saving a titled note, finding it in Notes">
<sub>Animated mock-up</sub>

</div>

## Features

| | |
|---|---|
| ⌨️ **Types for you** | Text box selected (YouTube search, WhatsApp, email…)? Tap, talk, tap, and your words appear in it. |
| 📝 **Saves notes** | Nothing selected? You get a note with the date and a short title written on your phone. |
| 🔒 **Private** | No account, no cloud, and recordings are never saved. |
| ✈️ **Works offline** | Internet is only used to download models. |
| 🌍 **46 languages** | Pick the one you speak in Settings. |
| ✨ **Tidy text** | Removes "um" and repeated words, and fixes the names on your Words list. |

## Install

**1.** Download the APK from the [latest release](https://github.com/kozgiven/sibau/releases/latest) and open it on your phone.

**2.** Open Sibau and follow Setup:

| Step | What to do |
|---|---|
| 🎙️ Microphone | Allow it |
| ⬇️ Title model | Download once (323 MB, use Wi-Fi) |
| 🔘 Sibau button | Turn it on in Accessibility |
| 🔋 Battery | Set to "No restrictions" |

> [!TIP]
> **Seeing "Restricted setting" when you turn on Accessibility?** Open App info for Sibau, tap ⋮, choose **Allow restricted settings**, then try again.

<details>
<summary>No ⋮ menu in App info?</summary>

Run this from a PC with USB debugging on:

```
adb shell appops set app.sibau ACCESS_RESTRICTED_SETTINGS allow
```

</details>

**Requirements:** Android 8.0+, 64-bit (arm64) phone, about 500 MB of free storage, 4 GB+ RAM.

## How it works

| Part | What runs it |
|---|---|
| Floating button + typing into other apps | Android Accessibility Service (overlay + the focused text box only) |
| Speech to text | Telegram's [TinyASR](https://huggingface.co/TelegramMessenger/TinyASR) (INT4 models, [Rust library](https://github.com/dkaraush/tinyasr) through a small JNI bridge) |
| Note titles | [Gemma 3 270M](https://huggingface.co/onnx-community/gemma-3-270m-it-ONNX) (q4 ONNX) with a built-in BPE tokenizer |
| Clean-up | Rule-based: removes "um/uh" and repeated words, applies your Words list |

English, Spanish, Italian and Portuguese are built in. Another language is a 30–40 MB download when you pick it. Sibau takes one language at a time and does not detect it.

## Build

```
cd app
sh native/build.sh   # only after changing the native bridge or the TinyASR version
./gradlew :app:assembleRelease
```

- **JDK 17 and the Android SDK (platform 35)** are needed. Point to the SDK with `local.properties` (`sdk.dir=...`) or `ANDROID_HOME`.
- **Release signing:** put a `keystore.properties` file next to `settings.gradle.kts` with `storeFile`, `storePassword`, `keyAlias` and `keyPassword`. Without it the release APK is built unsigned.
- **Native library:** the built `libsibau_asr.so` is in the repository. Rebuilding it needs Rust (`rustup target add aarch64-linux-android`) and the Android NDK.
- **Engine test on a PC:** `app/enginetest` runs the same speech, title and clean-up code on the desktop JVM. Build `native/sibau_asr.c` for your PC, point `SIBAU_LIB` (its folder), `WAV` and `GEMMA` at local files, then run `gradle run`.

## Limits

- No text in password boxes (Android blocks this), and some apps (games, some banking apps) refuse typed text. In those, Sibau saves a note and copies the text.
- Words appear after you tap stop, not live.
- It can't record phone calls, doesn't tell speakers apart, and takes one language at a time.
- No sync or backup: notes stay on the phone.

## Licences

- **App code:** MIT (see [LICENSE](LICENSE)).
- **Speech recognition:** [TinyASR](https://github.com/dkaraush/tinyasr) library and [models](https://huggingface.co/TelegramMessenger/TinyASR), Apache 2.0. The bundled voice detector is [Silero VAD](https://github.com/snakers4/silero-vad) (MIT).
- **Title model:** `gemma_tok.bin` is the Gemma 3 tokenizer converted to a compact format. Gemma, including the weights downloaded at runtime, is provided under and subject to the [Gemma Terms of Use](https://ai.google.dev/gemma/terms).
