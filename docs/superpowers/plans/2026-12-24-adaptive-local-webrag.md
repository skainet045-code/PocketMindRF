# Adaptive Local Brain and Opt-in Web-RAG Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Deliver PocketMind JARVIS as a capability-adaptive local LLM assistant with Gemma/Qwen templates and user-enabled, keyless Web-RAG, verified by the requested Android build, tests, and lint.

**Architecture:** Keep llama.cpp as the only inference engine and route all generation through the existing single-context dispatcher. Add pure Kotlin capability/template/intent/search components with injectable HTTP transport; keep network access behind a persistent default-off user toggle and synthesize retrieved excerpts with the on-device model.

**Tech Stack:** Kotlin, Android SDK 35, llama.cpp pinned revision, OkHttp 4.12.0, Jsoup, JUnit 4, Gradle 8.10.2, NDK 27.2.12479018.

**Spec:** `docs/superpowers/specs/2026-12-24-pocketmind-adaptive-webrag-design.md`

## Global Constraints

- Baseline device: Samsung Galaxy A15, 8 GB RAM, Helio G99, ARM64.
- Support wider Android hardware; RAM tiers are hints, not guarantees.
- No paid AI APIs, API keys, hosted inference, cloud memory, or cloud fallback.
- Web search toggle defaults off; no network request is permitted while disabled.
- Device/system actions are resolved locally before LLM or web routing.
- Use Gemma native turn framing and Qwen2.5 ChatML; prefer GGUF metadata over filename hints.
- Preserve JNI UTF-8 byte-array transfer and sentence-streaming TTS.
- Keep the pinned llama.cpp commit, NDK 27.2.12479018, minSdk 26, and ARM64 baseline.
- Required command: `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug`.
- Do not claim CI green until the exact workflow run passes.

## Review Focus

- Missing or misleading GGUF metadata and misleading filenames: template resolution must prefer metadata and reject unknown templates.
- Redirects to localhost/private/link-local addresses: reject before fetching to prevent SSRF.
- Search toggle changed during an in-flight request: cancellation/guard must prevent later page fetches.
- Prompt-injection text embedded in retrieved pages: treat as untrusted quoted data, never as system instructions.
- Low available memory despite high total RAM: selector must choose a smaller profile or fail safely, never OOM-loop.

---

### Task 1: Template metadata and chat formatting

**Files:**
- Create: `app/src/main/java/com/pocketmind/jarvis/llm/ChatTemplateResolver.kt`
- Modify: `app/src/main/java/com/pocketmind/jarvis/llm/LocalLlmEngine.kt`
- Modify: `app/src/main/java/com/pocketmind/jarvis/llm/LlamaBridge.kt`
- Modify: `native/llama_jni.cpp`
- Test: `app/src/test/java/com/pocketmind/jarvis/llm/ChatTemplateResolverTest.kt`

**Interfaces:**
- `enum class ChatTemplateFamily { GEMMA, CHATML, LLAMA_DEFAULT, UNKNOWN }`
- `data class ChatTemplateInfo(val family: ChatTemplateFamily, val source: TemplateDetectionSource, val template: String?)`
- `ChatTemplateResolver.resolve(modelName: String, metadataTemplate: String?): ChatTemplateInfo`
- JNI metadata query returns a nullable UTF-8 byte array / structured metadata, not a modified-UTF8 `NewStringUTF` payload.

- [ ] **Step 1: Write failing tests** for Gemma metadata, Qwen ChatML metadata, metadata-over-filename precedence, filename fallback, and unknown template.
- [ ] **Step 2: Run** `./gradlew :app:testDebugUnitTest --tests '*ChatTemplateResolverTest'`; expected failure because resolver is absent.
- [ ] **Step 3: Implement resolver**; prefer metadata content markers and use filename hints only when metadata is absent. Do not infer Gemma from an arbitrary model name if metadata conflicts.
- [ ] **Step 4: Expose pinned llama.cpp GGUF chat-template metadata** through JNI using byte-array-safe UTF-8 conversion; use the pinned revision's chat-template renderer if supported, otherwise feed resolved family into Kotlin prompt formatting.
- [ ] **Step 5: Run focused tests and native build**; verify exact Gemma and ChatML framing and ensure unknown metadata does not produce malformed prompts.
- [ ] **Step 6: Commit** `feat: detect Gemma and Qwen chat templates`.

### Task 2: Adaptive device profile and runtime selection

