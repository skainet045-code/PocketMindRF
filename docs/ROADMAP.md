# Development roadmap

## Phase 1 — foundation
- [x] Initialize Android project structure.
- [x] Add allowlisted Android tool executor prototype.
- [x] Add SQLite-backed Python memory core.
- [x] Add rule-based dream analysis prototype.
- [x] Add CI workflow for Python tests and Android debug build.
- [ ] Run CI and fix any build or test failures.

## Phase 2 — agent orchestration
- [x] Typed tool-call schema and validation.
- [x] Planner/tool inspection with explicit approval gate and Android UI confirmation for mute.
- [ ] Result verification and experience logging.
- [ ] Android runtime permission flow and lifecycle tests.
- [ ] Add focused tests for confirmation lifecycle and UI integration.

## Phase 3 — local intelligence
- [x] Add pinned llama.cpp source integration through ARM64 NDK/CMake and a JNI inference bridge (native build still needs CI/device verification).
- [ ] Add GGUF model import and app-private storage management.
- [ ] Add model license and checksum metadata.
- [ ] Add model-specific chat templates, streaming output, and cancellation.
- [ ] Benchmark memory, latency, and thermals on Galaxy A15.

## Phase 4 — voice
- [ ] Integrate offline Russian speech recognition.
- [ ] Add Android TextToSpeech.
- [ ] Add visible microphone state and stop control.
- [ ] Evaluate foreground-service requirements for background listening.

## Phase 5 — reliability
- [ ] Add Room database migration strategy.
- [ ] Add unit and instrumentation tests.
- [ ] Add data export and deletion controls.
- [ ] Test on physical devices and document limitations.

A checklist item is not complete merely because code has been drafted; it must be implemented and verified.
