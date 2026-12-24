# Android 17 and Galaxy A15 build notes

## Stable SDK decision

The GitHub Actions SDK repository available to this workflow did not expose the Android 17 API 37 preview package. To keep CI reproducible, the app compiles and targets stable API 36. This is compatible with Android 17 devices, but it does not opt into API-37-only target behavior changes. Move compileSdk/targetSdk to 37 once the stable Android 17 SDK package is available in the runner's SDK repository.

The toolchain uses AGP 8.8.2, Kotlin 2.2.20 and Gradle 8.10.2. AGP 8.8 requires Gradle 8.10.2; Kotlin 2.2.20 supports this Gradle/AGP combination.

## Native configuration

The app filters ABI to arm64-v8a, pins NDK r27 27.2.12479018, and uses CMake 3.31.6. llama.cpp is fetched at an immutable commit. Native inference is CPU-based with mmap, four threads, and a 4096-token context.

## Device memory

Qwen2.5-3B-Instruct Q4_K_M is about 2.1 GB on disk. Model mapping, KV cache, Android services, Vosk, and UI all compete for physical memory. The 4096-token context is a requested starting point, not a proven safe operating point for every Galaxy A15 firmware build. If the OS kills the process or the device heats excessively, reduce context to 2048 or use a smaller GGUF.

## Wrapper bootstrap

The committed scripts bootstrap Gradle 8.10.2 until the first CI run generates and commits the official gradle-wrapper.jar and standard scripts. CI verifies the JAR before executing build, unit tests, and lint.
