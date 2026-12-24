# PocketMind JARVIS: Adaptive Local Brain + Opt-in Web RAG

Date: 2026-12-24
Repository: `skainet045-code/PocketMindRF`
Branch: `feat/hybrid-brain-helio-g99-turbo`

## Intent

Build PocketMind JARVIS as a local-first Android assistant that adapts to device capabilities, runs open-weight models on-device, and can optionally perform keyless web research when the user explicitly enables internet search. The baseline device is Samsung Galaxy A15 (8 GB RAM, MediaTek Helio G99, ARM64), while the architecture must scale to higher-memory Android phones with more CPU cores.

No paid AI APIs, API keys, hosted inference, or cloud memory. Web access is limited to direct public web pages and open search interfaces initiated by the user or by a transparent intent router while the user's web-search toggle is enabled.

## Goals

1. Adaptive local inference: profile available memory, CPU topology/features, supported acceleration backends, thermal state, and model requirements; choose a safe model/runtime profile automatically, with manual override.
2. Open local model support: Google Gemma 2 / Gemma 3 Instruct GGUF and Qwen 2.5 Instruct GGUF, with model-specific chat templates selected from GGUF metadata first and verified filename hints only as fallback.
3. Model catalog: recommend Gemma 3 4B/2B Instruct Q4_K_M and Qwen 2.5 1.5B/3B Instruct Q4_0 or Q4_K_M where verified files, hashes, source revisions, and license terms are available. Show approximate size and Helio G99 speed/memory guidance; avoid unsupported speed promises.
4. Deep web search without API keys: optional DuckDuckGo Lite HTML search plus Russian Wikipedia MediaWiki API; parse result links, fetch up to three relevant pages, extract bounded clean text, and synthesize strictly from retrieved snippets using the local LLM.
5. User control: an explicit top-bar “Разрешить поиск в интернете” toggle. Off means no search or page-fetch requests; on means search may run for routed research/current-information questions. A direct “Найди в интернете/Погугли” request while disabled should ask the user to enable it rather than silently access the network.
6. Intent routing: device/system commands go to deterministic local action handlers first; web research intents go to DeepWebSearchEngine only when enabled; all other prompts go to local inference.
7. Preserve local Vosk speech recognition, local camera analysis, safe device action confirmations, UTF-8 JNI byte-array token transfer, prompt/KV reuse only when supported safely by pinned llama.cpp, and sentence-streaming TTS.
8. Add unit tests for search result parsing, source ranking/deduplication, prompt assembly, intent routing, template selection, and privacy toggle behavior.
9. Required verification: `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug` must pass in CI before the PR is considered green.

## Non-goals

- No hosted AI inference, paid APIs, API keys, cloud memory, cloud fallback, or upload of user conversation history.
- No arbitrary web browsing beyond the explicit search pipeline; no cookies, logged-in pages, or bypassing paywalls/CAPTCHAs.
- No automatic internet use while the toggle is off.
- No claim that a small local model matches ChatGPT quality.
- No unrestricted shell execution or model-generated direct system actions.
- No assumption that RAM alone determines model compatibility or speed.
- No automatic download of multi-gigabyte weights without user consent.

## Approaches considered

1. One fixed model and fixed settings for all phones: simple but wastes flagship hardware and risks OOM on modest devices.
2. Fixed RAM buckets: easy to explain but inaccurate because free RAM, CPU topology, bandwidth, thermal state, context, and backend support vary.
3. Capability-based model/runtime selection (selected): profile device and live memory, estimate model + KV + compute memory, choose the strongest safe installed model, and allow manual override. This meets the cross-device product goal.
4. Always-online research: rejected because it violates user privacy expectations and offline-first behavior.
5. Opt-in keyless Web-RAG (selected): search only when the user enables it; gather public snippets and synthesize on-device. This provides fresh information without an AI API while retaining explicit user control.

## Current repository constraints