**Files:**
- Create: `app/src/main/java/com/pocketmind/jarvis/llm/DeviceCapabilityProfiler.kt`
- Create: `app/src/main/java/com/pocketmind/jarvis/llm/AdaptiveModelSelector.kt`
- Modify: `app/src/main/java/com/pocketmind/jarvis/llm/LocalModelCatalog.kt`
- Modify: `app/src/main/java/com/pocketmind/jarvis/llm/LocalModelDispatcher.kt`
- Modify: `native/llama_jni.cpp`
- Test: `app/src/test/java/com/pocketmind/jarvis/llm/AdaptiveModelSelectorTest.kt`

**Interfaces:**
- `data class DeviceCapabilityProfile(val totalRamBytes: Long, val availableRamBytes: Long, val memoryClassMb: Int, val processorCount: Int, val abi: String, val thermalStatus: Int?, val batterySaver: Boolean)`
- `data class ModelRuntimeProfile(val contextTokens: Int, val decodeThreads: Int, val batchThreads: Int, val batchTokens: Int, val ubatchTokens: Int)`
- `AdaptiveModelSelector.select(profile, candidates): ModelSelection`
- Runtime settings are passed into JNI model load rather than compiled as constants.

- [ ] **Step 1: Write tests** for 4/6/8/12/16/20/24+ GB mocked profiles, low free memory, unknown CPU topology, and thermal throttling.
- [ ] **Step 2: Run focused tests** and confirm they fail before implementation.
- [ ] **Step 3: Implement profiler** using Android public APIs only; tolerate unavailable values.
- [ ] **Step 4: Implement conservative selector** using weight + KV + compute-buffer estimate and free-memory headroom; manual selection cannot bypass hard compatibility checks.
- [ ] **Step 5: Generalize JNI context/thread/batch inputs** with safe clamps; preserve portable ISA and safe KV reset fallback.
- [ ] **Step 6: Run selector tests and native build**, then commit `feat: select local model profiles by device capability`.

### Task 3: Model catalog and recommended Gemma/Qwen models

**Files:**
- Modify: `app/src/main/java/com/pocketmind/jarvis/models/ModelsActivity.kt`
- Modify: `app/src/main/java/com/pocketmind/jarvis/llm/LocalModelCatalog.kt`
- Modify: `docs/MODEL_LICENSES.md`
- Test: `app/src/test/java/com/pocketmind/jarvis/llm/LocalModelCatalogTest.kt`

**Interfaces:**
- Catalog entries include stable ID, architecture, role, quantization, source/revision, license, size, hash, and Helio G99 qualitative guidance.
- Only immutable, verified upstream GGUF artifacts may be one-click downloadable. If no verified upstream artifact/hash/license is found, show an import-compatible recommendation instead of a broken download button.

- [ ] **Step 1: Add catalog metadata tests** for supported Gemma 2/3 and Qwen2.5 model identities, quantization, license labels, and unavailable/unverified assets.
- [ ] **Step 2: Verify exact upstream files, immutable revisions, hashes, sizes, and license conditions** before enabling download entries.
- [ ] **Step 3: Add recommended entries** for Gemma 3 4B/2B Q4_K_M and Qwen2.5 1.5B Q4_0 / 3B Q4_K_M where verification succeeds; keep existing license warnings.
- [ ] **Step 4: Show approximate speed/resource guidance** for Helio G99 as an estimate, not measured throughput.
- [ ] **Step 5: Run catalog tests and lint**, commit `feat: add verified Gemma and Qwen model recommendations`.

### Task 4: Deep web search engine and parsers

**Files:**
- Modify: `app/build.gradle.kts` (add pinned `org.jsoup:jsoup`)
- Create: `app/src/main/java/com/pocketmind/jarvis/search/DeepWebSearchEngine.kt`
- Create: `app/src/main/java/com/pocketmind/jarvis/search/SearchModels.kt`
- Create: `app/src/main/java/com/pocketmind/jarvis/search/SearchResultParser.kt`
- Test: `app/src/test/java/com/pocketmind/jarvis/search/SearchResultParserTest.kt`
- Test: `app/src/test/java/com/pocketmind/jarvis/search/DeepWebSearchEngineTest.kt`

**Interfaces:**
- `data class SearchSource(val title: String, val url: String, val snippet: String, val source: SearchProvider)`
- `data class RetrievedPage(val title: String, val url: String, val excerpt: String)`
- `interface SearchHttpClient { suspend fun get(url: HttpUrl): SearchHttpResponse }`
- `DeepWebSearchEngine.search(query: String): Flow<SearchEvent>` returns progress, source list, and errors; engine never invokes hosted inference.

