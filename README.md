# PocketMind JARVIS

Локальный Android-ассистент для ARM64, ориентирован на Samsung Galaxy A15 (8 ГБ RAM, Helio G99), включая запуск на Android 17.

## Android toolchain

- Android compileSdk / targetSdk: 35 (stable SDK; app is backward-compatible and runs on Android 17).
- Android Gradle Plugin: 8.8.2.
- Kotlin: 2.2.20.
- Gradle Wrapper: 8.10.2.
- Android NDK: 27.2.12479018 (r27).
- CMake: 3.31.6.
- ABI: arm64-v8a only; minSdk 26.
- Java 17.

The Android 17 API 37 package was unavailable in the GitHub Actions SDK repository. Also, Android API 37 requires AGP 9.1.1 / Gradle 9.3.1, while API 36 requires AGP 8.9.1 / Gradle 8.11.1. To honor the requested Gradle 8.10.2 and AGP 8.7+ toolchain, this branch builds against stable API 35. It is compatible with Android 17 devices, but it does not opt into API-36/37-only target behavior changes. Raise the SDK and toolchain together when that becomes an explicit requirement.

The repository now includes the official Gradle 8.10.2 wrapper scripts, properties and wrapper JAR. Build and verify locally with: ./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug. The GitHub Actions workflow installs the pinned Android SDK/NDK toolchain, runs these checks, and publishes the ARM64 debug APK as a workflow artifact.

## Native inference

llama.cpp is pinned to immutable upstream commit 7b923e60af99239b876f33c192b736623ab573cf. CMake FetchContent builds the C++ library and JNI bridge for ARM64. Runtime defaults: four CPU threads, 1024 context tokens, 256-token batches, and mmap model loading. Prompt prefill is capped at 768 tokens and generation at up to 512 tokens (also bounded by remaining context). Generation streams tokens to the UI and can be stopped with the Stop control; cancellation is propagated to the native decode loop between llama.cpp operations. Model files are stored outside the APK and Git.

## Models and voice

Model manager downloads Qwen2.5-3B-Instruct-GGUF Q4_K_M from the upstream Hugging Face model repository, or imports a user-selected .gguf file. It also downloads and checksum-verifies the Vosk small Russian model. Vosk microphone capture starts only after a user tap and Android RECORD_AUDIO permission. Responses use Android TextToSpeech with Russian locale.

The assistant integration exposes ACTION_ASSIST / VOICE_COMMAND and an Android VoiceInteractionService. Availability as a Samsung side-key assistant depends on One UI's supported assistant selection settings and device policy.

## Privacy and limitations

No always-on microphone listener is enabled. Model download requires internet; inference, local memory, Vosk recognition, image labeling/OCR, and TTS run on-device. When the optional multilingual-e5-small Q8_0 encoder is installed, explicitly saved facts are indexed with 384-dimensional neural embeddings and retrieved by cosine similarity. The encoder is loaded on demand and temporarily replaces the chat model in the single native context; the chat model is reloaded before generating a response. Older notes without vectors continue to use local lexical retrieval. Without E5 installed, the app falls back to deterministic hashed token/character n-gram vectors and Russian suffix normalization. No memory content is sent to a server. Python prototypes in core/python are not packaged in the APK; active memory/planning code is Kotlin/JSON.

Qwen2.5-3B Q4_K_M is approximately 2.1 GB. 8 GB system RAM does not guarantee smooth operation with the model's 1024-token context; benchmark and thermal testing on the actual Galaxy A15 is still required. Check the upstream Qwen Research license before redistribution: https://huggingface.co/Qwen/Qwen2.5-3B-Instruct-GGUF.

This repository does not claim a verified APK until GitHub Actions passes and the app is tested on a physical device.


## Model licensing

Review [third-party model notices](docs/MODEL_LICENSES.md) before downloading models. In particular, the Qwen Research license permits non-commercial use only; commercial use requires a separate license. Model weights are not included in the APK.
