# Local LLM integration

## Native runtime

PocketMind uses the official `ggml-org/llama.cpp` C API through a small JNI bridge.

- Upstream: https://github.com/ggml-org/llama.cpp
- Pinned source: release `v1.2.0`, commit `7b923e60af99239b876f33c192b736623ab573cf`.
- Build: Android NDK + CMake, target ABI `arm64-v8a`, minimum Android API 26.
- Build-time source fetching: CMake FetchContent downloads the pinned source on the first native build. Runtime inference does not need network access.
- Model files are external GGUF files in app-private storage and are excluded from Git/APK.

## Current bridge scope

`LocalLlmEngine` exposes model load, synchronous text generation, close, and loaded-state checks. The JNI implementation uses a conservative CPU context (default 2048 tokens) and greedy sampling. It is a native inference proof-of-integration, not yet a complete chat experience: chat-template formatting, streaming token callbacks, cancellation, model import UI, memory budgeting, and tool-call parsing remain future work.

Call both `loadModel` and `generate` from a worker thread. Do not run inference on the Android main thread.

## Build requirements

Install Android SDK 35, Android NDK, and CMake 3.31.6 through Android Studio SDK Manager. The first Gradle native configuration needs network access to fetch the pinned llama.cpp source. The app build is ARM64-only at this stage.

## Model policy

Do not commit GGUF files. Before choosing or distributing a checkpoint, verify its exact model-card license, redistribution terms, tokenizer/chat template, and checksum. A 1.5B Q4 model is only a candidate; actual RAM use and speed must be measured on the target Galaxy A15 before setting defaults.
