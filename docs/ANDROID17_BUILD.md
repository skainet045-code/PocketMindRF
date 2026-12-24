# Android 17 and Galaxy A15 build notes

## Toolchain compatibility decision

Android 17 uses API 37. Android's SDK setup documentation requires AGP 8.9.0-rc01 or newer for API 37. AGP 8.9 requires Gradle 8.11.1 or newer. This is incompatible with the requested Gradle 8.10.2 pin, so this branch uses Gradle 8.11.1, AGP 8.9.4, and Kotlin 2.2.20 instead. This preserves the requested AGP 8.7+ / Kotlin 2.1+ minimums and permits API 37.

## Native configuration

The app filters ABI to arm64-v8a, pins NDK r27 27.2.12479018, and uses CMake 3.31.6. llama.cpp is fetched at an immutable commit. Native inference is CPU-based with mmap, four threads, and a 4096-token context.

## Device memory

Qwen2.5-3B-Instruct Q4_K_M is about 2.1 GB on disk. Model mapping, KV cache, Android services, Vosk, and UI all compete for physical memory. The 4096-token context is a requested starting point, not a proven safe operating point for every Galaxy A15 firmware build. If the OS kills the process or the device heats excessively, reduce context to 2048 or use a smaller GGUF.

## Wrapper bootstrap

The committed scripts bootstrap Gradle 8.11.1 until the first CI run generates and commits the official gradle-wrapper.jar and standard scripts. CI verifies the JAR before executing the build, test, and lint tasks.
