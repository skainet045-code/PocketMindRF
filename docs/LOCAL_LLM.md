# Local LLM runtime

PocketMind uses the official ggml-org/llama.cpp C API through JNI.

- Upstream commit: 7b923e60af99239b876f33c192b736623ab573cf.
- Build: Android NDK r27 / CMake 3.31.6 / arm64-v8a.
- Runtime: CPU inference, LLAMA_LOAD_MODE_MMAP, four threads, 1024 context tokens, 256-token batch/ubatch.
- Kotlin API: LlamaBridge.loadModel(File), LlamaBridge.generate(prompt): Flow<GenerationEvent>, LlamaBridge.close().
- Native callback forwards complete UTF-8 byte sequences to Kotlin; the UI displays prefill status and measured token throughput.
- Model files are not bundled into APK or Git.

The manager downloads Qwen2.5-3B-Instruct-GGUF Q4_K_M (~2.1 GB) or imports a local GGUF. The upstream model card identifies the license as Qwen Research; verify its terms before redistribution.

Run inference from a coroutine/worker thread. A 3B model can create substantial memory pressure even with a 1024-token context on an 8 GB phone. Benchmark on the actual handset.

Chat formatting currently targets Qwen2.5 chat markers. Imported models with a different chat template may not work correctly.