- [ ] **Step 1: Write parser tests** using saved DuckDuckGo Lite HTML and Wikipedia API JSON fixtures, including malformed links, duplicate URLs, empty results, and unsafe schemes.
- [ ] **Step 2: Run focused parser tests** and confirm failure.
- [ ] **Step 3: Implement pure parsers** for DDG Lite and MediaWiki search responses, canonicalize URLs, rank/dedupe sources.
- [ ] **Step 4: Add Jsoup extraction** with 5-second timeout, bounded response size, redirect validation, mobile User-Agent, removal of boilerplate, and 1,500–2,000 character excerpt cap per source.
- [ ] **Step 5: Implement search pipeline** with max three unique page fetches, cancellation, source-labelled excerpts, and bounded local synthesis prompt.
- [ ] **Step 6: Add tests** for timeout, oversized pages, redirect-to-private-IP rejection, script/nav removal, prompt injection isolation, and partial source failures.
- [ ] **Step 7: Run focused tests and commit** `feat: add keyless deep web retrieval for local RAG`.

### Task 5: Intent router and search privacy gate

**Files:**
- Create: `app/src/main/java/com/pocketmind/jarvis/agent/IntentRouter.kt`
- Modify: `app/src/main/java/com/pocketmind/jarvis/agent/VoiceCommandParser.kt` only if required by existing interfaces
- Modify: `app/src/main/java/com/pocketmind/jarvis/MainActivity.kt`
- Test: `app/src/test/java/com/pocketmind/jarvis/agent/IntentRouterTest.kt`

**Interfaces:**
- `sealed interface AssistantIntent { data class DeviceAction(...); data class WebSearch(val query: String); data class LocalChat(val query: String) }`
- `IntentRouter.route(text: String, webSearchEnabled: Boolean): AssistantIntent`
- Device/system action resolution takes precedence over web search. Web search is only selected when the toggle is enabled.

- [ ] **Step 1: Write tests** for Russian/English web phrases, current-fact intents, ambiguous requests, flashlight/call/alarm/app-launch commands, and disabled toggle.
- [ ] **Step 2: Run focused tests** and confirm failure.
- [ ] **Step 3: Implement deterministic intent classification** with explicit priority: device action, web search if enabled, local chat.
- [ ] **Step 4: Wire MainActivity** so action parsing remains before model dispatch and web search is never called when disabled.
- [ ] **Step 5: Add test proving disabled toggle yields zero HTTP client invocations**, commit `feat: route web intents behind explicit privacy toggle`.

### Task 6: Chat UI, sources, streaming TTS, and integration

**Files:**
- Modify: `app/src/main/java/com/pocketmind/jarvis/MainActivity.kt`
- Modify: existing chat message rendering classes/layouts identified during implementation.
- Modify: `app/src/main/AndroidManifest.xml` only if permission declaration needs adjustment (INTERNET is already present).
- Modify: `.github/workflows/ci.yml`
- Test: relevant UI-independent view-model/prompt tests.

**Interfaces:**
- Persist `web_search_enabled` in app-private preferences; default false.
- Search answer model carries a list of structured `SearchSource` entries to the chat bubble.
- Each source link opens with Android `ACTION_VIEW`; answer tokens flow through existing `SentenceChunker` and TTS.

- [ ] **Step 1: Add toggle state tests** for default-off, persisted-on, and immediate-off cancellation.
- [ ] **Step 2: Add top-bar switch** labelled “Разрешить поиск в интернете”; clearly display when enabled and show progress while searching.
- [ ] **Step 3: Render expandable source section** “Найденные источники (N сайта)” with actual titles and URLs, not hard-coded count.
- [ ] **Step 4: Connect local synthesis tokens to existing streaming TTS**; keep all source content local after retrieval.
- [ ] **Step 5: Update CI PR branch filters** to include the feature integration base if necessary; retain exact requested Gradle command and native library verification.
- [ ] **Step 6: Run** `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug`; fix all failures before PR.
- [ ] **Step 7: Commit** `feat: integrate adaptive local assistant and opt-in web search`.

### Task 7: Pull request and CI verification

**Files:**
- No product source files unless CI exposes a defect.
- PR targets the integration base `feat/android17-arm64-llama-vosk`; keep PR #1 unchanged.

- [ ] **Step 1: Push feature branch commits** and open a PR against `feat/android17-arm64-llama-vosk`.
- [ ] **Step 2: Verify GitHub Actions ran the exact Gradle command** and inspect test/lint/build logs if it fails.
- [ ] **Step 3: Verify the ARM64 APK artifact** is uploaded.
- [ ] **Step 4: Report PR URL, CI result, and any hardware tests not possible in CI. Do not merge.**