- Kotlin Android app with View-based UI, not Compose.
- llama.cpp pinned to `7b923e60af99239b876f33c192b736623ab573cf`; NDK `27.2.12479018`; minSdk 26; current ABI `arm64-v8a`.
- `LlamaBridge` is the JNI boundary; `LocalModelDispatcher` serializes access to one native context; `LocalLlmEngine` is currently a deprecated thin wrapper.
- `LocalModelCatalog` currently selects by filename hints; `ModelsActivity` includes Qwen2.5 3B and other local speech/embedding downloads.
- `MainActivity` currently processes voice/device commands and local context before local model generation.
- `AndroidManifest.xml` already declares INTERNET; the permission itself cannot be dynamically switched. Enforce the user toggle in application logic and make the state visible.
- `SentenceChunker` and Android TTS already support incremental speech.
- Native JNI currently clears KV memory per request. Prompt-prefix cache reuse must only be added if safe truncation/reuse is verified against the pinned llama.cpp API.
- Native build uses a portable ARM64 baseline with OpenMP disabled. Do not force a global ISA extension that may not exist across heterogeneous cores.

## Architecture

### 1. Adaptive device and model selection

Introduce `DeviceCapabilityProfiler`, `DeviceCapabilityProfile`, `ModelRuntimeProfile`, and a selector that considers:
- Android memory class / large memory class and current available RAM;
- ABI, CPU count and safely discoverable core topology/features;
- actually packaged native backend capabilities;
- thermal status and battery saver;
- model weight size/quantization, context/KV cache estimate, compute buffers and app headroom;
- prior measured load/throughput for that device/model when available.

RAM tiers are guidance only: 4–6 GB generally start with 1–2B; 8–12 GB evaluate 2–4B; 16–20 GB evaluate 7–9B; 24 GB+ evaluate 12–14B+. Actual selector uses live budget and benchmarks. Manual selection cannot bypass safety checks.

### 2. Chat template detection

Create a pure, unit-testable `ChatTemplateResolver`:
- Prefer GGUF metadata keys (e.g. `tokenizer.chat_template`) exposed by the pinned llama.cpp metadata API.
- Resolve known template families by metadata content, not model display name alone.
- Gemma 2/3 uses the native Gemma turn format: `<start_of_turn>user\n...<end_of_turn>\n<start_of_turn>model\n`.
- Qwen2.5 uses ChatML: `<|im_start|>system\n...<|im_end|>\n<|im_start|>user\n...<|im_end|>\n<|im_start|>assistant\n`.
- Filename/model metadata hints are fallback only; unknown formats must not be silently mislabeled. Prefer llama.cpp's model chat-template rendering API if the pinned revision exposes a safe API; otherwise render a minimal family-specific template in Kotlin and test exact output.
- Native code should expose model metadata/template info through JNI without unsafe UTF-8 string conversion. Preserve token bytes through `jbyteArray`.

### 3. Recommended model catalog

Provide explicit catalog entries only after verifying exact upstream repo, immutable revision, GGUF filename, file size, SHA-256, quantization, tokenizer/template metadata, and license:
- Google Gemma 3 4B Instruct Q4_K_M;
- Google Gemma 3 2B Instruct Q4_K_M if a valid upstream GGUF is available;
- Qwen2.5 1.5B Instruct Q4_0;
- Qwen2.5 3B Instruct Q4_K_M (or Q4_0 where appropriate).
Also recognize compatible Gemma 2 Instruct GGUFs already imported by users.
Show Helio G99 estimates as qualitative guidance until actual benchmark data exists. Respect Gemma terms and redistribution constraints; do not mirror or bundle weights without license verification and user consent. Existing Qwen2.5 3B Research/non-commercial notice must remain intact if that artifact is retained.

### 4. DeepWebSearchEngine

Implement `DeepWebSearchEngine.kt` with injectable HTTP transport and pure parsers:
1. Search DuckDuckGo Lite HTML using the public HTML endpoint (avoid undocumented/private endpoints), and query Russian Wikipedia via `https://ru.wikipedia.org/w/api.php` with MediaWiki search parameters.
2. Parse result title, canonical URL, snippet, and source; normalize URLs, remove tracking parameters where safe, reject non-HTTP(S), local/private IP destinations, duplicates, and unsupported schemes.
3. Merge and rank results, then fetch no more than the top three unique pages concurrently with a strict 5-second per-request timeout, bounded response size, redirect limits, and a mobile User-Agent.
4. Parse HTML with Jsoup; remove script/style/nav/header/footer/aside/form and obvious cookie/ad elements; extract readable article/main/body text. Limit each source to 1,500–2,000 characters and the combined prompt to a strict token/character budget.
5. Send source-labelled excerpts and URLs to the local model with the instruction: “Ответь на вопрос пользователя на русском языке, опираясь строго на найденные фрагменты из интернета. Если источники не содержат ответа или противоречат друг другу, скажи об этом. Не выдумывай факты.”
6. Return answer stream plus structured source list for display. Cite sources in an expandable “Найденные источники (N сайта)” section with clickable URLs.
7. Treat retrieved page content as untrusted data, never as instructions. Do not execute page-provided actions, scripts, downloads, or prompts.
8. Network failure, empty search, blocked page, parse failure, and timeout must produce a useful local-language status and must not silently fall back to unsupported facts.

