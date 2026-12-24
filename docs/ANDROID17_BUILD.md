# Android 17 and Galaxy A15 build notes

## Stable SDK and toolchain decision

This app is intended to run on Android 17, but the CI SDK repository did not expose API 37. The official Android compatibility table also requires AGP 9.1.1 / Gradle 9.3.1 for API 37 and AGP 8.9.1 / Gradle 8.11.1 for API 36. Those combinations conflict with the requested Gradle 8.10.2. This branch therefore uses stable compileSdk/targetSdk 35, AGP 8.8.2, Kotlin 2.2.20 and Gradle 8.10.2. It runs on Android 17 using platform compatibility behavior; it does not opt into API 36/37 target changes.

## Native configuration

The app filters ABI to arm64-v8a, pins NDK r27 27.2.12479018, and uses CMake 3.31.6. llama.cpp is fetched at an immutable commit. Native inference is CPU-based with mmap, four threads, and a 4096-token context.

## Device memory

Qwen2.5-3B-Instruct Q4_K_M is about 2.1 GB on disk. Model mapping, KV cache, Android services, Vosk, and UI all compete for physical memory. The 4096-token context is a requested starting point, not a proven safe operating point for every Galaxy A15 firmware build. If the OS kills the process or the device heats excessively, reduce context to 2048 or use a smaller GGUF.

## Wrapper bootstrap

The committed scripts bootstrap Gradle 8.10.2 until the first CI run generates and commits the official gradle-wrapper.jar and standard scripts. CI verifies the JAR before executing build, unit tests, and lint.
