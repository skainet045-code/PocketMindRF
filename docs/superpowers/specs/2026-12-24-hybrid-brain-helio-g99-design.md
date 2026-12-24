# PocketMindRF Adaptive Offline Brain — Design

Date: 2026-12-24
Repository: `skainet045-code/PocketMindRF`
Branch: `feat/hybrid-brain-helio-g99-turbo`
Base: `feat/android17-arm64-llama-vosk` at `caa936652656ba83c787fe1ebce9c4c5bb816e48`

## Intent

Turn PocketMindRF into a device-adaptive, fully on-device Android assistant for a broad range of Android hardware — from entry-level phones such as the developer's Galaxy A15 (8 GB RAM, Helio G99) to flagship devices with 20–24+ GB RAM, more CPU cores, and optional GPU/NPU acceleration.

The app must not require an API, cloud account, network connection, or remote inference service. The same assistant experience, personality, memory format, privacy guarantees, and action safety rules should work across device tiers. More capable hardware may run stronger local models and larger contexts; less capable hardware must remain usable with smaller models.

## Product principles

- **Offline by design:** inference, speech recognition, camera analysis, memory, and device actions run locally. No API keys, cloud fallback, telemetry upload, or network request is part of the assistant runtime.
- **One assistant, adaptive capability:** model choice and inference settings adapt to the device, while personality instructions, conversation format, memory schema, and tool/action contracts remain model-independent.
- **Capability-based selection, not RAM-only selection:** physical RAM is only one input. Consider currently available memory, Android memory class, CPU ABI/features/core topology, thermal state, battery/power mode, GPU/NPU availability, model quantization, context allocation, and measured performance.
- **User control:** automatic selection is the default; users can inspect and override the selected model/profile. Never silently remove user data or replace a model.
- **Safe degradation:** when memory pressure or thermal throttling appears, reduce context/concurrency or recommend a smaller model; do not crash-loop or repeatedly attempt an allocation known to fail.
- **Honest capability labels:** show estimated resource requirements and measured device performance separately. Do not promise ChatGPT-equivalent quality or infer speed from RAM alone.

## Goals

1. Add a device capability profiler and an explainable model/profile selector.
2. Support a catalog of local GGUF chat models with metadata, quantization, context limits, license/source information, file size, and SHA-256 verification.
3. Provide model tiers as starting presets, not fixed device rules:
   - Entry: roughly 1–2B quantized models.
   - Mainstream: roughly 3–4B quantized models.
   - Performance: roughly 7–9B quantized models.
   - High-memory: roughly 12–14B+ quantized models, subject to actual free memory and backend support.
4. Make the 8 GB Galaxy A15 / Helio G99 a mandatory baseline test device; design the selector so devices with 20–24+ GB RAM and additional cores can select larger local models.
5. Preserve a consistent human-friendly Russian-first assistant personality and support other languages through the selected model.
6. Add durable, private, user-controlled local memory with explicit boundaries between saved facts, recent conversation context, and retrieved notes.
7. Improve native inference configuration safely: context sizing, thread selection, batch sizing, model loading, cancellation, memory-pressure recovery, and cache invalidation.
8. Keep existing local Vosk, camera analysis, Android TextToSpeech, and device-action infrastructure working.
9. Make the app usable without network access after installation and local model provisioning.

## Non-goals

- No OpenAI, OpenRouter, DeepSeek, GigaChat, or other hosted inference integration.
- No remote inference fallback, cloud memory, account login, analytics upload, or automatic network access.
- No promise that every model size runs on every device in a RAM tier.
- No automatic execution of arbitrary shell commands or unrestricted actions.
- No model training or fine-tuning on the phone in the first implementation.
- No assumption that all Android devices expose a usable NPU/GPU path through llama.cpp.
- No automatic download of multi-gigabyte models. Model acquisition/transfer is a separate offline provisioning flow (user imports a compatible GGUF file from device storage or transfers it by cable/local file sharing). The assistant itself does not need network access.

## Current architecture and constraints

