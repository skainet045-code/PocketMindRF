# Hybrid brain and Helio G99 performance design

Date: 2026-12-24
Repository: `skainet045-code/PocketMindRF`
Base: `feat/android17-arm64-llama-vosk` at `caa936652656ba83c787fe1ebce9c4c5bb816e48`

## Intent

Add an explicit hybrid inference mode to PocketMindRF while improving local inference on the Samsung Galaxy A15 / MediaTek Helio G99. Offline remains the default and all existing on-device capabilities (Vosk recognition, local camera analysis, device actions, and Android TTS) remain available in both modes. Online inference is opt-in and sends text to the configured provider only after the user chooses it.

## Goals

- Improve local llama.cpp throughput without making the APK depend on optional CPU instructions that may be absent on one of the phone's CPU cores.
- Reuse the unchanged prefix of a prompt in the native KV cache between consecutive turns, rather than clearing all context every turn.
- Use a modest memory-conscious local profile: context 1024, decode threads 4, batch threads 6, batch size 512, subject to native API/build validation.
- Offer Qwen2.5 1.5B Instruct Q4_0 as a smaller downloadable local model alongside the existing Qwen2.5 3B entry.
- Add Offline / Online mode selection and editable OpenAI-compatible endpoint, model, and API key settings. Online is disabled by default.
- Route both local and online generated text through the existing sentence chunker and Android TextToSpeech queue so speech begins sentence-by-sentence while generation continues.
- Keep device-action parsing/execution and local camera processing on-device.

## Non-goals

- No forced `-march=armv8.2-a+dotprod+fp16` for all native objects.
- No enabling OpenMP without proving the NDK runtime is packaged and loaded correctly.
- No upload of camera images, audio, Vosk transcripts, or device state by default. Online requests contain text prompt/context only.
- No automatic provider fallback, no automatic switch to cloud, and no remote execution of device actions.
- No claim that GigaChat is a drop-in OpenAI Chat Completions service. A generic compatible endpoint can be configured; provider-specific OAuth support is a separate adapter.
- No persistent cloud conversation history beyond the messages explicitly assembled for the current request.

## Current architecture and constraints

- Native llama.cpp is pinned to `7b923e60af99239b876f33c192b736623ab573cf`; Android ABI is `arm64-v8a`, NDK `27.2.12479018`, minSdk 26.
- Gradle already includes OkHttp 4.12.0 and coroutines.
- `LocalModelDispatcher` serializes access to the single JNI context. `LlamaBridge` currently limits context to 1024 and threads to 4; JNI currently uses batch size 256 and clears KV memory for every generation.
- `SentenceChunker` and `AssistantTts.speakQueued` already support sentence-level streaming with `TextToSpeech.QUEUE_ADD`; wire cloud token events into this same path rather than introducing a second TTS implementation.
- `MainActivity` currently handles local voice/device commands before local model dispatch; preserve this ordering before any provider request.

## Approaches considered

1. **Aggressive global ISA flags + OpenMP.** Compile all sources with `-O3 -march=armv8.2-a+dotprod+fp16` and enable `GGML_OPENMP`. This may be fast on a compatible core but raises the instruction baseline and introduces an Android OpenMP runtime/packaging risk. Rejected for a heterogeneous mobile CPU and portable APK.
2. **Portable baseline with runtime-selected optimized kernels where supported (selected).** Keep `GGML_NATIVE=OFF`, do not add global `-march`, retain `GGML_OPENMP=OFF`, and investigate the pinned llama.cpp revision's supported CPU variant / KleidiAI mechanism. Enable runtime-selected variants only if the pinned source supports them and their shared backend libraries can be packaged and loaded on Android. Otherwise ship the portable baseline. This avoids illegal instructions and unresolved OpenMP runtime failures.
3. **Baseline-only tuning.** Keep the current portable native build and focus on thread/batch settings plus KV reuse. This is the simplest fallback if dynamic CPU backends are not practical in the current Gradle/NDK packaging setup, but may leave available Helio G99 instructions unused.

Selected approach: #2, with #3 as the fallback. Official llama.cpp Android build guidance advises against global `-march` for portable builds and uses `GGML_OPENMP=OFF`; runtime backend dispatch is preferred over raising the baseline ISA.

## Proposed behavior and implementation

### Local native inference

