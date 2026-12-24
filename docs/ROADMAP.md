# Development roadmap

## Phase 1 — Android foundation
- [x] Android application module and manifest.
- [x] ARM64-only stable API 35 build compatible with Android 17 devices.
- [x] Official Gradle 8.10.2 wrapper scripts, properties and JAR committed by CI.
- [ ] Verify wrapper generation and debug build in GitHub Actions.

## Phase 2 — agent, memory and planning
- [x] Typed allowlisted Android tool-call boundary.
- [x] Kotlin JSON conversation memory, keyed memories, goals and experience log.
- [x] Deterministic Qwen chat prompt planner and offline rule-based reflection.
- [ ] Add migration/export controls and focused memory tests.

## Phase 3 — local model
- [x] Pin llama.cpp source and add ARM64 CMake/JNI bridge.
- [x] mmap model loading, four inference threads and 4096-token context defaults.
- [x] Token callback exposed as Kotlin Flow.
- [x] WorkManager Qwen2.5-3B-Instruct Q4_K_M download/progress and local GGUF import.
- [ ] Verify native compilation and inference on a physical Galaxy A15.
- [ ] Add cancellation, robust UTF-8 token buffering and model-specific chat templates.
- [ ] Benchmark memory, latency and thermals; consider 2048-token fallback.

## Phase 4 — offline voice and assistant entry point
- [x] Vosk small Russian model download with SHA-256 verification.
- [x] Explicit microphone start/stop with RECORD_AUDIO permission.
- [x] Russian Android TextToSpeech output.
- [x] ACTION_ASSIST, VOICE_COMMAND and VoiceInteractionService registration.
- [ ] Verify One UI assistant selection and side-key invocation on the target handset.

## Phase 5 — quality and release
- [ ] Run assembleDebug, testDebugUnitTest and lintDebug in CI.
- [ ] Publish the debug APK as a CI artifact.
- [ ] Add instrumentation tests and crash/memory monitoring.
- [ ] Physical-device verification on Samsung Galaxy A15.
- [x] Review Qwen Research license terms; app discloses non-commercial-only use and requires user acknowledgement. Model weights are not redistributed in the APK.

A feature is not considered device-verified until CI passes and the behavior is tested on the target hardware.