- Android Kotlin application, dynamic View-based UI (not Compose).
- Native llama.cpp is pinned to `7b923e60af99239b876f33c192b736623ab573cf`; ABI currently `arm64-v8a`; NDK `27.2.12479018`; minSdk 26; compileSdk 35.
- Native inference currently uses `CONTEXT_TOKENS=1024`, `MAX_PROMPT_TOKENS=768`, `MAX_BATCH_TOKENS=256`, `MAX_GENERATION_TOKENS=512`; context is clamped to 512–1024, threads to 1–4, and KV memory is cleared for each generation.
- `LocalModelDispatcher` serializes access to the single JNI context. `LlamaBridge` exposes token/status events.
- `LocalModelCatalog` scans installed GGUF models and selects specialists using model names. `ModelsActivity` currently offers Qwen2.5 3B Instruct Q4_K_M (~1.9 GB); its existing Research/non-commercial license notice must remain accurate.
- `MainActivity` handles voice/device command parsing and memory/plan logic before local model dispatch. Preserve this ordering.
- Vosk speech recognition, local camera analysis, and Android TextToSpeech already exist. `SentenceChunker` and queued TTS support sentence-by-sentence speech.
- The current native build uses a portable ARM64 baseline: `GGML_NATIVE=OFF`, `GGML_OPENMP=OFF`, `GGML_LLAMAFILE=OFF`, `LLAMA_OPENSSL=OFF`, tests/examples/server/common disabled.
- The Helio G99 has a heterogeneous 2+6 CPU topology. Do not force a global ISA such as `-march=armv8.2-a+dotprod+fp16` unless runtime support is proven across every core used by the process.

## Approaches considered

### 1. One fixed model and fixed settings for every phone

Simplest to ship and test, but wastes flagship hardware and risks memory pressure on lower-end devices. Rejected because PocketMindRF is intended for a broad user base.

### 2. Fixed RAM buckets with one model per bucket

Easy to explain, but RAM is not enough to predict inference capability. Android may report total memory while only a fraction is available; CPU, memory bandwidth, thermal behavior, context length, and backend support materially affect the result. Keep tier labels only as user-facing presets, not as the selection algorithm.

### 3. Capability-based adaptive model and runtime profiles (selected)

Build a local capability profile, estimate model memory requirements, filter compatible installed models, then select a safe profile using available RAM, CPU topology/features, backend support, thermal/power state, and optional benchmark results. Use conservative fallback rules and allow manual override. This best balances broad device support, predictable memory use, and the ability to benefit from high-end hardware.

## Proposed design

### A. Device capability profiler

Create a platform layer that collects only locally available device information:

- Android memory class and large-memory class where supported; total RAM where accessible; current available memory via Android system APIs.
- ABI and CPU information from supported Android APIs and safe system interfaces. Avoid depending on privileged access or fragile parsing of undocumented fields.
- Processor count and core topology where reliably available; treat frequency as advisory because it is dynamic and often restricted.
- Supported native acceleration/backend capabilities discovered from the actual packaged runtime, not guessed from the chipset marketing name.
- Thermal status through Android thermal APIs where available; battery saver and power mode.
- App-specific memory budget and current model/context allocation.

Return a structured `DeviceCapabilityProfile` with confidence/unknown values. Never require location, contacts, microphone, or network permission for profiling. Do not upload or persist hardware fingerprints; store only the local profile needed for the current selection.

### B. Model manifest and local model manager

Replace filename-only assumptions with a validated manifest for each installed model:

- Stable model ID, display name, architecture/family, role (general/chat/specialist), local file URI/path, file size, SHA-256, quantization, parameter count, supported context, tokenizer/chat template metadata, license name and source, and estimated minimum/comfortable memory.
- Validate file readability, GGUF metadata, supported architecture, and hash when importing. An incomplete or invalid model must never become the active model.
- Show model license and source before activation. Preserve the existing non-commercial license warning for the current Qwen2.5 3B artifact. Only add models whose redistribution and commercial-use terms are verified.
- Support import from Android's Storage Access Framework; copy or retain a stable app-managed reference safely. Never scan unrelated private folders or request broad storage access.
- Provide model removal with confirmation and show which model is currently active.
- Keep model metadata separate from model binaries; model files are not bundled into the APK by default because that would make installation impractically large.

### C. Adaptive model selector and runtime profiles

