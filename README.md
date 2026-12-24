# PocketMind JARVIS

Локальный Android-ассистент для ARM64, ориентирован на Samsung Galaxy A15 (8 ГБ RAM, Helio G99), включая запуск на Android 17.

## Android toolchain

- Android compileSdk / targetSdk: 36 (stable SDK; app is backward-compatible and runs on Android 17).
- Android Gradle Plugin: 8.8.2.
- Kotlin: 2.2.20.
- Gradle Wrapper: 8.10.2.
- Android NDK: 27.2.12479018 (r27).
- CMake: 3.31.6.
- ABI: arm64-v8a only; minSdk 26.
- Java 17.

The Android 17 API 37 preview package was not available from the GitHub Actions SDK repository when CI was checked. The project therefore builds against stable API 36 and does not opt into API-37-only behavior changes. It can run on Android 17; API 37 targeting can be enabled when the stable SDK package is available. AGP 8.8.2 requires Gradle 8.10.2, so the requested wrapper version is retained.

The branch includes wrapper bootstrap scripts and gradle-wrapper.properties. First CI run generates the official Gradle 8.10.2 wrapper JAR and replaces the bootstrap scripts. After that, run: ./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug.

## Native inference

llama.cpp is pinned to immutable upstream commit 7b923e60af99239b876f33c192b736623ab573cf. CMake FetchContent builds the C++ library and JNI bridge for ARM64. Runtime defaults: four CPU threads, 4096 context tokens, and mmap model loading. Model files are stored outside the APK and Git.

## Models and voice

Model manager downloads Qwen2.5-3B-Instruct-GGUF Q4_K_M from the upstream Hugging Face model repository, or imports a user-selected .gguf file. It also downloads and checksum-verifies the Vosk small Russian model. Vosk microphone capture starts only after a user tap and Android RECORD_AUDIO permission. Responses use Android TextToSpeech with Russian locale.

The assistant integration exposes ACTION_ASSIST / VOICE_COMMAND and an Android VoiceInteractionService. Availability as a Samsung side-key assistant depends on One UI's supported assistant selection settings and device policy.

## Privacy and limitations

No always-on microphone listener is enabled. Model download requires internet; inference, local memory, Vosk recognition, and TTS run on-device. Python prototypes in core/python are not packaged in the APK; active memory/planning code is Kotlin/JSON.

Qwen2.5-3B Q4_K_M is approximately 2.1 GB. 8 GB system RAM does not guarantee smooth operation with a 4096-token context; benchmark and thermal testing on the actual Galaxy A15 is still required. Check the upstream Qwen Research license before redistribution: https://huggingface.co/Qwen/Qwen2.5-3B-Instruct-GGUF.

This repository does not claim a verified APK until GitHub Actions passes and the app is tested on a physical device.