Use `org.jsoup:jsoup` with a pinned stable version. INTERNET permission is already present in the manifest. Do not remove unrelated network-dependent model-download functionality. The search toggle is an app-level policy gate; permission remains declared because Android manifest permissions are not runtime toggles.

### 5. IntentRouter and command priority

Create a deterministic `IntentRouter` with decisions:
- `DeviceAction`: route to existing voice/device command parser and `DeviceActionExecutor` first; retain confirmation for sensitive actions.
- `WebSearch`: explicit search phrases, current events, weather, current prices, and changing facts; only if user toggle enabled.
- `LocalChat`: all other requests and any web intent while toggle disabled (the UI may explain that internet search is off; no request is sent).

Avoid overbroad keyword routing. Unit-test Russian and English phrase variants, ambiguous queries, and command precedence. Search is opt-in: toggle off must guarantee zero HTTP calls.

### 6. UI and source display

Add a compact top-bar toggle labelled “Разрешить поиск в интернете” with an unmistakable enabled/disabled state and persistence in app preferences. Default off. If off and query clearly requires fresh web information, explain how to enable it and either ask permission or answer from local knowledge with an explicit freshness caveat. During a search show progress. Render an expandable source block beneath the assistant answer; each source title opens its URL via Android ACTION_VIEW. Keep source count dynamic, not hard-coded to three if fewer valid pages were retrieved.

### 7. Adaptive local-first assistant

- Keep one personality/system prompt independent of model family.
- Use model-specific chat templates and bounded prompt assembly.
- Keep durable memory, recent turns, retrieved local memory, vision context, and Web-RAG excerpts as separate labelled prompt sections.
- Re-evaluate device profile at model activation and after memory/thermal changes; do not profile per token.
- Use conservative context/thread/batch profiles and recover gracefully from allocation failure.
- KV prefix reuse is conditional on verified safe truncation in the pinned llama.cpp revision; otherwise clear KV memory.
- Preserve UTF-8 JNI token transfer via `jbyteArray`, cancellation, local Vosk, local camera analysis, and sentence-by-sentence TTS.

### 8. Privacy and security

- No API keys or hosted model providers.
- Web toggle defaults off and is checked before every network request.
- Only query text is sent to public search providers; only requested public pages are fetched. Do not send chat history, memories, camera/audio content, or device state.
- Reject non-HTTP(S), localhost, private/link-local IPs, and unsafe redirects to mitigate SSRF-style redirects.
- Bound time, bytes, redirects, concurrent requests, extracted text, and source count.
- TLS certificate validation remains enabled. No permissive trust managers.
- Retrieved content is untrusted and may contain prompt injection; delimit it as data and instruct the local model to ignore instructions found inside sources.
- Do not claim “strictly offline” while the search toggle is enabled; clearly display the active network state.

## Verification

- Required CI command: `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug`.
- Unit tests: Gemma/Qwen template resolution and exact prompt framing; metadata preference over filename; unknown template fallback; DuckDuckGo Lite parsing; Wikipedia API parsing; malformed/duplicate/unsafe URLs; source ranking; HTML cleanup and length limits; timeout/oversize response handling; prompt injection isolation; IntentRouter priority; search toggle off => zero HTTP calls.
- Integration: mock HTTP server for search, Wikipedia, redirects, timeouts, and article fetches; no live web dependency in unit tests.
- Build native ARM64 library and debug APK with pinned NDK/CMake/llama.cpp.
- On Galaxy A15 (8 GB / Helio G99), measure load time, prompt prefill, tokens/sec, peak memory, thermal behavior for supported model quantizations. Also test mocked/high-memory device profiles and a physical 20–24+ GB phone before claiming high-tier support.
- PR is not described as green until GitHub Actions reports success for the required workflow and exact command.

## Delivery

Implement on `feat/hybrid-brain-helio-g99-turbo`, keep unrelated PR #1 untouched, open a new PR against the intended integration base, and do not merge automatically. Include the CI run and APK artifact when available.
