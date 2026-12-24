# Development roadmap

## Phase 1 — Android foundation
- [x] Android application module and manifest.
- [x] ARM64-only stable API 35 build compatible with Android 17 devices.
- [x] Official Gradle 8.10.2 wrapper scripts, properties and JAR committed by CI.
- [x] Verify official wrapper and ARM64 debug build in GitHub Actions (runs 51603782091 and 51605222812).

## Phase 2 — agent, memory and planning
- [x] Typed allowlisted Android tool-call boundary.
- [x] Kotlin JSON conversation memory, keyed memories, goals and experience log.
- [x] Deterministic Qwen chat prompt planner and offline rule-based reflection.
- [x] CognitiveEngine intent routing for questions, plans, comparisons, creative and general requests.
- [x] Bounded sequential plan executor core: full revalidation, user review, per-step confirmation and stop-on-failure; UI proposal/review flow remains pending.
- [ ] Add migration/export controls and focused memory tests.

## Phase 3 — local model
- [x] Offline specialist task router for general, translation, coding and memory profiles.
- [x] Serialized GGUF switching with one resident llama.cpp context and optional specialist-file discovery.
- [x] Explicit vision capability gate; no false claim of image understanding before multimodal JNI support.
- [x] Pin llama.cpp source and add ARM64 CMake/JNI bridge.
- [x] mmap model loading, four inference threads and 4096-token context defaults.
- [x] Token callback exposed as Kotlin Flow.
- [x] WorkManager Qwen2.5-3B-Instruct Q4_K_M download/progress and local GGUF import.
- [ ] Verify native compilation and inference on a physical Galaxy A15.
- [x] Buffer split UTF-8 token pieces safely across JNI callbacks.
- [x] Add cooperative inference cancellation through JNI and a Stop control in the chat UI.
- [ ] Add model-specific chat templates.
- [ ] Benchmark memory, latency and thermals; consider 2048-token fallback.

## Phase 4 — offline voice and assistant entry point
- [x] Vosk small Russian model download with SHA-256 verification.
- [x] Explicit microphone start/stop with RECORD_AUDIO permission.
- [x] Russian Android TextToSpeech output.
- [x] ACTION_ASSIST, VOICE_COMMAND and VoiceInteractionService registration.
- [ ] Verify One UI assistant selection and side-key invocation on the target handset.

## Phase 5 — quality and release
- [x] Run assembleDebug, testDebugUnitTest and lintDebug in CI.
- [x] Publish the ARM64 debug APK as a CI artifact.
- [ ] Add instrumentation tests and crash/memory monitoring.
- [ ] Physical-device verification on Samsung Galaxy A15.
- [x] Review Qwen Research license terms; app discloses non-commercial-only use and requires user acknowledgement. Model weights are not redistributed in the APK.

A feature is not considered device-verified until CI passes and the behavior is tested on the target hardware.