- Set release optimization to `-O3` using target-scoped CMake compile options for PocketMind's JNI code and the llama.cpp targets only where compatible with the pinned build. Do not override the compiler's ARM64 baseline.
- Inspect the pinned source before enabling `GGML_CPU_ALL_VARIANTS`, `GGML_BACKEND_DL`, or KleidiAI. If compatible with this revision, add the minimum required backend targets and package every required shared object into the APK; add an Android runtime smoke test. If not, keep portable CPU backend and document the limitation.
- Configure requested runtime values: `n_ctx=1024`, `n_batch=512`, `n_threads=4`, `n_threads_batch=6`. Keep `n_ubatch` at a memory-safe value (initially 256) unless the pinned llama.cpp API and device memory tests justify increasing it. Clamp values to safe native limits.
- Implement native prompt-prefix reuse: retain the token sequence represented by the active KV cache; tokenize the next full prompt; compute the longest common prefix; remove KV entries from the first changed position using the pinned API; decode only the suffix; append successfully decoded generation tokens to the retained sequence. Clear cache on model unload/replacement, embedding-mode switch, cache inconsistency, or context overflow. Keep sampler state per request. Do not reuse cache across different model files.
- Add native unit/instrumentation-level checks for same-prefix continuation, divergent prompt truncation, model switch invalidation, and overflow reset. If the pinned llama.cpp memory API cannot safely truncate/reuse a sequence, fall back to clearing the cache rather than risk corrupted generations.

### Qwen2.5 1.5B download

- Add a model catalog/download entry for `Qwen2.5 1.5B Instruct Q4_0`, file `qwen2.5-1.5b-instruct-q4_0.gguf`, with verified SHA-256 `dcd819ff094852c38faba6873d8ff0c9d51eadb2844539e52042ae5d647bbfdb`.
- Use the official Hugging Face repository and a pinned revision once its exact commit is confirmed. Official file size is about 1.07 GB (not 950 MB). License: Apache-2.0.
- Display a concise “Turbo for Helio G99” label as a device-targeted preset, not a promise of measured speed. Keep the existing 3B model entry and its license notice intact.
- Verify download length/hash before marking a model installed or selecting it.

### Hybrid provider and settings

- Add a small provider abstraction emitting the existing `GenerationEvent.Token` / `GenerationEvent.Status` flow shape. The local implementation delegates to `LocalModelDispatcher`; the remote implementation uses OkHttp against an OpenAI-compatible `POST /chat/completions` endpoint with SSE streaming.
- Support configurable base URL, model name, and bearer API key. Include presets only for endpoints that implement the OpenAI Chat Completions streaming contract (for example OpenRouter and DeepSeek); leave base URL/model editable. Treat GigaChat as a separate integration unless a compatible gateway is configured.
- Default mode is Offline. Selecting Online requires a configured endpoint, model, and key; show a validation message instead of silently falling back.
- Store the API key encrypted using an AES/GCM key held by Android Keystore; persist only ciphertext and IV in app-private storage. Never log key material. Do not use deprecated `EncryptedSharedPreferences`.
- Configure connect/read/call timeouts, reject non-HTTPS remote endpoints except explicitly local development endpoints, handle HTTP errors and malformed SSE events, and cancel the OkHttp call when the coroutine/stream is cancelled.
- Show a persistent but unobtrusive Online privacy notice when active. Send only the text prompt/context needed for the current answer. No raw image or audio payloads.
- Keep local command parsing and confirmation flows ahead of provider dispatch. A command that maps to `DeviceActionExecutor` must not be sent to the cloud.

### Streaming TTS

- Reuse `SentenceChunker` and `AssistantTts.speakQueued` for both providers. Feed every provider token into the same chunker; enqueue completed sentences immediately with `QUEUE_ADD`; flush the remainder once generation completes.
- Preserve cancellation semantics and do not flush partial text as a complete sentence when the user stops generation unless existing UX explicitly expects it.
- Add tests that split punctuation across token fragments and verify that sentence chunks are emitted once and in order.

### UI

- Add an obvious top-level Offline / Online mode control and a settings entry for provider URL, model, and API key.
- Show Online mode state and a clear notice that the current text request is sent to the selected provider. Keep the existing Models and Status entry points.
- Do not expose or display the stored API key after save; provide replace/clear actions.

## Security and privacy

- API key must never enter logs, crash messages, analytics, or model prompts.
- The app must not silently switch modes or transmit data when Offline is selected.
- Remote provider receives only the request text/context; image/audio remain local.
- TLS verification remains enabled. No permissive trust manager or hostname verifier.

## Verification

- Run existing JVM unit tests and add tests for provider SSE parsing, provider configuration validation, sentence streaming, model catalog metadata, and prompt-prefix cache bookkeeping.
- Build debug and release APKs with the pinned NDK/CMake/llama.cpp revision.
- Verify APK contains only intended native libraries; verify dynamic backend load path if enabled.
- Check Android manifest network permissions and cleartext policy.
- On actual Helio G99 hardware, measure cold load, prompt prefill, tokens/sec, peak memory, and sustained thermal behavior for 1.5B Q4_0 and 3B models. Do not describe performance as measured until device benchmarks exist.
- Verify Online requests with a mock OpenAI-compatible SSE server and confirm cancellation closes the HTTP call; verify Offline mode performs no network request.
