# Offline multi-model routing

PocketMind's `all` profile uses one resident GGUF model at a time. The JNI bridge owns a single llama.cpp context, so model switching is serialized and the previous context is closed before another file is loaded. This is intentional for phones with limited RAM.

## Current task profiles

- General chat: the selected local GGUF (Qwen is the default download).
- Translation: a translation instruction profile; if a matching local specialist file is installed, filenames containing `translate`, `translation`, `nllb`, or `madlad` are preferred. Otherwise the selected model is used.
- Coding: a coding instruction profile; filenames containing `coder`, `code`, `starcoder`, or `deepseek` are preferred. Otherwise the selected model is used.
- Memory: explicitly saved facts can be embedded by the optional multilingual-e5-small Q8_0 GGUF encoder. The encoder uses mean pooling, L2-normalized 384-dimensional vectors, and the required `passage: ` / `query: ` prefixes. The app ranks stored vectors by cosine similarity and falls back to lexical retrieval for older notes without vectors. Without the optional encoder, lexical retrieval remains active. Embedding inference is local and shares the single native llama.cpp context with the chat model; the chat model is reloaded before response generation.
- Vision: the main screen's Photo picker runs bundled ML Kit image labeling and Latin-script OCR on-device, then passes the extracted labels/text as bounded context to the selected local GGUF. This is lightweight visual assistance, not a multimodal LLM: labels are approximate, OCR does not cover Cyrillic, and the model never receives raw image pixels. The app must describe these limits and must not claim full scene understanding.

Optional specialist GGUF files can be imported through the Models screen. Import writes to a temporary file and renames it only after a non-empty copy succeeds; duplicate names receive a numeric suffix rather than overwriting an installed model. The inventory shows file size, filename-derived role, and the selected primary model. The primary model can be changed without affecting specialist routing. Qwen removal clears the primary selection only when Qwen itself was selected. Files remain in the app-private `files/models` directory. They are never bundled into the APK and no inference request is sent to a remote service. The app does not validate third-party model licenses; users must review the exact upstream license before importing or distributing weights.


## Optional semantic-memory model

The Models screen can download `multilingual-e5-small-q8_0.gguf` (about 132 MB). It is pinned to a fixed Hugging Face revision and checked against its SHA-256 before use. The E5 encoder is never selected as a chat model. When available, it is loaded temporarily for indexing a saved fact or embedding a search query; then the selected chat GGUF is loaded for generation. This adds a model switch and extra latency per request, so actual RAM, speed, battery, and thermal measurements on the Galaxy A15 are still required. Existing facts remain available through lexical fallback; they are not silently discarded if no E5 vector exists.

## Limits and next work

Task routing and prompt profiles are integrated, but specialist model quality depends on the actual imported weights and their licenses. Translation and coding currently fall back to the selected model when no specialist is installed. Full visual reasoning still needs a compatible multimodal GGUF plus a tested JNI image-input API; neither is implemented. Current offline vision is limited to ML Kit image labels and Latin OCR. Bundled models increase APK size but are available without a runtime model download or paid API. Device RAM, speed, battery, and thermal behavior still require testing on a physical Galaxy A15.