Selection pipeline:

1. Detect the device profile and current available memory.
2. Exclude models that are unsupported, corrupt, unlicensed for the intended distribution, or above the conservative memory budget.
3. Estimate model weight memory plus KV cache, compute buffers, JNI/native overhead, and Android/app headroom. Use measured values from prior successful local loads when available.
4. Prefer the strongest model that fits the current safe budget, not the largest model that might barely load.
5. Choose a runtime profile for context length, decode threads, batch threads, batch/ubatch sizes, and generation limits.
6. If model loading fails with an allocation/resource error, release partial allocations, lower the profile once, and offer a smaller compatible model. Do not endlessly retry.
7. Re-evaluate after meaningful changes (model import/removal, app foreground/background, thermal state, low-memory callback), not on every token.

Expose a simple user setting: **Automatic / Manual**. Automatic shows the chosen model and a short reason (for example, “fits available memory; CPU profile: 8 cores”). Manual allows selecting any model that passes safety checks. Do not let manual mode bypass hard memory and compatibility limits.

The RAM bands in product copy are only rough guidance:
- 4–6 GB devices: begin with 1–2B quantized models.
- 8–12 GB: evaluate 2–4B models.
- 16–20 GB: evaluate 7–9B models.
- 24 GB+: evaluate 12–14B+ models.
Actual selection must be based on the live memory budget and benchmark results. Large models may still be too slow on a device with many CPU cores but low memory bandwidth or no accelerator.

### D. Runtime tuning and native engine

- Keep a portable ARM64 baseline and do not globally raise the ISA baseline. Investigate runtime-dispatched kernels only if supported by the pinned llama.cpp revision and safely packaged.
- Make context, threads, batch, ubatch, and generation limits explicit profile inputs instead of constants shared by every device.
- Select threads conservatively using performance cores/topology where reliably available. Do not assume all reported cores are equally fast; allow a safe fallback when topology is unknown.
- Account for thermal throttling and battery saver by reducing concurrency or choosing a lower-power profile. Do not oscillate settings rapidly.
- Set context according to both model support and estimated KV-cache budget. Never use a fixed 1024-token ceiling for every device if the model/runtime can safely support more; equally, do not allocate a large context just because the device has high total RAM.
- Keep batch/ubatch sizes bounded by available memory and the pinned llama.cpp API.
- Investigate prompt-prefix KV reuse only after validating the exact pinned revision's memory/sequence APIs. Maintain token-to-cache bookkeeping; invalidate on model change, context overflow, cancellation inconsistency, prompt divergence that cannot be safely truncated, or any native error. If safe truncation cannot be proven, clear the KV cache.
- Ensure cancellation remains responsive and JNI calls cannot deadlock model switching/unloading.
- Add a native capability query so Kotlin can distinguish compiled/available backends from guessed hardware support.

### E. Human-friendly personality and conversation orchestration

Keep the assistant personality outside model-specific code:

- A versioned system prompt defines natural, respectful, conversational Russian by default; direct answers; context-aware follow-ups; no repetitive canned greetings; clear uncertainty; and concise explanations unless detail is requested.
- Use model-family-specific chat templates/tokenization metadata, but keep the same personality and orchestration contract.
- Separate system instructions, recent turns, retrieved local memories, and current user input. Apply token-budgeting before generation.
- Keep command parsing and safety checks before LLM dispatch. The LLM may propose a supported action, but deterministic Kotlin code validates arguments and asks for confirmation for sensitive actions.
- Preserve the same assistant identity when switching models; explain when a smaller model may give less capable answers rather than changing persona.

### F. Local memory

- Store memory in app-private local storage/database only; no network sync.
- Separate explicit user-approved durable facts from recent conversation history and derived summaries.
- Provide controls to inspect, edit, and delete saved memories and clear conversation history.
- Retrieve only relevant memories for the current turn and include them within a bounded token budget.
- Avoid storing passwords, authentication secrets, payment credentials, or other sensitive information. Do not infer or save sensitive traits.
- Keep memory retrieval deterministic and testable; model-generated memory candidates require user approval before becoming durable facts.

### G. Existing local modalities and device actions

