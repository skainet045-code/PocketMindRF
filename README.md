# PocketMind JARVIS

Локальный Android-ассистент для ARM64, нацелен на Samsung Galaxy A15 (8 ГБ RAM, Helio G99).

## Android 17 build

- Android API: compileSdk / targetSdk 37.
- Android Gradle Plugin: 8.9.4.
- Kotlin: 2.2.20.
- Gradle: 8.11.1.
- Android NDK: 27.2.12479018 (r27).
- CMake: 3.31.6.
- ABI: arm64-v8a only; minSdk 26.
- Java 17.

Gradle 8.10.2 нельзя сочетать с Android 17 API 37: Android требует AGP 8.9.0-rc01 или новее, а AGP 8.9 требует Gradle 8.11.1 или новее. Поэтому используется Gradle 8.11.1. Требования: https://developer.android.com/about/versions/17/setup-sdk и https://developer.android.com/build/releases/about-agp.

Ветка содержит bootstrap-скрипты gradlew / gradlew.bat. Первый PR CI запускает официальный Gradle 8.11.1 Wrapper task, создаёт gradle-wrapper.jar и заменяет bootstrap-скрипты полноценными wrapper-скриптами в этой ветке. После этого локальный запуск: ./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug.

## Native inference

llama.cpp is pinned to immutable upstream commit 7b923e60af99239b876f33c192b736623ab573cf. CMake FetchContent builds the C++ library and JNI bridge for ARM64. Default inference parameters: 4 threads, 4096 context tokens, mmap enabled. Model files are stored outside the APK and Git.

## Models and voice

Model manager downloads Qwen2.5-3B-Instruct-GGUF Q4_K_M from the upstream Hugging Face model repository, or imports a user-selected .gguf file. It also downloads and checksum-verifies the Vosk small Russian model. Vosk microphone capture starts only after a user tap and Android RECORD_AUDIO permission. Responses use Android TextToSpeech with Russian locale.

The assistant integration exposes ACTION_ASSIST / VOICE_COMMAND and an Android VoiceInteractionService. Availability as a Samsung side-key assistant depends on One UI's supported assistant selection settings and device policy.

## Privacy and limitations

No always-on microphone listener is enabled. Model download requires internet; inference, local memory, Vosk recognition, and TTS run on-device. Python prototypes in core/python are not packaged in the APK; active memory/planning code is Kotlin.

Qwen2.5-3B Q4_K_M is approximately 2.1 GB. 8 GB system RAM does not guarantee smooth operation with a 4096-token context; benchmark and thermal testing on the actual Galaxy A15 is still required. Check the upstream Qwen Research license before redistribution: https://huggingface.co/Qwen/Qwen2.5-3B-Instruct-GGUF.

This repository does not claim a verified APK until GitHub Actions passes and the app is tested on a physical device.