- Keep Vosk speech-to-text and camera analysis local. Do not introduce a network dependency or upload raw audio/images.
- Continue using Android TextToSpeech and the existing sentence chunker for streamed output.
- Preserve existing voice/device action parsing before general model generation.
- Require confirmation for sensitive or irreversible actions; never let model output execute arbitrary code or shell commands.
- If a model is unavailable, speech recognition, camera features, and deterministic device commands should still fail independently and report a clear status.

### H. Offline and privacy behavior

- Remove the proposed provider settings, API-key storage, cloud mode selector, and remote SSE client from this feature branch.
- The assistant runtime must make no network requests. Model import is local-file based. Existing network permission may be removed only after checking whether unrelated app functionality still requires it.
- Do not claim the entire app has zero network behavior until every existing dependency and feature is audited. For this feature, no assistant, memory, inference, speech, or vision data may leave the device.
- No cloud fallback, hidden telemetry, or silent model download.

### I. User experience

- Model screen shows installed models, size, quantization, license, role, and whether the model is active.
- A compact “Brain status” area shows Automatic/Manual, selected model, estimated resource fit, current context profile, and warnings such as “high load” or “model too large”.
- On first launch with no model installed, explain how to import a compatible GGUF file and provide a clear empty state. Do not make an internet download appear mandatory.
- Advanced diagnostics (threads, context, batch, backend) remain optional and are not exposed as confusing defaults to ordinary users.
- When changing models, preserve conversation and memory data but start a fresh native context; never reuse KV state across different model files.

## Testing and verification

### Unit tests

- Capability profile parsing with missing/unknown values and heterogeneous core counts.
- Model manifest validation, file hash mismatch, unsupported architecture, license metadata, and import interruption.
- Memory estimator boundaries, KV-cache budget, and selector decisions under low/fragmented available memory.
- Adaptive profile selection for 4/6/8/12/16/20/24+ GB examples without treating those bands as guarantees.
- Fallback after model-load allocation failure and no repeated retry loop.
- Prompt assembly/token budgeting, personality prompt invariance across models, and memory retrieval limits.
- User confirmation and deterministic validation for device actions.
- Verify no network client/provider path is invoked by assistant runtime.

### Device and integration tests

- Mandatory baseline: Galaxy A15 / Helio G99 / 8 GB RAM; measure model load time, prompt prefill, decode tokens/sec, peak app memory, thermal behavior, and sustained session stability.
- Test at least one low-memory device profile and one high-memory device (20–24+ GB) before claiming adaptive selection works across the range. If physical devices are unavailable, use instrumentation/mocked capability profiles and label results as simulated.
- Test model import, hash verification, corrupt/incomplete model rejection, switching, unloading, and low-memory recovery.
- Verify offline behavior with network disabled at OS level during inference, speech, vision, memory, and device actions.
- Run JVM tests, native build, Android debug/release builds, and instrumentation tests on the pinned NDK/CMake/llama.cpp revision.
- Record actual benchmark results per device/model/quantization. Do not infer measured speed from core count or RAM.

## Rollout sequence

1. Write tests and implement capability profile + model manifest without changing inference behavior.
2. Add safe automatic/manual selection and explainable model status.
3. Generalize JNI runtime parameters and memory-pressure recovery.
4. Add local GGUF import, validation, and license-aware model catalog.
5. Integrate model-independent personality and bounded local memory.
6. Verify existing Vosk, camera, TTS, and device actions remain local and functional.
7. Benchmark the A15 baseline and a high-memory Android device; tune profiles from measured results.

## Open implementation decisions for the plan

- Exact compatible model candidates and pinned source revisions must be verified before adding catalog entries. Qwen3 1.7B may be evaluated as a conversational candidate, but it is not approved as a bundled/default model until the exact GGUF quantization, tokenizer/template behavior, license, source revision, and on-device memory/performance are validated.
- Initial per-device thread/context/batch values are benchmark-derived, not hardcoded from RAM buckets.
- Native KV-cache reuse is conditional on proven support in the pinned llama.cpp commit; safe cache clearing is the fallback.
- Multi-ABI support beyond the current arm64-v8a target is a separate release decision; the architecture should not assume all Android phones are ARM64 without an explicit product decision.
